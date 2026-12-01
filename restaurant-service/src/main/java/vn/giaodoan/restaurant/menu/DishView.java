package vn.giaodoan.restaurant.menu;

/**
 * Món trả cho chủ quán (contracts/menu-api.md mục 0). Thời gian là chuỗi ISO-8601 UTC (như {@code RestaurantView} của
 * 004). KHÔNG có URL hay khóa ảnh: ảnh luôn lấy ở đường ảnh theo mã món (contracts/dish-image.md). {@code categoryId} và
 * {@code categoryName} là {@code null} khi món không có danh mục; {@code reviewNote}, {@code reviewedBy},
 * {@code reviewedAt} là {@code null} khi chưa có quyết định hoặc sau khi gửi lại.
 */
public record DishView(
        Long id,
        Integer version,
        Long restaurantId,
        String name,
        String description,
        long price,
        Long categoryId,
        String categoryName,
        DishStatus approvalStatus,
        String reviewNote,
        Long reviewedBy,
        String reviewedAt,
        boolean available,
        String submittedAt,
        String createdAt,
        String updatedAt) {

    /**
     * Chỉ ghi mã, phiên bản, quán và trạng thái. Không ghi tên, mô tả hay lý do: Spring ghi {@code toString()} của thân
     * phản hồi ở DEBUG ({@code Writing [...]}). JSON trả ra không đổi.
     */
    @Override
    public String toString() {
        return "DishView[id=" + id + ", version=" + version + ", restaurantId=" + restaurantId + ", approvalStatus="
                + approvalStatus + "]";
    }
}
