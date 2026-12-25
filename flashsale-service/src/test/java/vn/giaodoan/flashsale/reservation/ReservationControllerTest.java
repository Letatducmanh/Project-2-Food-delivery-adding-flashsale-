package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * {@code POST /reservations} qua MockMvc (tính năng 014, T020; contracts/purchase-api.md; US1-10, FR-101, FR-102): hình dạng
 * {@code 201}, phong bì lỗi của mọi mã, khách luôn lấy từ {@code X-User-Id}.
 */
class ReservationControllerTest extends FlashSaleIntegrationTest {

    private static final long CUSTOMER = 501;

    private ActiveSession session;
    private long itemId;

    @BeforeEach
    void oneLoadedItem() {
        session = activeSession();
        itemId = loadedItem(session, 901, 3, 2, null);
    }

    private String order(long item, int quantity) {
        return body("itemId", item, "quantity", quantity, "recipientName", "Nguyễn Văn Ấn", "recipientPhone",
                "090 123.4567", "deliveryStreet", "12 Lê Lợi", "deliveryWard", "Bến Nghé", "deliveryProvince",
                "TP. Hồ Chí Minh");
    }

    private ResultActions buy(long customer, String content) throws Exception {
        return mvc.perform(asCustomer(customer, json(post("/reservations"), content)));
    }

    private static void assertError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    /**
     * Yêu cầu bị từ chối không đổi gì: {@code fs:stock}, {@code fs:buyers}, {@code sold_quantity}, số lượt giữ và số dòng
     * outbox (SC-003).
     */
    private void assertNothingChanged(SaleState before) {
        assertThat(before).extracting(SaleState::stock, SaleState::soldQuantity, SaleState::reservations,
                SaleState::outboxRows).containsExactly("3", 0, 0, 0);
        assertThat(before.buyers()).isEmpty();
        assertThat(saleState(itemId)).isEqualTo(before);
    }

    @Test
    void aSuccessIs201WithExactlyTheFieldsOfTheContractAndNoLocation() throws Exception {
        String response = buy(CUSTOMER, order(itemId, 2))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().doesNotExist("Location"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode json = JSON.readTree(response);
        assertThat(json.propertyNames()).containsExactlyInAnyOrder("reservationId", "itemId", "quantity", "unitPrice",
                "status", "expiresAt", "createdAt");
        assertThat(json.get("itemId").longValue()).isEqualTo(itemId);
        assertThat(json.get("quantity").intValue()).isEqualTo(2);
        assertThat(json.get("unitPrice").longValue()).isEqualTo(30000);
        assertThat(json.get("status").asString()).isEqualTo("RESERVED");
        assertThat(java.time.Instant.parse(json.get("expiresAt").asString()))
                .isEqualTo(java.time.Instant.parse(json.get("createdAt").asString()).plusSeconds(300));
    }

    @Test
    void vietnameseTextWithoutACharsetIsReadAsUtf8() throws Exception {
        mvc.perform(asCustomer(CUSTOMER, post("/reservations").contentType("application/json")
                        .content(order(itemId, 1).getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT payload ->> 'recipientName' FROM outbox_events", String.class))
                .isEqualTo("Nguyễn Văn Ấn");
    }

    @Test
    void theCustomerAlwaysComesFromTheHeaderNeverFromTheBody() throws Exception {
        String content = order(itemId, 1).replaceFirst("\\{", "{\"customerId\":999,\"userId\":999,");

        buy(CUSTOMER, content).andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT customer_id FROM flash_sale_reservations", Long.class))
                .isEqualTo(CUSTOMER);
        assertThat(redis.opsForSet().members("fs:buyers:" + itemId)).containsExactly("501");
    }

    @Test
    void invalidFieldsAre400WithOneEntryPerField() throws Exception {
        SaleState before = saleState(itemId);
        ResultActions result = buy(CUSTOMER, "{\"itemId\":" + itemId + "}");

        assertError(result, 400, "VALIDATION_ERROR");
        result.andExpect(jsonPath("$.errors[?(@.field == 'quantity')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'recipientPhone')]").exists());
        assertNothingChanged(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{", "[1]", "abc"})
    void aBodyThatIsNotAJsonObjectIs400(String content) throws Exception {
        SaleState before = saleState(itemId);
        assertError(buy(CUSTOMER, content), 400, "VALIDATION_ERROR");
        assertNothingChanged(before);
    }

    @Test
    void withoutAUserIdItIs401() throws Exception {
        SaleState before = saleState(itemId);
        assertError(mvc.perform(json(post("/reservations"), order(itemId, 1)).header("X-User-Roles", "CUSTOMER")), 401,
                "UNAUTHENTICATED");
        assertThat(saleState(itemId).stock()).isEqualTo("3");
        assertNothingChanged(before);
    }

    @Test
    void aRoleOtherThanCustomerIs403() throws Exception {
        SaleState before = saleState(itemId);
        assertError(mvc.perform(asMerchant(77, json(post("/reservations"), order(itemId, 1)))), 403, "FORBIDDEN");
        assertError(mvc.perform(asAdmin(json(post("/reservations"), order(itemId, 1)))), 403, "FORBIDDEN");
        assertThat(saleState(itemId).stock()).isEqualTo("3");
        assertNothingChanged(before);
    }

    @Test
    void anUnknownItemIs404() throws Exception {
        SaleState before = saleState(itemId);
        assertError(buy(CUSTOMER, order(999_999, 1)), 404, "ITEM_NOT_FOUND");
        assertNothingChanged(before);
        assertThat(redis.hasKey("fs:stock:999999")).isFalse();
        assertThat(redis.hasKey("fs:buyers:999999")).isFalse();
        assertThat(fixtures.reservationCount(999_999)).isZero();
    }

    @Test
    void theSessionThatHasNotStartedOrHasEndedIs409() throws Exception {
        clock.setInstant(session.startAt().minusMillis(1));
        assertError(buy(CUSTOMER, order(itemId, 1)), 409, "SESSION_NOT_STARTED");

        clock.setInstant(session.endAt());
        assertError(buy(CUSTOMER, order(itemId, 1)), 409, "SESSION_ENDED");
    }

    @Test
    void aWithdrawnItemIs409() throws Exception {
        redis.opsForHash().put("fs:item:" + itemId, "status", "REMOVED");

        assertError(buy(CUSTOMER, order(itemId, 1)), 409, "ITEM_WITHDRAWN");
    }

    @Test
    void overTheLimitAndSoldOutAre409WithoutStockNumbers() throws Exception {
        ResultActions limit = buy(CUSTOMER, order(itemId, 3));
        assertError(limit, 409, "LIMIT_EXCEEDED");
        limit.andExpect(jsonPath("$.details").doesNotExist());

        redis.opsForValue().set("fs:stock:" + itemId, "1");
        ResultActions soldOut = buy(CUSTOMER, order(itemId, 2));
        assertError(soldOut, 409, "SOLD_OUT");
        soldOut.andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void buyingAgainIs409WithTheCustomersOwnReservationAndTheSameExpiry() throws Exception {
        JsonNode first = JSON.readTree(buy(CUSTOMER, order(itemId, 1)).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8));

        ResultActions again = buy(CUSTOMER, order(itemId, 1));

        assertError(again, 409, "ALREADY_RESERVED");
        again.andExpect(jsonPath("$.details.reservationId").value(first.get("reservationId").asString()))
                .andExpect(jsonPath("$.details.expiresAt").value(first.get("expiresAt").asString()));
    }

    @Test
    void aDatabaseFailureIs503WithoutInternalDetails() throws Exception {
        jdbc.execute("ALTER TABLE flash_sale_items RENAME TO items_hidden");
        try {
            String response = buy(CUSTOMER, order(itemId, 1))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("RESERVATION_UNAVAILABLE"))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

            assertThat(response).doesNotContainIgnoringCase("flash_sale").doesNotContain("SQL", "Exception", "fs:");
        } finally {
            jdbc.execute("ALTER TABLE items_hidden RENAME TO flash_sale_items");
        }
    }

    @Test
    void otherMethodsAre405() throws Exception {
        assertError(mvc.perform(asCustomer(CUSTOMER, get("/reservations"))), 405, "METHOD_NOT_ALLOWED");
        assertError(mvc.perform(asCustomer(CUSTOMER, put("/reservations"))), 405, "METHOD_NOT_ALLOWED");
    }

    @Test
    void aContentTypeThatIsNotJsonIs415AndNothingIsBought() throws Exception {
        MockHttpServletRequestBuilder asText = post("/reservations").contentType(MediaType.TEXT_PLAIN)
                .content(order(itemId, 1));
        assertError(mvc.perform(asCustomer(CUSTOMER, asText)), 415, "VALIDATION_ERROR");

        assertError(mvc.perform(asCustomer(CUSTOMER, post("/reservations").content(order(itemId, 1)))), 415,
                "VALIDATION_ERROR");

        assertThat(saleState(itemId).stock()).isEqualTo("3");
    }
}
