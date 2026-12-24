package vn.giaodoan.flashsale.reservation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.outbox.OutboxEvent;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Giao dịch ghi của đường mua (tính năng 014; FR-107, FR-108; research.md D209): (1) {@code UPDATE} tăng
 * {@code sold_quantity}, đòi phiên {@code ACTIVE} và món {@code APPROVED}, trả dữ liệu cho sự kiện và khóa dòng suất bán;
 * PHẢI là câu đầu tiên của giao dịch (hàng rào của phép đọc lại, D211); (2) {@code INSERT} lượt giữ; (3) {@code INSERT}
 * sự kiện outbox. JDBC thuần, không đổi {@code version} của món.
 *
 * <p>Từ chối của bước (1) là {@link ApiException} (chắc chắn chưa ghi gì). Không mở được giao dịch là
 * {@link NotStartedException}. Mọi lỗi khác nổi lên nguyên trạng: chưa biết giao dịch đã commit hay chưa.
 */
@Component
public class ReservationWriter {

    /** Lượt giữ vừa ghi; cũng là thân {@code 201} (contracts/purchase-api.md mục 3). */
    public record Reservation(UUID reservationId, long itemId, int quantity, long unitPrice, String status,
            Instant expiresAt, Instant createdAt) {
    }

    /** Giao dịch chưa hề bắt đầu (không lấy được kết nối): chắc chắn chưa ghi gì (D210). */
    static final class NotStartedException extends RuntimeException {

        private NotStartedException(CannotCreateTransactionException cause) {
            super(cause);
        }
    }

    private static final String RESERVED = "RESERVED";

    private static final String TAKE_SLOTS = """
            UPDATE flash_sale_items i SET sold_quantity = i.sold_quantity + ?, updated_at = ?
            FROM flash_sale_sessions s
            WHERE i.id = ? AND i.status = 'APPROVED' AND s.id = i.session_id AND s.status = 'ACTIVE'
            RETURNING i.session_id, i.dish_id, i.dish_name, i.dish_image_url, i.restaurant_id, i.restaurant_name,
                i.merchant_id, i.original_price, i.sale_price""";

    private static final String WHY_NOT = """
            SELECT s.status AS session_status, i.status AS item_status
            FROM flash_sale_items i JOIN flash_sale_sessions s ON s.id = i.session_id WHERE i.id = ?""";

    private static final String INSERT_RESERVATION = """
            INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, expires_at,
                created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)""";

    private static final String INSERT_EVENT = """
            INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, topic, payload, status, retry_count,
                created_at)
            VALUES (?, ?, ?, ?, ?, ?::jsonb, 'PENDING', 0, ?)""";

    /** Dữ liệu chụp của suất bán, đọc trong chính câu trừ suất. */
    private record Item(long sessionId, long dishId, String dishName, String dishImageUrl, long restaurantId,
            String restaurantName, long merchantId, long originalPrice, long salePrice) {

        private static Item read(ResultSet row) throws SQLException {
            return new Item(row.getLong("session_id"), row.getLong("dish_id"), row.getString("dish_name"),
                    row.getString("dish_image_url"), row.getLong("restaurant_id"), row.getString("restaurant_name"),
                    row.getLong("merchant_id"), row.getLong("original_price"), row.getLong("sale_price"));
        }
    }

    private record Statuses(String session, String item) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final JsonMapper jsonMapper;
    private final FlashSaleProperties properties;

    public ReservationWriter(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, JsonMapper jsonMapper,
            FlashSaleProperties properties) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.jsonMapper = jsonMapper;
        this.properties = properties;
    }

    /**
     * @param now giờ của yêu cầu; được cắt về mili giây để {@code expiresAt} ở phản hồi, sự kiện và cơ sở dữ liệu trùng nhau
     * @throws ApiException        bước (1) từ chối
     * @throws NotStartedException không mở được giao dịch
     */
    public Reservation write(long customerId, PurchaseRequest request, Instant now) {
        return write(customerId, request, UUID.randomUUID(), now);
    }

    /** Như trên, với mã giữ chỗ do người gọi sinh trước để còn đọc lại được khi giao dịch báo lỗi (D210). */
    public Reservation write(long customerId, PurchaseRequest request, UUID reservationId, Instant now) {
        Instant createdAt = now.truncatedTo(ChronoUnit.MILLIS);
        boolean[] started = new boolean[1];
        try {
            return transactions.execute(transaction -> {
                started[0] = true;
                return writeInTransaction(customerId, request, reservationId, createdAt);
            });
        } catch (CannotCreateTransactionException ex) {
            if (!started[0]) {
                throw new NotStartedException(ex);
            }
            throw ex;
        }
    }

    private Reservation writeInTransaction(long customerId, PurchaseRequest request, UUID reservationId, Instant now) {
        Item item = takeSlots(request, now);
        Instant expiresAt = now.plus(properties.purchase().hold());

        jdbc.update(INSERT_RESERVATION, reservationId, request.itemId(), customerId, item.salePrice(),
                request.quantity(), RESERVED, utc(expiresAt), utc(now));

        UUID eventId = UUID.randomUUID();
        ReservationReservedEvent event = new ReservationReservedEvent(eventId, ReservationReservedEvent.TYPE, now,
                reservationId, customerId, request.itemId(), item.sessionId(), item.dishId(), item.dishName(),
                item.dishImageUrl(), item.restaurantId(), item.restaurantName(), item.merchantId(), item.originalPrice(),
                item.salePrice(), request.quantity(), expiresAt, request.recipientName(), request.recipientPhone(),
                request.deliveryStreet(), request.deliveryWard(), request.deliveryProvince(), request.deliveryNote());
        jdbc.update(INSERT_EVENT, eventId, OutboxEvent.RESERVATION_AGGREGATE, reservationId.toString(),
                ReservationReservedEvent.TYPE, OutboxEvent.SESSION_EVENTS_TOPIC, jsonMapper.writeValueAsString(event),
                utc(now));

        return new Reservation(reservationId, request.itemId(), request.quantity(), item.salePrice(), RESERVED,
                expiresAt, now);
    }

    /**
     * Bước (1). Không dòng nào được cập nhật thì đọc trạng thái để chọn lý do; nếu lúc đọc phiên đã {@code ACTIVE} và món
     * {@code APPROVED} (bộ lập lịch vừa mở phiên giữa hai câu) thì chạy lại {@code UPDATE} ĐÚNG MỘT lần.
     */
    private Item takeSlots(PurchaseRequest request, Instant now) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            List<Item> updated = jdbc.query(TAKE_SLOTS, (row, index) -> Item.read(row), request.quantity(), utc(now),
                    request.itemId());
            if (!updated.isEmpty()) {
                return updated.get(0);
            }
            if (attempt == 1) {
                refuseUnlessNowSellable(request.itemId());
            }
        }
        throw refusal(ErrorCode.RESERVATION_UNAVAILABLE);
    }

    private void refuseUnlessNowSellable(long itemId) {
        List<Statuses> found = jdbc.query(WHY_NOT,
                (row, index) -> new Statuses(row.getString("session_status"), row.getString("item_status")), itemId);
        if (found.isEmpty()) {
            throw refusal(ErrorCode.ITEM_NOT_FOUND);
        }
        Statuses statuses = found.get(0);
        switch (statuses.session()) {
            case "SCHEDULED" -> throw refusal(ErrorCode.SESSION_NOT_STARTED);
            case "ACTIVE" -> {
                if (!"APPROVED".equals(statuses.item())) {
                    throw refusal(ErrorCode.ITEM_WITHDRAWN);
                }
            }
            default -> throw refusal(ErrorCode.SESSION_ENDED);
        }
    }

    /**
     * Lỗi từ chối của đường mua: mã HTTP và thông điệp của contracts/purchase-api.md mục 4. Một chỗ duy nhất cho cả từ chối
     * ở Redis và ở cơ sở dữ liệu; thông điệp không chứa dữ liệu người gọi hay số suất còn lại.
     */
    static ApiException refusal(ErrorCode code) {
        return switch (code) {
            case ITEM_NOT_FOUND -> new ApiException(HttpStatus.NOT_FOUND, code, "Không có suất bán này");
            case SESSION_NOT_STARTED -> new ApiException(HttpStatus.CONFLICT, code, "Phiên chưa mở");
            case SESSION_ENDED -> new ApiException(HttpStatus.CONFLICT, code, "Phiên đã kết thúc");
            case ITEM_WITHDRAWN -> new ApiException(HttpStatus.CONFLICT, code, "Suất bán này đã ngừng bán");
            case LIMIT_EXCEEDED -> new ApiException(HttpStatus.CONFLICT, code, "Vượt số suất tối đa mỗi khách");
            case ALREADY_RESERVED -> new ApiException(HttpStatus.CONFLICT, code, "Bạn đã giữ suất này");
            case SOLD_OUT -> new ApiException(HttpStatus.CONFLICT, code, "Đã hết suất");
            case PURCHASE_BUSY -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, code,
                    "Hệ thống đang đông, vui lòng thử lại sau ít giây");
            case RESERVATION_UNAVAILABLE -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, code,
                    "Chưa giữ được suất, vui lòng thử lại");
            default -> throw new IllegalArgumentException("Không phải mã từ chối của đường mua: " + code);
        };
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
