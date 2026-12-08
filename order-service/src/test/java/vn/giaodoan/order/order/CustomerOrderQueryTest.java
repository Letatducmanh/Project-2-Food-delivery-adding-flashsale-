package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Khách xem đơn của mình (FR-030, FR-031, contracts/order-api.md mục 2–3, common.md mục 6): danh sách có phân trang và
 * lọc, chi tiết kèm dòng thời gian; đơn của khách khác giống hệt đơn không tồn tại.
 */
class CustomerOrderQueryTest extends OrderIntegrationTest {

    private static final long ME_ID = 501;
    private static final long OTHER_ID = 502;
    private static final Identity ME = asCustomer(ME_ID);
    private static final Instant T0 = Instant.parse("2026-12-07T03:00:00Z");

    private OrderFixtures.Spec mine() {
        return OrderFixtures.order().customer(ME_ID);
    }

    private OrderFixtures fixtures;

    private long insert(OrderFixtures.Spec spec) {
        if (fixtures == null) {
            fixtures = new OrderFixtures(jdbc);
        }
        return fixtures.insert(spec);
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(order -> ids.add(order.get("id").asLong()));
        return ids;
    }

    private static List<String> fieldsOf(JsonNode body) {
        List<String> fields = new ArrayList<>();
        body.get("errors").forEach(error -> fields.add(error.get("field").asString()));
        return fields;
    }

    @Nested
    class Listing {

        @Test
        void onlyMyOrdersNewestFirstThenHighestIdFirst() {
            long old = insert(mine().createdAt(T0));
            long sameTimeA = insert(mine().createdAt(T0.plusSeconds(60)));
            long sameTimeB = insert(mine().createdAt(T0.plusSeconds(60)));
            insert(OrderFixtures.order().customer(OTHER_ID).createdAt(T0.plusSeconds(120)));

            Response response = get("/orders", ME);

            assertThat(response.status()).isEqualTo(200);
            assertThat(ids(response.json())).containsExactly(sameTimeB, sameTimeA, old);
            assertThat(response.json().get("totalElements").asLong()).isEqualTo(3);
            assertThat(response.json().get("page").asInt()).isZero();
            assertThat(response.json().get("size").asInt()).isEqualTo(20);
        }

        @Test
        void aSummaryHasTheContractFields() {
            long id = insert(mine().quantity(3));

            JsonNode summary = get("/orders", ME).json().get("content").get(0);

            assertThat(summary.get("id").asLong()).isEqualTo(id);
            assertThat(summary.get("orderCode").asString()).startsWith("DH");
            assertThat(summary.get("restaurantName").asString()).isEqualTo("Bún Chả Hàng Mành");
            assertThat(summary.get("status").asString()).isEqualTo("PENDING_CONFIRMATION");
            assertThat(summary.get("paymentMethod").asString()).isEqualTo("COD");
            assertThat(summary.get("totalAmount").asLong()).isEqualTo(3 * 45_000 + 15_000);
            assertThat(summary.get("itemCount").asInt()).isEqualTo(3);
            assertThat(Instant.parse(summary.get("createdAt").asString())).isEqualTo(T0);
        }

        @Test
        void itemCountIsTheTotalQuantityOfAllLines() {
            long id = insert(mine().quantity(2));
            jdbc.update("INSERT INTO order_items (order_id, dish_id, dish_name, unit_price, quantity, line_total)"
                    + " VALUES (?, 902, 'Nem rán', 30000, 4, 120000)", id);

            assertThat(get("/orders", ME).json().get("content").get(0).get("itemCount").asInt()).isEqualTo(6);
        }

        @Test
        void pages() {
            for (int i = 0; i < 5; i++) {
                insert(mine().createdAt(T0.plusSeconds(i)));
            }

            JsonNode page = get("/orders?page=1&size=2", ME).json();

            assertThat(page.get("content")).hasSize(2);
            assertThat(page.get("page").asInt()).isEqualTo(1);
            assertThat(page.get("size").asInt()).isEqualTo(2);
            assertThat(page.get("totalElements").asLong()).isEqualTo(5);
            assertThat(page.get("totalPages").asInt()).isEqualTo(3);
            assertThat(get("/orders?page=9&size=2", ME).json().get("content")).isEmpty();
        }

        @Test
        void invalidPageSizeAndStatusAreGatheredIntoOne400() {
            Response response = get("/orders?page=-1&size=101&status=ABC", ME);

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
            assertThat(fieldsOf(response.json())).containsExactlyInAnyOrder("page", "size", "status");
            assertThat(fieldsOf(get("/orders?size=0", ME).json())).containsExactly("size");
            assertThat(fieldsOf(get("/orders?status=pending_confirmation", ME).json())).containsExactly("status");
        }

        @Test
        void filtersByStatus() {
            insert(mine());
            long cancelled = insert(mine().status("CANCELLED"));
            insert(OrderFixtures.order().customer(OTHER_ID).status("CANCELLED"));

            assertThat(ids(get("/orders?status=CANCELLED", ME).json())).containsExactly(cancelled);
            assertThat(get("/orders?status=COMPLETED", ME).json().get("content")).isEmpty();
        }

        @Test
        void noOrdersIsAnEmptyPage() {
            JsonNode page = get("/orders", ME).json();

            assertThat(page.get("content")).isEmpty();
            assertThat(page.get("totalElements").asLong()).isZero();
            assertThat(page.get("totalPages").asInt()).isZero();
        }
    }

    @Nested
    class Detail {

        @Test
        void hasEveryFieldOfOrderDetail() {
            clock.setInstant(T0.plusSeconds(100));
            long id = insert(mine().createdAt(T0));

            Response response = get("/orders/" + id, ME);

            assertThat(response.status()).isEqualTo(200);
            JsonNode body = response.json();
            List<String> fields = new ArrayList<>();
            body.propertyNames().forEach(fields::add);
            assertThat(fields).containsExactlyInAnyOrder("id", "orderCode", "status", "paymentMethod",
                    "paymentStatus", "restaurant", "recipient", "delivery", "items", "subtotal", "shippingFee",
                    "discountAmount", "totalAmount", "confirmDeadline", "confirmRemainingSeconds", "cancelReason",
                    "cancelNote", "createdAt", "confirmedAt", "preparingAt", "deliveringAt", "completedAt",
                    "cancelledAt", "timeline");
            assertThat(body.get("id").asLong()).isEqualTo(id);
            assertThat(body.get("restaurant").get("id").asLong()).isEqualTo(144);
            assertThat(body.get("recipient").get("name").asString()).isEqualTo("Nguyễn Văn A");
            assertThat(body.get("delivery").get("province").asString()).isEqualTo("Hà Nội");
            assertThat(body.get("delivery").get("note").isNull()).isTrue();
            JsonNode item = body.get("items").get(0);
            assertThat(item.get("dishId").asLong()).isEqualTo(901);
            assertThat(item.get("name").asString()).isEqualTo("Bún chả");
            assertThat(item.get("imageUrl").asString()).isEqualTo("/api/restaurant-service/dishes/901/image");
            assertThat(item.get("unitPrice").asLong()).isEqualTo(45_000);
            assertThat(item.get("quantity").asInt()).isEqualTo(2);
            assertThat(item.get("note").asString()).isEqualTo("ít hành");
            assertThat(item.get("lineTotal").asLong()).isEqualTo(90_000);
            assertThat(body.get("subtotal").asLong()).isEqualTo(90_000);
            assertThat(body.get("shippingFee").asLong()).isEqualTo(15_000);
            assertThat(body.get("discountAmount").asLong()).isZero();
            assertThat(body.get("totalAmount").asLong()).isEqualTo(105_000);
            assertThat(body.get("confirmRemainingSeconds").asLong()).isEqualTo(320);
            assertThat(body.get("cancelReason").isNull()).isTrue();
        }

        @Test
        void theTimelineIsOrderedByTimeThenIdAndHasNoActorId() {
            long id = insert(mine().createdAt(T0));
            jdbc.update("UPDATE orders SET status = 'CANCELLED', cancel_reason = 'RESTAURANT_REJECTED',"
                    + " cancel_note = 'Hết món', cancelled_at = ? WHERE id = ?", Timestamp.from(T0.plusSeconds(5)), id);
            jdbc.update("INSERT INTO order_status_history (order_id, from_status, to_status, actor_type, actor_id,"
                    + " note, created_at) VALUES (?, 'PENDING_CONFIRMATION', 'CANCELLED', 'MERCHANT', 77, 'Hết món', ?)",
                    id, Timestamp.from(T0.plusSeconds(5)));

            JsonNode body = get("/orders/" + id, ME).json();

            JsonNode timeline = body.get("timeline");
            assertThat(timeline).hasSize(2);
            assertThat(timeline.get(0).get("fromStatus").isNull()).isTrue();
            assertThat(timeline.get(0).get("toStatus").asString()).isEqualTo("PENDING_CONFIRMATION");
            assertThat(timeline.get(0).get("actorType").asString()).isEqualTo("CUSTOMER");
            assertThat(Instant.parse(timeline.get(0).get("at").asString())).isEqualTo(T0);
            assertThat(timeline.get(1).get("toStatus").asString()).isEqualTo("CANCELLED");
            assertThat(timeline.get(1).get("note").asString()).isEqualTo("Hết món");
            timeline.forEach(entry -> assertThat(entry.has("actorId")).isFalse());
            assertThat(body.get("cancelReason").asString()).isEqualTo("RESTAURANT_REJECTED");
            assertThat(body.get("cancelNote").asString()).isEqualTo("Hết món");
            assertThat(body.get("confirmRemainingSeconds").isNull()).isTrue();
        }

        @Test
        void entriesWithTheSameTimeAreOrderedById() {
            long id = insert(mine().createdAt(T0));
            jdbc.update("INSERT INTO order_status_history (order_id, from_status, to_status, actor_type, actor_id,"
                    + " created_at) VALUES (?, 'PENDING_CONFIRMATION', 'CONFIRMED', 'MERCHANT', 77, ?)",
                    id, Timestamp.from(T0));

            JsonNode timeline = get("/orders/" + id, ME).json().get("timeline");

            assertThat(timeline.get(0).get("toStatus").asString()).isEqualTo("PENDING_CONFIRMATION");
            assertThat(timeline.get(1).get("toStatus").asString()).isEqualTo("CONFIRMED");
        }

        @Test
        void remainingSecondsIsZeroPastTheDeadline() {
            long id = insert(mine().createdAt(T0));
            clock.setInstant(T0.plusSeconds(3600));

            assertThat(get("/orders/" + id, ME).json().get("confirmRemainingSeconds").asLong()).isZero();
        }
    }

    @Nested
    class Access {

        @Test
        void anotherCustomersOrderLooksExactlyLikeAMissingOrder() {
            long others = insert(OrderFixtures.order().customer(OTHER_ID));

            Response foreign = get("/orders/" + others, ME);
            Response missing = get("/orders/" + (others + 1000), ME);

            assertThat(foreign.status()).isEqualTo(404);
            assertThat(missing.status()).isEqualTo(404);
            JsonNode a = foreign.json();
            JsonNode b = missing.json();
            assertThat(a.get("code").asString()).isEqualTo("ORDER_NOT_FOUND");
            assertThat(a.get("code")).isEqualTo(b.get("code"));
            assertThat(a.get("message")).isEqualTo(b.get("message"));
            List<String> fieldsA = new ArrayList<>();
            a.propertyNames().forEach(fieldsA::add);
            List<String> fieldsB = new ArrayList<>();
            b.propertyNames().forEach(fieldsB::add);
            assertThat(fieldsA).isEqualTo(fieldsB);
        }

        @Test
        void aNonNumericOrderIdIsNotFound() {
            assertThat(get("/orders/abc", ME).json().get("code").asString()).isEqualTo("ORDER_NOT_FOUND");
            assertThat(get("/orders/abc", ME).status()).isEqualTo(404);
        }

        @Test
        void aMerchantCannotUseTheCustomerRoutes() {
            long id = insert(mine());

            assertThat(get("/orders/" + id, asMerchant(77)).status()).isEqualTo(403);
            assertThat(get("/orders", asMerchant(77)).status()).isEqualTo(403);
        }
    }
}
