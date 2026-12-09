package vn.giaodoan.order.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.order.support.KafkaTestSupport.Message;
import vn.giaodoan.order.support.OutboxKafkaIntegrationTest;

/**
 * Bộ lập lịch thật (FR-001, SC-001; research.md D132): bật {@code app.outbox.publisher.enabled} với nhịp 1 giây, đơn COD
 * đi hết vòng đời qua API của 008 → trong vòng 10 giây sau thao tác cuối mọi dòng outbox của đơn {@code SENT}, trên topic
 * đúng 4 sự kiện theo thứ tự. {@code @DirtiesContext}: đóng ngữ cảnh có bộ lập lịch sau lớp này, để nó không chạy tiếp trên
 * database dùng chung của các lớp test khác.
 */
@DirtiesContext
@TestPropertySource(properties = {"app.outbox.publisher.enabled=true", "app.outbox.publisher.interval=1s"})
class OutboxPublisherScheduleTest extends OutboxKafkaIntegrationTest {

    private static final long MERCHANT = 77;

    private void merchantStep(long orderId, String action) {
        Response response = call("POST", "/merchant/orders/" + orderId + "/" + action, asMerchant(MERCHANT));
        assertThat(response.status()).as(action + ": " + response.text()).isEqualTo(200);
    }

    @Test
    void theSchedulerPublishesTheWholeLifeOfACodOrderInOrderWithinTenSeconds() throws InterruptedException {
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", MERCHANT, 15_000)
                .putSellableDish(901, 144, "Bún chả", 45_000);
        Identity customer = asCustomer(501);
        Response added = postJson("/cart/items", customer, "{\"dishId\":901,\"quantity\":2,\"note\":null}");
        assertThat(added.status()).as(added.text()).isEqualTo(200);
        Response placed = postJson("/orders", customer, """
                {"paymentMethod":"COD","expectedTotal":105000,"recipientName":"Nguyễn Văn A",
                 "recipientPhone":"0901234567","deliveryStreet":"12 Lý Thường Kiệt","deliveryWard":"Phường Hàng Bài",
                 "deliveryProvince":"Hà Nội","deliveryNote":null}""", "Idempotency-Key", UUID.randomUUID().toString());
        assertThat(placed.status()).as(placed.text()).isEqualTo(201);
        long orderId = placed.json().get("id").asLong();

        merchantStep(orderId, "confirm");
        merchantStep(orderId, "start-preparing");
        merchantStep(orderId, "start-delivering");
        merchantStep(orderId, "complete");
        long lastStep = System.nanoTime();

        String key = Long.toString(orderId);
        long deadline = lastStep + Duration.ofSeconds(10).toNanos();
        int notSent = Integer.MAX_VALUE;
        while (System.nanoTime() < deadline) {
            notSent = jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?"
                    + " AND status <> 'SENT'", Integer.class, key);
            if (notSent == 0) {
                break;
            }
            Thread.sleep(200);
        }
        long tookMillis = Duration.ofNanos(System.nanoTime() - lastStep).toMillis();
        assertThat(notSent).as("dòng chưa SENT sau 10 giây").isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?", Integer.class, key))
                .isEqualTo(4);
        System.out.println("[010] Bộ lập lịch: 4 sự kiện SENT sau " + tookMillis + " ms kể từ thao tác cuối");

        List<Message> messages = readOrderEvents(Duration.ofSeconds(15),
                all -> all.stream().filter(m -> key.equals(m.key())).count() >= 4)
                .stream().filter(m -> key.equals(m.key())).toList();
        assertThat(messages).extracting(m -> JSON.readTree(m.value()).get("eventType").asString())
                .containsExactly("OrderCreated", "OrderConfirmed", "OrderDelivering", "OrderCompleted");
    }
}
