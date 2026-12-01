package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;

/**
 * US5, đường 1 đến 5 ({@code /restaurants/me/menu-categories}; contracts/menu-api.md mục 1; FR-006 đến FR-011, SC-009;
 * scenario 1 đến 6). Thứ tự: dữ liệu (400) → quán (404, 409) → danh mục trên đường dẫn (404) → tên trùng hoặc danh sách
 * đã đổi (409). Tên được so không phân biệt hoa thường và đã chuẩn hóa NFC (D19). Ca đồng thời ở
 * {@code ConcurrentCategoryTest}.
 */
class MenuCategoryTest extends MenuIntegrationTest {

    private static final Instant OLD = Instant.parse("2026-11-20T08:00:00Z");

    private long restaurantId;

    private void restaurant() {
        restaurantId = approvedRestaurantOf(OWNER).getId();
    }

    private static String nameBody(String name) {
        return JSON.writeValueAsString(Map.of("name", name));
    }

    private Response create(Identity who, String name) {
        return postJson(MENU_CATEGORIES, who, nameBody(name));
    }

    private long created(Identity who, String name) {
        Response response = create(who, name);
        assertThat(response.status()).as(response.text()).isEqualTo(201);
        return response.json().get("id").asLong();
    }

    private Response rename(long categoryId, String name) {
        return putJson(RestaurantRequests.categoryPath(categoryId), owner(), nameBody(name));
    }

    private Response remove(long categoryId) {
        return delete(RestaurantRequests.categoryPath(categoryId), owner());
    }

    private Response reorder(Identity who, String json) {
        return putJson(MENU_CATEGORIES + "/order", who, json);
    }

    private static String order(Object... ids) {
        return "{\"categoryIds\":" + List.of(ids) + "}";
    }

    private JsonNode list(Identity who) {
        Response response = get(MENU_CATEGORIES, who);
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private static List<String> names(JsonNode array) {
        List<String> names = new ArrayList<>();
        for (JsonNode item : array) {
            names.add(item.get("name").asString());
        }
        return names;
    }

    private static List<Long> ids(JsonNode array) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : array) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }

    private static List<Integer> orders(JsonNode array) {
        List<Integer> orders = new ArrayList<>();
        for (JsonNode item : array) {
            orders.add(item.get("displayOrder").asInt());
        }
        return orders;
    }

    /** Mọi dòng danh mục của mọi quán, để so trước và sau một yêu cầu bị từ chối. */
    private List<Map<String, Object>> allCategoryRows() {
        return jdbc.queryForList("SELECT * FROM menu_categories ORDER BY id");
    }

    private void assertNameTaken(Response response) {
        assertError(response, 409, "CATEGORY_NAME_TAKEN", "name");
    }

    // ----- tạo và liệt kê -----

    @Test
    void createdCategoriesGetIncreasingDisplayOrderAndAreListedInThatOrder() {
        restaurant();
        assertThat(list(owner()).isArray()).isTrue();
        assertThat(list(owner())).isEmpty();

        Response first = create(owner(), "Món chính");
        assertThat(first.status()).as(first.text()).isEqualTo(201);
        assertThat(first.json().propertyNames()).containsExactlyInAnyOrder("id", "name", "displayOrder");
        assertThat(first.json().get("displayOrder").asInt()).isZero();
        created(owner(), "Đồ uống");
        created(owner(), "Tráng miệng");

        JsonNode listed = list(owner());
        assertThat(names(listed)).containsExactly("Món chính", "Đồ uống", "Tráng miệng");
        assertThat(orders(listed)).containsExactly(0, 1, 2);
        assertThat(jdbc.queryForList("SELECT restaurant_id FROM menu_categories", Long.class))
                .containsOnly(restaurantId);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void theListIsOrderedByDisplayOrderThenIdAndIsNotPaged() {
        restaurant();
        MenuCategory last = dishes().category(restaurantId, "Cuối", 5);
        MenuCategory tieFirst = dishes().category(restaurantId, "Bằng 1", 1);
        MenuCategory tieSecond = dishes().category(restaurantId, "Bằng 2", 1);
        for (int i = 0; i < 25; i++) {
            dishes().category(restaurantId, "Thêm " + i, 10 + i);
        }

        JsonNode listed = list(owner());

        assertThat(listed.size()).isEqualTo(28);
        assertThat(ids(listed).subList(0, 3)).containsExactly(tieFirst.getId(), tieSecond.getId(), last.getId());
    }

    @Test
    void aNewCategoryGoesAfterTheLargestDisplayOrder() {
        restaurant();
        dishes().category(restaurantId, "Cũ", 7);

        assertThat(create(owner(), "Mới").json().get("displayOrder").asInt()).isEqualTo(8);
    }

    @ParameterizedTest(name = "tên [{0}] bị từ chối tại name")
    @ValueSource(strings = { "", "   ", "\t\n" })
    void aBlankNameIsRejectedWhenCreatingAndRenaming(String name) {
        restaurant();
        long id = created(owner(), "Gốc");
        List<Map<String, Object>> rows = allCategoryRows();

        assertError(create(owner(), name), 400, "VALIDATION_ERROR", "name");
        assertError(rename(id, name), 400, "VALIDATION_ERROR", "name");

        assertThat(allCategoryRows()).isEqualTo(rows);
    }

    @ParameterizedTest(name = "thân {0} bị từ chối tại name")
    @ValueSource(strings = { "{}", "{\"name\":null}", "{\"ten\":\"x\"}" })
    void aMissingNameIsRejected(String json) {
        restaurant();
        long id = created(owner(), "Gốc");

        assertError(postJson(MENU_CATEGORIES, owner(), json), 400, "VALIDATION_ERROR", "name");
        assertError(putJson(RestaurantRequests.categoryPath(id), owner(), json), 400, "VALIDATION_ERROR", "name");
    }

    @Test
    void aMissingBodyIsRejectedAtName() {
        restaurant();

        assertError(post(MENU_CATEGORIES, owner()), 400, "VALIDATION_ERROR", "name");
        assertError(putWithoutBody(RestaurantRequests.categoryPath(1), owner()), 400, "VALIDATION_ERROR", "name");
    }

    @Test
    void aNameOf100CharactersIsAcceptedAnd101IsRejectedAfterTrimmingAndNfc() {
        restaurant();
        String hundred = "ế".repeat(100);

        assertThat(create(owner(), "  " + hundred + "  ").json().get("name").asString()).isEqualTo(hundred);
        // 100 chữ ở dạng tổ hợp dài hơn 100 ký tự nhưng chuẩn hóa NFC xong là 100
        long id = created(owner(), Normalizer.normalize("ộ".repeat(100), Normalizer.Form.NFD));
        assertError(create(owner(), "a".repeat(101)), 400, "VALIDATION_ERROR", "name");
        assertError(rename(id, "a".repeat(101)), 400, "VALIDATION_ERROR", "name");
        assertThat(rename(id, "a".repeat(100)).status()).isEqualTo(200);
    }

    // ----- tên trùng -----

    @ParameterizedTest(name = "đã có [{0}]: tạo [{1}] là trùng")
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = { "Món chính|Món chính",
            "Món chính|MÓN CHÍNH", "Món chính|món chính", "Món chính|  Món chính  ", "Đồ uống|ĐỒ UỐNG",
            "ĐỒ UỐNG|đồ uống", "Ế|ế", "ế|Ế", "Tráng miệng|TRÁNG MIỆNG" })
    void aNameThatDiffersOnlyInCaseOrOuterSpacesIsTaken(String existing, String attempt) {
        restaurant();
        created(owner(), existing);
        List<Map<String, Object>> rows = allCategoryRows();

        assertNameTaken(create(owner(), attempt));

        assertThat(allCategoryRows()).isEqualTo(rows);
    }

    @ParameterizedTest(name = "đã có [{0}]: đổi tên danh mục khác thành [{1}] là trùng")
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = { "Món chính|Món chính",
            "Món chính|MÓN CHÍNH", "Món chính|  món chính ", "Đồ uống|ĐỒ UỐNG", "Ế|ế" })
    void renamingToTheNameOfAnotherCategoryIsTaken(String existing, String attempt) {
        restaurant();
        created(owner(), existing);
        long other = created(owner(), "Khác");
        List<Map<String, Object>> rows = allCategoryRows();

        assertNameTaken(rename(other, attempt));

        assertThat(allCategoryRows()).isEqualTo(rows);
    }

    @ParameterizedTest(name = "dạng Unicode tổ hợp của [{0}] là trùng, kể cả chữ hoa")
    @ValueSource(strings = { "Món chính", "Đồ uống", "Ế ẩm" })
    void theDecomposedFormOfAnExistingNameIsTakenWhenCreatingAndRenaming(String name) {
        restaurant();
        created(owner(), name);
        long other = created(owner(), "Khác");
        String nfd = Normalizer.normalize(name, Normalizer.Form.NFD);
        assertThat(nfd).isNotEqualTo(name);
        List<Map<String, Object>> rows = allCategoryRows();

        for (String attempt : new String[] { nfd, nfd.toUpperCase(java.util.Locale.ROOT) }) {
            assertNameTaken(create(owner(), attempt));
            assertNameTaken(rename(other, attempt));
        }

        assertThat(allCategoryRows()).isEqualTo(rows);
    }

    @Test
    void aDecomposedNameIsStoredAndReturnedInNfc() {
        restaurant();
        String nfd = Normalizer.normalize("Món chính", Normalizer.Form.NFD);

        Response response = create(owner(), "  " + nfd + " ");

        assertThat(response.json().get("name").asString()).isEqualTo("Món chính");
        assertThat(jdbc.queryForObject("SELECT name FROM menu_categories", String.class)).isEqualTo("Món chính");
        assertNameTaken(create(owner(), "Món chính"));

        long other = created(owner(), "Khác");
        assertThat(rename(other, Normalizer.normalize("Đồ uống", Normalizer.Form.NFD)).json().get("name").asString())
                .isEqualTo("Đồ uống");
        assertThat(categoryRow(other).get("name")).isEqualTo("Đồ uống");
    }

    @Test
    void anUnaccentedNameAndTheSameNameInAnotherRestaurantAreAllowed() {
        restaurant();
        approvedRestaurantOf(OTHER_OWNER);
        created(owner(), "Món chính");

        assertThat(create(owner(), "Mon chinh").status()).isEqualTo(201);
        assertThat(create(otherOwner(), "Món chính").status()).isEqualTo(201);
        assertThat(create(otherOwner(), "MON CHINH").status()).isEqualTo(201);
    }

    /** Lưới chốt ở cơ sở dữ liệu: dòng trùng xuất hiện SAU kiểm sớm, ngay trước lệnh ghi của yêu cầu. */
    @ParameterizedTest(name = "trùng tên do ràng buộc {0} chặn lúc ghi là 409")
    @CsvSource({ "uq_menu_categories_name,new.name", "uq_menu_categories_name_ci,upper(new.name)" })
    void aUniqueViolationAtWriteTimeIsReportedAsNameTaken(String constraint, String rivalName) {
        restaurant();
        long existing = created(owner(), "Gốc");
        jdbc.execute("CREATE OR REPLACE FUNCTION test_insert_rival_category() RETURNS trigger AS $$ BEGIN "
                + "IF pg_trigger_depth() = 1 THEN INSERT INTO menu_categories (restaurant_id, name) VALUES "
                + "(NEW.restaurant_id, " + rivalName + "); END IF; RETURN NEW; END; $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER trg_test_insert_rival_category BEFORE INSERT OR UPDATE ON menu_categories "
                + "FOR EACH ROW EXECUTE FUNCTION test_insert_rival_category()");
        try {
            assertNameTaken(create(owner(), "Món mới"));
            assertNameTaken(rename(existing, "Tên mới"));
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS trg_test_insert_rival_category ON menu_categories");
            jdbc.execute("DROP FUNCTION IF EXISTS test_insert_rival_category()");
        }

        assertThat(names(list(owner()))).containsExactly("Gốc");
    }

    // ----- đổi tên -----

    @Test
    void renamingKeepsTheDisplayOrderAndReturnsTheCategory() {
        restaurant();
        created(owner(), "Món chính");
        long id = created(owner(), "Đồ uống");

        Response response = rename(id, "  Giải khát  ");

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("id").asLong()).isEqualTo(id);
        assertThat(response.json().get("name").asString()).isEqualTo("Giải khát");
        assertThat(response.json().get("displayOrder").asInt()).isEqualTo(1);
        assertThat(names(list(owner()))).containsExactly("Món chính", "Giải khát");
    }

    @ParameterizedTest(name = "đổi [Món chính] thành [{0}] của chính nó")
    @ValueSource(strings = { "Món chính", "MÓN CHÍNH", "món chính", " Món chính " })
    void renamingToItsOwnNameInAnyCaseSucceeds(String name) {
        restaurant();
        long id = created(owner(), "Món chính");

        Response response = rename(id, name);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("name").asString()).isEqualTo(name.strip());
        assertThat(categoryRow(id).get("name")).isEqualTo(name.strip());
    }

    // ----- sắp xếp -----

    private long[] threeAndOneForeign() {
        restaurant();
        approvedRestaurantOf(OTHER_OWNER);
        long a = created(owner(), "A");
        long b = created(owner(), "B");
        long c = created(owner(), "C");
        long foreign = created(otherOwner(), "Của quán khác");
        created(otherOwner(), "Của quán khác 2");
        return new long[] { a, b, c, foreign };
    }

    @Test
    void reorderingWithTheFullListAssignsZeroBasedOrderAndSticks() {
        long[] id = threeAndOneForeign();
        JsonNode foreignBefore = list(otherOwner());

        Response response = reorder(owner(), order(id[2], id[0], id[1]));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(ids(response.json())).containsExactly(id[2], id[0], id[1]);
        assertThat(orders(response.json())).containsExactly(0, 1, 2);
        assertThat(ids(list(owner()))).containsExactly(id[2], id[0], id[1]);
        assertThat(orders(list(owner()))).containsExactly(0, 1, 2);
        assertThat(list(otherOwner())).isEqualTo(foreignBefore);
        assertThat(create(owner(), "D").json().get("displayOrder").asInt()).isEqualTo(3);
    }

    /** Mã 0, 1, 2 là ba danh mục của quán, 3 là danh mục của quán khác, 9 là mã không tồn tại. */
    @ParameterizedTest(name = "danh sách {0} là CATEGORY_LIST_CHANGED")
    @ValueSource(strings = { "2 0", "2", "", "2 0 1 3", "2 0 1 9", "2 0 3", "2 0 9", "2 0 0", "2 0 1 1", "3", "9" })
    void aListThatIsNotExactlyTheCurrentSetChangesNothing(String pattern) {
        long[] id = threeAndOneForeign();
        List<Object> sent = new ArrayList<>();
        for (String token : pattern.split(" ")) {
            if (!token.isEmpty()) {
                int index = Integer.parseInt(token);
                sent.add(index == 9 ? 987_654_321L : id[index]);
            }
        }
        JsonNode mine = list(owner());
        JsonNode theirs = list(otherOwner());
        List<Map<String, Object>> rows = allCategoryRows();

        assertError(reorder(owner(), order(sent.toArray())), 409, "CATEGORY_LIST_CHANGED");

        assertThat(list(owner())).isEqualTo(mine);
        assertThat(list(otherOwner())).isEqualTo(theirs);
        assertThat(allCategoryRows()).isEqualTo(rows);
    }

    @ParameterizedTest(name = "thân {0} bị từ chối tại categoryIds")
    @ValueSource(strings = { "{}", "{\"categoryIds\":null}", "{\"categoryIds\":5}", "{\"categoryIds\":\"1,2\"}",
            "{\"categoryIds\":{}}", "{\"categoryIds\":[\"1\"]}", "{\"categoryIds\":[1.5]}",
            "{\"categoryIds\":[null]}", "{\"categoryIds\":[true]}", "{\"categoryIds\":[[1]]}",
            "{\"categoryIds\":[99999999999999999999]}" })
    void aMissingOrNonNumericListIsRejected(String json) {
        restaurant();
        created(owner(), "A");
        List<Map<String, Object>> rows = allCategoryRows();

        assertError(reorder(owner(), json), 400, "VALIDATION_ERROR", "categoryIds");

        assertThat(allCategoryRows()).isEqualTo(rows);
    }

    @Test
    void aMissingOrderBodyIsRejectedAtCategoryIds() {
        restaurant();

        assertError(putWithoutBody(MENU_CATEGORIES + "/order", owner()), 400, "VALIDATION_ERROR", "categoryIds");
    }

    @Test
    void anEmptyListIsAcceptedWhenThereAreNoCategories() {
        restaurant();

        Response response = reorder(owner(), order());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().isArray()).isTrue();
        assertThat(response.json()).isEmpty();
    }

    // ----- xóa -----

    @ParameterizedTest(name = "xóa danh mục có món {0}: món chỉ mất danh mục")
    @EnumSource(DishStatus.class)
    void deletingACategoryOnlyRemovesTheCategoryFromItsDishes(DishStatus status) {
        restaurant();
        MenuCategory doomed = dishes().category(restaurantId, "Bỏ", 0);
        MenuCategory kept = dishes().category(restaurantId, "Giữ", 1);
        Dish dish = dishes().dish(restaurantId).category(doomed).submittedAt(OLD).price(61_000).available(false)
                .status(status).create();
        Dish other = dishes().dish(restaurantId).category(kept).submittedAt(OLD).status(status).create();
        Map<String, Object> row = dishRow(dish.getId());
        Map<String, Object> otherRow = dishRow(other.getId());

        Response response = remove(doomed.getId());

        assertThat(response.status()).as(response.text()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(ids(list(owner()))).containsExactly(kept.getId());
        Map<String, Object> after = dishRow(dish.getId());
        assertThat(after.get("category_id")).isNull();
        row.put("category_id", null);
        assertThat(after).as("mọi cột khác, kể cả trạng thái, giá, còn/hết, submitted_at, version").isEqualTo(row);
        assertThat(dishRow(other.getId())).isEqualTo(otherRow);
        JsonNode view = get(dishUrl(dish.getId()), owner()).json();
        assertThat(view.get("categoryId").isNull()).isTrue();
        assertThat(view.get("categoryName").isNull()).isTrue();
        assertThat(outboxCount()).isZero();
    }

    @Test
    void aSoftDeletedDishAlsoLosesTheDeletedCategory() {
        restaurant();
        MenuCategory doomed = dishes().category(restaurantId, "Bỏ", 0);
        Dish deleted = dishes().dish(restaurantId).category(doomed).deleted(Instant.now()).create();

        assertThat(remove(doomed.getId()).status()).isEqualTo(204);

        assertThat(dishRow(deleted.getId()).get("category_id")).isNull();
    }

    @Test
    void theNameOfADeletedCategoryCanBeUsedAgain() {
        restaurant();
        long id = created(owner(), "Món chính");
        assertThat(remove(id).status()).isEqualTo(204);

        assertError(remove(id), 404, "CATEGORY_NOT_FOUND");
        assertThat(create(owner(), "Món chính").status()).isEqualTo(201);
    }

    // ----- không tìm thấy, điều kiện chung, vai trò -----

    @Test
    void aCategoryOfAnotherRestaurantOrAnUnknownOneIs404OnThePath() {
        long[] id = threeAndOneForeign();
        List<Map<String, Object>> rows = allCategoryRows();

        for (String path : new String[] { MENU_CATEGORIES + "/" + id[3], MENU_CATEGORIES + "/987654321",
                MENU_CATEGORIES + "/abc", MENU_CATEGORIES + "/0", MENU_CATEGORIES + "/99999999999999999999" }) {
            assertError(putJson(path, owner(), nameBody("Mới")), 404, "CATEGORY_NOT_FOUND");
            assertError(delete(path, owner()), 404, "CATEGORY_NOT_FOUND");
        }

        assertThat(allCategoryRows()).isEqualTo(rows);
    }

    @Test
    void invalidDataIsReportedBeforeTheCategoryIsLookedUp() {
        restaurant();

        assertError(rename(987_654_321L, ""), 400, "VALIDATION_ERROR", "name");
    }

    @Test
    void anOwnerWithoutARestaurantGets404OnEveryRoute() {
        assertEveryRoute(404, "RESTAURANT_NOT_FOUND");
    }

    @ParameterizedTest(name = "quán {0}: 409 ở mọi đường")
    @EnumSource(value = ApprovalStatus.class, names = { "PENDING", "REJECTED" })
    void anUnapprovedRestaurantGets409OnEveryRoute(ApprovalStatus status) {
        restaurantOf(OWNER, status);

        assertEveryRoute(409, "RESTAURANT_STATE_INVALID");
        assertThat(allCategoryRows()).isEmpty();
    }

    private void assertEveryRoute(int status, String code) {
        assertError(get(MENU_CATEGORIES, owner()), status, code);
        assertError(create(owner(), "Mới"), status, code);
        assertError(rename(1, "Mới"), status, code);
        assertError(reorder(owner(), order()), status, code);
        assertError(remove(1), status, code);
    }

    @Test
    void otherRolesAreBlockedOnEveryRoute() {
        restaurant();
        for (Identity who : List.of(admin(), Identity.customer(OWNER))) {
            assertBlocked(who, 403, "FORBIDDEN");
        }
        assertBlocked(Identity.anonymous(), 401, "UNAUTHENTICATED");
        assertThat(allCategoryRows()).isEmpty();
    }

    private void assertBlocked(Identity who, int status, String code) {
        assertError(get(MENU_CATEGORIES, who), status, code);
        assertError(create(who, "Mới"), status, code);
        assertError(putJson(MENU_CATEGORIES + "/1", who, nameBody("Mới")), status, code);
        assertError(reorder(who, order()), status, code);
        assertError(delete(MENU_CATEGORIES + "/1", who), status, code);
    }
}
