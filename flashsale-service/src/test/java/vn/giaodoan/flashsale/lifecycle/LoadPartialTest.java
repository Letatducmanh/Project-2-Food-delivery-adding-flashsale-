package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/**
 * Nạp dở dang được vá, không ghi đè (tasks.md T052; FR-303; research.md D194, D195): có {@code fs:item} mà thiếu
 * {@code fs:stock} (hoặc ngược lại) là bất thường; lượt nạp kế tiếp chỉ tạo phần thiếu, ghi WARN kèm mã đăng ký. Món chưa
 * có khóa nào là "chưa nạp", không phải dở dang, không WARN. Cùng {@code LuaScriptsTest} là test đỏ của ĐỘT BIẾN M1.
 */
class LoadPartialTest extends LoadTestBase {

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private Logger loaderLogger;

    @BeforeEach
    void captureLogs() {
        loaderLogger = (Logger) LoggerFactory.getLogger(SessionLoader.class);
        loaderLogger.setLevel(Level.ALL);
        logs.start();
        loaderLogger.addAppender(logs);
    }

    @AfterEach
    void detachLogs() {
        loaderLogger.detachAppender(logs);
    }

    private List<ILoggingEvent> warnings() {
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN).toList();
    }

    @Test
    void aFreshItemWithNoKeysIsNotLoadedHalfwayAndRaisesNoWarning() {
        approvedItem(901, 10);

        load();

        assertThat(warnings()).isEmpty();
    }

    @Test
    void aMissingStockIsPatchedFromTotalMinusSoldAndTheHashIsLeftAlone() {
        long item = approvedItem(901, 10);
        load();
        redis.opsForHash().put("fs:item:" + item, "dishName", "Dấu vết");
        redis.delete("fs:stock:" + item);

        LoadResult result = load();

        assertThat(result.loadedItemIds()).containsExactly(item);
        assertThat(redis.opsForValue().get("fs:stock:" + item)).isEqualTo("10");
        assertThat(redis.opsForHash().get("fs:item:" + item, "dishName")).as("hash không bị ghi đè").isEqualTo("Dấu vết");
        assertThat(warnings()).hasSize(1);
        assertThat(warnings().get(0).getFormattedMessage()).contains(Long.toString(item));
    }

    @Test
    void aMissingHashIsPatchedAndTheDecrementedStockIsKept() {
        long item = approvedItem(901, 10);
        load();
        redis.opsForValue().decrement("fs:stock:" + item, 4);
        redis.delete("fs:item:" + item);

        LoadResult result = load();

        assertThat(result.loadedItemIds()).containsExactly(item);
        assertThat(redis.opsForValue().get("fs:stock:" + item)).as("tồn kho đã giảm được giữ nguyên").isEqualTo("6");
        assertThat(redis.opsForHash().entries("fs:item:" + item)).containsEntry("dishId", "901")
                .containsEntry("status", "APPROVED");
        assertThat(warnings()).hasSize(1);
        assertThat(warnings().get(0).getFormattedMessage()).contains(Long.toString(item));
    }

    @Test
    void aStockThatIsZeroIsAFullyLoadedItemNotAMissingOne() {
        long item = approvedItem(901, 10);
        load();
        redis.opsForValue().set("fs:stock:" + item, "0");
        int before = RESTAURANT.requestCount();

        LoadResult result = load();

        assertThat(result.loadedItemIds()).containsExactly(item);
        assertThat(redis.opsForValue().get("fs:stock:" + item)).isEqualTo("0");
        assertThat(RESTAURANT.requestCount()).as("hết suất không bị coi là thiếu").isEqualTo(before);
        assertThat(warnings()).isEmpty();
    }

    @Test
    void aPatchedKeyGetsTheSameAbsoluteExpiryAsTheRest() {
        long item = approvedItem(901, 10);
        load();
        redis.delete("fs:stock:" + item);

        load();

        assertThat(expireTimeOf("fs:stock:" + item)).isPositive();
        assertThat(expireTimeOf("fs:item:" + item) - expireTimeOf("fs:stock:" + item)).isBetween(-5_000L, 5_000L);
    }
}
