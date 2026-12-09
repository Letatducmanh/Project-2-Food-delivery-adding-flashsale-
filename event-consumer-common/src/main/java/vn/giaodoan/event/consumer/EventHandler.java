package vn.giaodoan.event.consumer;

/**
 * Nghiệp vụ của service cho một sự kiện đã qua kiểm trùng. Chạy trong giao dịch của {@link IdempotentEventProcessor}: ném
 * lỗi thì cả nghiệp vụ lẫn dòng {@code processed_events} cùng rollback và thông điệp được giao lại (FR-022).
 * {@link InvalidEventException} nghĩa là dữ liệu sai, không thử lại.
 */
@FunctionalInterface
public interface EventHandler {

    void handle(EventEnvelope event);
}
