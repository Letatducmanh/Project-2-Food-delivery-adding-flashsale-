package vn.giaodoan.order.order;

/** Sáu thao tác đổi trạng thái đơn ở 008 (data-model.md mục 2): tên đường và người làm. */
public enum OrderAction {
    CONFIRM("confirm", ActorType.MERCHANT),
    REJECT("reject", ActorType.MERCHANT),
    START_PREPARING("start-preparing", ActorType.MERCHANT),
    START_DELIVERING("start-delivering", ActorType.MERCHANT),
    COMPLETE("complete", ActorType.MERCHANT),
    CANCEL("cancel", ActorType.CUSTOMER);

    private final String path;
    private final ActorType actor;

    OrderAction(String path, ActorType actor) {
        this.path = path;
        this.actor = actor;
    }

    /** Đoạn cuối của đường, ví dụ {@code start-preparing}. */
    public String path() {
        return path;
    }

    public ActorType actor() {
        return actor;
    }
}
