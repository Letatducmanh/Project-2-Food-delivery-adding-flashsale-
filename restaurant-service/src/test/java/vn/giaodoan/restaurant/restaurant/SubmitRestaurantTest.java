package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.support.TestFiles.MIB;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.RawHttp;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US1, đường 2 của contracts/restaurant-api.md: nộp hồ sơ lần đầu ({@code POST /restaurants/me}, multipart).
 *
 * <p>Phủ: FR-003, FR-004, FR-005, FR-006, FR-007, FR-008, FR-009, FR-010, FR-011, FR-040, FR-041; SC-003 (mỗi ca lỗi không
 * để lại dòng hay tệp nào), SC-007 (tệp sai loại theo nội dung hoặc quá 10 MiB đều bị từ chối). Mọi giá trị kỳ vọng lấy
 * từ spec.md và contracts/restaurant-api.md (mục 0, 2, 17). Các ca lỗi không ghi gì kiểm cả thân lỗi lẫn trạng thái DB
 * và kho tệp. Chạy trên service thật (Tomcat thật, PostgreSQL thật), không giả lập thành phần nào.
 */
class SubmitRestaurantTest extends RestaurantIntegrationTest {

    private static final String PATH = RestaurantRequests.SUBMIT_PATH;
    private static final long OWNER = 42L;
    private static final Pattern PDF_KEY = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.pdf");
    private static final Pattern PNG_KEY = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.png");

    private static final Set<String> RESTAURANT_VIEW_FIELDS = Set.of("id", "version", "ownerId", "name", "phone",
            "street", "ward", "province", "deliveryFee", "approvalStatus", "reviewNote", "reviewedBy", "reviewedAt",
            "operatingStatus", "submittedAt", "cuisines", "documents", "description", "hasLogo", "hasCover");
    private static final Set<String> DOCUMENT_VIEW_FIELDS = Set.of("id", "docType", "fileName", "contentType",
            "fileSizeBytes", "status", "reviewNote", "reviewedBy", "reviewedAt", "uploadedAt");
    private static final Set<String> CUISINE_VIEW_FIELDS = Set.of("id", "name", "slug", "icon", "position");

    // ----- tiện ích -----

    private Response submit(Identity who, Multipart form) {
        return postMultipart(PATH, who, form);
    }

    private static Set<String> propertyNames(JsonNode node) {
        return new LinkedHashSet<>(node.propertyNames());
    }

    private static Set<String> errorFields(JsonNode body) {
        Set<String> fields = new LinkedHashSet<>();
        for (JsonNode error : body.path("errors")) {
            assertThat(error.get("message").asString()).as("thông báo lỗi theo trường").isNotBlank();
            fields.add(error.get("field").asString());
        }
        return fields;
    }

    /** Khẳng định thân lỗi chuẩn (mục 17): {@code code}, {@code message}, {@code timestamp}, {@code traceId}, {@code errors[].field}. */
    private void assertError(Response response, int status, String code, String... fields) {
        assertThat(response.status()).as(response.text()).isEqualTo(status);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo(code);
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("timestamp").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
        if (fields.length == 0) {
            assertThat(body.has("errors")).as("không có errors[]").isFalse();
        } else {
            assertThat(errorFields(body)).containsExactlyInAnyOrder(fields);
        }
    }

    /** Lỗi bị chặn thì không ghi gì: không dòng ở bốn bảng, không tệp (kể cả {@code .part}), thân lỗi không lộ đường dẫn. */
    private void assertRejectedWithoutTrace(Response response, int status, String code, String... fields) {
        assertError(response, status, code, fields);
        assertThat(response.text()).doesNotContain(documentsDir().toString());
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    private Map<String, Object> onlyRestaurantRow() {
        return jdbc.queryForMap("SELECT * FROM restaurants");
    }

    private List<Map<String, Object>> documentRows() {
        return jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY doc_type");
    }

    private static JsonNode documentOf(JsonNode view, String docType) {
        for (JsonNode document : view.get("documents")) {
            if (document.get("docType").asString().equals(docType)) {
                return document;
            }
        }
        throw new AssertionError("Không có giấy loại " + docType + " trong " + view);
    }

    // ----- thành công -----

    @Test
    void validSubmitReturns201WithRestaurantViewPendingAndPaused() {
        Instant before = Instant.now().minusSeconds(5);

        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit());

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isPositive();
        assertThat(view.get("version").asInt()).isZero();
        assertThat(view.get("ownerId").asLong()).isEqualTo(OWNER);
        assertThat(view.get("name").asString()).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(view.get("phone").asString()).isEqualTo("0901234567");
        assertThat(view.get("street").asString()).isEqualTo("12 Nguyễn Trãi");
        assertThat(view.get("ward").asString()).isEqualTo("Phường Bến Thành");
        assertThat(view.get("province").asString()).isEqualTo("TP. Hồ Chí Minh");
        assertThat(view.get("deliveryFee").asLong()).isZero();
        assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(view.get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("reviewedBy").isNull()).isTrue();
        assertThat(view.get("reviewedAt").isNull()).isTrue();
        Instant submittedAt = Instant.parse(view.get("submittedAt").asString());
        assertThat(submittedAt).isAfter(before).isBefore(Instant.now().plusSeconds(5));
        assertThat(view.get("submittedAt").asString()).endsWith("Z");
    }

    @Test
    void responseListsCuisinesInSubmittedOrderWithFirstAsPrimary() {
        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit());
        assertThat(response.status()).as(response.text()).isEqualTo(201);

        JsonNode cuisines = response.json().get("cuisines");
        assertThat(cuisines).hasSize(2);
        assertThat(propertyNames(cuisines.get(0))).isEqualTo(CUISINE_VIEW_FIELDS);
        assertThat(cuisines.get(0).get("id").asInt()).isEqualTo(2);
        assertThat(cuisines.get(0).get("name").asString()).isEqualTo("Bún, phở, miến");
        assertThat(cuisines.get(0).get("slug").asString()).isEqualTo("bun-pho-mien");
        assertThat(cuisines.get(0).get("icon").asString()).isEqualTo("/icons/cuisine/bun-pho-mien.svg");
        assertThat(cuisines.get(0).get("position").asInt()).isEqualTo(1);
        assertThat(cuisines.get(1).get("id").asInt()).isEqualTo(1);
        assertThat(cuisines.get(1).get("name").asString()).isEqualTo("Cơm");
        assertThat(cuisines.get(1).get("slug").asString()).isEqualTo("com");
        assertThat(cuisines.get(1).get("icon").asString()).isEqualTo("/icons/cuisine/com.svg");
        assertThat(cuisines.get(1).get("position").asInt()).isEqualTo(2);
    }

    @Test
    void responseListsTwoPendingDocumentsWithoutAnyStoragePath() {
        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit());

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        JsonNode view = response.json();
        assertThat(view.get("documents")).hasSize(2);
        JsonNode license = documentOf(view, "BUSINESS_LICENSE");
        JsonNode certificate = documentOf(view, "FOOD_SAFETY_CERTIFICATE");
        assertThat(propertyNames(license)).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(propertyNames(certificate)).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(license.get("fileName").asString()).isEqualTo("gpkd.pdf");
        assertThat(license.get("contentType").asString()).isEqualTo("application/pdf");
        assertThat(license.get("fileSizeBytes").asInt()).isEqualTo(TestFiles.pdf().length);
        assertThat(license.get("status").asString()).isEqualTo("PENDING");
        assertThat(certificate.get("fileName").asString()).isEqualTo("attp.png");
        assertThat(certificate.get("contentType").asString()).isEqualTo("image/png");
        assertThat(certificate.get("fileSizeBytes").asInt()).isEqualTo(TestFiles.png().length);
        assertThat(certificate.get("status").asString()).isEqualTo("PENDING");
        for (JsonNode document : List.of(license, certificate)) {
            assertThat(document.get("id").asLong()).isPositive();
            assertThat(document.get("reviewNote").isNull()).isTrue();
            assertThat(document.get("reviewedBy").isNull()).isTrue();
            assertThat(document.get("reviewedAt").isNull()).isTrue();
            assertThat(Instant.parse(document.get("uploadedAt").asString())).isNotNull();
        }
        // đường dẫn lưu trên đĩa không bao giờ xuất hiện
        assertThat(response.text()).doesNotContain(documentsDir().toString()).doesNotContain("file_url")
                .doesNotContain("fileUrl").doesNotContain("storageKey");
        assertThat(StoreState.filesIn(documentsDir()))
                .allSatisfy(key -> assertThat(response.text()).doesNotContain(key));
    }

    @Test
    void validSubmitStoresRestaurantCuisinesAndDocumentsInTheDatabase() {
        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit());
        assertThat(response.status()).as(response.text()).isEqualTo(201);
        long restaurantId = response.json().get("id").asLong();

        Map<String, Object> row = onlyRestaurantRow();
        assertThat(((Number) row.get("id")).longValue()).isEqualTo(restaurantId);
        assertThat(row.get("owner_id")).isEqualTo(OWNER);
        assertThat(row.get("name")).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(row.get("phone")).isEqualTo("0901234567");
        assertThat(row.get("street")).isEqualTo("12 Nguyễn Trãi");
        assertThat(row.get("ward")).isEqualTo("Phường Bến Thành");
        assertThat(row.get("province")).isEqualTo("TP. Hồ Chí Minh");
        assertThat(((Number) row.get("delivery_fee")).longValue()).isZero();
        assertThat(row.get("approval_status")).isEqualTo("PENDING");
        assertThat(row.get("operating_status")).isEqualTo("PAUSED");
        assertThat(((Number) row.get("version")).intValue()).isZero();
        assertThat(row.get("review_note")).isNull();
        assertThat(row.get("reviewed_by")).isNull();
        assertThat(row.get("reviewed_at")).isNull();

        List<Map<String, Object>> cuisines = jdbc.queryForList(
                "SELECT cuisine_type_id, position FROM restaurant_cuisines WHERE restaurant_id = ? ORDER BY position",
                restaurantId);
        assertThat(cuisines).hasSize(2);
        assertThat(((Number) cuisines.get(0).get("cuisine_type_id")).intValue()).isEqualTo(2);
        assertThat(((Number) cuisines.get(0).get("position")).intValue()).isEqualTo(1);
        assertThat(((Number) cuisines.get(1).get("cuisine_type_id")).intValue()).isEqualTo(1);
        assertThat(((Number) cuisines.get(1).get("position")).intValue()).isEqualTo(2);

        List<Map<String, Object>> documents = documentRows();
        assertThat(documents).hasSize(2);
        Map<String, Object> license = documents.get(0);
        Map<String, Object> certificate = documents.get(1);
        assertThat(license.get("doc_type")).isEqualTo("BUSINESS_LICENSE");
        assertThat(license.get("file_name")).isEqualTo("gpkd.pdf");
        assertThat(license.get("content_type")).isEqualTo("application/pdf");
        assertThat(((Number) license.get("file_size_bytes")).intValue()).isEqualTo(TestFiles.pdf().length);
        assertThat(license.get("status")).isEqualTo("PENDING");
        assertThat((String) license.get("file_url")).matches(PDF_KEY);
        assertThat(certificate.get("doc_type")).isEqualTo("FOOD_SAFETY_CERTIFICATE");
        assertThat(certificate.get("file_name")).isEqualTo("attp.png");
        assertThat(certificate.get("content_type")).isEqualTo("image/png");
        assertThat(((Number) certificate.get("file_size_bytes")).intValue()).isEqualTo(TestFiles.png().length);
        assertThat(certificate.get("status")).isEqualTo("PENDING");
        assertThat((String) certificate.get("file_url")).matches(PNG_KEY);
        assertThat(documents).allSatisfy(d -> assertThat(((Number) d.get("restaurant_id")).longValue())
                .isEqualTo(restaurantId));
    }

    @Test
    void validSubmitStoresBothFilesWithTheSubmittedBytesAndNothingElse() throws IOException {
        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit());
        assertThat(response.status()).as(response.text()).isEqualTo(201);

        List<Map<String, Object>> documents = documentRows();
        String licenseKey = (String) documents.get(0).get("file_url");
        String certificateKey = (String) documents.get(1).get("file_url");
        assertThat(StoreState.filesIn(documentsDir())).containsExactlyInAnyOrder(licenseKey, certificateKey);
        assertThat(Files.readAllBytes(documentsDir().resolve(licenseKey))).isEqualTo(TestFiles.pdf());
        assertThat(Files.readAllBytes(documentsDir().resolve(certificateKey))).isEqualTo(TestFiles.png());
    }

    @Test
    void validSubmitWritesNoEventToTheOutbox() {
        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit());

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurants", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events", Long.class)).isZero();
    }

    @Test
    void storedNameIsGeneratedFromTheContentTypeAndNeverContainsTheOriginalName() {
        Multipart form = RestaurantRequests.validSubmit()
                .without("businessLicense").without("foodSafetyCertificate")
                .file("businessLicense", "giay-phep-goc.exe", "application/pdf", TestFiles.pdf())
                .file("foodSafetyCertificate", "chung-nhan.pdf", "image/png", TestFiles.png());

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(documentOf(response.json(), "BUSINESS_LICENSE").get("fileName").asString())
                .isEqualTo("giay-phep-goc.exe");
        List<Map<String, Object>> documents = documentRows();
        String licenseKey = (String) documents.get(0).get("file_url");
        String certificateKey = (String) documents.get(1).get("file_url");
        assertThat(licenseKey).matches(PDF_KEY).doesNotContain("giay").doesNotContain("exe");
        assertThat(certificateKey).matches(PNG_KEY).doesNotContain("chung").doesNotContain("pdf");
        assertThat(documents.get(0).get("content_type")).isEqualTo("application/pdf");
        assertThat(documents.get(1).get("content_type")).isEqualTo("image/png");
    }

    @Test
    void jpegContentIsStoredWithJpgExtension() {
        Multipart form = RestaurantRequests.validSubmit().without("foodSafetyCertificate")
                .file("foodSafetyCertificate", "attp.jpeg", "image/jpeg", TestFiles.jpeg());

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        Map<String, Object> certificate = documentRows().get(1);
        assertThat((String) certificate.get("file_url")).matches("[0-9a-f-]{36}\\.jpg");
        assertThat(certificate.get("content_type")).isEqualTo("image/jpeg");
    }

    @Test
    void deliveryFeeAbsentIsZeroAndFifteenThousandIsKept() {
        Response without = submit(Identity.merchant(1001), RestaurantRequests.validSubmit());
        Response with = submit(Identity.merchant(1002), RestaurantRequests.validSubmit().field("deliveryFee", "15000"));

        assertThat(without.status()).as(without.text()).isEqualTo(201);
        assertThat(with.status()).as(with.text()).isEqualTo(201);
        assertThat(without.json().get("deliveryFee").asLong()).isZero();
        assertThat(with.json().get("deliveryFee").asLong()).isEqualTo(15000);
        assertThat(jdbc.queryForObject("SELECT delivery_fee FROM restaurants WHERE owner_id = 1001", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT delivery_fee FROM restaurants WHERE owner_id = 1002", Long.class))
                .isEqualTo(15000L);
    }

    @ParameterizedTest(name = "deliveryFee {0} được nhận")
    @ValueSource(strings = { "0", "1000000" })
    void deliveryFeeBoundariesAreAccepted(String fee) {
        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit().field("deliveryFee", fee));

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.json().get("deliveryFee").asLong()).isEqualTo(Long.parseLong(fee));
    }

    @Test
    void ownerIdSentInTheFormIsIgnored() {
        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit().field("ownerId", "999"));

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.json().get("ownerId").asLong()).isEqualTo(OWNER);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurants WHERE owner_id = 999", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT owner_id FROM restaurants", Long.class)).isEqualTo(OWNER);
    }

    @Test
    void twoDifferentOwnersMaySubmitTheSameName() {
        Response first = submit(Identity.merchant(1001), RestaurantRequests.validSubmit());
        Response second = submit(Identity.merchant(1002), RestaurantRequests.validSubmit());

        assertThat(first.status()).as(first.text()).isEqualTo(201);
        assertThat(second.status()).as(second.text()).isEqualTo(201);
        assertThat(first.json().get("id").asLong()).isNotEqualTo(second.json().get("id").asLong());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurants WHERE name = 'Quán Bún Bò Cô Ba'",
                Long.class)).isEqualTo(2L);
    }

    @Test
    void textFieldsAreTrimmedAndPhoneIsNormalisedBeforeStoring() {
        Multipart form = RestaurantRequests.validSubmit()
                .replaceField("name", "   Quán Bún Bò Cô Ba   ")
                .replaceField("phone", " 0901.234.567 ")
                .replaceField("street", "  12 Nguyễn Trãi ")
                .replaceField("ward", " Phường Bến Thành ")
                .replaceField("province", " TP. Hồ Chí Minh ");

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        Map<String, Object> row = onlyRestaurantRow();
        assertThat(row.get("name")).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(row.get("phone")).isEqualTo("0901234567");
        assertThat(row.get("street")).isEqualTo("12 Nguyễn Trãi");
        assertThat(row.get("ward")).isEqualTo("Phường Bến Thành");
        assertThat(row.get("province")).isEqualTo("TP. Hồ Chí Minh");
        assertThat(response.json().get("name").asString()).isEqualTo("Quán Bún Bò Cô Ba");
    }

    @Test
    void fieldsAtTheirMaximumLengthAreAccepted() {
        Multipart form = RestaurantRequests.validSubmit()
                .replaceField("name", "a".repeat(150))
                .replaceField("street", "b".repeat(255))
                .replaceField("ward", "c".repeat(100))
                .replaceField("province", "d".repeat(100));

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        Map<String, Object> row = onlyRestaurantRow();
        assertThat((String) row.get("name")).hasSize(150);
        assertThat((String) row.get("street")).hasSize(255);
        assertThat((String) row.get("ward")).hasSize(100);
        assertThat((String) row.get("province")).hasSize(100);
    }

    @Test
    void aSingleCuisineIsAcceptedAndBecomesThePrimary() {
        Multipart form = RestaurantRequests.validSubmit().without("cuisineIds").field("cuisineIds", "5");

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        JsonNode cuisines = response.json().get("cuisines");
        assertThat(cuisines).hasSize(1);
        assertThat(cuisines.get(0).get("id").asInt()).isEqualTo(5);
        assertThat(cuisines.get(0).get("position").asInt()).isEqualTo(1);
    }

    @Test
    void aPdfDeclaredAsOctetStreamIsAcceptedAndStoredAsPdf() {
        Multipart form = RestaurantRequests.validSubmit().without("businessLicense")
                .file("businessLicense", "gpkd.pdf", "application/octet-stream", TestFiles.pdf());

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(documentOf(response.json(), "BUSINESS_LICENSE").get("contentType").asString())
                .isEqualTo("application/pdf");
    }

    // ----- lỗi 400 theo trường -----

    private static Arguments bad(String label, String field, UnaryOperator<Multipart> change) {
        return Arguments.of(label, field, change);
    }

    private static UnaryOperator<Multipart> text(String name, String value) {
        return form -> form.replaceField(name, value);
    }

    private static UnaryOperator<Multipart> missing(String name) {
        return form -> form.without(name);
    }

    private static UnaryOperator<Multipart> cuisines(String... ids) {
        return form -> {
            form.without("cuisineIds");
            for (String id : ids) {
                form.field("cuisineIds", id);
            }
            return form;
        };
    }

    private static UnaryOperator<Multipart> fee(String value) {
        return form -> form.field("deliveryFee", value);
    }

    private static UnaryOperator<Multipart> file(String part, String name, String declared, byte[] data) {
        return form -> form.without(part).file(part, name, declared, data);
    }

    static Stream<Arguments> invalidForms() {
        return Stream.of(
                bad("name rỗng", "name", text("name", "")),
                bad("name toàn khoảng trắng", "name", text("name", "     ")),
                bad("thiếu name", "name", missing("name")),
                bad("name 151 ký tự", "name", text("name", "a".repeat(151))),
                bad("name 151 ký tự sau khi cắt khoảng trắng", "name", text("name", "  " + "a".repeat(151) + "  ")),
                bad("phone có +84", "phone", text("phone", "+84901234567")),
                bad("phone thiếu một chữ số", "phone", text("phone", "090123456")),
                bad("phone thừa một chữ số", "phone", text("phone", "09012345678")),
                bad("phone là chữ", "phone", text("phone", "abcdefghij")),
                bad("phone rỗng", "phone", text("phone", "")),
                bad("thiếu phone", "phone", missing("phone")),
                bad("street rỗng", "street", text("street", "")),
                bad("street 256 ký tự", "street", text("street", "b".repeat(256))),
                bad("thiếu street", "street", missing("street")),
                bad("ward rỗng", "ward", text("ward", " ")),
                bad("ward 101 ký tự", "ward", text("ward", "c".repeat(101))),
                bad("thiếu ward", "ward", missing("ward")),
                bad("province rỗng", "province", text("province", "")),
                bad("province 101 ký tự", "province", text("province", "d".repeat(101))),
                bad("thiếu province", "province", missing("province")),
                bad("deliveryFee âm", "deliveryFee", fee("-1")),
                bad("deliveryFee 1000001", "deliveryFee", fee("1000001")),
                bad("deliveryFee 1.5", "deliveryFee", fee("1.5")),
                bad("deliveryFee abc", "deliveryFee", fee("abc")),
                bad("deliveryFee vượt 64 bit", "deliveryFee", fee("99999999999999999999")),
                bad("cuisineIds không có mã nào", "cuisineIds", missing("cuisineIds")),
                bad("cuisineIds ba mã", "cuisineIds", cuisines("1", "2", "3")),
                bad("cuisineIds trùng mã", "cuisineIds", cuisines("1", "1")),
                bad("cuisineIds mã 999 không tồn tại", "cuisineIds", cuisines("999")),
                bad("cuisineIds có mã không tồn tại cạnh mã đúng", "cuisineIds", cuisines("1", "999")),
                bad("cuisineIds không phải số", "cuisineIds", cuisines("abc")),
                bad("thiếu businessLicense", "businessLicense", missing("businessLicense")),
                bad("thiếu foodSafetyCertificate", "foodSafetyCertificate", missing("foodSafetyCertificate")),
                bad("businessLicense là chữ đặt tên gia.pdf", "businessLicense",
                        file("businessLicense", "gia.pdf", "application/pdf", TestFiles.textPretendingToBePdf())),
                bad("foodSafetyCertificate là chữ đặt tên gia.png", "foodSafetyCertificate",
                        file("foodSafetyCertificate", "gia.png", "image/png", TestFiles.textPretendingToBePdf())),
                bad("businessLicense nội dung PDF khai image/png", "businessLicense",
                        file("businessLicense", "gpkd.pdf", "image/png", TestFiles.pdf())),
                bad("foodSafetyCertificate nội dung PNG khai application/pdf", "foodSafetyCertificate",
                        file("foodSafetyCertificate", "attp.png", "application/pdf", TestFiles.png())),
                bad("businessLicense nội dung PDF khai image/jpg", "businessLicense",
                        file("businessLicense", "gpkd.pdf", "image/jpg", TestFiles.pdf())),
                bad("businessLicense rỗng", "businessLicense",
                        file("businessLicense", "gpkd.pdf", "application/pdf", TestFiles.empty())),
                bad("foodSafetyCertificate rỗng", "foodSafetyCertificate",
                        file("foodSafetyCertificate", "attp.png", "image/png", TestFiles.empty())),
                bad("businessLicense nhận diện sai: đầu PDF có rác phía trước", "businessLicense",
                        file("businessLicense", "gpkd.pdf", "application/pdf", "\n%PDF-1.4".getBytes())));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidForms")
    void invalidFormIs400ValidationErrorAtTheRightFieldAndLeavesNothingBehind(String label, String field,
            UnaryOperator<Multipart> change) {
        Response response = submit(Identity.merchant(OWNER), change.apply(RestaurantRequests.validSubmit()));

        assertRejectedWithoutTrace(response, 400, "VALIDATION_ERROR", field);
    }

    @Test
    void severalInvalidFieldsAreAllReportedTogether() {
        Multipart form = RestaurantRequests.validSubmit()
                .replaceField("name", "")
                .replaceField("phone", "123")
                .without("foodSafetyCertificate");

        Response response = submit(Identity.merchant(OWNER), form);

        assertRejectedWithoutTrace(response, 400, "VALIDATION_ERROR", "name", "phone", "foodSafetyCertificate");
    }

    @Test
    void anInactiveCuisineCannotBeChosen() {
        jdbc.update("UPDATE cuisine_types SET is_active = FALSE WHERE id = 3");
        try {
            Response response = submit(Identity.merchant(OWNER),
                    RestaurantRequests.validSubmit().without("cuisineIds").field("cuisineIds", "3"));

            assertRejectedWithoutTrace(response, 400, "VALIDATION_ERROR", "cuisineIds");
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE id = 3");
        }
    }

    @Test
    void anInactiveCuisineNextToAValidOneIsAlsoRejected() {
        jdbc.update("UPDATE cuisine_types SET is_active = FALSE WHERE id = 3");
        try {
            Response response = submit(Identity.merchant(OWNER),
                    RestaurantRequests.validSubmit().without("cuisineIds").field("cuisineIds", "1")
                            .field("cuisineIds", "3"));

            assertRejectedWithoutTrace(response, 400, "VALIDATION_ERROR", "cuisineIds");
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE id = 3");
        }
    }

    @Test
    void aBodyThatIsNotMultipartIs415() {
        Response response = postJson(PATH, Identity.merchant(OWNER), "{\"name\":\"Quán\"}");

        assertRejectedWithoutTrace(response, 415, "UNSUPPORTED_MEDIA_TYPE");
    }

    // ----- kích thước tệp: 413 -----

    static Stream<Arguments> typesAtTheLimit() {
        return Stream.of(
                Arguments.of("PDF", TestFiles.PDF_HEADER, "application/pdf", "pdf"),
                Arguments.of("JPEG", TestFiles.JPEG_HEADER, "image/jpeg", "jpg"),
                Arguments.of("PNG", TestFiles.PNG_HEADER, "image/png", "png"));
    }

    @ParameterizedTest(name = "{0} đúng 10 MiB ở giấy phép kinh doanh được nhận")
    @MethodSource("typesAtTheLimit")
    void licenseOfExactlyTenMiBIsAccepted(String label, byte[] header, String contentType, String extension)
            throws IOException {
        Multipart form = RestaurantRequests.validSubmit().without("businessLicense")
                .filePadded("businessLicense", "gpkd." + extension, contentType, header, 10 * MIB);

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        Map<String, Object> license = documentRows().get(0);
        assertThat(((Number) license.get("file_size_bytes")).intValue()).isEqualTo(10_485_760);
        assertThat(license.get("content_type")).isEqualTo(contentType);
        Path stored = documentsDir().resolve((String) license.get("file_url"));
        assertThat(Files.size(stored)).isEqualTo(10_485_760L);
        assertThat(documentOf(response.json(), "BUSINESS_LICENSE").get("fileSizeBytes").asInt())
                .isEqualTo(10_485_760);
    }

    @ParameterizedTest(name = "{0} đúng 10 MiB ở giấy chứng nhận ATTP được nhận")
    @MethodSource("typesAtTheLimit")
    void certificateOfExactlyTenMiBIsAccepted(String label, byte[] header, String contentType, String extension)
            throws IOException {
        Multipart form = RestaurantRequests.validSubmit().without("foodSafetyCertificate")
                .filePadded("foodSafetyCertificate", "attp." + extension, contentType, header, 10 * MIB);

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        Map<String, Object> certificate = documentRows().get(1);
        assertThat(((Number) certificate.get("file_size_bytes")).intValue()).isEqualTo(10_485_760);
        assertThat(Files.size(documentsDir().resolve((String) certificate.get("file_url")))).isEqualTo(10_485_760L);
    }

    @Test
    void bothFilesOfExactlyTenMiBAreAccepted() {
        Multipart form = RestaurantRequests.validSubmit().without("businessLicense").without("foodSafetyCertificate")
                .filePadded("businessLicense", "gpkd.pdf", "application/pdf", TestFiles.PDF_HEADER, 10 * MIB)
                .filePadded("foodSafetyCertificate", "attp.png", "image/png", TestFiles.PNG_HEADER, 10 * MIB);

        Response response = submit(Identity.merchant(OWNER), form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(documentRows()).allSatisfy(
                d -> assertThat(((Number) d.get("file_size_bytes")).intValue()).isEqualTo(10_485_760));
        assertThat(StoreState.filesIn(documentsDir())).hasSize(2);
    }

    @ParameterizedTest(name = "{0} 10 MiB + 1 byte ở giấy phép kinh doanh → 413 tại businessLicense")
    @MethodSource("typesAtTheLimit")
    void licenseOneByteOverTenMiBIs413AtThatField(String label, byte[] header, String contentType, String extension) {
        Multipart form = RestaurantRequests.validSubmit().without("businessLicense")
                .filePadded("businessLicense", "gpkd." + extension, contentType, header, 10 * MIB + 1);

        Response response = submit(Identity.merchant(OWNER), form);

        assertRejectedWithoutTrace(response, 413, "PAYLOAD_TOO_LARGE", "businessLicense");
    }

    @ParameterizedTest(name = "{0} 10 MiB + 1 byte ở giấy chứng nhận ATTP → 413 tại foodSafetyCertificate")
    @MethodSource("typesAtTheLimit")
    void certificateOneByteOverTenMiBIs413AtThatField(String label, byte[] header, String contentType,
            String extension) {
        Multipart form = RestaurantRequests.validSubmit().without("foodSafetyCertificate")
                .filePadded("foodSafetyCertificate", "attp." + extension, contentType, header, 10 * MIB + 1);

        Response response = submit(Identity.merchant(OWNER), form);

        assertRejectedWithoutTrace(response, 413, "PAYLOAD_TOO_LARGE", "foodSafetyCertificate");
    }

    @Test
    void bothFilesOverTenMiBAreBothNamedInTheErrors() {
        Multipart form = RestaurantRequests.validSubmit().without("businessLicense").without("foodSafetyCertificate")
                .filePadded("businessLicense", "gpkd.pdf", "application/pdf", TestFiles.PDF_HEADER, 10 * MIB + 1)
                .filePadded("foodSafetyCertificate", "attp.png", "image/png", TestFiles.PNG_HEADER, 10 * MIB + 1);

        Response response = submit(Identity.merchant(OWNER), form);

        assertRejectedWithoutTrace(response, 413, "PAYLOAD_TOO_LARGE", "businessLicense", "foodSafetyCertificate");
    }

    @Test
    void anOversizedFileWithAWrongTypeIsStill413BecauseSizeIsCheckedFirst() {
        Multipart form = RestaurantRequests.validSubmit().without("businessLicense")
                .filePadded("businessLicense", "gpkd.pdf", "application/pdf", "day la chu".getBytes(), 10 * MIB + 1);

        Response response = submit(Identity.merchant(OWNER), form);

        assertRejectedWithoutTrace(response, 413, "PAYLOAD_TOO_LARGE", "businessLicense");
    }

    // ----- thứ tự kiểm tra: chữ (400) → kích thước cả hai tệp (413) → loại cả hai tệp (400) -----

    @Test
    void aTextFieldErrorComesBeforeAnOversizedFile() {
        Multipart form = RestaurantRequests.validSubmit().replaceField("name", "")
                .without("businessLicense")
                .filePadded("businessLicense", "gpkd.pdf", "application/pdf", TestFiles.PDF_HEADER, 10 * MIB + 1);

        Response response = submit(Identity.merchant(OWNER), form);

        assertRejectedWithoutTrace(response, 400, "VALIDATION_ERROR", "name");
    }

    @Test
    void firstFileWrongTypeAndSecondFileOversizedIs413NotA400() {
        Multipart form = RestaurantRequests.validSubmit().without("businessLicense").without("foodSafetyCertificate")
                .file("businessLicense", "gia.pdf", "application/pdf", TestFiles.textPretendingToBePdf())
                .filePadded("foodSafetyCertificate", "attp.png", "image/png", TestFiles.PNG_HEADER, 10 * MIB + 1);

        Response response = submit(Identity.merchant(OWNER), form);

        assertRejectedWithoutTrace(response, 413, "PAYLOAD_TOO_LARGE", "foodSafetyCertificate");
    }

    @Test
    void bothFilesWrongTypeAreBothNamedInTheErrors() {
        Multipart form = RestaurantRequests.validSubmit().without("businessLicense").without("foodSafetyCertificate")
                .file("businessLicense", "gia.pdf", "application/pdf", TestFiles.textPretendingToBePdf())
                .file("foodSafetyCertificate", "gia.png", "image/png", TestFiles.textPretendingToBePdf());

        Response response = submit(Identity.merchant(OWNER), form);

        assertRejectedWithoutTrace(response, 400, "VALIDATION_ERROR", "businessLicense", "foodSafetyCertificate");
    }

    // ----- thân lớn hơn 21 MiB gửi thẳng tới service (không qua Gateway) -----

    private Multipart bodyOf22MiB() {
        return RestaurantRequests.validSubmit().without("businessLicense").without("foodSafetyCertificate")
                .filePadded("businessLicense", "gpkd.pdf", "application/pdf", TestFiles.PDF_HEADER, 11 * MIB)
                .filePadded("foodSafetyCertificate", "attp.png", "image/png", TestFiles.PNG_HEADER, 11 * MIB);
    }

    /**
     * Hiện tượng đã đo (12/12 lần, Windows, Tomcat 11.0.27 của Spring Boot 4.1.2): với thân 22 MiB có {@code Content-Length},
     * Tomcat trả 413 ngay khi vượt 21 MiB rồi đóng kết nối trong lúc máy khách còn đang gửi (phần thân còn lại lớn hơn
     * {@code server.tomcat.max-swallow-size}, mặc định 2 MiB). {@link java.net.http.HttpClient} của JDK khi đó luôn báo
     * {@code IOException: chunked transfer encoding, state: READING_LENGTH} thay vì đưa phản hồi 413 ra. Vì vậy ca này
     * đo bằng {@link RawHttp} (vừa gửi vừa đọc phản hồi; lỗi ghi khi bị đóng kết nối là bình thường). Không đổi cấu hình
     * Tomcat. Ca tải theo luồng (chunked) không gặp hiện tượng này và vẫn dùng {@code HttpClient}.
     */
    @Test
    void aBodyOf22MiBWithContentLengthIs413WithoutErrorsAndLeavesNothingBehind() throws Exception {
        Multipart form = bodyOf22MiB();
        assertThat(form.contentLength()).isGreaterThan(21 * MIB);

        RawHttp.Result result = RawHttp.post(port, PATH, new String[] { "X-User-Id: " + OWNER, "X-User-Roles: MERCHANT" },
                form.contentType(), form.contentLength(), form.openStream());

        assertThat(result.status()).as("phản hồi nhận được (lỗi gửi: %s, lỗi đọc: %s)", result.writeFailure(),
                result.readFailure()).isEqualTo(413);
        JsonNode body = JSON.readTree(result.body());
        assertThat(body.get("code").asString()).isEqualTo("PAYLOAD_TOO_LARGE");
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
        assertThat(body.has("errors")).as("413 vòng ngoài không có errors[]").isFalse();
        assertThat(result.body()).doesNotContain(documentsDir().toString());
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    @Test
    void aStreamedBodyOver21MiBWithoutContentLengthIs413WithoutErrorsAndLeavesNothingBehind() {
        HttpRequest request = multipartRequest(PATH, Identity.merchant(OWNER), bodyOf22MiB(), true);
        assertThat(request.bodyPublisher().orElseThrow().contentLength()).as("tải theo luồng, chưa biết kích thước")
                .isNegative();

        Response response = send(request);

        assertRejectedWithoutTrace(response, 413, "PAYLOAD_TOO_LARGE");
    }

    // ----- đã có nhà hàng: 409 -----

    @Test
    void submittingTwiceIs409RestaurantAlreadyExistsAndChangesNothing() {
        Response first = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit());
        assertThat(first.status()).as(first.text()).isEqualTo(201);
        StoreState before = StoreState.take(jdbc, documentsDir());

        Response second = submit(Identity.merchant(OWNER),
                RestaurantRequests.validSubmit().replaceField("name", "Quán khác"));

        assertError(second, 409, "RESTAURANT_ALREADY_EXISTS");
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(before);
        assertThat(onlyRestaurantRow().get("name")).isEqualTo("Quán Bún Bò Cô Ba");
    }

    @ParameterizedTest(name = "chủ quán đã có nhà hàng {0} nộp lại → 409")
    @ValueSource(strings = { "PENDING", "APPROVED", "REJECTED" })
    void anExistingRestaurantInAnyStateBlocksANewSubmission(String state) {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.valueOf(state)).create();
        StoreState before = StoreState.take(jdbc, documentsDir());

        Response response = submit(Identity.merchant(OWNER), RestaurantRequests.validSubmit());

        assertError(response, 409, "RESTAURANT_ALREADY_EXISTS");
        assertThat(response.text()).doesNotContain(documentsDir().toString());
        assertThat(StoreState.take(jdbc, documentsDir())).as("không thêm dòng, không thêm tệp").isEqualTo(before);
    }

    // ----- vai trò -----

    @Test
    void aCustomerIs403AndLeavesNothingBehind() {
        Response response = submit(Identity.customer(OWNER), RestaurantRequests.validSubmit());

        assertRejectedWithoutTrace(response, 403, "FORBIDDEN");
    }

    @Test
    void anAdminIs403AndLeavesNothingBehind() {
        Response response = submit(Identity.admin(1), RestaurantRequests.validSubmit());

        assertRejectedWithoutTrace(response, 403, "FORBIDDEN");
    }

    @Test
    void aMissingUserIdIs401AndLeavesNothingBehind() {
        Response response = submit(Identity.anonymous(), RestaurantRequests.validSubmit());

        assertRejectedWithoutTrace(response, 401, "UNAUTHENTICATED");
    }
}
