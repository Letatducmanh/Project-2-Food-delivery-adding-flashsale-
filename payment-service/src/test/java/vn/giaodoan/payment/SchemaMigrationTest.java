package vn.giaodoan.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Flyway tạo {@code payment_db} bằng {@code V1__init_schema.sql} lấy nguyên văn từ {@code database/payment-service}
 * (FR-030; Maven chép vào {@code db/migration}) và ngữ cảnh khởi động với {@code ddl-auto=validate}. Tính năng 010 không tạo
 * migration mới (research.md D144). Khi có entity {@code Payment} (T037), lớp này cũng kiểm entity khớp bảng.
 */
class SchemaMigrationTest extends PaymentIntegrationTest {

    @Test
    void migrationFileIsOnTheClasspath() {
        assertThat(new ClassPathResource("db/migration/V1__init_schema.sql").exists()).isTrue();
    }

    @Test
    void flywayAppliedExactlyV1Successfully() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0)).containsEntry("version", "1").containsEntry("success", true);
    }

    @Test
    void v1CreatesAllSixTables() {
        List<String> tables = jdbc.queryForList("SELECT table_name FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history' "
                + "ORDER BY table_name", String.class);

        assertThat(tables).containsExactly("outbox_events", "payment_transactions", "payments", "processed_events",
                "refunds", "vnpay_ipn_logs");
    }

    @Test
    void paymentsHasTheUniqueOrderConstraintUsedForInsertOnConflict() {
        // research.md D139: INSERT ... ON CONFLICT ON CONSTRAINT uq_payments_order DO NOTHING
        Integer count = jdbc.queryForObject("SELECT count(*) FROM information_schema.table_constraints "
                + "WHERE table_schema = 'public' AND table_name = 'payments' AND constraint_name = 'uq_payments_order' "
                + "AND constraint_type = 'UNIQUE'", Integer.class);

        assertThat(count).isEqualTo(1);
    }

    @Test
    void processedEventsHasEventIdAsPrimaryKey() {
        // research.md D137: INSERT ... ON CONFLICT (event_id) DO NOTHING
        List<String> keyColumns = jdbc.queryForList("SELECT k.column_name FROM information_schema.table_constraints c "
                + "JOIN information_schema.key_column_usage k ON k.constraint_name = c.constraint_name "
                + "AND k.table_schema = c.table_schema "
                + "WHERE c.table_schema = 'public' AND c.table_name = 'processed_events' "
                + "AND c.constraint_type = 'PRIMARY KEY'", String.class);

        assertThat(keyColumns).containsExactly("event_id");
    }
}
