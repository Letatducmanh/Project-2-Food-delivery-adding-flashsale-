package vn.giaodoan.flashsale.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Hai script Lua nạp suất, chạy trên Redis 8 THẬT (tasks.md T049; FR-302, FR-303; research.md D195; contracts/redis-keys.md
 * mục 3): chỉ tạo khóa CHƯA có, KHÔNG BAO GIỜ ghi vào {@code fs:stock} đã tồn tại (kể cả {@code "0"}), hạn tuyệt đối
 * {@code PEXPIREAT} không đổi khi nạp lặp. Đây cũng là test đỏ của ĐỘT BIẾN M1 (cùng {@code LoadPartialTest}, T052).
 */
class LuaScriptsTest extends FlashSaleIntegrationTest {

    private static final Instant END = Instant.parse("2030-01-03T06:00:00Z");
    private static final long EXPIRE_AT = FlashSaleKeys.expireAtMillis(END, Duration.ofDays(1));

    @Autowired
    private FlashSaleRedisLoader loader;

    private static Map<String, String> sessionFields() {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", "Flash Sale trưa");
        fields.put("startAt", "1782190800000");
        fields.put("endAt", "1782194400000");
        return fields;
    }

    private static Map<String, String> itemFields() {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("sessionId", "7");
        fields.put("dishId", "901");
        fields.put("dishName", "Bún chả");
        fields.put("restaurantId", "144");
        fields.put("salePrice", "29000");
        fields.put("originalPrice", "45000");
        fields.put("totalQuantity", "100");
        fields.put("maxPerCustomer", "2");
        fields.put("status", "APPROVED");
        return fields;
    }

    private long ttlMillis(String key) {
        return redis.getExpire(key, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    // ----- LOAD_SESSION -----

    @Test
    void loadSessionCreatesTheHashOnceAndNeverOverwritesIt() {
        assertThat(loader.loadSession(7, sessionFields(), EXPIRE_AT)).isTrue();
        Map<String, String> changed = sessionFields();
        changed.put("name", "Tên khác");

        assertThat(loader.loadSession(7, changed, EXPIRE_AT)).isFalse();

        assertThat(redis.opsForHash().get("fs:session:7", "name")).isEqualTo("Flash Sale trưa");
    }

    @Test
    void theSessionHashHasOnlyNameStartAtAndEndAtAndNoStatus() {
        loader.loadSession(7, sessionFields(), EXPIRE_AT);

        assertThat(redis.opsForHash().keys("fs:session:7")).containsExactlyInAnyOrder("name", "startAt", "endAt");
        assertThat(redis.opsForHash().get("fs:session:7", "startAt")).isEqualTo("1782190800000");
    }

    @Test
    void theSessionKeyExpiresAtTheAbsoluteInstantAndReloadingDoesNotChangeIt() {
        loader.loadSession(7, sessionFields(), EXPIRE_AT);
        long first = ttlMillis("fs:session:7");

        loader.loadSession(7, sessionFields(), EXPIRE_AT + Duration.ofDays(10).toMillis());

        assertThat(ttlMillis("fs:session:7")).isLessThanOrEqualTo(first).isGreaterThan(first - 5_000);
        assertThat(expireTimeMillis("fs:session:7"))
                .isEqualTo(EXPIRE_AT);
    }

    // ----- LOAD_ITEM: mã trả -----

    @Test
    void loadItemReturnsThreeWhenItCreatesBothKeysAndZeroWhenBothAlreadyExist() {
        assertThat(loader.loadItem(31, itemFields(), 100, EXPIRE_AT)).isEqualTo(3);
        assertThat(loader.loadItem(31, itemFields(), 100, EXPIRE_AT)).isEqualTo(0);

        assertThat(redis.opsForValue().get("fs:stock:31")).isEqualTo("100");
        assertThat(redis.opsForHash().entries("fs:item:31")).containsEntry("dishName", "Bún chả")
                .containsEntry("status", "APPROVED");
    }

    @Test
    void theItemHashHasExactlyTheNineFieldsOfTheContractAndNoBuyersKeyIsCreated() {
        loader.loadItem(31, itemFields(), 100, EXPIRE_AT);

        assertThat(redis.opsForHash().keys("fs:item:31")).containsExactlyInAnyOrder("sessionId", "dishId", "dishName",
                "restaurantId", "salePrice", "originalPrice", "totalQuantity", "maxPerCustomer", "status");
        assertThat(redis.hasKey("fs:buyers:31")).isFalse();
    }

    @Test
    void loadItemReturnsOneWhenOnlyTheHashWasMissingAndTwoWhenOnlyTheStockWasMissing() {
        loader.loadItem(31, itemFields(), 100, EXPIRE_AT);

        redis.delete("fs:item:31");
        assertThat(loader.loadItem(31, itemFields(), 100, EXPIRE_AT)).isEqualTo(1);

        redis.delete("fs:stock:31");
        assertThat(loader.loadItem(31, itemFields(), 100, EXPIRE_AT)).isEqualTo(2);
    }

    // ----- LOAD_ITEM: KHÔNG ghi đè fs:stock (ca bắt buộc của M1) -----

    @ParameterizedTest
    @ValueSource(strings = {"37", "0", "1"})
    void anExistingStockIsNeverOverwrittenWhenTheHashIsStillThere(String existing) {
        loader.loadItem(31, itemFields(), 100, EXPIRE_AT);
        redis.opsForValue().set("fs:stock:31", existing);

        int code = loader.loadItem(31, itemFields(), 100, EXPIRE_AT);

        assertThat(code).isEqualTo(0);
        assertThat(redis.opsForValue().get("fs:stock:31")).isEqualTo(existing);
    }

    @ParameterizedTest
    @ValueSource(strings = {"37", "0", "1"})
    void anExistingStockIsNeverOverwrittenWhenTheHashIsMissing(String existing) {
        loader.loadItem(31, itemFields(), 100, EXPIRE_AT);
        redis.opsForValue().set("fs:stock:31", existing);
        redis.delete("fs:item:31");

        int code = loader.loadItem(31, itemFields(), 100, EXPIRE_AT);

        assertThat(code).isEqualTo(1);
        assertThat(redis.opsForValue().get("fs:stock:31")).isEqualTo(existing);
        assertThat(redis.opsForHash().entries("fs:item:31")).containsEntry("dishId", "901");
    }

    @Test
    void anExistingItemHashIsNeverOverwrittenWhenOnlyTheStockIsMissing() {
        loader.loadItem(31, itemFields(), 100, EXPIRE_AT);
        redis.opsForHash().put("fs:item:31", "dishName", "Dấu vết");
        redis.delete("fs:stock:31");

        int code = loader.loadItem(31, itemFields(), 60, EXPIRE_AT);

        assertThat(code).isEqualTo(2);
        assertThat(redis.opsForValue().get("fs:stock:31")).isEqualTo("60");
        assertThat(redis.opsForHash().get("fs:item:31", "dishName")).isEqualTo("Dấu vết");
    }

    // ----- hạn tuyệt đối -----

    @Test
    void bothItemKeysExpireAtTheSameAbsoluteInstantAndReloadingDoesNotChangeIt() {
        loader.loadItem(31, itemFields(), 100, EXPIRE_AT);

        loader.loadItem(31, itemFields(), 100, EXPIRE_AT + Duration.ofDays(10).toMillis());

        for (String key : new String[] {"fs:item:31", "fs:stock:31"}) {
            assertThat(expireTimeMillis(key))
                    .as("PEXPIRETIME của %s", key).isEqualTo(EXPIRE_AT);
        }
    }

    @Test
    void aPatchedKeyGetsTheSameAbsoluteExpiryAsTheOthers() {
        loader.loadItem(31, itemFields(), 100, EXPIRE_AT);
        redis.delete("fs:stock:31");

        loader.loadItem(31, itemFields(), 100, EXPIRE_AT);

        assertThat(expireTimeMillis("fs:stock:31"))
                .isEqualTo(EXPIRE_AT);
    }
}
