package vn.giaodoan.order.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Đường giỏ hàng qua HTTP thật (contracts/cart-api.md, spec US1 kịch bản 1–10): thứ tự kiểm khi thêm món, giá mới mỗi
 * lần xem, đổi và xóa dòng, lỗi của restaurant-service và Redis.
 */
class CartApiTest extends OrderIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long REST_A = 144;
    private static final long REST_B = 145;
    private static final Identity ME = asCustomer(CUSTOMER);

    /** Spy để ép Redis lỗi ở một ca; các ca khác gọi thật. Mockito tự đặt lại spy sau mỗi test. */
    @MockitoSpyBean
    StringRedisTemplate redisTemplate;

    @BeforeEach
    void seed() {
        RESTAURANT.putOpenRestaurant(REST_A, "Bún Chả Hàng Mành", 77, 15_000)
                .putSellableDish(901, REST_A, "Bún chả", 45_000)
                .putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, true, false)
                .putOpenRestaurant(REST_B, "Phở Thìn", 78, 10_000)
                .putSellableDish(950, REST_B, "Phở bò", 50_000);
    }

    private Response add(long dishId, int quantity, String note, boolean replace) {
        String noteJson = note == null ? "null" : JSON.writeValueAsString(note);
        return postJson("/cart/items", ME, "{\"dishId\":" + dishId + ",\"quantity\":" + quantity + ",\"note\":"
                + noteJson + ",\"replaceCart\":" + replace + "}");
    }

    private Response add(long dishId, int quantity) {
        return add(dishId, quantity, null, false);
    }

    private JsonNode cart() {
        Response response = get("/cart", ME);
        assertThat(response.status()).isEqualTo(200);
        return response.json();
    }

    private static List<String> fieldsOf(JsonNode errorBody) {
        List<String> fields = new ArrayList<>();
        errorBody.get("errors").forEach(error -> fields.add(error.get("field").asString()));
        return fields;
    }

    private void assertError(Response response, int status, String code) {
        assertThat(response.status()).as(response.text()).isEqualTo(status);
        assertThat(response.json().get("code").asString()).isEqualTo(code);
    }

    @Nested
    class Adding {

        @Test
        void addsADishAndReturnsTheCartWithFreshPrices() {
            Response response = add(901, 2, "  ít hành ", false);

            assertThat(response.status()).as(response.text()).isEqualTo(200);
            JsonNode body = response.json();
            assertThat(body.get("restaurant").get("id").asLong()).isEqualTo(REST_A);
            assertThat(body.get("restaurant").get("name").asString()).isEqualTo("Bún Chả Hàng Mành");
            assertThat(body.get("restaurant").get("acceptingOrders").asBoolean()).isTrue();
            assertThat(body.get("restaurant").get("deliveryFee").asLong()).isEqualTo(15_000);
            JsonNode item = body.get("items").get(0);
            assertThat(item.get("lineId").asString()).isEqualTo(LineId.encode(901, "ít hành"));
            assertThat(item.get("dishId").asLong()).isEqualTo(901);
            assertThat(item.get("name").asString()).isEqualTo("Bún chả");
            assertThat(item.get("imageUrl").asString()).isEqualTo("/api/restaurant-service/dishes/901/image");
            assertThat(item.get("note").asString()).isEqualTo("ít hành");
            assertThat(item.get("quantity").asInt()).isEqualTo(2);
            assertThat(item.get("unitPrice").asLong()).isEqualTo(45_000);
            assertThat(item.get("lineTotal").asLong()).isEqualTo(90_000);
            assertThat(item.get("available").asBoolean()).isTrue();
            assertThat(body.get("lineCount").asInt()).isEqualTo(1);
            assertThat(body.get("subtotal").asLong()).isEqualTo(90_000);
            assertThat(body.get("shippingFee").asLong()).isEqualTo(15_000);
            assertThat(body.get("total").asLong()).isEqualTo(105_000);
            assertThat(Instant.parse(body.get("expiresAt").asString()))
                    .isAfter(clock.instant().plusSeconds(86_000));
        }

        @Test
        void sameDishSameNoteMergesAndADishWithoutImageHasNoImageUrl() {
            add(901, 1, "ít hành", false);
            add(901, 2, "ít hành", false);
            Response response = add(902, 1);

            JsonNode body = response.json();
            assertThat(body.get("lineCount").asInt()).isEqualTo(2);
            assertThat(body.get("items").get(0).get("quantity").asInt()).isEqualTo(3);
            assertThat(body.get("items").get(1).get("imageUrl").isNull()).isTrue();
            assertThat(body.get("items").get(1).get("note").isNull()).isTrue();
            assertThat(body.get("subtotal").asLong()).isEqualTo(3 * 45_000 + 30_000);
        }

        @Test
        void allFieldErrorsAreGatheredBeforeAnyLookup() {
            Response response = postJson("/cart/items", ME,
                    "{\"dishId\":0,\"quantity\":100,\"note\":\"a\\tb\"}");

            assertError(response, 400, "VALIDATION_ERROR");
            assertThat(fieldsOf(response.json())).containsExactlyInAnyOrder("dishId", "quantity", "note");
            assertThat(RESTAURANT.requestCount()).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {"{}", "{\"dishId\":901}", "{\"quantity\":1}", "{\"dishId\":-1,\"quantity\":0}"})
        void missingOrInvalidRequiredFieldsAre400(String json) {
            assertError(postJson("/cart/items", ME, json), 400, "VALIDATION_ERROR");
        }

        @Test
        void aNoteOf201CodePointsIs400() {
            assertError(add(901, 1, "a".repeat(201), false), 400, "VALIDATION_ERROR");
            assertThat(add(901, 1, "a".repeat(200), false).status()).isEqualTo(200);
        }

        @Test
        void unknownUnapprovedRemovedDeletedDishesOrUnapprovedRestaurantsAreDishNotFound() {
            RESTAURANT.putDish(903, REST_A, "Chưa duyệt", 10_000, "PENDING", false, true, false)
                    .putDish(904, REST_A, "Bị gỡ", 10_000, "REMOVED", false, true, false)
                    .putDish(905, REST_A, "Đã xóa", 10_000, "APPROVED", true, true, false)
                    .putRestaurant(146, "Quán chờ duyệt", 79, "PENDING", "OPEN", 0)
                    .putSellableDish(960, 146, "Món của quán chờ duyệt", 10_000);

            for (long dishId : new long[] {999, 903, 904, 905, 960}) {
                assertError(add(dishId, 1), 404, "DISH_NOT_FOUND");
            }
            assertThat(redis("EXISTS", "cart:" + CUSTOMER)).isEqualTo("0");
        }

        @Test
        void aPausedRestaurantIsCheckedBeforeTheDishBeingSoldOut() {
            RESTAURANT.putRestaurant(REST_A, "Bún Chả Hàng Mành", 77, "APPROVED", "PAUSED", 15_000)
                    .putDish(901, REST_A, "Bún chả", 45_000, "APPROVED", false, false, true);

            assertError(add(901, 1), 409, "RESTAURANT_NOT_ACCEPTING_ORDERS");
        }

        @Test
        void aSoldOutDishIsDishUnavailableWithoutDetails() {
            RESTAURANT.putDish(901, REST_A, "Bún chả", 45_000, "APPROVED", false, false, true);

            Response response = add(901, 1);

            assertError(response, 409, "DISH_UNAVAILABLE");
            assertThat(response.json().has("details")).isFalse();
        }

        @Test
        void anotherRestaurantIsAConflictNamingTheCurrentRestaurantAndTheCartIsUnchanged() {
            add(901, 2);

            Response response = add(950, 1);

            assertError(response, 409, "CART_RESTAURANT_CONFLICT");
            JsonNode current = response.json().get("details").get("currentRestaurant");
            assertThat(current.get("id").asLong()).isEqualTo(REST_A);
            assertThat(current.get("name").asString()).isEqualTo("Bún Chả Hàng Mành");
            assertThat(cart().get("items").get(0).get("dishId").asLong()).isEqualTo(901);
            assertThat(cart().get("lineCount").asInt()).isEqualTo(1);
        }

        @Test
        void replaceCartSwapsTheRestaurant() {
            add(901, 2);

            Response response = add(950, 1, null, true);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().get("restaurant").get("id").asLong()).isEqualTo(REST_B);
            assertThat(response.json().get("lineCount").asInt()).isEqualTo(1);
            assertThat(response.json().get("total").asLong()).isEqualTo(60_000);
        }

        @Test
        void mergingBeyond99IsQuantityExceeded() {
            add(901, 99);

            assertError(add(901, 1), 409, "CART_QUANTITY_EXCEEDED");
            assertThat(cart().get("items").get(0).get("quantity").asInt()).isEqualTo(99);
        }

        @Test
        void theThirtyFirstLineIsCartFull() {
            for (int i = 0; i < 30; i++) {
                assertThat(add(901, 1, "ghi chú " + i, false).status()).isEqualTo(200);
            }

            assertError(add(901, 1, "ghi chú 30", false), 409, "CART_FULL");
            assertThat(cart().get("lineCount").asInt()).isEqualTo(30);
        }
    }

    @Nested
    class Viewing {

        @Test
        void anEmptyCartDoesNotCallTheRestaurantService() {
            JsonNode body = cart();

            assertThat(body.get("restaurant").isNull()).isTrue();
            assertThat(body.get("items")).isEmpty();
            assertThat(body.get("lineCount").asInt()).isZero();
            assertThat(body.get("subtotal").asLong()).isZero();
            assertThat(body.get("shippingFee").asLong()).isZero();
            assertThat(body.get("total").asLong()).isZero();
            assertThat(body.get("expiresAt").isNull()).isTrue();
            assertThat(RESTAURANT.requestCount()).isZero();
        }

        @Test
        void pricesNamesAndFeesAreFreshOnEveryView() {
            add(901, 2);
            RESTAURANT.putOpenRestaurant(REST_A, "Bún Chả Hàng Mành (mới)", 77, 20_000)
                    .putSellableDish(901, REST_A, "Bún chả đặc biệt", 50_000);

            JsonNode body = cart();

            assertThat(body.get("restaurant").get("name").asString()).isEqualTo("Bún Chả Hàng Mành (mới)");
            assertThat(body.get("items").get(0).get("name").asString()).isEqualTo("Bún chả đặc biệt");
            assertThat(body.get("items").get(0).get("unitPrice").asLong()).isEqualTo(50_000);
            assertThat(body.get("subtotal").asLong()).isEqualTo(100_000);
            assertThat(body.get("shippingFee").asLong()).isEqualTo(20_000);
            assertThat(body.get("total").asLong()).isEqualTo(120_000);
        }

        @Test
        void linesNoLongerSoldAreMarkedAndNotCounted() {
            add(901, 2);
            add(902, 1);
            RESTAURANT.putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, false, false);

            JsonNode body = cart();

            JsonNode soldOut = body.get("items").get(1);
            assertThat(soldOut.get("available").asBoolean()).isFalse();
            assertThat(soldOut.get("unitPrice").isNull()).isTrue();
            assertThat(soldOut.get("lineTotal").isNull()).isTrue();
            assertThat(soldOut.get("name").asString()).isEqualTo("Nem rán");
            assertThat(body.get("subtotal").asLong()).isEqualTo(90_000);
            assertThat(body.get("total").asLong()).isEqualTo(105_000);
        }

        @Test
        void aDishThatNoLongerExistsHasNoNameAndNothingSoldGivesTheShippingFeeAsTotal() {
            add(902, 1);
            RESTAURANT.putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", true, true, false);

            JsonNode body = cart();

            assertThat(body.get("items").get(0).get("available").asBoolean()).isFalse();
            assertThat(body.get("subtotal").asLong()).isZero();
            assertThat(body.get("total").asLong()).isEqualTo(15_000);
        }

        @Test
        void aPausedRestaurantIsShownAsNotAcceptingOrders() {
            add(901, 1);
            RESTAURANT.putRestaurant(REST_A, "Bún Chả Hàng Mành", 77, "APPROVED", "PAUSED", 15_000);

            assertThat(cart().get("restaurant").get("acceptingOrders").asBoolean()).isFalse();
        }
    }

    @Nested
    class Changing {

        @Test
        void changesTheQuantityAndTheNote() {
            add(901, 2, "ít hành", false);
            String lineId = LineId.encode(901, "ít hành");

            Response response = sendJson("PATCH", "/cart/items/" + lineId, ME,
                    "{\"quantity\":3,\"note\":\"không hành\"}");

            assertThat(response.status()).as(response.text()).isEqualTo(200);
            JsonNode item = response.json().get("items").get(0);
            assertThat(item.get("quantity").asInt()).isEqualTo(3);
            assertThat(item.get("note").asString()).isEqualTo("không hành");
            assertThat(item.get("lineId").asString()).isEqualTo(LineId.encode(901, "không hành"));
        }

        @Test
        void anEmptyNoteRemovesTheNoteAndMergesWithTheLineWithoutNote() {
            add(901, 2, "ít hành", false);
            add(901, 1);

            Response response = sendJson("PATCH", "/cart/items/" + LineId.encode(901, "ít hành"), ME,
                    "{\"note\":\"\"}");

            assertThat(response.json().get("lineCount").asInt()).isEqualTo(1);
            assertThat(response.json().get("items").get(0).get("quantity").asInt()).isEqualTo(3);
        }

        @Test
        void mergingBeyond99IsQuantityExceeded() {
            add(901, 60, "a", false);
            add(901, 60, "b", false);

            assertError(sendJson("PATCH", "/cart/items/" + LineId.encode(901, "a"), ME, "{\"note\":\"b\"}"), 409,
                    "CART_QUANTITY_EXCEEDED");
            assertThat(cart().get("lineCount").asInt()).isEqualTo(2);
        }

        @Test
        void invalidBodiesAre400() {
            add(901, 2);
            String path = "/cart/items/" + LineId.encode(901, null);

            assertError(sendJson("PATCH", path, ME, "{}"), 400, "VALIDATION_ERROR");
            assertError(sendJson("PATCH", path, ME, "{\"quantity\":0}"), 400, "VALIDATION_ERROR");
            assertError(sendJson("PATCH", path, ME, "{\"quantity\":100}"), 400, "VALIDATION_ERROR");
            assertError(sendJson("PATCH", path, ME, "{\"note\":\"a\\nb\"}"), 400, "VALIDATION_ERROR");
        }

        @Test
        void aWrongLineIdIsCartLineNotFound() {
            add(901, 2);

            assertError(sendJson("PATCH", "/cart/items/" + LineId.encode(901, "khác"), ME, "{\"quantity\":3}"), 404,
                    "CART_LINE_NOT_FOUND");
            assertError(sendJson("PATCH", "/cart/items/!!!", ME, "{\"quantity\":3}"), 404, "CART_LINE_NOT_FOUND");
            assertError(sendJson("PATCH", "/cart/items/cmVzdGF1cmFudA", ME, "{\"quantity\":3}"), 404,
                    "CART_LINE_NOT_FOUND");
        }

        @Test
        void changingDoesNotCheckTheDishButStillPricesTheCart() {
            add(901, 2);
            RESTAURANT.putDish(901, REST_A, "Bún chả", 45_000, "APPROVED", false, false, true);

            Response response = sendJson("PATCH", "/cart/items/" + LineId.encode(901, null), ME, "{\"quantity\":5}");

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().get("items").get(0).get("quantity").asInt()).isEqualTo(5);
            assertThat(response.json().get("items").get(0).get("available").asBoolean()).isFalse();
        }
    }

    @Nested
    class Removing {

        @Test
        void removesALine() {
            add(901, 2);
            add(902, 1);

            Response response = delete("/cart/items/" + LineId.encode(902, null), ME);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().get("lineCount").asInt()).isEqualTo(1);
        }

        @Test
        void removingTheLastLineEmptiesTheCart() {
            add(901, 2);

            Response response = delete("/cart/items/" + LineId.encode(901, null), ME);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().get("restaurant").isNull()).isTrue();
            assertThat(response.json().get("items")).isEmpty();
        }

        @Test
        void aWrongLineIdIsCartLineNotFound() {
            add(901, 2);

            assertError(delete("/cart/items/" + LineId.encode(902, null), ME), 404, "CART_LINE_NOT_FOUND");
            assertError(delete("/cart/items/!!!", ME), 404, "CART_LINE_NOT_FOUND");
        }

        @Test
        void clearingIs204EvenWhenEmpty() {
            add(901, 2);

            assertThat(delete("/cart", ME).status()).isEqualTo(204);
            assertThat(delete("/cart", ME).status()).isEqualTo(204);
            assertThat(cart().get("lineCount").asInt()).isZero();
        }
    }

    @Nested
    class Failures {

        @Test
        void aFailingRestaurantServiceIs503AndTheCartIsUnchanged() {
            add(901, 2);
            RESTAURANT.respondWithStatus(500);

            assertError(add(902, 1), 503, "RESTAURANT_SERVICE_UNAVAILABLE");
            assertError(get("/cart", ME), 503, "RESTAURANT_SERVICE_UNAVAILABLE");
            assertThat(redis("HGETALL", "cart:" + CUSTOMER)).doesNotContain("902|");
        }

        @Test
        void aFailingRedisIs503CartStoreUnavailable() {
            add(901, 2);
            doThrow(new RedisConnectionFailureException("Redis dừng")).when(redisTemplate).opsForHash();

            assertError(get("/cart", ME), 503, "CART_STORE_UNAVAILABLE");
            assertError(add(902, 1), 503, "CART_STORE_UNAVAILABLE");
        }

        @Test
        void aNonCustomerIsForbidden() {
            assertError(get("/cart", asMerchant(77)), 403, "FORBIDDEN");
        }
    }
}
