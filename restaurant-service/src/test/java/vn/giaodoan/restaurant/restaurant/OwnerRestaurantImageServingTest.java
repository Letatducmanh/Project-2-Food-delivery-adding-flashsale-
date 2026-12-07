package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * FR-009, Story 1 kịch bản 11 (tính năng 007, contracts/merchant-media-api.md mục 4; mẫu {@code OwnerDishImageTest}):
 * {@code GET /restaurants/me/logo} và {@code /cover} trả ảnh của chính chủ quán ở MỌI trạng thái hồ sơ, tiêu đề an toàn
 * ({@code inline}, {@code nosniff}, CSP {@code sandbox}), {@code Cache-Control: private, no-cache}, {@code ETag} là khóa
 * tệp, {@code Content-Length} đúng; {@code 304} khi khớp; {@code HEAD} không thân. Chưa có quán, chưa có ảnh: {@code 404}
 * cùng code {@code RESTAURANT_NOT_FOUND}; tệp mất: {@code 500 IMAGE_FILE_MISSING}, log có mã quán, không có khóa.
 */
class OwnerRestaurantImageServingTest extends MerchantIntegrationTest {

    private static final String CSP = "default-src 'none'; sandbox";

    @Autowired
    private RestaurantImageStorage storage;

    private ListAppender<ILoggingEvent> logs;
    private Logger rootLogger;

    @BeforeEach
    void captureLogs() {
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        logs = new ListAppender<>();
        logs.start();
        rootLogger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        rootLogger.detachAppender(logs);
    }

    private static String column(String slot) {
        return slot.equals("logo") ? "logo_url" : "cover_image_url";
    }

    private Path fileOf(String key) {
        return dishImagesDir().resolve("restaurants").resolve(key);
    }

    private long withBothImages(ApprovalStatus approval) {
        return fixtures().restaurant(OWNER).approval(approval).logoImage(storage).coverImage(storage).create()
                .restaurant().getId();
    }

    private String keyOf(long id, String slot) {
        return (String) restaurantRow(id).get(column(slot));
    }

    @ParameterizedTest(name = "hồ sơ {0}: chủ quán xem được logo và ảnh bìa")
    @EnumSource(ApprovalStatus.class)
    void theOwnerSeesBothImagesInEveryStatus(ApprovalStatus approval) throws Exception {
        long id = withBothImages(approval);

        for (String slot : new String[] { "logo", "cover" }) {
            String key = keyOf(id, slot);
            Response response = get(ME + "/" + slot, owner());

            assertThat(response.status()).as(response.text()).isEqualTo(200);
            assertThat(response.header("Content-Type")).isEqualTo("image/jpeg");
            assertThat(response.body()).isEqualTo(TestFiles.jpeg()).isEqualTo(Files.readAllBytes(fileOf(key)));
            assertThat(response.header("Content-Length")).isEqualTo(Long.toString(TestFiles.jpeg().length));
            assertThat(response.header("ETag")).isEqualTo("\"" + key + "\"");
        }
    }

    @Test
    void theResponseCarriesTheSafeHeadersAndAPrivateCache() {
        withBothImages(ApprovalStatus.APPROVED);

        Response response = get(ME + "/cover", owner());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Disposition")).isEqualTo("inline");
        assertThat(response.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.header("Content-Security-Policy")).isEqualTo(CSP);
        assertThat(response.header("Cache-Control")).isEqualTo("private, no-cache");
    }

    @Test
    void aPngIsServedAsImagePng() {
        long id = fixtures().restaurant(OWNER).approval(ApprovalStatus.REJECTED).create().restaurant().getId();
        Response put = putMultipart(ME + "/logo", owner(), new Multipart().field("version",
                Long.toString(versionSeenBy(owner()))).file("image", "a.png", "image/png", TestFiles.png()));
        assertThat(put.status()).as(put.text()).isEqualTo(200);

        Response response = get(ME + "/logo", owner());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Type")).isEqualTo("image/png");
        assertThat(response.body()).isEqualTo(TestFiles.png());
        assertThat(response.header("ETag")).isEqualTo("\"" + keyOf(id, "logo") + "\"");
    }

    @ParameterizedTest(name = "If-None-Match khớp: 304 ({0})")
    @ValueSource(strings = { "logo", "cover" })
    void aMatchingIfNoneMatchIs304WithoutBody(String slot) {
        long id = withBothImages(ApprovalStatus.PENDING);
        String etag = "\"" + keyOf(id, slot) + "\"";

        Response response = getWith(ME + "/" + slot, owner(), "If-None-Match", etag);

        assertThat(response.status()).isEqualTo(304);
        assertThat(response.body()).isEmpty();
        assertThat(response.header("ETag")).isEqualTo(etag);
        assertThat(response.header("Cache-Control")).isEqualTo("private, no-cache");
    }

    @Test
    void aDifferentIfNoneMatchIs200() {
        withBothImages(ApprovalStatus.APPROVED);

        Response response = getWith(ME + "/logo", owner(), "If-None-Match", "\"khac.jpg\"");

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(TestFiles.jpeg());
    }

    @Test
    void headHasTheHeadersButNoBody() {
        long id = withBothImages(ApprovalStatus.APPROVED);

        Response response = call("HEAD", ME + "/logo", owner());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEmpty();
        assertThat(response.header("ETag")).isEqualTo("\"" + keyOf(id, "logo") + "\"");
        assertThat(response.header("Content-Type")).isEqualTo("image/jpeg");
    }

    @ParameterizedTest(name = "chưa có quán: 404 ({0})")
    @ValueSource(strings = { "logo", "cover" })
    void withoutARestaurantIs404(String slot) {
        Response response = get(ME + "/" + slot, owner());

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertThat(response.json().get("message").asString()).isEqualTo("Bạn chưa nộp hồ sơ nhà hàng");
    }

    @Test
    void aRestaurantWithoutTheImageIs404WithTheRightMessage() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).create();

        Response logo = get(ME + "/logo", owner());
        Response cover = get(ME + "/cover", owner());

        assertError(logo, 404, "RESTAURANT_NOT_FOUND");
        assertThat(logo.json().get("message").asString()).isEqualTo("Quán chưa có logo");
        assertError(cover, 404, "RESTAURANT_NOT_FOUND");
        assertThat(cover.json().get("message").asString()).isEqualTo("Quán chưa có ảnh bìa");
    }

    @Test
    void aMissingFileIs500ImageFileMissingAndTheLogHasTheIdButNotTheKey() throws Exception {
        long id = withBothImages(ApprovalStatus.APPROVED);
        String key = keyOf(id, "logo");
        Files.delete(fileOf(key));

        Response response = get(ME + "/logo", owner());

        assertError(response, 500, "IMAGE_FILE_MISSING");
        assertThat(response.json().get("message").asString()).isEqualTo("Không đọc được ảnh quán");
        assertThat(response.text()).doesNotContain(key).doesNotContain("restaurants");
        assertThat(logs.list).anyMatch(event -> event.getFormattedMessage().contains(Long.toString(id)));
        assertThat(logs.list).noneMatch(event -> event.getFormattedMessage().contains(key.substring(0, 36)));
        assertThat(restaurantRow(id).get("logo_url")).as("không đổi dữ liệu").isEqualTo(key);
    }

    @Test
    void ownerASeesOnlyTheirOwnRestaurant() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).create();
        fixtures().restaurant(43L).approval(ApprovalStatus.APPROVED).logoImage(storage).create();

        Response response = get(ME + "/logo", owner());

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertThat(response.json().get("message").asString()).isEqualTo("Quán chưa có logo");
    }
}
