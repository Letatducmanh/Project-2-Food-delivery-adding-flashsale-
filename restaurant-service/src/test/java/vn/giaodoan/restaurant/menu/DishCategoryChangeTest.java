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
 * US3, đường 11 ({@code PUT .../dishes/{dishId}/category}; contracts/menu-api.md mục 6; FR-011, FR-020, spec C13,
 * scenario 9): đổi danh mục có hiệu lực ngay và GIỮ trạng thái duyệt. {@code categoryId} là {@code null} hoặc vắng nghĩa
 * là bỏ danh mục. Thứ tự: dữ liệu (400) → quán → món (404) → {@code version} → trạng thái → danh mục thuộc quán (400).
 */
class DishCategoryChangeTest extends MenuIntegrationTest {

    private static final Instant OLD = Instant.parse("2026-11-20T08:00:00Z");

    private long restaurantId;
    private MenuCategory main;
    private MenuCategory drinks;

    private Dish dishIn(DishStatus status) {
        restaurantId = approvedRestaurantOf(OWNER).getId();
        main = dishes().category(restaurantId, "Món chính", 0);
        drinks = dishes().category(restaurantId, "Đồ uống", 1);
        return dishes().dish(restaurantId).category(main).submittedAt(OLD).status(status).create();
    }

    private Response change(long dishId, String json) {
        return putJson(dishUrl(dishId) + "/category", owner(), json);
    }

    private static String body(Object version, Object categoryId) {
        return "{\"version\":" + version + ",\"categoryId\":" + categoryId + "}";
    }

    private void assertUnchanged(Dish dish, Map<String, Object> row, Response response, int status, String code,
            String... fields) {
        assertError(response, status, code, fields);
        assertThat(dishRow(dish.getId())).isEqualTo(row);
    }

    // ----- ma trận -----

    @ParameterizedTest(name = "đổi danh mục món {0} → {1} {2}")
    @CsvSource({ "PENDING,409,DISH_LOCKED", "APPROVED,200,APPROVED", "REJECTED,200,REJECTED",
            "REMOVED,409,DISH_REMOVED" })
    void theCategoryMatrixFollowsTheDataModel(DishStatus status, int http, String outcome) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        Response response = change(dish.getId(), body(0, drinks.getId()));

        if (http == 200) {
            assertThat(response.status()).as(response.text()).isEqualTo(200);
            assertThat(response.json().get("approvalStatus").asString()).isEqualTo(outcome);
            assertThat(dishRow(dish.getId()).get("category_id")).isEqualTo(drinks.getId());
            assertThat(dishRow(dish.getId()).get("approval_status")).isEqualTo(outcome);
        } else {
            assertUnchanged(dish, row, response, http, outcome);
        }
    }

    @Test
    void anApprovedDishKeepsItsStateIsNotQueuedAndStaysPublic() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        JsonNode view = change(dish.getId(), body(0, drinks.getId())).json();

        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("categoryId").asLong()).isEqualTo(drinks.getId());
        assertThat(view.get("categoryName").asString()).isEqualTo("Đồ uống");
        assertThat(view.get("version").asInt()).isEqualTo(1);
        Map<String, Object> after = dishRow(dish.getId());
        for (String column : new String[] { "submitted_at", "resubmitted", "reviewed_by", "reviewed_at",
                "review_note", "name", "price", "image_url" }) {
            assertThat(after.get(column)).as(column).isEqualTo(row.get(column));
        }
        assertThat(pageIds(get(ADMIN_DISHES + "/pending", admin()).json())).isEmpty();
        assertThat(get("/dishes/" + dish.getId() + "/image", Identity.anonymous()).status()).isEqualTo(200);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void aRejectedDishStaysRejectedWithItsReasonAndIsNotResubmitted() {
        Dish dish = dishIn(DishStatus.REJECTED);

        JsonNode view = change(dish.getId(), body(0, drinks.getId())).json();

        assertThat(view.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(view.get("reviewNote").asString()).isEqualTo("Ảnh món không rõ");
        assertThat(dishRow(dish.getId()).get("resubmitted")).isEqualTo(false);
        assertThat(submittedAtOf(dish.getId())).isEqualTo(OLD);
        assertThat(outboxCount()).isZero();
    }

    // ----- bỏ danh mục -----

    @ParameterizedTest(name = "thân {0} bỏ danh mục")
    @ValueSource(strings = { "{\"version\":0,\"categoryId\":null}", "{\"version\":0}" })
    void aNullOrAbsentCategoryIdRemovesTheCategory(String json) {
        Dish dish = dishIn(DishStatus.APPROVED);

        Response response = change(dish.getId(), json);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("categoryId").isNull()).isTrue();
        assertThat(response.json().get("categoryName").isNull()).isTrue();
        assertThat(response.json().get("version").asInt()).isEqualTo(1);
        assertThat(dishRow(dish.getId()).get("category_id")).isNull();
    }

    // ----- không thay đổi (D32) -----

    @ParameterizedTest(name = "cùng danh mục trên món {0}: không đổi gì")
    @EnumSource(value = DishStatus.class, names = { "APPROVED", "REJECTED" })
    void theSameCategoryChangesNothing(DishStatus status) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        Response response = change(dish.getId(), body(0, main.getId()));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("version").asInt()).isZero();
        assertThat(response.json().get("categoryName").asString()).isEqualTo("Món chính");
        assertThat(dishRow(dish.getId())).isEqualTo(row);
    }

    @Test
    void removingTheCategoryOfADishWithoutOneChangesNothing() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish dish = dishes().dish(rid).status(DishStatus.APPROVED).create();
        Map<String, Object> row = dishRow(dish.getId());

        assertThat(change(dish.getId(), body(0, "null")).status()).isEqualTo(200);

        assertThat(dishRow(dish.getId())).isEqualTo(row);
    }

    // ----- dữ liệu sai -----

    @Test
    void aCategoryOfAnotherRestaurantIsAValidationErrorAtCategoryIdNotA404() {
        Dish dish = dishIn(DishStatus.APPROVED);
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        MenuCategory foreign = dishes().category(other, "Của quán khác", 0);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, change(dish.getId(), body(0, foreign.getId())), 400, "VALIDATION_ERROR",
                "categoryId");
    }

    @ParameterizedTest(name = "categoryId {0} bị từ chối tại categoryId")
    @ValueSource(strings = { "999999", "0", "-1", "\"abc\"", "\"3\"", "1.5", "true", "[1]", "{}",
            "99999999999999999999" })
    void anUnknownOrMalformedCategoryIdIsRejected(String categoryId) {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, change(dish.getId(), body(0, categoryId)), 400, "VALIDATION_ERROR",
                "categoryId");
    }

    @ParameterizedTest(name = "thân {0} bị từ chối tại version")
    @ValueSource(strings = { "{\"categoryId\":null}", "{\"version\":null,\"categoryId\":null}",
            "{\"version\":\"0\",\"categoryId\":null}", "{\"version\":0.5,\"categoryId\":null}", "{}" })
    void aMissingOrMalformedVersionIsRejected(String json) {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, change(dish.getId(), json), 400, "VALIDATION_ERROR", "version");
    }

    @Test
    void aMissingBodyIsRejectedAtVersion() {
        Dish dish = dishIn(DishStatus.APPROVED);

        assertError(putWithoutBody(dishUrl(dish.getId()) + "/category", owner()), 400, "VALIDATION_ERROR",
                "version");
    }

    // ----- thứ tự: version, trạng thái, danh mục -----

    @ParameterizedTest(name = "version cũ trên món {0} là STALE_VERSION")
    @EnumSource(DishStatus.class)
    void aStaleVersionIsCheckedBeforeTheState(DishStatus status) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, change(dish.getId(), body(7, drinks.getId())), 409, "STALE_VERSION");
        assertUnchanged(dish, row, change(dish.getId(), body(7, main.getId())), 409, "STALE_VERSION");
    }

    @Test
    void theStateIsCheckedBeforeTheCategoryOwnership() {
        Dish dish = dishIn(DishStatus.PENDING);
        Map<String, Object> row = dishRow(dish.getId());

        assertUnchanged(dish, row, change(dish.getId(), body(0, 999999)), 409, "DISH_LOCKED");
    }

    @Test
    void aCategoryDeletedBetweenTheCheckAndTheWriteIsAValidationErrorAtCategoryId() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        // xóa danh mục đích SAU khi mã đã kiểm nó, ngay trước khi dòng món được cập nhật: khóa ngoại ghép chặn
        jdbc.execute("CREATE OR REPLACE FUNCTION test_delete_target_category() RETURNS trigger AS $$ BEGIN "
                + "DELETE FROM menu_categories WHERE id = NEW.category_id; RETURN NEW; END; $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER trg_test_delete_target_category BEFORE UPDATE ON dishes FOR EACH ROW "
                + "WHEN (NEW.category_id IS DISTINCT FROM OLD.category_id AND NEW.category_id IS NOT NULL) "
                + "EXECUTE FUNCTION test_delete_target_category()");
        Response response;
        try {
            response = change(dish.getId(), body(0, drinks.getId()));
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS trg_test_delete_target_category ON dishes");
            jdbc.execute("DROP FUNCTION IF EXISTS test_delete_target_category()");
        }

        assertUnchanged(dish, row, response, 400, "VALIDATION_ERROR", "categoryId");
    }

    // ----- không tìm thấy, điều kiện chung, vai trò -----

    @Test
    void aDishOfAnotherOwnerADeletedOrAnUnknownDishIs404() {
        dishIn(DishStatus.APPROVED);
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        Dish foreign = dishes().dish(other).status(DishStatus.APPROVED).create();
        Dish deleted = dishes().dish(restaurantId).status(DishStatus.APPROVED).deleted(Instant.now()).create();
        Map<String, Object> foreignRow = dishRow(foreign.getId());

        for (long id : new long[] { foreign.getId(), deleted.getId(), 987_654_321L }) {
            assertError(change(id, body(0, "null")), 404, "DISH_NOT_FOUND");
        }
        assertError(putJson(MENU_DISHES + "/abc/category", owner(), body(0, "null")), 404, "DISH_NOT_FOUND");
        assertThat(dishRow(foreign.getId())).isEqualTo(foreignRow);
    }

    @Test
    void anUnapprovedRestaurantIs409AndOtherRolesAreBlocked() {
        restaurantOf(OWNER, ApprovalStatus.PENDING);
        assertError(change(1, body(0, "null")), 409, "RESTAURANT_STATE_INVALID");

        String url = dishUrl(1) + "/category";
        assertError(putJson(url, admin(), body(0, "null")), 403, "FORBIDDEN");
        assertError(putJson(url, Identity.anonymous(), body(0, "null")), 401, "UNAUTHENTICATED");
    }
}
