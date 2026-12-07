package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Tính tiền của đơn và giỏ (FR-025): tiền là {@code long} đồng. */
class OrderPricingTest {

    @Test
    void lineTotalIsUnitPriceTimesQuantity() {
        assertThat(OrderPricing.lineTotal(45_000, 2)).isEqualTo(90_000);
        assertThat(OrderPricing.lineTotal(1, 99)).isEqualTo(99);
    }

    @Test
    void pricesAnOrder() {
        OrderPricing pricing = OrderPricing.of(
                List.of(new OrderPricing.Line(45_000, 2), new OrderPricing.Line(30_000, 1)), 15_000);

        assertThat(pricing.lineTotals()).containsExactly(90_000L, 30_000L);
        assertThat(pricing.subtotal()).isEqualTo(120_000);
        assertThat(pricing.shippingFee()).isEqualTo(15_000);
        assertThat(pricing.discount()).isZero();
        assertThat(pricing.total()).isEqualTo(135_000);
    }

    @Test
    void totalIsSubtotalPlusShippingFee() {
        assertThat(OrderPricing.total(120_000, 15_000)).isEqualTo(135_000);
        assertThat(OrderPricing.total(0, 15_000)).isEqualTo(15_000);
    }

    @Test
    void aZeroShippingFee() {
        OrderPricing pricing = OrderPricing.of(List.of(new OrderPricing.Line(45_000, 2)), 0);

        assertThat(pricing.shippingFee()).isZero();
        assertThat(pricing.total()).isEqualTo(90_000);
    }

    @Test
    void largeAmountsDoNotOverflow() {
        List<OrderPricing.Line> lines = Collections.nCopies(30, new OrderPricing.Line(10_000_000, 99));

        OrderPricing pricing = OrderPricing.of(lines, 50_000);

        assertThat(pricing.subtotal()).isEqualTo(29_700_000_000L);
        assertThat(pricing.total()).isEqualTo(29_700_050_000L);
    }

    @Test
    void overflowIsAnErrorNotAWrongAmount() {
        assertThatThrownBy(() -> OrderPricing.lineTotal(Long.MAX_VALUE / 2, 3)).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void anEmptyOrderCannotBePriced() {
        assertThatThrownBy(() -> OrderPricing.of(List.of(), 15_000)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invalidLinesAndFeesAreRejected() {
        assertThatThrownBy(() -> OrderPricing.of(List.of(new OrderPricing.Line(0, 1)), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OrderPricing.of(List.of(new OrderPricing.Line(1000, 0)), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OrderPricing.of(List.of(new OrderPricing.Line(1000, 100)), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OrderPricing.of(List.of(new OrderPricing.Line(1000, 1)), -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
