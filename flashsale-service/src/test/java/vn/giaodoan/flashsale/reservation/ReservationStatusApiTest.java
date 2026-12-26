package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * {@code GET /reservations/{id}} (tính năng 015, T039; US1-15; FR-125; research.md D241;
 * contracts/reservation-status-api.md).
 */
class ReservationStatusApiTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Instant EXPIRES = NOW.plusSeconds(300);
    private static final long OWNER = 501;

    private long itemId;

    @BeforeEach
    void oneItem() {
        clock.setInstant(NOW);
        itemId = fixtures.insertApprovedItem(activeSession().id(), 901, 10, 1, null);
    }

    private UUID reservation(long customer, String status, Long orderId, String releaseReason) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, order_id,
                    release_reason, expires_at, created_at, released_at)
                VALUES (?, ?, ?, 30000, 1, ?, ?, ?, ?, ?, ?)""", id, itemId, customer, status, orderId, releaseReason,
                EXPIRES.atOffset(ZoneOffset.UTC), NOW.atOffset(ZoneOffset.UTC),
                releaseReason == null ? null : NOW.atOffset(ZoneOffset.UTC));
        return id;
    }

    private MockHttpServletResponse call(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request).andReturn().getResponse();
    }

    private MockHttpServletResponse ask(long customer, String id) throws Exception {
        return call(asCustomer(customer, get("/reservations/{id}", id)));
    }

    private ObjectNode json(MockHttpServletResponse response) throws Exception {
        return (ObjectNode) JSON.readTree(response.getContentAsString());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "RESERVED, -, -",
            "ORDERED, 412, -",
            "COMPLETED, 413, -",
            "RELEASED, 414, PAYMENT_TIMEOUT",
            "RELEASED, -, ORDER_NOT_CREATED"})
    void everyStatusHasExactlyFiveKeys(String status, Long orderId, String releaseReason) throws Exception {
        UUID id = reservation(OWNER, status, orderId, releaseReason);

        MockHttpServletResponse response = ask(OWNER, id.toString());

        assertThat(response.getStatus()).isEqualTo(200);
        ObjectNode body = json(response);
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("reservationId", "status", "expiresAt", "orderId",
                "releaseReason");
        assertThat(body.get("reservationId").asString()).isEqualTo(id.toString());
        assertThat(body.get("status").asString()).isEqualTo(status);
        assertThat(Instant.parse(body.get("expiresAt").asString())).isEqualTo(EXPIRES);
        assertThat(body.get("orderId").isNull() ? null : body.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(body.get("releaseReason").isNull() ? null : body.get("releaseReason").asString())
                .isEqualTo(releaseReason);
    }

    @Test
    void anothersReservationAnUnknownIdAndAMalformedIdGetTheSameNotFound() throws Exception {
        UUID others = reservation(OWNER + 1, "ORDERED", 412L, null);
        List<String> ids = List.of(others.toString(), UUID.randomUUID().toString(), "khong-phai-uuid", "1-1-1-1-1",
                "12345", others.toString().replace("-", ""));
        List<ObjectNode> bodies = new ArrayList<>();

        for (String id : ids) {
            MockHttpServletResponse response = ask(OWNER, id);

            assertThat(response.getStatus()).as(id).isEqualTo(404);
            ObjectNode body = json(response);
            body.remove("traceId");
            body.remove("timestamp");
            bodies.add(body);
        }

        assertThat(bodies).allSatisfy(body -> {
            assertThat(body).isEqualTo(bodies.get(0));
            assertThat(body.get("code").asString()).isEqualTo("NOT_FOUND");
            assertThat(body.toString()).doesNotContain(others.toString());
        });
        assertThat(ask(OWNER + 1, others.toString()).getStatus()).as("chủ lượt giữ vẫn xem được").isEqualTo(200);
    }

    @Test
    void withoutAnIdentityItIs401AndWithAnotherRole403() throws Exception {
        UUID id = reservation(OWNER, "RESERVED", null, null);

        assertThat(call(get("/reservations/{id}", id)).getStatus()).isEqualTo(401);
        assertThat(call(asAdmin(get("/reservations/{id}", id))).getStatus()).isEqualTo(403);
        assertThat(call(asMerchant(OWNER, get("/reservations/{id}", id))).getStatus()).isEqualTo(403);
    }

    @Test
    void itStillAnswersWhileRedisIsDown() throws Exception {
        UUID id = reservation(OWNER, "ORDERED", 412L, null);
        pauseRedis();

        MockHttpServletResponse response = ask(OWNER, id.toString());

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response).get("orderId").asLong()).isEqualTo(412);
    }
}
