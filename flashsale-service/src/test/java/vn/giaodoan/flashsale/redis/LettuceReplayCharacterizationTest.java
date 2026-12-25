package vn.giaodoan.flashsale.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Duration;
import java.util.List;

import io.lettuce.core.ClientOptions;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import vn.giaodoan.flashsale.reservation.ReserveService;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.TcpRelay;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Đặc trưng hóa việc Lettuce gửi lại lệnh Lua sau khi nối lại (tính năng 014, T060; research.md D212): Redis đã chạy script
 * nhưng phản hồi mất. Test IN số lần script chạy (quan sát) và chỉ khẳng định các bất biến phải đúng dù chạy một hay hai lần.
 */
class LettuceReplayCharacterizationTest extends FlashSaleIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final String RUNS = "test:script-runs";

    /** Đúng script thật, thêm một bộ đếm ở khóa cuối cùng. */
    private static RedisScript<Long> counted(RedisScript<Long> script, int counterKey) {
        return new DefaultRedisScript<>("redis.call('INCR', KEYS[" + counterKey + "])\n" + script.getScriptAsString(),
                Long.class);
    }

    private static final RedisScript<Long> RESERVE = counted(FlashSaleScripts.RESERVE, 4);
    private static final RedisScript<Long> ROLLBACK = counted(FlashSaleScripts.ROLLBACK, 3);

    @Autowired
    private ReserveService service;

    private TcpRelay relay;
    private LettuceConnectionFactory connections;
    private StringRedisTemplate throughRelay;
    private long itemId;

    @BeforeEach
    void oneLoadedItem() {
        // nạp sẵn để lần gọi đi bằng EVALSHA, không rơi vào nhánh NOSCRIPT rồi EVAL
        for (RedisScript<Long> script : List.of(RESERVE, ROLLBACK)) {
            redis.getConnectionFactory().getConnection().scriptingCommands()
                    .scriptLoad(script.getScriptAsString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        itemId = loadedItem(activeSession(), 901, 2, 1, null);
    }

    /** {@code REJECT_COMMANDS} là cấu hình của service ({@code RedisClientConfig}); {@code DEFAULT} để đối chiếu. */
    private void connectThroughARelay(ClientOptions.DisconnectedBehavior whileDisconnected) throws Exception {
        LettuceConnectionFactory shared = (LettuceConnectionFactory) redis.getConnectionFactory();
        relay = new TcpRelay(shared.getHostName(), shared.getPort());
        connections = new LettuceConnectionFactory(new RedisStandaloneConfiguration("127.0.0.1", relay.port()),
                LettuceClientConfiguration.builder()
                        .commandTimeout(Duration.ofSeconds(10))
                        .shutdownTimeout(Duration.ZERO)
                        .clientOptions(ClientOptions.builder().disconnectedBehavior(whileDisconnected).build())
                        .build());
        connections.afterPropertiesSet();
        connections.start();
        throughRelay = new StringRedisTemplate(connections);
        throughRelay.getConnectionFactory().getConnection().ping();
    }

    @AfterEach
    void disconnect() {
        if (connections != null) {
            connections.destroy();
            relay.close();
        }
    }

    /** Chờ tới khi kết nối đã nối lại (lệnh được xếp lại, nếu có, đã kịp gửi) rồi mới đếm. */
    private void awaitReconnected() throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (System.nanoTime() < deadline) {
            try {
                throughRelay.getConnectionFactory().getConnection().ping();
                break;
            } catch (RuntimeException ex) {
                Thread.sleep(100);
            }
        }
        Thread.sleep(1000);
    }

    private List<String> reserveKeys() {
        return List.of(FlashSaleKeys.item(itemId), FlashSaleKeys.stock(itemId), FlashSaleKeys.buyers(itemId), RUNS);
    }

    private List<String> rollbackKeys() {
        return List.of(FlashSaleKeys.stock(itemId), FlashSaleKeys.buyers(itemId), RUNS);
    }

    private Long reserve(StringRedisTemplate target) {
        return target.execute(RESERVE, reserveKeys(), "1", Long.toString(CUSTOMER),
                Long.toString(clock.instant().toEpochMilli()), "86400000");
    }

    private Long rollback(StringRedisTemplate target) {
        return target.execute(ROLLBACK, rollbackKeys(), "1", Long.toString(CUSTOMER));
    }

    private int runs() {
        String value = redis.opsForValue().get(RUNS);
        return value == null ? 0 : Integer.parseInt(value);
    }

    /** Kết quả client nhận được, hoặc tên lớp lỗi. */
    private static String outcome(java.util.function.Supplier<Long> call) {
        try {
            return "mã " + call.get();
        } catch (RuntimeException ex) {
            return ex.getClass().getSimpleName();
        }
    }

    @ParameterizedTest
    @EnumSource(names = {"REJECT_COMMANDS", "DEFAULT"})
    void aReserveWhoseReplyWasLostTakesTheStockAtMostOnce(ClientOptions.DisconnectedBehavior behaviour)
            throws Exception {
        connectThroughARelay(behaviour);
        relay.swallowNextReplyTo("EVALSHA");

        String outcome = outcome(() -> reserve(throughRelay));
        awaitReconnected();

        System.out.println("D212 RESERVE " + behaviour + ": script chạy " + runs() + " lần, client nhận " + outcome);
        assertThat(relay.swallowed()).as("phản hồi đã bị nuốt").isTrue();
        assertThat(runs()).isBetween(1, 2);
        assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId))).isEqualTo("1");
        assertThat(redis.opsForSet().members(FlashSaleKeys.buyers(itemId))).containsExactly("501");
        assertThat(outcome).isIn("mã 0", "mã 6", "RedisSystemException", "QueryTimeoutException");
    }

    @ParameterizedTest
    @EnumSource(names = {"REJECT_COMMANDS", "DEFAULT"})
    void aRollbackWhoseReplyWasLostGivesTheStockBackAtMostOnce(ClientOptions.DisconnectedBehavior behaviour)
            throws Exception {
        connectThroughARelay(behaviour);
        assertThat(reserve(redis)).isZero();
        redis.delete(RUNS);
        relay.swallowNextReplyTo("EVALSHA");

        String outcome = outcome(() -> rollback(throughRelay));
        awaitReconnected();

        System.out.println("D212 ROLLBACK " + behaviour + ": script chạy " + runs() + " lần, client nhận " + outcome);
        assertThat(relay.swallowed()).as("phản hồi đã bị nuốt").isTrue();
        assertThat(runs()).isBetween(1, 2);
        assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId))).isEqualTo("2");
        assertThat(redis.opsForSet().members(FlashSaleKeys.buyers(itemId))).isEmpty();
    }

    private String order() {
        return body("itemId", itemId, "quantity", 1, "recipientName", "A", "recipientPhone", "0901234567",
                "deliveryStreet", "1", "deliveryWard", "B", "deliveryProvince", "C");
    }

    private ErrorCode refusalOf(long customer) {
        ApiException refusal = catchThrowableOfType(ApiException.class, () -> service.purchase(customer, order()));
        assertThat(refusal).as("phải bị từ chối").isNotNull();
        return refusal.code();
    }

    /**
     * GHI NHẬN HẠN CHẾ (D212 điểm 4): {@code ROLLBACK} chạy lại SAU KHI khách đã mua lại thì lượt mới bị bỏ khỏi Redis. Cơ sở
     * dữ liệu vẫn chặn bán vượt và lượt giữ thứ hai.
     */
    @Test
    void knownLimitAReplayedRollbackAfterANewPurchaseIsStillStoppedByTheDatabase() {
        assertThat(reserve(redis)).isZero();
        assertThat(rollback(redis)).isEqualTo(1);
        service.purchase(CUSTOMER, order());

        // lần chạy lại của ROLLBACK cũ
        assertThat(rollback(redis)).isEqualTo(1);

        assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId))).as("Redis thừa một suất").isEqualTo("2");
        assertThat(redis.opsForSet().members(FlashSaleKeys.buyers(itemId))).isEmpty();
        // Redis cho qua, ràng buộc một lượt mỗi khách chặn
        assertThat(refusalOf(CUSTOMER)).isEqualTo(ErrorCode.ALREADY_RESERVED);
        service.purchase(502, order());
        // Redis tưởng còn một suất, ràng buộc không bán vượt chặn
        assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId))).isEqualTo("1");
        assertThat(refusalOf(503)).isEqualTo(ErrorCode.SOLD_OUT);
        assertThat(fixtures.reservationCount(itemId)).isEqualTo(2);
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
    }
}
