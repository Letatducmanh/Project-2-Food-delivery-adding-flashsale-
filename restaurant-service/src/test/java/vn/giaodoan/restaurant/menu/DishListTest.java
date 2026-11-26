package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;

/**
 * US1, đường 6 và 8 ({@code GET /restaurants/me/dishes}, {@code GET .../{dishId}}; contracts/menu-api.md mục 0 và 3;
 * FR-016, FR-017, scenario 2). Món dựng bằng {@code DishFixtures} ở mọi trạng thái, kể cả đã xóa mềm.
 */
class DishListTest extends MenuIntegrationTest {

    /** Đúng tập trường của {@code DishView} (mục 0): không URL ảnh, không khóa ảnh. */
    private static final Set<String> DISH_VIEW_FIELDS = Set.of("id", "version", "restaurantId", "name", "description",
            "price", "categoryId", "categoryName", "approvalStatus", "reviewNote", "reviewedBy", "reviewedAt",
            "available", "submittedAt", "createdAt", "updatedAt");

    private static final Set<String> PAGE_FIELDS = Set.of("content", "page", "size", "totalElements", "totalPages");

    private JsonNode list(String query) {
        Response response = get(MENU_DISHES + query, owner());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    @Test
    void theListHoldsEveryUndeletedDishInIdOrderWithTheDishViewFieldsOnly() {
        Restaurant restaurant = approvedRestaurantOf(OWNER);
        long rid = restaurant.getId();
        Dish pending = dishes().dish(rid).name("Chờ").status(DishStatus.PENDING).create();
        Dish approved = dishes().dish(rid).name("Duyệt").status(DishStatus.APPROVED).create();
        Dish rejected = dishes().dish(rid).name("Từ chối").status(DishStatus.REJECTED).reviewNote("Ảnh mờ").create();
        Dish removed = dishes().dish(rid).name("Gỡ").status(DishStatus.REMOVED).reviewNote("Vi phạm").create();
        dishes().dish(rid).name("Đã xóa").deleted(Instant.now()).create();

        JsonNode page = list("");

        assertThat(propertyNames(page)).isEqualTo(PAGE_FIELDS);
        assertThat(pageIds(page)).containsExactly(pending.getId(), approved.getId(), rejected.getId(),
                removed.getId());
        for (JsonNode item : page.get("content")) {
            assertThat(propertyNames(item)).isEqualTo(DISH_VIEW_FIELDS);
            assertThat(item.get("restaurantId").asLong()).isEqualTo(rid);
        }
        assertThat(page.get("totalElements").asLong()).isEqualTo(4);
        assertThat(page.get("totalPages").asInt()).isEqualTo(1);
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
    }

    @Test
    void rejectedAndRemovedDishesCarryTheirReasonAndTheOthersDoNot() {
        long rid = approvedRestaurantOf(OWNER).getId();
        dishes().dish(rid).status(DishStatus.PENDING).create();
        dishes().dish(rid).status(DishStatus.APPROVED).create();
        dishes().dish(rid).status(DishStatus.REJECTED).reviewNote("Ảnh món không rõ").create();
        dishes().dish(rid).status(DishStatus.REMOVED).reviewNote("Món vi phạm quy định").create();

        List<JsonNode> items = list("").get("content").valueStream().toList();

        assertThat(items).extracting(i -> i.get("approvalStatus").asString())
                .containsExactly("PENDING", "APPROVED", "REJECTED", "REMOVED");
        assertThat(items.get(0).get("reviewNote").isNull()).isTrue();
        assertThat(items.get(1).get("reviewNote").isNull()).isTrue();
        assertThat(items.get(2).get("reviewNote").asString()).isEqualTo("Ảnh món không rõ");
        assertThat(items.get(3).get("reviewNote").asString()).isEqualTo("Món vi phạm quy định");
        assertThat(items.get(1).get("reviewedBy").asLong()).isEqualTo(1);
        assertThat(items.get(0).get("reviewedBy").isNull()).isTrue();
    }

    @Test
    void aSoftDeletedDishIsAbsentFromTheListAndTheOneViewIs404() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish kept = dishes().dish(rid).name("Giữ").create();
        Dish deleted = dishes().dish(rid).name("Xóa").deleted(Instant.now()).create();

        assertThat(pageIds(list(""))).containsExactly(kept.getId());
        assertError(get(dishUrl(deleted.getId()), owner()), 404, "DISH_NOT_FOUND");
    }

    @Test
    void theListIsTheCallersOwnDishesOnly() {
        long mine = approvedRestaurantOf(OWNER).getId();
        long theirs = approvedRestaurantOf(OTHER_OWNER).getId();
        Dish own = dishes().dish(mine).create();
        dishes().dish(theirs).create();

        assertThat(pageIds(list(""))).containsExactly(own.getId());
    }

    @Test
    void anEmptyMenuIsAnEmptyPageNotAnError() {
        approvedRestaurantOf(OWNER);

        JsonNode page = list("");

        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("totalElements").asLong()).isZero();
        assertThat(page.get("totalPages").asInt()).isZero();
    }

    @Test
    void oneDishReturnsTheDishViewWithTheCategoryNameAndMatchesTheListItem() {
        long rid = approvedRestaurantOf(OWNER).getId();
        MenuCategory category = dishes().category(rid, "Món chính", 0);
        Dish dish = dishes().dish(rid).name("Bún bò Huế").price(55_000).category(category)
                .status(DishStatus.REJECTED).reviewNote("Ảnh không rõ").create();

        Response response = get(dishUrl(dish.getId()), owner());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(DISH_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(dish.getId());
        assertThat(view.get("version").asInt()).isZero();
        assertThat(view.get("name").asString()).isEqualTo("Bún bò Huế");
        assertThat(view.get("price").asLong()).isEqualTo(55_000);
        assertThat(view.get("categoryId").asLong()).isEqualTo(category.getId());
        assertThat(view.get("categoryName").asString()).isEqualTo("Món chính");
        assertThat(view.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(view.get("reviewNote").asString()).isEqualTo("Ảnh không rõ");
        assertThat(view.get("available").asBoolean()).isTrue();
        assertThat(list("").get("content").get(0)).isEqualTo(view);
    }

    @Test
    void aDishWithoutACategoryHasNullCategoryFields() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish dish = dishes().dish(rid).create();

        JsonNode view = get(dishUrl(dish.getId()), owner()).json();

        assertThat(view.get("categoryId").isNull()).isTrue();
        assertThat(view.get("categoryName").isNull()).isTrue();
    }

    @Test
    void thePagesFollowIdOrderAndTheTotalsAreRight() {
        long rid = approvedRestaurantOf(OWNER).getId();
        List<Long> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(dishes().dish(rid).name("Món " + i).create().getId());
        }

        JsonNode first = list("?page=0&size=2");
        JsonNode second = list("?page=1&size=2");
        JsonNode third = list("?page=2&size=2");

        assertThat(pageIds(first)).containsExactly(ids.get(0), ids.get(1));
        assertThat(pageIds(second)).containsExactly(ids.get(2), ids.get(3));
        assertThat(pageIds(third)).containsExactly(ids.get(4));
        assertThat(first.get("totalElements").asLong()).isEqualTo(5);
        assertThat(first.get("totalPages").asInt()).isEqualTo(3);
        assertThat(first.get("size").asInt()).isEqualTo(2);
        assertThat(second.get("page").asInt()).isEqualTo(1);
    }

    @Test
    void aPagePastTheDataIsEmptyWithoutAnError() {
        long rid = approvedRestaurantOf(OWNER).getId();
        dishes().dish(rid).create();

        JsonNode page = list("?page=7&size=20");

        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        assertThat(page.get("totalPages").asInt()).isEqualTo(1);
    }

    @Test
    void addingADishWhileViewingPageZeroDoesNotShiftThePageAlreadySeen() {
        long rid = approvedRestaurantOf(OWNER).getId();
        List<Long> ids = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ids.add(dishes().dish(rid).name("Món " + i).create().getId());
        }
        JsonNode pageZeroBefore = list("?page=0&size=2");

        long added = createDish(owner(), RestaurantRequests.validDish()).get("id").asLong();

        assertThat(pageIds(list("?page=0&size=2"))).isEqualTo(pageIds(pageZeroBefore))
                .containsExactly(ids.get(0), ids.get(1));
        assertThat(pageIds(list("?page=1&size=2"))).containsExactly(ids.get(2), ids.get(3));
        assertThat(pageIds(list("?page=2&size=2"))).containsExactly(added);
    }

    @Test
    void theOrderIsByIdEvenWhenSubmittedAtIsInTheOppositeOrder() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Instant now = Instant.now();
        Dish first = dishes().dish(rid).submittedAt(now.plusSeconds(100)).create();
        Dish second = dishes().dish(rid).submittedAt(now).create();

        assertThat(pageIds(list(""))).containsExactly(first.getId(), second.getId());
    }
}
