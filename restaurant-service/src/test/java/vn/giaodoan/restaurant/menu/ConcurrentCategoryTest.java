package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;

/**
 * FR-006 "kể cả khi đồng thời", FR-008, FR-011: thao tác danh mục đồng thời. Khóa dòng nhà hàng làm {@code max + 1} và
 * sắp xếp nguyên tử; chỉ mục duy nhất là lưới chốt cho tên trùng; khóa ngoại ghép bảo đảm món không bao giờ trỏ danh mục
 * đã xóa hoặc của quán khác. Hai kiểu test: đua tự do nhiều vòng, và xếp hàng CHỦ ĐỊNH (một kết nối riêng giữ khóa dòng,
 * cho các yêu cầu vào hàng chờ theo thứ tự rồi mới nhả).
 */
class ConcurrentCategoryTest extends MenuIntegrationTest {

    private static final int ROUNDS = 20;
    private static final int PARALLEL = 10;

    @Autowired
    DataSource dataSource;

    private ExecutorService pool;
    private long restaurantId;

    @BeforeEach
    void startPool() {
        pool = Executors.newFixedThreadPool(PARALLEL);
        restaurantId = approvedRestaurantOf(OWNER).getId();
    }

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    private List<Response> together(List<Supplier<Response>> requests) throws Exception {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Response>> futures = new ArrayList<>();
        for (Supplier<Response> request : requests) {
            Callable<Response> task = () -> {
                ready.countDown();
                assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
                return request.get();
            };
            futures.add(pool.submit(task));
        }
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        List<Response> responses = new ArrayList<>();
        for (Future<Response> future : futures) {
            responses.add(future.get(60, TimeUnit.SECONDS));
        }
        return responses;
    }

    /** Giữ khóa dòng do {@code lockSql} chọn, cho {@code first} rồi {@code second} vào hàng chờ khóa, sau đó nhả. */
    private List<Response> inOrder(String lockSql, Supplier<Response> first, Supplier<Response> second)
            throws Exception {
        Future<Response> fa;
        Future<Response> fb;
        try (Connection blocker = dataSource.getConnection()) {
            blocker.setAutoCommit(false);
            try (Statement statement = blocker.createStatement()) {
                statement.execute(lockSql);
                fa = pool.submit(first::get);
                awaitLockWaiters(1);
                fb = pool.submit(second::get);
                awaitLockWaiters(2);
            } finally {
                blocker.rollback();
                blocker.setAutoCommit(true);
            }
        }
        return List.of(fa.get(60, TimeUnit.SECONDS), fb.get(60, TimeUnit.SECONDS));
    }

    private void awaitLockWaiters(int expected) throws SQLException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbc.queryForObject("SELECT COUNT(*) FROM pg_stat_activity "
                    + "WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class);
            if (waiting != null && waiting >= expected) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("không thấy đủ " + expected + " yêu cầu chờ khóa");
    }

    private String lockRestaurant() {
        return "SELECT id FROM restaurants WHERE id = " + restaurantId + " FOR UPDATE";
    }

    private Response create(String name) {
        return postJson(MENU_CATEGORIES, owner(), JSON.writeValueAsString(Map.of("name", name)));
    }

    private Response reorder(List<Long> ids) {
        return putJson(MENU_CATEGORIES + "/order", owner(), "{\"categoryIds\":" + ids + "}");
    }

    private Response remove(long categoryId) {
        return delete(RestaurantRequests.categoryPath(categoryId), owner());
    }

    private List<Integer> displayOrders() {
        return jdbc.queryForList("SELECT display_order::int FROM menu_categories WHERE restaurant_id = ? "
                + "ORDER BY display_order, id", Integer.class, restaurantId);
    }

    private List<Long> orderedIds() {
        return jdbc.queryForList("SELECT id FROM menu_categories WHERE restaurant_id = ? ORDER BY display_order, id",
                Long.class, restaurantId);
    }

    private List<Long> threeCategories(String suffix) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.add(dishes().category(restaurantId, "Có sẵn " + i + suffix, i).getId());
        }
        return ids;
    }

    private void deleteAllCategories() {
        jdbc.update("DELETE FROM menu_categories WHERE restaurant_id = ?", restaurantId);
    }

    // ----- tạo đồng thời -----

    @Test
    void tenParallelCreationsOfTheSameNameGiveOneSuccess() throws Exception {
        for (int round = 1; round <= 5; round++) {
            String name = "Món chính " + round;
            List<Supplier<Response>> requests = IntStream.range(0, PARALLEL)
                    .<Supplier<Response>>mapToObj(i -> () -> create(name)).toList();

            List<Response> responses = together(requests);

            assertThat(responses.stream().map(Response::status).sorted().toList()).as("vòng %d", round)
                    .containsExactly(201, 409, 409, 409, 409, 409, 409, 409, 409, 409);
            responses.stream().filter(r -> r.status() == 409)
                    .forEach(r -> assertError(r, 409, "CATEGORY_NAME_TAKEN", "name"));
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM menu_categories WHERE name = ?", Integer.class,
                    name)).as("vòng %d", round).isEqualTo(1);
        }
        assertThat(displayOrders()).containsExactly(0, 1, 2, 3, 4);
    }

    @Test
    void parallelCreationsOfDifferentNamesNeverShareADisplayOrder() throws Exception {
        for (int round = 1; round <= 5; round++) {
            int current = round;
            List<Supplier<Response>> requests = IntStream.range(0, PARALLEL)
                    .<Supplier<Response>>mapToObj(i -> () -> create("Danh mục " + current + "-" + i)).toList();

            List<Response> responses = together(requests);

            assertThat(responses).as("vòng %d", round).allSatisfy(r -> assertThat(r.status()).isEqualTo(201));
            assertThat(displayOrders()).as("vòng %d", round)
                    .containsExactlyElementsOf(IntStream.range(0, PARALLEL).boxed().toList());
            assertThat(responses.stream().map(r -> r.json().get("displayOrder").asInt()).distinct().count())
                    .isEqualTo(PARALLEL);
            deleteAllCategories();
        }
    }

    @Test
    void aCreationQueuedBehindAnotherTakesTheNextDisplayOrder() throws Exception {
        List<Response> responses = inOrder(lockRestaurant(), () -> create("Trước"), () -> create("Sau"));

        assertThat(responses).allSatisfy(r -> assertThat(r.status()).as(r.text()).isEqualTo(201));
        assertThat(responses.get(0).json().get("displayOrder").asInt()).isZero();
        assertThat(responses.get(1).json().get("displayOrder").asInt()).isEqualTo(1);
        assertThat(displayOrders()).containsExactly(0, 1);
    }

    // ----- sắp xếp đồng thời tạo -----

    @Test
    void aReorderRacingACreationStaysConsistent() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            List<Long> ids = threeCategories("-" + round);
            List<Long> reversed = ids.reversed();

            List<Response> responses = together(List.of(() -> reorder(reversed), () -> create("Mới")));

            Response reordered = responses.get(0);
            Response created = responses.get(1);
            assertThat(created.status()).as("vòng %d: %s", round, created.text()).isEqualTo(201);
            long newId = created.json().get("id").asLong();
            List<Long> expected = new ArrayList<>(reordered.status() == 200 ? reversed : ids);
            expected.add(newId);
            if (reordered.status() != 200) {
                assertError(reordered, 409, "CATEGORY_LIST_CHANGED");
            }
            assertThat(orderedIds()).as("vòng %d", round).containsExactlyElementsOf(expected);
            assertThat(displayOrders()).as("vòng %d", round).containsExactly(0, 1, 2, 3);
            deleteAllCategories();
        }
    }

    @Test
    void aReorderQueuedBehindACreationSeesTheNewCategoryAndIsRejected() throws Exception {
        List<Long> ids = threeCategories("");

        List<Response> responses = inOrder(lockRestaurant(), () -> create("Mới"), () -> reorder(ids.reversed()));

        assertThat(responses.get(0).status()).as(responses.get(0).text()).isEqualTo(201);
        assertError(responses.get(1), 409, "CATEGORY_LIST_CHANGED");
        assertThat(orderedIds()).containsExactly(ids.get(0), ids.get(1), ids.get(2),
                responses.get(0).json().get("id").asLong());
    }

    @Test
    void aCreationQueuedBehindAReorderGoesAfterTheNewOrder() throws Exception {
        List<Long> ids = threeCategories("");

        List<Response> responses = inOrder(lockRestaurant(), () -> reorder(ids.reversed()), () -> create("Mới"));

        assertThat(responses.get(0).status()).as(responses.get(0).text()).isEqualTo(200);
        assertThat(responses.get(1).status()).as(responses.get(1).text()).isEqualTo(201);
        assertThat(orderedIds()).containsExactly(ids.get(2), ids.get(1), ids.get(0),
                responses.get(1).json().get("id").asLong());
        assertThat(displayOrders()).containsExactly(0, 1, 2, 3);
    }

    // ----- xóa danh mục đồng thời tạo món gắn vào nó -----

    private Response addDishTo(long categoryId) {
        return addDish(owner(), RestaurantRequests.validDish().field("categoryId", Long.toString(categoryId)));
    }

    private void assertNoDishPointsAtAMissingOrForeignCategory(String when) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dishes d WHERE d.category_id IS NOT NULL AND NOT EXISTS "
                + "(SELECT 1 FROM menu_categories c WHERE c.id = d.category_id AND c.restaurant_id = d.restaurant_id)",
                Integer.class)).as(when).isZero();
    }

    private int dishCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM dishes", Integer.class);
    }

    @Test
    void deletingACategoryWhileADishIsAddedToItNeverLeavesADanglingReference() throws Exception {
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        dishes().category(other, "Của quán khác", 0);
        for (int round = 1; round <= ROUNDS; round++) {
            long categoryId = dishes().category(restaurantId, "Đua " + round, 0).getId();
            int before = dishCount();

            List<Response> responses = together(List.of(() -> addDishTo(categoryId), () -> remove(categoryId)));

            Response added = responses.get(0);
            Response removed = responses.get(1);
            assertThat(removed.status()).as("vòng %d: %s", round, removed.text()).isEqualTo(204);
            if (added.status() == 201) {
                long dishId = added.json().get("id").asLong();
                assertThat(dishRow(dishId).get("category_id")).as("vòng %d", round).isNull();
                assertThat(dishCount()).isEqualTo(before + 1);
            } else {
                assertError(added, 400, "VALIDATION_ERROR", "categoryId");
                assertThat(dishCount()).as("vòng %d: không tạo món", round).isEqualTo(before);
            }
            assertNoDishPointsAtAMissingOrForeignCategory("vòng " + round);
            assertImagesMatchRows();
            assertNoDishImageParts();
        }
    }

    private String lockCategory(long categoryId) {
        return "SELECT id FROM menu_categories WHERE id = " + categoryId + " FOR UPDATE";
    }

    @Test
    void aDishInsertedBeforeTheDeletionLosesTheCategory() throws Exception {
        long categoryId = dishes().category(restaurantId, "Bỏ", 0).getId();

        List<Response> responses = inOrder(lockCategory(categoryId), () -> addDishTo(categoryId),
                () -> remove(categoryId));

        assertThat(responses.get(0).status()).as(responses.get(0).text()).isEqualTo(201);
        assertThat(responses.get(1).status()).as(responses.get(1).text()).isEqualTo(204);
        assertThat(dishRow(responses.get(0).json().get("id").asLong()).get("category_id")).isNull();
        assertNoDishPointsAtAMissingOrForeignCategory("món trước");
        assertImagesMatchRows();
    }

    @Test
    void aDishInsertedAfterTheDeletionIsRejectedAndLeavesNoFile() throws Exception {
        long categoryId = dishes().category(restaurantId, "Bỏ", 0).getId();

        List<Response> responses = inOrder(lockCategory(categoryId), () -> remove(categoryId),
                () -> addDishTo(categoryId));

        assertThat(responses.get(0).status()).as(responses.get(0).text()).isEqualTo(204);
        assertError(responses.get(1), 400, "VALIDATION_ERROR", "categoryId");
        assertThat(dishCount()).isZero();
        assertImagesMatchRows();
        assertNoDishImageParts();
    }
}
