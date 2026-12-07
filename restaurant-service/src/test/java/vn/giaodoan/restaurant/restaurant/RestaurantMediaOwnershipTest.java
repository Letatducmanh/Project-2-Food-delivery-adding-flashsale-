package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 1 kịch bản 10, FR-006 (tính năng 007): quán luôn suy ra từ {@code X-User-Id}; không đường nào M1 đến M7 nhận mã
 * quán (M7 là {@code PUT /restaurants/me/description}, Phase 4, T066). Chủ quán B chỉ động vào quán B; trường {@code restaurantId} hay {@code ownerId} gửi kèm bị bỏ qua. Thiếu danh tính
 * {@code 401}, sai vai trò {@code 403}, phương thức khác {@code 405}.
 */
class RestaurantMediaOwnershipTest extends MerchantIntegrationTest {

    private static final long OWNER_B = 43L;

    @Autowired
    private RestaurantImageStorage storage;

    private static Identity ownerB() {
        return Identity.merchant(OWNER_B);
    }

    private static Multipart form(long version) {
        return new Multipart().field("version", Long.toString(version))
                .file("image", "anh.png", "image/png", TestFiles.png());
    }

    private long restaurantOf(long ownerId) {
        return fixtures().restaurant(ownerId).approval(ApprovalStatus.APPROVED).logoImage(storage)
                .coverImage(storage).create().restaurant().getId();
    }

    @Test
    void ownerBOnlyTouchesRestaurantBEvenWhenSendingTheIdOfA() {
        long a = restaurantOf(OWNER);
        long b = restaurantOf(OWNER_B);
        Map<String, Object> rowA = restaurantRow(a);
        long versionB = versionSeenBy(ownerB());

        Response put = putMultipart(ME + "/logo?restaurantId=" + a + "&ownerId=" + OWNER, ownerB(),
                form(versionB).field("restaurantId", Long.toString(a)).field("ownerId", Long.toString(OWNER)));
        assertThat(put.status()).as(put.text()).isEqualTo(200);
        assertThat(put.json().get("id").asLong()).isEqualTo(b);

        Response cover = delete(ME + "/cover?version=" + (versionB + 1) + "&restaurantId=" + a, ownerB());
        assertThat(cover.status()).as(cover.text()).isEqualTo(200);
        assertThat(cover.json().get("id").asLong()).isEqualTo(b);

        assertThat(restaurantRow(a)).as("quán A không đổi").isEqualTo(rowA);
        assertThat(restaurantRow(b).get("cover_image_url")).isNull();
        assertThat(restaurantRow(b).get("logo_url")).isNotEqualTo(rowA.get("logo_url"));
    }

    @Test
    void ownerBOnlyTouchesTheDescriptionOfRestaurantBEvenWhenSendingTheIdOfA() {
        long a = restaurantOf(OWNER);
        long b = restaurantOf(OWNER_B);
        Map<String, Object> rowA = restaurantRow(a);
        long versionB = versionSeenBy(ownerB());
        String body = JSON.writeValueAsString(Map.of("version", versionB, "description", "Mô tả của B",
                "restaurantId", a, "ownerId", OWNER, "id", a));

        Response put = putJson(ME + "/description?restaurantId=" + a + "&ownerId=" + OWNER, ownerB(), body);

        assertThat(put.status()).as(put.text()).isEqualTo(200);
        assertThat(put.json().get("id").asLong()).isEqualTo(b);
        assertThat(restaurantRow(b).get("description")).isEqualTo("Mô tả của B");
        assertThat(restaurantRow(a)).as("quán A không đổi").isEqualTo(rowA);
    }

    @Test
    void withoutARestaurantTheDescriptionRouteIs404() {
        restaurantOf(OWNER_B);
        Map<String, List<Map<String, Object>>> before = TableDump.take(jdbc);

        Response response = call("PUT description", owner());

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertThat(response.json().get("message").asString()).isEqualTo("Bạn chưa nộp hồ sơ nhà hàng");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    @ParameterizedTest(name = "{0} /restaurants/me/description: 405")
    @ValueSource(strings = { "GET", "POST", "PATCH", "DELETE" })
    void otherMethodsOnTheDescriptionRouteAre405(String method) {
        restaurantOf(OWNER);
        Map<String, List<Map<String, Object>>> before = TableDump.take(jdbc);

        assertError(call(method, ME + "/description", owner()), 405, "METHOD_NOT_ALLOWED");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    @Test
    void theOwnerImageRouteAlwaysServesTheirOwnRestaurant() {
        long a = restaurantOf(OWNER);
        restaurantOf(OWNER_B);
        String logoB = (String) jdbc.queryForObject("SELECT logo_url FROM restaurants WHERE owner_id = ?",
                String.class, OWNER_B);

        Response response = get(ME + "/logo?restaurantId=" + a, ownerB());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("ETag")).isEqualTo("\"" + logoB + "\"");
    }

    @ParameterizedTest(name = "{0} không danh tính: 401")
    @ValueSource(strings = { "PUT logo", "DELETE logo", "GET logo", "PUT cover", "DELETE cover", "GET cover",
            "PUT description" })
    void withoutIdentityEveryRouteIs401(String route) {
        restaurantOf(OWNER);
        Map<String, List<Map<String, Object>>> before = TableDump.take(jdbc);
        List<String> files = StoreState.filesIn(dishImagesDir());

        assertError(call(route, Identity.anonymous()), 401, "UNAUTHENTICATED");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
        assertThat(StoreState.filesIn(dishImagesDir())).isEqualTo(files);
    }

    @ParameterizedTest(name = "{0} với CUSTOMER và ADMIN: 403")
    @ValueSource(strings = { "PUT logo", "DELETE logo", "GET logo", "PUT cover", "DELETE cover", "GET cover",
            "PUT description" })
    void otherRolesAre403(String route) {
        restaurantOf(OWNER);
        Map<String, List<Map<String, Object>>> before = TableDump.take(jdbc);

        assertError(call(route, Identity.customer(OWNER)), 403, "FORBIDDEN");
        assertError(call(route, Identity.admin(OWNER)), 403, "FORBIDDEN");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    @ParameterizedTest(name = "{0} /restaurants/me/logo và /cover: 405")
    @ValueSource(strings = { "POST", "PATCH" })
    void otherMethodsAre405(String method) {
        restaurantOf(OWNER);
        Map<String, List<Map<String, Object>>> before = TableDump.take(jdbc);

        assertError(call(method, ME + "/logo", owner()), 405, "METHOD_NOT_ALLOWED");
        assertError(call(method, ME + "/cover", owner()), 405, "METHOD_NOT_ALLOWED");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    private Response call(String route, Identity who) {
        String[] parts = route.split(" ");
        String path = ME + "/" + parts[1];
        if (route.equals("PUT description")) {
            return putJson(path, who, JSON.writeValueAsString(Map.of("version", 0, "description", "Mô tả")));
        }
        return switch (parts[0]) {
            case "PUT" -> putMultipart(path, who, form(0));
            case "DELETE" -> delete(path + "?version=0", who);
            default -> get(path, who);
        };
    }
}
