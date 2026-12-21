package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

/**
 * Lọc món đủ điều kiện khi nạp (tasks.md T054, dải 4a: chỉ dùng {@code SessionLoader}; FR-312, FR-213, SC-010; research.md
 * D194): kiểm lại qua order-lookup món còn {@code APPROVED}, chưa xóa mềm, và quán còn {@code APPROVED}; không đạt thì BỎ QUA
 * món (không nạp, KHÔNG đổi database). Món {@code available=false} và quán {@code PAUSED} vẫn được nạp. Các ca cần
 * {@code runOnce} (phiên vẫn mở, không nạp thêm sau {@code ACTIVE}) là các phương thức dải 4b ở cuối lớp này.
 */
class LoadFilterTest extends LifecycleTestBase {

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

    private Map<String, Object> rowOf(long itemId) {
        return jdbc.queryForMap("SELECT status, version, updated_at, review_note, reviewed_by FROM flash_sale_items "
                + "WHERE id = ?", itemId);
    }

    /** Ba đăng ký APPROVED; món thứ ba bị làm hỏng theo {@code breakage}; trả mã ba đăng ký. */
    private long[] threeItemsWithTheThirdBroken(String breakage) {
        long item1 = approvedItem(901, 10);
        long item2 = approvedItem(902, 10);
        long item3 = approvedItem(903, 10);
        switch (breakage) {
            case "dish removed from restaurant-service" -> RESTAURANT.removeDish(903);
            case "dish deleted" -> RESTAURANT.putDish(903, RESTAURANT_ID, "Món 903", 50_000, "APPROVED", true, true, true);
            case "dish approval REMOVED" ->
                    RESTAURANT.putDish(903, RESTAURANT_ID, "Món 903", 50_000, "REMOVED", false, true, true);
            case "dish approval PENDING" ->
                    RESTAURANT.putDish(903, RESTAURANT_ID, "Món 903", 50_000, "PENDING", false, true, true);
            case "restaurant not approved" -> {
                RESTAURANT.putRestaurant(145, "Quán chờ duyệt", MERCHANT, "PENDING", "OPEN", 0)
                        .putSellableDish(903, 145, "Món 903", 50_000);
                jdbc.update("UPDATE flash_sale_items SET restaurant_id = 145 WHERE id = ?", item3);
            }
            default -> throw new IllegalArgumentException(breakage);
        }
        return new long[] {item1, item2, item3};
    }

    @ParameterizedTest
    @ValueSource(strings = {"dish removed from restaurant-service", "dish deleted", "dish approval REMOVED",
            "dish approval PENDING", "restaurant not approved"})
    void aBrokenItemIsSkippedWhileTheOthersAreLoadedAndTheRegistrationIsUntouched(String breakage) {
        long[] items = threeItemsWithTheThirdBroken(breakage);
        Map<String, Object> before = rowOf(items[2]);

        LoadResult result = load();

        assertThat(result.loadedItemIds()).containsExactlyInAnyOrder(items[0], items[1]);
        assertThat(result.skippedItemIds()).containsExactly(items[2]);
        assertThat(redis.hasKey("fs:item:" + items[0])).isTrue();
        assertThat(redis.hasKey("fs:stock:" + items[1])).isTrue();
        assertThat(redis.hasKey("fs:item:" + items[2])).isFalse();
        assertThat(redis.hasKey("fs:stock:" + items[2])).isFalse();
        assertThat(rowOf(items[2])).as("đăng ký bị bỏ qua giữ nguyên trạng thái, version, không ghi lý do").isEqualTo(before);
        assertThat(rowOf(items[2]).get("status")).isEqualTo("APPROVED");
        assertThat(logs.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage()).contains(Long.toString(items[2]));
        });
    }

    @Test
    void theSkipLogHasTheItemIdAndAReasonButNoPersonalData() {
        long[] items = threeItemsWithTheThirdBroken("dish removed from restaurant-service");

        load();

        String message = logs.list.stream().map(ILoggingEvent::getFormattedMessage)
                .filter(text -> text.contains(Long.toString(items[2]))).findFirst().orElseThrow();
        assertThat(message).contains("DISH_MISSING").doesNotContain("Bún Chả Hàng Mành").doesNotContain("Món 903");
    }

    @Test
    void aDishThatIsOutOfStockAndARestaurantThatIsPausedAreStillLoaded() {
        RESTAURANT.putRestaurant(RESTAURANT_ID, "Bún Chả Hàng Mành", MERCHANT, "APPROVED", "PAUSED", 15_000);
        long item = approvedItem(901, 10);
        RESTAURANT.putDish(901, RESTAURANT_ID, "Món 901", 50_000, "APPROVED", false, false, true);

        LoadResult result = load();

        assertThat(result.loadedItemIds()).containsExactly(item);
        assertThat(result.skippedItemIds()).isEmpty();
        assertThat(redis.opsForValue().get("fs:stock:" + item)).isEqualTo("10");
    }

    @Test
    void aSkippedItemThatRecoversIsLoadedOnALaterLoadBeforeTheSessionOpens() {
        long[] items = threeItemsWithTheThirdBroken("dish removed from restaurant-service");
        assertThat(load().skippedItemIds()).containsExactly(items[2]);
        // món hồi phục ở restaurant-service (A11)
        RESTAURANT.putSellableDish(903, RESTAURANT_ID, "Món 903", 50_000);

        LoadResult result = load();

        assertThat(result.loadedItemIds()).containsExactlyInAnyOrder(items[0], items[1], items[2]);
        assertThat(result.skippedItemIds()).isEmpty();
        assertThat(redis.hasKey("fs:stock:" + items[2])).isTrue();
    }

    @Test
    void onlyApprovedRegistrationsAreLoaded() {
        long approved = approvedItem(901, 10);
        RESTAURANT.putSellableDish(902, RESTAURANT_ID, "Món 902", 50_000);
        fixtures.insertItem(sessionId, 902, RESTAURANT_ID, MERCHANT, 10, "PENDING");
        RESTAURANT.putSellableDish(903, RESTAURANT_ID, "Món 903", 50_000);
        fixtures.insertItem(sessionId, 903, RESTAURANT_ID, MERCHANT, 10, "REJECTED");

        LoadResult result = load();

        assertThat(result.loadedItemIds()).containsExactly(approved);
        assertThat(result.skippedItemIds()).isEmpty();
        assertThat(redis.keys("fs:item:*")).containsExactly("fs:item:" + approved);
        assertThat(RESTAURANT.receivedDishIds()).isEqualTo(List.of(List.of(901L)));
    }

    @Test
    void aSessionWithoutApprovedRegistrationsLoadsOnlyTheSessionKeyAndAsksNothing() {
        fixtures.insertItem(sessionId, 902, RESTAURANT_ID, MERCHANT, 10, "PENDING");

        LoadResult result = load();

        assertThat(result.loadedItemIds()).isEmpty();
        assertThat(result.skippedItemIds()).isEmpty();
        assertThat(fsKeys()).containsExactly("fs:session:" + sessionId);
        assertThat(RESTAURANT.requestCount()).isZero();
    }

    // ================================================================ dải 4b: dùng LifecycleService.runOnce

    @Test
    void aSessionWithASkippedItemStillOpensAndTheEventCountsOnlyTheLoadedItems() {
        long[] items = threeItemsWithTheThirdBroken("dish removed from restaurant-service");

        LifecycleSummary summary = lifecycle.runOnce(START);

        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("ACTIVE");
        assertThat(summary.opened()).isEqualTo(1);
        assertThat(payloadOf(onlyOutboxRow()).get("itemCount").asInt()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status FROM flash_sale_items WHERE id = ?", String.class, items[2]))
                .isEqualTo("APPROVED");
    }

    @Test
    void afterTheSessionIsActiveNothingNewIsLoadedNeitherANewApprovalNorARecoveredSkippedItem() {
        long[] items = threeItemsWithTheThirdBroken("dish removed from restaurant-service");
        lifecycle.runOnce(START);
        // món bị bỏ qua hồi phục và một đăng ký APPROVED mới xuất hiện SAU khi phiên đã ACTIVE
        RESTAURANT.putSellableDish(903, RESTAURANT_ID, "Món 903", 50_000).putSellableDish(950, RESTAURANT_ID,
                "Món 950", 50_000);
        long late = fixtures.insertItem(sessionId, 950, RESTAURANT_ID, MERCHANT, 10, "APPROVED");
        int before = RESTAURANT.requestCount();

        lifecycle.runOnce(START.plusSeconds(30));
        lifecycle.runOnce(START.plusSeconds(60));

        assertThat(redis.hasKey("fs:item:" + items[2])).as("món bị bỏ qua không được nạp sau ACTIVE").isFalse();
        assertThat(redis.hasKey("fs:stock:" + items[2])).isFalse();
        assertThat(redis.hasKey("fs:item:" + late)).as("đăng ký mới không được nạp sau ACTIVE").isFalse();
        assertThat(redis.hasKey("fs:stock:" + late)).isFalse();
        assertThat(RESTAURANT.requestCount()).as("sau ACTIVE không gọi order-lookup").isEqualTo(before);
    }
}
