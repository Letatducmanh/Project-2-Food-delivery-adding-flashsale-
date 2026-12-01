package vn.giaodoan.restaurant.admin;

/** Loại yêu cầu duyệt món (FR-026): món mới hay món sửa lại, suy từ {@code dishes.resubmitted}. */
public enum DishRequestType {
    /** Món chưa từng có quyết định của Admin. */
    NEW,
    /** Món đã từng được duyệt hoặc bị từ chối rồi được chủ quán sửa và gửi lại. */
    RESUBMISSION;

    public static DishRequestType of(boolean resubmitted) {
        return resubmitted ? RESUBMISSION : NEW;
    }
}
