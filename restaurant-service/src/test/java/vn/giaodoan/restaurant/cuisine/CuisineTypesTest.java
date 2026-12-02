package vn.giaodoan.restaurant.cuisine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/** US6, đường 1 của contracts/restaurant-api.md: danh sách loại hình công khai (FR-001, FR-002). */
class CuisineTypesTest extends RestaurantIntegrationTest {

    private static final String PATH = "/cuisine-types";

    @Test
    void worksWithoutAnyIdentityHeader() {
        Response response = get(PATH, Identity.anonymous());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        assertThat(response.json().isArray()).isTrue();
    }

    @Test
    void returnsTwelveTypesOrderedByDisplayOrderOneToTwelve() {
        JsonNode body = get(PATH, Identity.anonymous()).json();

        assertThat(body).hasSize(12);
        List<Integer> orders = new ArrayList<>();
        for (JsonNode item : body) {
            orders.add(item.get("displayOrder").asInt());
        }
        assertThat(orders).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
    }

    @Test
    void eachItemHasExactlyIdNameSlugIconAndDisplayOrder() {
        JsonNode first = get(PATH, Identity.anonymous()).json().get(0);

        assertThat(first.propertyNames()).containsExactlyInAnyOrder("id", "name", "slug", "icon", "displayOrder");
        assertThat(first.get("id").isIntegralNumber()).isTrue();
        assertThat(first.get("id").asInt()).isEqualTo(1);
        assertThat(first.get("name").asString()).isEqualTo("Cơm");
        assertThat(first.get("slug").asString()).isEqualTo("com");
        assertThat(first.get("icon").asString()).isEqualTo("/icons/cuisine/com.svg");
        assertThat(first.get("displayOrder").asInt()).isEqualTo(1);
    }

    @Test
    void lastItemIsSeafood() {
        JsonNode body = get(PATH, Identity.anonymous()).json();

        JsonNode last = body.get(body.size() - 1);
        assertThat(last.get("name").asString()).isEqualTo("Hải sản");
        assertThat(last.get("displayOrder").asInt()).isEqualTo(12);
    }

    @Test
    void anInactiveTypeDisappearsFromTheList() {
        Integer id = jdbc.queryForObject("SELECT id FROM cuisine_types WHERE slug = 'mon-chay'", Integer.class);
        jdbc.update("UPDATE cuisine_types SET is_active = FALSE WHERE id = ?", id);
        try {
            JsonNode body = get(PATH, Identity.anonymous()).json();

            assertThat(body).hasSize(11);
            for (JsonNode item : body) {
                assertThat(item.get("id").asInt()).isNotEqualTo(id);
                assertThat(item.get("slug").asString()).isNotEqualTo("mon-chay");
            }
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE id = ?", id);
        }

        vn.giaodoan.restaurant.support.RedisTestSupport.del("cuisine-types::all");
        assertThat(get(PATH, Identity.anonymous()).json()).hasSize(12);
    }

    @Test
    void anyRoleIsAcceptedOnThisPublicPath() {
        assertThat(get(PATH, Identity.customer(7)).status()).isEqualTo(200);
        assertThat(get(PATH, Identity.merchant(7)).status()).isEqualTo(200);
        assertThat(get(PATH, Identity.admin(7)).status()).isEqualTo(200);
    }

    @Test
    void postIs405InTheStandardErrorFormat() {
        Response response = postJson(PATH, Identity.anonymous(), "{}");

        assertThat(response.status()).isEqualTo(405);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("METHOD_NOT_ALLOWED");
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("timestamp").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
    }
}
