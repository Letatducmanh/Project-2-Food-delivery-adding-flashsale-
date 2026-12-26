package vn.giaodoan.flashsale.release;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Hỏi order-service về đơn của các lượt giữ, đổi phản hồi và mọi lỗi thành câu trả lời cho TỪNG mã (tính năng 015,
 * research.md D236; FR-206). Mọi trường hợp không chắc chắn là {@link OrderAnswer#UNKNOWN}; "không có đơn" chỉ khi phản
 * hồi có đúng mã đó với {@code found = false}. Log chỉ ghi tên lớp lỗi: thông điệp của Feign chứa thân phản hồi.
 */
@Component
public class OrderLookup {

    private static final Logger log = LoggerFactory.getLogger(OrderLookup.class);

    private static final Set<String> ACTIVE = Set.of("PENDING_PAYMENT", "PENDING_CONFIRMATION", "CONFIRMED",
            "PREPARING", "DELIVERING");

    private static final Set<String> CANCEL_REASONS = Set.of("CUSTOMER_CANCELLED", "RESTAURANT_REJECTED",
            "PAYMENT_FAILED", "PAYMENT_TIMEOUT", "CONFIRMATION_TIMEOUT");

    /**
     * @param byId    một câu trả lời cho mỗi mã được hỏi
     * @param reached {@code false} khi không hỏi tới được order-service
     */
    public record Answers(Map<UUID, OrderAnswer> byId, boolean reached) {
    }

    private final OrderLookupClient client;

    OrderLookup(OrderLookupClient client) {
        this.client = client;
    }

    /** {@code reservationIds}: 1 đến 50 mã khác nhau. Không ném. */
    public Answers lookup(Collection<UUID> reservationIds) {
        try {
            return new Answers(read(reservationIds, client.lookup(List.copyOf(reservationIds)).orders()), true);
        } catch (RuntimeException ex) {
            log.warn("Không hỏi được order-service về {} lượt giữ ({})", reservationIds.size(),
                    ex.getClass().getSimpleName());
            return new Answers(answerAll(reservationIds, OrderAnswer.UNKNOWN), false);
        }
    }

    /** Thân thiếu {@code orders} làm ném {@link NullPointerException}, tức "không hỏi được". */
    private static Map<UUID, OrderAnswer> read(Collection<UUID> asked, List<OrderLookupClient.Entry> entries) {
        Map<UUID, OrderAnswer> answers = answerAll(asked, OrderAnswer.UNKNOWN);
        Set<UUID> seen = new HashSet<>();
        for (OrderLookupClient.Entry entry : entries) {
            if (entry == null || !answers.containsKey(entry.reservationId())) {
                continue;
            }
            // Hai phần tử cho cùng một mã: không biết tin phần tử nào
            answers.put(entry.reservationId(),
                    seen.add(entry.reservationId()) ? answer(entry) : OrderAnswer.UNKNOWN);
        }
        return answers;
    }

    private static OrderAnswer answer(OrderLookupClient.Entry entry) {
        if (Boolean.FALSE.equals(entry.found())) {
            boolean empty = entry.orderId() == null && entry.status() == null;
            return empty ? OrderAnswer.NOT_FOUND : OrderAnswer.UNKNOWN;
        }
        if (!Boolean.TRUE.equals(entry.found()) || entry.orderId() == null || entry.orderId() <= 0
                || entry.status() == null) {
            return OrderAnswer.UNKNOWN;
        }
        long orderId = entry.orderId();
        if (ACTIVE.contains(entry.status())) {
            return new OrderAnswer(OrderAnswer.State.ACTIVE, orderId, null);
        }
        if ("COMPLETED".equals(entry.status())) {
            return new OrderAnswer(OrderAnswer.State.COMPLETED, orderId, null);
        }
        if ("CANCELLED".equals(entry.status()) && entry.cancelReason() != null
                && CANCEL_REASONS.contains(entry.cancelReason())) {
            return new OrderAnswer(OrderAnswer.State.CANCELLED, orderId, entry.cancelReason());
        }
        return OrderAnswer.UNKNOWN;
    }

    private static Map<UUID, OrderAnswer> answerAll(Collection<UUID> reservationIds, OrderAnswer answer) {
        Map<UUID, OrderAnswer> answers = new LinkedHashMap<>();
        reservationIds.forEach(id -> answers.put(id, answer));
        return answers;
    }
}
