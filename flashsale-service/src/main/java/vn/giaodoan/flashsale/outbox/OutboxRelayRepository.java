package vn.giaodoan.flashsale.outbox;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Truy cập {@code outbox_events} của bộ phát (tính năng 014, research.md D215; sao mẫu order-service), bằng JDBC thuần, không
 * đổi entity {@link OutboxEvent} của 013. Mọi hàm chạy trong giao dịch của lượt phát ({@link OutboxRelay}).
 */
@Repository
public class OutboxRelayRepository {

    /**
     * Chọn lô: dòng {@code PENDING} mà trước nó (theo {@code created_at}, {@code id}) không còn dòng chưa
     * {@code SENT} của cùng mã tổng hợp, tức mỗi mã tối đa một dòng mỗi lượt và dòng {@code FAILED} giữ các dòng sau. Khóa dòng bỏ
     * qua dòng đang bị khóa để nhiều bản service không phát trùng, không chờ nhau (FR-304).
     */
    private static final String SELECT_BATCH = """
            SELECT o.id, o.aggregate_id, o.event_type, o.topic, o.payload::text AS payload, o.retry_count
            FROM outbox_events o
            WHERE o.status = 'PENDING'
              AND NOT EXISTS (
                SELECT 1 FROM outbox_events p
                WHERE p.aggregate_type = o.aggregate_type
                  AND p.aggregate_id = o.aggregate_id
                  AND p.status <> 'SENT'
                  AND (p.created_at, p.id) < (o.created_at, o.id))
            ORDER BY o.created_at, o.id
            LIMIT ?
            FOR UPDATE OF o SKIP LOCKED""";

    private static final String MARK_SENT = """
            UPDATE outbox_events SET status = 'SENT', sent_at = now() WHERE id = ?""";

    private static final String RECORD_MESSAGE_ERROR = """
            UPDATE outbox_events
            SET retry_count = retry_count + 1,
                last_error = ?,
                status = CASE WHEN retry_count + 1 >= ? THEN 'FAILED' ELSE 'PENDING' END
            WHERE id = ?
            RETURNING status""";

    private static final String COUNT_FAILED_AGGREGATES = """
            SELECT count(DISTINCT aggregate_id) FROM outbox_events WHERE status = 'FAILED'""";

    private static final String SAMPLE_FAILED_AGGREGATES = """
            SELECT DISTINCT aggregate_id FROM outbox_events WHERE status = 'FAILED' ORDER BY aggregate_id LIMIT 10""";

    private static final String COUNT_HELD_ROWS = """
            SELECT count(*) FROM outbox_events p
            WHERE p.status = 'PENDING'
              AND EXISTS (
                SELECT 1 FROM outbox_events f
                WHERE f.status = 'FAILED'
                  AND f.aggregate_type = p.aggregate_type
                  AND f.aggregate_id = p.aggregate_id
                  AND (f.created_at, f.id) < (p.created_at, p.id))""";

    private final JdbcTemplate jdbc;

    public OutboxRelayRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Một dòng đã khóa để phát. */
    public record PendingRow(UUID id, String aggregateId, String eventType, String topic, String payload,
            int retryCount) {
    }

    /** Tóm tắt các mã tổng hợp bị giữ sau một dòng {@code FAILED} (FR-308). */
    public record HeldSummary(int failedAggregates, int heldPendingRows, List<String> sampleAggregateIds) {

        public boolean any() {
            return failedAggregates > 0;
        }
    }

    public List<PendingRow> lockBatch(int batchSize) {
        return jdbc.query(SELECT_BATCH, (rs, i) -> new PendingRow(rs.getObject("id", UUID.class),
                rs.getString("aggregate_id"), rs.getString("event_type"), rs.getString("topic"),
                rs.getString("payload"), rs.getInt("retry_count")), batchSize);
    }

    public void markSent(UUID id) {
        jdbc.update(MARK_SENT, id);
    }

    /**
     * Ghi một lần lỗi của chính thông điệp: {@code retry_count + 1}, {@code last_error} (đã cắt còn 500 ký tự), tới
     * {@code maxRetries} thì {@code FAILED}.
     *
     * @return {@code true} khi dòng vừa thành {@code FAILED}
     */
    public boolean recordMessageError(UUID id, String error, int maxRetries) {
        String lastError = error.length() <= SendFailureClassifier.MAX_ERROR_LENGTH ? error
                : error.substring(0, SendFailureClassifier.MAX_ERROR_LENGTH);
        String status = jdbc.queryForObject(RECORD_MESSAGE_ERROR, String.class, lastError, maxRetries, id);
        return "FAILED".equals(status);
    }

    public HeldSummary countHeld() {
        Integer failedAggregates = jdbc.queryForObject(COUNT_FAILED_AGGREGATES, Integer.class);
        if (failedAggregates == null || failedAggregates == 0) {
            return new HeldSummary(0, 0, List.of());
        }
        Integer heldRows = jdbc.queryForObject(COUNT_HELD_ROWS, Integer.class);
        List<String> sample = jdbc.queryForList(SAMPLE_FAILED_AGGREGATES, String.class);
        return new HeldSummary(failedAggregates, heldRows == null ? 0 : heldRows, sample);
    }
}
