package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * FR-038, FR-025, edge case "xóa đúng lúc Admin xử lý": chủ quán xóa món {@code PENDING} đồng thời Admin duyệt hoặc từ
 * chối. Khóa dòng món xếp hai bên thành hàng. Xóa đến trước: Admin nhận {@code 404 DISH_NOT_FOUND}, không sự kiện. Admin
 * đến trước: quyết định thành công, đúng một sự kiện, rồi món vẫn bị xóa (xóa áp dụng cho mọi trạng thái, không đòi
 * {@code version}). Chủ quán không bao giờ bị lỗi. Hai lần xóa đồng thời: một {@code 204}, một {@code 404}.
 *
 * <p>Hai kiểu test: đua tự do lặp {@value #ROUNDS} vòng, và xếp hàng CHỦ ĐỊNH (một kết nối riêng giữ khóa dòng, cho từng
 * yêu cầu vào hàng chờ khóa theo thứ tự rồi mới nhả) để cả hai thứ tự chắc chắn được chạy.
 */
class ConcurrentDishDeleteTest extends MenuIntegrationTest {

    private static final int ROUNDS = 20;

    @Autowired
    DataSource dataSource;

    private ExecutorService pool;
    private long restaurantId;

    @BeforeEach
    void startPool() {
        pool = Executors.newFixedThreadPool(2);
        restaurantId = approvedRestaurantOf(OWNER).getId();
    }

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    private List<Response> race(Supplier<Response> first, Supplier<Response> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Callable<Response> a = () -> {
            ready.countDown();
            assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
            return first.get();
        };
        Callable<Response> b = () -> {
            ready.countDown();
            assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
            return second.get();
        };
        Future<Response> fa = pool.submit(a);
        Future<Response> fb = pool.submit(b);
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        return List.of(fa.get(60, TimeUnit.SECONDS), fb.get(60, TimeUnit.SECONDS));
    }

    /** Giữ khóa dòng món, cho {@code first} rồi {@code second} vào hàng chờ khóa, sau đó nhả. */
    private List<Response> inOrder(long dishId, Supplier<Response> first, Supplier<Response> second)
            throws Exception {
        Future<Response> fa;
        Future<Response> fb;
        try (Connection blocker = dataSource.getConnection()) {
            blocker.setAutoCommit(false);
            try (Statement statement = blocker.createStatement()) {
                statement.execute("SELECT id FROM dishes WHERE id = " + dishId + " FOR UPDATE");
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
        throw new AssertionError("không thấy đủ " + expected + " yêu cầu chờ khóa dòng món");
    }

    private Response remove(long dishId) {
        return delete(dishUrl(dishId), owner());
    }

    private Response decide(String decision, long dishId) {
        return decision.equals("approve") ? approveDish(dishId, admin()) : rejectDish(dishId, "Không đạt", admin());
    }

    private List<String> eventsOf(long dishId) {
        return jdbc.queryForList("SELECT event_type FROM outbox_events WHERE aggregate_type = 'Dish' "
                + "AND aggregate_id = ?", String.class, String.valueOf(dishId));
    }

    private void assertDeletedWithoutDecision(long id, Response ownerResponse, Response adminResponse, String when) {
        assertThat(ownerResponse.status()).as("%s: %s", when, ownerResponse.text()).isEqualTo(204);
        assertThat(adminResponse.status()).as("%s: %s", when, adminResponse.text()).isEqualTo(404);
        assertThat(adminResponse.json().get("code").asString()).as(when).isEqualTo("DISH_NOT_FOUND");
        Map<String, Object> row = dishRow(id);
        assertThat(row.get("deleted_at")).as(when).isNotNull();
        assertThat(row.get("approval_status")).as(when).isEqualTo("PENDING");
        assertThat(row.get("reviewed_by")).as(when).isNull();
        assertThat(row.get("version")).as(when).isEqualTo(1);
        assertThat(eventsOf(id)).as("%s: không sự kiện", when).isEmpty();
    }

    private void assertDecidedThenDeleted(long id, String decision, Response ownerResponse, Response adminResponse,
            String when) {
        boolean approve = decision.equals("approve");
        assertThat(adminResponse.status()).as("%s: %s", when, adminResponse.text()).isEqualTo(200);
        assertThat(ownerResponse.status()).as("%s: %s", when, ownerResponse.text()).isEqualTo(204);
        Map<String, Object> row = dishRow(id);
        assertThat(row.get("deleted_at")).as(when).isNotNull();
        assertThat(row.get("approval_status")).as("%s: quyết định còn nguyên", when)
                .isEqualTo(approve ? "APPROVED" : "REJECTED");
        assertThat(row.get("reviewed_by")).as(when).isEqualTo(ADMIN_ID);
        assertThat(row.get("version")).as(when).isEqualTo(2);
        assertThat(eventsOf(id)).as("%s: đúng một sự kiện", when)
                .containsExactly(approve ? "DishApproved" : "DishRejected");
    }

    @ParameterizedTest(name = "Admin {0} đua với chủ quán xóa món PENDING")
    @ValueSource(strings = { "approve", "reject" })
    void anAdminDecisionRacingADeleteIsConsistent(String decision) throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = dishes().dish(restaurantId).create().getId();

            List<Response> responses = race(() -> decide(decision, id), () -> remove(id));

            Response adminResponse = responses.get(0);
            Response ownerResponse = responses.get(1);
            if (adminResponse.status() == 200) {
                assertDecidedThenDeleted(id, decision, ownerResponse, adminResponse, "vòng " + round);
            } else {
                assertDeletedWithoutDecision(id, ownerResponse, adminResponse, "vòng " + round);
            }
            assertThat(pageIds(get(ADMIN_DISHES + "/pending", admin()).json())).isEmpty();
            assertImagesMatchRows();
        }
    }

    @ParameterizedTest(name = "xóa xếp hàng trước Admin {0}: Admin nhận 404, không sự kiện")
    @ValueSource(strings = { "approve", "reject" })
    void whenTheDeleteIsFirstTheAdminGets404AndNoEventIsWritten(String decision) throws Exception {
        long id = dishes().dish(restaurantId).create().getId();

        List<Response> responses = inOrder(id, () -> remove(id), () -> decide(decision, id));

        assertDeletedWithoutDecision(id, responses.get(0), responses.get(1), "xóa trước");
    }

    @ParameterizedTest(name = "Admin {0} xếp hàng trước lệnh xóa: cả hai thành công, đúng một sự kiện")
    @ValueSource(strings = { "approve", "reject" })
    void whenTheAdminIsFirstTheDecisionStandsAndTheDeleteStillSucceeds(String decision) throws Exception {
        long id = dishes().dish(restaurantId).create().getId();

        List<Response> responses = inOrder(id, () -> decide(decision, id), () -> remove(id));

        assertDecidedThenDeleted(id, decision, responses.get(1), responses.get(0), "Admin trước");
    }

    private void assertOneDeleteWins(long id, List<Response> responses, String when) {
        assertThat(responses.stream().map(Response::status).sorted().toList())
                .as("%s: %s", when, responses.stream().map(Response::text).toList()).containsExactly(204, 404);
        Response loser = responses.stream().filter(r -> r.status() == 404).findFirst().orElseThrow();
        assertThat(loser.json().get("code").asString()).as(when).isEqualTo("DISH_NOT_FOUND");
        assertThat(dishRow(id).get("version")).as("%s: xóa đúng một lần", when).isEqualTo(1);
        assertThat(dishRow(id).get("deleted_at")).isNotNull();
    }

    @Test
    void twoConcurrentDeletesGiveOneSuccessAndOneNotFound() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = dishes().dish(restaurantId).create().getId();

            assertOneDeleteWins(id, race(() -> remove(id), () -> remove(id)), "vòng " + round);
        }
        assertThat(outboxCount()).isZero();
    }

    @Test
    void aSecondDeleteQueuedBehindTheFirstGets404() throws Exception {
        long id = dishes().dish(restaurantId).create().getId();

        assertOneDeleteWins(id, inOrder(id, () -> remove(id), () -> remove(id)), "xếp hàng");
    }
}
