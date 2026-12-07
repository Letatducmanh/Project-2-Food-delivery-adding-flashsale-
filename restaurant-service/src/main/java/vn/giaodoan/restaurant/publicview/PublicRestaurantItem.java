package vn.giaodoan.restaurant.publicview;

import java.math.BigDecimal;
import java.util.List;

import vn.giaodoan.restaurant.restaurant.CuisineView;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;

/**
 * Một quán trong danh sách công khai (specs/006-khach-xem-quan/contracts/public-api.md mục 2; research.md D54). Record
 * riêng, không dùng lại {@code RestaurantView} vì record đó chứa trường không công khai.
 *
 * @param cuisines    theo {@code position} (1 là loại chính)
 * @param ratingAvg   hai chữ số thập phân như cột {@code NUMERIC(3,2)}
 * @param deliveryFee đồng
 * @param hasLogo     quán có logo hay không (tính năng 007, đứng cuối); ảnh lấy ở {@code GET /restaurants/{id}/logo}, không
 *                    bao giờ lộ khóa tệp
 */
public record PublicRestaurantItem(long id, String name, List<CuisineView> cuisines, BigDecimal ratingAvg,
        int ratingCount, long deliveryFee, OperatingStatus operatingStatus, boolean hasLogo) {
}
