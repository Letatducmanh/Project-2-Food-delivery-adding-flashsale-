package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishRepository;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.MenuCategoryRepository;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.DishFixtures;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Đường đọc công khai không đọc danh tính (tính năng 006, FR-005): header {@code X-User-Id}, {@code X-User-Roles} bất
 * kỳ, kể cả sai định dạng, không đổi phản hồi; đường của chủ quán giữ nguyên quy tắc của 004.
 */
class PublicAnonymousIdentityTest extends RestaurantIntegrationTest {

    private static final long OWNER = 42;

    @Autowired
    private DishRepository dishRepository;

    @Autowired
    private MenuCategoryRepository categoryRepository;

    private DishFixtures dishes() {
        return new DishFixtures(dishRepository, categoryRepository, dishImagesDir());
    }

    @BeforeEach
    void restaurants() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN).create();
        fixtures().restaurant(43).approval(ApprovalStatus.PENDING).create();
    }

    @ParameterizedTest(name = "X-User-Id={0}, X-User-Roles={1}")
    @CsvSource({
            "42, MERCHANT",
            "43, MERCHANT",
            "1, ADMIN",
            "abc, MERCHANT",
            "-1, ADMIN",
            "99999999999999999999, CUSTOMER",
            "42, 'garbage,,;'",
            "'', ''",
    })
    void anyIdentityHeadersLeaveTheListUnchanged(String userId, String roles) {
        String anonymous = get("/restaurants", Identity.anonymous()).text();

        Response response = getWith("/restaurants", Identity.anonymous(), "X-User-Id", userId, "X-User-Roles", roles);

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.text()).isEqualTo(anonymous);
    }

    @Test
    void onlyOneOfTheTwoHeadersAlsoLeavesTheListUnchanged() {
        String anonymous = get("/restaurants", Identity.anonymous()).text();

        assertThat(getWith("/restaurants", Identity.anonymous(), "X-User-Id", "abc").text()).isEqualTo(anonymous);
        assertThat(getWith("/restaurants", Identity.anonymous(), "X-User-Roles", "ADMIN").text()).isEqualTo(anonymous);
    }

    @ParameterizedTest(name = "chi tiết và thực đơn: X-User-Id={0}, X-User-Roles={1}")
    @CsvSource({
            "42, MERCHANT",
            "43, MERCHANT",
            "1, ADMIN",
            "abc, MERCHANT",
            "-1, ADMIN",
            "99999999999999999999, CUSTOMER",
            "42, 'garbage,,;'",
            "'', ''",
    })
    void anyIdentityHeadersLeaveTheDetailAndMenuUnchanged(String userId, String roles) {
        long approvedId = restaurantIdOf(OWNER);
        long pendingId = restaurantIdOf(43);
        for (String path : List.of("/restaurants/" + approvedId, "/restaurants/" + approvedId + "/menu",
                "/restaurants/" + pendingId, "/restaurants/" + pendingId + "/menu")) {
            Response anonymous = get(path, Identity.anonymous());
            // Xóa đệm để lượt có header cũng đọc database, không chỉ trả lại bản đã lưu
            RedisTestSupport.flushAll();

            Response response = getWith(path, Identity.anonymous(), "X-User-Id", userId, "X-User-Roles", roles);

            assertThat(response.status()).as(path).isEqualTo(anonymous.status());
            if (response.status() == 200) {
                assertThat(response.text()).as(path).isEqualTo(anonymous.text());
            } else {
                assertThat(response.json().get("code")).as(path).isEqualTo(anonymous.json().get("code"));
                assertThat(response.json().get("message")).as(path).isEqualTo(anonymous.json().get("message"));
            }
        }
    }

    private long restaurantIdOf(long ownerId) {
        return jdbc.queryForObject("SELECT id FROM restaurants WHERE owner_id = ?", Long.class, ownerId);
    }

    @ParameterizedTest(name = "tìm món: X-User-Id={0}, X-User-Roles={1}")
    @CsvSource({
            "42, MERCHANT",
            "43, MERCHANT",
            "1, ADMIN",
            "abc, MERCHANT",
            "-1, ADMIN",
            "99999999999999999999, CUSTOMER",
            "42, 'garbage,,;'",
            "'', ''",
    })
    void anyIdentityHeadersLeaveTheDishSearchUnchanged(String userId, String roles) {
        long approvedId = restaurantIdOf(OWNER);
        Dish dish = dishes().dish(approvedId).name("Phở bò")
                .status(DishStatus.APPROVED).create();
        String anonymous = get("/dishes?q=pho", Identity.anonymous()).text();
        assertThat(anonymous).contains("\"id\":" + dish.getId());

        Response response = getWith("/dishes?q=pho", Identity.anonymous(), "X-User-Id", userId, "X-User-Roles", roles);

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.text()).isEqualTo(anonymous);
        Response searchRestaurants = getWith("/restaurants?q=quan", Identity.anonymous(), "X-User-Id", userId,
                "X-User-Roles", roles);
        assertThat(searchRestaurants.text()).isEqualTo(get("/restaurants?q=quan", Identity.anonymous()).text());
    }

    @Test
    void onlyOneOfTheTwoHeadersAlsoLeavesTheDishSearchUnchanged() {
        dishes().dish(restaurantIdOf(OWNER)).name("Phở bò").status(DishStatus.APPROVED)
                .create();
        String anonymous = get("/dishes?q=pho", Identity.anonymous()).text();

        assertThat(getWith("/dishes?q=pho", Identity.anonymous(), "X-User-Id", "abc").text()).isEqualTo(anonymous);
        assertThat(getWith("/dishes?q=pho", Identity.anonymous(), "X-User-Roles", "ADMIN").text()).isEqualTo(anonymous);
    }

    @Test
    void theMenuOfMeNeedsAValidUserId() {
        for (Response response : List.of(get("/restaurants/me/menu", Identity.anonymous()),
                getWith("/restaurants/me/menu", Identity.anonymous(), "X-User-Roles", "MERCHANT"),
                getWith("/restaurants/me/menu", Identity.anonymous(), "X-User-Id", "abc", "X-User-Roles",
                        "MERCHANT"))) {
            assertThat(response.status()).isEqualTo(401);
            assertThat(response.json().get("code").asString()).isEqualTo("UNAUTHENTICATED");
        }
    }

    @Test
    void theMenuOfMeNeedsTheMerchantRole() {
        for (Response response : List.of(
                getWith("/restaurants/me/menu", Identity.anonymous(), "X-User-Id", "42"),
                get("/restaurants/me/menu", Identity.customer(OWNER)),
                get("/restaurants/me/menu", Identity.admin(1)))) {
            assertThat(response.status()).isEqualTo(403);
            assertThat(response.json().get("code").asString()).isEqualTo("FORBIDDEN");
        }
    }

    @Test
    void theMenuOfMeIsNotARestaurantEvenForTheMerchant() {
        Response response = get("/restaurants/me/menu", Identity.merchant(OWNER));

        assertThat(response.status()).isEqualTo(404);
        assertThat(response.json().get("code").asString()).isEqualTo("RESTAURANT_NOT_FOUND");
    }

    @Test
    void theOwnRestaurantPathStillRequiresAMerchant() {
        assertThat(get("/restaurants/me", Identity.anonymous()).status()).isEqualTo(401);
        assertThat(get("/restaurants/me", Identity.customer(OWNER)).status()).isEqualTo(403);
        assertThat(get("/restaurants/me", Identity.admin(1)).status()).isEqualTo(403);
        assertThat(get("/restaurants/me", Identity.merchant(OWNER)).status()).isEqualTo(200);
    }
}
