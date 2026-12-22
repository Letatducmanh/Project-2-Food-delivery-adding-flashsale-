package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Các truy vấn nóng của bộ lập lịch và của đường công khai có dùng chỉ mục không (tasks.md T070; research.md D203; mẫu
 * {@code OrderExpiryQueryPlanTest} của order-service). Dữ liệu thử đủ lớn: {@value #ENDED} phiên {@code ENDED} và
 * {@value #CANCELLED} phiên {@code CANCELLED} (đa số bảng), rồi vài chục phiên {@code SCHEDULED}, một phiên
 * {@code ACTIVE}, cùng các đăng ký; sau đó {@code ANALYZE}.
 *
 * <p>Nếu kế hoạch cho thấy quét tuần tự thì test đỏ để ghi nhận số đo; KHÔNG thêm {@code V2} khi chưa có số đo và chưa hỏi
 * sinh viên (research.md D203).
 *
 * <p>Các câu {@code SELECT} dưới đây là hình dạng đúng của câu trong {@link LifecycleService#runOnce(Instant)} và của
 * {@code PublicSessionService}; giá trị thời gian viết thẳng thành hằng để {@code EXPLAIN} không cần tham số.
 */
class LifecycleQueryPlanTest extends FlashSaleIntegrationTest {

    static final int ENDED = 6_000;
    static final int CANCELLED = 800;
    private static final String STATUS_START_INDEX = "idx_flash_sale_sessions_status_start";
    private static final String ITEM_INDEX = "idx_flash_sale_items_session_status";
    private static final String NOW = "timestamptz '2030-01-01 00:00:00+00'";
    private static final String WINDOW_END = "timestamptz '2030-01-01 00:05:00+00'";

    private long firstScheduledId;

    @BeforeEach
    void seedLargeTables() {
        // phiên đã kết thúc: mỗi giờ một phiên từ 2020, không chồng nhau (ràng buộc không chồng giờ)
        jdbc.update("INSERT INTO flash_sale_sessions (name, start_at, end_at, status, created_by) SELECT 'Cũ ' || g,"
                + " timestamptz '2020-01-01 00:00:00+00' + g * interval '1 hour',"
                + " timestamptz '2020-01-01 00:30:00+00' + g * interval '1 hour', 'ENDED', 1"
                + " FROM generate_series(1, " + ENDED + ") g");
        // phiên đã hủy: ràng buộc không chồng giờ bỏ qua phiên CANCELLED; một nửa còn end_at ở tương lai
        jdbc.update("INSERT INTO flash_sale_sessions (name, start_at, end_at, status, cancel_reason, created_by)"
                + " SELECT 'Hủy ' || g, timestamptz '2029-06-01 00:00:00+00' + g * interval '1 hour',"
                + " timestamptz '2029-06-01 00:30:00+00' + g * interval '1 hour' + (g % 2) * interval '1 year',"
                + " 'CANCELLED', 'Hủy thử', 1 FROM generate_series(1, " + CANCELLED + ") g");
        // một phiên ACTIVE đang chạy và 40 phiên SCHEDULED trong tương lai
        jdbc.update("INSERT INTO flash_sale_sessions (name, start_at, end_at, status, created_by) VALUES"
                + " ('Đang chạy', timestamptz '2029-12-31 23:00:00+00', timestamptz '2030-01-01 01:00:00+00', 'ACTIVE', 1)");
        jdbc.update("INSERT INTO flash_sale_sessions (name, start_at, end_at, status, created_by) SELECT 'Sắp ' || g,"
                + " timestamptz '2030-02-01 00:00:00+00' + g * interval '1 hour',"
                + " timestamptz '2030-02-01 00:30:00+00' + g * interval '1 hour', 'SCHEDULED', 1"
                + " FROM generate_series(1, 40) g");
        firstScheduledId = jdbc.queryForObject(
                "SELECT min(id) FROM flash_sale_sessions WHERE status = 'SCHEDULED'", Long.class);
        // hai đăng ký ĐÃ DUYỆT và một đăng ký chờ cho mỗi phiên trong số 3000 phiên đầu, và cho mọi phiên SCHEDULED
        jdbc.update("INSERT INTO flash_sale_items (session_id, restaurant_id, restaurant_name, merchant_id, dish_id,"
                + " dish_name, original_price, sale_price, total_quantity, max_per_customer, status)"
                + " SELECT s.id, 144, 'Quán', 77, d, 'Món ' || d, 50000, 30000, 10, 1,"
                + " CASE WHEN d <= 2 THEN 'APPROVED' ELSE 'PENDING' END"
                + " FROM (SELECT id FROM flash_sale_sessions WHERE status IN ('ENDED', 'SCHEDULED') ORDER BY id"
                + " LIMIT 3040) s CROSS JOIN generate_series(1, 3) d");
        jdbc.execute("ANALYZE flash_sale_sessions");
        jdbc.execute("ANALYZE flash_sale_items");
    }

    private String plan(String select) {
        String text = String.join("\n", jdbc.queryForList("EXPLAIN " + select, String.class));
        System.out.println("[013] Kế hoạch cho: " + select + "\n" + text);
        return text;
    }

    private void assertUsesStatusStartIndex(String select) {
        String text = plan(select);
        assertThat(text).as("kế hoạch:\n%s", text).contains(STATUS_START_INDEX).doesNotContain("Seq Scan");
    }

    // ------------------------------------------------------------------ năm bước của bộ lập lịch (D191)

    @Test
    void closingActiveSessionsUsesTheStatusStartIndex() {
        assertUsesStatusStartIndex("SELECT id FROM flash_sale_sessions WHERE status = 'ACTIVE' AND end_at <= " + NOW
                + " ORDER BY start_at LIMIT 20");
    }

    @Test
    void closingLapsedScheduledSessionsUsesTheStatusStartIndex() {
        assertUsesStatusStartIndex("SELECT id FROM flash_sale_sessions WHERE status = 'SCHEDULED' AND end_at <= " + NOW
                + " ORDER BY start_at LIMIT 20");
    }

    @Test
    void openingDueSessionsUsesTheStatusStartIndex() {
        assertUsesStatusStartIndex("SELECT id FROM flash_sale_sessions WHERE status = 'SCHEDULED' AND start_at <= "
                + NOW + " AND end_at > " + NOW + " ORDER BY start_at LIMIT 20");
    }

    @Test
    void preloadingUpcomingSessionsUsesTheStatusStartIndex() {
        assertUsesStatusStartIndex("SELECT id FROM flash_sale_sessions WHERE status = 'SCHEDULED' AND start_at > " + NOW
                + " AND start_at <= " + WINDOW_END + " ORDER BY start_at LIMIT 20");
    }

    @Test
    void cleaningCancelledSessionsDoesNotScanTheWholeTable() {
        assertUsesStatusStartIndex("SELECT id FROM flash_sale_sessions WHERE status = 'CANCELLED' AND end_at > " + NOW
                + " ORDER BY end_at LIMIT 20");
    }

    // ------------------------------------------------------------------ đường công khai (D200)

    @Test
    void thePublicActiveListUsesTheStatusStartIndex() {
        assertUsesStatusStartIndex("SELECT id FROM flash_sale_sessions WHERE status = 'ACTIVE' ORDER BY start_at");
    }

    @Test
    void thePublicScheduledListUsesTheStatusStartIndex() {
        assertUsesStatusStartIndex(
                "SELECT id FROM flash_sale_sessions WHERE status = 'SCHEDULED' ORDER BY start_at LIMIT 10");
    }

    // ------------------------------------------------------------------ đăng ký theo phiên

    @Test
    void approvedRegistrationsOfOneSessionUseTheSessionStatusIndex() {
        String text = plan("SELECT id FROM flash_sale_items WHERE session_id = " + firstScheduledId
                + " AND status = 'APPROVED' ORDER BY id");
        assertThat(text).as("kế hoạch:\n%s", text).contains(ITEM_INDEX).doesNotContain("Seq Scan");
    }

    @Test
    void approvedRegistrationsOfSeveralSessionsUseTheSessionStatusIndex() {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM flash_sale_sessions WHERE status = 'SCHEDULED' ORDER BY start_at LIMIT 10", Long.class);
        String in = ids.toString().replace('[', '(').replace(']', ')');
        String text = plan("SELECT id FROM flash_sale_items WHERE session_id IN " + in + " AND status = 'APPROVED'");
        assertThat(text).as("kế hoạch:\n%s", text).contains(ITEM_INDEX).doesNotContain("Seq Scan");
    }
}
