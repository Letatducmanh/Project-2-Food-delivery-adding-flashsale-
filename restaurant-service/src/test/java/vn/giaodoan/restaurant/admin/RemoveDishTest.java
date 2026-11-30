package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.MenuCategory;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US6, đường 21 ({@code POST /admin/dishes/{dishId}/remove}; contracts/admin-dish-api.md mục 6, 7; FR-030, FR-031,
 * FR-038, SC-004; scenario 1 đến 5, 7): chỉ gỡ món {@code APPROVED}, lý do bắt buộc, {@code REMOVED} là trạng thái cuối,
 * không ghi sự kiện. Thứ tự: lý do (400) → món (404) → trạng thái (409).
 *
 * <p>Đồng thời: đua tự do {@value #ROUNDS} vòng, và xếp hàng CHỦ ĐỊNH (một kết nối riêng giữ khóa dòng món, cho hai yêu
 * cầu vào hàng chờ khóa theo thứ tự rồi mới nhả). Gỡ đến trước: lần sửa mang {@code version} cũ nhận
 * {@code 409 STALE_VERSION}, mở lại món rồi sửa nhận {@code 409 DISH_REMOVED}. Sửa đến trước: món về {@code PENDING} nên
 * gỡ nhận {@code 409 DISH_STATE_INVALID}.
 */
class RemoveDishTest extends MenuIntegrationTest {

    private static final int ROUNDS = 20;
    private static final Instant OLD = Instant.parse("2026-11-20T08:00:00Z");
    private static final String REASON = "Món vi phạm quy định về nguồn gốc";

    @Autowired
    DataSource dataSource;

    private ExecutorService pool;
    private long restaurantId;

    @BeforeEach
    void setUp() {
        pool = Executors.newFixedThreadPool(2);
        restaurantId = approvedRestaurantOf(OWNER).getId();
    }

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    private Dish dishIn(DishStatus status) {
        return dishes().dish(restaurantId).submittedAt(OLD).status(status).create();
    }

    private JsonNode ok(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private void assertUnchanged(Dish dish, Map<String, Object> row, Response response, int status, String code,
            String... fields) {
        assertError(response, status, code, fields);
        assertThat(dishRow(dish.getId())).isEqualTo(row);
        assertThat(outboxCount()).isZero();
    }

    private String publicImage(long dishId) {
        return "/dishes/" + dishId + "/image";
    }

    // ----- gỡ thành công -----

    @Test
    void anApprovedDishIsRemovedWithTheReasonTheAdminAndTheTimeAndNoEvent() {
        Dish dish = dishes().dish(restaurantId).submittedAt(OLD).resubmitted(true).available(false)
                .status(DishStatus.APPROVED).create();
        Map<String, Object> row = dishRow(dish.getId());
        Instant before = Instant.now().minusSeconds(5);

        JsonNode view = ok(removeDish(dish.getId(), "  " + REASON + "  ", admin()));

        assertThat(view.get("approvalStatus").asString()).isEqualTo("REMOVED");
        assertThat(view.get("reviewNote").asString()).isEqualTo(REASON);
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(Instant.parse(view.get("reviewedAt").asString())).isAfter(before);
        assertThat(view.get("version").asInt()).isEqualTo(1);
        assertThat(view.get("requestType").asString()).isEqualTo("RESUBMISSION");
        assertThat(view.get("restaurant").get("id").asLong()).isEqualTo(restaurantId);
        Map<String, Object> after = dishRow(dish.getId());
        assertThat(after.get("approval_status")).isEqualTo("REMOVED");
        assertThat(after.get("review_note")).isEqualTo(REASON);
        assertThat(after.get("reviewed_by")).isEqualTo(ADMIN_ID);
        assertThat(instant(after.get("reviewed_at"))).isEqualTo(Instant.parse(view.get("reviewedAt").asString()));
        for (String column : new String[] { "submitted_at", "resubmitted", "deleted_at", "name", "description",
                "price", "image_url", "is_available", "category_id", "created_at" }) {
            assertThat(after.get(column)).as(column).isEqualTo(row.get(column));
        }
        assertThat(outboxCount()).as("gỡ món không ghi sự kiện").isZero();
        assertImagesMatchRows();
    }

    @Test
    void thePublicImageIs404RightAfterTheRemovalButOwnerAndAdminStillSeeIt() {
        Dish dish = dishIn(DishStatus.APPROVED);
        String url = publicImage(dish.getId());
        String etag = "\"" + dish.getImageKey() + "\"";
        assertThat(get(url, Identity.anonymous()).status()).isEqualTo(200);

        ok(removeDish(dish.getId(), REASON, admin()));

        assertError(get(url, Identity.anonymous()), 404, "DISH_NOT_FOUND");
        assertError(getWith(url, Identity.anonymous(), "If-None-Match", etag), 404, "DISH_NOT_FOUND");
        assertThat(get(dishUrl(dish.getId()) + "/image", owner()).status()).isEqualTo(200);
        assertThat(get(adminDishUrl(dish.getId()) + "/image", admin()).status()).isEqualTo(200);
    }

    @Test
    void theOwnerSeesTheRemovedDishWithTheReason() {
        Dish dish = dishIn(DishStatus.APPROVED);

        ok(removeDish(dish.getId(), REASON, admin()));

        JsonNode listed = ok(get(MENU_DISHES, owner())).get("content").get(0);
        assertThat(listed.get("id").asLong()).isEqualTo(dish.getId());
        assertThat(listed.get("approvalStatus").asString()).isEqualTo("REMOVED");
        assertThat(listed.get("reviewNote").asString()).isEqualTo(REASON);
        JsonNode single = ok(get(dishUrl(dish.getId()), owner()));
        assertThat(single.get("approvalStatus").asString()).isEqualTo("REMOVED");
        assertThat(single.get("reviewNote").asString()).isEqualTo(REASON);
    }

    @Test
    void theAdminFindsTheDishThroughTheRestaurantListThenRemovesIt() {
        Dish dish = dishIn(DishStatus.APPROVED);
        String list = "/admin/restaurants/" + restaurantId + "/dishes?status=";
        long found = pageIds(ok(get(list + "APPROVED", admin()))).get(0);
        assertThat(found).isEqualTo(dish.getId());
        assertThat(ok(get(adminDishUrl(found), admin())).get("approvalStatus").asString()).isEqualTo("APPROVED");

        ok(removeDish(found, REASON, admin()));

        assertThat(pageIds(ok(get(list + "APPROVED", admin())))).isEmpty();
        assertThat(pageIds(ok(get(list + "REMOVED", admin())))).containsExactly(found);
        assertThat(ok(get(adminDishUrl(found), admin())).get("reviewNote").asString()).isEqualTo(REASON);
    }

    // ----- lý do -----

    @ParameterizedTest(name = "thân {0} bị từ chối tại reason")
    @ValueSource(strings = { "{}", "{\"reason\":null}", "{\"reason\":\"\"}", "{\"reason\":\"   \"}",
            "{\"reason\":\"\\t\\n\"}", "{\"lyDo\":\"x\"}" })
    void aMissingOrBlankReasonIsRejected(String json) {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, postJson(adminDishUrl(dish.getId()) + "/remove", admin(), json), 400,
                "VALIDATION_ERROR", "reason");
    }

    @Test
    void aMissingBodyAndA501CharacterReasonAreRejected() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, post(adminDishUrl(dish.getId()) + "/remove", admin()), 400, "VALIDATION_ERROR",
                "reason");
        assertUnchanged(dish, row, removeDish(dish.getId(), "ễ".repeat(501), admin()), 400, "VALIDATION_ERROR",
                "reason");
    }

    @Test
    void aReasonOf500CharactersIsAcceptedAfterTrimming() {
        Dish dish = dishIn(DishStatus.APPROVED);
        String reason = "ễ".repeat(500);

        assertThat(ok(removeDish(dish.getId(), "  " + reason + "  ", admin())).get("reviewNote").asString())
                .isEqualTo(reason);

        assertThat(dishRow(dish.getId()).get("review_note")).isEqualTo(reason);
    }

    @Test
    void theReasonIsCheckedBeforeTheDishAndItsState() {
        Dish pending = dishIn(DishStatus.PENDING);
        Map<String, Object> row = dishRow(pending.getId());

        assertUnchanged(pending, row, removeDish(pending.getId(), " ", admin()), 400, "VALIDATION_ERROR", "reason");
        assertError(removeDish(987_654_321L, " ", admin()), 400, "VALIDATION_ERROR", "reason");
    }

    // ----- trạng thái -----

    @ParameterizedTest(name = "gỡ món {0} → {1} {2}")
    @CsvSource({ "PENDING,409,DISH_STATE_INVALID", "APPROVED,200,REMOVED", "REJECTED,409,DISH_STATE_INVALID",
            "REMOVED,409,ALREADY_PROCESSED" })
    void onlyAnApprovedDishCanBeRemoved(DishStatus status, int http, String outcome) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        Response response = removeDish(dish.getId(), REASON, admin());

        if (http == 200) {
            assertThat(ok(response).get("approvalStatus").asString()).isEqualTo(outcome);
        } else {
            assertUnchanged(dish, row, response, http, outcome);
        }
    }

    @Test
    void aSecondRemovalKeepsTheFirstReasonAndAdmin() {
        Dish dish = dishIn(DishStatus.APPROVED);
        ok(removeDish(dish.getId(), "Lý do đầu", Identity.admin(101)));
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, removeDish(dish.getId(), "Lý do sau", Identity.admin(102)), 409,
                "ALREADY_PROCESSED");
        assertUnchanged(dish, row, approveDish(dish.getId(), admin()), 409, "ALREADY_PROCESSED");
        assertUnchanged(dish, row, rejectDish(dish.getId(), "x", admin()), 409, "ALREADY_PROCESSED");
    }

    @Test
    void aDeletedAnUnknownOrAMalformedDishIs404() {
        Dish deleted = dishes().dish(restaurantId).status(DishStatus.APPROVED).deleted(Instant.now()).create();
        Map<String, Object> row = dishRow(deleted.getId());

        assertUnchanged(deleted, row, removeDish(deleted.getId(), REASON, admin()), 404, "DISH_NOT_FOUND");
        assertError(removeDish(987_654_321L, REASON, admin()), 404, "DISH_NOT_FOUND");
        assertError(postJson(ADMIN_DISHES + "/abc/remove", admin(), reasonJson(REASON)), 404, "DISH_NOT_FOUND");
    }

    // ----- sau khi gỡ -----

    @Test
    void afterTheRemovalTheOwnerCanOnlyDeleteTheDish() {
        MenuCategory category = dishes().category(restaurantId, "Món chính", 0);
        Dish dish = dishIn(DishStatus.APPROVED);
        ok(removeDish(dish.getId(), REASON, admin()));
        Map<String, Object> row = dishRow(dish.getId());
        String url = dishUrl(dish.getId());
        long version = ok(get(url, owner())).get("version").asLong();

        List<Response> refused = List.of(
                putMultipart(url, owner(), new Multipart().field("version", Long.toString(version))
                        .field("name", "Tên khác").file("image", "moi.jpg", "image/jpeg", TestFiles.jpeg())),
                putJson(url + "/price", owner(), "{\"version\":" + version + ",\"price\":60000}"),
                putJson(url + "/category", owner(),
                        "{\"version\":" + version + ",\"categoryId\":" + category.getId() + "}"),
                putJson(url + "/availability", owner(), "{\"available\":false}"));

        for (Response response : refused) {
            assertError(response, 409, "DISH_REMOVED");
        }
        assertThat(dishRow(dish.getId())).isEqualTo(row);
        assertImagesMatchRows();
        assertNoDishImageParts();

        assertThat(delete(url, owner()).status()).isEqualTo(204);
        assertThat(dishRow(dish.getId()).get("deleted_at")).isNotNull();
        assertError(removeDish(dish.getId(), REASON, admin()), 404, "DISH_NOT_FOUND");
        assertThat(outboxCount()).isZero();
    }

    @Test
    void sellingItAgainNeedsANewDishThatStartsFromScratch() {
        Dish dish = dishes().dish(restaurantId).resubmitted(true).status(DishStatus.APPROVED).create();
        ok(removeDish(dish.getId(), REASON, admin()));

        JsonNode created = createDish(owner(), RestaurantRequests.validDish());

        long id = created.get("id").asLong();
        assertThat(id).isNotEqualTo(dish.getId());
        assertThat(created.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(created.get("reviewNote").isNull()).isTrue();
        assertThat(dishRow(id).get("resubmitted")).isEqualTo(false);
        assertThat(dishRow(dish.getId()).get("approval_status")).isEqualTo("REMOVED");
    }

    // ----- vai trò -----

    @Test
    void onlyAnAdminMayRemove() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, removeDish(dish.getId(), REASON, owner()), 403, "FORBIDDEN");
        assertUnchanged(dish, row, removeDish(dish.getId(), REASON, Identity.customer(OWNER)), 403, "FORBIDDEN");
        assertUnchanged(dish, row, removeDish(dish.getId(), REASON, Identity.anonymous()), 401, "UNAUTHENTICATED");
    }

    // ----- đồng thời -----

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

    private void assertOneRemovalWins(long id, List<Response> responses, String when) {
        assertThat(responses.stream().map(Response::status).sorted().toList())
                .as("%s: %s", when, responses.stream().map(Response::text).toList()).containsExactly(200, 409);
        Response winner = responses.stream().filter(r -> r.status() == 200).findFirst().orElseThrow();
        Response loser = responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertThat(loser.json().get("code").asString()).as(when).isEqualTo("ALREADY_PROCESSED");
        Map<String, Object> row = dishRow(id);
        assertThat(row.get("approval_status")).isEqualTo("REMOVED");
        assertThat(row.get("review_note")).as("%s: lý do và người cùng của một Admin", when)
                .isEqualTo("Lý do " + row.get("reviewed_by"));
        assertThat(winner.json().get("reviewNote").asString()).isEqualTo(row.get("review_note"));
        assertThat(row.get("version")).as("%s: đổi đúng một lần", when).isEqualTo(1);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void twoAdminsRemovingTheSameDishGiveOneWinner() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = dishIn(DishStatus.APPROVED).getId();

            List<Response> responses = race(() -> removeDish(id, "Lý do 101", Identity.admin(101)),
                    () -> removeDish(id, "Lý do 102", Identity.admin(102)));

            assertOneRemovalWins(id, responses, "vòng " + round);
        }
    }

    @Test
    void aSecondRemovalQueuedBehindTheFirstIsAlreadyProcessed() throws Exception {
        long id = dishIn(DishStatus.APPROVED).getId();

        List<Response> responses = inOrder(id, () -> removeDish(id, "Lý do 101", Identity.admin(101)),
                () -> removeDish(id, "Lý do 102", Identity.admin(102)));

        assertThat(responses.get(0).status()).as(responses.get(0).text()).isEqualTo(200);
        assertOneRemovalWins(id, responses, "xếp hàng");
    }

    private Dish approvedNamed(String name) {
        return dishes().dish(restaurantId).name(name).status(DishStatus.APPROVED).create();
    }

    private Response edit(long dishId, long version) {
        return putMultipart(dishUrl(dishId), owner(), new Multipart().field("version", Long.toString(version))
                .field("name", "Tên chủ quán sửa").file("image", "moi.jpg", "image/jpeg", TestFiles.jpeg()));
    }

    private void assertRemovalWentFirst(Dish dish, Response removal, Response edit, String when) {
        assertThat(removal.status()).as("%s: %s", when, removal.text()).isEqualTo(200);
        assertThat(edit.status()).as("%s: %s", when, edit.text()).isEqualTo(409);
        assertThat(edit.json().get("code").asString()).as(when).isEqualTo("STALE_VERSION");
        Map<String, Object> row = dishRow(dish.getId());
        assertThat(row.get("approval_status")).as("%s: quyết định còn nguyên", when).isEqualTo("REMOVED");
        assertThat(row.get("review_note")).isEqualTo(REASON);
        assertThat(row.get("reviewed_by")).isEqualTo(ADMIN_ID);
        assertThat(row.get("name")).isEqualTo("Tên gốc");
        assertThat(row.get("image_url")).isEqualTo(dish.getImageKey());
        assertThat(row.get("version")).isEqualTo(1);
        // mở lại món rồi sửa bằng version mới: món đã gỡ
        assertError(edit(dish.getId(), 1), 409, "DISH_REMOVED");
    }

    private void assertEditWentFirst(Dish dish, Response removal, Response edit, String when) {
        assertThat(edit.status()).as("%s: %s", when, edit.text()).isEqualTo(200);
        assertThat(removal.status()).as("%s: %s", when, removal.text()).isEqualTo(409);
        assertThat(removal.json().get("code").asString()).as(when).isEqualTo("DISH_STATE_INVALID");
        Map<String, Object> row = dishRow(dish.getId());
        assertThat(row.get("approval_status")).as(when).isEqualTo("PENDING");
        assertThat(row.get("name")).as("%s: không mất dữ liệu sửa", when).isEqualTo("Tên chủ quán sửa");
        assertThat(row.get("image_url")).isNotEqualTo(dish.getImageKey());
        assertThat(row.get("review_note")).isNull();
        assertThat(row.get("reviewed_by")).isNull();
        assertThat(row.get("version")).isEqualTo(1);
    }

    @Test
    void aRemovalRacingAnOwnerEditLetsExactlyOneSideGoFirst() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            Dish dish = approvedNamed("Tên gốc");

            List<Response> responses = race(() -> removeDish(dish.getId(), REASON, admin()),
                    () -> edit(dish.getId(), 0));

            if (responses.get(0).status() == 200) {
                assertRemovalWentFirst(dish, responses.get(0), responses.get(1), "vòng " + round);
            } else {
                assertEditWentFirst(dish, responses.get(0), responses.get(1), "vòng " + round);
            }
            assertThat(outboxCount()).isZero();
            assertImagesMatchRows();
            assertNoDishImageParts();
        }
    }

    @Test
    void anEditQueuedBehindARemovalIsStaleThenRefusedAsRemoved() throws Exception {
        Dish dish = approvedNamed("Tên gốc");

        List<Response> responses = inOrder(dish.getId(), () -> removeDish(dish.getId(), REASON, admin()),
                () -> edit(dish.getId(), 0));

        assertRemovalWentFirst(dish, responses.get(0), responses.get(1), "gỡ trước");
        assertImagesMatchRows();
        assertNoDishImageParts();
    }

    @Test
    void aRemovalQueuedBehindAnEditFindsAPendingDish() throws Exception {
        Dish dish = approvedNamed("Tên gốc");

        List<Response> responses = inOrder(dish.getId(), () -> edit(dish.getId(), 0),
                () -> removeDish(dish.getId(), REASON, admin()));

        assertEditWentFirst(dish, responses.get(1), responses.get(0), "sửa trước");
        assertImagesMatchRows();
        assertNoDishImageParts();
    }
}
