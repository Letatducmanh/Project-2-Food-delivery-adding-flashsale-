package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Vân tay của thân {@code POST /orders} (củng cố sau 011, việc 1): SHA-256 dạng hex của tám trường đã chuẩn hóa. Thuần, không
 * Spring.
 */
class OrderFingerprintTest {

    private static PlaceOrderRequest base() {
        return new PlaceOrderRequest(PaymentMethod.COD, 105_000, "Nguyễn Văn A", "0901234567", "12 Lý Thường Kiệt",
                "Phường Hàng Bài", "Hà Nội", "Gọi trước khi tới");
    }

    private enum Field {
        PAYMENT_METHOD(r -> new PlaceOrderRequest(PaymentMethod.VNPAY, r.expectedTotal(), r.recipientName(),
                r.recipientPhone(), r.deliveryStreet(), r.deliveryWard(), r.deliveryProvince(), r.deliveryNote())),
        EXPECTED_TOTAL(r -> new PlaceOrderRequest(r.paymentMethod(), r.expectedTotal() + 1, r.recipientName(),
                r.recipientPhone(), r.deliveryStreet(), r.deliveryWard(), r.deliveryProvince(), r.deliveryNote())),
        RECIPIENT_NAME(r -> new PlaceOrderRequest(r.paymentMethod(), r.expectedTotal(), "Nguyễn Văn B",
                r.recipientPhone(), r.deliveryStreet(), r.deliveryWard(), r.deliveryProvince(), r.deliveryNote())),
        RECIPIENT_PHONE(r -> new PlaceOrderRequest(r.paymentMethod(), r.expectedTotal(), r.recipientName(),
                "0901234568", r.deliveryStreet(), r.deliveryWard(), r.deliveryProvince(), r.deliveryNote())),
        STREET(r -> new PlaceOrderRequest(r.paymentMethod(), r.expectedTotal(), r.recipientName(), r.recipientPhone(),
                "13 Lý Thường Kiệt", r.deliveryWard(), r.deliveryProvince(), r.deliveryNote())),
        WARD(r -> new PlaceOrderRequest(r.paymentMethod(), r.expectedTotal(), r.recipientName(), r.recipientPhone(),
                r.deliveryStreet(), "Phường Khác", r.deliveryProvince(), r.deliveryNote())),
        PROVINCE(r -> new PlaceOrderRequest(r.paymentMethod(), r.expectedTotal(), r.recipientName(), r.recipientPhone(),
                r.deliveryStreet(), r.deliveryWard(), "Đà Nẵng", r.deliveryNote())),
        NOTE(r -> new PlaceOrderRequest(r.paymentMethod(), r.expectedTotal(), r.recipientName(), r.recipientPhone(),
                r.deliveryStreet(), r.deliveryWard(), r.deliveryProvince(), "Để ở cổng"));

        private final UnaryOperator<PlaceOrderRequest> change;

        Field(UnaryOperator<PlaceOrderRequest> change) {
            this.change = change;
        }
    }

    @Test
    void itIsSha256InLowercaseHex() {
        assertThat(OrderFingerprint.of(base())).matches("[0-9a-f]{64}");
    }

    @Test
    void theSameRequestGivesTheSameFingerprint() {
        assertThat(OrderFingerprint.of(base())).isEqualTo(OrderFingerprint.of(base()));
    }

    @ParameterizedTest
    @EnumSource(Field.class)
    void changingAnyFieldChangesTheFingerprint(Field field) {
        assertThat(OrderFingerprint.of(field.change.apply(base()))).isNotEqualTo(OrderFingerprint.of(base()));
    }

    @Test
    void anAbsentNoteDiffersFromAnEmptyLookingOneOnlyByBeingNull() {
        PlaceOrderRequest none = new PlaceOrderRequest(PaymentMethod.COD, 105_000, "Nguyễn Văn A", "0901234567",
                "12 Lý Thường Kiệt", "Phường Hàng Bài", "Hà Nội", null);

        assertThat(OrderFingerprint.of(none)).isEqualTo(OrderFingerprint.of(none)).isNotEqualTo(OrderFingerprint.of(base()));
    }

    @Test
    void movingTextBetweenAdjacentFieldsChangesTheFingerprint() {
        // Không nhầm ("ab", "c") với ("a", "bc"): mỗi trường có độ dài đi kèm
        PlaceOrderRequest first = new PlaceOrderRequest(PaymentMethod.COD, 1, "ab", "0901234567", "c", "w", "p", null);
        PlaceOrderRequest second = new PlaceOrderRequest(PaymentMethod.COD, 1, "a", "0901234567", "bc", "w", "p", null);

        assertThat(OrderFingerprint.of(first)).isNotEqualTo(OrderFingerprint.of(second));
    }
}
