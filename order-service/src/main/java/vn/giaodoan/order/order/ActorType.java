package vn.giaodoan.order.order;

/** Người làm của một mốc lịch sử ({@code ck_order_status_history_actor}); khác {@code SYSTEM} thì có {@code actor_id}. */
public enum ActorType {
    CUSTOMER,
    MERCHANT,
    ADMIN,
    SYSTEM
}
