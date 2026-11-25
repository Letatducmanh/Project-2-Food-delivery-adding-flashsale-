package vn.giaodoan.restaurant.restaurant;

import java.util.List;

import org.springframework.web.multipart.MultipartFile;

/**
 * Biểu mẫu nộp hồ sơ lần đầu ({@code POST /restaurants/me}, {@code multipart/form-data}; contracts/restaurant-api.md
 * mục 2). Chỉ gom dữ liệu thô đã gắn từ các phần của biểu mẫu; việc kiểm hợp lệ và chuẩn hóa làm ở
 * {@link MerchantRestaurantService} (thứ tự kiểm: trường chữ, kích thước tệp, loại tệp). Mã chủ quán không có trong
 * biểu mẫu: lấy từ {@code X-User-Id} (FR-005), nên một phần {@code ownerId} do người gọi gửi không có trường nào để gắn.
 *
 * @param deliveryFee tùy chọn; {@code null} nghĩa là không gửi
 * @param cuisineIds  phần tử đầu là loại chính
 */
public record SubmitRestaurantForm(
        String name,
        String phone,
        String street,
        String ward,
        String province,
        Long deliveryFee,
        List<Short> cuisineIds,
        MultipartFile businessLicense,
        MultipartFile foodSafetyCertificate) {

    /**
     * Che tệp, số điện thoại và địa chỉ đường (tránh lộ vào log): tệp chỉ ghi dung lượng, không ghi byte, nội dung hay
     * tên tệp gốc; {@code phone} và {@code street} ghi {@code [ẩn]}, cùng định dạng với
     * {@link UpdateRestaurantRequest#toString()}.
     */
    @Override
    public String toString() {
        return "SubmitRestaurantForm[name=" + name + ", phone=[ẩn], street=[ẩn], ward=" + ward
                + ", province=" + province + ", deliveryFee=" + deliveryFee + ", cuisineIds=" + cuisineIds
                + ", businessLicense=" + describe(businessLicense) + ", foodSafetyCertificate="
                + describe(foodSafetyCertificate) + "]";
    }

    private static String describe(MultipartFile file) {
        return file == null ? "null" : file.getSize() + " byte";
    }
}
