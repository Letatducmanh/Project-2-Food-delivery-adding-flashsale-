package vn.giaodoan.restaurant.document;

import java.time.Instant;

/**
 * Một dòng của truy vấn trang "quán đã duyệt có giấy mới chờ xem" (T079): nhà hàng và thời điểm tải lên sớm nhất trong
 * các giấy {@code PENDING} của nó. Chỉ là dòng trung gian của repository, không ra ngoài API.
 */
public record PendingDocumentsRestaurant(Long id, String name, Long ownerId, Instant oldestPendingAt) {
}
