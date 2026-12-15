package vn.giaodoan.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Ngữ cảnh khởi động với {@code ddl-auto=validate} trên V1 (thiết kế sẵn, không sửa) và V2 mới của 008 (data-model.md
 * mục 3): cột {@code orders.idempotency_key}, chỉ mục duy nhất có điều kiện {@code uq_orders_customer_idempotency} và chỉ
 * mục {@code idx_orders_merchant_status}. Maven chép V1, V2 từ {@code database/order-service} vào {@code db/migration}.
 */
class SchemaMigrationTest extends OrderIntegrationTest {

    @Test
    void migrationFilesAreOnTheClasspath() {
        assertThat(new ClassPathResource("db/migration/V1__init_schema.sql").exists()).isTrue();
        assertThat(new ClassPathResource("db/migration/V2__order_idempotency_and_merchant_index.sql").exists()).isTrue();
        assertThat(new ClassPathResource("db/migration/V3__order_request_fingerprint.sql").exists()).isTrue();
    }

    @Test
    void flywayAppliedV1ToV3Successfully() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT version, success FROM flyway_schema_history ORDER BY installed_rank");

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).get("version")).isEqualTo("1");
        assertThat(rows.get(1).get("version")).isEqualTo("2");
        assertThat(rows.get(2).get("version")).isEqualTo("3");
        assertThat(rows).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(true));
    }

    @Test
    void v2AddsANullableIdempotencyKeyOfSixtyFourCharacters() {
        Map<String, Object> column = jdbc.queryForMap("SELECT data_type, character_maximum_length::int AS length, "
                + "is_nullable FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'orders' "
                + "AND column_name = 'idempotency_key'");

        assertThat(column).containsEntry("data_type", "character varying")
                .containsEntry("length", 64)
                .containsEntry("is_nullable", "YES");
    }

    @Test
    void v3AddsANullableRequestFingerprintOfSixtyFourCharacters() {
        Map<String, Object> column = jdbc.queryForMap("SELECT data_type, character_maximum_length::int AS length, "
                + "is_nullable FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'orders' "
                + "AND column_name = 'request_fingerprint'");

        assertThat(column).containsEntry("data_type", "character varying")
                .containsEntry("length", 64)
                .containsEntry("is_nullable", "YES");
    }

    @Test
    void v2AddsTheTwoIndexes() {
        assertThat(indexDefinition("uq_orders_customer_idempotency"))
                .contains("UNIQUE")
                .contains("(customer_id, idempotency_key)")
                .contains("WHERE (idempotency_key IS NOT NULL)");
        assertThat(indexDefinition("idx_orders_merchant_status"))
                .doesNotContain("UNIQUE")
                .contains("(merchant_id, status, created_at)");
        // Chỉ mục của V1 vẫn còn: V2 chỉ thêm
        assertThat(indexDefinition("idx_orders_customer_created")).contains("customer_id");
        assertThat(indexDefinition("uq_orders_code")).contains("UNIQUE");
    }

    @Test
    void sameCustomerAndSameKeyTwiceViolatesTheUniqueIndex() {
        insertOrder("DH2612070001", 7L, "key-0000001");

        assertThatThrownBy(() -> insertOrder("DH2612070002", 7L, "key-0000001"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_orders_customer_idempotency");
    }

    @Test
    void theSameKeyForTwoCustomersAndNullKeysAreAllowed() {
        insertOrder("DH2612070001", 7L, "key-0000001");
        insertOrder("DH2612070002", 8L, "key-0000001");
        insertOrder("DH2612070003", 7L, null);
        insertOrder("DH2612070004", 7L, null);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class)).isEqualTo(4);
    }

    private void insertOrder(String code, long customerId, String idempotencyKey) {
        jdbc.update("INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id, "
                + "payment_method, status, recipient_name, recipient_phone, delivery_street, delivery_ward, "
                + "delivery_province, subtotal, shipping_fee, total_amount, idempotency_key) "
                + "VALUES (?, ?, 144, 'Quán thử', 77, 'COD', 'PENDING_CONFIRMATION', 'Nguyễn Văn A', '0901234567', "
                + "'12 Lý Thường Kiệt', 'Phường Hàng Bài', 'Hà Nội', 90000, 15000, 105000, ?)",
                code, customerId, idempotencyKey);
    }

    private String indexDefinition(String indexName) {
        List<String> definitions = jdbc.queryForList(
                "SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' AND indexname = ?", String.class,
                indexName);
        assertThat(definitions).as("chỉ mục " + indexName).hasSize(1);
        return definitions.get(0);
    }
}
