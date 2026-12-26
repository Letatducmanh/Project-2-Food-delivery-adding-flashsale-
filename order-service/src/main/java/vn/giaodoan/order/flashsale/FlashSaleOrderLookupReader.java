package vn.giaodoan.order.flashsale;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Đơn của một lô mã giữ chỗ (tính năng 015; FR-112; research.md D236): MỘT câu truy vấn cho cả lô, trả đúng một phần tử cho
 * mỗi mã được hỏi, kể cả mã không có đơn ({@code found = false}). Bên gọi chỉ được coi là "không có đơn" khi thấy phần tử đó.
 */
@Component
public class FlashSaleOrderLookupReader {

    /** Năm khóa của contracts/order-internal-api.md; không có dữ liệu cá nhân. */
    public record Entry(UUID reservationId, boolean found, Long orderId, String status, String cancelReason) {
    }

    private static final String FIND = """
            SELECT flash_sale_reservation_id, id, status, cancel_reason
            FROM orders WHERE flash_sale_reservation_id = ANY (?)""";

    private final JdbcTemplate jdbc;

    public FlashSaleOrderLookupReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param reservationIds các mã không trùng; kết quả giữ đúng thứ tự này */
    public List<Entry> find(Collection<UUID> reservationIds) {
        Map<UUID, Entry> found = new HashMap<>();
        jdbc.query(connection -> {
            var statement = connection.prepareStatement(FIND);
            statement.setArray(1, connection.createArrayOf("uuid", reservationIds.toArray()));
            return statement;
        }, row -> {
            UUID reservationId = row.getObject("flash_sale_reservation_id", UUID.class);
            found.put(reservationId, new Entry(reservationId, true, row.getLong("id"), row.getString("status"),
                    row.getString("cancel_reason")));
        });
        return reservationIds.stream()
                .map(id -> found.getOrDefault(id, new Entry(id, false, null, null, null)))
                .toList();
    }
}
