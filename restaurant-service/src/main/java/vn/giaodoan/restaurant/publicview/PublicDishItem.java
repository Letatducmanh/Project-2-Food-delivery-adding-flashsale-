package vn.giaodoan.restaurant.publicview;

import vn.giaodoan.restaurant.restaurant.OperatingStatus;

/**
 * Một món trong kết quả tìm món (specs/006-khach-xem-quan/contracts/public-api.md mục 3; research.md D54). Không có đường
 * ảnh: ảnh lấy theo mã món ở {@code GET /dishes/{id}/image}. Record riêng, không dùng lại {@code DishView}.
 *
 * @param price     đồng
 * @param available {@code false} khi món đang hết (vẫn xuất hiện trong kết quả)
 * @param restaurant quán bán món
 */
public record PublicDishItem(long id, String name, long price, boolean available, DishRestaurant restaurant) {

    /** Quán bán món: chỉ các trường khách cần để chọn quán. */
    public record DishRestaurant(long id, String name, OperatingStatus operatingStatus, long deliveryFee) {
    }
}
