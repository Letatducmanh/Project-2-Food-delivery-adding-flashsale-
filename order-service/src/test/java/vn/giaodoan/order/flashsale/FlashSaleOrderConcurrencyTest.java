package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.json.JsonMapper;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.order.config.FlashSaleOrderProperties;
import vn.giaodoan.order.order.OrderCodeGenerator;
import vn.giaodoan.order.order.OrderItemRepository;
import vn.giaodoan.order.order.OrderRepository;
import vn.giaodoan.order.order.OrderStatusHistoryRepository;
import vn.giaodoan.order.outbox.OrderEventWriter;
import vn.giaodoan.order.restaurant.RestaurantLookup;
import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Một lượt giữ gửi 50 lần cùng lúc (tính năng 015, T018; SC-001, FR-101): trộn cùng và khác {@code eventId}, chia cho hai
 * bộ đối tượng xử lý (như hai bản order-service dùng chung database), lặp 20 lượt.
 */
@Tag("concurrency")
class FlashSaleOrderConcurrencyTest extends OrderIntegrationTest {

    private static final int ROUNDS = 20;
    private static final int DELIVERIES = 50;

    @Autowired
    private FlashSaleOrderService first;
    @Autowired
    private JsonMapper mapper;
    @Autowired
    private OrderRepository orders;
    @Autowired
    private OrderItemRepository items;
    @Autowired
    private OrderStatusHistoryRepository history;
    @Autowired
    private OrderEventWriter events;
    @Autowired
    private RestaurantLookup restaurants;
    @Autowired
    private OrderCodeGenerator codes;
    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private FlashSaleOrderProperties properties;
    @Autowired
    private Clock serviceClock;

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    @Test
    void fiftyConcurrentDeliveriesOfOneReservationMakeExactlyOneOrderEveryTime() throws Exception {
        clock.setInstant(Instant.parse("2026-12-25T10:00:00Z"));
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
        FlashSaleOrderService second = new FlashSaleOrderService(mapper, orders, restaurants, codes, processor,
                new FlashSaleOrderWriter(entityManager, orders, items, history, events, properties, serviceClock),
                serviceClock);
        ExecutorService pool = Executors.newFixedThreadPool(10);
        try {
            for (int round = 1; round <= ROUNDS; round++) {
                FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
                List<String> payloads = new ArrayList<>();
                for (int i = 0; i < DELIVERIES; i++) {
                    // cứ 5 lần giao thì có một lần cùng eventId với bản gốc
                    payloads.add(i % 5 == 0 ? event.json() : event.withNewEventId().json());
                }
                CountDownLatch start = new CountDownLatch(1);
                List<Future<?>> running = new ArrayList<>();
                for (int i = 0; i < DELIVERIES; i++) {
                    FlashSaleOrderService service = i % 2 == 0 ? first : second;
                    String payload = payloads.get(i);
                    running.add(pool.submit(() -> {
                        start.await();
                        service.process(FlashSaleEventFixtures.TOPIC, payload);
                        return null;
                    }));
                }
                start.countDown();
                for (Future<?> delivery : running) {
                    delivery.get(60, TimeUnit.SECONDS);
                }

                UUID reservationId = event.reservationId();
                assertThat(count("SELECT count(*) FROM orders WHERE flash_sale_reservation_id = ?", reservationId))
                        .as("lượt %d", round).isEqualTo(1);
                assertThat(count("SELECT count(*) FROM orders")).as("lượt %d", round).isEqualTo(round);
                assertThat(count("SELECT count(*) FROM outbox_events WHERE event_type = 'OrderCreated'"))
                        .as("lượt %d", round).isEqualTo(round);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
