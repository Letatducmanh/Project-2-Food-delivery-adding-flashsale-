package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;

import io.github.resilience4j.bulkhead.Bulkhead;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.config.PurchaseBulkheadConfig;
import vn.giaodoan.flashsale.support.ScriptSpyRedisTemplate;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * C4 (tính năng 014, T057; US2-9): hai bản {@code ReserveService} với kết nối Redis và pool PostgreSQL riêng chia yêu cầu
 * của C1, C2, C3. Test đỏ của đột biến L8.
 */
class PurchaseTwoInstancesTest extends PurchaseConcurrencyTestBase {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PurchaseValidator validator;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private FlashSaleProperties properties;

    /** Một bản service: mọi thứ có trạng thái đều riêng. */
    private final class Instance implements AutoCloseable {

        private final LettuceConnectionFactory connections;
        private final HikariDataSource pool = new HikariDataSource();
        private final ScriptSpyRedisTemplate spy;
        private final ReserveService service;

        private Instance() throws Exception {
            LettuceConnectionFactory shared = (LettuceConnectionFactory) redis.getConnectionFactory();
            connections = new LettuceConnectionFactory(
                    new RedisStandaloneConfiguration(shared.getHostName(), shared.getPort()),
                    LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(5)).build());
            connections.afterPropertiesSet();
            connections.start();
            HikariDataSource main = dataSource.unwrap(HikariDataSource.class);
            pool.setJdbcUrl(main.getJdbcUrl());
            pool.setUsername(main.getUsername());
            pool.setPassword(main.getPassword());
            pool.setMaximumPoolSize(20);
            pool.setConnectionTimeout(30_000);
            spy = new ScriptSpyRedisTemplate(connections);
            JdbcTemplate jdbcTemplate = new JdbcTemplate(pool);
            DataSourceTransactionManager transactions = new DataSourceTransactionManager(pool);
            Bulkhead bulkhead = Bulkhead.of("instance", io.github.resilience4j.bulkhead.BulkheadConfig.custom()
                    .maxConcurrentCalls(500).maxWaitDuration(Duration.ZERO).build());
            service = new ReserveService(validator, spy,
                    new ReservationWriter(jdbcTemplate, transactions, jsonMapper, properties),
                    new ReservationReader(jdbcTemplate, transactions, properties), new ReservationLookup(jdbcTemplate),
                    jdbcTemplate, properties, clock, bulkhead);
        }

        @Override
        public void close() {
            connections.destroy();
            pool.close();
        }
    }

    private Instance first;
    private Instance second;

    @BeforeEach
    void twoInstances() throws Exception {
        first = new Instance();
        second = new Instance();
    }

    @AfterEach
    void closeInstances() {
        first.close();
        second.close();
    }

    private long nextItem(int total, int maxPerCustomer) {
        first.spy.resetCounts();
        second.spy.resetCounts();
        return newItem(total, maxPerCustomer);
    }

    private List<Answer> raceBoth(long itemId, List<Buy> buys, int total) throws Exception {
        List<Answer> answers = race(itemId, buys, List.of(first.service, second.service));
        assertNoRollback(first.spy, second.spy);
        assertInvariants(itemId, total, answers);
        assertThat(first.spy.reserves()).as("bản thứ nhất nhận một nửa").isEqualTo(buys.size() / 2);
        assertThat(second.spy.reserves()).as("bản thứ hai nhận một nửa").isEqualTo(buys.size() / 2);
        return answers;
    }

    @Test
    void oneSlotSharedByTwoInstancesIsSoldOnce() throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            List<Answer> answers = raceBoth(nextItem(1, 1), buyers(100, 1), 1);

            assertThat(answers.stream().filter(Answer::succeeded)).as("lần %d", iteration).hasSize(1);
        }
    }

    @Test
    void thirtySlotsSharedByTwoInstancesAreNotOversold() throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            List<Answer> answers = raceBoth(nextItem(30, 3), buyers(100, 3), 30);

            assertThat(answers.stream().filter(answer -> !answer.succeeded())).extracting(Answer::refusal)
                    .containsOnly(ErrorCode.SOLD_OUT);
        }
    }

    @Test
    void oneCustomerAcrossTwoInstancesGetsOneReservation() throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            List<Answer> answers = raceBoth(nextItem(10, 1), twoCustomersRepeating(50), 10);

            assertThat(answers.stream().filter(Answer::succeeded)).as("lần %d", iteration).hasSize(2);
        }
    }
}
