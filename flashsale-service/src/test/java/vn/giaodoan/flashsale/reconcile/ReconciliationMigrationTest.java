package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import vn.giaodoan.flashsale.support.FlashSaleFixtures;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * {@code V2} chạy trên cơ sở dữ liệu ĐÃ CÓ dữ liệu ở {@code V1} (tính năng 015, T085; research.md D238; FR-305, US3-10).
 * Mỗi lần chạy tạo một database riêng trong container, nên không đụng database của các test khác.
 */
class ReconciliationMigrationTest extends FlashSaleIntegrationTest {

    private static final String SCRIPTS = "filesystem:../database/flashsale-service";

    private static final Instant BASE = Instant.parse("2030-01-03T05:00:00Z");

    @Autowired
    private Environment environment;

    @Test
    void v2MarksOnlyTheSessionsThatHadAlreadyEnded() {
        String database = "recon_v1_" + System.nanoTime();
        jdbc.execute("CREATE DATABASE " + database);
        String url = postgresJdbcUrl().replaceFirst("(//[^/]+/)[^?]+", "$1" + database);
        String user = environment.getRequiredProperty("spring.datasource.username");
        String password = environment.getRequiredProperty("spring.datasource.password");
        JdbcTemplate old = new JdbcTemplate(new DriverManagerDataSource(url, user, password));

        Flyway.configure().dataSource(url, user, password).locations(SCRIPTS)
                .target(MigrationVersion.fromVersion("1")).load().migrate();
        FlashSaleFixtures data = new FlashSaleFixtures(old);
        long ended = session(data, "ENDED", 0);
        long active = session(data, "ACTIVE", 1);
        long scheduled = session(data, "SCHEDULED", 2);
        long cancelled = session(data, "CANCELLED", 3);
        long item = data.insertApprovedItem(ended, 901, 10, 5, null);
        old.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, expires_at,
                    created_at) VALUES (?, ?, 501, 30000, 2, 'RESERVED', ?, ?)""", UUID.randomUUID(), item,
                utc(BASE.plusSeconds(300)), utc(BASE));
        List<Map<String, Object>> sessionsBefore = sessions(old);
        List<Map<String, Object>> itemsBefore = old.queryForList("SELECT * FROM flash_sale_items ORDER BY id");
        List<Map<String, Object>> heldBefore = old.queryForList("SELECT * FROM flash_sale_reservations ORDER BY id");

        Flyway.configure().dataSource(url, user, password).locations(SCRIPTS).load().migrate();

        assertThat(old.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_name = 'flash_sale_sessions' AND column_name = 'reconciled_at'""", String.class))
                .containsExactly("reconciled_at");
        assertThat(old.queryForList("SELECT id FROM flash_sale_sessions WHERE reconciled_at IS NOT NULL", Long.class))
                .containsExactly(ended);
        assertThat(old.queryForList("SELECT id FROM flash_sale_sessions WHERE reconciled_at IS NULL ORDER BY id",
                Long.class)).containsExactly(active, scheduled, cancelled);
        assertThat(sessions(old)).isEqualTo(sessionsBefore);
        assertThat(old.queryForList("SELECT * FROM flash_sale_items ORDER BY id")).isEqualTo(itemsBefore);
        assertThat(old.queryForList("SELECT * FROM flash_sale_reservations ORDER BY id")).isEqualTo(heldBefore);
        assertThatThrownBy(() -> old.update("UPDATE flash_sale_sessions SET reconciled_at = now() WHERE id = ?", active))
                .rootCause().isInstanceOfSatisfying(SQLException.class,
                        cause -> assertThat(cause.getSQLState()).isEqualTo("23514"));
        assertThat(old.queryForList("""
                SELECT indexname FROM pg_indexes WHERE tablename = 'flash_sale_sessions'
                AND indexname = 'idx_flash_sale_sessions_unreconciled'""", String.class)).hasSize(1);
        assertThat(old.queryForObject("SELECT count(*) FROM flash_sale_reconciliations", Integer.class)).isZero();
    }

    /** Khung giờ tách nhau một giờ để không vướng {@code ex_flash_sale_sessions_overlap}. */
    private static long session(FlashSaleFixtures data, String status, int hour) {
        Instant start = BASE.plusSeconds(3600L * hour);
        return data.insertSession("Phiên " + status, start, start.plusSeconds(1800), status);
    }

    /** Các cột có từ {@code V1}; {@code reconciled_at} không nằm trong đây. */
    private static List<Map<String, Object>> sessions(JdbcTemplate from) {
        return from.queryForList("""
                SELECT id, name, start_at, end_at, status, cancel_reason, created_by, created_at, updated_at, version
                FROM flash_sale_sessions ORDER BY id""");
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
