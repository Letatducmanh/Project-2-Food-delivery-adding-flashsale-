package vn.giaodoan.flashsale.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Merchant đăng ký món vào phiên (tasks.md T038; FR-202–FR-207, FR-213, SC-002; research.md D190, D193;
 * contracts/merchant-api.md mục 2), qua máy chủ giả restaurant-service. Thứ tự xử lý: kiểm dạng (400), phiên (404, 409),
 * trùng (409), order-lookup (404 chung, 503), giá sale so với giá gốc (400), rồi lưu {@code PENDING}. Vi phạm KHÔNG để lại
 * bản ghi nào.
 */
class RegisterItemTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");
    private static final long MERCHANT = 77;
    private static final long OTHER_MERCHANT = 78;
    private static final String NOT_REGISTERABLE = "Không đăng ký được món này";

    private long sessionId;

    @BeforeEach
    void seed() {
        clock.setInstant(NOW);
        sessionId = fixtures.insertSession("Flash Sale trưa", Instant.parse("2026-12-20T05:00:00Z"),
                Instant.parse("2026-12-20T06:00:00Z"), "SCHEDULED");
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", MERCHANT, 15_000)
                .putSellableDish(901, 144, "Bún chả", 45_000);
    }

    private ResultActions register(long merchantId, Object session, Object dish, Object salePrice, Object total,
            Object max) throws Exception {
        return mvc.perform(asMerchant(merchantId, json(post("/merchant/items"), body("sessionId", session,
                "dishId", dish, "salePrice", salePrice, "totalQuantity", total, "maxPerCustomer", max))));
    }

    private ResultActions registerValid() throws Exception {
        return register(MERCHANT, sessionId, 901, 29_000, 100, 2);
    }

    private int itemCount() {
        return jdbc.queryForObject("SELECT count(*) FROM flash_sale_items", Integer.class);
    }

    // ----- thành công -----

    @Test
    void aValidRegistrationIsStoredPendingWithTheSnapshotFromRestaurantService() throws Exception {
        registerValid()
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.sessionId").value(sessionId))
                .andExpect(jsonPath("$.sessionStatus").value("SCHEDULED"))
                .andExpect(jsonPath("$.restaurantId").value(144))
                .andExpect(jsonPath("$.restaurantName").value("Bún Chả Hàng Mành"))
                .andExpect(jsonPath("$.dishId").value(901))
                .andExpect(jsonPath("$.dishName").value("Bún chả"))
                .andExpect(jsonPath("$.imageUrl").value("/api/restaurant-service/dishes/901/image"))
                .andExpect(jsonPath("$.originalPrice").value(45_000))
                .andExpect(jsonPath("$.salePrice").value(29_000))
                .andExpect(jsonPath("$.discountPercent").value(35))
                .andExpect(jsonPath("$.totalQuantity").value(100))
                .andExpect(jsonPath("$.maxPerCustomer").value(2))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.reviewNote").doesNotExist())
                .andExpect(jsonPath("$.reviewedAt").doesNotExist())
                // bản Merchant không có trường nội bộ
                .andExpect(jsonPath("$.merchantId").doesNotExist())
                .andExpect(jsonPath("$.reviewedBy").doesNotExist())
                .andExpect(jsonPath("$.soldQuantity").doesNotExist())
                .andExpect(jsonPath("$.version").doesNotExist());

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM flash_sale_items");
        assertThat(row.get("merchant_id")).isEqualTo(MERCHANT);
        assertThat(row.get("restaurant_id")).isEqualTo(144L);
        assertThat(row.get("restaurant_name")).isEqualTo("Bún Chả Hàng Mành");
        assertThat(row.get("dish_name")).isEqualTo("Bún chả");
        assertThat(row.get("dish_image_url")).isEqualTo("/api/restaurant-service/dishes/901/image");
        assertThat(row.get("original_price")).isEqualTo(45_000L);
        assertThat(row.get("sale_price")).isEqualTo(29_000L);
        assertThat(row.get("sold_quantity")).isEqualTo(0);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("version")).isEqualTo(0);
        assertThat(RESTAURANT.requestCount()).isEqualTo(1);
        assertThat(RESTAURANT.receivedDishIds()).containsExactly(List.of(901L));
    }

    @Test
    void theLimitDefaultsToOneAndADishWithoutAnImageHasNoImageUrl() throws Exception {
        RESTAURANT.putDish(902, 144, "Nem rán", 30_000, "APPROVED", false, true, false);

        register(MERCHANT, sessionId, 902, 20_000, 10, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.maxPerCustomer").value(1))
                .andExpect(jsonPath("$.imageUrl").doesNotExist());

        assertThat(jdbc.queryForObject("SELECT dish_image_url FROM flash_sale_items", String.class)).isNull();
    }

    @Test
    void identityAndSnapshotComeFromTheServerNotFromTheRequestBody() throws Exception {
        mvc.perform(asMerchant(MERCHANT, json(post("/merchant/items"),
                        body("sessionId", sessionId, "dishId", 901, "salePrice", 29_000, "totalQuantity", 100,
                                "merchantId", 999, "restaurantId", 999, "originalPrice", 1, "status", "APPROVED",
                                "soldQuantity", 50, "restaurantName", "Tên giả"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.originalPrice").value(45_000));

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM flash_sale_items");
        assertThat(row.get("merchant_id")).isEqualTo(MERCHANT);
        assertThat(row.get("restaurant_id")).isEqualTo(144L);
        assertThat(row.get("restaurant_name")).isEqualTo("Bún Chả Hàng Mành");
        assertThat(row.get("sold_quantity")).isEqualTo(0);
    }

    @Test
    void aDishThatIsOutOfStockOrARestaurantThatIsPausedStillRegisters() throws Exception {
        RESTAURANT.putRestaurant(144, "Bún Chả Hàng Mành", MERCHANT, "APPROVED", "PAUSED", 15_000)
                .putDish(901, 144, "Bún chả", 45_000, "APPROVED", false, false, true);

        registerValid().andExpect(status().isCreated());
    }

    // ----- thứ tự kiểm: dạng dữ liệu trước mọi lời gọi ngoài -----

    @Test
    void invalidFieldsAre400BeforeAnyLookupAndStoreNothing() throws Exception {
        register(MERCHANT, null, 901, 0, 0, 5)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("sessionId"))
                .andExpect(jsonPath("$.errors[1].field").value("salePrice"))
                .andExpect(jsonPath("$.errors[2].field").value("totalQuantity"));

        assertThat(itemCount()).isZero();
        assertThat(RESTAURANT.requestCount()).isZero();
    }

    // ----- phiên -----

    @Test
    void anUnknownSessionIs404SessionNotFound() throws Exception {
        register(MERCHANT, 999_999, 901, 29_000, 100, 1)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));

        assertThat(RESTAURANT.requestCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "ENDED", "CANCELLED"})
    void aSessionThatIsNotScheduledIs409WithTheCurrentStatusBeforeAnyLookup(String status) throws Exception {
        long other = fixtures.insertSession("Phiên khác", Instant.parse("2026-12-22T05:00:00Z"),
                Instant.parse("2026-12-22T06:00:00Z"), status);

        register(MERCHANT, other, 901, 29_000, 100, 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_SCHEDULED"))
                .andExpect(jsonPath("$.details.currentStatus").value(status));

        assertThat(itemCount()).isZero();
        assertThat(RESTAURANT.requestCount()).isZero();
    }

    // ----- trùng -----

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "APPROVED", "REJECTED", "REMOVED"})
    void aDishAlreadyRegisteredInTheSessionInAnyStatusIs409AndTheOldRowIsKept(String status) throws Exception {
        long existing = fixtures.insertItem(sessionId, 901, 144, MERCHANT, 5, status);

        registerValid()
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_ALREADY_REGISTERED"));

        assertThat(itemCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM flash_sale_items WHERE id = ?", String.class, existing))
                .isEqualTo(status);
        assertThat(jdbc.queryForObject("SELECT total_quantity FROM flash_sale_items WHERE id = ?", Integer.class,
                existing)).isEqualTo(5);
        assertThat(RESTAURANT.requestCount()).as("trùng được phát hiện trước khi gọi restaurant-service").isZero();
    }

    @Test
    void theSameDishInAnotherScheduledSessionIsAllowed() throws Exception {
        long other = fixtures.insertSession("Phiên khác", Instant.parse("2026-12-22T05:00:00Z"),
                Instant.parse("2026-12-22T06:00:00Z"), "SCHEDULED");
        fixtures.insertItem(other, 901, 144, MERCHANT, 5, "REJECTED");

        registerValid().andExpect(status().isCreated());
    }

    // ----- món và quán: cùng một phản hồi 404 -----

    private void assertNotRegisterable(ResultActions result) throws Exception {
        result.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DISH_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value(NOT_REGISTERABLE))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
        assertThat(itemCount()).isZero();
    }

    @Test
    void everyWayAnInvalidDishCanFailGivesTheSameNotFoundAnswer() throws Exception {
        // món không tồn tại
        assertNotRegisterable(register(MERCHANT, sessionId, 12345, 29_000, 100, 1));
        // món của quán khác (quán 145 thuộc Merchant khác): không lộ rằng món có tồn tại
        RESTAURANT.putOpenRestaurant(145, "Quán người khác", OTHER_MERCHANT, 0)
                .putSellableDish(902, 145, "Món của quán khác", 40_000);
        assertNotRegisterable(register(MERCHANT, sessionId, 902, 29_000, 100, 1));
        // món chưa duyệt, đã gỡ, đã xóa mềm
        RESTAURANT.putDish(903, 144, "Chờ duyệt", 40_000, "PENDING", false, true, true)
                .putDish(904, 144, "Bị gỡ", 40_000, "REMOVED", false, true, true)
                .putDish(905, 144, "Đã xóa", 40_000, "APPROVED", true, true, true);
        assertNotRegisterable(register(MERCHANT, sessionId, 903, 29_000, 100, 1));
        assertNotRegisterable(register(MERCHANT, sessionId, 904, 29_000, 100, 1));
        assertNotRegisterable(register(MERCHANT, sessionId, 905, 29_000, 100, 1));
        // quán chưa duyệt
        RESTAURANT.putRestaurant(146, "Quán chờ duyệt", MERCHANT, "PENDING", "OPEN", 0)
                .putSellableDish(906, 146, "Món của quán chờ duyệt", 40_000);
        assertNotRegisterable(register(MERCHANT, sessionId, 906, 29_000, 100, 1));
    }

    @Test
    void aMerchantCannotRegisterTheDishOfAnotherMerchantsRestaurantEvenWithAValidDish() throws Exception {
        assertNotRegisterable(register(OTHER_MERCHANT, sessionId, 901, 29_000, 100, 1));
    }

    // ----- restaurant-service không dùng được -----

    @ParameterizedTest
    @ValueSource(ints = {500, 502, 503})
    void whenRestaurantServiceFailsTheAnswerIs503AndNothingIsStored(int forced) throws Exception {
        RESTAURANT.respondWithStatus(forced);

        registerValid()
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("RESTAURANT_SERVICE_UNAVAILABLE"));

        assertThat(itemCount()).isZero();
    }

    @Test
    void whenRestaurantServiceIsDownTheAnswerIs503AndNothingIsStored() throws Exception {
        RESTAURANT.stop();
        try {
            registerValid()
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("RESTAURANT_SERVICE_UNAVAILABLE"));
        } finally {
            RESTAURANT.restart();
        }
        assertThat(itemCount()).isZero();
    }

    @Test
    void aContractErrorFromOrderLookupIs500InternalErrorNotA503() throws Exception {
        RESTAURANT.respondWithStatus(400);

        registerValid()
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

        assertThat(itemCount()).isZero();
    }

    // ----- giá sale so với giá gốc lấy từ restaurant-service -----

    @ParameterizedTest
    @ValueSource(longs = {45_000, 45_001, 100_000})
    void aSalePriceNotBelowTheRestaurantsPriceIs400AtSalePriceAndStoresNothing(long salePrice) throws Exception {
        register(MERCHANT, sessionId, 901, salePrice, 100, 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("salePrice"));

        assertThat(itemCount()).isZero();
        assertThat(RESTAURANT.requestCount()).isEqualTo(1);
    }

    @Test
    void theHighestValidSalePriceIsOneBelowTheRestaurantsPrice() throws Exception {
        register(MERCHANT, sessionId, 901, 44_999, 100, 1)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.discountPercent").value(0));
    }

    // ----- SC-002: mọi vi phạm không để lại bản ghi nào -----

    @Test
    void everyViolationLeavesNoRecordBehind() throws Exception {
        RESTAURANT.putOpenRestaurant(145, "Quán người khác", OTHER_MERCHANT, 0)
                .putSellableDish(902, 145, "Món của quán khác", 40_000)
                .putDish(903, 144, "Chờ duyệt", 40_000, "PENDING", false, true, true);
        long active = fixtures.insertSession("Đang diễn ra", Instant.parse("2026-12-22T05:00:00Z"),
                Instant.parse("2026-12-22T06:00:00Z"), "ACTIVE");
        Object[][] violations = {
                {sessionId, 901, 0, 100, 1}, {sessionId, 901, -5, 100, 1}, {sessionId, 901, 29_000, 0, 1},
                {sessionId, 901, 29_000, 100, 0}, {sessionId, 901, 29_000, 100, 100}, {sessionId, 901, 29_000, 10, 11},
                {sessionId, 901, 45_000, 100, 1}, {sessionId, 902, 29_000, 100, 1}, {sessionId, 903, 29_000, 100, 1},
                {sessionId, 12345, 29_000, 100, 1}, {active, 901, 29_000, 100, 1}, {999_999, 901, 29_000, 100, 1}};
        for (Object[] violation : violations) {
            register(MERCHANT, violation[0], violation[1], violation[2], violation[3], violation[4])
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isBetween(400, 409));
            assertThat(itemCount()).as("sau " + List.of(violation)).isZero();
        }
        RESTAURANT.respondWithStatus(503);
        registerValid().andExpect(status().isServiceUnavailable());
        assertThat(itemCount()).isZero();
    }

    // ----- vai trò -----

    @Test
    void onlyAMerchantMayRegister() throws Exception {
        mvc.perform(asAdmin(json(post("/merchant/items"), body("sessionId", sessionId, "dishId", 901,
                        "salePrice", 29_000, "totalQuantity", 100))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(json(post("/merchant/items"), body("sessionId", sessionId, "dishId", 901, "salePrice", 29_000,
                        "totalQuantity", 100)))
                .andExpect(status().isUnauthorized());
        assertThat(itemCount()).isZero();
        assertThat(Set.of(RESTAURANT.requestCount())).containsExactly(0);
    }

    @Test
    void theCreatedIdIsTheOneStoredInTheDatabase() throws Exception {
        String response = registerValid().andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        long id = ((Number) JsonPath.read(response, "$.id")).longValue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM flash_sale_items WHERE id = ?", Integer.class, id))
                .isEqualTo(1);
    }
}
