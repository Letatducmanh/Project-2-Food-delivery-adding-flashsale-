package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US1, đường 14 ({@code GET /restaurants/me/dishes/{dishId}/image}; contracts/dish-image.md mục 1, 2, 3, 6; scenario 9):
 * chủ quán xem ảnh món của mình ở mọi trạng thái chưa xóa. Phản hồi là byte ảnh với các header an toàn
 * ({@code nosniff}, CSP {@code sandbox}, {@code inline}), {@code Cache-Control: private, no-cache} và {@code ETag} là khóa
 * tệp; điều kiện được kiểm TRƯỚC khi so {@code ETag} (món không còn đủ điều kiện thì {@code 404}, không bao giờ {@code 304}).
 */
class OwnerDishImageTest extends MenuIntegrationTest {

    private static final String CSP = "default-src 'none'; sandbox";

    private String imageUrl(Dish dish) {
        return dishUrl(dish.getId()) + "/image";
    }

    private static String etag(Dish dish) {
        return "\"" + dish.getImageKey() + "\"";
    }

    private long restaurantId() {
        return approvedRestaurantOf(OWNER).getId();
    }

    @ParameterizedTest(name = "ảnh món {0} xem được")
    @EnumSource(DishStatus.class)
    void theOwnerSeesTheImageOfADishInEveryStatus(DishStatus status) throws Exception {
        long rid = restaurantId();
        Dish dish = dishes().dish(rid).status(status).create();

        Response response = get(imageUrl(dish), owner());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).isEqualTo("image/png");
        assertThat(response.body()).isEqualTo(TestFiles.png());
        assertThat(response.body()).isEqualTo(Files.readAllBytes(dishImagesDir().resolve(dish.getImageKey())));
    }

    @Test
    void theResponseCarriesTheSafeHeadersTheEtagAndAPrivateCache() {
        Dish dish = dishes().dish(restaurantId()).create();

        Response response = get(imageUrl(dish), owner());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Disposition")).isEqualTo("inline");
        assertThat(response.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.header("Content-Security-Policy")).isEqualTo(CSP);
        assertThat(response.header("Cache-Control")).isEqualTo("private, no-cache");
        assertThat(response.header("ETag")).isEqualTo(etag(dish));
    }

    @Test
    void aJpegDishIsServedAsImageJpeg() {
        Dish dish = dishes().dish(restaurantId()).jpeg().create();

        Response response = get(imageUrl(dish), owner());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Type")).isEqualTo("image/jpeg");
        assertThat(response.body()).isEqualTo(TestFiles.jpeg());
        assertThat(response.header("ETag")).isEqualTo(etag(dish));
    }

    @Test
    void aMatchingIfNoneMatchIs304WithoutABody() {
        Dish dish = dishes().dish(restaurantId()).create();

        Response response = getWith(imageUrl(dish), owner(), "If-None-Match", etag(dish));

        assertThat(response.status()).isEqualTo(304);
        assertThat(response.body()).isEmpty();
        assertThat(response.header("ETag")).isEqualTo(etag(dish));
    }

    @Test
    void aMatchingEtagInsideAListAndAWeakEtagAreAlsoNotModified() {
        Dish dish = dishes().dish(restaurantId()).create();

        assertThat(getWith(imageUrl(dish), owner(), "If-None-Match", "\"khac.png\", " + etag(dish)).status())
                .isEqualTo(304);
        assertThat(getWith(imageUrl(dish), owner(), "If-None-Match", "W/" + etag(dish)).status()).isEqualTo(304);
        assertThat(getWith(imageUrl(dish), owner(), "If-None-Match", "*").status()).isEqualTo(304);
    }

    @Test
    void aDifferentEtagGetsTheFullImage() {
        Dish dish = dishes().dish(restaurantId()).create();

        Response response = getWith(imageUrl(dish), owner(), "If-None-Match", "\"khong-phai-khoa-nay.png\"");

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(TestFiles.png());
    }

    @Test
    void anotherOwnersDishIs404EvenWithAMatchingEtag() {
        restaurantId();
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        Dish foreign = dishes().dish(other).create();

        assertError(get(imageUrl(foreign), owner()), 404, "DISH_NOT_FOUND");
        assertError(getWith(imageUrl(foreign), owner(), "If-None-Match", etag(foreign)), 404, "DISH_NOT_FOUND");
    }

    @Test
    void aSoftDeletedDishIs404NeverNotModified() {
        Dish deleted = dishes().dish(restaurantId()).deleted(Instant.now()).create();

        assertError(get(imageUrl(deleted), owner()), 404, "DISH_NOT_FOUND");
        assertError(getWith(imageUrl(deleted), owner(), "If-None-Match", etag(deleted)), 404, "DISH_NOT_FOUND");
    }

    @Test
    void noIdentityIs401() {
        Dish dish = dishes().dish(restaurantId()).create();

        assertError(get(imageUrl(dish), Identity.anonymous()), 401, "UNAUTHENTICATED");
    }

    @Test
    void anAdminOrACustomerCannotUseTheMerchantRoute() {
        Dish dish = dishes().dish(restaurantId()).create();

        assertError(get(imageUrl(dish), admin()), 403, "FORBIDDEN");
        assertError(get(imageUrl(dish), Identity.customer(OWNER)), 403, "FORBIDDEN");
    }

    @Test
    void aMissingFileIs500ImageFileMissingWithoutAPathOrAKeyAndTheDishIsUnchanged() {
        long rid = restaurantId();
        Dish dish = dishes().dish(rid).status(DishStatus.APPROVED).withoutImageFile().create();
        Map<String, Object> before = dishRow(dish.getId());

        Response response = get(imageUrl(dish), owner());

        assertError(response, 500, "IMAGE_FILE_MISSING");
        assertThat(response.text()).doesNotContain(dish.getImageKey()).doesNotContain(dishImagesDir().toString())
                .doesNotContain("Exception");
        assertThat(dishRow(dish.getId())).isEqualTo(before);
        assertThat(response.json().get("message").asString()).isEqualTo("Không đọc được ảnh món");
    }

    @ParameterizedTest(name = "{0} tới đường ảnh là 405")
    @ValueSource(strings = { "POST", "DELETE" })
    void methodsOtherThanGetAndHeadAre405(String method) {
        Dish dish = dishes().dish(restaurantId()).create();

        Response response = call(method, imageUrl(dish), owner());

        assertError(response, 405, "METHOD_NOT_ALLOWED");
    }

    @Test
    void headIsAllowedAndCarriesTheHeadersWithoutABody() {
        Dish dish = dishes().dish(restaurantId()).create();

        Response response = call("HEAD", imageUrl(dish), owner());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEmpty();
        assertThat(response.header("Content-Type")).isEqualTo("image/png");
        assertThat(response.header("ETag")).isEqualTo(etag(dish));
    }

    @ParameterizedTest(name = "quán {0} bị chặn ở đường ảnh")
    @EnumSource(value = ApprovalStatus.class, names = { "PENDING", "REJECTED" })
    void anUnapprovedRestaurantIs409(ApprovalStatus status) {
        restaurantOf(OWNER, status);

        assertError(get(dishUrl(1) + "/image", owner()), 409, "RESTAURANT_STATE_INVALID");
    }

    @Test
    void thePausedRestaurantStillSeesItsImages() {
        // approvedRestaurantOf đặt PAUSED (mặc định sau khi duyệt)
        Dish dish = dishes().dish(restaurantId()).create();

        assertThat(get(imageUrl(dish), owner()).status()).isEqualTo(200);
    }
}
