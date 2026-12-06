package vn.giaodoan.restaurant.cuisine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Đệm danh sách loại hình (tính năng 006, Story 3 kịch bản 4, FR-019a): khóa {@code cuisine-types::all}, thời gian sống
 * 24 giờ, phong bì {@code {"v":1,"data":[...]}}, không số thế hệ. Phản hồi không đổi so với tính năng 004.
 */
class CuisineTypeCacheTest extends RestaurantIntegrationTest {

    private static final String PATH = "/cuisine-types";
    private static final String KEY = "cuisine-types::all";
    private static final long TWENTY_FOUR_HOURS = 24 * 60 * 60 * 1000L;

    private Response ok() {
        Response response = get(PATH, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response;
    }

    @Test
    void theFirstReadCreatesExactlyTheCuisineKeyAndNoGenerationKey() {
        assertThat(RedisTestSupport.keys("*")).isEmpty();

        ok();

        assertThat(RedisTestSupport.keys("*")).containsExactly(KEY);
        assertThat(RedisTestSupport.keys("restaurant:*")).isEmpty();
    }

    @Test
    void theTimeToLiveIsAboutTwentyFourHours() {
        ok();

        long ttl = RedisTestSupport.ttlMillis(KEY);
        System.out.println("CuisineTypeCacheTest TTL " + KEY + " = " + ttl + " ms");

        assertThat(ttl).isGreaterThan(0).isGreaterThan(TWENTY_FOUR_HOURS - 30_000).isLessThanOrEqualTo(TWENTY_FOUR_HOURS);
    }

    @Test
    void theCachedValueIsTheVersionOneEnvelopeOfTheResponse() {
        String body = ok().text();

        String cached = RedisTestSupport.get(KEY);
        System.out.println("CuisineTypeCacheTest " + KEY + " = " + cached.substring(0, 120) + "...");

        JsonNode envelope = JSON.readTree(cached);
        assertThat(envelope.properties().stream().map(Map.Entry::getKey).collect(Collectors.toList()))
                .containsExactly("v", "data");
        assertThat(envelope.get("v").asInt()).isEqualTo(1);
        assertThat(cached).isEqualTo("{\"v\":1,\"data\":" + body + "}");
        assertThat(envelope.get("data")).hasSize(12);
    }

    @Test
    void aHitReturnsTheSameBytesAndShapeAsTheMiss() {
        Response miss = ok();
        Response hit = ok();

        assertThat(hit.body()).isEqualTo(miss.body());
        assertThat(hit.header("Content-Type")).isEqualTo(miss.header("Content-Type"));
        assertThat(hit.header("Content-Type")).startsWith("application/json");
        JsonNode first = hit.json().get(0);
        assertThat(first.propertyNames()).containsExactlyInAnyOrder("id", "name", "slug", "icon", "displayOrder");
        assertThat(first.get("slug").asString()).isEqualTo("com");
        assertThat(first.get("icon").asString()).isEqualTo("/icons/cuisine/com.svg");
        assertThat(hit.json()).hasSize(12);
    }

    @Test
    void theResponseIsTheSameWithoutAnyCache() {
        // Đối chứng: khóa bị xóa thì database trả đúng cùng nội dung
        String first = ok().text();
        RedisTestSupport.del(KEY);

        assertThat(ok().text()).isEqualTo(first);
    }

    @Test
    void aHitDoesNotReadTheDatabaseAndTheCacheOutlivesATableChange() {
        assertThat(ok().json()).hasSize(12);

        // Đổi bảng bằng SQL không đi qua đường làm mất hiệu lực nào: bản đệm 24 giờ là hành vi đã chốt (C14a)
        jdbc.update("UPDATE cuisine_types SET is_active = FALSE WHERE slug = 'mon-chay'");
        try {
            assertThat(ok().json()).as("còn bản đệm").hasSize(12);

            RedisTestSupport.del(KEY);

            assertThat(ok().json()).as("đã xóa khóa").hasSize(11);
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE slug = 'mon-chay'");
        }
    }

    // ===== bản hỏng =====

    private void assertBrokenValueIsReplaced(String broken) {
        RedisTestSupport.del(KEY);
        String correct = ok().text();
        String good = RedisTestSupport.get(KEY);
        RedisTestSupport.set(KEY, broken);

        Response response = ok();

        assertThat(response.text()).isEqualTo(correct);
        assertThat(RedisTestSupport.get(KEY)).isEqualTo(good);
        assertThat(RedisTestSupport.ttlMillis(KEY)).isGreaterThan(0);
        assertThat(RedisTestSupport.keys("*")).containsExactly(KEY);
    }

    @ParameterizedTest(name = "bản hỏng {0} bị thay bằng bản đúng")
    @ValueSource(strings = {"khong phai json", "{}", "{\"v\":1}", "{\"v\":2,\"data\":[]}", "{\"v\":1,\"data\":null}",
            "{\"v\":1,\"data\":{}}", "[]", "{\"v\":\"1\",\"data\":[]}"})
    void anUnreadableValueIsReplaced(String broken) {
        assertBrokenValueIsReplaced(broken);
    }

    @ParameterizedTest(name = "bản có loại hình thiếu {0} bị thay")
    @ValueSource(strings = {"id", "name", "slug", "icon", "displayOrder"})
    void aValueWithAnIncompleteTypeIsReplaced(String field) {
        ok();
        ObjectNode envelope = (ObjectNode) JSON.readTree(RedisTestSupport.get(KEY));
        ((ObjectNode) ((ArrayNode) envelope.get("data")).get(3)).remove(field);

        assertBrokenValueIsReplaced(JSON.writeValueAsString(envelope));
    }

    @Test
    void aValueWithAWrongTypedFieldIsReplaced() {
        ok();
        ObjectNode envelope = (ObjectNode) JSON.readTree(RedisTestSupport.get(KEY));
        ((ObjectNode) ((ArrayNode) envelope.get("data")).get(0)).put("displayOrder", "1");

        assertBrokenValueIsReplaced(JSON.writeValueAsString(envelope));
    }

    @Test
    void theFilteredListCreatesNoCuisineKeyAndTheCuisineReadCreatesNoRestaurantKey() {
        get("/restaurants?cuisine=com", Identity.anonymous());
        assertThat(RedisTestSupport.keys("*")).isEmpty();

        ok();

        assertThat(RedisTestSupport.keys("*")).isEqualTo(List.of(KEY));
    }
}
