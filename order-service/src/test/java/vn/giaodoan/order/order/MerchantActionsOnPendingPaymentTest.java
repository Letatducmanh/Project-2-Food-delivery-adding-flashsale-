package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Quán không xử lý được đơn chưa thanh toán (tasks.md T033; research.md D156, FR-165): {@code confirm} và {@code reject}
 * đơn {@code PENDING_PAYMENT} là {@code 409 INVALID_STATUS_TRANSITION}; đơn đó không có trong danh sách chờ xác nhận.
 */
class MerchantActionsOnPendingPaymentTest extends OrderIntegrationTest {

    private static final long OWNER = 77;
    private static final Identity ME = asMerchant(OWNER);
    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");

    private PaymentOrderFixtures fixtures;

    @BeforeEach
    void fixedClock() {
        clock.setInstant(T0.plusSeconds(60));
        fixtures = new PaymentOrderFixtures(jdbc);
    }

    private long insert(String status) {
        return fixtures.insert(PaymentOrderFixtures.order().merchant(OWNER).status(status).createdAt(T0));
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    @Test
    void confirmingAPendingPaymentOrderIs409() {
        long id = insert("PENDING_PAYMENT");

        Response response = call("POST", "/merchant/orders/" + id + "/confirm", ME);

        assertThat(response.status()).as(response.text()).isEqualTo(409);
        assertThat(response.json().get("code").asString()).isEqualTo("INVALID_STATUS_TRANSITION");
        assertThat(response.json().get("details").get("currentStatus").asString()).isEqualTo("PENDING_PAYMENT");
        assertThat(row(id)).containsEntry("status", "PENDING_PAYMENT").containsEntry("version", 0);
    }

    @Test
    void rejectingAPendingPaymentOrderIs409() {
        long id = insert("PENDING_PAYMENT");

        Response response = postJson("/merchant/orders/" + id + "/reject", ME, "{\"reason\":\"Hết nguyên liệu\"}");

        assertThat(response.status()).as(response.text()).isEqualTo(409);
        assertThat(response.json().get("code").asString()).isEqualTo("INVALID_STATUS_TRANSITION");
        assertThat(row(id)).containsEntry("status", "PENDING_PAYMENT").containsEntry("version", 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"start-preparing", "start-delivering", "complete"})
    void theLaterStepsOfAPendingPaymentOrderAreAlso409(String action) {
        long id = insert("PENDING_PAYMENT");

        Response response = call("POST", "/merchant/orders/" + id + "/" + action, ME);

        assertThat(response.status()).as(response.text()).isEqualTo(409);
        assertThat(row(id)).containsEntry("status", "PENDING_PAYMENT");
    }

    @Test
    void nothingIsWrittenWhenTheMerchantTriesAPendingPaymentOrder() {
        long id = insert("PENDING_PAYMENT");

        call("POST", "/merchant/orders/" + id + "/confirm", ME);
        postJson("/merchant/orders/" + id + "/reject", ME, "{\"reason\":\"x\"}");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?", Integer.class,
                id)).isEqualTo(1);
    }

    @Test
    void aPendingPaymentOrderIsNotInThePendingList() {
        long waiting = insert("PENDING_PAYMENT");
        long confirmable = fixtures.insert(PaymentOrderFixtures.order().cod().merchant(OWNER)
                .status("PENDING_CONFIRMATION").createdAt(T0).confirmDeadline(T0.plusSeconds(420)));

        JsonNode page = get("/merchant/orders/pending", ME).json();

        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(order -> ids.add(order.get("id").asLong()));
        assertThat(ids).containsExactly(confirmable).doesNotContain(waiting);
    }
}
