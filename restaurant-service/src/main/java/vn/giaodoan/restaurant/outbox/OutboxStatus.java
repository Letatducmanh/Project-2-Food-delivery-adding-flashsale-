package vn.giaodoan.restaurant.outbox;

/** Trạng thái sự kiện chờ phát, khớp ràng buộc {@code ck_outbox_events_status}. */
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
