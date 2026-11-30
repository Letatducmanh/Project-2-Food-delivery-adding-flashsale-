package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * US4, đường 10 ({@code PUT .../dishes/{dishId}/price}) và đường 12 ({@code PUT .../dishes/{dishId}/availability});
 * contracts/menu-api.md mục 5 và 7; FR-023, FR-024, SC-005, D32; scenario 1 đến 5 và 8. Ma trận trạng thái ở
 * data-model.md mục 5; thứ tự: dữ liệu (400) → quán → món (404) → {@code version} (chỉ đổi giá) → trạng thái → không
 * thay đổi. Phần xóa món (đường 13) ở {@code DishSoftDeleteTest}.
 */
class DishPriceAvailabilityDeleteTest extends MenuIntegrationTest {

    private static final Instant OLD = Instant.parse("2026-11-20T08:00:00Z");
    private static final long OLD_PRICE = 55_000;
    private static final String[] REVIEW_COLUMNS = { "approval_status", "review_note", "reviewed_by", "reviewed_at",
            "submitted_at", "resubmitted", "created_at", "name", "description", "image_url", "category_id" };

    private long restaurantId;

    private Dish dishIn(DishStatus status) {
        restaurantId = approvedRestaurantOf(OWNER).getId();
        return dishes().dish(restaurantId).submittedAt(OLD).status(status).create();
    }

    private Response price(long dishId, String json) {
        return putJson(dishUrl(dishId) + "/price", owner(), json);
    }

    private Response availability(long dishId, String json) {
        return putJson(dishUrl(dishId) + "/availability", owner(), json);
    }

    private static String priceBody(Object version, Object price) {
        return "{\"version\":" + version + ",\"price\":" + price + "}";
    }

    private static String availableBody(Object available) {
        return "{\"available\":" + available + "}";
    }

    private JsonNode ok(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private void assertUnchanged(Dish dish, Map<String, Object> row, Response response, int status, String code,
            String... fields) {
        assertError(response, status, code, fields);
        assertThat(dishRow(dish.getId())).isEqualTo(row);
    }

    private JsonNode pendingQueue() {
        return ok(get(ADMIN_DISHES + "/pending", admin()));
    }

    private int publicImageStatus(long dishId) {
        return get("/dishes/" + dishId + "/image", Identity.anonymous()).status();
    }

    // ===== đổi giá: ma trận =====

    @ParameterizedTest(name = "đổi giá món {0} → {1} {2}")
    @CsvSource({ "PENDING,409,DISH_LOCKED", "APPROVED,200,APPROVED", "REJECTED,200,PENDING",
            "REMOVED,409,DISH_REMOVED" })
    void thePriceMatrixFollowsTheDataModel(DishStatus status, int http, String outcome) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        Response response = price(dish.getId(), priceBody(0, 60_000));

        if (http == 200) {
            assertThat(ok(response).get("approvalStatus").asString()).isEqualTo(outcome);
            assertThat(dishRow(dish.getId()).get("price")).isEqualTo(60_000L);
            assertThat(dishRow(dish.getId()).get("approval_status")).isEqualTo(outcome);
        } else {
            assertUnchanged(dish, row, response, http, outcome);
        }
    }

    @Test
    void anApprovedPriceChangeAppliesAtOnceAndKeepsTheDishApproved() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        JsonNode view = ok(price(dish.getId(), priceBody(0, 60_000)));

        assertThat(view.get("price").asLong()).isEqualTo(60_000);
        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("version").asInt()).isEqualTo(1);
        Map<String, Object> after = dishRow(dish.getId());
        assertThat(after.get("price")).isEqualTo(60_000L);
        assertThat(after.get("version")).isEqualTo(1);
        assertThat(after.get("is_available")).isEqualTo(true);
        for (String column : REVIEW_COLUMNS) {
            assertThat(after.get(column)).as(column).isEqualTo(row.get(column));
        }
        assertThat(instant(after.get("updated_at"))).isAfter(OLD);
        // giá mới hiển thị ngay ở mọi nơi đọc
        assertThat(ok(get(dishUrl(dish.getId()), owner())).get("price").asLong()).isEqualTo(60_000);
        assertThat(ok(get(MENU_DISHES, owner())).get("content").get(0).get("price").asLong()).isEqualTo(60_000);
        assertThat(ok(get(adminDishUrl(dish.getId()), admin())).get("price").asLong()).isEqualTo(60_000);
        assertThat(publicImageStatus(dish.getId())).isEqualTo(200);
        assertThat(pageIds(pendingQueue())).as("không vào hàng chờ").isEmpty();
        assertThat(outboxCount()).as("không sự kiện").isZero();
    }

    @Test
    void aRejectedPriceChangeResubmitsTheDishWithTheOldReviewCleared() {
        Dish dish = dishIn(DishStatus.REJECTED);
        Dish waiting = dishes().dish(restaurantId).submittedAt(OLD.plusSeconds(3600)).create();
        Instant before = Instant.now().minusSeconds(5);

        JsonNode view = ok(price(dish.getId(), priceBody(0, 60_000)));

        assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(view.get("price").asLong()).isEqualTo(60_000);
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("reviewedBy").isNull()).isTrue();
        assertThat(view.get("reviewedAt").isNull()).isTrue();
        assertThat(view.get("version").asInt()).isEqualTo(1);
        Map<String, Object> row = dishRow(dish.getId());
        assertThat(row.get("approval_status")).isEqualTo("PENDING");
        assertThat(row.get("price")).isEqualTo(60_000L);
        assertThat(row.get("resubmitted")).isEqualTo(true);
        assertThat(row.get("review_note")).isNull();
        assertThat(row.get("reviewed_by")).isNull();
        assertThat(row.get("reviewed_at")).isNull();
        assertThat(submittedAtOf(dish.getId())).isAfter(before)
                .isEqualTo(Instant.parse(view.get("submittedAt").asString()));
        assertThat(instant(row.get("created_at"))).isEqualTo(OLD);

        JsonNode queue = pendingQueue();
        assertThat(pageIds(queue)).as("xuống cuối hàng chờ").containsExactly(waiting.getId(), dish.getId());
        assertThat(queue.get("content").get(1).get("requestType").asString()).isEqualTo("RESUBMISSION");
        assertThat(queue.get("content").get(1).get("price").asLong()).isEqualTo(60_000);
        assertThat(publicImageStatus(dish.getId())).isEqualTo(404);
        assertThat(outboxCount()).as("gửi lại không ghi sự kiện").isZero();
    }

    // ----- không thay đổi (D32) -----

    @ParameterizedTest(name = "giá bằng giá hiện tại trên món {0}: không đổi gì")
    @EnumSource(value = DishStatus.class, names = { "APPROVED", "REJECTED" })
    void theCurrentPriceChangesNothingAndDoesNotResubmit(DishStatus status) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        JsonNode view = ok(price(dish.getId(), priceBody(0, OLD_PRICE)));

        assertThat(view.get("approvalStatus").asString()).isEqualTo(status.name());
        assertThat(view.get("version").asInt()).isZero();
        assertThat(view.get("price").asLong()).isEqualTo(OLD_PRICE);
        if (status == DishStatus.REJECTED) {
            assertThat(view.get("reviewNote").asString()).isEqualTo("Ảnh món không rõ");
        }
        assertThat(dishRow(dish.getId())).as("kể cả version, submitted_at, updated_at").isEqualTo(row);
        assertThat(pageIds(pendingQueue())).isEmpty();
        assertThat(outboxCount()).isZero();
    }

    @ParameterizedTest(name = "giá bằng giá hiện tại trên món {0} vẫn là {1}")
    @CsvSource({ "PENDING,DISH_LOCKED", "REMOVED,DISH_REMOVED" })
    void theStateIsCheckedBeforeTheNoChangePriceShortcut(DishStatus status, String code) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, price(dish.getId(), priceBody(0, OLD_PRICE)), 409, code);
    }

    // ----- ngưỡng và dữ liệu sai -----

    @ParameterizedTest(name = "giá {0} được nhận")
    @CsvSource(delimiter = '|', value = { "1|1", "10000000|10000000", "\"1\"|1", "\"10000000\"|10000000",
            "\"60000\"|60000" })
    void thePriceLimitsAndDigitStringsAreAccepted(String sent, long stored) {
        Dish dish = dishIn(DishStatus.APPROVED);

        assertThat(ok(price(dish.getId(), priceBody(0, sent))).get("price").asLong()).isEqualTo(stored);

        assertThat(dishRow(dish.getId()).get("price")).isEqualTo(stored);
    }

    @ParameterizedTest(name = "giá {0} bị từ chối tại price")
    @ValueSource(strings = { "0", "-1", "-5", "10000001", "1.5", "60000.0", "6e4", "99999999999999999999",
            "9223372036854775808", "-99999999999999999999", "\"abc\"", "\"1.5\"", "\"-5\"", "\"0\"",
            "\"10000001\"", "\"\"", "\" 60000\"", "\"99999999999999999999\"", "true", "null", "[60000]", "{}" })
    void anInvalidPriceIsRejectedAtPriceAndTheOldPriceStays(String sent) {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, price(dish.getId(), priceBody(0, sent)), 400, "VALIDATION_ERROR", "price");
    }

    @Test
    void aMissingPriceIsRejectedAtPrice() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, price(dish.getId(), "{\"version\":0}"), 400, "VALIDATION_ERROR", "price");
    }

    @ParameterizedTest(name = "thân {0} bị từ chối tại version")
    @ValueSource(strings = { "{\"price\":60000}", "{\"version\":null,\"price\":60000}",
            "{\"version\":\"0\",\"price\":60000}", "{\"version\":0.5,\"price\":60000}" })
    void aMissingOrMalformedPriceVersionIsRejected(String json) {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, price(dish.getId(), json), 400, "VALIDATION_ERROR", "version");
    }

    @Test
    void anEmptyOrMissingPriceBodyReportsBothFields() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, price(dish.getId(), "{}"), 400, "VALIDATION_ERROR", "version", "price");
        assertUnchanged(dish, row, putWithoutBody(dishUrl(dish.getId()) + "/price", owner()), 400,
                "VALIDATION_ERROR", "version", "price");
        assertUnchanged(dish, row, price(dish.getId(), "{\"version\":0,"), 400, "VALIDATION_ERROR");
    }

    // ----- version -----

    @ParameterizedTest(name = "đổi giá bằng version cũ trên món {0} là STALE_VERSION")
    @EnumSource(DishStatus.class)
    void aStalePriceVersionIsCheckedBeforeTheStateAndTheNoChangeShortcut(DishStatus status) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, price(dish.getId(), priceBody(7, 60_000)), 409, "STALE_VERSION");
        assertUnchanged(dish, row, price(dish.getId(), priceBody(7, OLD_PRICE)), 409, "STALE_VERSION");
    }

    @Test
    void theSecondPriceChangeWithTheSameVersionIsStale() {
        Dish dish = dishIn(DishStatus.APPROVED);
        ok(price(dish.getId(), priceBody(0, 60_000)));
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, price(dish.getId(), priceBody(0, 70_000)), 409, "STALE_VERSION");
        assertThat(ok(price(dish.getId(), priceBody(1, 70_000))).get("version").asInt()).isEqualTo(2);
    }

    // ===== còn món, hết món =====

    @ParameterizedTest(name = "còn/hết món {0} → {1} {2}")
    @CsvSource({ "PENDING,409,DISH_LOCKED", "APPROVED,200,APPROVED", "REJECTED,200,REJECTED",
            "REMOVED,409,DISH_REMOVED" })
    void theAvailabilityMatrixFollowsTheDataModel(DishStatus status, int http, String outcome) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        Response response = availability(dish.getId(), availableBody(false));

        if (http == 200) {
            assertThat(ok(response).get("approvalStatus").asString()).isEqualTo(outcome);
            assertThat(dishRow(dish.getId()).get("is_available")).isEqualTo(false);
            assertThat(dishRow(dish.getId()).get("approval_status")).isEqualTo(outcome);
        } else {
            assertUnchanged(dish, row, response, http, outcome);
        }
    }

    @ParameterizedTest(name = "hết rồi còn món trên món {0}: đổi ngay, giữ trạng thái duyệt")
    @EnumSource(value = DishStatus.class, names = { "APPROVED", "REJECTED" })
    void availabilityAppliesAtOnceWithoutTouchingTheReview(DishStatus status) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        JsonNode soldOut = ok(availability(dish.getId(), availableBody(false)));

        assertThat(soldOut.get("available").asBoolean()).isFalse();
        assertThat(soldOut.get("approvalStatus").asString()).isEqualTo(status.name());
        assertThat(soldOut.get("version").asInt()).isEqualTo(1);
        assertThat(ok(get(dishUrl(dish.getId()), owner())).get("available").asBoolean()).isFalse();

        JsonNode back = ok(availability(dish.getId(), availableBody(true)));

        assertThat(back.get("available").asBoolean()).isTrue();
        assertThat(back.get("version").asInt()).isEqualTo(2);
        Map<String, Object> after = dishRow(dish.getId());
        assertThat(after.get("is_available")).isEqualTo(true);
        assertThat(after.get("price")).isEqualTo(OLD_PRICE);
        for (String column : REVIEW_COLUMNS) {
            assertThat(after.get(column)).as(column).isEqualTo(row.get(column));
        }
        assertThat(pageIds(pendingQueue())).isEmpty();
        assertThat(publicImageStatus(dish.getId())).isEqualTo(status == DishStatus.APPROVED ? 200 : 404);
        assertThat(outboxCount()).isZero();
    }

    @ParameterizedTest(name = "đặt đúng giá trị đang có ({1}) trên món {0}: không đổi gì")
    @CsvSource({ "APPROVED,true", "APPROVED,false", "REJECTED,true", "REJECTED,false" })
    void theCurrentAvailabilityChangesNothing(DishStatus status, boolean current) {
        restaurantId = approvedRestaurantOf(OWNER).getId();
        Dish dish = dishes().dish(restaurantId).submittedAt(OLD).status(status).available(current).create();
        Map<String, Object> row = dishRow(dish.getId());

        JsonNode view = ok(availability(dish.getId(), availableBody(current)));

        assertThat(view.get("available").asBoolean()).isEqualTo(current);
        assertThat(view.get("version").asInt()).isZero();
        assertThat(dishRow(dish.getId())).isEqualTo(row);
    }

    @ParameterizedTest(name = "đặt đúng giá trị đang có trên món {0} vẫn là {1}")
    @CsvSource({ "PENDING,DISH_LOCKED", "REMOVED,DISH_REMOVED" })
    void theStateIsCheckedBeforeTheNoChangeAvailabilityShortcut(DishStatus status, String code) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, availability(dish.getId(), availableBody(true)), 409, code);
    }

    @Test
    void availabilityNeedsNoVersionAndIgnoresAStaleOne() {
        Dish dish = dishIn(DishStatus.APPROVED);
        ok(price(dish.getId(), priceBody(0, 60_000)));

        JsonNode view = ok(availability(dish.getId(), "{\"available\":false,\"version\":0}"));

        assertThat(view.get("available").asBoolean()).isFalse();
        assertThat(view.get("version").asInt()).isEqualTo(2);
    }

    @ParameterizedTest(name = "thân {0} bị từ chối tại available")
    @ValueSource(strings = { "{\"available\":\"yes\"}", "{\"available\":\"true\"}", "{\"available\":\"false\"}",
            "{\"available\":1}", "{\"available\":0}", "{\"available\":null}", "{\"available\":[false]}",
            "{\"available\":{}}", "{}", "{\"isAvailable\":false}" })
    void aMissingOrNonBooleanAvailableIsRejected(String json) {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, availability(dish.getId(), json), 400, "VALIDATION_ERROR", "available");
    }

    @Test
    void aMissingAvailabilityBodyIsRejectedAtAvailable() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, putWithoutBody(dishUrl(dish.getId()) + "/availability", owner()), 400,
                "VALIDATION_ERROR", "available");
    }

    // ===== chung: không tìm thấy, điều kiện chung, vai trò =====

    @Test
    void aDishOfAnotherOwnerADeletedOrAnUnknownDishIs404() {
        dishIn(DishStatus.APPROVED);
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        Dish foreign = dishes().dish(other).status(DishStatus.APPROVED).create();
        Dish deleted = dishes().dish(restaurantId).status(DishStatus.APPROVED).deleted(Instant.now()).create();
        Map<String, Object> foreignRow = dishRow(foreign.getId());
        Map<String, Object> deletedRow = dishRow(deleted.getId());

        for (long id : new long[] { foreign.getId(), deleted.getId(), 987_654_321L }) {
            assertError(price(id, priceBody(0, 60_000)), 404, "DISH_NOT_FOUND");
            assertError(availability(id, availableBody(false)), 404, "DISH_NOT_FOUND");
        }
        assertError(putJson(MENU_DISHES + "/abc/price", owner(), priceBody(0, 60_000)), 404, "DISH_NOT_FOUND");
        assertError(putJson(MENU_DISHES + "/abc/availability", owner(), availableBody(false)), 404,
                "DISH_NOT_FOUND");
        assertThat(dishRow(foreign.getId())).isEqualTo(foreignRow);
        assertThat(dishRow(deleted.getId())).isEqualTo(deletedRow);
    }

    @Test
    void invalidDataIsReportedBeforeAnyLookup() {
        approvedRestaurantOf(OWNER);

        assertError(price(987_654_321L, priceBody(0, 0)), 400, "VALIDATION_ERROR", "price");
        assertError(availability(987_654_321L, availableBody("1")), 400, "VALIDATION_ERROR", "available");
    }

    @Test
    void theCommonPreconditionsAndRolesApplyToBothRoutes() {
        assertError(price(1, priceBody(0, 60_000)), 404, "RESTAURANT_NOT_FOUND");
        assertError(availability(1, availableBody(false)), 404, "RESTAURANT_NOT_FOUND");

        restaurantOf(OWNER, ApprovalStatus.PENDING);
        assertError(price(1, priceBody(0, 60_000)), 409, "RESTAURANT_STATE_INVALID");
        assertError(availability(1, availableBody(false)), 409, "RESTAURANT_STATE_INVALID");

        for (String url : new String[] { dishUrl(1) + "/price", dishUrl(1) + "/availability" }) {
            assertError(putJson(url, admin(), "{}"), 403, "FORBIDDEN");
            assertError(putJson(url, Identity.customer(OWNER), "{}"), 403, "FORBIDDEN");
            assertError(putJson(url, Identity.anonymous(), "{}"), 401, "UNAUTHENTICATED");
        }
    }
}
