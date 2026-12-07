package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.support.TestFiles.MIB;

import java.io.ByteArrayOutputStream;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 1 kịch bản 5, C3, SC-002 (tính năng 007, contracts/merchant-media-api.md mục 2): lỗi của {@code PUT
 * /restaurants/me/logo} và {@code /cover} theo đúng các bậc: bậc 2 {@code 400} ({@code version}, thiếu phần
 * {@code image}, hai phần {@code image}; gom một phản hồi), bậc 3 {@code 413} (ảnh quá 5 MiB, kể cả sai loại), bậc 4
 * {@code 400} tại {@code image} (rỗng, sai loại, khai báo mâu thuẫn), bậc 5 {@code 404}, bậc 6 {@code 409}. Mọi ca lỗi
 * không đổi quán, ảnh cũ hay kho; thân lỗi không chứa khóa, đường dẫn, tên tệp gốc. Kiểm loại theo nội dung thật như ảnh
 * món: đổi đuôi vô tác dụng, {@code application/octet-stream} hoặc thiếu {@code Content-Type} coi như không khai báo.
 */
class RestaurantImageErrorsTest extends MerchantIntegrationTest {

    private static final String LOGO = ME + "/logo";
    private static final String COVER = ME + "/cover";
    private static final String TYPE_MESSAGE = "Ảnh phải là JPEG hoặc PNG";
    private static final String VERSION_MESSAGE = "Thiếu số phiên bản hoặc không hợp lệ";
    private static final String ORIGINAL_NAME = "ten-goc-bi-mat";

    @Autowired
    private RestaurantImageStorage storage;

    private long id;
    private String oldLogo;

    @BeforeEach
    void restaurantWithALogo() {
        id = fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).logoImage(storage).create().restaurant()
                .getId();
        oldLogo = (String) restaurantRow(id).get("logo_url");
    }

    private long version() {
        return versionSeenBy(owner());
    }

    private Multipart form(String version, String filename, String contentType, byte[] data) {
        return new Multipart().field("version", version).file("image", filename, contentType, data);
    }

    private Response put(String path, Multipart form) {
        return putMultipart(path, owner(), form);
    }

    /** Trạng thái phải giữ nguyên sau mọi ca lỗi: bảng, kho, không {@code .part}. */
    private record Snapshot(Map<String, List<Map<String, Object>>> tables, List<String> files) {
    }

    private Snapshot snapshot() {
        return new Snapshot(TableDump.take(jdbc), StoreState.filesIn(dishImagesDir()));
    }

    private void assertUnchanged(Snapshot before, Response response) {
        assertThat(snapshot()).as("không đổi gì sau %s", response.text()).isEqualTo(before);
        assertThat(StoreState.filesIn(dishImagesDir())).noneMatch(name -> name.endsWith(".part"));
        assertThat(StoreState.restaurantImageFiles(dishImagesDir())).containsExactly(oldLogo);
        assertThat(response.text()).doesNotContain(oldLogo).doesNotContain(ORIGINAL_NAME)
                .doesNotContain("restaurants/").doesNotContain("restaurants\\").doesNotContain(".part");
    }

    private String messageAt(Response response, String field) {
        for (JsonNode error : response.json().path("errors")) {
            if (error.get("field").asString().equals(field)) {
                return error.get("message").asString();
            }
        }
        return null;
    }

    private void assertImageError(Response response, int status, String code, String message) {
        assertError(response, status, code, "image");
        assertThat(messageAt(response, "image")).isEqualTo(message);
    }

    // ===== bậc 4: loại ảnh =====

    @ParameterizedTest(name = "{0}: nội dung không phải JPEG/PNG")
    @ValueSource(strings = { "text", "pdf", "exe" })
    void contentThatIsNotJpegOrPngIs400AtImage(String kind) {
        byte[] data = switch (kind) {
            case "text" -> "chi la chu".getBytes(StandardCharsets.UTF_8);
            case "pdf" -> TestFiles.pdf();
            default -> TestFiles.padded(new byte[] { 'M', 'Z', (byte) 0x90, 0x00 }, 512);
        };
        Snapshot before = snapshot();

        Response response = put(LOGO, form(Long.toString(version()), ORIGINAL_NAME + ".jpg", "image/jpeg", data));

        assertImageError(response, 400, "VALIDATION_ERROR", TYPE_MESSAGE);
        assertUnchanged(before, response);
    }

    @Test
    void aJpegNamedPngIsAcceptedAndStoredAsJpeg() {
        Response response = put(COVER, form(Long.toString(version()), "that-ra-la-jpeg.png",
                "application/octet-stream", TestFiles.jpeg()));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat((String) restaurantRow(id).get("cover_image_url")).endsWith(".jpg");
    }

    @Test
    void aDeclaredContentTypeThatContradictsTheContentIs400() {
        Snapshot before = snapshot();

        Response response = put(LOGO, form(Long.toString(version()), "anh.png", "image/png", TestFiles.jpeg()));

        assertImageError(response, 400, "VALIDATION_ERROR", TYPE_MESSAGE);
        assertUnchanged(before, response);
    }

    @Test
    void octetStreamCountsAsNoDeclaration() {
        Response response = put(LOGO, form(Long.toString(version()), "anh", "application/octet-stream",
                TestFiles.png()));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat((String) restaurantRow(id).get("logo_url")).endsWith(".png");
    }

    @Test
    void aMissingContentTypeCountsAsNoDeclaration() {
        Response response = sendRaw(LOGO, Long.toString(version()), TestFiles.png());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat((String) restaurantRow(id).get("logo_url")).endsWith(".png");
    }

    @Test
    void anEmptyFileIs400AtImage() {
        Snapshot before = snapshot();

        Response response = put(LOGO, form(Long.toString(version()), "rong.png", "image/png", TestFiles.empty()));

        assertImageError(response, 400, "VALIDATION_ERROR", "Ảnh không được rỗng");
        assertUnchanged(before, response);
    }

    // ===== bậc 2: thiếu phần, hai phần, version =====

    @Test
    void aMissingImagePartIs400AtImage() {
        Snapshot before = snapshot();

        Response response = put(LOGO, new Multipart().field("version", Long.toString(version())));

        assertImageError(response, 400, "VALIDATION_ERROR", "Thiếu ảnh");
        assertUnchanged(before, response);
    }

    @Test
    void aFilePartWithAnotherNameIsAMissingImage() {
        Snapshot before = snapshot();

        Response response = put(LOGO, new Multipart().field("version", Long.toString(version()))
                .file("file", "anh.png", "image/png", TestFiles.png()));

        assertImageError(response, 400, "VALIDATION_ERROR", "Thiếu ảnh");
        assertUnchanged(before, response);
    }

    /** Việc đo #1: hai phần {@code image} phải ra {@code 400} tại {@code image}, không lấy phần nào. */
    @Test
    void twoImagePartsAre400AtImage() {
        Snapshot before = snapshot();

        Response response = put(LOGO, form(Long.toString(version()), "mot.png", "image/png", TestFiles.png())
                .file("image", "hai.jpg", "image/jpeg", TestFiles.jpeg()));

        assertError(response, 400, "VALIDATION_ERROR", "image");
        assertThat(messageAt(response, "image")).isNotBlank();
        assertUnchanged(before, response);
    }

    @Test
    void twoImagePartsWithABadVersionAreGroupedInOneResponse() {
        Snapshot before = snapshot();

        Response response = put(LOGO, form("abc", "mot.png", "image/png", TestFiles.png())
                .file("image", "hai.jpg", "image/jpeg", TestFiles.jpeg()));

        assertError(response, 400, "VALIDATION_ERROR", "version", "image");
        assertUnchanged(before, response);
    }

    @ParameterizedTest(name = "version \"{0}\"")
    @ValueSource(strings = { "", "abc", "1.5", "-1", "1234567890123456789", " 1", "0x1" })
    void anInvalidVersionIs400AtVersion(String version) {
        Snapshot before = snapshot();

        Response response = put(LOGO, form(version, "anh.png", "image/png", TestFiles.png()));

        assertError(response, 400, "VALIDATION_ERROR", "version");
        assertThat(messageAt(response, "version")).isEqualTo(VERSION_MESSAGE);
        assertUnchanged(before, response);
    }

    @Test
    void aMissingVersionIs400AtVersion() {
        Snapshot before = snapshot();

        Response response = put(LOGO, new Multipart().file("image", "anh.png", "image/png", TestFiles.png()));

        assertError(response, 400, "VALIDATION_ERROR", "version");
        assertThat(messageAt(response, "version")).isEqualTo(VERSION_MESSAGE);
        assertUnchanged(before, response);
    }

    @Test
    void aMissingVersionAndAMissingImageAreGroupedInOneResponse() {
        Snapshot before = snapshot();

        Response response = put(COVER, new Multipart().field("ghi-chu", "khong lien quan"));

        assertError(response, 400, "VALIDATION_ERROR", "version", "image");
        assertThat(messageAt(response, "image")).isEqualTo("Thiếu ảnh");
        assertUnchanged(before, response);
    }

    // ===== bậc 3: dung lượng =====

    @Test
    void anImageOfFiveMebibytesPlusOneIs413AtImage() {
        Snapshot before = snapshot();

        Response response = put(LOGO, form(Long.toString(version()), "lon.png", "image/png",
                TestFiles.png5MiBPlusOne()));

        assertImageError(response, 413, "PAYLOAD_TOO_LARGE", "Ảnh vượt quá 5 MiB");
        assertUnchanged(before, response);
    }

    @Test
    void anOversizedFileOfTheWrongTypeIs413Not400() {
        Snapshot before = snapshot();

        Response response = put(LOGO, form(Long.toString(version()), "lon.txt", "text/plain",
                TestFiles.padded("van ban".getBytes(StandardCharsets.UTF_8), 5 * MIB + 1)));

        assertImageError(response, 413, "PAYLOAD_TOO_LARGE", "Ảnh vượt quá 5 MiB");
        assertUnchanged(before, response);
    }

    @Test
    void aBodyOverTheFrameworkLimitIs413WithoutErrors() {
        Snapshot before = snapshot();
        Multipart form = new Multipart().field("version", Long.toString(version()))
                .filePadded("image", "qua-lon.png", "image/png", TestFiles.PNG_HEADER, 22 * MIB);

        Response response = send(multipartRequest("PUT", LOGO, owner(), form, true));

        assertError(response, 413, "PAYLOAD_TOO_LARGE");
        assertUnchanged(before, response);
    }

    // ===== thứ tự các bậc =====

    @Test
    void level2BeatsLevel3_aBadVersionWithAnOversizedImageIs400AtVersionOnly() {
        Snapshot before = snapshot();

        Response response = put(LOGO, form("x", "lon.png", "image/png", TestFiles.png5MiBPlusOne()));

        assertError(response, 400, "VALIDATION_ERROR", "version");
        assertUnchanged(before, response);
    }

    @Test
    void level2BeatsLevel4_aBadVersionWithAnEmptyImageIs400AtVersionOnly() {
        Snapshot before = snapshot();

        Response response = put(LOGO, form("x", "rong.png", "image/png", TestFiles.empty()));

        assertError(response, 400, "VALIDATION_ERROR", "version");
        assertUnchanged(before, response);
    }

    @Test
    void level4BeatsLevel5_withoutARestaurantAWrongTypeIsStill400() {
        Snapshot before = snapshot();

        Response response = putMultipart(LOGO, Identity.merchant(777), form("0", "x.png", "image/png",
                TestFiles.pdf()));

        assertImageError(response, 400, "VALIDATION_ERROR", TYPE_MESSAGE);
        assertUnchanged(before, response);
    }

    @Test
    void level5_withoutARestaurantAValidImageIs404AndNothingIsStored() {
        Snapshot before = snapshot();

        Response response = putMultipart(COVER, Identity.merchant(777), form("0", "x.png", "image/png",
                TestFiles.png()));

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertThat(response.json().get("message").asString()).isEqualTo("Bạn chưa nộp hồ sơ nhà hàng");
        assertUnchanged(before, response);
    }

    @Test
    void level4BeatsLevel6_aStaleVersionWithAWrongTypeIs400() {
        long stale = version() + 5;
        Snapshot before = snapshot();

        Response response = put(LOGO, form(Long.toString(stale), "x.png", "image/png", TestFiles.pdf()));

        assertImageError(response, 400, "VALIDATION_ERROR", TYPE_MESSAGE);
        assertUnchanged(before, response);
    }

    @Test
    void level6_aStaleVersionIs409AndTheNewFileIsRemoved() {
        long stale = version() + 5;
        Snapshot before = snapshot();

        Response response = put(LOGO, form(Long.toString(stale), ORIGINAL_NAME + ".png", "image/png",
                TestFiles.png()));

        assertError(response, 409, "STALE_VERSION");
        assertUnchanged(before, response);
    }

    // ===== M2, M5: version của đường xóa ảnh =====

    @ParameterizedTest(name = "DELETE với \"{0}\": 400 tại version")
    @ValueSource(strings = { "", "?version=", "?version=abc", "?version=-1", "?version=1.0",
            "?version=99999999999999999999", "?version=1&version=1", "?Version=1" })
    void aMissingInvalidOrRepeatedDeleteVersionIs400AtVersion(String query) {
        Snapshot before = snapshot();

        for (String path : List.of(LOGO, COVER)) {
            Response response = delete(path + query, owner());

            assertError(response, 400, "VALIDATION_ERROR", "version");
            assertThat(messageAt(response, "version")).isEqualTo(VERSION_MESSAGE);
        }
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void aDeleteVersionThatFitsIn64BitsButIsStaleIs409() {
        Snapshot before = snapshot();

        Response response = delete(LOGO + "?version=9223372036854775807", owner());

        assertError(response, 409, "STALE_VERSION");
        assertUnchanged(before, response);
    }

    @Test
    void aDeleteVersionWithLeadingZerosIsTheSameNumber() {
        Response response = delete(LOGO + "?version=000" + version(), owner());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(restaurantRow(id).get("logo_url")).isNull();
    }

    // ===== gửi thô (phần ảnh không có Content-Type) =====

    private Response sendRaw(String path, String version, byte[] image) {
        String boundary = "----raw-" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"version\"\r\n\r\n" + version
                + "\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"image\"; filename=\"anh\"\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        body.writeBytes(image);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(30))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("X-User-Id", Long.toString(OWNER)).header("X-User-Roles", "MERCHANT")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        return send(builder.build());
    }
}
