package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.MenuCategory;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * US2, đường 16 ({@code GET /admin/dishes/{dishId}}; contracts/admin-dish-api.md mục 0 và 2; FR-027, scenario 2): chi tiết
 * ở mọi trạng thái chưa xóa mềm, gồm {@code DishView}, {@code requestType} và thông tin quán.
 */
class AdminDishDetailTest extends MenuIntegrationTest {

    private static final Set<String> VIEW_FIELDS = Set.of("id", "version", "restaurantId", "name", "description",
            "price", "categoryId", "categoryName", "approvalStatus", "reviewNote", "reviewedBy", "reviewedAt",
            "available", "submittedAt", "createdAt", "updatedAt", "requestType", "restaurant");
    private static final Set<String> RESTAURANT_FIELDS = Set.of("id", "name", "ownerId", "phone", "street", "ward",
            "province");

    private JsonNode detail(long dishId) {
        Response response = get(adminDishUrl(dishId), admin());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    @ParameterizedTest(name = "chi tiết món {0}")
    @EnumSource(DishStatus.class)
    void theDetailIsAvailableInEveryStatus(DishStatus status) {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish dish = dishes().dish(rid).status(status).create();

        JsonNode view = detail(dish.getId());

        assertThat(propertyNames(view)).isEqualTo(VIEW_FIELDS);
        assertThat(propertyNames(view.get("restaurant"))).isEqualTo(RESTAURANT_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(dish.getId());
        assertThat(view.get("approvalStatus").asString()).isEqualTo(status.name());
        assertThat(view.get("requestType").asString()).isEqualTo("NEW");
    }

    @Test
    void theDetailCarriesTheDishFieldsTheCategoryAndTheRestaurant() {
        Restaurant restaurant = approvedRestaurantOf(OWNER);
        MenuCategory category = dishes().category(restaurant.getId(), "Món chính", 0);
        Dish dish = dishes().dish(restaurant.getId()).name("Bún bò Huế").description("Nước dùng đậm").price(55_000)
                .category(category).status(DishStatus.REJECTED).reviewNote("Ảnh không rõ").available(false)
                .resubmitted(true).create();

        JsonNode view = detail(dish.getId());

        assertThat(view.get("name").asString()).isEqualTo("Bún bò Huế");
        assertThat(view.get("description").asString()).isEqualTo("Nước dùng đậm");
        assertThat(view.get("price").asLong()).isEqualTo(55_000);
        assertThat(view.get("categoryId").asLong()).isEqualTo(category.getId());
        assertThat(view.get("categoryName").asString()).isEqualTo("Món chính");
        assertThat(view.get("reviewNote").asString()).isEqualTo("Ảnh không rõ");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(1);
        assertThat(view.get("available").asBoolean()).isFalse();
        assertThat(view.get("version").asInt()).isZero();
        assertThat(view.get("restaurantId").asLong()).isEqualTo(restaurant.getId());
        assertThat(view.get("requestType").asString()).isEqualTo("RESUBMISSION");
        assertThat(Instant.parse(view.get("submittedAt").asString())).isEqualTo(submittedAtOf(dish.getId()));

        Map<String, Object> row = restaurantRow(restaurant.getId());
        JsonNode info = view.get("restaurant");
        assertThat(info.get("id").asLong()).isEqualTo(restaurant.getId());
        assertThat(info.get("ownerId").asLong()).isEqualTo(OWNER);
        assertThat(info.get("name").asString()).isEqualTo(row.get("name"));
        assertThat(info.get("phone").asString()).isEqualTo(row.get("phone"));
        assertThat(info.get("street").asString()).isEqualTo(row.get("street"));
        assertThat(info.get("ward").asString()).isEqualTo(row.get("ward"));
        assertThat(info.get("province").asString()).isEqualTo(row.get("province"));
    }

    @Test
    void theResponseNeverCarriesAnImageKeyOrUrl() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish dish = dishes().dish(rid).create();

        Response response = get(adminDishUrl(dish.getId()), admin());

        assertThat(response.text()).doesNotContain(dish.getImageKey()).doesNotContain("imageKey")
                .doesNotContain("image_url");
    }

    @Test
    void aSoftDeletedOrUnknownDishIs404() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish deleted = dishes().dish(rid).deleted(Instant.now()).create();

        assertError(get(adminDishUrl(deleted.getId()), admin()), 404, "DISH_NOT_FOUND");
        assertError(get(adminDishUrl(987_654_321L), admin()), 404, "DISH_NOT_FOUND");
    }

    @ParameterizedTest(name = "mã món \"{0}\" là 404")
    @ValueSource(strings = { "abc", "0", "-1", "1.5", "99999999999999999999" })
    void aDishIdThatIsNotAPositive64BitIntegerIs404(String id) {
        assertError(get(ADMIN_DISHES + "/" + id, admin()), 404, "DISH_NOT_FOUND");
    }

    @Test
    void theOwnerAndACustomerAre403AndNoIdentityIs401() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish dish = dishes().dish(rid).create();

        assertError(get(adminDishUrl(dish.getId()), owner()), 403, "FORBIDDEN");
        assertError(get(adminDishUrl(dish.getId()), Identity.customer(9)), 403, "FORBIDDEN");
        assertError(get(adminDishUrl(dish.getId()), Identity.anonymous()), 401, "UNAUTHENTICATED");
    }
}
