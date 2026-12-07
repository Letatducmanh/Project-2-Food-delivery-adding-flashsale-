package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.restaurant.RestaurantViewMapper;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Bốn thao tác ghi ảnh của tính năng 007 làm mất hiệu lực đệm công khai của quán SAU commit (D73, FR-014; nối bảng W01 đến
 * W17 của 006): W18 đặt logo, W19 xóa logo, W20 đặt ảnh bìa, W21 xóa ảnh bìa. Mỗi điểm một test: nạp tay hai khóa, thao
 * tác {@code 200}, hai khóa biến mất, số thế hệ tăng đúng 1, lần đọc công khai kế tiếp thấy cờ mới ngay (SC-005). Các ca
 * KHÔNG được xóa đệm ({@code 400}, {@code 413}, {@code 404}, {@code 409}, xóa ảnh chưa có, rollback) để nguyên hai khóa
 * và số thế hệ. Khóa còn nguyên tới khi giao dịch commit. Phase 4 (T068) thêm W22 đặt hoặc sửa mô tả, W23 xóa mô tả có
 * sẵn; mô tả y hệt, xóa mô tả chưa có, mô tả có ký tự điều khiển hay quá 500 ký tự không xóa đệm.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RestaurantMediaInvalidationTest extends PublicWriteTestBase {

    @MockitoSpyBean
    private RestaurantRepository spiedRestaurants;

    /**
     * Việc đo #2: {@code callRealMethod()} trên spy của {@code RestaurantRepository} ném {@code MockitoException}, nên
     * việc quan sát đệm trong giao dịch (W18) dùng spy {@code RestaurantViewMapper} (gọi khi đọc lại, sau khi đã đăng ký
     * xóa đệm); ép rollback vẫn dùng spy {@code RestaurantRepository} ném lỗi ở {@code findById}.
     */
    @MockitoSpyBean
    private RestaurantViewMapper spiedMapper;

    private Seed seed;
    private long id;

    @BeforeEach
    void seedData() {
        seed = seedAll();
        id = seed.restaurant();
    }

    // ===== khung =====

    private static String detailKey(long id) {
        return "restaurant:detail::" + id;
    }

    private static String menuKey(long id) {
        return "restaurant:menu::" + id;
    }

    private static String generationKey(long id) {
        return "restaurant:gen::" + id;
    }

    private long generation(long id) {
        String value = RedisTestSupport.get(generationKey(id));
        return value.isEmpty() ? 0 : Long.parseLong(value);
    }

    private void primeByHand(long id) {
        RedisTestSupport.set(detailKey(id), "{\"v\":2,\"data\":{}}");
        RedisTestSupport.set(menuKey(id), "{\"v\":1,\"data\":{}}");
    }

    private long version() {
        return versionSeenBy(owner());
    }

    private Multipart imageForm(long version) {
        return new Multipart().field("version", Long.toString(version))
                .file("image", "anh.png", "image/png", TestFiles.png());
    }

    private Response setImage(String slot, long version) {
        return putMultipart(ME + "/" + slot, owner(), imageForm(version));
    }

    private Response clearImage(String slot, long version) {
        return delete(ME + "/" + slot + "?version=" + version, owner());
    }

    private Response describe(long version, String description) {
        return describe(owner(), version, description);
    }

    private Response describe(Identity who, long version, String description) {
        return putJson(ME + "/description", who,
                JSON.writeValueAsString(java.util.Map.of("version", version, "description", description)));
    }

    private JsonNode publicDetail() {
        Response response = get("/restaurants/" + id, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    /** Nạp tay, gọi thao tác, rồi khẳng định thành công, hai khóa đã xóa và số thế hệ tăng đúng 1. */
    private void writeAndExpectInvalidation(String name, java.util.function.Supplier<Response> operation) {
        primeByHand(id);
        long before = generation(id);

        Response response = operation.get();

        assertThat(response.status()).as("%s %s", name, response.text()).isEqualTo(200);
        assertThat(generation(id)).as("số thế hệ sau %s", name).isEqualTo(before + 1);
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).as("khóa còn lại sau %s", name)
                .containsExactly(generationKey(id));
    }

    private void assertCacheUntouched(long restaurantId, long generationBefore, Response response, int status,
            String code) {
        assertThat(response.status()).as(response.text()).isEqualTo(status);
        if (code != null) {
            assertThat(response.json().get("code").asString()).isEqualTo(code);
        }
        assertThat(generation(restaurantId)).isEqualTo(generationBefore);
        assertThat(RedisTestSupport.keys("restaurant:*::" + restaurantId)).contains(detailKey(restaurantId),
                menuKey(restaurantId));
    }

    // ===== bốn điểm W18 đến W21 =====

    /** W18; thêm: khóa còn nguyên trong giao dịch ghi (lúc dựng hồ sơ trả về, sau khi đã đăng ký xóa đệm), chỉ mất sau commit. */
    @Test
    void w18SetLogo() {
        assertThat(publicDetail().get("hasLogo").asBoolean()).isFalse();
        List<List<String>> seenInsideTransaction = new ArrayList<>();
        doAnswer(invocation -> {
            if (TransactionSynchronizationManager.isActualTransactionActive()
                    && !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                seenInsideTransaction.add(RedisTestSupport.keys("restaurant:*::" + id));
            }
            return invocation.callRealMethod();
        }).when(spiedMapper).toView(any(Restaurant.class));

        writeAndExpectInvalidation("W18", () -> setImage("logo", version()));

        assertThat(seenInsideTransaction).as("đọc lại trong giao dịch").isNotEmpty();
        assertThat(seenInsideTransaction.get(0)).as("khóa còn nguyên trước commit")
                .contains(detailKey(id), menuKey(id));
        assertThat(publicDetail().get("hasLogo").asBoolean()).isTrue();
    }

    @Test
    void w19ClearLogo() {
        assertThat(setImage("logo", version()).status()).isEqualTo(200);
        assertThat(publicDetail().get("hasLogo").asBoolean()).isTrue();

        writeAndExpectInvalidation("W19", () -> clearImage("logo", version()));

        assertThat(publicDetail().get("hasLogo").asBoolean()).isFalse();
    }

    @Test
    void w20SetCover() {
        assertThat(publicDetail().get("hasCover").asBoolean()).isFalse();

        writeAndExpectInvalidation("W20", () -> setImage("cover", version()));

        assertThat(publicDetail().get("hasCover").asBoolean()).isTrue();
    }

    @Test
    void w21ClearCover() {
        assertThat(setImage("cover", version()).status()).isEqualTo(200);
        assertThat(publicDetail().get("hasCover").asBoolean()).isTrue();

        writeAndExpectInvalidation("W21", () -> clearImage("cover", version()));

        assertThat(publicDetail().get("hasCover").asBoolean()).isFalse();
    }

    @Test
    void w22SetDescription() {
        assertThat(publicDetail().get("description").isNull()).isTrue();

        writeAndExpectInvalidation("W22", () -> describe(version(), "Mô tả mới"));

        assertThat(publicDetail().get("description").asString()).isEqualTo("Mô tả mới");

        writeAndExpectInvalidation("W22 sửa", () -> describe(version(), "Mô tả đã sửa"));

        assertThat(publicDetail().get("description").asString()).isEqualTo("Mô tả đã sửa");
    }

    @Test
    void w23ClearDescription() {
        assertThat(describe(version(), "Mô tả sẽ xóa").status()).isEqualTo(200);
        assertThat(publicDetail().get("description").asString()).isEqualTo("Mô tả sẽ xóa");

        writeAndExpectInvalidation("W23", () -> describe(version(), "  "));

        assertThat(publicDetail().get("description").isNull()).isTrue();
    }

    // ===== các ca không được xóa đệm =====

    @Test
    void noInvalidationWhenTheDescriptionDoesNotChangeOrIsRejected() {
        assertThat(describe(version(), "Mô tả đang có").status()).isEqualTo(200);
        primeByHand(id);
        long before = generation(id);
        long current = version();

        // mô tả y hệt (W22 không xảy ra)
        assertCacheUntouched(id, before, describe(current, "  Mô tả đang có\r\n"), 200, null);
        // 400: ký tự điều khiển, quá 500 ký tự, thiếu mô tả, version sai
        assertCacheUntouched(id, before, describe(current, "a\u0000b"), 400, "VALIDATION_ERROR");
        assertCacheUntouched(id, before, describe(current, "x".repeat(501)), 400, "VALIDATION_ERROR");
        assertCacheUntouched(id, before, putJson(ME + "/description", owner(), "{\"version\":" + current + "}"),
                400, "VALIDATION_ERROR");
        // 409 STALE_VERSION
        assertCacheUntouched(id, before, describe(current + 3, "Mô tả khác"), 409, "STALE_VERSION");
        // 404
        assertCacheUntouched(id, before, describe(Identity.merchant(999), 0, "Mô tả"), 404, "RESTAURANT_NOT_FOUND");
        assertThat(version()).as("không tăng version").isEqualTo(current);

        // xóa mô tả chưa có (W23 không xảy ra)
        assertThat(describe(current, "").status()).isEqualTo(200);
        primeByHand(id);
        long afterClear = generation(id);
        long cleared = version();
        assertCacheUntouched(id, afterClear, describe(cleared, ""), 200, null);
        assertCacheUntouched(id, afterClear, describe(cleared, " \n "), 200, null);
        assertThat(version()).as("không tăng version").isEqualTo(cleared);
    }

    @Test
    void noInvalidationWhenAnImageWriteIsRejected() {
        primeByHand(id);
        long before = generation(id);
        long current = version();
        long stale = current + 3;

        // 400
        assertCacheUntouched(id, before, putMultipart(ME + "/logo", owner(), new Multipart().field("version",
                Long.toString(current))), 400, "VALIDATION_ERROR");
        assertCacheUntouched(id, before, putMultipart(ME + "/cover", owner(), new Multipart().field("version",
                Long.toString(current)).file("image", "x.pdf", "application/pdf", TestFiles.pdf())), 400,
                "VALIDATION_ERROR");
        assertCacheUntouched(id, before, delete(ME + "/logo?version=abc", owner()), 400, "VALIDATION_ERROR");
        // 413
        assertCacheUntouched(id, before, putMultipart(ME + "/logo", owner(), new Multipart().field("version",
                Long.toString(current)).file("image", "lon.png", "image/png", TestFiles.png5MiBPlusOne())), 413,
                "PAYLOAD_TOO_LARGE");
        // 409 STALE_VERSION
        assertCacheUntouched(id, before, setImage("logo", stale), 409, "STALE_VERSION");
        assertCacheUntouched(id, before, clearImage("cover", stale), 409, "STALE_VERSION");
        // 404: chủ quán khác chưa có quán
        assertCacheUntouched(id, before, putMultipart(ME + "/logo", Identity.merchant(999), imageForm(0)), 404,
                "RESTAURANT_NOT_FOUND");
        // xóa ảnh chưa có (W19, W21 không xảy ra)
        assertCacheUntouched(id, before, clearImage("logo", current), 200, null);
        assertCacheUntouched(id, before, clearImage("cover", current), 200, null);
        assertThat(version()).as("không tăng version").isEqualTo(current);
    }

    @Test
    void noInvalidationWhenThePendingRestaurantIsLocked() {
        long pending = seed.restaurantToApprove();
        primeByHand(pending);
        long before = generation(pending);
        Identity pendingOwner = Identity.merchant(61);
        long version = get(ME, pendingOwner).json().get("version").asLong();

        assertCacheUntouched(pending, before, putMultipart(ME + "/logo", pendingOwner, imageForm(version)), 409,
                "RESTAURANT_LOCKED");
        assertCacheUntouched(pending, before, delete(ME + "/cover?version=" + version, pendingOwner), 409,
                "RESTAURANT_LOCKED");
        assertCacheUntouched(pending, before, describe(pendingOwner, version, "Mô tả"), 409, "RESTAURANT_LOCKED");
        assertCacheUntouched(pending, before, describe(pendingOwner, version, ""), 409, "RESTAURANT_LOCKED");
    }

    @Test
    void noInvalidationWhenTheTransactionRollsBackAfterTheInvalidationWasRegistered() {
        primeByHand(id);
        long before = generation(id);
        doAnswer(invocation -> {
            throw new DataAccessResourceFailureException("mô phỏng: mất kết nối cơ sở dữ liệu");
        }).when(spiedRestaurants).findById(id);

        assertCacheUntouched(id, before, setImage("logo", version()), 500, "INTERNAL_ERROR");
        assertCacheUntouched(id, before, setImage("cover", version()), 500, "INTERNAL_ERROR");
    }
}
