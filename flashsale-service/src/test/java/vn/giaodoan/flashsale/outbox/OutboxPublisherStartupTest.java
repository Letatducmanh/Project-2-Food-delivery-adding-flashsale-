package vn.giaodoan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.OutboxFixtures;
import vn.giaodoan.flashsale.support.OutboxKafkaIntegrationTest;

/**
 * Khởi động và lịch của bộ phát (tính năng 014, T078; FR-305, FR-306). {@code @DirtiesContext}: ngữ cảnh có bộ lập lịch phải
 * đóng ngay, không để nó chạy tiếp trên cơ sở dữ liệu dùng chung của các lớp khác.
 */
class OutboxPublisherStartupTest {

    /** Cấu hình như chạy thật, nhưng không có Kafka ở địa chỉ đó. */
    @Nested
    @DirtiesContext
    @TestPropertySource(properties = {"spring.kafka.bootstrap-servers=localhost:1",
            "spring.kafka.admin.auto-create=true", "app.outbox.publisher.enabled=true"})
    class WithoutKafka extends FlashSaleIntegrationTest {

        @Autowired
        private OutboxRelay relay;

        @Test
        void theServiceStartsSellsAndKeepsTheEventPending() throws Exception {
            long itemId = loadedItem(activeSession(), 901, 10, 1, null);

            long start = System.nanoTime();
            int status = mvc.perform(asCustomer(501, json(post("/reservations"), body("itemId", itemId, "quantity", 1,
                    "recipientName", "A", "recipientPhone", "0901234567", "deliveryStreet", "1", "deliveryWard", "B",
                    "deliveryProvince", "C")))).andReturn().getResponse().getStatus();
            assertThat(status).isEqualTo(201);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));

            // ít nhất một lượt phát thật đã lỗi (mỗi lượt chờ metadata tối đa 5 giây)
            assertThat(relay.runOnce().sent()).isZero();
            Thread.sleep(7_000);
            Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count, last_error FROM outbox_events");
            assertThat(row.get("status")).isEqualTo("PENDING");
            assertThat(((Number) row.get("retry_count")).intValue()).isZero();
            assertThat(row.get("last_error")).isNull();
        }
    }

    @Nested
    @DirtiesContext
    @TestPropertySource(properties = "app.outbox.publisher.enabled=true")
    class Scheduled extends OutboxKafkaIntegrationTest {

        @Test
        void theSchedulerPublishesWithoutBeingCalled() throws Exception {
            OutboxFixtures outbox = new OutboxFixtures(jdbc);
            List<UUID> ids = List.of(outbox.insertReserved(OutboxFixtures.newKey()),
                    outbox.insertSessionStarted(OutboxFixtures.newKey()));

            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (outbox.unsent() > 0 && System.nanoTime() < deadline) {
                Thread.sleep(200);
            }

            assertThat(ids).extracting(outbox::status).containsOnly("SENT");
        }
    }

    @Nested
    class Disabled extends OutboxKafkaIntegrationTest {

        @Autowired
        private ApplicationContext context;

        @Test
        void thePublisherCanBeSwitchedOff() throws Exception {
            OutboxFixtures outbox = new OutboxFixtures(jdbc);
            UUID id = outbox.insertReserved(OutboxFixtures.newKey());

            Thread.sleep(2_500);

            assertThat(context.getBeanNamesForType(OutboxPublisher.class)).isEmpty();
            assertThat(outbox.status(id)).isEqualTo("PENDING");
        }

        @Test
        void theTopicIsCreatedWithThreePartitions() throws Exception {
            try (Admin admin = Admin.create(Map.<String, Object>of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                    KAFKA.getBootstrapServers()))) {
                assertThat(admin.listTopics().names().get(20, TimeUnit.SECONDS)).contains("flashsale-events");
                assertThat(admin.describeTopics(List.of("flashsale-events")).allTopicNames().get(20, TimeUnit.SECONDS)
                        .get("flashsale-events").partitions()).hasSize(3);
            }
        }
    }
}
