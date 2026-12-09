package vn.giaodoan.event.consumer;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bảng {@code processed_events} của service đang dùng thư viện (mỗi database một bảng, cấu trúc giống nhau; research.md
 * D137). Bắt buộc chạy trong giao dịch nghiệp vụ đang có ({@code MANDATORY}): dòng đánh dấu và thay đổi nghiệp vụ cùng
 * commit hoặc cùng rollback. Phải là bean Spring riêng để {@code @Transactional} chạy qua proxy.
 */
public class ProcessedEventStore {

    private final JdbcTemplate jdbc;

    public ProcessedEventStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Đánh dấu sự kiện đã xử lý. {@code ON CONFLICT DO NOTHING}: lần giao thứ hai (kể cả đồng thời, khi câu chèn chờ khóa
     * khóa chính tới lúc giao dịch thứ nhất kết thúc) trả {@code false} mà không làm hỏng giao dịch (FR-021).
     *
     * @return {@code true} nếu vừa chèn (chưa xử lý lần nào), {@code false} nếu đã có
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean tryMarkProcessed(UUID eventId, String topic, String eventType) {
        int inserted = jdbc.update("INSERT INTO processed_events (event_id, topic, event_type) VALUES (?, ?, ?) "
                + "ON CONFLICT (event_id) DO NOTHING", eventId, topic, eventType);
        return inserted == 1;
    }
}
