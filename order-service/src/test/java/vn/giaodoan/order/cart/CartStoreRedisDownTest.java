package vn.giaodoan.order.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

import io.lettuce.core.ClientOptions;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Redis dừng thì mọi thao tác giỏ báo {@link CartStoreUnavailableException} ({@code 503 CART_STORE_UNAVAILABLE}). Lớp này
 * dùng container Redis RIÊNG và dừng nó (tasks.md T025), không đụng container dùng chung của {@code OrderIntegrationTest}.
 * Client dựng như service chạy thật: thời hạn 500 ms, từ chối lệnh khi mất kết nối ({@code RedisClientConfig}).
 */
class CartStoreRedisDownTest {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:8")).withExposedPorts(6379);

    private static LettuceConnectionFactory factory;
    private static CartStore store;

    @BeforeAll
    static void startRedis() {
        REDIS.start();
        LettuceClientConfiguration client = LettuceClientConfiguration.builder()
                .commandTimeout(Duration.ofMillis(500))
                .clientOptions(ClientOptions.builder()
                        .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                        .build())
                .build();
        factory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)), client);
        factory.afterPropertiesSet();
        factory.start();
        StringRedisTemplate template = new StringRedisTemplate(factory);
        store = new CartStore(template, Clock.systemUTC());
    }

    @AfterAll
    static void stopAll() {
        if (factory != null) {
            factory.destroy();
        }
        REDIS.stop();
    }

    @Test
    void everyOperationReportsTheStoreUnavailableOnceRedisStops() {
        store.add(1, 144, 901, null, 1, false);
        assertThat(store.read(1).lines()).hasSize(1);

        REDIS.stop();

        List<Runnable> operations = List.of(
                () -> store.read(1),
                () -> store.add(1, 144, 902, null, 1, false),
                () -> store.update(1, new LineId.Key(901, null), 2, false, null),
                () -> store.removeLine(1, new LineId.Key(901, null)),
                () -> store.removeLines(1, List.of(new LineId.Key(901, null))),
                () -> store.clear(1));
        for (Runnable operation : operations) {
            long started = System.nanoTime();
            assertThatThrownBy(operation::run).isInstanceOfSatisfying(CartStoreUnavailableException.class, ex -> {
                assertThat(ex.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(ex.code()).isEqualTo(ErrorCode.CART_STORE_UNAVAILABLE);
            });
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
        }
    }
}
