package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.DishImageStorage;
import vn.giaodoan.restaurant.storage.StoredFile;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * US1, FR-014, SC-003, scenario 6 (mẫu {@code SubmitAtomicityTest} của 004): thêm món trọn vẹn hoặc không gì cả. Lỗi giữa
 * chừng (ghi DB, ghi tệp, thư mục ảnh không ghi được, PostgreSQL từ chối dòng, danh mục vừa bị xóa) KHÔNG để lại hàng
 * {@code dishes}, hàng {@code outbox_events}, tệp ảnh hay tệp {@code .part}; phản hồi {@code 500 INTERNAL_ERROR} không lộ
 * đường dẫn; sau đó chủ quán tạo lại được ngay. Lỗi được chèn vào đúng chỗ bằng {@code @MockitoSpyBean} bọc quanh bean thật
 * (phần còn lại chạy thật). Quán và danh mục dựng sẵn nên so với ảnh chụp trước khi gọi, không so với "rỗng".
 */
class DishAtomicityTest extends MenuIntegrationTest {

    private static final String SIMULATED = "mô phỏng: mất kết nối cơ sở dữ liệu";

    @MockitoSpyBean
    DishRepository spiedDishes;

    @MockitoSpyBean
    DishImageStorage storage;

    @MockitoSpyBean
    DishWriter writer;

    private Restaurant approved() {
        return approvedRestaurantOf(OWNER);
    }

    private StoreState snapshot() {
        return StoreState.takeAll(jdbc, documentsDir(), dishImagesDir());
    }

    private void assertInternalErrorWithoutLeak(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(500);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("INTERNAL_ERROR");
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
        assertThat(response.text()).doesNotContain(SIMULATED).doesNotContain(dishImagesDir().toString())
                .doesNotContain(documentsDir().toString()).doesNotContain("Exception").doesNotContain(".part");
    }

    /** Sau khi gỡ lỗi chèn, cùng chủ quán thêm lại được: không còn gì nửa vời chặn. */
    private void assertOwnerCanCreateAfterwards(StoreState before) {
        Mockito.reset(spiedDishes, storage, writer);

        Response retry = addDish(owner(), RestaurantRequests.validDish());

        assertThat(retry.status()).as(retry.text()).isEqualTo(201);
        StoreState after = snapshot();
        assertThat(after.rowCounts().get("dishes")).isEqualTo(before.rowCounts().get("dishes") + 1);
        assertThat(after.rowCounts().get("outbox_events")).isZero();
        assertThat(after.files()).hasSize(before.files().size() + 1);
        assertNoDishImageParts();
        assertImagesMatchRows();
    }

    private Object failDatabase(InvocationOnMock invocation) {
        throw new DataAccessResourceFailureException(SIMULATED);
    }

    // ----- (a) ghi DB thất bại -----

    @Test
    void aFailureSavingTheDishLeavesNoRowNoEventAndNoFile() {
        approved();
        StoreState before = snapshot();
        doAnswer(this::failDatabase).when(spiedDishes).save(any(Dish.class));
        doAnswer(this::failDatabase).when(spiedDishes).saveAndFlush(any(Dish.class));
        doAnswer(this::failDatabase).when(spiedDishes).saveAll(any());
        doAnswer(this::failDatabase).when(spiedDishes).saveAllAndFlush(any());

        Response response = addDish(owner(), RestaurantRequests.validDish());

        assertInternalErrorWithoutLeak(response);
        assertThat(snapshot()).isEqualTo(before);
        verify(storage).store(any(), any());
        assertOwnerCanCreateAfterwards(before);
    }

    // ----- (b) ghi tệp thất bại -----

    @Test
    void aFailureWritingTheImageLeavesNoRowNoEventAndNoFile() {
        approved();
        StoreState before = snapshot();
        doAnswer(invocation -> {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }).when(storage).store(any(), any());

        Response response = addDish(owner(), RestaurantRequests.validDish());

        assertInternalErrorWithoutLeak(response);
        assertThat(snapshot()).isEqualTo(before);
        verify(spiedDishes, never()).saveAndFlush(any(Dish.class));
        assertOwnerCanCreateAfterwards(before);
    }

    // ----- (c) thư mục ảnh không ghi được -----

    @Test
    void anImageDirectoryThatCannotBeWrittenLeavesNothingBehind() throws Exception {
        approved();
        StoreState before = snapshot();
        Path dir = dishImagesDir();
        Files.delete(dir);
        Files.writeString(dir, "tệp chiếm chỗ thư mục kho ảnh");
        Response response;
        try {
            response = addDish(owner(), RestaurantRequests.validDish());
        } finally {
            Files.delete(dir);
            Files.createDirectory(dir);
        }

        assertInternalErrorWithoutLeak(response);
        assertThat(snapshot()).isEqualTo(before);
        assertOwnerCanCreateAfterwards(before);
    }

    // ----- (d) lỗi do chính PostgreSQL -----

    private static final String TRIGGER = "trg_test_fail_dish_insert";
    private static final String TRIGGER_FUNCTION = "test_fail_dish_insert";

    @Test
    void aDatabaseTriggerThatRejectsTheDishRowRollsBackAndDeletesTheNewFile() {
        approved();
        StoreState before = snapshot();
        jdbc.execute("CREATE OR REPLACE FUNCTION " + TRIGGER_FUNCTION + "() RETURNS trigger AS $$ BEGIN "
                + "RAISE EXCEPTION 'mô phỏng: PostgreSQL từ chối dòng món'; END; $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER " + TRIGGER + " BEFORE INSERT ON dishes FOR EACH ROW EXECUTE FUNCTION "
                + TRIGGER_FUNCTION + "()");
        Response response;
        try {
            response = addDish(owner(), RestaurantRequests.validDish());

            assertInternalErrorWithoutLeak(response);
            assertThat(response.text()).doesNotContain("mô phỏng").doesNotContain(TRIGGER);
            assertThat(snapshot()).isEqualTo(before);
            verify(storage).store(any(), any());
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS " + TRIGGER + " ON dishes");
            jdbc.execute("DROP FUNCTION IF EXISTS " + TRIGGER_FUNCTION + "()");
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pg_trigger WHERE tgname = ?", Long.class, TRIGGER))
                .as("trigger tạm đã được gỡ").isZero();
        assertOwnerCanCreateAfterwards(before);
    }

    // ----- (e) danh mục vừa bị xóa giữa lúc kiểm và lúc ghi -----

    @Test
    void aCategoryDeletedBetweenTheCheckAndTheWriteIsAValidationErrorAtCategoryIdAndNothingStays() {
        Restaurant restaurant = approved();
        MenuCategory category = dishes().category(restaurant.getId(), "Món chính", 0);
        StoreState before = snapshot();
        // Sau khi tệp đã ghi và danh mục đã được kiểm, xóa danh mục trước khi giao dịch DB bắt đầu
        doAnswer(invocation -> {
            Object stored = invocation.callRealMethod();
            jdbc.update("DELETE FROM menu_categories WHERE id = ?", category.getId());
            return stored;
        }).when(storage).store(any(), any());

        Response response = addDish(owner(),
                RestaurantRequests.validDish().field("categoryId", Long.toString(category.getId())));

        assertError(response, 400, "VALIDATION_ERROR", "categoryId");
        StoreState after = snapshot();
        assertThat(after.rowCounts().get("dishes")).isEqualTo(before.rowCounts().get("dishes"));
        assertThat(after.rowCounts().get("outbox_events")).isZero();
        assertThat(after.files()).as("tệp đã ghi bị xóa").isEqualTo(before.files());
        verify(storage).store(any(), any());
        assertNoDishImageParts();
    }

    // ----- (g) lỗi TRƯỚC giao dịch, sau khi tệp đã ghi: chỉ lớp dọn của service cứu được -----

    @Test
    void aFailureBeforeTheWriterTransactionDeletesTheFileAlreadyWritten() {
        approved();
        StoreState before = snapshot();
        doThrow(new IllegalStateException(SIMULATED)).when(writer).create(anyLong(), any(), any(), any(), anyLong(),
                any());

        Response response = addDish(owner(), RestaurantRequests.validDish());

        assertInternalErrorWithoutLeak(response);
        verify(storage).store(any(), any());
        verify(writer).create(anyLong(), any(), any(), any(), anyLong(), any());
        assertThat(snapshot()).as("tệp vừa ghi đã bị xóa, bảng dishes không đổi").isEqualTo(before);
        assertNoDishImageParts();
        assertOwnerCanCreateAfterwards(before);
    }

    // ----- (h) DishWriter đứng một mình (không qua MerchantDishService) -----

    private StoredFile writeImage() {
        return storage.store(new ByteArrayInputStream(TestFiles.png()), DetectedType.PNG);
    }

    @Test
    void theWriterAloneDeletesTheFileAfterARollbackCausedByTheCompositeForeignKey() {
        Restaurant mine = approved();
        Restaurant other = approvedRestaurantOf(OTHER_OWNER);
        MenuCategory foreign = dishes().category(other.getId(), "Của quán khác", 0);
        StoreState before = snapshot();
        StoredFile stored = writeImage();
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(stored.key());

        assertThatThrownBy(() -> writer.create(mine.getId(), "Món", null, foreign.getId(), 55_000, stored))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(snapshot()).as("tệp bị xóa sau rollback, bảng không đổi").isEqualTo(before);
        assertNoDishImageParts();
    }

    @Test
    void theWriterAloneDeletesTheFileWhenTheRestaurantIsNoLongerApproved() {
        Restaurant pending = restaurantOf(OWNER, vn.giaodoan.restaurant.restaurant.ApprovalStatus.PENDING);
        StoreState before = snapshot();
        StoredFile stored = writeImage();

        assertThatThrownBy(() -> writer.create(pending.getId(), "Món", null, null, 55_000, stored))
                .isInstanceOf(ApiException.class);

        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void theWriterAloneKeepsTheFileAfterACommit() {
        Restaurant mine = approved();
        StoredFile stored = writeImage();

        Dish created = writer.create(mine.getId(), "Món", null, null, 55_000, stored);

        assertThat(created.getId()).isPositive();
        assertThat(dishRow(created.getId()).get("image_url")).isEqualTo(stored.key());
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(stored.key());
        assertNoDishImageParts();
        assertImagesMatchRows();
    }

    // ----- (f) kiểm toàn bộ trước khi ghi tệp -----

    @ParameterizedTest(name = "dữ liệu sai {0} thì không ghi tệp nào")
    @ValueSource(strings = { "name", "price", "description", "imageMissing", "imagePdf", "imageText", "imageEmpty",
            "imageTooLarge", "category" })
    void anyValidationFailureNeverWritesAFile(String problem) {
        approved();
        StoreState before = snapshot();
        Multipart form = RestaurantRequests.validDish();
        switch (problem) {
            case "name" -> form.replaceField("name", "");
            case "price" -> form.replaceField("price", "abc");
            case "description" -> form.replaceField("description", "d".repeat(1001));
            case "imageMissing" -> form.without("image");
            case "imagePdf" -> form.without("image").file("image", "a.pdf", "application/pdf", TestFiles.pdf());
            case "imageText" -> form.without("image")
                    .file("image", "a.png", "image/png", TestFiles.textPretendingToBePdf());
            case "imageEmpty" -> form.without("image").file("image", "a.png", "image/png", TestFiles.empty());
            case "imageTooLarge" -> form.without("image")
                    .file("image", "a.png", "image/png", TestFiles.png5MiBPlusOne());
            default -> form.field("categoryId", "424242");
        }

        Response response = addDish(owner(), form);

        assertThat(response.status()).as(response.text()).isIn(400, 413);
        verify(storage, never()).store(any(), any());
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void anUnapprovedRestaurantNeverWritesAFileEither() {
        restaurantOf(OWNER, vn.giaodoan.restaurant.restaurant.ApprovalStatus.PENDING);

        Response response = addDish(owner(), RestaurantRequests.validDish());

        assertError(response, 409, "RESTAURANT_STATE_INVALID");
        verify(storage, never()).store(any(), any());
        assertThat(StoreState.filesIn(dishImagesDir())).isEmpty();
    }
}
