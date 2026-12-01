package vn.giaodoan.restaurant.publicview;

import java.util.List;
import java.util.Objects;

/**
 * Thực đơn công khai (specs/006-khach-xem-quan/contracts/public-api.md mục 5). Cũng là dữ liệu của đệm
 * {@code restaurant:menu::{id}}: thêm hoặc đổi trường thì phải tăng phiên bản phong bì đệm (mục 6).
 *
 * @param categories theo thứ tự hiển thị; nhóm không mã, không tên (món không danh mục) đứng cuối
 */
public record PublicMenu(long restaurantId, List<MenuGroup> categories) {

    /**
     * Một nhóm món.
     *
     * @param id   mã danh mục; {@code null} cùng với {@code name} ở nhóm món không danh mục
     * @param name tên danh mục; không đặt tên cho nhóm không danh mục (FR-017a)
     */
    public record MenuGroup(Long id, String name, List<MenuDish> dishes) {
    }

    /**
     * Một món. Không có đường ảnh: ảnh lấy theo mã món (FR-018).
     *
     * @param description được {@code null}
     * @param price       đồng
     * @param available   {@code false} là hết món
     */
    public record MenuDish(long id, String name, String description, long price, boolean available) {
    }

    /**
     * Bản đọc từ đệm có đủ trường bắt buộc: chỉ {@code description}, và {@code id} cùng {@code name} của nhóm không tên,
     * được {@code null}. Trường kiểu nguyên thủy thiếu đã bị bộ đọc của đệm từ chối. Hàm tĩnh để không thành trường JSON.
     */
    static boolean isComplete(PublicMenu menu) {
        return menu.categories != null && menu.categories.stream().allMatch(group -> group != null
                && (group.id() == null) == (group.name() == null)
                && group.dishes() != null
                && group.dishes().stream().allMatch(dish -> dish != null && Objects.nonNull(dish.name())));
    }
}
