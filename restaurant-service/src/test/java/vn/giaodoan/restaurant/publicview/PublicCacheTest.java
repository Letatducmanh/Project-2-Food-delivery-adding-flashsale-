package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.MenuCategory;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.PublicResponseAssertions;
import vn.giaodoan.restaurant.support.RedisTestSupport;

/**
 * Đệm Cache-Aside của chi tiết quán và thực đơn trên Redis thật (tính năng 006, FR-019; Story 6 kịch bản 7 và 11). Lượt
 * đọc trượt đệm nạp bằng script {@code POPULATE}.
 */
class PublicCacheTest extends MenuIntegrationTest {

    private static final long TEN_MINUTES = 600_000;

    private long id;
    private String detailKey;
    private String menuKey;

    @BeforeEach
    void restaurantWithAMenu() {
        id = fixtures().restaurant(OWNER).name("Phở Bát Đá").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).deliveryFee(15_000).cuisines(2, 5).create().restaurant().getId();
        jdbc.update("UPDATE restaurants SET rating_avg = ?, rating_count = ? WHERE id = ?", new BigDecimal("4.50"), 3,
                id);
        MenuCategory category = dishes().category(id, "Phở", 0);
        dishes().dish(id).name("Phở tái").price(55_000).category(category).status(DishStatus.APPROVED).create();
        dishes().dish(id).name("Trà đá").description(null).price(5_000).status(DishStatus.APPROVED).available(false)
                .create();
        detailKey = "restaurant:detail::" + id;
        menuKey = "restaurant:menu::" + id;
    }

    private String detailPath() {
        return "/restaurants/" + id;
    }

    private String menuPath() {
        return "/restaurants/" + id + "/menu";
    }

    private Response ok(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response;
    }

    private static String envelopeData(String cached, int expectedVersion) {
        JsonNode envelope = JSON.readTree(cached);
        assertThat(envelope.properties().stream().map(Map.Entry::getKey).collect(Collectors.toList()))
                .containsExactly("v", "data");
        assertThat(envelope.get("v").asInt()).isEqualTo(expectedVersion);
        return cached.substring(("{\"v\":" + expectedVersion + ",\"data\":").length(), cached.length() - 1);
    }

    @Test
    void theFirstReadCreatesExactlyTheDataKeyWithATimeToLive() {
        ok(detailPath());
        assertThat(RedisTestSupport.keys("*")).containsExactly(detailKey);

        ok(menuPath());
        assertThat(RedisTestSupport.keys("*")).containsExactly(detailKey, menuKey);

        for (String key : List.of(detailKey, menuKey)) {
            long ttl = RedisTestSupport.ttlMillis(key);
            System.out.println("PublicCacheTest TTL " + key + " = " + ttl + " ms");
            assertThat(ttl).as(key).isGreaterThan(TEN_MINUTES - 30_000).isLessThanOrEqualTo(TEN_MINUTES);
        }
    }

    @Test
    void theCachedValueIsTheVersionOneEnvelopeOfTheResponse() {
        String detail = ok(detailPath()).text();
        String menu = ok(menuPath()).text();

        String cachedDetail = RedisTestSupport.get(detailKey);
        String cachedMenu = RedisTestSupport.get(menuKey);
        System.out.println("PublicCacheTest " + detailKey + " = " + cachedDetail);
        System.out.println("PublicCacheTest " + menuKey + " = " + cachedMenu);

        assertThat(envelopeData(cachedDetail, 2)).isEqualTo(detail).contains("\"ratingAvg\":4.50,");
        assertThat(envelopeData(cachedMenu, 1)).isEqualTo(menu);
        PublicResponseAssertions.assertNoInternalFields(JSON.readTree(cachedDetail).get("data"));
        PublicResponseAssertions.assertNoInternalFields(JSON.readTree(cachedMenu).get("data"));
        assertThat(cachedDetail + cachedMenu).doesNotContain("0901234567");
    }

    @Test
    void aHitReturnsTheSameBytesAsTheMiss() {
        for (String path : List.of(detailPath(), menuPath())) {
            Response miss = ok(path);
            Response hit = ok(path);

            assertThat(hit.body()).as(path).isEqualTo(miss.body());
            assertThat(hit.header("Content-Type")).as(path).isEqualTo(miss.header("Content-Type"));
        }
        assertThat(new String(ok(detailPath()).body(), StandardCharsets.UTF_8)).contains("\"ratingAvg\":4.50,");
    }

    @ParameterizedTest(name = "điểm {0} giữ hai chữ số thập phân khi trúng đệm")
    @ValueSource(strings = {"0.00", "5.00", "3.10"})
    void aHitKeepsTheTwoDecimalsOfTheRating(String rating) {
        jdbc.update("UPDATE restaurants SET rating_avg = ? WHERE id = ?", new BigDecimal(rating), id);

        Response miss = ok(detailPath());
        Response hit = ok(detailPath());

        assertThat(hit.text()).contains("\"ratingAvg\":" + rating + ",");
        assertThat(hit.body()).isEqualTo(miss.body());
    }

    @Test
    void aHitDoesNotReadTheDatabase() {
        String detail = ok(detailPath()).text();
        String menu = ok(menuPath()).text();

        jdbc.update("UPDATE restaurants SET name = 'Tên mới' WHERE id = ?", id);
        jdbc.update("UPDATE dishes SET price = 99000 WHERE restaurant_id = ?", id);

        assertThat(ok(detailPath()).text()).isEqualTo(detail);
        assertThat(ok(menuPath()).text()).isEqualTo(menu);
        // Đối chứng: xóa khóa thì thấy dữ liệu mới
        RedisTestSupport.del(detailKey, menuKey);
        assertThat(ok(detailPath()).text()).contains("Tên mới");
        assertThat(ok(menuPath()).text()).contains("99000");
    }

    @Test
    void aNotFoundResultIsNotCached() {
        long pending = fixtures().restaurant(OTHER_OWNER).approval(ApprovalStatus.PENDING).create().restaurant()
                .getId();

        for (String path : List.of("/restaurants/" + pending, "/restaurants/" + pending + "/menu",
                "/restaurants/999999", "/restaurants/999999/menu", "/restaurants/abc", "/restaurants/abc/menu")) {
            assertThat(get(path, Identity.anonymous()).status()).as(path).isEqualTo(404);
        }

        assertThat(RedisTestSupport.keys("*")).isEmpty();
    }

    @Test
    void theRestaurantListCreatesNoKey() {
        ok("/restaurants");

        assertThat(RedisTestSupport.keys("*")).isEmpty();
    }

    // ===== bản hỏng =====

    private void assertBrokenValueIsReplaced(String path, String key, String broken) {
        RedisTestSupport.del(key);
        String correct = ok(path).text();
        String good = RedisTestSupport.get(key);
        RedisTestSupport.set(key, broken);

        Response response = ok(path);

        assertThat(response.text()).isEqualTo(correct);
        assertThat(RedisTestSupport.get(key)).isEqualTo(good);
        assertThat(RedisTestSupport.ttlMillis(key)).isGreaterThan(0);
    }

    @ParameterizedTest(name = "bản hỏng {0} bị thay bằng bản đúng")
    @ValueSource(strings = {"khong phai json", "{}", "{\"v\":1,\"data\":{}}", "{\"v\":2,\"data\":{\"id\":1}}",
            "{\"v\":1,\"data\":null}", "[]"})
    void anUnreadableValueIsReplaced(String broken) {
        assertBrokenValueIsReplaced(detailPath(), detailKey, broken);
        assertBrokenValueIsReplaced(menuPath(), menuKey, broken);
    }

    private String mutated(String path, String key, Consumer<ObjectNode> change) {
        ok(path);
        ObjectNode envelope = (ObjectNode) JSON.readTree(RedisTestSupport.get(key));
        change.accept((ObjectNode) envelope.get("data"));
        return JSON.writeValueAsString(envelope);
    }

    @ParameterizedTest(name = "bản chi tiết thiếu {0} bị thay")
    @ValueSource(strings = {"id", "name", "street", "ward", "province", "cuisines", "ratingAvg", "ratingCount",
            "deliveryFee", "operatingStatus"})
    void aDetailValueMissingAFieldIsReplaced(String field) {
        String broken = mutated(detailPath(), detailKey, data -> data.remove(field));

        assertBrokenValueIsReplaced(detailPath(), detailKey, broken);
    }

    @ParameterizedTest(name = "bản chi tiết có loại hình thiếu {0} bị thay")
    @ValueSource(strings = {"id", "name", "slug", "icon", "position"})
    void aDetailValueWithAnIncompleteCuisineIsReplaced(String field) {
        String broken = mutated(detailPath(), detailKey,
                data -> ((ObjectNode) data.get("cuisines").get(0)).remove(field));

        assertBrokenValueIsReplaced(detailPath(), detailKey, broken);
    }

    @ParameterizedTest(name = "bản thực đơn thiếu {0} bị thay")
    @ValueSource(strings = {"restaurantId", "categories"})
    void aMenuValueMissingAFieldIsReplaced(String field) {
        String broken = mutated(menuPath(), menuKey, data -> data.remove(field));

        assertBrokenValueIsReplaced(menuPath(), menuKey, broken);
    }

    @ParameterizedTest(name = "bản thực đơn có món thiếu {0} bị thay")
    @ValueSource(strings = {"id", "name", "price", "available"})
    void aMenuValueWithAnIncompleteDishIsReplaced(String field) {
        String broken = mutated(menuPath(), menuKey,
                data -> ((ObjectNode) data.get("categories").get(0).get("dishes").get(0)).remove(field));

        assertBrokenValueIsReplaced(menuPath(), menuKey, broken);
    }

    @ParameterizedTest(name = "bản thực đơn có nhóm thiếu {0} bị thay")
    @ValueSource(strings = {"id", "name", "dishes"})
    void aMenuValueWithAnIncompleteGroupIsReplaced(String field) {
        // Nhóm đầu có mã và tên: chỉ nhóm không tên mới được thiếu cả hai
        String broken = mutated(menuPath(), menuKey,
                data -> ((ObjectNode) data.get("categories").get(0)).remove(field));

        assertBrokenValueIsReplaced(menuPath(), menuKey, broken);
    }
}
