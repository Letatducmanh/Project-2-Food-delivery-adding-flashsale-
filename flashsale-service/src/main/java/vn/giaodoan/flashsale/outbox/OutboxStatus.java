package vn.giaodoan.flashsale.outbox;

/** Trạng thái của dòng {@code outbox_events} ({@code ck_outbox_events_status}); bộ phát (014) chuyển sang {@code SENT}, {@code FAILED}. */
public enum OutboxStatus {
    PENDING,
    SENT,
    FAILED
}
