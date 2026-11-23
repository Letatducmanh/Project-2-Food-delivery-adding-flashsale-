package vn.giaodoan.restaurant.admin;

/**
 * Một hồ sơ trong hàng chờ của Admin (contracts/restaurant-api.md mục 9). {@code submittedAt} là {@code created_at}
 * (ISO-8601 UTC); {@code documentCounts} đếm giấy không {@code SUPERSEDED} theo trạng thái.
 */
public record PendingRestaurantItem(Long id, String name, Long ownerId, String province, String submittedAt,
        DocumentCounts documentCounts) {

    public record DocumentCounts(int pending, int approved, int rejected) {
    }
}
