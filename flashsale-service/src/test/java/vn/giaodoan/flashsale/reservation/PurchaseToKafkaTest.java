package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.flashsale.outbox.OutboxRelay;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.KafkaTestSupport;
import vn.giaodoan.flashsale.support.KafkaTestSupport.Message;

/**
 * Từ lượt mua tới topic (tính năng 014, T081; US3-2, SC-007, SC-008): mỗi lượt giữ đúng một thông điệp
 * {@code FlashSaleReserved} khớp hợp đồng; Kafka ngừng thì mua vẫn {@code 201}, không bước nào của yêu cầu gọi Kafka, và sự
 * kiện tới nơi khi Kafka trở lại.
 */
@TestPropertySource(properties = "spring.kafka.admin.auto-create=true")
class PurchaseToKafkaTest extends FlashSaleIntegrationTest {

    private static final KafkaContainer KAFKA = KafkaTestSupport.pausable();

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @MockitoSpyBean
    private KafkaTemplate<?, ?> kafkaTemplate;

    @Autowired
    private OutboxRelay relay;

    private long itemId;
    private boolean paused;

    @BeforeEach
    void oneItem() {
        itemId = loadedItem(activeSession(), 901, 10, 2, null);
    }

    @AfterEach
    void resumeKafka() {
        if (paused) {
            KafkaTestSupport.unpause(KAFKA);
            paused = false;
        }
    }

    /** Mua 2 suất qua API; trả mã giữ chỗ. */
    private String buy(long customer) throws Exception {
        MockHttpServletResponse response = mvc.perform(asCustomer(customer, json(post("/reservations"),
                body("itemId", itemId, "quantity", 2, "recipientName", "Nguyễn Văn A", "recipientPhone", "0901234567",
                        "deliveryStreet", "12 Lê Lợi", "deliveryWard", "Bến Nghé", "deliveryProvince",
                        "TP. Hồ Chí Minh")))).andReturn().getResponse();
        String content = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(response.getStatus()).as(content).isEqualTo(201);
        return JSON.readTree(content).get("reservationId").asString();
    }

    private String outboxStatus(String reservationId) {
        return jdbc.queryForObject("SELECT status FROM outbox_events WHERE aggregate_id = ?", String.class,
                reservationId);
    }

    /** Mọi thông điệp của khóa, chờ thêm sau bản đầu tiên để bản thừa (nếu có) kịp hiện ra. */
    private List<Message> messagesOf(String key) {
        long[] firstSeen = {0};
        return KafkaTestSupport.read(KAFKA, "flashsale-events", Duration.ofSeconds(15), all -> {
            if (firstSeen[0] == 0 && all.stream().anyMatch(m -> key.equals(m.key()))) {
                firstSeen[0] = System.nanoTime();
            }
            return firstSeen[0] != 0 && System.nanoTime() - firstSeen[0] > Duration.ofSeconds(2).toNanos();
        }).stream().filter(m -> key.equals(m.key())).toList();
    }

    @Test
    void aPurchaseBecomesExactlyOneMessageThatFollowsTheContract() throws Exception {
        String reservationId = buy(501);

        relay.runOnce();
        relay.runOnce();

        assertThat(messagesOf(reservationId)).singleElement().satisfies(message -> {
            JsonNode event = JSON.readTree(message.value());
            assertThat(event.propertyNames()).containsExactlyInAnyOrder("eventId", "eventType", "occurredAt",
                    "reservationId", "customerId", "itemId", "sessionId", "dishId", "dishName", "dishImageUrl",
                    "restaurantId", "restaurantName", "merchantId", "originalPrice", "salePrice", "quantity",
                    "expiresAt", "recipientName", "recipientPhone", "deliveryStreet", "deliveryWard",
                    "deliveryProvince", "deliveryNote");
            assertThat(event.get("eventType").asString()).isEqualTo("FlashSaleReserved");
            assertThat(event.get("reservationId").asString()).isEqualTo(reservationId);
            assertThat(event.get("customerId").asLong()).isEqualTo(501);
            assertThat(event.get("itemId").asLong()).isEqualTo(itemId);
            assertThat(event.get("quantity").asInt()).isEqualTo(2);
            assertThat(event.get("salePrice").asLong()).isEqualTo(30_000);
            assertThat(event.get("recipientPhone").asString()).isEqualTo("0901234567");
            assertThat(event.get("deliveryProvince").asString()).isEqualTo("TP. Hồ Chí Minh");
            assertThat(event.get("deliveryNote").isNull()).isTrue();
        });
        assertThat(outboxStatus(reservationId)).isEqualTo("SENT");
    }

    @Test
    void whileKafkaIsDownPurchasesSucceedWithoutTouchingItAndTheEventArrivesLater() throws Exception {
        KafkaTestSupport.pause(KAFKA);
        paused = true;
        // bỏ lời gọi khởi tạo của Spring lúc dựng ngữ cảnh, chỉ xét yêu cầu mua
        clearInvocations(kafkaTemplate);

        String reservationId = buy(502);

        verifyNoInteractions(kafkaTemplate);
        assertThat(outboxStatus(reservationId)).isEqualTo("PENDING");

        resumeKafka();
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!"SENT".equals(outboxStatus(reservationId)) && System.nanoTime() < deadline) {
            relay.runOnce();
        }
        assertThat(outboxStatus(reservationId)).isEqualTo("SENT");
        assertThat(messagesOf(reservationId)).hasSize(1);
    }
}
