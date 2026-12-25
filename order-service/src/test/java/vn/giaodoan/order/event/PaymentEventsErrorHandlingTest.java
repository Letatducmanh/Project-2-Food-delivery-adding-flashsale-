package vn.giaodoan.order.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.AbstractMessageListenerContainer;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.kafka.KafkaContainer;

import vn.giaodoan.order.support.KafkaTestSupport;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Đặc trưng của bên nhận {@code payment-events} (tính năng 015, T013; research.md D229, FR-404): xanh TRƯỚC khi thêm bên
 * nhận thứ hai và phải vẫn xanh sau đó. Bộ chứa dùng đúng bean {@code paymentEventsErrorHandler}; lỗi tạm thời được thử
 * đúng 3 lần, cách nhau 1 giây (mặc định của {@code application.yml}), rồi vào topic thông điệp hỏng.
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "spring.kafka.admin.auto-create=true"})
@Import(PaymentEventsErrorHandlingTest.OwnKafka.class)
@DirtiesContext
class PaymentEventsErrorHandlingTest extends OrderIntegrationTest {

    private static final String TOPIC = "payment-events";
    private static final String DLT = "payment-events.order-service.DLT";

    @TestConfiguration(proxyBeanMethods = false)
    static class OwnKafka {

        @Bean(destroyMethod = "stop")
        KafkaContainer ownKafka() {
            return KafkaTestSupport.newContainer();
        }

        @Bean
        DynamicPropertyRegistrar ownKafkaProperties(KafkaContainer ownKafka) {
            return registry -> registry.add("spring.kafka.bootstrap-servers", ownKafka::getBootstrapServers);
        }
    }

    @Autowired
    private KafkaContainer kafkaContainer;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private KafkaListenerEndpointRegistry listeners;
    @Autowired
    private ApplicationContext context;

    @MockitoSpyBean
    private PaymentEventHandler handler;

    @Test
    void theContainerUsesThePaymentEventsErrorHandlerBean() {
        AbstractMessageListenerContainer<?, ?> container = (AbstractMessageListenerContainer<?, ?>) listeners
                .getListenerContainer(PaymentEventListener.LISTENER_ID);

        assertThat(container.getCommonErrorHandler()).as("bộ chứa dùng đúng bean paymentEventsErrorHandler")
                .isNotNull()
                .isSameAs(context.getBean("paymentEventsErrorHandler"));
    }

    @Test
    void aTransientFailureIsTriedExactlyThreeTimesOneSecondApartThenGoesToTheDeadLetterTopic() throws Exception {
        List<Long> attempts = new CopyOnWriteArrayList<>();
        doAnswer(invocation -> {
            attempts.add(System.nanoTime());
            throw new IllegalStateException("lỗi tạm thời");
        }).when(handler).handle(any());
        String eventId = UUID.randomUUID().toString();

        kafka.send(TOPIC, "1", "{\"eventId\":\"" + eventId + "\",\"eventType\":\"PaymentCompleted\"}")
                .get(10, TimeUnit.SECONDS);
        List<KafkaTestSupport.Message> dead = KafkaTestSupport.read(kafkaContainer, DLT, Duration.ofSeconds(30),
                messages -> messages.stream().anyMatch(m -> m.value().contains(eventId)));

        assertThat(dead).anyMatch(m -> m.value().contains(eventId));
        assertThat(attempts).hasSize(3);
        for (int i = 1; i < attempts.size(); i++) {
            assertThat(Duration.ofNanos(attempts.get(i) - attempts.get(i - 1)))
                    .isBetween(Duration.ofMillis(950), Duration.ofMillis(3000));
        }
    }
}
