package vn.giaodoan.restaurant.menu;

import java.time.Instant;

/** Một dòng của hàng chờ món đọc từ cơ sở dữ liệu ({@link DishRepository#findPendingQueue}). */
public record PendingDishRow(Long id, String name, long price, Long restaurantId, String restaurantName,
        Instant submittedAt, boolean resubmitted) {
}
