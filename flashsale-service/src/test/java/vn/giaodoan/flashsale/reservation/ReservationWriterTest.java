package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Giao dịch ghi của đường mua trên PostgreSQL 16 THẬT (tính năng 014, T014; US1-14, US1-15, US1-17, FR-107, FR-108;
 * research.md D209). Đây là test đỏ của đột biến S4, S6, S7, S8.
 */
class ReservationWriterTest extends FlashSaleIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final Instant NOW = Instant.parse("2030-01-03T05:00:00.250Z");

    @Autowired
    private ReservationWriter writer;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private FlashSaleProperties properties;

    private long sessionWithStatus(String status) {
        return fixtures.insertSession("Trưa", NOW.minusSeconds(3600), NOW.plusSeconds(3600), status);
    }

    private long approvedItem(long sessionId) {
        return fixtures.insertApprovedItem(sessionId, 901, 10, 3, "https://example.com/bun.jpg");
    }

    private static PurchaseRequest request(long itemId, int quantity) {
        return new PurchaseRequest(itemId, quantity, "Nguyễn Văn A", "0901234567", "12 Lê Lợi", "Bến Nghé",
                "TP. Hồ Chí Minh", null);
    }

    private List<Map<String, Object>> reservations() {
        return jdbc.queryForList("SELECT * FROM flash_sale_reservations ORDER BY created_at");
    }

    private Instant instantOf(String column, Object reservationId) {
        return jdbc.queryForObject("SELECT " + column + " FROM flash_sale_reservations WHERE id = ?",
                OffsetDateTime.class, reservationId).toInstant();
    }

    private void assertNothingWritten(long itemId) {
        assertThat(fixtures.reservationCount(itemId)).isZero();
        assertThat(fixtures.soldQuantity(itemId)).isZero();
        assertThat(fixtures.outboxCount()).isZero();
    }

    private void assertRefused(ReservationWriter target, long itemId, ErrorCode code) {
        assertThatThrownBy(() -> target.write(CUSTOMER, request(itemId, 1), NOW))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.code()).isEqualTo(code));
    }

    @Test
    void aSuccessWritesTheReservationTheSoldQuantityAndExactlyOneOutboxRow() {
        long itemId = approvedItem(sessionWithStatus("ACTIVE"));
        int versionBefore = fixtures.itemVersion(itemId);

        ReservationWriter.Reservation result = writer.write(CUSTOMER, request(itemId, 2), NOW);

        assertThat(reservations()).singleElement().satisfies(row -> {
            assertThat(row.get("id")).isEqualTo(result.reservationId());
            assertThat(row.get("item_id")).isEqualTo(itemId);
            assertThat(row.get("customer_id")).isEqualTo(CUSTOMER);
            assertThat(row.get("unit_price")).isEqualTo(30000L);
            assertThat(row.get("quantity")).isEqualTo(2);
            assertThat(row.get("status")).isEqualTo("RESERVED");
        });
        assertThat(instantOf("created_at", result.reservationId())).isEqualTo(NOW);
        assertThat(instantOf("expires_at", result.reservationId())).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(result).isEqualTo(new ReservationWriter.Reservation(result.reservationId(), itemId, 2, 30000,
                "RESERVED", NOW.plus(Duration.ofMinutes(5)), NOW));
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
        assertThat(fixtures.itemVersion(itemId)).isEqualTo(versionBefore);
        assertThat(fixtures.outboxCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"SCHEDULED, SESSION_NOT_STARTED", "ENDED, SESSION_ENDED", "CANCELLED, SESSION_ENDED"})
    void aSessionThatIsNotActiveIsRefusedAndNothingIsWritten(String status, ErrorCode code) {
        long itemId = approvedItem(sessionWithStatus(status));

        assertRefused(writer, itemId, code);

        assertNothingWritten(itemId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "REJECTED", "REMOVED"})
    void anItemThatIsNotApprovedIsRefusedAndNothingIsWritten(String status) {
        long itemId = fixtures.insertItem(sessionWithStatus("ACTIVE"), 901, 144, 77, 10, status);

        assertRefused(writer, itemId, ErrorCode.ITEM_WITHDRAWN);

        assertNothingWritten(itemId);
    }

    @Test
    void anItemThatDoesNotExistIsNotFound() {
        assertRefused(writer, 999_999, ErrorCode.ITEM_NOT_FOUND);
    }

    @Test
    void aFailingOutboxInsertLeavesNoReservationAndNoSoldQuantity() {
        long itemId = approvedItem(sessionWithStatus("ACTIVE"));
        jdbc.execute("""
                CREATE FUNCTION test_fail_outbox() RETURNS trigger LANGUAGE plpgsql AS
                $$ BEGIN RAISE EXCEPTION 'test: outbox hỏng'; END $$""");
        jdbc.execute("""
                CREATE TRIGGER test_fail_outbox BEFORE INSERT ON outbox_events
                FOR EACH ROW EXECUTE FUNCTION test_fail_outbox()""");
        try {
            assertThatThrownBy(() -> writer.write(CUSTOMER, request(itemId, 2), NOW))
                    .isInstanceOf(DataAccessException.class);

            assertNothingWritten(itemId);
        } finally {
            jdbc.execute("DROP TRIGGER test_fail_outbox ON outbox_events");
            jdbc.execute("DROP FUNCTION test_fail_outbox()");
        }
    }

    private ReservationWriter writerHolding(Duration hold) {
        FlashSaleProperties changed = new FlashSaleProperties(properties.lifecycle(), properties.publicView(),
                properties.paging(), new FlashSaleProperties.Purchase(hold, properties.purchase().maxConcurrent(),
                        properties.purchase().readback()));
        return new ReservationWriter(jdbc, transactionManager, jsonMapper, changed);
    }

    @Test
    void aNewHoldPeriodAppliesToNewReservationsOnly() {
        long itemId = approvedItem(sessionWithStatus("ACTIVE"));
        ReservationWriter.Reservation first = writer.write(CUSTOMER, request(itemId, 1), NOW);

        ReservationWriter.Reservation second = writerHolding(Duration.ofSeconds(90))
                .write(CUSTOMER + 1, request(itemId, 1), NOW);

        assertThat(second.expiresAt()).isEqualTo(NOW.plusSeconds(90));
        assertThat(instantOf("expires_at", second.reservationId())).isEqualTo(NOW.plusSeconds(90));
        assertThat(instantOf("expires_at", first.reservationId())).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
    }

    @Test
    void subMillisecondTimeGivesOneExpiryInTheResultTheEventAndTheRow() {
        long itemId = approvedItem(sessionWithStatus("ACTIVE"));
        Instant now = Instant.parse("2030-01-03T05:00:00.123456789Z");

        ReservationWriter.Reservation result = writer.write(CUSTOMER, request(itemId, 1), now);

        Instant expected = Instant.parse("2030-01-03T05:05:00.123Z");
        assertThat(result.expiresAt()).isEqualTo(expected);
        assertThat(result.createdAt()).isEqualTo(Instant.parse("2030-01-03T05:00:00.123Z"));
        assertThat(instantOf("expires_at", result.reservationId())).isEqualTo(expected);
        assertThat(fixtures.outboxRows()).singleElement().satisfies(row -> assertThat(Instant
                .parse(jsonMapper.readTree((String) row.get("payload")).get("expiresAt").asString()))
                .isEqualTo(expected));
    }

    // ----- UPDATE 0 dòng mà đọc lại thấy phiên ACTIVE và món APPROVED: chạy lại đúng một lần -----

    /** Đếm số lần chạy {@code UPDATE} và chen một việc vào ngay trước câu đọc trạng thái. */
    private final class InterceptingJdbcTemplate extends JdbcTemplate {

        private final AtomicInteger updates = new AtomicInteger();
        private final Runnable beforeStatusRead;
        private final String fakeStatusRead;

        private InterceptingJdbcTemplate(Runnable beforeStatusRead, String fakeStatusRead) {
            super(dataSource);
            this.beforeStatusRead = beforeStatusRead;
            this.fakeStatusRead = fakeStatusRead;
        }

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
            if (sql.stripLeading().startsWith("UPDATE flash_sale_items")) {
                updates.incrementAndGet();
            }
            if (sql.stripLeading().startsWith("SELECT s.status")) {
                beforeStatusRead.run();
                if (fakeStatusRead != null) {
                    return super.query(fakeStatusRead, rowMapper);
                }
            }
            return super.query(sql, rowMapper, args);
        }
    }

    private void openTheSessionOnAnotherConnection(long sessionId) {
        // kết nối riêng, ngoài giao dịch của test và của writer
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE flash_sale_sessions SET status = 'ACTIVE' WHERE id = " + sessionId);
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    void aSessionOpenedBetweenTheUpdateAndTheStatusReadIsRetriedExactlyOnce() {
        long sessionId = sessionWithStatus("SCHEDULED");
        long itemId = approvedItem(sessionId);
        InterceptingJdbcTemplate intercepting = new InterceptingJdbcTemplate(
                () -> openTheSessionOnAnotherConnection(sessionId), null);

        ReservationWriter.Reservation result = new ReservationWriter(intercepting, transactionManager, jsonMapper,
                properties).write(CUSTOMER, request(itemId, 1), NOW);

        assertThat(intercepting.updates).hasValue(2);
        assertThat(result.itemId()).isEqualTo(itemId);
        assertThat(fixtures.reservationCount(itemId)).isEqualTo(1);
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(1);
        assertThat(fixtures.outboxCount()).isEqualTo(1);
    }

    @Test
    void stillNoRowAfterTheRetryIsUnavailableAndNothingIsWritten() {
        long itemId = approvedItem(sessionWithStatus("SCHEDULED"));
        InterceptingJdbcTemplate intercepting = new InterceptingJdbcTemplate(() -> {
        }, "SELECT 'ACTIVE' AS session_status, 'APPROVED' AS item_status");

        assertRefused(new ReservationWriter(intercepting, transactionManager, jsonMapper, properties), itemId,
                ErrorCode.RESERVATION_UNAVAILABLE);

        assertThat(intercepting.updates).hasValue(2);
        assertNothingWritten(itemId);
    }
}
