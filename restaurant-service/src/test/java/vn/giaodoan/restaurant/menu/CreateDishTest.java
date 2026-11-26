package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US1, đường 7 ({@code POST /restaurants/me/dishes}; contracts/menu-api.md mục 2; FR-012 đến FR-015, scenario 1 và 3).
 * PostgreSQL thật, Tomcat thật, kho ảnh là thư mục tạm thật. Thứ tự kiểm (mục 2): trường chữ và sự có mặt của {@code image}
 * (400) → kích thước ảnh (413) → loại ảnh theo NỘI DUNG (400) → quán và danh mục → ghi tệp → giao dịch DB.
 */
class CreateDishTest extends MenuIntegrationTest {

    private static final String FILE_KEY = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg)";

    private Restaurant approved() {
        return approvedRestaurantOf(OWNER);
    }

    private Multipart dish() {
        return RestaurantRequests.validDish();
    }

    /** Không món, không tệp (kể cả {@code .part}), không sự kiện. */
    private void assertNothingCreated() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dishes", Long.class)).as("số món").isZero();
        assertThat(StoreState.filesIn(dishImagesDir())).as("tệp trong kho ảnh").isEmpty();
        assertThat(outboxCount()).isZero();
    }

    private void assertRejected(Multipart form, String... fields) {
        Response response = addDish(owner(), form);
        assertError(response, 400, "VALIDATION_ERROR", fields);
        assertNothingCreated();
    }

    // ----- thành công -----

    @Test
    void aValidPngDishIsCreatedPendingAndAvailableWithTheFixedFirstValues() {
        Restaurant restaurant = approved();

        Response response = addDish(owner(), dish());

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        JsonNode view = response.json();
        assertThat(view.get("id").asLong()).isPositive();
        assertThat(view.get("version").asInt()).isZero();
        assertThat(view.get("restaurantId").asLong()).isEqualTo(restaurant.getId());
        assertThat(view.get("name").asString()).isEqualTo("Bún bò Huế");
        assertThat(view.get("description").asString()).isEqualTo("Nước dùng đậm, chả cua, giò heo");
        assertThat(view.get("price").asLong()).isEqualTo(55_000);
        assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(view.get("available").asBoolean()).isTrue();
        assertThat(view.get("categoryId").isNull()).isTrue();
        assertThat(view.get("categoryName").isNull()).isTrue();
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("reviewedBy").isNull()).isTrue();
        assertThat(view.get("reviewedAt").isNull()).isTrue();
        assertThat(view.get("submittedAt").asString()).isEqualTo(view.get("createdAt").asString())
                .isEqualTo(view.get("updatedAt").asString());
        assertThat(propertyNames(view)).doesNotContain("imageKey", "imageUrl", "image_url", "image");
    }

    @Test
    void theRowHasSubmittedAtNotResubmittedAndARelativeKeyOfExactlyOneStoredPng() throws Exception {
        approved();

        long id = createDish(owner(), dish()).get("id").asLong();

        var row = dishRow(id);
        assertThat(row.get("submitted_at")).isNotNull();
        assertThat(row.get("resubmitted")).isEqualTo(false);
        assertThat(row.get("approval_status")).isEqualTo("PENDING");
        assertThat(row.get("deleted_at")).isNull();
        String key = (String) row.get("image_url");
        assertThat(key).matches(FILE_KEY).endsWith(".png");
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(key);
        assertThat(Files.readAllBytes(dishImagesDir().resolve(key))).isEqualTo(TestFiles.png());
        assertThat(outboxCount()).as("tạo món không ghi sự kiện").isZero();
        assertThat(dishOutboxRows()).isEmpty();
        assertNoDishImageParts();
        assertImagesMatchRows();
    }

    @Test
    void aValidJpegDishIsStoredWithAJpgKey() {
        approved();
        Multipart form = dish().without("image").file("image", "mon.jpg", "image/jpeg", TestFiles.jpeg());

        long id = createDish(owner(), form).get("id").asLong();

        String key = (String) dishRow(id).get("image_url");
        assertThat(key).matches(FILE_KEY).endsWith(".jpg");
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(key);
    }

    @Test
    void submittedAtEqualsCreatedAtInTheDatabaseToo() {
        approved();

        long id = createDish(owner(), dish()).get("id").asLong();

        var row = dishRow(id);
        assertThat(instant(row.get("submitted_at"))).isEqualTo(instant(row.get("created_at")))
                .isEqualTo(instant(row.get("updated_at")));
    }

    @ParameterizedTest(name = "mô tả \"{0}\" thành null")
    @ValueSource(strings = { "", "   ", "\t\n" })
    void aBlankDescriptionBecomesNull(String description) {
        approved();

        JsonNode view = createDish(owner(), dish().replaceField("description", description));

        assertThat(view.get("description").isNull()).isTrue();
        assertThat(dishRow(view.get("id").asLong()).get("description")).isNull();
    }

    @Test
    void aDishWithoutADescriptionPartIsAccepted() {
        approved();

        JsonNode view = createDish(owner(), dish().without("description"));

        assertThat(view.get("description").isNull()).isTrue();
    }

    @Test
    void textFieldsAreTrimmedAtBothEnds() {
        approved();

        JsonNode view = createDish(owner(),
                dish().replaceField("name", "  Bún bò Huế \t").replaceField("description", "  Ngon  "));

        assertThat(view.get("name").asString()).isEqualTo("Bún bò Huế");
        assertThat(view.get("description").asString()).isEqualTo("Ngon");
    }

    @Test
    void aDishWithAnOwnCategoryReturnsTheCategoryNameAndOneWithoutReturnsNull() {
        Restaurant restaurant = approved();
        MenuCategory category = dishes().category(restaurant.getId(), "Món chính", 0);

        JsonNode with = createDish(owner(), dish().field("categoryId", Long.toString(category.getId())));
        JsonNode without = createDish(owner(), dish());

        assertThat(with.get("categoryId").asLong()).isEqualTo(category.getId());
        assertThat(with.get("categoryName").asString()).isEqualTo("Món chính");
        assertThat(without.get("categoryId").isNull()).isTrue();
        assertThat(without.get("categoryName").isNull()).isTrue();
        assertThat(dishRow(with.get("id").asLong()).get("category_id")).isEqualTo(category.getId());
    }

    @Test
    void aFakeRestaurantIdOrOwnerIdInTheFormIsIgnored() {
        Restaurant mine = approved();
        Restaurant other = approvedRestaurantOf(OTHER_OWNER);

        JsonNode view = createDish(owner(), dish().field("restaurantId", Long.toString(other.getId()))
                .field("ownerId", Long.toString(OTHER_OWNER)));

        assertThat(view.get("restaurantId").asLong()).isEqualTo(mine.getId());
    }

    // ----- giới hạn của từng trường chữ -----

    @Test
    void nameOf150CharactersIsAcceptedAndOf151IsRejected() {
        approved();
        assertThat(addDish(owner(), dish().replaceField("name", "a".repeat(150))).status()).isEqualTo(201);

        Response tooLong = addDish(owner(), dish().replaceField("name", "a".repeat(151)));

        assertError(tooLong, 400, "VALIDATION_ERROR", "name");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dishes", Long.class)).isEqualTo(1);
    }

    @ParameterizedTest(name = "tên \"{0}\" bị từ chối")
    @ValueSource(strings = { "", "   ", "\t" })
    void aBlankNameIsRejected(String name) {
        approved();

        assertRejected(dish().replaceField("name", name), "name");
    }

    @Test
    void aMissingNameIsRejected() {
        approved();

        assertRejected(dish().without("name"), "name");
    }

    @Test
    void descriptionOf1000CharactersIsAcceptedAndOf1001IsRejected() {
        approved();
        assertThat(addDish(owner(), dish().replaceField("description", "d".repeat(1000))).status()).isEqualTo(201);

        Response tooLong = addDish(owner(), dish().replaceField("description", "d".repeat(1001)));

        assertError(tooLong, 400, "VALIDATION_ERROR", "description");
    }

    @Test
    void priceOfTenMillionIsAcceptedAndOneIsTheSmallest() {
        approved();

        assertThat(addDish(owner(), dish().replaceField("price", "10000000")).status()).isEqualTo(201);
        assertThat(addDish(owner(), dish().replaceField("price", "1")).status()).isEqualTo(201);
    }

    @ParameterizedTest(name = "giá \"{0}\" bị từ chối")
    @ValueSource(strings = { "0", "-5", "abc", "1.5", "1,5", "10000001", "99999999999999999999", "", " ", "5 000",
            "+5000" })
    void invalidPricesAreRejected(String price) {
        approved();

        assertRejected(dish().replaceField("price", price), "price");
    }

    @Test
    void aMissingPriceIsRejected() {
        approved();

        assertRejected(dish().without("price"), "price");
    }

    @Test
    void severalBadTextFieldsAreAllReportedTogether() {
        approved();

        assertRejected(dish().replaceField("name", "").replaceField("price", "abc")
                .replaceField("description", "d".repeat(1001)), "name", "price", "description");
    }

    // ----- danh mục -----

    @Test
    void aCategoryOfAnotherRestaurantIsAValidationErrorAtCategoryIdNotA404() {
        approved();
        Restaurant other = approvedRestaurantOf(OTHER_OWNER);
        MenuCategory foreign = dishes().category(other.getId(), "Món của quán khác", 0);

        assertRejected(dish().field("categoryId", Long.toString(foreign.getId())), "categoryId");
    }

    @ParameterizedTest(name = "categoryId \"{0}\" bị từ chối")
    @ValueSource(strings = { "999999", "abc", "-1", "0", "1.5", "99999999999999999999" })
    void anUnknownOrMalformedCategoryIdIsAValidationErrorAtCategoryId(String categoryId) {
        approved();

        assertRejected(dish().field("categoryId", categoryId), "categoryId");
    }

    // ----- ảnh: có mặt, loại theo nội dung thật, rỗng -----

    @Test
    void aMissingImageIsRejectedAtImage() {
        approved();

        assertRejected(dish().without("image"), "image");
    }

    @Test
    void aPdfIsNotAnImageEvenThoughTheDetectorKnowsIt() {
        approved();

        assertRejected(dish().without("image").file("image", "mon.pdf", "application/pdf", TestFiles.pdf()), "image");
    }

    @Test
    void aTextFileNamedPngWithAPngContentTypeIsRejected() {
        approved();

        assertRejected(dish().without("image")
                .file("image", "mon.png", "image/png", TestFiles.textPretendingToBePdf()), "image");
    }

    @Test
    void anEmptyImageIsRejected() {
        approved();

        assertRejected(dish().without("image").file("image", "mon.png", "image/png", TestFiles.empty()), "image");
    }

    @Test
    void aPngBodyDeclaredAsJpegIsRejectedBecauseTheDeclarationContradictsTheContent() {
        approved();

        assertRejected(dish().without("image").file("image", "mon.jpg", "image/jpeg", TestFiles.png()), "image");
    }

    @Test
    void aJpegBodyDeclaredAsPngIsRejectedBecauseTheDeclarationContradictsTheContent() {
        approved();

        assertRejected(dish().without("image").file("image", "mon.png", "image/png", TestFiles.jpeg()), "image");
    }

    @Test
    void theTypeComesFromTheContentNotFromTheFileNameOrTheContentType() {
        approved();
        // PNG thật, tên .txt và loại chung chung: nhận, lưu với đuôi .png do hệ thống chọn
        Multipart pngNamedTxt = dish().without("image").file("image", "anh.txt", "application/octet-stream",
                TestFiles.png());
        // JPEG thật, tên .png: loại khai báo không có (rỗng) nên nhận theo nội dung, lưu .jpg
        Multipart jpegNamedPng = dish().without("image").file("image", "anh.png", "application/octet-stream",
                TestFiles.jpeg());

        String pngKey = (String) dishRow(createDish(owner(), pngNamedTxt).get("id").asLong()).get("image_url");
        String jpgKey = (String) dishRow(createDish(owner(), jpegNamedPng).get("id").asLong()).get("image_url");

        assertThat(pngKey).matches(FILE_KEY).endsWith(".png");
        assertThat(jpgKey).matches(FILE_KEY).endsWith(".jpg");
        assertThat(pngKey).doesNotContain("anh").doesNotContain("txt");
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactlyInAnyOrder(pngKey, jpgKey);
    }

    @Test
    void theOriginalFileNameIsNotStoredAnywhere() {
        approved();
        Multipart form = dish().without("image").file("image", "ten-goc-rieng-tu.png", "image/png", TestFiles.png());

        long id = createDish(owner(), form).get("id").asLong();

        assertThat(dishRow(id).values().stream().map(String::valueOf)).noneMatch(v -> v.contains("ten-goc-rieng-tu"));
        assertThat(StoreState.filesIn(dishImagesDir())).noneMatch(name -> name.contains("ten-goc-rieng-tu"));
    }

    // ----- kích thước ảnh -----

    @Test
    void anImageOfExactly5MiBIsAcceptedAndStoredWholeAndOneByteMoreIs413AtImage() throws Exception {
        approved();
        Multipart exact = dish().without("image").file("image", "lon.png", "image/png", TestFiles.png5MiB());

        long id = createDish(owner(), exact).get("id").asLong();

        Path stored = dishImagesDir().resolve((String) dishRow(id).get("image_url"));
        assertThat(Files.size(stored)).isEqualTo(5_242_880L);

        Multipart over = dish().without("image").file("image", "lon.png", "image/png", TestFiles.png5MiBPlusOne());
        Response response = addDish(owner(), over);

        assertError(response, 413, "PAYLOAD_TOO_LARGE", "image");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dishes", Long.class)).isEqualTo(1);
        assertThat(StoreState.filesIn(dishImagesDir())).hasSize(1).noneMatch(name -> name.endsWith(".part"));
        assertNoDishImageParts();
    }

    // ----- thứ tự kiểm lỗi (contracts/menu-api.md mục 2) -----

    @Test
    void aMissingImageIsReportedTogetherWithBadTextFieldsInTheFirstStage() {
        approved();

        assertRejected(dish().without("image").replaceField("name", ""), "name", "image");
    }

    @Test
    void sizeIsCheckedBeforeTypeSoAnOversizedNonImageIs413NotAValidationError() {
        approved();
        byte[] bigText = TestFiles.padded(new byte[] { 'x' }, 5 * TestFiles.MIB + 1);

        Response response = addDish(owner(),
                dish().without("image").file("image", "lon.png", "image/png", bigText));

        assertError(response, 413, "PAYLOAD_TOO_LARGE", "image");
        assertNothingCreated();
    }

    @Test
    void anOversizedPdfIs413NotARejectionOfItsType() {
        approved();
        byte[] bigPdf = TestFiles.largePdf(5 * TestFiles.MIB + 1);

        Response response = addDish(owner(),
                dish().without("image").file("image", "lon.pdf", "application/pdf", bigPdf));

        assertError(response, 413, "PAYLOAD_TOO_LARGE", "image");
        assertNothingCreated();
    }

    @Test
    void textFieldErrorsComeBeforeTheImageSizeError() {
        approved();
        Multipart form = dish().without("image").replaceField("name", "")
                .file("image", "lon.png", "image/png", TestFiles.png5MiBPlusOne());

        assertRejected(form, "name");
    }

    @Test
    void theImageTypeIsCheckedBeforeTheCategorySoOnlyImageIsReported() {
        approved();
        Restaurant other = approvedRestaurantOf(OTHER_OWNER);
        MenuCategory foreign = dishes().category(other.getId(), "Của quán khác", 0);
        Multipart form = dish().without("image").file("image", "mon.pdf", "application/pdf", TestFiles.pdf())
                .field("categoryId", Long.toString(foreign.getId()));

        assertRejected(form, "image");
    }

    @Test
    void validationComesBeforeTheRestaurantStateSoAnOversizedImageOnAPendingRestaurantIs413Not409() {
        restaurantOf(OWNER, ApprovalStatus.PENDING);
        Multipart form = dish().without("image").file("image", "lon.png", "image/png", TestFiles.png5MiBPlusOne());

        assertError(addDish(owner(), form), 413, "PAYLOAD_TOO_LARGE", "image");
        assertNothingCreated();
    }

    // ----- kiểu nội dung -----

    @Test
    void aNonMultipartBodyIs415() {
        approved();

        Response response = postJson(MENU_DISHES, owner(), "{\"name\":\"Bún bò\",\"price\":55000}");

        assertError(response, 415, "UNSUPPORTED_MEDIA_TYPE");
        assertNothingCreated();
    }

    @Test
    void twoValidDishesGetDifferentIdsAndDifferentImageKeys() {
        approved();

        long first = createDish(owner(), dish()).get("id").asLong();
        long second = createDish(owner(), dish()).get("id").asLong();

        assertThat(first).isNotEqualTo(second);
        List<String> keys = jdbc.queryForList("SELECT image_url FROM dishes ORDER BY id", String.class);
        assertThat(keys).doesNotHaveDuplicates().hasSize(2);
        assertImagesMatchRows();
    }
}
