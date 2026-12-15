package vn.giaodoan.payment.refund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * {@code GET /admin/refunds} (củng cố sau 011, việc 3): danh sách lệnh hoàn theo trạng thái, phân trang đúng định dạng
 * {@code PageResponse} của restaurant-service ({@code content, page, size, totalElements, totalPages}).
 */
class RefundAdminListTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T09:00:00Z");
    private static final Set<String> ELEMENT_FIELDS = Set.of("refundId", "paymentId", "orderId", "orderCode",
            "customerId", "amount", "reason", "status", "retryCount", "lastError", "vnpResponseCode", "requestedAt",
            "completedAt");

    @Autowired
    WebApplicationContext context;

    private MockMvc mvc;
    private VnpayFixtures fixtures;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        fixtures = new VnpayFixtures(jdbc);
        clock.setInstant(NOW);
    }

    private long refund(String status, Instant requestedAt) {
        return refund(OrderEvents.newOrderId(), status, requestedAt);
    }

    private long refund(long orderId, String status, Instant requestedAt) {
        long paymentId = fixtures.payment(orderId, "PAID", NOW);
        boolean done = !"PENDING".equals(status);
        return jdbc.queryForObject("""
                INSERT INTO refunds (payment_id, amount, reason, status, vnp_request_id, retry_count, last_error,
                    vnp_response_code, requested_at, completed_at)
                VALUES (?, ?, 'CUSTOMER_CANCELLED', ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, paymentId,
                VnpayFixtures.AMOUNT, status, UUID.randomUUID().toString().replace("-", ""),
                "FAILED".equals(status) ? 5 : 1, "FAILED".equals(status) ? "Mock: từ chối 99" : null,
                "SUCCESS".equals(status) ? "00" : "FAILED".equals(status) ? "99" : null, Timestamp.from(requestedAt),
                "SUCCESS".equals(status) ? Timestamp.from(requestedAt.plusSeconds(5)) : null);
    }

    private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", "9").header("X-User-Roles", "ADMIN");
    }

    private JsonNode json(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mvc.perform(asAdmin(request)).andExpect(status().isOk()).andReturn();
        return JSON.readTree(result.getResponse().getContentAsString());
    }

    private static List<Long> ids(JsonNode page) {
        return page.get("content").valueStream().map(n -> n.get("refundId").asLong()).toList();
    }

    @Test
    void theDefaultIsFailedOldestFirstWithThePageFormatOfRestaurantService() throws Exception {
        long newer = refund("FAILED", NOW.minusSeconds(100));
        long older = refund("FAILED", NOW.minusSeconds(900));
        refund("PENDING", NOW.minusSeconds(500));
        refund("SUCCESS", NOW.minusSeconds(700));

        JsonNode page = json(get("/admin/refunds"));

        assertThat(ids(page)).containsExactly(older, newer);
        assertThat(page.propertyNames()).containsExactlyInAnyOrder("content", "page", "size", "totalElements",
                "totalPages");
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
        assertThat(page.get("totalPages").asInt()).isEqualTo(1);
    }

    @ParameterizedTest(name = "status={0} chỉ trả lệnh {0}")
    @ValueSource(strings = {"PENDING", "SUCCESS", "FAILED"})
    void theStatusFilterWorks(String wanted) throws Exception {
        long pending = refund("PENDING", NOW.minusSeconds(3));
        long success = refund("SUCCESS", NOW.minusSeconds(2));
        long failed = refund("FAILED", NOW.minusSeconds(1));
        long expected = switch (wanted) {
            case "PENDING" -> pending;
            case "SUCCESS" -> success;
            default -> failed;
        };

        JsonNode page = json(get("/admin/refunds").param("status", wanted));

        assertThat(ids(page)).containsExactly(expected);
        assertThat(page.get("content").get(0).get("status").asString()).isEqualTo(wanted);
    }

    @Test
    void paginationSlicesTheOldestFirstOrder() throws Exception {
        long first = refund("FAILED", NOW.minusSeconds(50));
        long second = refund("FAILED", NOW.minusSeconds(40));
        long third = refund("FAILED", NOW.minusSeconds(30));
        long fourth = refund("FAILED", NOW.minusSeconds(20));
        long fifth = refund("FAILED", NOW.minusSeconds(10));

        JsonNode page0 = json(get("/admin/refunds").param("size", "2").param("page", "0"));
        JsonNode page1 = json(get("/admin/refunds").param("size", "2").param("page", "1"));
        JsonNode page2 = json(get("/admin/refunds").param("size", "2").param("page", "2"));
        JsonNode beyond = json(get("/admin/refunds").param("size", "2").param("page", "3"));

        assertThat(ids(page0)).containsExactly(first, second);
        assertThat(ids(page1)).containsExactly(third, fourth);
        assertThat(ids(page2)).containsExactly(fifth);
        assertThat(ids(beyond)).isEmpty();
        assertThat(page1.get("page").asInt()).isEqualTo(1);
        assertThat(page1.get("size").asInt()).isEqualTo(2);
        assertThat(page1.get("totalElements").asLong()).isEqualTo(5);
        assertThat(page1.get("totalPages").asInt()).isEqualTo(3);
    }

    @Test
    void anEmptyListIsAnEmptyPage() throws Exception {
        JsonNode page = json(get("/admin/refunds"));

        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("totalElements").asLong()).isZero();
        assertThat(page.get("totalPages").asInt()).isZero();
    }

    @Test
    void anElementCarriesExactlyTheAllowedFieldsAndNothingSecret() throws Exception {
        long orderId = OrderEvents.newOrderId();
        long failed = refund(orderId, "FAILED", NOW.minusSeconds(60));
        String requestId = jdbc.queryForObject("SELECT vnp_request_id FROM refunds WHERE id = ?", String.class, failed);

        MvcResult result = mvc.perform(asAdmin(get("/admin/refunds"))).andExpect(status().isOk()).andReturn();
        String body = result.getResponse().getContentAsString();
        JsonNode element = JSON.readTree(body).get("content").get(0);

        assertThat(element.propertyNames()).containsExactlyInAnyOrderElementsOf(ELEMENT_FIELDS);
        assertThat(element.get("refundId").asLong()).isEqualTo(failed);
        assertThat(element.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(element.get("orderCode").asString()).isEqualTo(OrderEvents.orderCode(orderId));
        assertThat(element.get("customerId").asLong()).isEqualTo(OrderEvents.CUSTOMER_ID);
        assertThat(element.get("amount").asLong()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(element.get("reason").asString()).isEqualTo("CUSTOMER_CANCELLED");
        assertThat(element.get("status").asString()).isEqualTo("FAILED");
        assertThat(element.get("retryCount").asInt()).isEqualTo(5);
        assertThat(element.get("lastError").asString()).isEqualTo("Mock: từ chối 99");
        assertThat(element.get("vnpResponseCode").asString()).isEqualTo("99");
        assertThat(Instant.parse(element.get("requestedAt").asString())).isEqualTo(NOW.minusSeconds(60));
        assertThat(element.get("completedAt").isNull()).isTrue();
        // không rò vnp_RequestId, khóa, chữ ký hay liên kết thanh toán
        assertThat(body).doesNotContain(requestId).doesNotContain("vnp_RequestId").doesNotContain("requestId")
                .doesNotContain(HASH_SECRET).doesNotContain(TMN_CODE).doesNotContain("SecureHash")
                .doesNotContain("paymentUrl");
    }

    @ParameterizedTest(name = "status=\"{0}\" → 400 VALIDATION_ERROR")
    @ValueSource(strings = {"REFUNDED", "failed", "", "ALL", "FAILED,PENDING"})
    void anUnknownStatusIs400(String status) throws Exception {
        mvc.perform(asAdmin(get("/admin/refunds").param("status", status)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest(name = "page={0}, size={1} → 400 VALIDATION_ERROR")
    @ValueSource(strings = {"-1,20", "0,0", "0,101", "0,-5"})
    void aBadPageOrSizeIs400(String pageAndSize) throws Exception {
        String[] parts = pageAndSize.split(",");
        mvc.perform(asAdmin(get("/admin/refunds").param("page", parts[0]).param("size", parts[1])))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void theLargestAllowedSizeIs100() throws Exception {
        JsonNode page = json(get("/admin/refunds").param("size", "100"));

        assertThat(page.get("size").asInt()).isEqualTo(100);
    }

    @ParameterizedTest(name = "vai trò \"{0}\" → 403 FORBIDDEN")
    @ValueSource(strings = {"CUSTOMER", "MERCHANT", ""})
    void onlyAnAdminMayList(String roles) throws Exception {
        refund("FAILED", NOW.minusSeconds(10));

        mvc.perform(get("/admin/refunds").header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void withoutAUserIdItIs401() throws Exception {
        mvc.perform(get("/admin/refunds")).andExpect(status().isUnauthorized());
    }
}
