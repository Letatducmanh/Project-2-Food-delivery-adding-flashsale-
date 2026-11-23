package vn.giaodoan.restaurant.restaurant;

import tools.jackson.databind.JsonNode;

/**
 * Thân {@code PUT /restaurants/me} (contracts/restaurant-api.md mục 4). Các trường số ({@code version},
 * {@code deliveryFee}, {@code cuisineIds}) giữ nguyên dạng {@link JsonNode} để {@link MerchantRestaurantService} tự kiểm
 * chặt kiểu (số nguyên vừa 64 bit, không làm tròn ngầm), không để Jackson ép kiểu. Mã chủ quán, trạng thái duyệt và
 * trạng thái nhận đơn không có trường nào ở đây: trường lạ trong thân bị bỏ qua.
 *
 * @param version      bắt buộc, số phiên bản mà client đang thấy
 * @param deliveryFee  tùy chọn; vắng (hoặc {@code null}) nghĩa là giữ nguyên giá trị đang lưu
 * @param cuisineIds   mảng 1 hoặc 2 mã loại hình, phần tử đầu là loại chính
 */
public record UpdateRestaurantRequest(
        JsonNode version,
        String name,
        String phone,
        String street,
        String ward,
        String province,
        JsonNode deliveryFee,
        JsonNode cuisineIds) {

    /** Không ghi số điện thoại và địa chỉ (street) vào log hay thông điệp lỗi có thể in đối tượng này. */
    @Override
    public String toString() {
        return "UpdateRestaurantRequest[version=" + version + ", name=" + name + ", phone=[ẩn], street=[ẩn], ward="
                + ward + ", province=" + province + ", deliveryFee=" + deliveryFee + ", cuisineIds=" + cuisineIds + "]";
    }
}
