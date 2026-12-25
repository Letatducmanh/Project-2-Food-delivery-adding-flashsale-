package vn.giaodoan.flashsale.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.DataType;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Script Lua {@code RESERVE} trên Redis 8 THẬT (tính năng 014, T009; FR-104, FR-105, FR-106; contracts/redis-scripts.md
 * mục 2). Mã trả: 0 OK, 1 NO_ITEM, 2 NOT_STARTED, 3 ENDED, 4 WITHDRAWN, 5 LIMIT, 6 ALREADY, 7 SOLD_OUT. Đây là test đỏ của
 * đột biến L1 đến L7.
 */
class ReserveScriptTest extends FlashSaleIntegrationTest {

    private static final long OK = 0;
    private static final long NO_ITEM = 1;
    private static final long NOT_STARTED = 2;
    private static final long ENDED = 3;
    private static final long WITHDRAWN = 4;
    private static final long LIMIT = 5;
    private static final long ALREADY = 6;
    private static final long SOLD_OUT = 7;

    private static final long SESSION = 7;
    private static final long ITEM = 31;
    private static final String CUSTOMER = "501";
    private static final String OTHER = "502";

    private static final Instant START = Instant.parse("2030-01-03T04:00:00Z");
    private static final Instant END = Instant.parse("2030-01-03T06:00:00Z");
    private static final Duration TTL_AFTER_END = Duration.ofDays(1);
    private static final long EXPIRE_AT = FlashSaleKeys.expireAtMillis(END, TTL_AFTER_END);
    private static final long DURING = START.toEpochMilli() + 1_000;

    @Autowired
    private FlashSaleRedisLoader loader;

    @BeforeEach
    void loadOneItemWithTenSlotsAndMaximumThree() {
        loader.loadSession(SESSION, Map.of("name", "Trưa", "startAt", Long.toString(START.toEpochMilli()), "endAt",
                Long.toString(END.toEpochMilli())), EXPIRE_AT);
        Map<String, String> item = new LinkedHashMap<>();
        item.put("sessionId", Long.toString(SESSION));
        item.put("dishId", "901");
        item.put("dishName", "Bún chả");
        item.put("restaurantId", "144");
        item.put("salePrice", "29000");
        item.put("originalPrice", "45000");
        item.put("totalQuantity", "10");
        item.put("maxPerCustomer", "3");
        item.put("status", "APPROVED");
        loader.loadItem(ITEM, item, 10, EXPIRE_AT);
    }

    /**
     * Mã trả của script. Lỗi CHẠY script (Redis trả lỗi lệnh) được trả về thành chuỗi để khẳng định so mã báo sai, thay vì
     * làm test lỗi; lỗi khác (mất kết nối, hết giờ) vẫn ném.
     */
    private Object reserve(long quantity, String customer, long now) {
        try {
            return redis.execute(FlashSaleScripts.RESERVE,
                    List.of(FlashSaleKeys.item(ITEM), FlashSaleKeys.stock(ITEM), FlashSaleKeys.buyers(ITEM)),
                    Long.toString(quantity), customer, Long.toString(now), Long.toString(TTL_AFTER_END.toMillis()));
        } catch (RuntimeException ex) {
            for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
                if (cause instanceof io.lettuce.core.RedisCommandExecutionException) {
                    return "lỗi chạy script: " + cause.getMessage();
                }
            }
            throw ex;
        }
    }

    /** Toàn bộ khóa {@code fs:*} kèm giá trị và hạn sống tuyệt đối. */
    private Map<String, String> everything() {
        Map<String, String> state = new LinkedHashMap<>();
        for (String key : fsKeys()) {
            DataType type = redis.type(key);
            Object value = switch (type) {
                case STRING -> redis.opsForValue().get(key);
                case HASH -> new java.util.TreeMap<>(redis.opsForHash().entries(key));
                case SET -> new java.util.TreeSet<>(redis.opsForSet().members(key));
                default -> type;
            };
            state.put(key, type + " " + value + " @" + expireTimeMillis(key));
        }
        return state;
    }

    private void assertRefusedWithoutAnyWrite(long expected, long quantity, String customer, long now) {
        Map<String, String> before = everything();

        assertThat(reserve(quantity, customer, now)).isEqualTo(expected);

        assertThat(everything()).isEqualTo(before);
    }

    // ----- thành công -----

    @Test
    void aSuccessTakesExactlyTheQuantityAndRemembersTheCustomer() {
        assertThat(reserve(2, CUSTOMER, DURING)).isEqualTo(OK);

        assertThat(redis.opsForValue().get("fs:stock:31")).isEqualTo("8");
        assertThat(redis.opsForSet().members("fs:buyers:31")).containsExactly(CUSTOMER);
        assertThat(expireTimeMillis("fs:stock:31")).isEqualTo(EXPIRE_AT);
    }

    @Test
    void theBuyersSetExpiresExactlyWhenTheStockDoes() {
        assertThat(reserve(1, CUSTOMER, DURING)).isEqualTo(OK);

        assertThat(expireTimeMillis("fs:buyers:31")).isEqualTo(expireTimeMillis("fs:stock:31")).isEqualTo(EXPIRE_AT);
    }

    @Test
    void aStockWithoutAnExpiryGivesTheBuyersSetTheSessionEndPlusTheGivenPeriod() {
        redis.persist("fs:stock:31");

        assertThat(reserve(1, CUSTOMER, DURING)).isEqualTo(OK);

        assertThat(expireTimeMillis("fs:buyers:31")).isEqualTo(END.toEpochMilli() + TTL_AFTER_END.toMillis());
    }

    @Test
    void theSameCustomerAgainIsRefusedAndNothingIsTakenTwice() {
        assertThat(reserve(2, CUSTOMER, DURING)).isEqualTo(OK);

        assertRefusedWithoutAnyWrite(ALREADY, 2, CUSTOMER, DURING);

        assertThat(redis.opsForValue().get("fs:stock:31")).isEqualTo("8");
    }

    // ----- 1: thiếu khóa hoặc trường bắt buộc -----

    @ParameterizedTest
    @ValueSource(strings = {"fs:item:31", "fs:stock:31", "fs:session:7"})
    void aMissingKeyIsNoItemAndNothingIsCreated(String key) {
        redis.delete(key);

        assertRefusedWithoutAnyWrite(NO_ITEM, 1, CUSTOMER, DURING);

        assertThat(redis.hasKey(key)).isFalse();
        assertThat(redis.hasKey("fs:buyers:31")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sessionId", "maxPerCustomer", "status"})
    void anItemHashWithoutARequiredFieldIsNoItem(String field) {
        redis.opsForHash().delete("fs:item:31", field);

        assertRefusedWithoutAnyWrite(NO_ITEM, 1, CUSTOMER, DURING);
    }

    @ParameterizedTest
    @ValueSource(strings = {"startAt", "endAt"})
    void aSessionHashWithoutItsWindowIsNoItem(String field) {
        redis.opsForHash().delete("fs:session:7", field);

        assertRefusedWithoutAnyWrite(NO_ITEM, 1, CUSTOMER, DURING);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "1.5", "1e3", " 5", "0x10"})
    void aStockThatIsNotADecimalIntegerIsNoItem(String value) {
        redis.opsForValue().set("fs:stock:31", value);

        assertRefusedWithoutAnyWrite(NO_ITEM, 1, CUSTOMER, DURING);
    }

    // ----- 2, 3: khung giờ nửa khoảng [startAt, endAt) -----

    @Test
    void oneMillisecondBeforeTheStartIsNotStarted() {
        assertRefusedWithoutAnyWrite(NOT_STARTED, 1, CUSTOMER, START.toEpochMilli() - 1);
    }

    @Test
    void theStartInstantItselfIsAlreadyOpen() {
        assertThat(reserve(1, CUSTOMER, START.toEpochMilli())).isEqualTo(OK);
    }

    @Test
    void theLastMillisecondBeforeTheEndIsStillOpen() {
        assertThat(reserve(1, CUSTOMER, END.toEpochMilli() - 1)).isEqualTo(OK);
    }

    @Test
    void theEndInstantItselfIsEnded() {
        assertRefusedWithoutAnyWrite(ENDED, 1, CUSTOMER, END.toEpochMilli());
    }

    // ----- 4: trạng thái món -----

    @ParameterizedTest
    @ValueSource(strings = {"REMOVED", "REJECTED", "PENDING"})
    void anItemThatIsNotApprovedIsWithdrawn(String status) {
        redis.opsForHash().put("fs:item:31", "status", status);

        assertRefusedWithoutAnyWrite(WITHDRAWN, 1, CUSTOMER, DURING);
    }

    // ----- 5: hạn mức -----

    @Test
    void exactlyTheMaximumPerCustomerIsAllowed() {
        assertThat(reserve(3, CUSTOMER, DURING)).isEqualTo(OK);

        assertThat(redis.opsForValue().get("fs:stock:31")).isEqualTo("7");
    }

    @Test
    void oneAboveTheMaximumPerCustomerIsOverTheLimit() {
        assertRefusedWithoutAnyWrite(LIMIT, 4, CUSTOMER, DURING);
    }

    // ----- 7: hết suất -----

    @Test
    void takingExactlyTheRemainingStockLeavesZeroAndTheNextCustomerIsSoldOut() {
        redis.opsForValue().set("fs:stock:31", "2");

        assertThat(reserve(2, CUSTOMER, DURING)).isEqualTo(OK);
        assertThat(redis.opsForValue().get("fs:stock:31")).isEqualTo("0");

        assertRefusedWithoutAnyWrite(SOLD_OUT, 1, OTHER, DURING);
    }

    @Test
    void askingForMoreThanTheRemainingStockIsSoldOut() {
        redis.opsForValue().set("fs:stock:31", "1");

        assertRefusedWithoutAnyWrite(SOLD_OUT, 2, CUSTOMER, DURING);
    }

    // ----- thứ tự khi nhiều điều kiện cùng sai -----

    @Test
    void aMissingKeyWinsOverEveryOtherReason() {
        redis.opsForHash().put("fs:item:31", "status", "REMOVED");
        redis.delete("fs:stock:31");

        assertRefusedWithoutAnyWrite(NO_ITEM, 4, CUSTOMER, END.toEpochMilli());
    }

    @Test
    void theTimeWindowWinsOverWithdrawnLimitAlreadyAndSoldOut() {
        redis.opsForHash().put("fs:item:31", "status", "REMOVED");
        redis.opsForSet().add("fs:buyers:31", CUSTOMER);
        redis.opsForValue().set("fs:stock:31", "0");

        assertRefusedWithoutAnyWrite(NOT_STARTED, 4, CUSTOMER, START.toEpochMilli() - 1);
        assertRefusedWithoutAnyWrite(ENDED, 4, CUSTOMER, END.toEpochMilli());
    }

    @Test
    void withdrawnWinsOverLimitAlreadyAndSoldOut() {
        redis.opsForHash().put("fs:item:31", "status", "REMOVED");
        redis.opsForSet().add("fs:buyers:31", CUSTOMER);
        redis.opsForValue().set("fs:stock:31", "0");

        assertRefusedWithoutAnyWrite(WITHDRAWN, 4, CUSTOMER, DURING);
    }

    @Test
    void theLimitWinsOverAlreadyAndSoldOut() {
        redis.opsForSet().add("fs:buyers:31", CUSTOMER);
        redis.opsForValue().set("fs:stock:31", "0");

        assertRefusedWithoutAnyWrite(LIMIT, 4, CUSTOMER, DURING);
    }

    @Test
    void alreadyWinsOverSoldOut() {
        redis.opsForSet().add("fs:buyers:31", CUSTOMER);
        redis.opsForValue().set("fs:stock:31", "0");

        assertRefusedWithoutAnyWrite(ALREADY, 1, CUSTOMER, DURING);
    }
}
