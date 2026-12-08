package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Quán xem đơn của mình (FR-040, contracts/merchant-order-api.md mục 1–3, US2 kịch bản 1, 2, 11): phạm vi theo
 * {@code merchant_id = X-User-Id}; quán khác → {@code 403}.
 */
class MerchantOrderListTest extends OrderIntegrationTest {

    private static final long OWNER = 77;
    private static final long OTHER_OWNER = 78;
    private static final Identity ME = asMerchant(OWNER);
    private static final Instant T0 = Instant.parse("2026-12-07T03:00:00Z");

    private OrderFixtures fixtures;

    private long insert(OrderFixtures.Spec spec) {
        if (fixtures == null) {
            fixtures = new OrderFixtures(jdbc);
        }
        return fixtures.insert(spec);
    }

    private static OrderFixtures.Spec mine(String status) {
        return OrderFixtures.order().merchant(OWNER).status(status);
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(order -> ids.add(order.get("id").asLong()));
        return ids;
    }

    @Test
    void pendingHasOnlyMyPendingOrdersSoonestDeadlineFirst() {
        clock.setInstant(T0.plusSeconds(60));
        long later = insert(mine("PENDING_CONFIRMATION").createdAt(T0).confirmDeadline(T0.plusSeconds(600)));
        long sooner = insert(mine("PENDING_CONFIRMATION").createdAt(T0.plusSeconds(30))
                .confirmDeadline(T0.plusSeconds(300)));
        long overdue = insert(mine("PENDING_CONFIRMATION").createdAt(T0).confirmDeadline(T0.plusSeconds(10)));
        insert(mine("CONFIRMED"));
        insert(OrderFixtures.order().merchant(OTHER_OWNER));

        JsonNode page = get("/merchant/orders/pending", ME).json();

        assertThat(ids(page)).containsExactly(overdue, sooner, later);
        JsonNode first = page.get("content").get(0);
        assertThat(first.get("confirmRemainingSeconds").asLong()).isZero();
        assertThat(page.get("content").get(1).get("confirmRemainingSeconds").asLong()).isEqualTo(240);
        assertThat(first.get("status").asString()).isEqualTo("PENDING_CONFIRMATION");
        assertThat(first.get("orderCode").asString()).startsWith("DH");
        assertThat(first.get("totalAmount").asLong()).isEqualTo(105_000);
        assertThat(first.get("paymentMethod").asString()).isEqualTo("COD");
        assertThat(first.get("itemCount").asInt()).isEqualTo(2);
        assertThat(first.get("recipientName").asString()).isEqualTo("Nguyễn Văn A");
        assertThat(Instant.parse(first.get("createdAt").asString())).isEqualTo(T0);
        assertThat(Instant.parse(first.get("confirmDeadline").asString())).isEqualTo(T0.plusSeconds(10));
    }

    @Test
    void inProgressHasConfirmedPreparingAndDeliveringOldestFirst() {
        long delivering = insert(mine("DELIVERING").createdAt(T0));
        long confirmed = insert(mine("CONFIRMED").createdAt(T0.plusSeconds(20)));
        long preparing = insert(mine("PREPARING").createdAt(T0.plusSeconds(10)));
        insert(mine("PENDING_CONFIRMATION"));
        insert(mine("COMPLETED"));
        insert(mine("CANCELLED"));
        insert(OrderFixtures.order().merchant(OTHER_OWNER).status("CONFIRMED"));

        JsonNode page = get("/merchant/orders/in-progress", ME).json();

        assertThat(ids(page)).containsExactly(delivering, preparing, confirmed);
        page.get("content").forEach(order -> {
            assertThat(order.get("confirmDeadline").isNull()).isTrue();
            assertThat(order.get("confirmRemainingSeconds").isNull()).isTrue();
        });
    }

    @Test
    void listsArePagedAndValidated() {
        for (int i = 0; i < 3; i++) {
            insert(mine("PENDING_CONFIRMATION").confirmDeadline(T0.plusSeconds(100 + i)));
        }

        JsonNode page = get("/merchant/orders/pending?page=1&size=2", ME).json();
        assertThat(page.get("content")).hasSize(1);
        assertThat(page.get("totalElements").asLong()).isEqualTo(3);
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);

        Response invalid = get("/merchant/orders/in-progress?page=-1&size=0", ME);
        assertThat(invalid.status()).isEqualTo(400);
        assertThat(invalid.json().get("errors")).hasSize(2);
    }

    @Test
    void aMerchantWithoutOrdersGetsEmptyPages() {
        insert(OrderFixtures.order().merchant(OTHER_OWNER));

        assertThat(get("/merchant/orders/pending", ME).json().get("content")).isEmpty();
        assertThat(get("/merchant/orders/in-progress", ME).json().get("totalElements").asLong()).isZero();
    }

    @Test
    void theDetailIsVisibleInEveryStatusIncludingCompletedAndCancelled() {
        for (String status : List.of("PENDING_CONFIRMATION", "CONFIRMED", "COMPLETED", "CANCELLED")) {
            long id = insert(mine(status));

            Response response = get("/merchant/orders/" + id, ME);

            assertThat(response.status()).as(status).isEqualTo(200);
            assertThat(response.json().get("status").asString()).isEqualTo(status);
            assertThat(response.json().get("timeline")).hasSize(1);
        }
    }

    @Test
    void anotherMerchantsOrderIsForbiddenAndAMissingOneNotFound() {
        long others = insert(OrderFixtures.order().merchant(OTHER_OWNER));

        Response forbidden = get("/merchant/orders/" + others, ME);
        assertThat(forbidden.status()).isEqualTo(403);
        assertThat(forbidden.json().get("code").asString()).isEqualTo("FORBIDDEN");

        Response missing = get("/merchant/orders/" + (others + 1000), ME);
        assertThat(missing.status()).isEqualTo(404);
        assertThat(missing.json().get("code").asString()).isEqualTo("ORDER_NOT_FOUND");

        Response notANumber = get("/merchant/orders/abc", ME);
        assertThat(notANumber.status()).isEqualTo(404);
        assertThat(notANumber.json().get("code").asString()).isEqualTo("ORDER_NOT_FOUND");
    }

    @Test
    void aCustomerCannotUseTheMerchantRoutes() {
        assertThat(get("/merchant/orders/pending", asCustomer(501)).status()).isEqualTo(403);
    }
}
