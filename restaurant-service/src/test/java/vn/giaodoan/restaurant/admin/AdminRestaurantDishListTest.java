package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;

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
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * US6, đường 18 ({@code GET /admin/restaurants/{restaurantId}/dishes}; contracts/admin-dish-api.md mục 3; FR-027a;
 * scenario 7): món chưa xóa mềm của một quán, {@code id} tăng dần, lọc tùy chọn theo trạng thái, phân trang 20/100.
 * Thứ tự: dữ liệu (400) → quán (404).
 */
class AdminRestaurantDishListTest extends MenuIntegrationTest {

    private static final Instant OLD = Instant.parse("2026-11-20T08:00:00Z");

    private long restaurantId;

    private void restaurant() {
        restaurantId = approvedRestaurantOf(OWNER).getId();
    }

    private static String listUrl(Object restaurantId) {
        return "/admin/restaurants/" + restaurantId + "/dishes";
    }

    private JsonNode ok(String url) {
        Response response = get(url, admin());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private void assertEmptyPage(JsonNode page) {
        assertThat(page.get("content").size()).isZero();
        assertThat(page.get("totalElements").asLong()).isZero();
        assertThat(page.get("totalPages").asInt()).isZero();
    }

    private Dish dish(DishStatus status) {
        return dishes().dish(restaurantId).status(status).create();
    }

    // ----- nội dung -----

    @Test
    void everyUndeletedDishOfTheRestaurantIsListedInIdOrderWithExactlyTheItemFields() {
        restaurant();
        Dish pending = dishes().dish(restaurantId).name("Chờ").submittedAt(OLD.plusSeconds(3600)).create();
        Dish approved = dishes().dish(restaurantId).name("Duyệt").price(61_000).available(false)
                .submittedAt(OLD).status(DishStatus.APPROVED).create();
        Dish rejected = dish(DishStatus.REJECTED);
        Dish removed = dish(DishStatus.REMOVED);
        dishes().dish(restaurantId).status(DishStatus.APPROVED).deleted(Instant.now()).create();
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        dishes().dish(other).status(DishStatus.APPROVED).create();

        JsonNode page = ok(listUrl(restaurantId));

        assertThat(pageIds(page)).containsExactly(pending.getId(), approved.getId(), rejected.getId(),
                removed.getId());
        assertThat(page.get("totalElements").asLong()).isEqualTo(4);
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        for (JsonNode item : page.get("content")) {
            assertThat(item.propertyNames()).containsExactlyInAnyOrder("id", "name", "price", "approvalStatus",
                    "available", "updatedAt");
        }
        JsonNode item = page.get("content").get(1);
        assertThat(item.get("name").asString()).isEqualTo("Duyệt");
        assertThat(item.get("price").asLong()).isEqualTo(61_000);
        assertThat(item.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(item.get("available").asBoolean()).isFalse();
        assertThat(Instant.parse(item.get("updatedAt").asString()))
                .isEqualTo(instant(dishRow(approved.getId()).get("updated_at")));
    }

    @Test
    void theOrderStaysByIdAfterAnOlderDishChanges() {
        restaurant();
        Dish first = dish(DishStatus.APPROVED);
        Dish second = dish(DishStatus.APPROVED);
        assertThat(putJson(dishUrl(first.getId()) + "/price", owner(), "{\"version\":0,\"price\":60000}").status())
                .isEqualTo(200);

        assertThat(pageIds(ok(listUrl(restaurantId)))).containsExactly(first.getId(), second.getId());
    }

    @Test
    void listingChangesNothing() {
        restaurant();
        Dish dish = dish(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        ok(listUrl(restaurantId) + "?status=APPROVED");

        assertThat(dishRow(dish.getId())).isEqualTo(row);
        assertThat(outboxCount()).isZero();
    }

    // ----- lọc theo trạng thái -----

    @ParameterizedTest(name = "lọc status={0}")
    @EnumSource(DishStatus.class)
    void theStatusFilterKeepsOnlyThatStatus(DishStatus status) {
        restaurant();
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            for (DishStatus each : DishStatus.values()) {
                long id = dish(each).getId();
                if (each == status) {
                    expected.add(id);
                }
            }
        }
        dishes().dish(restaurantId).status(status).deleted(Instant.now()).create();
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        dishes().dish(other).status(status).create();

        JsonNode page = ok(listUrl(restaurantId) + "?status=" + status);

        assertThat(pageIds(page)).containsExactlyElementsOf(expected);
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
        for (JsonNode item : page.get("content")) {
            assertThat(item.get("approvalStatus").asString()).isEqualTo(status.name());
        }
    }

    @ParameterizedTest(name = "status=[{0}] là 400 tại status")
    @ValueSource(strings = { "XYZ", "approved", "", "APPROVED,REMOVED", "APPROVED&status=PENDING", "1" })
    void anUnknownStatusIsRejected(String status) {
        restaurant();

        assertError(get(listUrl(restaurantId) + "?status=" + status, admin()), 400, "VALIDATION_ERROR", "status");
    }

    // ----- quán -----

    @ParameterizedTest(name = "mã quán {0} là 404")
    @ValueSource(strings = { "987654321", "0", "-1", "abc", "1.5", "99999999999999999999" })
    void anUnknownOrMalformedRestaurantIdIs404(String id) {
        restaurant();

        assertError(get(listUrl(id), admin()), 404, "RESTAURANT_NOT_FOUND");
    }

    @Test
    void invalidDataIsReportedBeforeTheRestaurantIsLookedUp() {
        assertError(get(listUrl(987_654_321L) + "?status=XYZ", admin()), 400, "VALIDATION_ERROR", "status");
        assertError(get(listUrl(987_654_321L) + "?size=101", admin()), 400, "VALIDATION_ERROR", "size");
    }

    @ParameterizedTest(name = "quán {0} chưa có món: trang rỗng")
    @EnumSource(ApprovalStatus.class)
    void aRestaurantWithoutDishesGivesAnEmptyPageWhateverItsStatus(ApprovalStatus status) {
        long id = restaurantOf(OWNER, status).getId();

        assertEmptyPage(ok(listUrl(id)));
        assertEmptyPage(ok(listUrl(id) + "?status=APPROVED"));
    }

    // ----- phân trang -----

    @Test
    void thePagesAreStableDefaultTo20AndAcceptUpTo100() {
        restaurant();
        List<Long> approved = new ArrayList<>();
        List<Long> all = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            long id = dish(DishStatus.APPROVED).getId();
            approved.add(id);
            all.add(id);
            if (i % 5 == 0) {
                all.add(dish(DishStatus.PENDING).getId());
            }
        }

        JsonNode first = ok(listUrl(restaurantId));
        JsonNode second = ok(listUrl(restaurantId) + "?page=1");

        assertThat(pageIds(first)).containsExactlyElementsOf(all.subList(0, 20));
        assertThat(pageIds(second)).containsExactlyElementsOf(all.subList(20, 30));
        assertThat(first.get("totalElements").asLong()).isEqualTo(30);
        assertThat(first.get("totalPages").asInt()).isEqualTo(2);
        assertThat(pageIds(ok(listUrl(restaurantId) + "?size=100"))).containsExactlyElementsOf(all);
        assertThat(pageIds(ok(listUrl(restaurantId) + "?page=9"))).isEmpty();

        JsonNode filtered = ok(listUrl(restaurantId) + "?status=APPROVED&page=2&size=10");
        assertThat(pageIds(filtered)).containsExactlyElementsOf(approved.subList(20, 25));
        assertThat(filtered.get("totalElements").asLong()).isEqualTo(25);
        assertThat(filtered.get("totalPages").asInt()).isEqualTo(3);
        assertThat(filtered.get("size").asInt()).isEqualTo(10);
    }

    @ParameterizedTest(name = "{0} là 400 tại {1}")
    @CsvSource({ "size=101,size", "size=0,size", "page=-1,page", "page=abc,page", "size=abc,size" })
    void invalidPagingIsRejected(String query, String field) {
        restaurant();

        assertError(get(listUrl(restaurantId) + "?" + query, admin()), 400, "VALIDATION_ERROR", field);
    }

    // ----- vai trò, không đụng đường của 004 -----

    @Test
    void onlyAnAdminMayList() {
        restaurant();
        String url = listUrl(restaurantId);

        assertError(get(url, owner()), 403, "FORBIDDEN");
        assertError(get(url, Identity.customer(OWNER)), 403, "FORBIDDEN");
        assertError(get(url, Identity.anonymous()), 401, "UNAUTHENTICATED");
    }

    @Test
    void theRestaurantDetailRouteOfFeature004StillWorksNextToThisOne() {
        restaurant();
        Dish dish = dish(DishStatus.APPROVED);

        JsonNode detail = ok("/admin/restaurants/" + restaurantId);

        assertThat(detail.get("id").asLong()).isEqualTo(restaurantId);
        assertThat(detail.has("documents")).isTrue();
        assertThat(pageIds(ok(listUrl(restaurantId)))).containsExactly(dish.getId());
    }
}
