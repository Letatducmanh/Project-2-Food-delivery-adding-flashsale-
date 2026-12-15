package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.giaodoan.order.outbox.OrderEventWriter;

/** Máy trạng thái của đơn (FR-042, data-model.md mục 2, SC-004): đủ 7 trạng thái × 6 thao tác. */
class OrderStateMachineTest {

    private record Expected(OrderStatus to, CancelReason reason, String event) {
    }

    /** Đúng bảy cặp hợp lệ của {@link OrderAction}: sáu cặp của 008 và khách hủy đơn {@code PENDING_PAYMENT} (011, D156). */
    private static final Map<String, Expected> VALID = Map.of(
            key(OrderStatus.PENDING_CONFIRMATION, OrderAction.CONFIRM),
            new Expected(OrderStatus.CONFIRMED, null, OrderEventWriter.CONFIRMED),
            key(OrderStatus.PENDING_CONFIRMATION, OrderAction.REJECT),
            new Expected(OrderStatus.CANCELLED, CancelReason.RESTAURANT_REJECTED, OrderEventWriter.CANCELLED),
            key(OrderStatus.CONFIRMED, OrderAction.START_PREPARING),
            new Expected(OrderStatus.PREPARING, null, null),
            key(OrderStatus.PREPARING, OrderAction.START_DELIVERING),
            new Expected(OrderStatus.DELIVERING, null, OrderEventWriter.DELIVERING),
            key(OrderStatus.DELIVERING, OrderAction.COMPLETE),
            new Expected(OrderStatus.COMPLETED, null, OrderEventWriter.COMPLETED),
            key(OrderStatus.PENDING_CONFIRMATION, OrderAction.CANCEL),
            new Expected(OrderStatus.CANCELLED, CancelReason.CUSTOMER_CANCELLED, OrderEventWriter.CANCELLED),
            key(OrderStatus.PENDING_PAYMENT, OrderAction.CANCEL),
            new Expected(OrderStatus.CANCELLED, CancelReason.CUSTOMER_CANCELLED, OrderEventWriter.CANCELLED));

    private static String key(OrderStatus from, OrderAction action) {
        return from + "/" + action;
    }

    static Stream<Arguments> everyPair() {
        List<Arguments> pairs = new ArrayList<>();
        for (OrderStatus from : OrderStatus.values()) {
            for (OrderAction action : OrderAction.values()) {
                pairs.add(Arguments.of(from, action));
            }
        }
        return pairs.stream();
    }

    @ParameterizedTest(name = "{0} + {1}")
    @MethodSource("everyPair")
    void everyPairFollowsTheTable(OrderStatus from, OrderAction action) {
        Optional<OrderStateMachine.Transition> transition = OrderStateMachine.transition(from, action);
        Expected expected = VALID.get(key(from, action));

        if (expected == null) {
            assertThat(transition).as("%s + %s phải bị từ chối", from, action).isEmpty();
        } else {
            assertThat(transition).as("%s + %s phải hợp lệ", from, action).isPresent();
            assertThat(transition.get().to()).isEqualTo(expected.to());
            assertThat(transition.get().cancelReason()).isEqualTo(expected.reason());
            assertThat(transition.get().eventType()).isEqualTo(expected.event());
        }
    }

    @Test
    void exactlySevenPairsOutOfFortyTwoAreValid() {
        long valid = everyPair().filter(args -> OrderStateMachine
                .transition((OrderStatus) args.get()[0], (OrderAction) args.get()[1]).isPresent()).count();

        assertThat(OrderStatus.values().length * OrderAction.values().length).isEqualTo(42);
        assertThat(valid).isEqualTo(7);
    }

    @Test
    void theOnlyWayOutOfDeliveringIsComplete() {
        for (OrderAction action : OrderAction.values()) {
            assertThat(OrderStateMachine.transition(OrderStatus.DELIVERING, action).isPresent())
                    .as(action.name()).isEqualTo(action == OrderAction.COMPLETE);
        }
    }

    @Test
    void rejectOnlyFromPendingConfirmationAndCancelFromPendingPaymentOrConfirmation() {
        for (OrderStatus from : OrderStatus.values()) {
            boolean pendingConfirmation = from == OrderStatus.PENDING_CONFIRMATION;
            boolean cancellable = pendingConfirmation || from == OrderStatus.PENDING_PAYMENT;
            assertThat(OrderStateMachine.transition(from, OrderAction.REJECT).isPresent()).as(from.name())
                    .isEqualTo(pendingConfirmation);
            assertThat(OrderStateMachine.transition(from, OrderAction.CANCEL).isPresent()).as(from.name())
                    .isEqualTo(cancellable);
        }
    }

    @Test
    void terminalStatesHaveNoWayOut() {
        for (OrderAction action : OrderAction.values()) {
            assertThat(OrderStateMachine.transition(OrderStatus.COMPLETED, action)).isEmpty();
            assertThat(OrderStateMachine.transition(OrderStatus.CANCELLED, action)).isEmpty();
        }
    }

    @Test
    void actionsHaveTheirPathNamesAndActors() {
        assertThat(OrderAction.START_PREPARING.path()).isEqualTo("start-preparing");
        assertThat(OrderAction.START_DELIVERING.path()).isEqualTo("start-delivering");
        assertThat(OrderAction.CANCEL.actor()).isEqualTo(ActorType.CUSTOMER);
        assertThat(OrderAction.CONFIRM.actor()).isEqualTo(ActorType.MERCHANT);
    }
}
