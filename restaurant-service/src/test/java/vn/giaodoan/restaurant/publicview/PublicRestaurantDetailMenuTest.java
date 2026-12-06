package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.MenuCategory;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.PublicResponseAssertions;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.SqlStatements;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * {@code GET /restaurants/{id}} và {@code GET /restaurants/{id}/menu} (tính năng 006, Story 2;
 * specs/006-khach-xem-quan/contracts/public-api.md mục 4, 5, 6).
 */
class PublicRestaurantDetailMenuTest extends MenuIntegrationTest {

    private static String detailPath(Object id) {
        return "/restaurants/" + id;
    }

    private static String menuPath(Object id) {
        return "/restaurants/" + id + "/menu";
    }

    private long approved() {
        return fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN)
                .create().restaurant().getId();
    }

    private Dish dish(long restaurantId, String name, MenuCategory category) {
        var builder = dishes().dish(restaurantId).name(name).status(DishStatus.APPROVED);
        if (category != null) {
            builder.category(category);
        }
        return builder.create();
    }

    private void displayOrder(Dish dish, int order) {
        jdbc.update("UPDATE dishes SET display_order = ? WHERE id = ?", order, dish.getId());
    }

    private JsonNode ok(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private static List<String> fields(JsonNode object) {
        return object.properties().stream().map(Map.Entry::getKey).collect(Collectors.toList());
    }

    private static List<String> names(JsonNode array) {
        List<String> names = new ArrayList<>();
        array.forEach(node -> names.add(node.get("name").isNull() ? null : node.get("name").asString()));
        return names;
    }

    // ===== chi tiết =====

    @Test
    void theDetailHasExactlyTheContractFields() {
        long id = fixtures().restaurant(OWNER).name("Phở Bát Đá Ông Tư").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).deliveryFee(15_000).cuisines(5, 2).create().restaurant().getId();
        jdbc.update("UPDATE restaurants SET rating_avg = ?, rating_count = ? WHERE id = ?", new BigDecimal("4.50"), 12,
                id);

        Response response = get(detailPath(id), Identity.anonymous());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Cache-Control")).isNull();
        JsonNode json = response.json();
        assertThat(fields(json)).containsExactlyInAnyOrder("id", "name", "street", "ward", "province", "cuisines",
                "ratingAvg", "ratingCount", "deliveryFee", "operatingStatus", "hasLogo", "hasCover", "description");
        assertThat(json.get("id").asLong()).isEqualTo(id);
        assertThat(json.get("name").asString()).isEqualTo("Phở Bát Đá Ông Tư");
        assertThat(json.get("street").asString()).isEqualTo("12 Nguyễn Trãi");
        assertThat(json.get("ward").asString()).isEqualTo("Phường Bến Thành");
        assertThat(json.get("province").asString()).isEqualTo("TP. Hồ Chí Minh");
        assertThat(json.get("deliveryFee").asLong()).isEqualTo(15_000);
        assertThat(json.get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(response.text()).contains("\"ratingAvg\":4.50,", "\"ratingCount\":12,")
                .doesNotContain("0901234567");
        JsonNode cuisines = json.get("cuisines");
        assertThat(cuisines.size()).isEqualTo(2);
        assertThat(fields(cuisines.get(0))).containsExactlyInAnyOrder("id", "name", "slug", "icon", "position");
        assertThat(cuisines.get(0).get("id").asInt()).isEqualTo(5);
        assertThat(cuisines.get(0).get("position").asInt()).isEqualTo(1);
        assertThat(cuisines.get(1).get("id").asInt()).isEqualTo(2);
        assertThat(cuisines.get(1).get("position").asInt()).isEqualTo(2);
        PublicResponseAssertions.assertNoInternalFields(json);
    }

    @Test
    void aPausedRestaurantCanStillBeViewed() {
        long id = approvedRestaurantOf(OWNER).getId();
        dish(id, "Cơm tấm", null);

        assertThat(ok(detailPath(id)).get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(ok(menuPath(id)).get("categories").get(0).get("dishes").size()).isEqualTo(1);
    }

    // ===== thực đơn =====

    @Test
    void theMenuHasExactlyTheContractFields() {
        long id = approved();
        MenuCategory category = dishes().category(id, "Phở", 0);
        Dish dish = dishes().dish(id).name("Phở tái").description("Nước dùng hầm xương").price(55_000)
                .category(category).status(DishStatus.APPROVED).create();

        JsonNode menu = ok(menuPath(id));

        assertThat(fields(menu)).containsExactlyInAnyOrder("restaurantId", "categories");
        assertThat(menu.get("restaurantId").asLong()).isEqualTo(id);
        JsonNode group = menu.get("categories").get(0);
        assertThat(fields(group)).containsExactlyInAnyOrder("id", "name", "dishes");
        assertThat(group.get("id").asLong()).isEqualTo(category.getId());
        assertThat(group.get("name").asString()).isEqualTo("Phở");
        JsonNode item = group.get("dishes").get(0);
        assertThat(fields(item)).containsExactlyInAnyOrder("id", "name", "description", "price", "available");
        assertThat(item.get("id").asLong()).isEqualTo(dish.getId());
        assertThat(item.get("name").asString()).isEqualTo("Phở tái");
        assertThat(item.get("description").asString()).isEqualTo("Nước dùng hầm xương");
        assertThat(item.get("price").asLong()).isEqualTo(55_000);
        assertThat(item.get("available").asBoolean()).isTrue();
        PublicResponseAssertions.assertNoInternalFields(menu);
    }

    @Test
    void aDishWithoutADescriptionHasNullDescription() {
        long id = approved();
        dishes().dish(id).name("Trà đá").description(null).status(DishStatus.APPROVED).create();

        JsonNode item = ok(menuPath(id)).get("categories").get(0).get("dishes").get(0);

        assertThat(item.has("description")).isTrue();
        assertThat(item.get("description").isNull()).isTrue();
    }

    @Test
    void categoriesAndDishesFollowDisplayOrderThenIdAndEmptyCategoriesAreHidden() {
        long id = approved();
        MenuCategory later = dishes().category(id, "Sau cùng", 2);
        MenuCategory first = dishes().category(id, "Đầu, mã nhỏ", 1);
        MenuCategory second = dishes().category(id, "Đầu, mã lớn", 1);
        dishes().category(id, "Không có món", 0);
        MenuCategory onlyHidden = dishes().category(id, "Chỉ có món chờ duyệt", 0);
        dishes().dish(id).name("Món chờ").category(onlyHidden).status(DishStatus.PENDING).create();
        Dish orderFive = dish(id, "Thứ tự 5", first);
        Dish orderOneA = dish(id, "Thứ tự 1, mã nhỏ", first);
        Dish orderOneB = dish(id, "Thứ tự 1, mã lớn", first);
        displayOrder(orderFive, 5);
        displayOrder(orderOneA, 1);
        displayOrder(orderOneB, 1);
        dish(id, "Món của nhóm sau cùng", later);
        dish(id, "Món của nhóm mã lớn", second);

        JsonNode categories = ok(menuPath(id)).get("categories");

        assertThat(names(categories)).containsExactly("Đầu, mã nhỏ", "Đầu, mã lớn", "Sau cùng");
        assertThat(names(categories.get(0).get("dishes")))
                .containsExactly("Thứ tự 1, mã nhỏ", "Thứ tự 1, mã lớn", "Thứ tự 5");
    }

    @Test
    void dishesWithoutACategoryFormOneUnnamedGroupAtTheEnd() {
        long id = approved();
        MenuCategory category = dishes().category(id, "Món chính", 100);
        Dish loose = dish(id, "Không danh mục 1", null);
        dish(id, "Trong danh mục", category);
        Dish secondLoose = dish(id, "Không danh mục 2", null);
        displayOrder(loose, 3);
        displayOrder(secondLoose, 1);

        JsonNode categories = ok(menuPath(id)).get("categories");

        assertThat(names(categories)).containsExactly("Món chính", null);
        JsonNode unnamed = categories.get(1);
        assertThat(unnamed.get("id").isNull()).isTrue();
        assertThat(names(unnamed.get("dishes"))).containsExactly("Không danh mục 2", "Không danh mục 1");
    }

    @Test
    void thereIsNoUnnamedGroupWhenOnlyHiddenDishesHaveNoCategory() {
        long id = approved();
        MenuCategory category = dishes().category(id, "Món chính", 0);
        dish(id, "Trong danh mục", category);
        dishes().dish(id).name("Chờ duyệt không danh mục").status(DishStatus.PENDING).create();

        assertThat(names(ok(menuPath(id)).get("categories"))).containsExactly("Món chính");
    }

    @Test
    void aRestaurantWithoutCategoriesHasOnlyTheUnnamedGroup() {
        long id = approved();
        dish(id, "Món lẻ", null);

        JsonNode categories = ok(menuPath(id)).get("categories");

        assertThat(categories.size()).isEqualTo(1);
        assertThat(categories.get(0).get("id").isNull()).isTrue();
        assertThat(categories.get(0).get("name").isNull()).isTrue();
    }

    @Test
    void soldOutDishesAreShownEvenWhenEveryDishIsSoldOut() {
        long id = approved();
        MenuCategory category = dishes().category(id, "Món chính", 0);
        dishes().dish(id).name("Hết 1").category(category).status(DishStatus.APPROVED).available(false).create();
        dishes().dish(id).name("Hết 2").status(DishStatus.APPROVED).available(false).create();

        JsonNode categories = ok(menuPath(id)).get("categories");

        assertThat(names(categories)).containsExactly("Món chính", null);
        assertThat(categories.get(0).get("dishes").get(0).get("available").asBoolean()).isFalse();
        assertThat(categories.get(1).get("dishes").get(0).get("available").asBoolean()).isFalse();
    }

    @Test
    void aRestaurantWithoutPublicDishesHasAnEmptyMenu() {
        long id = approved();
        dishes().category(id, "Trống", 0);
        dishes().dish(id).status(DishStatus.PENDING).create();

        JsonNode menu = ok(menuPath(id));

        assertThat(menu.get("restaurantId").asLong()).isEqualTo(id);
        assertThat(menu.get("categories").isArray()).isTrue();
        assertThat(menu.get("categories").size()).isZero();
        assertThat(ok(detailPath(id)).get("id").asLong()).isEqualTo(id);
    }

    @Test
    void theMenuIsNotPaged() {
        long id = approved();
        for (int i = 0; i < 25; i++) {
            dish(id, "Món " + i, null);
        }

        assertThat(ok(menuPath(id) + "?size=1&page=3").get("categories").get(0).get("dishes").size()).isEqualTo(25);
    }

    @Test
    void longNamesAreReturnedInFull() {
        String restaurantName = "Quán Bún Bò Huế Gia Truyền ".repeat(6).substring(0, 150);
        String dishName = "Bún bò giò heo đặc biệt ".repeat(7).substring(0, 150);
        long id = fixtures().restaurant(OWNER).name(restaurantName).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create().restaurant().getId();
        dish(id, dishName, null);

        assertThat(ok(detailPath(id)).get("name").asString()).isEqualTo(restaurantName).hasSize(150);
        assertThat(ok(menuPath(id)).get("categories").get(0).get("dishes").get(0).get("name").asString())
                .isEqualTo(dishName).hasSize(150);
    }

    // ===== ảnh món (kịch bản 7) =====

    @Test
    void everyDishImageCanBeLoadedByIdAndTheMenuHasNoImagePath() {
        long id = approved();
        Dish png = dish(id, "Ảnh PNG", dishes().category(id, "Món chính", 0));
        Dish jpeg = dishes().dish(id).name("Ảnh JPEG").status(DishStatus.APPROVED).jpeg().create();

        Response menu = get(menuPath(id), Identity.anonymous());

        assertThat(menu.text()).doesNotContainIgnoringCase("image").doesNotContain(png.getImageKey(),
                jpeg.getImageKey());
        List<Long> ids = new ArrayList<>();
        menu.json().get("categories")
                .forEach(group -> group.get("dishes").forEach(item -> ids.add(item.get("id").asLong())));
        assertThat(ids).containsExactly(png.getId(), jpeg.getId());
        Response first = get("/dishes/" + png.getId() + "/image", Identity.anonymous());
        assertThat(first.status()).isEqualTo(200);
        assertThat(first.body()).isEqualTo(TestFiles.png());
        Response second = get("/dishes/" + jpeg.getId() + "/image", Identity.anonymous());
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.body()).isEqualTo(TestFiles.jpeg());
    }

    // ===== không tìm thấy =====

    private void assertRestaurantNotFound(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(path).isEqualTo(404);
        JsonNode json = response.json();
        assertThat(json.get("code").asString()).as(path).isEqualTo("RESTAURANT_NOT_FOUND");
        assertThat(json.get("message").asString()).as(path).isEqualTo("Không tìm thấy quán");
        assertThat(json.has("errors")).as(path).isFalse();
    }

    @ParameterizedTest(name = "quán {0} → cùng 404")
    @CsvSource({"PENDING", "REJECTED"})
    void aRestaurantThatIsNotApprovedIsNotFound(ApprovalStatus approval) {
        long id = restaurantOf(OWNER, approval).getId();
        dish(id, "Món đã duyệt", null);

        assertRestaurantNotFound(detailPath(id));
        assertRestaurantNotFound(menuPath(id));
    }

    @ParameterizedTest(name = "mã {0} → cùng 404")
    @ValueSource(strings = {"999999", "9223372036854775807", "9223372036854775808", "99999999999999999999", "0", "abc",
            "-1", "1a", "1.5"})
    void anUnknownOrInvalidIdIsNotFound(String id) {
        approved();

        assertRestaurantNotFound(detailPath(id));
        assertRestaurantNotFound(menuPath(id));
    }

    @Test
    void leadingZerosMeanTheSameRestaurant() {
        long id = approved();
        dish(id, "Cơm tấm", null);

        assertThat(get(detailPath("00" + id), Identity.anonymous()).text())
                .isEqualTo(get(detailPath(id), Identity.anonymous()).text());
        assertThat(get(menuPath("00" + id), Identity.anonymous()).text())
                .isEqualTo(get(menuPath(id), Identity.anonymous()).text());
        assertThat(RedisTestSupport.keys("restaurant:*"))
                .containsExactly("restaurant:detail::" + id, "restaurant:menu::" + id);
    }

    // ===== phương thức =====

    @Test
    void headIsAllowedLikeGet() {
        long id = approved();

        for (String path : List.of(detailPath(id), menuPath(id))) {
            Response response = call("HEAD", path, Identity.anonymous());

            assertThat(response.status()).as(path).isEqualTo(200);
            assertThat(response.header("Content-Type")).startsWith("application/json");
            assertThat(response.body()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0} → 405")
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void otherMethodsAreNotAllowed(String method) {
        long id = approved();

        for (String path : List.of(detailPath(id), menuPath(id))) {
            Response response = call(method, path, Identity.anonymous());

            assertThat(response.status()).as(path).isEqualTo(405);
            assertThat(response.json().get("code").asString()).isEqualTo("METHOD_NOT_ALLOWED");
        }
    }

    // ===== số câu lệnh =====

    @Test
    void theDetailTakesOneStatementAndTheMenuTwoWhateverTheNumberOfDishes() {
        long small = approved();
        dish(small, "Một món", null);
        long large = fixtures().restaurant(OTHER_OWNER).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).cuisines(2, 5).create().restaurant().getId();
        for (int i = 0; i < 5; i++) {
            MenuCategory category = dishes().category(large, "Nhóm " + i, i);
            for (int j = 0; j < 8; j++) {
                dishes().dish(large).name("Món " + i + "-" + j).category(category).status(DishStatus.APPROVED)
                        .submittedAt(Instant.now()).create();
            }
        }

        List<String> smallDetail = SqlStatements.during(() -> ok(detailPath(small)));
        List<String> largeDetail = SqlStatements.during(() -> ok(detailPath(large)));
        List<String> smallMenu = SqlStatements.during(() -> ok(menuPath(small)));
        List<String> largeMenu = SqlStatements.during(() -> ok(menuPath(large)));

        assertThat(smallDetail).hasSize(1);
        assertThat(largeDetail).containsExactlyElementsOf(smallDetail);
        assertThat(smallMenu).hasSize(2);
        assertThat(largeMenu).containsExactlyElementsOf(smallMenu);
        // Trúng đệm: không câu lệnh nào
        assertThat(SqlStatements.during(() -> ok(detailPath(large)))).isEmpty();
        assertThat(SqlStatements.during(() -> ok(menuPath(large)))).isEmpty();
        // Quán không được hiển thị: một câu lệnh cho mỗi đường, không đọc thực đơn
        assertThat(SqlStatements.during(() -> get(detailPath(999999), Identity.anonymous()))).hasSize(1);
        assertThat(SqlStatements.during(() -> get(menuPath(999999), Identity.anonymous()))).hasSize(1);
    }
}
