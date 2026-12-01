package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.DishImageStorage;
import vn.giaodoan.restaurant.storage.StoredFile;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * US3, đường 9 ({@code PUT /restaurants/me/dishes/{dishId}} multipart; contracts/menu-api.md mục 4; data-model.md mục 5;
 * FR-018, FR-019, FR-021, FR-022, SC-003, SC-004, D32; scenario 1 đến 6). Thứ tự kiểm: dữ liệu và ảnh (400, 413) → quán →
 * món (404) → {@code version} ({@code STALE_VERSION}) → trạng thái ({@code DISH_LOCKED}, {@code DISH_REMOVED}) → không
 * thay đổi. Ảnh mới ghi TRƯỚC giao dịch phải bị xóa trên mọi nhánh lỗi; ảnh cũ chỉ bị xóa SAU khi giao dịch commit.
 */
class EditDishTest extends MenuIntegrationTest {

    private static final Instant OLD = Instant.parse("2026-11-20T08:00:00Z");
    private static final String SIMULATED = "mô phỏng: lỗi khi sửa món";

    @MockitoSpyBean
    DishRepository spiedDishes;

    @MockitoSpyBean
    DishImageStorage storage;

    @MockitoSpyBean
    DishWriter writer;

    @Autowired
    PlatformTransactionManager transactions;

    private long restaurantId;

    private long restaurant() {
        restaurantId = approvedRestaurantOf(OWNER).getId();
        return restaurantId;
    }

    /** Món cũ (gửi từ lâu) ở trạng thái cho trước, của quán {@code OWNER}. */
    private Dish dishIn(DishStatus status) {
        return dishes().dish(restaurant()).name("Bún bò").description("Mô tả cũ").submittedAt(OLD).status(status)
                .create();
    }

    private static Multipart form(long version, String name, String description) {
        Multipart form = new Multipart().field("version", Long.toString(version)).field("name", name);
        if (description != null) {
            form.field("description", description);
        }
        return form;
    }

    private static Multipart changed(long version) {
        return form(version, "Bún bò đặc biệt", "Mô tả mới");
    }

    private static Multipart withJpeg(Multipart form) {
        return form.file("image", "moi.jpg", "image/jpeg", TestFiles.jpeg());
    }

    private Response edit(long dishId, Multipart form) {
        return putMultipart(dishUrl(dishId), owner(), form);
    }

    private JsonNode edited(long dishId, Multipart form) {
        Response response = edit(dishId, form);
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private StoreState snapshot() {
        return StoreState.takeAll(jdbc, documentsDir(), dishImagesDir());
    }

    /** Bị từ chối: dòng món không đổi, kho tệp không đổi, không {@code .part}, ảnh khớp bản ghi. */
    private void assertRejectedAndUntouched(Dish dish, Response response, Map<String, Object> row, StoreState before,
            int status, String code, String... fields) {
        assertError(response, status, code, fields);
        assertThat(dishRow(dish.getId())).as("dòng món không đổi").isEqualTo(row);
        assertThat(snapshot()).as("bảng và tệp không đổi").isEqualTo(before);
        assertImagesMatchRows();
        assertNoDishImageParts();
    }

    // ----- ma trận của đường sửa nội dung -----

    @ParameterizedTest(name = "sửa nội dung món {0} → {1} {2}")
    @CsvSource({ "PENDING,409,DISH_LOCKED", "APPROVED,200,PENDING", "REJECTED,200,PENDING",
            "REMOVED,409,DISH_REMOVED" })
    void theEditMatrixFollowsTheDataModel(DishStatus status, int http, String outcome) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();

        Response response = edit(dish.getId(), changed(0));

        if (http == 200) {
            assertThat(response.status()).as(response.text()).isEqualTo(200);
            assertThat(response.json().get("approvalStatus").asString()).isEqualTo(outcome);
            assertThat(dishRow(dish.getId()).get("approval_status")).isEqualTo(outcome);
        } else {
            assertRejectedAndUntouched(dish, response, row, before, http, outcome);
        }
    }

    @Test
    void theLockedAndRemovedMessagesSayWhy() {
        long rid = restaurant();
        Dish pending = dishes().dish(rid).status(DishStatus.PENDING).create();
        Dish removed = dishes().dish(rid).status(DishStatus.REMOVED).create();

        assertThat(edit(pending.getId(), changed(0)).json().get("message").asString())
                .isEqualTo("Món đang chờ duyệt, chưa sửa được");
        assertThat(edit(removed.getId(), changed(0)).json().get("message").asString())
                .isEqualTo("Món đã bị gỡ, không sửa được; hãy tạo món mới");
    }

    // ----- gửi lại -----

    @ParameterizedTest(name = "món {0} sửa xong về PENDING, gửi lại, lý do cũ bị xóa")
    @EnumSource(value = DishStatus.class, names = { "APPROVED", "REJECTED" })
    void anEditedDishGoesBackToPendingAsAResubmissionWithTheOldReviewCleared(DishStatus status) {
        Dish dish = dishIn(status);
        Instant before = Instant.now().minusSeconds(5);

        JsonNode view = edited(dish.getId(), changed(0));

        assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(view.get("name").asString()).isEqualTo("Bún bò đặc biệt");
        assertThat(view.get("description").asString()).isEqualTo("Mô tả mới");
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("reviewedBy").isNull()).isTrue();
        assertThat(view.get("reviewedAt").isNull()).isTrue();
        assertThat(view.get("version").asInt()).isEqualTo(1);
        assertThat(Instant.parse(view.get("submittedAt").asString())).isAfter(before);

        Map<String, Object> row = dishRow(dish.getId());
        assertThat(row.get("approval_status")).isEqualTo("PENDING");
        assertThat(row.get("resubmitted")).isEqualTo(true);
        assertThat(row.get("review_note")).isNull();
        assertThat(row.get("reviewed_by")).isNull();
        assertThat(row.get("reviewed_at")).isNull();
        assertThat(submittedAtOf(dish.getId())).isAfter(before)
                .isEqualTo(Instant.parse(view.get("submittedAt").asString()));
        assertThat(instant(row.get("created_at"))).isEqualTo(OLD);
        assertThat(outboxCount()).as("sửa món không ghi sự kiện").isZero();
    }

    @Test
    void aResubmittedDishGoesToTheEndOfTheQueueAsAResubmission() {
        Dish dish = dishIn(DishStatus.REJECTED);
        Dish waiting = dishes().dish(restaurantId).submittedAt(OLD.plusSeconds(3600)).create();

        edited(dish.getId(), changed(0));

        JsonNode content = get(ADMIN_DISHES + "/pending", admin()).json().get("content");
        assertThat(content.get(0).get("id").asLong()).isEqualTo(waiting.getId());
        assertThat(content.get(1).get("id").asLong()).isEqualTo(dish.getId());
        assertThat(content.get(1).get("requestType").asString()).isEqualTo("RESUBMISSION");
    }

    @Test
    void thePublicImageOfAnApprovedDishIs404RightAfterTheEdit() {
        Dish dish = dishIn(DishStatus.APPROVED);
        String url = "/dishes/" + dish.getId() + "/image";
        String etag = "\"" + dish.getImageKey() + "\"";
        assertThat(get(url, Identity.anonymous()).status()).isEqualTo(200);

        edited(dish.getId(), form(0, "Tên khác", "Mô tả cũ"));

        assertError(get(url, Identity.anonymous()), 404, "DISH_NOT_FOUND");
        assertError(getWith(url, Identity.anonymous(), "If-None-Match", etag), 404, "DISH_NOT_FOUND");
    }

    @Test
    void changingOnlyTheDescriptionIsAChange() {
        Dish dish = dishIn(DishStatus.APPROVED);

        assertThat(edited(dish.getId(), form(0, "Bún bò", "Khác")).get("approvalStatus").asString())
                .isEqualTo("PENDING");
    }

    @Test
    void anEditKeepsThePriceTheCategoryAndTheSoldOutFlagAndIgnoresExtraFields() {
        long rid = restaurant();
        MenuCategory category = dishes().category(rid, "Món chính", 0);
        Dish dish = dishes().dish(rid).price(55_000).category(category).available(false).status(DishStatus.APPROVED)
                .create();

        JsonNode view = edited(dish.getId(),
                changed(0).field("price", "1").field("categoryId", "999").field("available", "true"));

        assertThat(view.get("price").asLong()).isEqualTo(55_000);
        assertThat(view.get("categoryId").asLong()).isEqualTo(category.getId());
        assertThat(view.get("categoryName").asString()).isEqualTo("Món chính");
        assertThat(view.get("available").asBoolean()).isFalse();
    }

    @ParameterizedTest(name = "mô tả \"{0}\" bị xóa")
    @ValueSource(strings = { "", "   " })
    void aBlankDescriptionDeletesIt(String description) {
        Dish dish = dishIn(DishStatus.REJECTED);

        JsonNode view = edited(dish.getId(), form(0, "Bún bò", description));

        assertThat(view.get("description").isNull()).isTrue();
        assertThat(dishRow(dish.getId()).get("description")).isNull();
    }

    @Test
    void anAbsentDescriptionDeletesItBecauseTheEditReplacesEverything() {
        Dish dish = dishIn(DishStatus.REJECTED);

        JsonNode view = edited(dish.getId(), form(0, "Bún bò", null));

        assertThat(view.get("description").isNull()).isTrue();
        assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
    }

    // ----- không thay đổi (D32) -----

    @ParameterizedTest(name = "không đổi gì trên món {0}: 200, giữ nguyên")
    @EnumSource(value = DishStatus.class, names = { "APPROVED", "REJECTED" })
    void anUnchangedEditChangesNothing(DishStatus status) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();

        JsonNode view = edited(dish.getId(), form(0, "  Bún bò  ", " Mô tả cũ "));

        assertThat(view.get("approvalStatus").asString()).isEqualTo(status.name());
        assertThat(view.get("version").asInt()).isZero();
        assertThat(Instant.parse(view.get("submittedAt").asString())).isEqualTo(OLD);
        assertThat(dishRow(dish.getId())).as("kể cả updated_at, reviewed_at, resubmitted").isEqualTo(row);
        assertThat(snapshot()).isEqualTo(before);
        verify(storage, never()).store(any(), any());
    }

    @Test
    void anAbsentDescriptionOnADishWithoutOneIsUnchanged() {
        Dish dish = dishes().dish(restaurant()).name("Bún bò").description(null).status(DishStatus.APPROVED)
                .create();

        JsonNode view = edited(dish.getId(), form(0, "Bún bò", null));

        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("version").asInt()).isZero();
    }

    // ----- ảnh mới -----

    @Test
    void aNewImageReplacesTheOldOneWhichIsDeletedAfterTheSave() throws Exception {
        Dish dish = dishIn(DishStatus.APPROVED);
        String oldKey = dish.getImageKey();

        edited(dish.getId(), withJpeg(form(0, "Bún bò", "Mô tả cũ")));

        String newKey = (String) dishRow(dish.getId()).get("image_url");
        assertThat(newKey).isNotEqualTo(oldKey).endsWith(".jpg");
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(newKey);
        assertThat(Files.readAllBytes(dishImagesDir().resolve(newKey))).isEqualTo(TestFiles.jpeg());
        assertThat(get(dishUrl(dish.getId()) + "/image", owner()).body()).isEqualTo(TestFiles.jpeg());
        assertImagesMatchRows();
        assertNoDishImageParts();
    }

    @Test
    void sendingAnImageAlwaysCountsAsAChangeEvenWhenTheBytesAreTheSame() {
        Dish dish = dishIn(DishStatus.APPROVED);

        JsonNode view = edited(dish.getId(),
                form(0, "Bún bò", "Mô tả cũ").file("image", "cu.png", "image/png", TestFiles.png()));

        assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(view.get("version").asInt()).isEqualTo(1);
        assertThat(dishRow(dish.getId()).get("image_url")).isNotEqualTo(dish.getImageKey());
        assertImagesMatchRows();
    }

    // ----- version -----

    @ParameterizedTest(name = "version cũ trên món {0} là STALE_VERSION, kiểm trước trạng thái")
    @EnumSource(DishStatus.class)
    void aStaleVersionIsCheckedBeforeTheState(DishStatus status) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();

        Response response = edit(dish.getId(), changed(7));

        assertRejectedAndUntouched(dish, response, row, before, 409, "STALE_VERSION");
    }

    @Test
    void aStaleVersionIsCheckedBeforeTheNoChangeShortcut() {
        Dish dish = dishIn(DishStatus.APPROVED);

        assertError(edit(dish.getId(), form(5, "Bún bò", "Mô tả cũ")), 409, "STALE_VERSION");
    }

    @Test
    void theSecondEditWithTheSameVersionIsStale() {
        Dish dish = dishIn(DishStatus.APPROVED);
        edited(dish.getId(), changed(0));

        Response second = edit(dish.getId(), form(0, "Tên của tab thứ hai", "x"));

        assertError(second, 409, "STALE_VERSION");
        assertThat(second.json().get("message").asString()).isEqualTo("Dữ liệu đã thay đổi, hãy mở lại món");
        assertThat(dishRow(dish.getId()).get("name")).isEqualTo("Bún bò đặc biệt");
    }

    @ParameterizedTest(name = "version \"{0}\" bị từ chối tại version")
    @ValueSource(strings = { "", " ", "abc", "-1", "1.5", "99999999999999999999" })
    void aMalformedVersionIs400(String version) {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();

        Response response = edit(dish.getId(), changed(0).replaceField("version", version));

        assertRejectedAndUntouched(dish, response, row, before, 400, "VALIDATION_ERROR", "version");
    }

    @Test
    void aMissingVersionIs400() {
        Dish dish = dishIn(DishStatus.APPROVED);

        assertError(edit(dish.getId(), changed(0).without("version")), 400, "VALIDATION_ERROR", "version");
    }

    // ----- dữ liệu sai -----

    @ParameterizedTest(name = "dữ liệu sai: {0}")
    @CsvSource({ "nameEmpty,400,name", "nameTooLong,400,name", "nameMissing,400,name",
            "descriptionTooLong,400,description", "imagePdf,400,image", "imageText,400,image",
            "imageEmpty,400,image", "imageContradiction,400,image", "imageTooLarge,413,image" })
    void invalidDataIsReportedPerFieldAndTheDishAndTheOldImageStay(String problem, int http, String field) {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();
        Multipart form = changed(0);
        switch (problem) {
            case "nameEmpty" -> form.replaceField("name", "  ");
            case "nameTooLong" -> form.replaceField("name", "a".repeat(151));
            case "nameMissing" -> form.without("name");
            case "descriptionTooLong" -> form.replaceField("description", "d".repeat(1001));
            case "imagePdf" -> form.file("image", "a.pdf", "application/pdf", TestFiles.pdf());
            case "imageText" -> form.file("image", "a.png", "image/png", TestFiles.textPretendingToBePdf());
            case "imageEmpty" -> form.file("image", "a.png", "image/png", TestFiles.empty());
            case "imageContradiction" -> form.file("image", "a.jpg", "image/jpeg", TestFiles.png());
            default -> form.file("image", "a.png", "image/png", TestFiles.png5MiBPlusOne());
        }

        Response response = edit(dish.getId(), form);

        String code = http == 413 ? "PAYLOAD_TOO_LARGE" : "VALIDATION_ERROR";
        assertRejectedAndUntouched(dish, response, row, before, http, code, field);
        verify(storage, never()).store(any(), any());
    }

    @Test
    void aNameOf150CharactersAndAnImageOfExactly5MiBAreAccepted() {
        Dish dish = dishIn(DishStatus.APPROVED);

        edited(dish.getId(), form(0, "a".repeat(150), "x").file("image", "a.png", "image/png", TestFiles.png5MiB()));

        assertImagesMatchRows();
    }

    @Test
    void invalidDataIsCheckedBeforeAnyQuery() {
        restaurantOf(OWNER, ApprovalStatus.PENDING);

        assertError(edit(987_654_321L, changed(0).replaceField("name", "")), 400, "VALIDATION_ERROR", "name");
        assertError(edit(987_654_321L, changed(0).file("image", "a.png", "image/png", TestFiles.png5MiBPlusOne())),
                413, "PAYLOAD_TOO_LARGE", "image");
    }

    // ----- không tìm thấy, điều kiện chung, vai trò -----

    @Test
    void aDishOfAnotherOwnerADeletedOrAnUnknownDishIs404AndNoFileStays() {
        long rid = restaurant();
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        Dish foreign = dishes().dish(other).status(DishStatus.APPROVED).create();
        Dish deleted = dishes().dish(rid).status(DishStatus.APPROVED).deleted(Instant.now()).create();
        StoreState before = snapshot();
        Map<String, Object> foreignRow = dishRow(foreign.getId());
        Map<String, Object> deletedRow = dishRow(deleted.getId());

        for (long id : new long[] { foreign.getId(), deleted.getId(), 987_654_321L }) {
            assertError(edit(id, withJpeg(changed(0))), 404, "DISH_NOT_FOUND");
            assertError(edit(id, changed(0)), 404, "DISH_NOT_FOUND");
        }
        assertError(putMultipart(MENU_DISHES + "/abc", owner(), withJpeg(changed(0))), 404, "DISH_NOT_FOUND");

        assertThat(snapshot()).isEqualTo(before);
        assertThat(dishRow(foreign.getId())).isEqualTo(foreignRow);
        assertThat(dishRow(deleted.getId())).isEqualTo(deletedRow);
        assertImagesMatchRows();
        assertNoDishImageParts();
    }

    @Test
    void anUnapprovedOrMissingRestaurantIsBlockedAndWritesNoFile() {
        assertError(edit(1, withJpeg(changed(0))), 404, "RESTAURANT_NOT_FOUND");
        restaurantOf(OWNER, ApprovalStatus.REJECTED);

        assertError(edit(1, withJpeg(changed(0))), 409, "RESTAURANT_STATE_INVALID");

        verify(storage, never()).store(any(), any());
    }

    @Test
    void otherRolesAreBlocked() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());

        assertError(putMultipart(dishUrl(dish.getId()), admin(), changed(0)), 403, "FORBIDDEN");
        assertError(putMultipart(dishUrl(dish.getId()), Identity.customer(OWNER), changed(0)), 403, "FORBIDDEN");
        assertError(putMultipart(dishUrl(dish.getId()), Identity.anonymous(), changed(0)), 401, "UNAUTHENTICATED");
        assertThat(dishRow(dish.getId())).isEqualTo(row);
    }

    // ----- gửi kèm ảnh vào món không sửa được: ảnh mới đã ghi phải bị xóa -----

    @ParameterizedTest(name = "ảnh mới gửi vào món {0} với version {1} → {2}, ảnh mới bị xóa")
    @CsvSource({ "PENDING,0,DISH_LOCKED", "REMOVED,0,DISH_REMOVED", "APPROVED,7,STALE_VERSION",
            "REJECTED,7,STALE_VERSION" })
    void aNewImageSentToARefusedEditIsDeletedAndTheOldOneStays(DishStatus status, long version, String code) {
        Dish dish = dishIn(status);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();

        Response response = edit(dish.getId(), withJpeg(changed(version)));

        assertRejectedAndUntouched(dish, response, row, before, 409, code);
        verify(storage).store(any(), any());
        assertThat(dishRow(dish.getId()).get("image_url")).isEqualTo(dish.getImageKey());
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(dish.getImageKey());
    }

    // ----- lỗi giữa chừng (SC-003) -----

    private void assertInternalErrorAndNothingChanged(Dish dish, Response response, Map<String, Object> row,
            StoreState before) {
        assertRejectedAndUntouched(dish, response, row, before, 500, "INTERNAL_ERROR");
        assertThat(response.text()).doesNotContain("mô phỏng").doesNotContain(dishImagesDir().toString())
                .doesNotContain("Exception");
        assertThat(StoreState.filesIn(dishImagesDir())).as("ảnh cũ còn, ảnh mới bị xóa")
                .containsExactly(dish.getImageKey());
    }

    private void assertOwnerCanEditAfterwards(Dish dish) {
        Mockito.reset(spiedDishes, storage, writer);
        edited(dish.getId(), withJpeg(changed(0)));
        assertImagesMatchRows();
        assertNoDishImageParts();
    }

    @Test
    void aFailureSavingTheEditLeavesTheOldImageAndDeletesTheNewOne() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();
        doThrow(new DataAccessResourceFailureException(SIMULATED)).when(spiedDishes).saveAndFlush(any(Dish.class));
        doThrow(new DataAccessResourceFailureException(SIMULATED)).when(spiedDishes).save(any(Dish.class));

        Response response = edit(dish.getId(), withJpeg(changed(0)));

        assertInternalErrorAndNothingChanged(dish, response, row, before);
        verify(storage).store(any(), any());
        assertOwnerCanEditAfterwards(dish);
    }

    @Test
    void aDatabaseErrorAtCommitTimeKeepsTheOldImageAndDeletesTheNewOne() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();
        // trigger hoãn: lệnh UPDATE chạy được, lỗi chỉ xảy ra khi COMMIT
        jdbc.execute("CREATE OR REPLACE FUNCTION test_fail_dish_commit() RETURNS trigger AS $$ BEGIN "
                + "RAISE EXCEPTION 'mô phỏng: lỗi lúc commit'; END; $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE CONSTRAINT TRIGGER trg_test_fail_dish_commit AFTER UPDATE ON dishes "
                + "DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION test_fail_dish_commit()");
        Response response;
        try {
            response = edit(dish.getId(), withJpeg(changed(0)));
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS trg_test_fail_dish_commit ON dishes");
            jdbc.execute("DROP FUNCTION IF EXISTS test_fail_dish_commit()");
        }

        assertInternalErrorAndNothingChanged(dish, response, row, before);
        assertOwnerCanEditAfterwards(dish);
    }

    @Test
    void aFailureWritingTheNewImageChangesNothing() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();
        doThrow(new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                "Đã xảy ra lỗi, vui lòng thử lại sau")).when(storage).store(any(), any());

        Response response = edit(dish.getId(), withJpeg(changed(0)));

        assertInternalErrorAndNothingChanged(dish, response, row, before);
        verify(writer, never()).edit(anyLong(), anyLong(), anyLong(), any(), any(), any());
        assertOwnerCanEditAfterwards(dish);
    }

    // lỗi TRƯỚC giao dịch của writer: chỉ lớp dọn ở service cứu được

    @Test
    void anApiExceptionBeforeTheWriterTransactionDeletesTheNewImage() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();
        doThrow(new ApiException(HttpStatus.CONFLICT, ErrorCode.STALE_VERSION, "Dữ liệu đã thay đổi")).when(writer)
                .edit(anyLong(), anyLong(), anyLong(), any(), any(), any());

        Response response = edit(dish.getId(), withJpeg(changed(0)));

        assertRejectedAndUntouched(dish, response, row, before, 409, "STALE_VERSION");
        verify(storage).store(any(), any());
    }

    @Test
    void aSystemErrorBeforeTheWriterTransactionDeletesTheNewImage() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        StoreState before = snapshot();
        doThrow(new IllegalStateException(SIMULATED)).when(writer).edit(anyLong(), anyLong(), anyLong(), any(), any(),
                any());

        Response response = edit(dish.getId(), withJpeg(changed(0)));

        assertInternalErrorAndNothingChanged(dish, response, row, before);
        verify(storage).store(any(), any());
        assertOwnerCanEditAfterwards(dish);
    }

    // ----- DishWriter đứng một mình: lớp dọn của giao dịch -----

    private StoredFile writeNewImage() {
        return storage.store(new ByteArrayInputStream(TestFiles.jpeg()), DetectedType.JPEG);
    }

    @ParameterizedTest(name = "writer một mình, món {0}, version {1}: ảnh mới bị xóa khi rollback")
    @CsvSource({ "PENDING,0", "REMOVED,0", "APPROVED,7" })
    void theWriterAloneDeletesTheNewImageWhenItRefusesTheEdit(DishStatus status, long version) {
        Dish dish = dishIn(status);
        StoreState before = snapshot();
        StoredFile stored = writeNewImage();

        assertThatThrownBy(() -> writer.edit(restaurantId, dish.getId(), version, "Tên mới", null, stored))
                .isInstanceOf(ApiException.class);

        assertThat(snapshot()).isEqualTo(before);
        assertImagesMatchRows();
    }

    @Test
    void theWriterAloneDeletesTheNewImageWhenTheDishIsNotFound() {
        long rid = restaurant();
        StoredFile stored = writeNewImage();

        assertThatThrownBy(() -> writer.edit(rid, 987_654_321L, 0, "Tên mới", null, stored))
                .isInstanceOf(ApiException.class);

        assertThat(StoreState.filesIn(dishImagesDir())).isEmpty();
    }

    // ----- ảnh cũ chỉ bị xóa SAU khi commit -----

    @Test
    void theOldImageStillExistsInsideTheTransactionAndIsDeletedOnlyAfterTheCommit() {
        Dish dish = dishIn(DishStatus.APPROVED);
        StoredFile stored = writeNewImage();

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            writer.edit(restaurantId, dish.getId(), 0, "Tên mới", null, stored);
            assertThat(StoreState.filesIn(dishImagesDir())).as("trước commit: cả hai ảnh còn")
                    .containsExactlyInAnyOrder(dish.getImageKey(), stored.key());
        });

        assertThat(StoreState.filesIn(dishImagesDir())).as("sau commit: chỉ còn ảnh mới")
                .containsExactly(stored.key());
        assertImagesMatchRows();
    }

    @Test
    void aRollbackAfterTheWriterReturnedKeepsTheOldImageAndDeletesTheNewOne() {
        Dish dish = dishIn(DishStatus.APPROVED);
        Map<String, Object> row = dishRow(dish.getId());
        StoredFile stored = writeNewImage();

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            writer.edit(restaurantId, dish.getId(), 0, "Tên mới", null, stored);
            status.setRollbackOnly();
        });

        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(dish.getImageKey());
        assertThat(dishRow(dish.getId())).isEqualTo(row);
        assertImagesMatchRows();
    }

    @Test
    void aFailureDeletingTheOldImageAfterTheCommitDoesNotFailTheEditOrDeleteTheNewImage() {
        Dish dish = dishIn(DishStatus.APPROVED);
        doThrow(new IllegalStateException(SIMULATED)).when(storage).delete(dish.getImageKey());

        Response response = edit(dish.getId(), withJpeg(changed(0)));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        String newKey = (String) dishRow(dish.getId()).get("image_url");
        assertThat(newKey).isNotEqualTo(dish.getImageKey());
        assertThat(StoreState.filesIn(dishImagesDir())).as("ảnh mới còn nguyên; ảnh cũ chưa xóa được thì ở lại")
                .containsExactlyInAnyOrder(dish.getImageKey(), newKey);
    }
}
