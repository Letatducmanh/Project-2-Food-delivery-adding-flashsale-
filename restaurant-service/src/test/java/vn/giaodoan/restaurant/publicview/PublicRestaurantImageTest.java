package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * FR-012, SC-003 (tính năng 007, contracts/public-image-api.md; mẫu {@code DishImageServingTest}): {@code GET
 * /restaurants/{id}/logo} và {@code /cover} không cần đăng nhập. Chỉ quán {@code APPROVED} (kể cả tạm ngưng nhận đơn) có
 * ảnh đó trả {@code 200}; mọi trường hợp khác (không tồn tại, {@code PENDING}, {@code REJECTED} dù đã đặt ảnh, chưa có
 * ảnh, mã không phải số hoặc quá 64 bit) trả CÙNG một thân {@code 404 RESTAURANT_NOT_FOUND} "Không tìm thấy ảnh quán".
 * Điều kiện kiểm trước {@code If-None-Match}. Không đệm Redis.
 */
class PublicRestaurantImageTest extends MerchantIntegrationTest {

    private static final String CSP = "default-src 'none'; sandbox";
    private static final String NOT_FOUND = "Không tìm thấy ảnh quán";

    @Autowired
    private RestaurantImageStorage storage;

    private long nextOwner = 200;

    /** Năm trạng thái quán của ma trận ({@code NONE}: không tồn tại). */
    enum State {
        NONE, PENDING, REJECTED, APPROVED_OPEN, APPROVED_PAUSED
    }

    static Stream<Arguments> matrix() {
        List<Arguments> cases = new ArrayList<>();
        for (State state : State.values()) {
            for (boolean withImage : new boolean[] { true, false }) {
                for (String slot : List.of("logo", "cover")) {
                    cases.add(Arguments.of(state, withImage, slot));
                }
            }
        }
        return cases.stream();
    }

    private long restaurant(State state, boolean withImage) {
        if (state == State.NONE) {
            return 987_654_321L;
        }
        ApprovalStatus approval = switch (state) {
            case PENDING -> ApprovalStatus.PENDING;
            case REJECTED -> ApprovalStatus.REJECTED;
            default -> ApprovalStatus.APPROVED;
        };
        OperatingStatus operating = state == State.APPROVED_OPEN ? OperatingStatus.OPEN : OperatingStatus.PAUSED;
        var builder = fixtures().restaurant(nextOwner++).approval(approval).operating(operating);
        if (withImage) {
            builder.logoImage(storage).coverImage(storage);
        }
        return builder.create().restaurant().getId();
    }

    private static String url(long id, String slot) {
        return "/restaurants/" + id + "/" + slot;
    }

    private String keyOf(long id, String slot) {
        return (String) restaurantRow(id).get(slot.equals("logo") ? "logo_url" : "cover_image_url");
    }

    private static Set<String> fieldsOf(JsonNode body) {
        return new LinkedHashSet<>(body.propertyNames());
    }

    /** Thân {@code 404} chung: so code, message và tập trường. */
    private void assertHiddenNotFound(Response response) {
        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        JsonNode body = response.json();
        assertThat(body.get("message").asString()).isEqualTo(NOT_FOUND);
        assertThat(fieldsOf(body)).containsExactlyInAnyOrder("code", "message", "timestamp", "traceId");
        assertThat(response.header("ETag")).isNull();
    }

    @ParameterizedTest(name = "{0}, có ảnh {1}, {2}")
    @MethodSource("matrix")
    void onlyAnApprovedRestaurantWithThatImageIsServed(State state, boolean withImage, String slot) {
        long id = restaurant(state, withImage);

        Response response = get(url(id, slot), Identity.anonymous());

        boolean visible = withImage && (state == State.APPROVED_OPEN || state == State.APPROVED_PAUSED);
        if (visible) {
            assertThat(response.status()).as(response.text()).isEqualTo(200);
            assertThat(response.body()).isEqualTo(TestFiles.jpeg());
            assertThat(response.header("ETag")).isEqualTo("\"" + keyOf(id, slot) + "\"");
        } else {
            assertHiddenNotFound(response);
            if (state != State.NONE && withImage) {
                assertThat(response.text()).doesNotContain(keyOf(id, slot).substring(0, 36));
            }
        }
    }

    @Test
    void everyHiddenCaseHasTheSameBodyApartFromTimestampAndTraceId() {
        List<Response> hidden = List.of(
                get(url(restaurant(State.NONE, false), "logo"), Identity.anonymous()),
                get(url(restaurant(State.PENDING, true), "logo"), Identity.anonymous()),
                get(url(restaurant(State.REJECTED, true), "logo"), Identity.anonymous()),
                get(url(restaurant(State.APPROVED_OPEN, false), "logo"), Identity.anonymous()),
                get(url(restaurant(State.APPROVED_OPEN, false), "cover"), Identity.anonymous()),
                get("/restaurants/abc/logo", Identity.anonymous()));
        for (Response response : hidden) {
            assertHiddenNotFound(response);
            assertThat(response.header("Content-Type")).isEqualTo(hidden.get(0).header("Content-Type"));
        }
    }

    @ParameterizedTest(name = "mã \"{0}\": 404 chung")
    @ValueSource(strings = { "abc", "1a", "-1", "99999999999999999999", "9223372036854775808" })
    void aNonNumericOrOverflowingIdIsTheSame404(String rawId) {
        assertHiddenNotFound(get("/restaurants/" + rawId + "/logo", Identity.anonymous()));
        assertHiddenNotFound(get("/restaurants/" + rawId + "/cover", Identity.anonymous()));
    }

    @Test
    void leadingZerosReadAsTheSameId() {
        long id = restaurant(State.APPROVED_OPEN, true);

        Response response = get("/restaurants/00" + id + "/logo", Identity.anonymous());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("ETag")).isEqualTo("\"" + keyOf(id, "logo") + "\"");
    }

    @Test
    void aHiddenRestaurantNeverGets304EvenWithAMatchingEtag() {
        long id = restaurant(State.REJECTED, true);
        String etag = "\"" + keyOf(id, "logo") + "\"";

        assertHiddenNotFound(getWith(url(id, "logo"), Identity.anonymous(), "If-None-Match", etag));
        assertHiddenNotFound(getWith(url(id, "cover"), Identity.anonymous(), "If-None-Match", "*"));
    }

    @Test
    void theSuccessHeadersFollowTheContract() {
        long id = restaurant(State.APPROVED_PAUSED, true);

        Response response = get(url(id, "cover"), Identity.anonymous());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Type")).isEqualTo("image/jpeg");
        assertThat(response.header("Cache-Control")).isEqualTo("public, max-age=60");
        assertThat(response.header("ETag")).isEqualTo("\"" + keyOf(id, "cover") + "\"");
        assertThat(response.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.header("Content-Security-Policy")).isEqualTo(CSP);
        assertThat(response.header("Content-Disposition")).isEqualTo("inline");
        assertThat(response.header("Content-Length")).isEqualTo(Long.toString(TestFiles.jpeg().length));
    }

    @Test
    void aMatchingIfNoneMatchIs304WithEtagAndCacheControl() {
        long id = restaurant(State.APPROVED_OPEN, true);
        String etag = "\"" + keyOf(id, "logo") + "\"";

        Response response = getWith(url(id, "logo"), Identity.anonymous(), "If-None-Match", "\"khac\", " + etag);

        assertThat(response.status()).isEqualTo(304);
        assertThat(response.body()).isEmpty();
        assertThat(response.header("ETag")).isEqualTo(etag);
        assertThat(response.header("Cache-Control")).isEqualTo("public, max-age=60");
    }

    @Test
    void headIsLikeGetWithoutBody() {
        long id = restaurant(State.APPROVED_OPEN, true);

        Response response = call("HEAD", url(id, "logo"), Identity.anonymous());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEmpty();
        assertThat(response.header("ETag")).isEqualTo("\"" + keyOf(id, "logo") + "\"");
        assertThat(call("HEAD", url(restaurant(State.PENDING, true), "logo"), Identity.anonymous()).status())
                .isEqualTo(404);
    }

    @ParameterizedTest(name = "{0}: 405")
    @ValueSource(strings = { "POST", "PUT", "DELETE", "PATCH" })
    void otherMethodsAre405(String method) {
        long id = restaurant(State.APPROVED_OPEN, true);
        String logo = keyOf(id, "logo");

        assertError(call(method, url(id, "logo"), Identity.anonymous()), 405, "METHOD_NOT_ALLOWED");
        assertError(call(method, url(id, "cover"), Identity.anonymous()), 405, "METHOD_NOT_ALLOWED");
        assertThat(keyOf(id, "logo")).isEqualTo(logo);
    }

    @Test
    void aMissingFileIs500ImageFileMissing() throws Exception {
        long id = restaurant(State.APPROVED_OPEN, true);
        String key = keyOf(id, "cover");
        Files.delete(dishImagesDir().resolve("restaurants").resolve(key));

        Response response = get(url(id, "cover"), Identity.anonymous());

        assertError(response, 500, "IMAGE_FILE_MISSING");
        assertThat(response.json().get("message").asString()).isEqualTo("Không đọc được ảnh quán");
        assertThat(response.text()).doesNotContain(key.substring(0, 36));
    }

    @Test
    void aReplacedImageIsServedImmediatelyAndADeletedOneIs404() {
        long id = fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).logoImage(storage).create()
                .restaurant().getId();
        String oldEtag = get(url(id, "logo"), Identity.anonymous()).header("ETag");

        Response put = putMultipart(ME + "/logo", owner(), new Multipart().field("version",
                Long.toString(versionSeenBy(owner()))).file("image", "moi.png", "image/png", TestFiles.png()));
        assertThat(put.status()).as(put.text()).isEqualTo(200);
        Response replaced = get(url(id, "logo"), Identity.anonymous());
        assertThat(replaced.status()).isEqualTo(200);
        assertThat(replaced.header("ETag")).isNotEqualTo(oldEtag).isEqualTo("\"" + keyOf(id, "logo") + "\"");
        assertThat(replaced.header("Content-Type")).isEqualTo("image/png");
        assertThat(replaced.body()).isEqualTo(TestFiles.png());

        Response deleted = delete(ME + "/logo?version=" + versionSeenBy(owner()), owner());
        assertThat(deleted.status()).as(deleted.text()).isEqualTo(200);
        assertHiddenNotFound(get(url(id, "logo"), Identity.anonymous()));
    }

    @Test
    void aRejectedRestaurantWithAnImageShowsItOnceApproved() {
        long id = fixtures().restaurant(OWNER).approval(ApprovalStatus.REJECTED).license(
                vn.giaodoan.restaurant.document.DocumentStatus.APPROVED).safetyCertificate(
                        vn.giaodoan.restaurant.document.DocumentStatus.APPROVED)
                .logoImage(storage).create().restaurant().getId();
        assertHiddenNotFound(get(url(id, "logo"), Identity.anonymous()));

        Response resubmitted = resubmit(owner(), versionSeenBy(owner()));
        assertThat(resubmitted.status()).as(resubmitted.text()).isEqualTo(200);
        assertHiddenNotFound(get(url(id, "logo"), Identity.anonymous()));
        Response approved = approveRestaurant(id, admin());
        assertThat(approved.status()).as(approved.text()).isEqualTo(200);

        Response response = get(url(id, "logo"), Identity.anonymous());
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(TestFiles.jpeg());
    }

    @Test
    void theImageRoutesDoNotTouchRedis() {
        long id = restaurant(State.APPROVED_OPEN, true);

        assertThat(get(url(id, "logo"), Identity.anonymous()).status()).isEqualTo(200);
        assertThat(get(url(id, "cover"), Identity.anonymous()).status()).isEqualTo(200);
        assertHiddenNotFound(get(url(restaurant(State.PENDING, true), "logo"), Identity.anonymous()));

        assertThat(RedisTestSupport.keys("*")).as("không khóa đệm nào").isEmpty();
    }

    @Test
    void theStoredFileIsWhatIsServed() throws Exception {
        long id = restaurant(State.APPROVED_OPEN, true);
        Path file = dishImagesDir().resolve("restaurants").resolve(keyOf(id, "cover"));

        assertThat(get(url(id, "cover"), Identity.anonymous()).body()).isEqualTo(Files.readAllBytes(file));
    }
}
