package vn.giaodoan.flashsale.reconcile;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Câu lệnh của đối soát (tính năng 015; research.md D239; FR-301, FR-302, FR-305, FR-306). Mọi giờ do người gọi truyền vào,
 * không dùng {@code now()} của database.
 */
@Repository
class ReconciliationRepository {

    record SessionRef(long id, OffsetDateTime endAt) {
    }

    static final SessionRef BEFORE_FIRST = new SessionRef(0, Instant.EPOCH.atOffset(ZoneOffset.UTC));

    /** Món được bán trong phiên. */
    record Item(long id, int total) {
    }

    /** Số suất chưa hoàn kho của một món, và món đã từng có lượt giữ nào chưa. */
    record Held(long itemId, int activeCount, boolean everReserved) {
    }

    private static final String PAGE = """
            SELECT id, end_at FROM flash_sale_sessions
            WHERE status = 'ENDED' AND reconciled_at IS NULL AND end_at <= ? AND (end_at, id) > (?, ?)
            ORDER BY end_at, id
            LIMIT ?""";

    private static final String LOCK_SESSION = """
            SELECT id FROM flash_sale_sessions
            WHERE id = ? AND status = 'ENDED' AND reconciled_at IS NULL AND end_at <= ?
            FOR UPDATE SKIP LOCKED""";

    private static final String HAS_LINES = """
            SELECT EXISTS (SELECT 1 FROM flash_sale_reconciliations c
                JOIN flash_sale_items i ON i.id = c.item_id WHERE i.session_id = ?)""";

    private static final String HAS_PENDING = """
            SELECT EXISTS (SELECT 1 FROM flash_sale_reservations r
                JOIN flash_sale_items i ON i.id = r.item_id
                WHERE i.session_id = ? AND (r.status = 'RESERVED' OR r.expires_at > ?))""";

    // Khóa ở một câu riêng, trước câu tính tổng: gộp một câu thì tổng được đọc theo ảnh chụp cũ, trước khi chờ xong khóa
    private static final String LOCK_ITEMS = """
            SELECT id, total_quantity FROM flash_sale_items
            WHERE session_id = ? AND status IN ('APPROVED', 'REMOVED')
            ORDER BY id
            FOR NO KEY UPDATE""";

    private static final String HELD = """
            SELECT i.id,
                coalesce(sum(r.quantity) FILTER (WHERE r.status <> 'RELEASED'), 0) AS active_count,
                count(r.id) > 0 AS ever_reserved
            FROM flash_sale_items i LEFT JOIN flash_sale_reservations r ON r.item_id = i.id
            WHERE i.session_id = ?
            GROUP BY i.id""";

    private static final String ALL_ITEMS = "SELECT id FROM flash_sale_items WHERE session_id = ?";

    private static final String INSERT_LINE = """
            INSERT INTO flash_sale_reconciliations (item_id, total_quantity, redis_remaining, db_active_count, checked_at)
            VALUES (?, ?, ?, ?, ?)""";

    private static final String MARK = """
            UPDATE flash_sale_sessions SET reconciled_at = ? WHERE id = ? AND reconciled_at IS NULL""";

    private final JdbcTemplate jdbc;

    ReconciliationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Một trang phiên đủ tuổi, đi theo khóa {@code (end_at, id)} để phiên đang bị chặn không che phiên đứng sau. */
    List<SessionRef> page(OffsetDateTime endedBy, SessionRef after, int limit) {
        return jdbc.query(PAGE,
                (row, index) -> new SessionRef(row.getLong("id"), row.getObject("end_at", OffsetDateTime.class)),
                endedBy, after.endAt(), after.id(), limit);
    }

    /** Khóa dòng phiên và kiểm lại điều kiện; {@code false} nếu bản khác đang giữ hoặc đã xử lý xong. */
    boolean lock(long sessionId, OffsetDateTime endedBy) {
        return !jdbc.queryForList(LOCK_SESSION, Long.class, sessionId, endedBy).isEmpty();
    }

    boolean hasLines(long sessionId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(HAS_LINES, Boolean.class, sessionId));
    }

    /** Còn lượt {@code RESERVED}, hoặc còn lượt chưa qua hạn giữ chỗ. */
    boolean hasPending(long sessionId, Instant now) {
        return Boolean.TRUE.equals(
                jdbc.queryForObject(HAS_PENDING, Boolean.class, sessionId, now.atOffset(ZoneOffset.UTC)));
    }

    /** Khóa dòng các món được bán, cùng thứ tự khóa dòng món của đường mua và đường hoàn kho. */
    List<Item> lockItems(long sessionId) {
        return jdbc.query(LOCK_ITEMS,
                (row, index) -> new Item(row.getLong("id"), row.getInt("total_quantity")), sessionId);
    }

    Map<Long, Held> held(long sessionId) {
        return jdbc.query(HELD, (row, index) -> new Held(row.getLong("id"), row.getInt("active_count"),
                row.getBoolean("ever_reserved")), sessionId).stream()
                .collect(Collectors.toMap(Held::itemId, Function.identity()));
    }

    /** Mọi món của phiên, kể cả món không được bán: dùng để dọn khóa. */
    List<Long> itemIds(long sessionId) {
        return jdbc.queryForList(ALL_ITEMS, Long.class, sessionId);
    }

    void insertLine(long itemId, int total, int redisRemaining, int activeCount, Instant checkedAt) {
        jdbc.update(INSERT_LINE, itemId, total, redisRemaining, activeCount, checkedAt.atOffset(ZoneOffset.UTC));
    }

    void markReconciled(long sessionId, Instant at) {
        jdbc.update(MARK, at.atOffset(ZoneOffset.UTC), sessionId);
    }
}
