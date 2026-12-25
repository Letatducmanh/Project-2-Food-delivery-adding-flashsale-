package vn.giaodoan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import vn.giaodoan.flashsale.config.OutboxProperties;
import vn.giaodoan.flashsale.support.KafkaTestSupport.Message;
import vn.giaodoan.flashsale.support.OutboxFixtures;
import vn.giaodoan.flashsale.support.OutboxKafkaIntegrationTest;

/**
 * Hai bộ phát trên một cơ sở dữ liệu (tính năng 014, T077; US3-6, FR-304): mỗi dòng chỉ một bộ nhận trong một lượt và không
 * bộ nào chờ khóa của bộ kia ({@code FOR UPDATE SKIP LOCKED}).
 */
class OutboxPublisherConcurrencyTest extends OutboxKafkaIntegrationTest {

    private static final int ROWS = 100;

    @Autowired
    private OutboxRelayRepository repository;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private OutboxProperties properties;

    private OutboxFixtures outbox;
    private OutboxRelay first;
    private OutboxRelay second;

    @BeforeEach
    void twoRelays() {
        outbox = new OutboxFixtures(jdbc);
        first = new OutboxRelay(repository, kafka, transactions, properties);
        second = new OutboxRelay(repository, kafka, transactions, properties);
    }

    @Test
    void theSecondRelaySkipsTheRowsTheFirstHoldsInsteadOfWaiting() throws Exception {
        UUID held = outbox.insertReserved(OutboxFixtures.newKey());
        CountDownLatch firstHolds = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        first.setMarkSentHook(id -> {
            firstHolds.countDown();
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<OutboxRelay.RelayResult> firstRound = pool.submit(first::runOnce);
            try {
                assertThat(firstHolds.await(20, TimeUnit.SECONDS)).as("bộ thứ nhất đã nhận dòng").isTrue();
                UUID free = outbox.insertReserved(OutboxFixtures.newKey());

                OutboxRelay.RelayResult result = second.runOnce();

                assertThat(result.selected()).as("chỉ thấy dòng chưa ai giữ").isEqualTo(1);
                assertThat(outbox.status(free)).isEqualTo("SENT");
                assertThat(outbox.status(held)).as("bộ thứ nhất chưa xong").isEqualTo("PENDING");
            } finally {
                release.countDown();
            }
            assertThat(firstRound.get(20, TimeUnit.SECONDS).sent()).isEqualTo(1);
        }
        assertThat(outbox.status(held)).isEqualTo("SENT");
    }

    @Test
    void twoRelaysRunningTogetherPublishEveryRowExactlyOnce() throws Exception {
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < ROWS; i++) {
            String key = OutboxFixtures.newKey();
            keys.add(key);
            outbox.insertReserved(key);
        }

        int sent = 0;
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> workers = new ArrayList<>();
            for (OutboxRelay relay : List.of(first, second)) {
                workers.add(pool.submit(() -> {
                    start.await();
                    int own = 0;
                    long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
                    while (outbox.unsent() > 0 && System.nanoTime() < deadline) {
                        own += relay.runOnce().sent();
                    }
                    return own;
                }));
            }
            start.countDown();
            for (Future<Integer> worker : workers) {
                sent += worker.get(60, TimeUnit.SECONDS);
            }
        }

        assertThat(outbox.unsent()).isZero();
        assertThat(sent).as("tổng số dòng hai bộ đã phát").isEqualTo(ROWS);
        List<String> published = readEvents(Duration.ofSeconds(20),
                all -> all.stream().map(Message::key).filter(keys::contains).distinct().count() >= ROWS)
                .stream().map(Message::key).filter(keys::contains).toList();
        assertThat(published).as("mỗi dòng đúng một thông điệp").hasSize(ROWS).doesNotHaveDuplicates();
    }
}
