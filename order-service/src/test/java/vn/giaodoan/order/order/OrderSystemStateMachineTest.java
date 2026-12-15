package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import vn.giaodoan.order.outbox.OrderEventWriter;

/**
 * Bước hệ thống của máy trạng thái (tasks.md T029; research.md D156, FR-161–FR-165): bốn {@link SystemAction} trên bảy
 * trạng thái. Đúng bốn cặp hợp lệ trong hai mươi tám cặp; mọi cặp khác bị từ chối. {@code CONFIRM} và {@code REJECT} chỉ
 * từ {@code PENDING_CONFIRMATION}: đơn {@code PENDING_PAYMENT} không bị quán xử lý.
 */
class OrderSystemStateMachineTest {

    private record Expected(OrderStatus to, CancelReason reason, String event) {
    }

    /** Đúng bốn cặp hợp lệ của bảng D156 (không kể ba thao tác của khách và quán đã có ở {@link OrderAction}). */
    private static final Map<String, Expected> VALID = Map.of(
            key(OrderStatus.PENDING_PAYMENT, SystemAction.PAYMENT_COMPLETED),
            new Expected(OrderStatus.PENDING_CONFIRMATION, null, null),
            key(OrderStatus.PENDING_PAYMENT, SystemAction.PAYMENT_FAILED),
            new Expected(OrderStatus.CANCELLED, CancelReason.PAYMENT_FAILED, OrderEventWriter.CANCELLED),
            key(OrderStatus.PENDING_PAYMENT, SystemAction.PAYMENT_TIMEOUT),
            new Expected(OrderStatus.CANCELLED, CancelReason.PAYMENT_TIMEOUT, OrderEventWriter.CANCELLED),
            key(OrderStatus.PENDING_CONFIRMATION, SystemAction.CONFIRMATION_TIMEOUT),
            new Expected(OrderStatus.CANCELLED, CancelReason.CONFIRMATION_TIMEOUT, OrderEventWriter.CANCELLED));

    private static String key(OrderStatus from, SystemAction action) {
        return from + "/" + action;
    }

    static Stream<Arguments> everyPair() {
        List<Arguments> pairs = new ArrayList<>();
        for (OrderStatus from : OrderStatus.values()) {
            for (SystemAction action : SystemAction.values()) {
                pairs.add(Arguments.of(from, action));
            }
        }
        return pairs.stream();
    }

    @ParameterizedTest(name = "{0} + {1}")
    @MethodSource("everyPair")
    void everyPairFollowsTheTable(OrderStatus from, SystemAction action) {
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
    void exactlyFourPairsOutOfTwentyEightAreValid() {
        long valid = everyPair().filter(args -> OrderStateMachine
                .transition((OrderStatus) args.get()[0], (SystemAction) args.get()[1]).isPresent()).count();

        assertThat(OrderStatus.values().length * SystemAction.values().length).isEqualTo(28);
        assertThat(valid).isEqualTo(4);
    }

    @Test
    void thereAreExactlyTheFourSystemActions() {
        assertThat(SystemAction.values()).containsExactly(SystemAction.PAYMENT_COMPLETED,
                SystemAction.PAYMENT_FAILED, SystemAction.PAYMENT_TIMEOUT, SystemAction.CONFIRMATION_TIMEOUT);
    }

    @Test
    void theSystemIsTheActorOfEverySystemAction() {
        for (SystemAction action : SystemAction.values()) {
            assertThat(action.actor()).as(action.name()).isEqualTo(ActorType.SYSTEM);
        }
    }

    @Test
    void confirmAndRejectOnlyFromPendingConfirmation() {
        for (OrderStatus from : OrderStatus.values()) {
            boolean pendingConfirmation = from == OrderStatus.PENDING_CONFIRMATION;
            assertThat(OrderStateMachine.transition(from, OrderAction.CONFIRM).isPresent()).as("CONFIRM từ " + from)
                    .isEqualTo(pendingConfirmation);
            assertThat(OrderStateMachine.transition(from, OrderAction.REJECT).isPresent()).as("REJECT từ " + from)
                    .isEqualTo(pendingConfirmation);
        }
    }

    @Test
    void aPendingPaymentOrderIsNeverSetForTheMerchantToConfirmOrReject() {
        assertThat(OrderStateMachine.transition(OrderStatus.PENDING_PAYMENT, OrderAction.CONFIRM)).isEmpty();
        assertThat(OrderStateMachine.transition(OrderStatus.PENDING_PAYMENT, OrderAction.REJECT)).isEmpty();
        assertThat(OrderStateMachine.transition(OrderStatus.PENDING_PAYMENT, OrderAction.START_PREPARING)).isEmpty();
    }

    @Test
    void terminalAndLaterStatesHaveNoSystemStep() {
        for (OrderStatus from : List.of(OrderStatus.CONFIRMED, OrderStatus.PREPARING, OrderStatus.DELIVERING,
                OrderStatus.COMPLETED, OrderStatus.CANCELLED)) {
            for (SystemAction action : SystemAction.values()) {
                assertThat(OrderStateMachine.transition(from, action)).as(from + " + " + action).isEmpty();
            }
        }
    }
}
