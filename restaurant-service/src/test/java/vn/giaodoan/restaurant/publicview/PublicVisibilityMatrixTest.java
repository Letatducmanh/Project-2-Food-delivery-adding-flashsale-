package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.DishRepository;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.MenuCategory;
import vn.giaodoan.restaurant.menu.MenuCategoryRepository;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.DishFixtures;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Ma trận hiển thị của đường đọc công khai (tính năng 006, SC-003, FR-002, FR-003): quán và món ở mọi trạng thái, chỉ
 * những gì khách được thấy mới xuất hiện và được đếm. Phase sau chỉ thêm ca (thực đơn, loại hình, tìm kiếm, giá) trên
 * cùng bộ dữ liệu.
 */
class PublicVisibilityMatrixTest extends RestaurantIntegrationTest {

    private long openId;
    private long pausedId;
    private long pendingId;
    private long rejectedId;

    @BeforeEach
    void restaurantsInEveryState() {
        pendingId = restaurant(11, ApprovalStatus.PENDING, OperatingStatus.PAUSED);
        openId = restaurant(12, ApprovalStatus.APPROVED, OperatingStatus.OPEN);
        rejectedId = restaurant(13, ApprovalStatus.REJECTED, OperatingStatus.PAUSED);
        pausedId = restaurant(14, ApprovalStatus.APPROVED, OperatingStatus.PAUSED);
    }

    private long restaurant(long ownerId, ApprovalStatus approval, OperatingStatus operating) {
        return fixtures().restaurant(ownerId).approval(approval).operating(operating).create().restaurant().getId();
    }

    private JsonNode page(String query) {
        Response response = get("/restaurants" + query, Identity.anonymous());
        assertThat(response.status()).isEqualTo(200);
        return response.json();
    }

    @Test
    void theListShowsOnlyApprovedRestaurantsOpenOrPaused() {
        JsonNode json = page("");

        List<Long> ids = new ArrayList<>();
        json.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        assertThat(ids).containsExactly(openId, pausedId).doesNotContain(pendingId, rejectedId);
        assertThat(json.get("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void hiddenRestaurantsAreNotCountedOnAnyPage() {
        List<Long> ids = new ArrayList<>();
        for (int number = 0; number < 4; number++) {
            JsonNode json = page("?size=1&page=" + number);
            assertThat(json.get("totalElements").asLong()).isEqualTo(2);
            assertThat(json.get("totalPages").asInt()).isEqualTo(2);
            json.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        }

        assertThat(ids).containsExactly(openId, pausedId);
    }

    // ===== chi tiết và thực đơn: trạng thái quán × trạng thái món × xóa mềm (Phase 4) =====

    @Autowired
    private DishRepository dishRepository;

    @Autowired
    private MenuCategoryRepository categoryRepository;

    /** Một món của ma trận: tên và giá không trùng nhau giữa mọi món. */
    private record Seeded(long restaurantId, long id, String name, long price, boolean visible) {
    }

    /** Mỗi quán có đủ mọi trạng thái món × xóa mềm, một nửa trong danh mục, một nửa không danh mục. */
    private List<Seeded> seedDishes() {
        DishFixtures fixtures = new DishFixtures(dishRepository, categoryRepository, dishImagesDir());
        List<Seeded> seeded = new ArrayList<>();
        long price = 10_000;
        for (long restaurantId : List.of(pendingId, openId, rejectedId, pausedId)) {
            MenuCategory category = fixtures.category(restaurantId, "Món chính", 0);
            for (DishStatus status : DishStatus.values()) {
                for (boolean deleted : new boolean[] {false, true}) {
                    for (boolean categorized : new boolean[] {false, true}) {
                        price += 1_000;
                        String name = "Món q" + restaurantId + " " + status + (deleted ? " đã xóa" : "")
                                + (categorized ? " có nhóm" : " lẻ");
                        DishFixtures.Builder builder = fixtures.dish(restaurantId).name(name).price(price)
                                .status(status);
                        if (categorized) {
                            builder.category(category);
                        }
                        if (deleted) {
                            builder.deleted(Instant.now());
                        }
                        boolean visible = status == DishStatus.APPROVED && !deleted
                                && (restaurantId == openId || restaurantId == pausedId);
                        seeded.add(new Seeded(restaurantId, builder.create().getId(), name, price, visible));
                    }
                }
            }
        }
        return seeded;
    }

    @Test
    void theMenuShowsOnlyApprovedNotDeletedDishesOfApprovedRestaurants() {
        List<Seeded> seeded = seedDishes();

        for (long restaurantId : List.of(openId, pausedId)) {
            Response response = get("/restaurants/" + restaurantId + "/menu", Identity.anonymous());
            assertThat(response.status()).isEqualTo(200);
            List<Long> ids = new ArrayList<>();
            List<Long> prices = new ArrayList<>();
            response.json().get("categories").forEach(group -> group.get("dishes").forEach(dish -> {
                ids.add(dish.get("id").asLong());
                prices.add(dish.get("price").asLong());
            }));
            List<Seeded> expected = seeded.stream()
                    .filter(dish -> dish.restaurantId() == restaurantId && dish.visible()).toList();
            assertThat(expected).hasSize(2);
            assertThat(ids).containsExactlyInAnyOrderElementsOf(expected.stream().map(Seeded::id).toList());
            assertThat(prices).containsExactlyInAnyOrderElementsOf(expected.stream().map(Seeded::price).toList());
            assertThat(response.text()).doesNotContain(seeded.stream().filter(dish -> !expected.contains(dish))
                    .map(dish -> "\"" + dish.name() + "\"").toArray(String[]::new));
        }
    }

    @Test
    void theDetailAndMenuOfHiddenRestaurantsAreNotFoundWhateverTheirDishes() {
        seedDishes();

        for (long restaurantId : List.of(pendingId, rejectedId)) {
            for (String path : List.of("/restaurants/" + restaurantId, "/restaurants/" + restaurantId + "/menu")) {
                Response response = get(path, Identity.anonymous());
                assertThat(response.status()).as(path).isEqualTo(404);
                assertThat(response.json().get("code").asString()).as(path).isEqualTo("RESTAURANT_NOT_FOUND");
                assertThat(response.text()).as(path).doesNotContain("Món q", "Quán thử");
            }
        }
    }

    @Test
    void theDetailOfAnApprovedRestaurantMentionsNoDish() {
        seedDishes();

        for (long restaurantId : List.of(openId, pausedId)) {
            Response response = get("/restaurants/" + restaurantId, Identity.anonymous());
            assertThat(response.status()).isEqualTo(200);
            assertThat(response.text()).doesNotContain("Món q");
        }
    }

    // ===== tìm kiếm: chỉ cái khách được thấy mới xuất hiện và được đếm (Phase 7) =====

    private JsonNode search(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(path).isEqualTo(200);
        return response.json();
    }

    private static List<Long> idsOf(JsonNode json) {
        List<Long> ids = new ArrayList<>();
        json.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    @Test
    void searchShowsOnlyVisibleDishesAndCountsOnlyThem() {
        List<Seeded> seeded = seedDishes();
        List<Long> visible = seeded.stream().filter(Seeded::visible).map(Seeded::id).toList();
        assertThat(visible).hasSize(4);

        JsonNode json = search("/dishes?q=mon%20q&size=100");

        assertThat(idsOf(json)).containsExactlyInAnyOrderElementsOf(visible);
        assertThat(json.get("totalElements").asLong()).isEqualTo(4);
        // Từng trang một: tổng số không bao giờ đếm món ẩn
        List<Long> walked = new ArrayList<>();
        for (int page = 0; page < 5; page++) {
            JsonNode one = search("/dishes?q=mon%20q&size=1&page=" + page);
            assertThat(one.get("totalElements").asLong()).isEqualTo(4);
            assertThat(one.get("totalPages").asInt()).isEqualTo(4);
            walked.addAll(idsOf(one));
        }
        assertThat(walked).containsExactlyInAnyOrderElementsOf(visible);
    }

    @Test
    void searchingTheExactNameOfAHiddenDishFindsNothing() {
        List<Seeded> seeded = seedDishes();

        for (Seeded dish : seeded) {
            JsonNode json = search("/dishes?q=" + java.net.URLEncoder.encode(dish.name(),
                    java.nio.charset.StandardCharsets.UTF_8));
            if (dish.visible()) {
                assertThat(idsOf(json)).as(dish.name()).containsExactly(dish.id());
            } else {
                assertThat(json.get("content").size()).as(dish.name()).isZero();
                assertThat(json.get("totalElements").asLong()).as(dish.name()).isZero();
            }
        }
    }

    @Test
    void searchShowsOnlyApprovedRestaurantsAndCountsOnlyThem() {
        seedDishes();

        JsonNode json = search("/restaurants?q=quan%20thu");

        assertThat(idsOf(json)).containsExactly(openId, pausedId).doesNotContain(pendingId, rejectedId);
        assertThat(json.get("totalElements").asLong()).isEqualTo(2);
        assertThat(search("/restaurants?q=quan%20thu%2011").get("totalElements").asLong()).as("quán chờ duyệt").isZero();
        assertThat(search("/restaurants?q=quan%20thu%2013").get("totalElements").asLong()).as("quán bị từ chối").isZero();
        assertThat(search("/restaurants?q=quan%20thu%2012").get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void aVisibleDishOfAHiddenRestaurantIsNeverFound() {
        Seeded ofPending = seedDishes().stream()
                .filter(dish -> dish.restaurantId() == pendingId && dish.name().endsWith("APPROVED lẻ")).findFirst()
                .orElseThrow();

        assertThat(search("/dishes?q=" + java.net.URLEncoder.encode(ofPending.name(),
                java.nio.charset.StandardCharsets.UTF_8)).get("totalElements").asLong()).isZero();
        assertThat(search("/dishes?q=mon%20q" + pendingId).get("totalElements").asLong()).isZero();
        assertThat(search("/dishes?q=mon%20q" + rejectedId).get("totalElements").asLong()).isZero();
    }

    // ===== lọc giá: món không công khai trong khoảng không làm quán khớp, không vào danh sách món (Phase 8) =====

    @Test
    void aHiddenDishInsideThePriceRangeNeverMakesARestaurantMatchOrAppearsInTheDishList() {
        List<Seeded> seeded = seedDishes();

        for (Seeded dish : seeded) {
            // Giá của mọi món trong ma trận khác nhau, nên khoảng một giá chỉ khớp đúng món đó
            String range = "minPrice=" + dish.price() + "&maxPrice=" + dish.price();
            JsonNode restaurants = search("/restaurants?" + range);
            JsonNode dishes = search("/dishes?q=mon%20q&" + range);
            if (dish.visible()) {
                assertThat(idsOf(restaurants)).as(dish.name()).containsExactly(dish.restaurantId());
                assertThat(idsOf(dishes)).as(dish.name()).containsExactly(dish.id());
            } else {
                assertThat(restaurants.get("totalElements").asLong()).as(dish.name()).isZero();
                assertThat(dishes.get("totalElements").asLong()).as(dish.name()).isZero();
            }
        }
    }

    @Test
    void theWholePriceRangeShowsOnlyRestaurantsAndDishesThatAreVisible() {
        List<Seeded> seeded = seedDishes();
        long lowest = seeded.stream().mapToLong(Seeded::price).min().orElseThrow();
        long highest = seeded.stream().mapToLong(Seeded::price).max().orElseThrow();
        String range = "minPrice=" + lowest + "&maxPrice=" + highest + "&size=100";

        JsonNode restaurants = search("/restaurants?" + range);
        JsonNode dishes = search("/dishes?q=mon%20q&" + range);

        assertThat(idsOf(restaurants)).containsExactly(openId, pausedId);
        assertThat(restaurants.get("totalElements").asLong()).isEqualTo(2);
        assertThat(idsOf(dishes)).containsExactlyInAnyOrderElementsOf(
                seeded.stream().filter(Seeded::visible).map(Seeded::id).toList());
        assertThat(dishes.get("totalElements").asLong()).isEqualTo(4);
    }
}
