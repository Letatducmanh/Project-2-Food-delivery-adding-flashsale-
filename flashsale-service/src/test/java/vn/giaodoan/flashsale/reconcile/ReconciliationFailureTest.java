package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import vn.giaodoan.flashsale.redis.FlashSaleKeys;

/**
 * Redis và cơ sở dữ liệu lỗi (tính năng 015, T094; US3 kịch bản 8; FR-307, FR-403). Phiên ở ô 1 cũ hơn nên được xét trước
 * phiên ở ô 0.
 */
class ReconciliationFailureTest extends ReconciliationTestBase {

    @Test
    void nothingIsWrittenWhileRedisCannotBeRead() {
        ActiveSession session = ended(0);
        long itemId = item(session, 5);
        pauseRedis();

        List<String> events = logged(this::run);

        assertThat(rowCount()).isZero();
        assertThat(reconciledAt(session)).isNull();
        assertThat(warnings(events)).isNotEmpty();

        unpauseRedis();
        run();

        assertThat(rows(itemId)).containsExactly(line(5, 5, 0, 0));
        assertThat(reconciledAt(session)).isNotNull();
    }

    @Test
    void anUnusableDatabaseStopsTheWholeRunAndLeavesNoHalfWrittenResult() {
        ActiveSession first = ended(1);
        long firstWritten = item(first, 5);
        long firstFailing = item(first, 5);
        ActiveSession later = ended(0);
        long laterItem = item(later, 5);
        // 57P01: HikariCP bỏ kết nối, nên lỗi của rollback đè lên lỗi gốc
        failInsertsFor("57P01", firstFailing);
        Map<String, String> keys = snapshot();

        List<String> events = logged(this::run);

        assertThat(rowCount()).isZero();
        assertThat(reconciledAt(first)).isNull();
        assertThat(reconciledAt(later)).as("cả lượt chạy dừng").isNull();
        assertThat(snapshot()).isEqualTo(keys);
        assertThat(warnings(events)).singleElement().asString().contains("cơ sở dữ liệu không dùng được");

        dropInsertFailure();
        run();

        assertThat(rows(firstWritten)).containsExactly(line(5, 5, 0, 0));
        assertThat(rows(firstFailing)).containsExactly(line(5, 5, 0, 0));
        assertThat(rows(laterItem)).containsExactly(line(5, 5, 0, 0));
    }

    @Test
    void theFailureOfOneSessionDoesNotStopTheOthers() {
        ActiveSession failing = ended(1);
        long failingItem = item(failing, 5);
        ActiveSession later = ended(0);
        long laterItem = item(later, 5);
        failInsertsFor("23514", failingItem);
        Map<String, String> keys = snapshot(keysOf(failing, failingItem));

        List<String> events = logged(this::run);

        assertThat(rows(laterItem)).containsExactly(line(5, 5, 0, 0));
        assertThat(rows(failingItem)).isEmpty();
        assertThat(reconciledAt(failing)).isNull();
        assertThat(snapshot()).isEqualTo(keys);
        assertThat(warnings(events)).singleElement().asString().contains("sessionId=" + failing.id(),
                "SQLState=23514");
    }

    @Test
    void theLogsCarryNeitherExceptionMessagesNorKeyValues() {
        ActiveSession failing = ended(1);
        long failingItem = item(failing, 5);
        ActiveSession unreadable = ended(0);
        long unreadableItem = item(unreadable, 5);
        redis.opsForValue().set(FlashSaleKeys.stock(unreadableItem), "GIA-TRI-KHOA-BI-MAT");
        failInsertsFor("23514", failingItem);

        List<String> events = logged(this::run);

        assertThat(events).hasSizeGreaterThanOrEqualTo(2);
        assertThat(String.join("\n", events)).doesNotContain("test: ghi lỗi").doesNotContain("GIA-TRI-KHOA-BI-MAT");
    }
}
