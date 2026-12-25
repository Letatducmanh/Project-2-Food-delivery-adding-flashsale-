package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.order.event.PaymentEventHandler;
import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Đơn Flash Sale trên các đường đọc đã có (tính năng 015, T019; A3; FR-120): khách thấy như đơn thường, quán chỉ thấy sau
 * khi đã trả, và phản hồi có ĐÚNG tập khóa của đơn thường.
 */
class FlashSaleOrderViewsTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

    @Autowired
    private FlashSaleOrderService service;
    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private PaymentEventHandler payments;

    private long flashSale;
    private long ordinary;

    @BeforeEach
    void twoOrders() {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
        service.process(FlashSaleEventFixtures.TOPIC, FlashSaleEventFixtures.reserved().json());
        flashSale = jdbc.queryForObject("SELECT id FROM orders WHERE order_type = 'FLASH_SALE'", Long.class);
        ordinary = new PaymentOrderFixtures(jdbc)
                .insert(PaymentOrderFixtures.order().createdAt(NOW).paymentDeadline(NOW.plusSeconds(300)));
    }

    private void pay(long orderId) {
        processor.process("payment-events", "{\"eventId\":\"" + UUID.randomUUID()
                + "\",\"eventType\":\"PaymentCompleted\",\"orderId\":" + orderId + ",\"paidAt\":\"" + NOW + "\"}",
                payments);
    }

    private static List<String> keys(JsonNode node) {
        List<String> keys = new ArrayList<>();
        node.propertyNames().forEach(keys::add);
        return keys;
    }

    private JsonNode json(String path, Identity who) {
        Response response = get(path, who);
        assertThat(response.status()).as(path).isEqualTo(200);
        return response.json();
    }

    /** Phần tử có mã {@code id} của một trang danh sách, hoặc {@code null}. */
    private JsonNode inList(String path, Identity who, long id) {
        for (JsonNode element : json(path, who).get("content")) {
            if (element.get("id").asLong() == id) {
                return element;
            }
        }
        return null;
    }

    private void assertSameKeys(JsonNode flash, JsonNode normal) {
        assertThat(flash).isNotNull();
        assertThat(normal).isNotNull();
        assertThat(keys(flash)).containsExactlyElementsOf(keys(normal)).doesNotContain("reservationId", "orderType");
    }

    @Test
    void theCustomerSeesItInTheListAndTheDetailWithTheSameKeysAsAnOrdinaryOrder() {
        assertSameKeys(inList("/orders", asCustomer(501), flashSale), inList("/orders", asCustomer(501), ordinary));
        JsonNode flash = json("/orders/" + flashSale, asCustomer(501));
        JsonNode normal = json("/orders/" + ordinary, asCustomer(501));
        assertSameKeys(flash, normal);
        assertSameKeys(flash.get("items").get(0), normal.get("items").get(0));
        assertThat(flash.get("totalAmount").asLong()).isEqualTo(75_000);
    }

    @Test
    void theRestaurantSeesItOnlyAfterItHasBeenPaid() {
        assertThat(inList("/merchant/orders/pending", asMerchant(77), flashSale)).isNull();

        pay(flashSale);
        pay(ordinary);

        assertSameKeys(inList("/merchant/orders/pending", asMerchant(77), flashSale),
                inList("/merchant/orders/pending", asMerchant(77), ordinary));
        assertThat(postJson("/merchant/orders/" + flashSale + "/confirm", asMerchant(77), "").status())
                .isEqualTo(200);
        assertThat(inList("/merchant/orders/in-progress", asMerchant(77), flashSale)).isNotNull();
        assertSameKeys(json("/merchant/orders/" + flashSale, asMerchant(77)),
                json("/merchant/orders/" + ordinary, asMerchant(77)));
    }
}
