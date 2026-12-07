package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 1 kịch bản 1 đến 4 và SC-001 (tính năng 007, contracts/merchant-media-api.md mục 2, 3): chủ quán đặt, thay, xóa
 * logo và ảnh bìa ({@code PUT}/{@code DELETE /restaurants/me/logo}, {@code /cover}). Thành công trả {@code RestaurantView}
 * có cờ mới, {@code version} cộng đúng 1, trạng thái duyệt và thời điểm gửi, duyệt giữ nguyên, không vào hàng chờ Admin,
 * không ghi outbox. Tệp lưu ở kho con {@code restaurants/} tên {@code <UUID>.<jpg|png>} theo nội dung thật; tệp cũ bị xóa
 * sau commit; khóa tệp không bao giờ xuất hiện trong phản hồi. Xóa ảnh chưa có (C2) trả hồ sơ hiện tại, không đổi gì.
 */
class RestaurantImageWriteTest extends MerchantIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(RestaurantImageWriteTest.class);

    private static final String KEY_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)";

    private static String path(String slot) {
        return ME + "/" + slot;
    }

    private static String column(String slot) {
        return slot.equals("logo") ? "logo_url" : "cover_image_url";
    }

    private static String flag(String slot) {
        return slot.equals("logo") ? "hasLogo" : "hasCover";
    }

    private static String other(String slot) {
        return slot.equals("logo") ? "cover" : "logo";
    }

    private static Multipart form(long version, String filename, String contentType, byte[] data) {
        return new Multipart().field("version", Long.toString(version)).file("image", filename, contentType, data);
    }

    private Response putImage(String slot, long version, String filename, String contentType, byte[] data) {
        return putMultipart(path(slot), owner(), form(version, filename, contentType, data));
    }

    private Response putJpeg(String slot, long version) {
        return putImage(slot, version, "anh.jpg", "image/jpeg", TestFiles.jpeg());
    }

    private Response deleteImage(String slot, long version) {
        return delete(path(slot) + "?version=" + version, owner());
    }

    private Path restaurantDir() {
        return dishImagesDir().resolve("restaurants");
    }

    private List<String> files() {
        return StoreState.restaurantImageFiles(dishImagesDir());
    }

    private String keyOf(long id, String slot) {
        return (String) restaurantRow(id).get(column(slot));
    }

    private long versionOf(long id) {
        return ((Number) restaurantRow(id).get("version")).longValue();
    }

    private long restaurant(ApprovalStatus approval) {
        return fixtures().restaurant(OWNER).approval(approval).create().restaurant().getId();
    }

    private static JsonNode ok(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    /** Bảng khác {@code restaurants} không đổi (không outbox, không giấy, không loại hình). */
    private static void assertOnlyRestaurantsChanged(Map<String, List<Map<String, Object>>> before,
            Map<String, List<Map<String, Object>>> after) {
        for (String table : List.of("restaurant_cuisines", "restaurant_documents", "outbox_events")) {
            assertThat(after.get(table)).as(table).isEqualTo(before.get(table));
        }
    }

    // ===== đặt ảnh =====

    @ParameterizedTest(name = "đặt {0} cho quán APPROVED và REJECTED, JPEG rồi PNG")
    @ValueSource(strings = { "logo", "cover" })
    void settingAnImageOnAnApprovedOrRejectedRestaurantSucceeds(String slot) {
        for (ApprovalStatus approval : List.of(ApprovalStatus.APPROVED, ApprovalStatus.REJECTED)) {
            cleanData();
            long id = restaurant(approval);
            JsonNode before = myView(owner());
            Map<String, List<Map<String, Object>>> dumpBefore = TableDump.take(jdbc);

            JsonNode view = ok(putJpeg(slot, before.get("version").asLong()));

            assertThat(view.get(flag(slot)).asBoolean()).isTrue();
            assertThat(view.get(flag(other(slot))).asBoolean()).isFalse();
            assertThat(view.get("version").asLong()).isEqualTo(before.get("version").asLong() + 1);
            assertThat(view.get("approvalStatus").asString()).isEqualTo(approval.name());
            assertThat(view.get("submittedAt")).isEqualTo(before.get("submittedAt"));
            assertThat(view.get("reviewedAt")).isEqualTo(before.get("reviewedAt"));
            assertThat(view.get("reviewNote")).isEqualTo(before.get("reviewNote"));
            assertThat(queueIds(adminQueue())).as("không vào hàng chờ Admin").doesNotContain(id);
            assertOnlyRestaurantsChanged(dumpBefore, TableDump.take(jdbc));

            String key = keyOf(id, slot);
            assertThat(key).matches(KEY_PATTERN).endsWith(".jpg");
            assertThat(files()).containsExactly(key);
            assertThat(versionOf(id)).isEqualTo(before.get("version").asLong() + 1);

            JsonNode png = ok(putImage(slot, view.get("version").asLong(), "anh.png", "image/png", TestFiles.png()));
            String pngKey = keyOf(id, slot);
            assertThat(pngKey).matches(KEY_PATTERN).endsWith(".png");
            assertThat(png.get(flag(slot)).asBoolean()).isTrue();
            assertThat(files()).containsExactly(pngKey);
        }
    }

    @Test
    void theStoredFileHoldsTheUploadedBytesAndTheKeyNeverLeaks() throws Exception {
        long id = restaurant(ApprovalStatus.APPROVED);

        Response response = putImage("logo", versionSeenBy(owner()), "logo-cua-toi.png", "image/png",
                TestFiles.png());

        ok(response);
        String key = keyOf(id, "logo");
        assertThat(Files.readAllBytes(restaurantDir().resolve(key))).isEqualTo(TestFiles.png());
        assertThat(response.text()).doesNotContain(key).doesNotContain(key.substring(0, 36))
                .doesNotContain("logo-cua-toi").doesNotContain("restaurants/").doesNotContain("logo_url");
        assertThat(myView(owner()).toString()).doesNotContain(key.substring(0, 36));
        assertThat(restaurantRow(id).values().toString()).doesNotContain("logo-cua-toi");
    }

    @Test
    void theFileNameExtensionFollowsTheRealContentNotTheUploadedName() {
        long id = restaurant(ApprovalStatus.APPROVED);

        ok(putImage("logo", versionSeenBy(owner()), "anh-that-ra-la-jpeg.png", "application/octet-stream",
                TestFiles.jpeg()));

        assertThat(keyOf(id, "logo")).endsWith(".jpg");
    }

    // ===== thay ảnh =====

    @ParameterizedTest(name = "thay {0}: khóa mới, tệp cũ bị xóa sau commit")
    @ValueSource(strings = { "logo", "cover" })
    void replacingAnImageCreatesANewKeyAndRemovesTheOldFile(String slot) {
        long id = restaurant(ApprovalStatus.APPROVED);
        ok(putJpeg(slot, versionSeenBy(owner())));
        String oldKey = keyOf(id, slot);
        long version = versionSeenBy(owner());

        JsonNode view = ok(putImage(slot, version, "moi.png", "image/png", TestFiles.png()));

        String newKey = keyOf(id, slot);
        assertThat(newKey).isNotEqualTo(oldKey);
        assertThat(files()).containsExactly(newKey);
        assertThat(view.get("version").asLong()).isEqualTo(version + 1);
    }

    @Test
    void uploadingTheSameBytesAgainIsStillAWrite() {
        long id = restaurant(ApprovalStatus.APPROVED);
        ok(putJpeg("logo", versionSeenBy(owner())));
        String oldKey = keyOf(id, "logo");
        long version = versionSeenBy(owner());

        JsonNode view = ok(putJpeg("logo", version));

        assertThat(keyOf(id, "logo")).isNotEqualTo(oldKey);
        assertThat(view.get("version").asLong()).isEqualTo(version + 1);
        assertThat(files()).containsExactly(keyOf(id, "logo"));
    }

    @Test
    void anImageOfExactlyFiveMebibytesIsAcceptedAndTheTimeIsRecorded() {
        long id = restaurant(ApprovalStatus.APPROVED);
        long version = versionSeenBy(owner());

        long start = System.nanoTime();
        Response response = putImage("cover", version, "lon.png", "image/png", TestFiles.png5MiB());
        long millis = (System.nanoTime() - start) / 1_000_000;
        log.info("Đặt ảnh bìa 5 MiB mất {} ms", millis);

        ok(response);
        assertThat(TestFiles.png5MiB()).hasSize(5_242_880);
        assertThat(restaurantDir().resolve(keyOf(id, "cover"))).hasSize(5_242_880);
    }

    // ===== hai ảnh độc lập =====

    @Test
    void logoAndCoverAreIndependent() {
        long id = restaurant(ApprovalStatus.APPROVED);
        ok(putJpeg("logo", versionSeenBy(owner())));
        String logo = keyOf(id, "logo");

        JsonNode withCover = ok(putImage("cover", versionSeenBy(owner()), "bia.png", "image/png", TestFiles.png()));
        String cover = keyOf(id, "cover");
        assertThat(withCover.get("hasLogo").asBoolean()).isTrue();
        assertThat(withCover.get("hasCover").asBoolean()).isTrue();
        assertThat(keyOf(id, "logo")).isEqualTo(logo);
        assertThat(files()).containsExactlyInAnyOrder(logo, cover);

        ok(putJpeg("logo", versionSeenBy(owner())));
        assertThat(keyOf(id, "cover")).as("thay logo không đổi ảnh bìa").isEqualTo(cover);

        JsonNode withoutLogo = ok(deleteImage("logo", versionSeenBy(owner())));
        assertThat(withoutLogo.get("hasLogo").asBoolean()).isFalse();
        assertThat(withoutLogo.get("hasCover").asBoolean()).isTrue();
        assertThat(keyOf(id, "cover")).isEqualTo(cover);
        assertThat(files()).containsExactly(cover);
    }

    // ===== xóa ảnh =====

    @ParameterizedTest(name = "xóa {0} đang có")
    @ValueSource(strings = { "logo", "cover" })
    void deletingAnExistingImageClearsTheColumnAndTheFile(String slot) {
        long id = restaurant(ApprovalStatus.REJECTED);
        ok(putJpeg(slot, versionSeenBy(owner())));
        ok(putJpeg(other(slot), versionSeenBy(owner())));
        String otherKey = keyOf(id, other(slot));
        long version = versionSeenBy(owner());
        Map<String, List<Map<String, Object>>> dumpBefore = TableDump.take(jdbc);

        JsonNode view = ok(deleteImage(slot, version));

        assertThat(view.get(flag(slot)).asBoolean()).isFalse();
        assertThat(view.get(flag(other(slot))).asBoolean()).isTrue();
        assertThat(view.get("version").asLong()).isEqualTo(version + 1);
        assertThat(view.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(keyOf(id, slot)).isNull();
        assertThat(files()).containsExactly(otherKey);
        assertOnlyRestaurantsChanged(dumpBefore, TableDump.take(jdbc));
    }

    @ParameterizedTest(name = "xóa {0} chưa có: hồ sơ hiện tại, không đổi gì (C2)")
    @ValueSource(strings = { "logo", "cover" })
    void deletingAnAbsentImageReturnsTheCurrentViewAndChangesNothing(String slot) {
        restaurant(ApprovalStatus.APPROVED);
        ok(putJpeg(other(slot), versionSeenBy(owner())));
        JsonNode before = myView(owner());
        Map<String, List<Map<String, Object>>> dumpBefore = TableDump.take(jdbc);
        List<String> filesBefore = files();

        JsonNode view = ok(deleteImage(slot, before.get("version").asLong()));

        assertThat(view).isEqualTo(before);
        assertThat(TableDump.take(jdbc)).isEqualTo(dumpBefore);
        assertThat(files()).isEqualTo(filesBefore);
    }

    @ParameterizedTest(name = "trạng thái mở cửa {0} không chặn đặt ảnh")
    @EnumSource(OperatingStatus.class)
    void theOperatingStatusDoesNotMatter(OperatingStatus operating) {
        long id = fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(operating).create()
                .restaurant().getId();

        JsonNode view = ok(putJpeg("logo", versionSeenBy(owner())));

        assertThat(view.get("operatingStatus").asString()).isEqualTo(operating.name());
        assertThat(keyOf(id, "logo")).isNotNull();
    }
}
