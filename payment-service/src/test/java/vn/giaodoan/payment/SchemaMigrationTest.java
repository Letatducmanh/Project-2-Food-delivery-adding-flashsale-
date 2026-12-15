package vn.giaodoan.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import vn.giaodoan.payment.payment.Payment;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Flyway tạo {@code payment_db} bằng {@code V1__init_schema.sql} lấy nguyên văn từ {@code database/payment-service}
 * (FR-030; Maven chép vào {@code db/migration}) và ngữ cảnh khởi động với {@code ddl-auto=validate}. Tính năng 010 không tạo
 * migration mới (research.md D144). Ngữ cảnh khởi động với entity {@link Payment} và {@code ddl-auto=validate} nên
 * entity khớp bảng {@code payments} (T037).
 */
class SchemaMigrationTest extends PaymentIntegrationTest {

    @Autowired
    EntityManagerFactory entityManagerFactory;

    @Test
    void migrationFileIsOnTheClasspath() {
        assertThat(new ClassPathResource("db/migration/V1__init_schema.sql").exists()).isTrue();
    }

    @Test
    void flywayAppliedExactlyV1ToV4Successfully() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");

        // 011 thêm V2 và V3 (data-model.md mục 2), củng cố sau 011 thêm V4: đúng V1 đến V4, đều thành công, theo thứ tự
        assertThat(rows).hasSize(4);
        assertThat(rows.get(0)).containsEntry("version", "1").containsEntry("success", true);
        assertThat(rows.get(1)).containsEntry("version", "2").containsEntry("success", true);
        assertThat(rows.get(2)).containsEntry("version", "3").containsEntry("success", true);
        assertThat(rows.get(3)).containsEntry("version", "4").containsEntry("success", true);
    }

    @Test
    void refundsHasAnIndexOnPaymentIdCoveringEveryStatus() {
        // uq_refunds_active chỉ chứa PENDING/SUCCESS; hai truy vấn theo payment_id không lọc status (V3)
        List<String> definitions = jdbc.queryForList("SELECT indexdef FROM pg_indexes "
                + "WHERE schemaname = 'public' AND tablename = 'refunds' AND indexname = 'idx_refunds_payment'",
                String.class);

        assertThat(definitions).hasSize(1);
        assertThat(definitions.get(0)).endsWith("USING btree (payment_id)");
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

    @Test
    void thePaymentEntityIsValidatedAgainstThePaymentsTable() {
        // ddl-auto=validate chạy lúc khởi động ngữ cảnh: tới đây là entity đã khớp bảng; kiểm thêm entity có trong metamodel
        assertThat(entityManagerFactory.getMetamodel().entity(Payment.class).getName()).isEqualTo("Payment");
        assertThat(entityManagerFactory.getProperties()).containsEntry("hibernate.hbm2ddl.auto", "validate");
    }

    @Test
    void paymentTransactionsHasTheReconcileColumnsFromV4() {
        // Củng cố sau 011, việc 2: số lần đối soát (mặc định 0, không NULL) và lần đối soát gần nhất (có thể NULL)
        List<Map<String, Object>> columns = jdbc.queryForList("SELECT column_name, is_nullable, column_default "
                + "FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'payment_transactions' "
                + "AND column_name IN ('reconcile_attempts', 'last_reconciled_at') ORDER BY column_name");

        assertThat(columns).hasSize(2);
        assertThat(columns.get(0)).containsEntry("column_name", "last_reconciled_at").containsEntry("is_nullable", "YES");
        assertThat(columns.get(1)).containsEntry("column_name", "reconcile_attempts").containsEntry("is_nullable", "NO");
        assertThat(String.valueOf(columns.get(1).get("column_default"))).startsWith("0");
    }
}
