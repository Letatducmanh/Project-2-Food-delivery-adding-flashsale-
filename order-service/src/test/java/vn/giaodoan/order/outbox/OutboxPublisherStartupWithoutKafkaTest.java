package vn.giaodoan.order.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Khởi động khi không có Kafka (FR-008; T027 phần b): bộ lập lịch bật, tạo topic lúc khởi động bật như cấu hình chạy thật,
 * nhưng {@code spring.kafka.bootstrap-servers} trỏ tới cổng không có Kafka. Ngữ cảnh vẫn lên, đặt đơn COD trả {@code 201}
 * trong thời gian bình thường, dòng outbox ở {@code PENDING} với {@code retry_count = 0} (lỗi tạm thời không tính lượt).
 * Tách khỏi {@link OutboxPublisherScheduleTest} vì cần một ngữ cảnh khác (địa chỉ Kafka khác).
 */
@DirtiesContext
@TestPropertySource(properties = {
    "spring.kafka.bootstrap-servers=localhost:1",
    "spring.kafka.admin.auto-create=true",
    "app.outbox.publisher.enabled=true",
    "app.outbox.publisher.interval=1s"})
class OutboxPublisherStartupWithoutKafkaTest extends OrderIntegrationTest {

    @Test
    void theServiceStartsAndTakesOrdersWhileKafkaIsMissingAndTheEventWaitsAsPending() throws InterruptedException {
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000).putSellableDish(901, 144, "Bún chả", 45_000);
        Identity customer = asCustomer(501);
        Response added = postJson("/cart/items", customer, "{\"dishId\":901,\"quantity\":2,\"note\":null}");
        assertThat(added.status()).as(added.text()).isEqualTo(200);

        long begin = System.nanoTime();
        Response placed = postJson("/orders", customer, """
                {"paymentMethod":"COD","expectedTotal":105000,"recipientName":"Nguyễn Văn A",
                 "recipientPhone":"0901234567","deliveryStreet":"12 Lý Thường Kiệt","deliveryWard":"Phường Hàng Bài",
                 "deliveryProvince":"Hà Nội","deliveryNote":null}""", "Idempotency-Key", UUID.randomUUID().toString());
        Duration took = Duration.ofNanos(System.nanoTime() - begin);
        assertThat(placed.status()).as(placed.text()).isEqualTo(201);
        assertThat(took).as("thời gian đặt đơn khi không có Kafka").isLessThan(Duration.ofSeconds(3));
        String orderId = Long.toString(placed.json().get("id").asLong());

        // Đợi vài nhịp của bộ lập lịch (mỗi lần gửi chờ metadata tối đa max.block.ms = 5 giây)
        Thread.sleep(8_000);

        Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count, last_error FROM outbox_events"
                + " WHERE aggregate_id = ?", orderId);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("last_error")).isNull();
        System.out.println("[010] Không có Kafka: đặt đơn mất " + took.toMillis() + " ms");
    }
}
