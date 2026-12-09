package vn.giaodoan.order.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.order.support.KafkaTestSupport.Message;
import vn.giaodoan.order.support.OutboxFixtures;
import vn.giaodoan.order.support.OutboxKafkaIntegrationTest;

/**
 * Hai bản order-service cùng chạy (US1 kịch bản 7; FR-007; SC-006; research.md D132): hai luồng cùng gọi lượt phát lặp lại
 * trên một database. Khóa dòng bỏ qua dòng đang bị khóa nên mỗi dòng chỉ một luồng phát: trên topic mỗi {@code eventId}
 * đúng một lần, và không lượt nào phải chờ khóa của luồng kia (thời gian từng lượt in ra cho báo cáo, research.md D144).
 */
class OutboxPublisherConcurrencyTest extends OutboxKafkaIntegrationTest {

    private static final int ORDERS = 100;
    private static final Duration ROUND_LIMIT = Duration.ofSeconds(5);

    @Autowired
    OutboxRelay relay;

    private int pending() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status = 'PENDING'", Integer.class);
    }

    @Test
    void twoPublishersRunningTogetherPublishEveryEventExactlyOnce() throws Exception {
        OutboxFixtures outbox = new OutboxFixtures(jdbc);
        // Mồi: phát một dòng của đơn riêng để producer đã có metadata, cho thời gian đo không tính lần nối đầu
        outbox.insert(OutboxFixtures.newOrderId(), "OrderCreated");
        assertThat(relay.runOnce().sent()).isEqualTo(1);
        jdbc.update("DELETE FROM outbox_events");

        Set<String> orders = new HashSet<>();
        Set<String> eventIds = new HashSet<>();
        for (int i = 0; i < ORDERS; i++) {
            String orderId = OutboxFixtures.newOrderId();
            orders.add(orderId);
            eventIds.add(outbox.insert(orderId, "OrderCreated").toString());
        }
        assertThat(pending()).isEqualTo(ORDERS);

        List<Long> roundMillis = Collections.synchronizedList(new ArrayList<>());
        List<Integer> sentPerThread = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> workers = new ArrayList<>();
            for (int t = 0; t < 2; t++) {
                workers.add(pool.submit(() -> {
                    start.await();
                    int sent = 0;
                    long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
                    while (pending() > 0 && System.nanoTime() < deadline) {
                        long begin = System.nanoTime();
                        sent += relay.runOnce().sent();
                        roundMillis.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin));
                    }
                    sentPerThread.add(sent);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> worker : workers) {
                worker.get(90, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(pending()).isZero();
        assertThat(sentPerThread.stream().mapToInt(Integer::intValue).sum()).isEqualTo(ORDERS);
        assertThat(roundMillis).allSatisfy(ms -> assertThat(ms).isLessThan(ROUND_LIMIT.toMillis()));
        System.out.println("[010] Hai luồng: số dòng mỗi luồng = " + sentPerThread + ", thời gian từng lượt (ms) = "
                + roundMillis);

        List<Message> messages = readOrderEvents(Duration.ofSeconds(20),
                all -> all.stream().filter(m -> orders.contains(m.key())).map(Message::value).distinct()
                        .count() >= ORDERS)
                .stream().filter(m -> orders.contains(m.key())).toList();
        Map<String, Long> copies = messages.stream()
                .collect(Collectors.groupingBy(m -> JSON.readTree(m.value()).get("eventId").asString(),
                        Collectors.counting()));
        assertThat(copies.keySet()).containsExactlyInAnyOrderElementsOf(eventIds);
        assertThat(copies.values()).allSatisfy(n -> assertThat(n).isEqualTo(1L));
        assertThat(messages).hasSize(ORDERS);
    }
}
