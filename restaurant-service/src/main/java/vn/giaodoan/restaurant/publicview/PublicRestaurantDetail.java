package vn.giaodoan.restaurant.publicview;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import vn.giaodoan.restaurant.restaurant.CuisineView;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;

/**
 * Chi tiết quán công khai (specs/006-khach-xem-quan/contracts/public-api.md mục 4). Cũng là dữ liệu của đệm
 * {@code restaurant:detail::{id}}: thêm hoặc đổi trường thì phải tăng phiên bản phong bì đệm (mục 6). Tính năng 007
 * thêm {@code hasLogo}, {@code hasCover}, {@code description} ở cuối và tăng phiên bản của khóa này lên 2.
 *
 * @param cuisines    theo {@code position} (1 là loại chính)
 * @param ratingAvg   hai chữ số thập phân như cột {@code NUMERIC(3,2)}
 * @param deliveryFee đồng
 * @param hasLogo     quán có logo hay không; không bao giờ lộ khóa tệp
 * @param hasCover    quán có ảnh bìa hay không
 * @param description mô tả quán; {@code null} khi chưa có (trường vẫn có mặt trong JSON)
 */
public record PublicRestaurantDetail(long id, String name, String street, String ward, String province,
        List<CuisineView> cuisines, BigDecimal ratingAvg, int ratingCount, long deliveryFee,
        OperatingStatus operatingStatus, boolean hasLogo, boolean hasCover, String description) {

    /**
     * Bản đọc từ đệm có đủ trường bắt buộc: mọi trường, TRỪ {@code description} (được {@code null}). Trường kiểu nguyên
     * thủy ({@code hasLogo}, {@code hasCover}) thiếu đã bị bộ đọc của đệm từ chối. Hàm tĩnh để không thành một trường
     * JSON.
     */
    static boolean isComplete(PublicRestaurantDetail detail) {
        return Stream.of(detail.name, detail.street, detail.ward, detail.province, detail.cuisines, detail.ratingAvg,
                detail.operatingStatus).allMatch(Objects::nonNull)
                && detail.cuisines.stream().allMatch(cuisine -> cuisine != null && Stream
                        .of(cuisine.id(), cuisine.name(), cuisine.slug(), cuisine.icon(), cuisine.position())
                        .allMatch(Objects::nonNull));
    }
}
