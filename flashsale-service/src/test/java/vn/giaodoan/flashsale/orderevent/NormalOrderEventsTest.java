package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.OrderEventFixtures;

/** Sự kiện của đơn thường không đổi gì (tính năng 015, T035; US1-13; FR-124; SC-009). */
class NormalOrderEventsTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final long ORDER = 412;

    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private OrderEventHandler handler;

    @BeforeEach
    void oneReservationInEveryStatus() {
        clock.setInstant(NOW);
        ActiveSession session = activeSession();
        long itemId = loadedItem(session, 901, 10, 2, null);
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 3 WHERE id = ?", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "7");
        redis.opsForSet().add(FlashSaleKeys.buyers(itemId), "501", "502", "503");
        // ORDERED mang đúng mã đơn của các sự kiện đơn thường: nếu bên nhận đọc nhầm đơn thường là Flash Sale thì sẽ thấy
        insert(itemId, 501, "RESERVED", null);
        insert(itemId, 502, "ORDERED", ORDER);
        insert(itemId, 503, "COMPLETED", ORDER + 1);
    }

    private void insert(long itemId, long customer, String status, Long orderId) {
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, order_id,
                    expires_at, created_at)
                VALUES (?, ?, ?, 30000, 1, ?, ?, ?, ?)""", UUID.randomUUID(), itemId, customer, status, orderId,
                NOW.plusSeconds(240).atOffset(ZoneOffset.UTC), NOW.minusSeconds(60).atOffset(ZoneOffset.UTC));
    }

    private List<Map<String, Object>> table(String name) {
        return jdbc.queryForList("SELECT * FROM " + name + " ORDER BY id");
    }

    private Map<String, String> redisState() {
        Map<String, String> state = new TreeMap<>();
        for (String key : fsKeys()) {
            Object value = switch (redis.type(key)) {
                case STRING -> redis.opsForValue().get(key);
                case HASH -> new TreeMap<>(redis.opsForHash().entries(key).entrySet().stream()
                        .collect(java.util.stream.Collectors.toMap(e -> (String) e.getKey(),
                                e -> (String) e.getValue())));
                case SET -> new java.util.TreeSet<>(redis.opsForSet().members(key));
                default -> throw new IllegalStateException("Kiểu khóa lạ: " + key);
            };
            state.put(key, value + " @" + expireTimeMillis(key));
        }
        return state;
    }

    @Test
    void theFiveEventsOfANormalOrderOnlyAddTheProcessedMark() {
        List<Map<String, Object>> reservations = table("flash_sale_reservations");
        List<Map<String, Object>> items = table("flash_sale_items");
        Map<String, String> keys = redisState();
        assertThat(keys).as("có khóa để so").hasSizeGreaterThanOrEqualTo(4);
        List<String> types = List.of("OrderCreated", "OrderConfirmed", "OrderDelivering", "OrderCompleted",
                "OrderCancelled");

        for (String type : types) {
            processor.process(OrderEventFixtures.TOPIC, OrderEventFixtures.normal(type, ORDER).json(), handler);
        }

        assertThat(table("flash_sale_reservations")).isEqualTo(reservations);
        assertThat(table("flash_sale_items")).isEqualTo(items);
        assertThat(redisState()).isEqualTo(keys);
        assertThat(jdbc.queryForList("SELECT event_type FROM processed_events WHERE topic = 'order-events'",
                String.class)).containsExactlyInAnyOrderElementsOf(types);
    }
}
