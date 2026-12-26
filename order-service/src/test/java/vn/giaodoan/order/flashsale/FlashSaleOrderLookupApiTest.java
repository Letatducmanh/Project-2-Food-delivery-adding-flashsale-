package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Đường đọc nội bộ theo mã giữ chỗ, cho job dự phòng của flashsale-service (tính năng 015, T043; FR-112; research.md D236;
 * contracts/order-internal-api.md). Không cần danh tính.
 */
class FlashSaleOrderLookupApiTest extends OrderIntegrationTest {

    private static final String PATH = "/internal/flash-sale-orders";

    private OrderFixtures fixtures;

    @BeforeEach
    void newFixtures() {
        fixtures = new OrderFixtures(jdbc);
    }

    /** Đơn {@code FLASH_SALE} của một lượt giữ, ở trạng thái cho trước; {@code cancelReason} chỉ với {@code CANCELLED}. */
    private long flashSaleOrder(UUID reservationId, String status, String cancelReason) {
        boolean cancelled = "CANCELLED".equals(status);
        long id = fixtures.insert(OrderFixtures.order().status(cancelled ? "CANCELLED" : "PENDING_CONFIRMATION"));
        jdbc.update("UPDATE orders SET order_type = 'FLASH_SALE', payment_method = 'VNPAY', status = ?, "
                + "cancel_reason = ?, flash_sale_reservation_id = ? WHERE id = ?", status, cancelReason, reservationId,
                id);
        return id;
    }

    private static String query(List<String> ids) {
        return PATH + "?" + ids.stream().map(id -> "reservationIds=" + id).collect(Collectors.joining("&"));
    }

    private JsonNode orders(String... ids) {
        Response response = get(query(List.of(ids)), anonymous());
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().propertyNames()).containsExactly("orders");
        return response.json().get("orders");
    }

    private static void assertFound(JsonNode element, UUID reservationId, long orderId, String status,
            String cancelReason) {
        assertThat(element.propertyNames()).containsExactlyInAnyOrder("reservationId", "found", "orderId", "status",
                "cancelReason");
        assertThat(element.get("reservationId").asString()).isEqualTo(reservationId.toString());
        assertThat(element.get("found").asBoolean()).isTrue();
        assertThat(element.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(element.get("status").asString()).isEqualTo(status);
        assertThat(element.get("cancelReason").isNull() ? null : element.get("cancelReason").asString())
                .isEqualTo(cancelReason);
    }

    private static void assertNotFound(JsonNode element, UUID reservationId) {
        assertThat(element.propertyNames()).containsExactlyInAnyOrder("reservationId", "found", "orderId", "status",
                "cancelReason");
        assertThat(element.get("reservationId").asString()).isEqualTo(reservationId.toString());
        assertThat(element.get("found").asBoolean()).isFalse();
        assertThat(element.get("orderId").isNull()).isTrue();
        assertThat(element.get("status").isNull()).isTrue();
        assertThat(element.get("cancelReason").isNull()).isTrue();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "PENDING_PAYMENT, -",
            "PENDING_CONFIRMATION, -",
            "CONFIRMED, -",
            "PREPARING, -",
            "DELIVERING, -",
            "COMPLETED, -",
            "CANCELLED, PAYMENT_TIMEOUT",
            "CANCELLED, CUSTOMER_CANCELLED"})
    void anOrderInAnyStatusIsReportedWithItsStatusAndCancelReason(String status, String cancelReason) {
        UUID reservationId = UUID.randomUUID();
        long orderId = flashSaleOrder(reservationId, status, cancelReason);

        JsonNode orders = orders(reservationId.toString());

        assertThat(orders.size()).isEqualTo(1);
        assertFound(orders.get(0), reservationId, orderId, status, cancelReason);
    }

    @Test
    void everyAskedIdHasExactlyOneElementAndRepeatedIdsAreMerged() {
        UUID paid = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        UUID cancelled = UUID.randomUUID();
        long paidOrder = flashSaleOrder(paid, "CONFIRMED", null);
        long cancelledOrder = flashSaleOrder(cancelled, "CANCELLED", "PAYMENT_FAILED");
        flashSaleOrder(UUID.randomUUID(), "CONFIRMED", null);

        JsonNode orders = orders(paid.toString(), missing.toString(), cancelled.toString(), paid.toString(),
                missing.toString().toUpperCase());

        assertThat(orders.size()).isEqualTo(3);
        assertFound(orders.get(0), paid, paidOrder, "CONFIRMED", null);
        assertNotFound(orders.get(1), missing);
        assertFound(orders.get(2), cancelled, cancelledOrder, "CANCELLED", "PAYMENT_FAILED");
    }

    @Test
    void fiftyIdsAreAcceptedAndFiftyOneAreRefused() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            ids.add(UUID.randomUUID().toString());
        }
        assertThat(get(query(ids), anonymous()).json().get("orders").size()).isEqualTo(50);

        ids.add(UUID.randomUUID().toString());
        Response response = get(query(ids), anonymous());

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?reservationIds=", "?reservationIds=khong-phai-uuid", "?reservationIds=1-1-1-1-1",
            "?reservationIds=3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33&reservationIds=abc", "?other=1"})
    void aMissingOrMalformedParameterIs400(String suffix) {
        Response response = get(PATH + suffix, anonymous());

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }
}
