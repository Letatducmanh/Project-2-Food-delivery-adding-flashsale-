package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US2, ba đường ảnh (contracts/dish-image.md; FR-037, FR-037a, SC-004): đường công khai
 * ({@code GET /dishes/{id}/image}, không danh tính) chỉ phát ảnh của món {@code APPROVED} chưa xóa mềm, mọi trường hợp
 * khác cho CÙNG một {@code 404} và không bao giờ {@code 304}; đường Admin phát mọi trạng thái chưa xóa; đường chủ quán
 * (US1) được kiểm lại ở trường hợp tệp mất.
 */
class DishImageServingTest extends MenuIntegrationTest {

    private static final String CSP = "default-src 'none'; sandbox";

    private static String publicUrl(Object dishId) {
        return "/dishes/" + dishId + "/image";
    }

    private static String adminImageUrl(Object dishId) {
        return ADMIN_DISHES + "/" + dishId + "/image";
    }

    private static String etag(Dish dish) {
        return "\"" + dish.getImageKey() + "\"";
    }

    private long restaurantId() {
        return approvedRestaurantOf(OWNER).getId();
    }

    private Dish approvedDish() {
        return dishes().dish(restaurantId()).status(DishStatus.APPROVED).create();
    }

    private Response anonymousGet(String url) {
        return get(url, Identity.anonymous());
    }

    /** Thân lỗi bỏ {@code timestamp} và {@code traceId}, để so các trường hợp 404 với nhau. */
    private static String comparableBody(Response response) {
        JsonNode body = response.json();
        return body.get("code").asString() + "|" + body.get("message").asString() + "|" + body.has("errors");
    }

    // ----- đường công khai: thành công -----

    @Test
    void anApprovedDishImageIsPublicWithTheSafeHeadersAndAShortPublicCache() {
        Dish dish = approvedDish();

        Response response = anonymousGet(publicUrl(dish.getId()));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(TestFiles.png());
        assertThat(response.header("Content-Type")).isEqualTo("image/png");
        assertThat(response.header("Cache-Control")).isEqualTo("public, max-age=60");
        assertThat(response.header("ETag")).isEqualTo(etag(dish));
        assertThat(response.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.header("Content-Security-Policy")).isEqualTo(CSP);
        assertThat(response.header("Content-Disposition")).isEqualTo("inline");
    }

    @Test
    void aJpegIsServedAsImageJpegPublicly() {
        Dish dish = dishes().dish(restaurantId()).status(DishStatus.APPROVED).jpeg().create();

        Response response = anonymousGet(publicUrl(dish.getId()));

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Type")).isEqualTo("image/jpeg");
        assertThat(response.body()).isEqualTo(TestFiles.jpeg());
    }

    @Test
    void theSoldOutFlagAndTheRestaurantPauseDoNotHideTheImageOfAnApprovedDish() {
        // approvedRestaurantOf là PAUSED; chỉ trạng thái duyệt và xóa mềm quyết định
        Dish dish = dishes().dish(restaurantId()).status(DishStatus.APPROVED).available(false).create();

        assertThat(anonymousGet(publicUrl(dish.getId())).status()).isEqualTo(200);
    }

    @Test
    void aMatchingIfNoneMatchOnAnApprovedDishIs304WithoutABody() {
        Dish dish = approvedDish();

        Response response = getWith(publicUrl(dish.getId()), Identity.anonymous(), "If-None-Match", etag(dish));

        assertThat(response.status()).isEqualTo(304);
        assertThat(response.body()).isEmpty();
        assertThat(response.header("ETag")).isEqualTo(etag(dish));
        assertThat(response.header("Cache-Control")).isEqualTo("public, max-age=60");
    }

    @Test
    void headIsAllowedOnThePublicRoute() {
        Dish dish = approvedDish();

        Response response = call("HEAD", publicUrl(dish.getId()), Identity.anonymous());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEmpty();
    }

    @Test
    void extraIdentityHeadersDoNotChangeThePublicRoute() {
        Dish dish = approvedDish();

        for (Identity who : List.of(owner(), admin(), Identity.customer(9), new Identity(7L, "NONSENSE"))) {
            Response response = get(publicUrl(dish.getId()), who);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.header("Cache-Control")).isEqualTo("public, max-age=60");
        }
    }

    // ----- đường công khai: mọi trường hợp khác là cùng một 404 -----

    @Test
    void everyDishThatIsNotApprovedAndUndeletedGivesTheSame404EvenToItsOwnerOrAnAdmin() {
        long rid = restaurantId();
        List<Dish> hidden = List.of(
                dishes().dish(rid).status(DishStatus.PENDING).create(),
                dishes().dish(rid).status(DishStatus.REJECTED).create(),
                dishes().dish(rid).status(DishStatus.REMOVED).create(),
                dishes().dish(rid).status(DishStatus.APPROVED).deleted(Instant.now()).create(),
                dishes().dish(rid).status(DishStatus.PENDING).deleted(Instant.now()).create());
        Response missing = anonymousGet(publicUrl(987_654_321L));
        assertError(missing, 404, "DISH_NOT_FOUND");

        for (Dish dish : hidden) {
            for (Identity who : List.of(Identity.anonymous(), owner(), admin())) {
                Response response = get(publicUrl(dish.getId()), who);

                assertError(response, 404, "DISH_NOT_FOUND");
                assertThat(comparableBody(response)).isEqualTo(comparableBody(missing));
                assertThat(response.header("ETag")).isNull();
            }
        }
    }

    @ParameterizedTest(name = "mã món \"{0}\" cho cùng 404")
    @ValueSource(strings = { "abc", "0", "-1", "1.5", "99999999999999999999" })
    void aDishIdThatIsNotAPositive64BitIntegerIsTheSame404(String id) {
        Response missing = anonymousGet(publicUrl(987_654_321L));

        Response response = anonymousGet(publicUrl(id));

        assertError(response, 404, "DISH_NOT_FOUND");
        assertThat(comparableBody(response)).isEqualTo(comparableBody(missing));
    }

    @ParameterizedTest(name = "món {0} không bao giờ 304")
    @EnumSource(value = DishStatus.class, names = { "PENDING", "REJECTED", "REMOVED" })
    void aHiddenDishIsNeverNotModifiedEvenWithItsRealEtagOrAStar(DishStatus status) {
        Dish dish = dishes().dish(restaurantId()).status(status).create();

        assertError(getWith(publicUrl(dish.getId()), Identity.anonymous(), "If-None-Match", etag(dish)), 404,
                "DISH_NOT_FOUND");
        assertError(getWith(publicUrl(dish.getId()), Identity.anonymous(), "If-None-Match", "*"), 404,
                "DISH_NOT_FOUND");
    }

    @Test
    void aMissingDishWithAStarIfNoneMatchIs404() {
        assertError(getWith(publicUrl(987_654_321L), Identity.anonymous(), "If-None-Match", "*"), 404,
                "DISH_NOT_FOUND");
    }

    @Test
    void aDishThatBecomesRemovedStopsBeingServedAndNeverAnswers304() {
        Dish dish = approvedDish();
        assertThat(anonymousGet(publicUrl(dish.getId())).status()).isEqualTo(200);

        jdbc.update("UPDATE dishes SET approval_status = 'REMOVED', review_note = 'Vi phạm' WHERE id = ?",
                dish.getId());

        assertError(anonymousGet(publicUrl(dish.getId())), 404, "DISH_NOT_FOUND");
        assertError(getWith(publicUrl(dish.getId()), Identity.anonymous(), "If-None-Match", etag(dish)), 404,
                "DISH_NOT_FOUND");
    }

    @Test
    void aDishThatIsSoftDeletedStopsBeingServedAndNeverAnswers304() {
        Dish dish = approvedDish();
        assertThat(anonymousGet(publicUrl(dish.getId())).status()).isEqualTo(200);

        jdbc.update("UPDATE dishes SET deleted_at = now() WHERE id = ?", dish.getId());

        assertError(anonymousGet(publicUrl(dish.getId())), 404, "DISH_NOT_FOUND");
        assertError(getWith(publicUrl(dish.getId()), Identity.anonymous(), "If-None-Match", etag(dish)), 404,
                "DISH_NOT_FOUND");
    }

    @Test
    void thePublicImageAppearsRightAfterTheAdminApproves() {
        Dish dish = dishes().dish(restaurantId()).status(DishStatus.PENDING).create();
        assertError(anonymousGet(publicUrl(dish.getId())), 404, "DISH_NOT_FOUND");

        assertThat(approveDish(dish.getId(), admin()).status()).isEqualTo(200);

        Response response = anonymousGet(publicUrl(dish.getId()));
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(TestFiles.png());
    }

    @Test
    void aRejectedDishStaysHiddenPublicly() {
        Dish dish = dishes().dish(restaurantId()).status(DishStatus.PENDING).create();

        assertThat(rejectDish(dish.getId(), "Không đạt", admin()).status()).isEqualTo(200);

        assertError(anonymousGet(publicUrl(dish.getId())), 404, "DISH_NOT_FOUND");
    }

    @ParameterizedTest(name = "{0} tới đường công khai là 405")
    @ValueSource(strings = { "POST", "PUT", "DELETE" })
    void methodsOtherThanGetAndHeadAre405(String method) {
        Dish dish = approvedDish();

        assertError(call(method, publicUrl(dish.getId()), Identity.anonymous()), 405, "METHOD_NOT_ALLOWED");
        assertError(call(method, publicUrl(dish.getId()), admin()), 405, "METHOD_NOT_ALLOWED");
        assertThat(dishRow(dish.getId()).get("deleted_at")).isNull();
    }

    // ----- đường Admin -----

    @ParameterizedTest(name = "Admin xem ảnh món {0}")
    @EnumSource(DishStatus.class)
    void theAdminSeesTheImageOfADishInEveryStatus(DishStatus status) {
        Dish dish = dishes().dish(restaurantId()).status(status).create();

        Response response = get(adminImageUrl(dish.getId()), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(TestFiles.png());
        assertThat(response.header("Content-Type")).isEqualTo("image/png");
        assertThat(response.header("Cache-Control")).isEqualTo("private, no-cache");
        assertThat(response.header("ETag")).isEqualTo(etag(dish));
        assertThat(response.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.header("Content-Security-Policy")).isEqualTo(CSP);
        assertThat(response.header("Content-Disposition")).isEqualTo("inline");
    }

    @Test
    void theAdminRouteAnswers304OnAMatchingEtag() {
        Dish dish = approvedDish();

        Response response = getWith(adminImageUrl(dish.getId()), admin(), "If-None-Match", etag(dish));

        assertThat(response.status()).isEqualTo(304);
        assertThat(response.body()).isEmpty();
    }

    @Test
    void aSoftDeletedOrUnknownDishIs404OnTheAdminRouteNever304() {
        Dish deleted = dishes().dish(restaurantId()).status(DishStatus.APPROVED).deleted(Instant.now()).create();

        assertError(get(adminImageUrl(deleted.getId()), admin()), 404, "DISH_NOT_FOUND");
        assertError(getWith(adminImageUrl(deleted.getId()), admin(), "If-None-Match", etag(deleted)), 404,
                "DISH_NOT_FOUND");
        assertError(get(adminImageUrl(987_654_321L), admin()), 404, "DISH_NOT_FOUND");
        assertError(get(adminImageUrl("abc"), admin()), 404, "DISH_NOT_FOUND");
    }

    @Test
    void theOwnerCannotUseTheAdminImageRoute() {
        Dish dish = approvedDish();

        assertError(get(adminImageUrl(dish.getId()), owner()), 403, "FORBIDDEN");
        assertError(get(adminImageUrl(dish.getId()), Identity.anonymous()), 401, "UNAUTHENTICATED");
    }

    // ----- tệp mất khỏi kho ở cả ba đường -----

    @Test
    void aMissingFileIs500ImageFileMissingOnAllThreeRoutesWithoutLeakingThePathOrTheKey() {
        long rid = restaurantId();
        Dish dish = dishes().dish(rid).status(DishStatus.APPROVED).withoutImageFile().create();
        Map<String, Object> before = dishRow(dish.getId());

        List<Response> responses = List.of(
                anonymousGet(publicUrl(dish.getId())),
                get(dishUrl(dish.getId()) + "/image", owner()),
                get(adminImageUrl(dish.getId()), admin()));

        for (Response response : responses) {
            assertError(response, 500, "IMAGE_FILE_MISSING");
            assertThat(response.text()).doesNotContain(dish.getImageKey()).doesNotContain(dishImagesDir().toString())
                    .doesNotContain("Exception");
        }
        assertThat(dishRow(dish.getId())).isEqualTo(before);
    }
}
