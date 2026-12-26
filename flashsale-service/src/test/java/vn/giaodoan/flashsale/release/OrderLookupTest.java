package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.flashsale.support.FakeOrderServer.fields;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import vn.giaodoan.flashsale.support.FakeOrderServer;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Hỏi order-service về đơn của các lượt giữ (tính năng 015, T056; FR-206; research.md D236;
 * contracts/order-internal-api.md). Mọi trường hợp không chắc chắn phải là {@code UNKNOWN}.
 */
class OrderLookupTest extends FlashSaleIntegrationTest {

    private static final FakeOrderServer ORDERS = new FakeOrderServer();

    @DynamicPropertySource
    static void orderService(DynamicPropertyRegistry registry) {
        registry.add(FakeOrderServer.PROPERTY, ORDERS::baseUrl);
    }

    @Autowired
    private OrderLookup lookup;
    @Autowired
    private CircuitBreakerRegistry circuits;

    @BeforeEach
    void cleanServer() {
        ORDERS.reset();
        circuits.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    private static List<UUID> ids(int count) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(UUID.randomUUID());
        }
        return ids;
    }

    private static OrderAnswer active(long orderId) {
        return new OrderAnswer(OrderAnswer.State.ACTIVE, orderId, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING_PAYMENT", "PENDING_CONFIRMATION", "CONFIRMED", "PREPARING", "DELIVERING"})
    void anOrderStillOnItsWayIsActive(String status) {
        UUID id = UUID.randomUUID();
        ORDERS.order(id, 412, status);

        OrderLookup.Answers answers = lookup.lookup(List.of(id));

        assertThat(answers.reached()).isTrue();
        assertThat(answers.byId()).containsOnly(org.assertj.core.api.Assertions.entry(id, active(412)));
    }

    @Test
    void completedCancelledAndMissingOrdersEachGetTheirAnswer() {
        List<UUID> ids = ids(7);
        ORDERS.order(ids.get(0), 1, "COMPLETED");
        List<String> reasons = List.of("CUSTOMER_CANCELLED", "RESTAURANT_REJECTED", "PAYMENT_FAILED",
                "PAYMENT_TIMEOUT", "CONFIRMATION_TIMEOUT");
        for (int i = 0; i < reasons.size(); i++) {
            ORDERS.order(ids.get(i + 1), i + 2, "CANCELLED", reasons.get(i));
        }

        OrderLookup.Answers answers = lookup.lookup(ids);

        assertThat(answers.reached()).isTrue();
        assertThat(answers.byId()).hasSize(7);
        assertThat(answers.byId().get(ids.get(0))).isEqualTo(new OrderAnswer(OrderAnswer.State.COMPLETED, 1, null));
        for (int i = 0; i < reasons.size(); i++) {
            assertThat(answers.byId().get(ids.get(i + 1)))
                    .isEqualTo(new OrderAnswer(OrderAnswer.State.CANCELLED, i + 2, reasons.get(i)));
        }
        assertThat(answers.byId().get(ids.get(6))).isEqualTo(OrderAnswer.NOT_FOUND);
    }

    @Test
    void anythingUncertainIsUnknownAndNeverNotFound() {
        List<UUID> ids = ids(12);
        UUID absent = ids.get(0);
        ORDERS.omit(absent);
        ORDERS.order(ids.get(1), 1, "REFUNDED");
        ORDERS.order(ids.get(2), 2, "CANCELLED");
        ORDERS.order(ids.get(3), 3, "CANCELLED", "SOMETHING_ELSE");
        ORDERS.entry(ids.get(4), fields(ids.get(4), true, null, "CONFIRMED", null));
        ORDERS.entry(ids.get(5), fields(ids.get(5), false, 5L, null, null));
        ORDERS.entry(ids.get(6), fields(ids.get(6), null, null, null, null));
        ORDERS.entry(ids.get(7), fields(ids.get(7), false, null, null, null),
                fields(ids.get(7), true, 7L, "CONFIRMED", null));
        ORDERS.entry(ids.get(8), fields(ids.get(8), true, 0L, "CONFIRMED", null));
        ORDERS.entry(ids.get(9), fields(ids.get(9), true, 9L, null, null));
        ORDERS.entry(ids.get(10), fields(ids.get(10), false, null, "CONFIRMED", null));
        ORDERS.order(ids.get(11), 11, "CONFIRMED");

        OrderLookup.Answers answers = lookup.lookup(ids);

        assertThat(answers.reached()).isTrue();
        assertThat(answers.byId()).hasSize(12);
        for (int i = 0; i < 11; i++) {
            assertThat(answers.byId().get(ids.get(i))).as("mã thứ %s", i).isEqualTo(OrderAnswer.UNKNOWN);
        }
        assertThat(answers.byId().get(ids.get(11))).as("phần tử đúng vẫn được đọc").isEqualTo(active(11));
    }

    @Test
    void everyIdIsAskedForAsARepeatedParameterInOneRequest() {
        List<UUID> ids = ids(50);

        OrderLookup.Answers answers = lookup.lookup(ids);

        assertThat(ORDERS.requests()).containsExactly(ids);
        assertThat(answers.byId().values()).hasSize(50).containsOnly(OrderAnswer.NOT_FOUND);
    }

    private void assertNothingWasAnswered(List<UUID> ids) {
        OrderLookup.Answers answers = lookup.lookup(ids);

        assertThat(answers.reached()).isFalse();
        assertThat(answers.byId()).containsOnlyKeys(ids);
        assertThat(answers.byId().values()).containsOnly(OrderAnswer.UNKNOWN);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 404, 500, 503})
    void anHttpErrorAnswersNothing(int status) {
        ORDERS.respondWithStatus(status);

        assertNothingWasAnswered(ids(3));
        assertThat(ORDERS.requests()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"orders\":[{", "<html></html>", ""})
    void aBrokenOrEmptyBodyAnswersNothing(String body) {
        ORDERS.respondWithBody(body);

        assertNothingWasAnswered(ids(3));
    }

    @Test
    void aHangingServerAnswersNothing() {
        ORDERS.delayMillis(5_000);

        assertNothingWasAnswered(ids(3));
    }

    @Test
    void aServerThatIsDownAnswersNothing() {
        ORDERS.stop();

        assertNothingWasAnswered(ids(3));
    }

    @Test
    void anOpenCircuitAnswersNothingWithoutCalling() {
        lookup.lookup(ids(1));
        assertThat(circuits.getAllCircuitBreakers()).hasSize(1);
        circuits.getAllCircuitBreakers().forEach(CircuitBreaker::transitionToOpenState);

        assertNothingWasAnswered(ids(3));
        assertThat(ORDERS.requests()).hasSize(1);
    }
}
