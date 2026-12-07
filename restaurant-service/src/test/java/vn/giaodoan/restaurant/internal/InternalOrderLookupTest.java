package vn.giaodoan.restaurant.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RedisTestSupport;

/**
 * Đường đọc nội bộ cho order-service (tính năng 008, research.md D83, contracts/restaurant-internal-api.md):
 * {@code GET /internal/order-lookup?dishIds=...} trả trạng thái THÔ của món và quán, đọc thẳng database, không đệm Redis,
 * không đòi danh tính. Bị chặn từ ngoài ở Gateway (test của api-gateway).
 */
class InternalOrderLookupTest extends MenuIntegrationTest {

    private static final String LOOKUP = "/internal/order-lookup";

    private static final Set<String> DISH_FIELDS = Set.of("id", "restaurantId", "name", "price", "approvalStatus",
            "deleted", "available", "hasImage");
    private static final Set<String> RESTAURANT_FIELDS = Set.of("id", "name", "ownerId", "approvalStatus",
            "operatingStatus", "deliveryFee");

    private Response lookup(String query) {
        return get(LOOKUP + "?" + query, Identity.anonymous());
    }

    private Response lookup(long... ids) {
        return lookup("dishIds=" + LongStream.of(ids).mapToObj(Long::toString).collect(Collectors.joining(",")));
    }

    private static Map<Long, JsonNode> byId(JsonNode array) {
        Map<Long, JsonNode> result = new HashMap<>();
        for (JsonNode node : array) {
            result.put(node.get("id").asLong(), node);
        }
        return result;
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new HashSet<>();
        node.propertyNames().forEach(names::add);
        return names;
    }

    private Restaurant openRestaurant(long ownerId, String name, long deliveryFee) {
        return fixtures().restaurant(ownerId).name(name).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).deliveryFee(deliveryFee).create().restaurant();
    }

    // ----- trạng thái thô của món -----

    @Test
    void everyDishStateIsReturnedRaw() {
        Restaurant restaurant = openRestaurant(OWNER, "Bún Chả Hàng Mành", 15_000);
        long id = restaurant.getId();
        Dish approved = dishes().dish(id).name("Bún chả").price(45_000).status(DishStatus.APPROVED).create();
        Dish pending = dishes().dish(id).name("Nem rán").status(DishStatus.PENDING).create();
        Dish rejected = dishes().dish(id).name("Chả cá").status(DishStatus.REJECTED).create();
        Dish removed = dishes().dish(id).name("Bún đậu").status(DishStatus.REMOVED).create();
        Dish deleted = dishes().dish(id).name("Phở").status(DishStatus.APPROVED)
                .deleted(Instant.parse("2026-12-01T00:00:00Z")).create();
        Dish soldOut = dishes().dish(id).name("Bánh cuốn").status(DishStatus.APPROVED).available(false).create();
        Dish noImage = dishes().dish(id).name("Trà đá").price(5_000).status(DishStatus.APPROVED).create();
        jdbc.update("UPDATE dishes SET image_url = NULL WHERE id = ?", noImage.getId());

        Response response = lookup(approved.getId(), pending.getId(), rejected.getId(), removed.getId(),
                deleted.getId(), soldOut.getId(), noImage.getId());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        Map<Long, JsonNode> found = byId(response.json().get("dishes"));
        assertThat(found).hasSize(7);

        JsonNode bunCha = found.get(approved.getId());
        assertThat(fieldNames(bunCha)).isEqualTo(DISH_FIELDS);
        assertThat(bunCha.get("restaurantId").asLong()).isEqualTo(id);
        assertThat(bunCha.get("name").asString()).isEqualTo("Bún chả");
        assertThat(bunCha.get("price").asLong()).isEqualTo(45_000);
        assertThat(bunCha.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(bunCha.get("deleted").asBoolean()).isFalse();
        assertThat(bunCha.get("available").asBoolean()).isTrue();
        assertThat(bunCha.get("hasImage").asBoolean()).isTrue();

        assertThat(found.get(pending.getId()).get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(found.get(rejected.getId()).get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(found.get(removed.getId()).get("approvalStatus").asString()).isEqualTo("REMOVED");
        assertThat(found.get(deleted.getId()).get("deleted").asBoolean()).isTrue();
        assertThat(found.get(deleted.getId()).get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(found.get(soldOut.getId()).get("available").asBoolean()).isFalse();
        assertThat(found.get(noImage.getId()).get("hasImage").asBoolean()).isFalse();
        assertThat(found.get(noImage.getId()).get("price").asLong()).isEqualTo(5_000);
    }

    // ----- trạng thái của quán -----

    @ParameterizedTest
    @ValueSource(strings = {"PENDING:PAUSED", "REJECTED:PAUSED", "APPROVED:PAUSED", "APPROVED:OPEN"})
    void everyRestaurantStateIsReturnedRawWithOwnerAndDeliveryFee(String state) {
        ApprovalStatus approval = ApprovalStatus.valueOf(state.split(":")[0]);
        OperatingStatus operating = OperatingStatus.valueOf(state.split(":")[1]);
        Restaurant restaurant = fixtures().restaurant(OWNER).name("Quán " + state).approval(approval)
                .operating(operating).deliveryFee(12_000).create().restaurant();
        Dish dish = dishes().dish(restaurant.getId()).status(DishStatus.PENDING).create();

        Response response = lookup(dish.getId());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode restaurants = response.json().get("restaurants");
        assertThat(restaurants).hasSize(1);
        JsonNode node = restaurants.get(0);
        assertThat(fieldNames(node)).isEqualTo(RESTAURANT_FIELDS);
        assertThat(node.get("id").asLong()).isEqualTo(restaurant.getId());
        assertThat(node.get("name").asString()).isEqualTo("Quán " + state);
        assertThat(node.get("ownerId").asLong()).isEqualTo(OWNER);
        assertThat(node.get("approvalStatus").asString()).isEqualTo(approval.name());
        assertThat(node.get("operatingStatus").asString()).isEqualTo(operating.name());
        assertThat(node.get("deliveryFee").asLong()).isEqualTo(12_000);
    }

    @Test
    void dishesOfTwoRestaurantsInOneCallListEachRestaurantOnce() {
        Restaurant first = openRestaurant(OWNER, "Quán một", 10_000);
        Restaurant second = openRestaurant(OTHER_OWNER, "Quán hai", 20_000);
        Dish a = dishes().dish(first.getId()).status(DishStatus.APPROVED).create();
        Dish b = dishes().dish(first.getId()).status(DishStatus.APPROVED).create();
        Dish c = dishes().dish(second.getId()).status(DishStatus.APPROVED).create();

        Response response = lookup(a.getId(), b.getId(), c.getId());

        assertThat(response.status()).isEqualTo(200);
        assertThat(byId(response.json().get("dishes")).keySet()).containsExactlyInAnyOrder(a.getId(), b.getId(),
                c.getId());
        Map<Long, JsonNode> restaurants = byId(response.json().get("restaurants"));
        assertThat(response.json().get("restaurants")).hasSize(2);
        assertThat(restaurants.get(first.getId()).get("ownerId").asLong()).isEqualTo(OWNER);
        assertThat(restaurants.get(second.getId()).get("ownerId").asLong()).isEqualTo(OTHER_OWNER);
        assertThat(restaurants.get(second.getId()).get("deliveryFee").asLong()).isEqualTo(20_000);
    }

    @Test
    void unknownIdsAreAbsentAndDuplicatesAreMerged() {
        Restaurant restaurant = openRestaurant(OWNER, "Quán thử", 0);
        Dish dish = dishes().dish(restaurant.getId()).status(DishStatus.APPROVED).create();

        Response response = lookup(dish.getId(), dish.getId(), 999_999_999L);

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().get("dishes")).hasSize(1);
        assertThat(response.json().get("restaurants")).hasSize(1);

        Response none = lookup(999_999_998L);
        assertThat(none.status()).isEqualTo(200);
        assertThat(none.json().get("dishes")).isEmpty();
        assertThat(none.json().get("restaurants")).isEmpty();
    }

    @Test
    void repeatedParametersAreAcceptedLikeCommaSeparatedOnes() {
        Restaurant restaurant = openRestaurant(OWNER, "Quán thử", 0);
        Dish a = dishes().dish(restaurant.getId()).status(DishStatus.APPROVED).create();
        Dish b = dishes().dish(restaurant.getId()).status(DishStatus.APPROVED).create();

        Response response = lookup("dishIds=" + a.getId() + "&dishIds=" + b.getId());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().get("dishes")).hasSize(2);
    }

    // ----- giới hạn và dữ liệu sai -----

    @Test
    void thirtyOneDistinctIdsAreAcceptedAndDuplicatesDoNotCount() {
        long[] ids = LongStream.rangeClosed(1, 31).toArray();
        assertThat(lookup(ids).status()).isEqualTo(200);

        long[] withDuplicates = LongStream.concat(LongStream.rangeClosed(1, 31), LongStream.of(1, 2, 3)).toArray();
        assertThat(lookup(withDuplicates).status()).isEqualTo(200);
    }

    @Test
    void thirtyTwoDistinctIdsAre400AtDishIds() {
        Response response = lookup(LongStream.rangeClosed(1, 32).toArray());

        assertValidationErrorAtDishIds(response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "dishIds=", "dishIds=0", "dishIds=-1", "dishIds=abc", "dishIds=1,abc", "dishIds=1,,2",
            "dishIds=1.5", "dishIds=99999999999999999999", "dishIds=%20", "other=1"})
    void missingEmptyOrInvalidIdsAre400AtDishIds(String query) {
        assertValidationErrorAtDishIds(lookup(query));
    }

    private static void assertValidationErrorAtDishIds(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(400);
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.get("errors")).isNotNull();
        List<String> fields = new ArrayList<>();
        body.get("errors").forEach(error -> fields.add(error.get("field").asString()));
        assertThat(fields).containsExactly("dishIds");
    }

    @Test
    void methodsOtherThanGetAre405() {
        Response response = call("POST", LOOKUP + "?dishIds=1", Identity.anonymous());

        assertThat(response.status()).isEqualTo(405);
        assertThat(response.json().get("code").asString()).isEqualTo("METHOD_NOT_ALLOWED");
    }

    // ----- không lộ dữ liệu, không cần danh tính -----

    @Test
    void responseHasNoImageKeyPhoneOrAddress() {
        Restaurant restaurant = openRestaurant(OWNER, "Quán thử", 0);
        Dish dish = dishes().dish(restaurant.getId()).status(DishStatus.APPROVED).create();
        Map<String, Object> row = jdbc.queryForMap("SELECT phone, street, ward, province FROM restaurants WHERE id = ?",
                restaurant.getId());

        Response response = lookup(dish.getId());

        assertThat(response.status()).isEqualTo(200);
        assertThat(dish.getImageKey()).isNotBlank();
        assertThat(response.text()).doesNotContain(dish.getImageKey());
        for (Object value : row.values()) {
            if (value != null && !value.toString().isBlank()) {
                assertThat(response.text()).doesNotContain(value.toString());
            }
        }
        assertThat(response.text()).doesNotContain("imageUrl", "imageKey", "phone", "street", "ward", "province");
    }

    @Test
    void noIdentityHeadersAreNeeded() {
        Restaurant restaurant = openRestaurant(OWNER, "Quán thử", 0);
        Dish dish = dishes().dish(restaurant.getId()).status(DishStatus.APPROVED).create();
        String path = LOOKUP + "?dishIds=" + dish.getId();

        assertThat(get(path, Identity.anonymous()).status()).isEqualTo(200);
        assertThat(get(path, Identity.customer(5)).status()).isEqualTo(200);
        assertThat(get(path, new Identity(null, "CUSTOMER")).status()).isEqualTo(200);
    }

    // ----- đọc thẳng database, không đệm -----

    @Test
    void aPriceChangeIsSeenImmediatelyAndNothingIsCachedInRedis() {
        Restaurant restaurant = openRestaurant(OWNER, "Quán thử", 15_000);
        Dish dish = dishes().dish(restaurant.getId()).price(45_000).status(DishStatus.APPROVED).create();
        assertThat(lookup(dish.getId()).json().get("dishes").get(0).get("price").asLong()).isEqualTo(45_000);

        jdbc.update("UPDATE dishes SET price = 50000 WHERE id = ?", dish.getId());
        jdbc.update("UPDATE restaurants SET delivery_fee = 18000 WHERE id = ?", restaurant.getId());
        JsonNode body = lookup(dish.getId()).json();

        assertThat(body.get("dishes").get(0).get("price").asLong()).isEqualTo(50_000);
        assertThat(body.get("restaurants").get(0).get("deliveryFee").asLong()).isEqualTo(18_000);
        assertThat(RedisTestSupport.keys("*")).as("khóa Redis sau khi gọi order-lookup").isEmpty();
    }

    @Test
    void itStillAnswersWhileRedisIsNotResponding() {
        Restaurant restaurant = openRestaurant(OWNER, "Quán thử", 15_000);
        Dish dish = dishes().dish(restaurant.getId()).price(45_000).status(DishStatus.APPROVED).create();

        RedisTestSupport.pause();
        try {
            long start = System.nanoTime();
            Response response = lookup(dish.getId());
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

            assertThat(response.status()).as(response.text()).isEqualTo(200);
            assertThat(response.json().get("dishes").get(0).get("price").asLong()).isEqualTo(45_000);
            // thời hạn chờ Redis của service là 500 ms: trả lời nhanh hơn nghĩa là không đợi Redis
            assertThat(elapsedMillis).as("thời gian trả lời khi Redis treo (ms)").isLessThan(500);
        } finally {
            RedisTestSupport.unpause();
        }
    }
}
