package vn.giaodoan.order.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Kho giỏ hàng trên Redis thật (research.md D92, FR-010–FR-018): mọi luật nằm trong script Lua nên test gọi thẳng
 * {@link CartStore}. Ca Redis dừng ở {@link CartStoreRedisDownTest} (container riêng).
 */
class CartStoreTest extends OrderIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long RESTAURANT_A = 144;
    private static final long RESTAURANT_B = 145;
    private static final String KEY = "cart:" + CUSTOMER;

    @Autowired
    CartStore store;

    private CartContents cart() {
        return store.read(CUSTOMER);
    }

    private static ErrorCode codeOf(Throwable ex) {
        return ((ApiException) ex).code();
    }

    private Map<String, String> rawHash() {
        String[] lines = redis("HGETALL", KEY).split("\n");
        Map<String, String> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < lines.length; i += 2) {
            map.put(lines[i], lines[i + 1]);
        }
        return map;
    }

    private long pttl() {
        return Long.parseLong(redis("PTTL", KEY));
    }

    @Nested
    class Merging {

        @Test
        void sameDishAndSameNoteAddsTheQuantities() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 3, false);

            assertThat(cart().lines()).extracting(CartLine::dishId, CartLine::note, CartLine::quantity)
                    .containsExactly(tuple(901L, "ít hành", 5));
        }

        @Test
        void theHashHoldsTheRestaurantAndOneFieldPerLine() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 902, null, 1, false);

            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|ít hành", "2"),
                    Map.entry("902|", "1"));
            assertThat(cart().restaurantId()).isEqualTo(RESTAURANT_A);
        }

        @Test
        void aDifferentNoteMakesASeparateLine() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 901, "nhiều hành", 1, false);
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 1, false);

            assertThat(cart().lines()).extracting(CartLine::note, CartLine::quantity)
                    .containsExactlyInAnyOrder(tuple("ít hành", 2), tuple("nhiều hành", 1), tuple(null, 1));
        }

        @Test
        void mergingUpTo99IsAcceptedAndBeyondIsRejectedLeavingTheCartUnchanged() {
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 98, false);
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 1, false);
            assertThat(cart().lines()).extracting(CartLine::quantity).containsExactly(99);

            assertThatThrownBy(() -> store.add(CUSTOMER, RESTAURANT_A, 901, null, 1, false))
                    .satisfies(ex -> assertThat(codeOf(ex)).isEqualTo(ErrorCode.CART_QUANTITY_EXCEEDED));
            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|", "99"));
        }
    }

    @Nested
    class OneRestaurant {

        @Test
        void anotherRestaurantWithoutReplaceIsAConflictNamingTheCurrentRestaurant() {
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 2, false);

            assertThatThrownBy(() -> store.add(CUSTOMER, RESTAURANT_B, 950, null, 1, false))
                    .isInstanceOfSatisfying(CartStore.RestaurantConflictException.class, ex -> {
                        assertThat(ex.code()).isEqualTo(ErrorCode.CART_RESTAURANT_CONFLICT);
                        assertThat(ex.currentRestaurantId()).isEqualTo(RESTAURANT_A);
                    });
            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|", "2"));
        }

        @Test
        void anotherRestaurantWithReplaceKeepsOnlyTheNewDish() {
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 902, "x", 1, false);

            store.add(CUSTOMER, RESTAURANT_B, 950, null, 3, true);

            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "145"), Map.entry("950|", "3"));
        }

        @Test
        void replaceWithTheSameRestaurantKeepsTheCart() {
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 902, null, 1, true);

            assertThat(cart().lines()).hasSize(2);
        }
    }

    @Nested
    class ThirtyLines {

        private void fill(int lines) {
            for (int i = 1; i <= lines; i++) {
                store.add(CUSTOMER, RESTAURANT_A, 1000 + i, null, 1, false);
            }
        }

        @Test
        void theThirtyFirstLineIsRejected() {
            fill(30);

            assertThatThrownBy(() -> store.add(CUSTOMER, RESTAURANT_A, 2000, null, 1, false))
                    .satisfies(ex -> assertThat(codeOf(ex)).isEqualTo(ErrorCode.CART_FULL));
            assertThat(cart().lines()).hasSize(30);
        }

        @Test
        void theThirtyFirstLineIsRejectedEvenForTheSameDishWithANewNote() {
            fill(30);

            assertThatThrownBy(() -> store.add(CUSTOMER, RESTAURANT_A, 1001, "khác", 1, false))
                    .satisfies(ex -> assertThat(codeOf(ex)).isEqualTo(ErrorCode.CART_FULL));
        }

        @Test
        void mergingIntoAnExistingLineIsAcceptedWhenFull() {
            fill(30);

            store.add(CUSTOMER, RESTAURANT_A, 1001, null, 4, false);

            assertThat(cart().lines()).hasSize(30)
                    .filteredOn(line -> line.dishId() == 1001).extracting(CartLine::quantity).containsExactly(5);
        }
    }

    @Nested
    class Updating {

        @Test
        void changesTheQuantity() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 2, false);

            store.update(CUSTOMER, new LineId.Key(901, "ít hành"), 7, false, null);

            assertThat(rawHash()).containsEntry("901|ít hành", "7");
        }

        @Test
        void changesTheNoteKeepingTheQuantity() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 2, false);

            store.update(CUSTOMER, new LineId.Key(901, "ít hành"), null, true, "không hành");

            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|không hành", "2"));
        }

        @Test
        void removesTheNote() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 2, false);

            store.update(CUSTOMER, new LineId.Key(901, "ít hành"), 3, true, null);

            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|", "3"));
        }

        @Test
        void aNoteEqualToAnotherLineOfTheSameDishMergesTheLines() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 901, "không hành", 3, false);

            store.update(CUSTOMER, new LineId.Key(901, "ít hành"), null, true, "không hành");

            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|không hành", "5"));
        }

        @Test
        void mergingBeyond99IsRejectedLeavingTheCartUnchanged() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 50, false);
            store.add(CUSTOMER, RESTAURANT_A, 901, "b", 50, false);

            assertThatThrownBy(() -> store.update(CUSTOMER, new LineId.Key(901, "a"), null, true, "b"))
                    .satisfies(ex -> assertThat(codeOf(ex)).isEqualTo(ErrorCode.CART_QUANTITY_EXCEEDED));
            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|a", "50"),
                    Map.entry("901|b", "50"));
        }

        @Test
        void aNoteEqualToALineOfAnotherDishDoesNotMerge() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 902, "b", 3, false);

            store.update(CUSTOMER, new LineId.Key(901, "a"), null, true, "b");

            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|b", "2"),
                    Map.entry("902|b", "3"));
        }

        @Test
        void anUnknownLineIsNotFound() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 2, false);

            assertThatThrownBy(() -> store.update(CUSTOMER, new LineId.Key(901, "b"), 3, false, null))
                    .satisfies(ex -> assertThat(codeOf(ex)).isEqualTo(ErrorCode.CART_LINE_NOT_FOUND));
            assertThatThrownBy(() -> store.update(CUSTOMER + 1, new LineId.Key(901, "a"), 3, false, null))
                    .satisfies(ex -> assertThat(codeOf(ex)).isEqualTo(ErrorCode.CART_LINE_NOT_FOUND));
            assertThat(redis("EXISTS", "cart:" + (CUSTOMER + 1))).isEqualTo("0");
        }
    }

    @Nested
    class Removing {

        @Test
        void removesOneLine() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 902, null, 3, false);

            store.removeLine(CUSTOMER, new LineId.Key(901, "a"));

            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("902|", "3"));
        }

        @Test
        void removingTheLastLineRemovesTheRestaurantToo() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 2, false);

            store.removeLine(CUSTOMER, new LineId.Key(901, "a"));

            assertThat(redis("EXISTS", KEY)).isEqualTo("0");
            assertThat(cart().restaurantId()).isNull();
            assertThat(cart().lines()).isEmpty();
        }

        @Test
        void removingAnUnknownLineIsNotFound() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 2, false);

            assertThatThrownBy(() -> store.removeLine(CUSTOMER, new LineId.Key(901, null)))
                    .satisfies(ex -> assertThat(codeOf(ex)).isEqualTo(ErrorCode.CART_LINE_NOT_FOUND));
            assertThat(rawHash()).containsEntry("901|a", "2");
        }

        @Test
        void removeLinesRemovesExactlyTheGivenLines() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 1, false);
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 2, false);
            store.add(CUSTOMER, RESTAURANT_A, 902, null, 3, false);
            store.add(CUSTOMER, RESTAURANT_A, 903, null, 4, false);

            store.removeLines(CUSTOMER, List.of(new LineId.Key(901, "a"), new LineId.Key(903, null)));

            assertThat(rawHash()).containsOnly(Map.entry("restaurant", "144"), Map.entry("901|", "2"),
                    Map.entry("902|", "3"));
        }

        @Test
        void removeLinesOfEveryLineEmptiesTheCart() {
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 1, false);
            store.add(CUSTOMER, RESTAURANT_A, 902, null, 1, false);

            store.removeLines(CUSTOMER, List.of(new LineId.Key(901, null), new LineId.Key(902, null)));

            assertThat(redis("EXISTS", KEY)).isEqualTo("0");
        }

        @Test
        void clearDeletesTheKeyAndAnEmptyCartCanBeCleared() {
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 1, false);

            store.clear(CUSTOMER);
            store.clear(CUSTOMER);

            assertThat(redis("EXISTS", KEY)).isEqualTo("0");
        }
    }

    @Nested
    class Expiry {

        private void assertFreshTtl() {
            assertThat(pttl()).isGreaterThan(86_390_000L).isLessThanOrEqualTo(86_400_000L);
        }

        private void shortenTtl() {
            redis("PEXPIRE", KEY, "100000");
        }

        @Test
        void everyWriteResetsTheExpiryTo24Hours() {
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 1, false);
            assertFreshTtl();

            shortenTtl();
            store.add(CUSTOMER, RESTAURANT_A, 901, "a", 1, false);
            assertFreshTtl();

            shortenTtl();
            store.add(CUSTOMER, RESTAURANT_A, 902, null, 1, false);
            assertFreshTtl();

            shortenTtl();
            store.update(CUSTOMER, new LineId.Key(901, "a"), 5, false, null);
            assertFreshTtl();

            shortenTtl();
            store.update(CUSTOMER, new LineId.Key(901, "a"), null, true, "b");
            assertFreshTtl();

            shortenTtl();
            store.removeLine(CUSTOMER, new LineId.Key(902, null));
            assertFreshTtl();

            store.add(CUSTOMER, RESTAURANT_A, 903, null, 1, false);
            shortenTtl();
            store.removeLines(CUSTOMER, List.of(new LineId.Key(903, null)));
            assertFreshTtl();
        }

        @Test
        void readingDoesNotExtendTheExpiry() {
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 1, false);
            shortenTtl();

            CartContents contents = cart();

            assertThat(pttl()).isLessThanOrEqualTo(100_000L);
            assertThat(contents.expiresAt()).isNotNull()
                    .isBefore(clock.instant().plusSeconds(101)).isAfter(clock.instant().plusSeconds(90));
        }

        @Test
        void anExpiredCartReadsAsEmpty() throws InterruptedException {
            store.add(CUSTOMER, RESTAURANT_A, 901, null, 1, false);
            redis("PEXPIRE", KEY, "1");
            Thread.sleep(20);

            CartContents contents = cart();

            assertThat(contents.restaurantId()).isNull();
            assertThat(contents.lines()).isEmpty();
            assertThat(contents.expiresAt()).isNull();
        }
    }

    @Test
    void fortyConcurrentAddsOfDifferentDishesKeepExactlyThirtyLines() throws Exception {
        int threads = 40;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger full = new AtomicInteger();
        Map<String, Integer> otherErrors = new ConcurrentHashMap<>();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                long dishId = 3000 + i;
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        store.add(CUSTOMER, RESTAURANT_A, dishId, null, 1, false);
                    } catch (ApiException ex) {
                        if (ex.code() == ErrorCode.CART_FULL) {
                            full.incrementAndGet();
                        } else {
                            otherErrors.merge(ex.code().name(), 1, Integer::sum);
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(otherErrors).isEmpty();
        assertThat(full.get()).isEqualTo(10);
        assertThat(cart().lines()).hasSize(30);
    }

    @Test
    void anEmptyCartReadsAsEmpty() {
        CartContents contents = cart();

        assertThat(contents.restaurantId()).isNull();
        assertThat(contents.lines()).isEmpty();
        assertThat(contents.expiresAt()).isNull();
        assertThat(contents.isEmpty()).isTrue();
    }

    @Test
    void linesCarryTheirLineId() {
        store.add(CUSTOMER, RESTAURANT_A, 901, "ít hành", 2, false);

        assertThat(cart().lines()).extracting(CartLine::lineId).containsExactly(LineId.encode(901, "ít hành"));
    }
}
