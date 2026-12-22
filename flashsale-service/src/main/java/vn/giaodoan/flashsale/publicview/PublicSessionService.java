package vn.giaodoan.flashsale.publicview;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.item.DiscountCalculator;
import vn.giaodoan.flashsale.item.FlashSaleItem;
import vn.giaodoan.flashsale.item.FlashSaleItemRepository;
import vn.giaodoan.flashsale.item.ItemStatus;
import vn.giaodoan.flashsale.redis.FlashSaleRedisReader;
import vn.giaodoan.flashsale.session.FlashSaleSession;
import vn.giaodoan.flashsale.session.FlashSaleSessionRepository;
import vn.giaodoan.flashsale.session.SessionStatus;

/**
 * Danh sách phiên cho khách (UC05; FR-004, FR-308–FR-310; research.md D200). Database cho phiên và món; Redis chỉ cho số
 * suất của phiên {@code ACTIVE} và để biết món nào đã nạp:
 * <ul>
 *   <li>phiên {@code ACTIVE} (mọi phiên) rồi {@code SCHEDULED} (gần nhất, tối đa {@code scheduled-limit}), sắp theo giờ bắt
 *       đầu; không có {@code ENDED}, {@code CANCELLED};
 *   <li>phiên {@code SCHEDULED}: mọi đăng ký {@code APPROVED} từ database, không {@code remaining}, KHÔNG đọc Redis;
 *   <li>phiên {@code ACTIVE}: chỉ món có {@code fs:stock} (đã nạp), {@code remaining = max(0, giá trị)}; món bị bỏ qua lúc nạp
 *       bị ẩn; giá trị không phải số: ẩn và WARN;
 *   <li>Redis lỗi hoặc quá hạn: phiên {@code ACTIVE} có {@code itemsAvailable=false} và {@code items=[]} (không liệt kê món từ
 *       database vì sẽ lộ món bị bỏ qua), vẫn trả {@code 200};
 *   <li>phiên {@code ACTIVE} có đăng ký {@code APPROVED} nhưng mọi khóa đều thiếu: {@code items=[]}, {@code itemsAvailable=true},
 *       WARN để người vận hành thấy.
 * </ul>
 * Chỉ đọc; không ghi Redis. Không giao dịch bao quanh việc gọi Redis để không giữ kết nối database trong lúc chờ.
 */
@Service
public class PublicSessionService {

    private static final Logger log = LoggerFactory.getLogger(PublicSessionService.class);

    private final FlashSaleSessionRepository sessions;
    private final FlashSaleItemRepository items;
    private final FlashSaleRedisReader redisReader;
    private final FlashSaleProperties properties;
    private final Clock clock;

    public PublicSessionService(FlashSaleSessionRepository sessions, FlashSaleItemRepository items,
            FlashSaleRedisReader redisReader, FlashSaleProperties properties, Clock clock) {
        this.sessions = sessions;
        this.items = items;
        this.redisReader = redisReader;
        this.properties = properties;
        this.clock = clock;
    }

    public PublicSessionsResponse list() {
        List<FlashSaleSession> active = sessions.findByStatusOrderByStartAtAscIdAsc(SessionStatus.ACTIVE);
        List<FlashSaleSession> scheduled = sessions.findByStatusOrderByStartAtAscIdAsc(SessionStatus.SCHEDULED,
                PageRequest.of(0, properties.publicView().scheduledLimit()));

        List<Long> sessionIds = new ArrayList<>();
        active.forEach(s -> sessionIds.add(s.getId()));
        scheduled.forEach(s -> sessionIds.add(s.getId()));
        Map<Long, List<FlashSaleItem>> approvedBySession = sessionIds.isEmpty() ? Map.of()
                : items.findBySessionIdInAndStatusOrderByIdAsc(sessionIds, ItemStatus.APPROVED).stream()
                        .collect(Collectors.groupingBy(FlashSaleItem::getSessionId));

        // Một lệnh MGET cho mọi món APPROVED của mọi phiên ACTIVE; không có món nào thì không gọi Redis
        List<Long> activeItemIds = active.stream()
                .flatMap(s -> approvedBySession.getOrDefault(s.getId(), List.of()).stream()).map(FlashSaleItem::getId)
                .toList();
        Optional<Map<Long, String>> stocks = redisReader.readStocks(activeItemIds);

        List<PublicSession> result = new ArrayList<>();
        for (FlashSaleSession session : active) {
            result.add(activeSession(session, approvedBySession.getOrDefault(session.getId(), List.of()), stocks));
        }
        for (FlashSaleSession session : scheduled) {
            List<PublicItem> view = approvedBySession.getOrDefault(session.getId(), List.of()).stream()
                    .map(item -> publicItem(item, null)).toList();
            result.add(new PublicSession(session.getId(), session.getName(), session.getStartAt(), session.getEndAt(),
                    SessionStatus.SCHEDULED, true, view));
        }
        return new PublicSessionsResponse(clock.instant(), result);
    }

    private PublicSession activeSession(FlashSaleSession session, List<FlashSaleItem> approved,
            Optional<Map<Long, String>> stocks) {
        if (stocks.isEmpty()) {
            return sessionView(session, false, List.of());
        }
        List<PublicItem> visible = new ArrayList<>();
        int missing = 0;
        for (FlashSaleItem item : approved) {
            String raw = stocks.get().get(item.getId());
            if (raw == null) {
                missing++;
                continue;
            }
            try {
                visible.add(publicItem(item, Math.max(0L, Long.parseLong(raw.trim()))));
            } catch (NumberFormatException ex) {
                // Không ghi giá trị thô: chỉ mã đăng ký, đủ để người vận hành tìm khóa lỗi
                log.warn("Đường công khai: fs:stock:{} không phải số, ẩn món này khỏi danh sách", item.getId());
            }
        }
        if (!approved.isEmpty() && missing == approved.size()) {
            log.warn("Đường công khai: phiên ACTIVE không có khóa Redis (sessionId={}, {} đăng ký APPROVED); khách thấy"
                    + " danh sách món rỗng, kiểm tra Redis có bị xóa hoặc việc nạp có lỗi không", session.getId(),
                    approved.size());
        }
        return sessionView(session, true, visible);
    }

    private static PublicSession sessionView(FlashSaleSession session, boolean itemsAvailable, List<PublicItem> view) {
        return new PublicSession(session.getId(), session.getName(), session.getStartAt(), session.getEndAt(),
                session.getStatus(), itemsAvailable, view);
    }

    private static PublicItem publicItem(FlashSaleItem item, Long remaining) {
        return new PublicItem(item.getId(), item.getRestaurantId(), item.getRestaurantName(), item.getDishId(),
                item.getDishName(), item.getDishImageUrl(), item.getOriginalPrice(), item.getSalePrice(),
                DiscountCalculator.percent(item.getOriginalPrice(), item.getSalePrice()), item.getMaxPerCustomer(),
                remaining);
    }
}
