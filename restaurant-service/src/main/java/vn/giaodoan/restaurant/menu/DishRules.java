package vn.giaodoan.restaurant.menu;

import java.time.Instant;

/**
 * Ma trận trạng thái của món (data-model.md mục 5; FR-018 đến FR-025, FR-028 đến FR-031). Lớp thuần: không Spring, không
 * JPA, không cơ sở dữ liệu, nên test được từng ô. {@link Dish} gọi lớp này ở một nơi duy nhất.
 */
public final class DishRules {

    private DishRules() {
    }

    /** Thao tác của chủ quán lên một món. */
    public enum OwnerAction {
        /** Sửa tên, mô tả, ảnh (đường 9). */
        EDIT_CONTENT,
        /** Đổi giá (đường 10). */
        CHANGE_PRICE,
        /** Đổi danh mục của món (đường 11). */
        CHANGE_CATEGORY,
        /** Còn món, hết món (đường 12). */
        SET_AVAILABILITY,
        /** Xóa món, xóa mềm (đường 13). */
        DELETE
    }

    /** Kết quả của thao tác chủ quán. */
    public enum OwnerOutcome {
        /** Áp dụng ngay, giữ nguyên trạng thái duyệt. */
        APPLY,
        /** Áp dụng và đưa món về chờ duyệt (gửi lại, loại "món sửa lại"). */
        RESUBMIT,
        /** Giá trị gửi lên bằng giá trị đang lưu: {@code 200}, không đổi gì (D32). */
        UNCHANGED,
        /** Món đang chờ duyệt: {@code 409 DISH_LOCKED}. */
        LOCKED,
        /** Món đã bị gỡ: {@code 409 DISH_REMOVED}. */
        REMOVED
    }

    /** Thao tác của Admin lên một món. */
    public enum AdminAction {
        APPROVE,
        REJECT,
        REMOVE
    }

    /** Kết quả của thao tác Admin. */
    public enum AdminOutcome {
        /** Áp dụng. */
        APPLY,
        /** {@code 409 ALREADY_PROCESSED}. */
        ALREADY_PROCESSED,
        /** {@code 409 DISH_STATE_INVALID} (gỡ món chưa từng được duyệt). */
        STATE_INVALID
    }

    /**
     * Kết quả thao tác của chủ quán theo trạng thái hiện tại; {@code changed} là giá trị gửi lên có KHÁC giá trị đang lưu
     * hay không (sửa nội dung: tên hoặc mô tả đổi hoặc có ảnh mới). Xóa món áp dụng cho mọi trạng thái.
     */
    public static OwnerOutcome owner(OwnerAction action, DishStatus status, boolean changed) {
        if (action == OwnerAction.DELETE) {
            return OwnerOutcome.APPLY;
        }
        return switch (status) {
            case PENDING -> OwnerOutcome.LOCKED;
            case REMOVED -> OwnerOutcome.REMOVED;
            case APPROVED, REJECTED -> {
                if (!changed) {
                    yield OwnerOutcome.UNCHANGED;
                }
                boolean resubmits = action == OwnerAction.EDIT_CONTENT
                        || action == OwnerAction.CHANGE_PRICE && status == DishStatus.REJECTED;
                yield resubmits ? OwnerOutcome.RESUBMIT : OwnerOutcome.APPLY;
            }
        };
    }

    /** Kết quả thao tác của Admin theo trạng thái hiện tại (món đã xóa mềm do tầng gọi trả {@code 404} trước). */
    public static AdminOutcome admin(AdminAction action, DishStatus status) {
        return switch (action) {
            case APPROVE, REJECT -> status == DishStatus.PENDING ? AdminOutcome.APPLY : AdminOutcome.ALREADY_PROCESSED;
            case REMOVE -> switch (status) {
                case APPROVED -> AdminOutcome.APPLY;
                case REMOVED -> AdminOutcome.ALREADY_PROCESSED;
                case PENDING, REJECTED -> AdminOutcome.STATE_INVALID;
            };
        };
    }

    /** Món hiển thị với khách khi đã duyệt và chưa xóa mềm (FR-032); cờ còn/hết món không đổi điều kiện này. */
    public static boolean visibleToCustomers(DishStatus status, Instant deletedAt) {
        return status == DishStatus.APPROVED && deletedAt == null;
    }
}
