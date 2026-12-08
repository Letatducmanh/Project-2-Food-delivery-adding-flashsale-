package vn.giaodoan.order.outbox;

/** Trạng thái của dòng {@code outbox_events} ({@code ck_outbox_events_status}); 008 chỉ ghi {@code PENDING}. */
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
