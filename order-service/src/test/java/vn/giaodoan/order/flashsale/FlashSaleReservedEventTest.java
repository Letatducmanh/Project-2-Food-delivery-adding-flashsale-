package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import tools.jackson.databind.json.JsonMapper;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.order.support.FlashSaleEventFixtures;

/**
 * Đọc {@code FlashSaleReserved} (tính năng 015, T006; contracts/flashsale-events-consumer.md mục 3; FR-103, FR-109,
 * FR-403): trường bắt buộc, kiểu, độ dài cột; thông báo lỗi chỉ có TÊN trường; hết hạn đúng khi {@code expiresAt <= now}.
 */
class FlashSaleReservedEventTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant EXPIRES = Instant.parse("2026-12-25T10:05:00Z");

    private static FlashSaleReservedEvent read(FlashSaleEventFixtures fixtures) {
        return FlashSaleReservedEvent.from(EventEnvelope.parse(FlashSaleEventFixtures.TOPIC, fixtures.json(), JSON));
    }

    private static FlashSaleEventFixtures event() {
        return FlashSaleEventFixtures.reserved();
    }

    @Test
    void aValidEventIsReadWithEveryFieldTheOrderNeeds() {
        FlashSaleEventFixtures fixtures = event();
        assertThat(fixtures.fieldCount()).as("hợp đồng 014 có 23 trường").isEqualTo(23);

        FlashSaleReservedEvent read = read(fixtures);

        assertThat(read.reservationId()).isEqualTo(fixtures.reservationId());
        assertThat(read.customerId()).isEqualTo(501);
        assertThat(read.dishId()).isEqualTo(901);
        assertThat(read.dishName()).isEqualTo("Cơm tấm sườn bì chả");
        assertThat(read.dishImageUrl()).isEqualTo("https://example.com/com-tam.jpg");
        assertThat(read.restaurantId()).isEqualTo(144);
        assertThat(read.restaurantName()).isEqualTo("Quán Cơm Tấm Ba Ghiền");
        assertThat(read.merchantId()).isEqualTo(77);
        assertThat(read.originalPrice()).isEqualTo(50_000);
        assertThat(read.salePrice()).isEqualTo(30_000);
        assertThat(read.quantity()).isEqualTo(2);
        assertThat(read.expiresAt()).isEqualTo(EXPIRES);
        assertThat(read.recipientName()).isEqualTo(FlashSaleEventFixtures.NAME_MARK);
        assertThat(read.recipientPhone()).isEqualTo(FlashSaleEventFixtures.PHONE_MARK);
        assertThat(read.deliveryStreet()).isEqualTo(FlashSaleEventFixtures.STREET_MARK);
        assertThat(read.deliveryWard()).isEqualTo(FlashSaleEventFixtures.WARD_MARK);
        assertThat(read.deliveryProvince()).isEqualTo(FlashSaleEventFixtures.PROVINCE_MARK);
        assertThat(read.deliveryNote()).isEqualTo(FlashSaleEventFixtures.NOTE_MARK);
    }

    @Test
    void theImageAndTheNoteMayBeNull() {
        FlashSaleReservedEvent read = read(event().with("dishImageUrl", null).with("deliveryNote", null));

        assertThat(read.dishImageUrl()).isNull();
        assertThat(read.deliveryNote()).isNull();
    }

    @Test
    void valuesAtTheColumnLengthAreAccepted() {
        read(event().with("dishName", "ơ".repeat(150)).with("restaurantName", "ơ".repeat(150))
                .with("recipientName", "ơ".repeat(100)).with("recipientPhone", "0".repeat(15))
                .with("deliveryStreet", "ơ".repeat(255)).with("deliveryWard", "ơ".repeat(100))
                .with("deliveryProvince", "ơ".repeat(100)).with("deliveryNote", "ơ".repeat(255))
                .with("dishImageUrl", "u".repeat(500)).with("quantity", 99).with("originalPrice", 30_000));
    }

    static Stream<Arguments> missingFields() {
        return Stream.of("reservationId", "customerId", "dishId", "restaurantId", "merchantId", "quantity",
                "salePrice", "originalPrice", "expiresAt", "dishName", "restaurantName", "recipientName",
                "recipientPhone", "deliveryStreet", "deliveryWard", "deliveryProvince").map(Arguments::of);
    }

    @ParameterizedTest
    @MethodSource("missingFields")
    void aMissingOrNullRequiredFieldIsAnInvalidEventNamingTheField(String field) {
        assertInvalid(event().without(field), field);
        assertInvalid(event().with(field, null), field);
    }

    static Stream<Arguments> wrongValues() {
        return Stream.of(
                Arguments.of("reservationId", "khong-phai-uuid-9999"),
                Arguments.of("reservationId", "1-1-1-1-1"),
                Arguments.of("reservationId", 12),
                Arguments.of("customerId", 0),
                Arguments.of("customerId", -9999),
                Arguments.of("customerId", "9999"),
                Arguments.of("dishId", 9999.5),
                Arguments.of("restaurantId", "9999"),
                Arguments.of("merchantId", 0),
                Arguments.of("quantity", 0),
                Arguments.of("quantity", 100),
                Arguments.of("quantity", "9999"),
                Arguments.of("salePrice", 0),
                Arguments.of("salePrice", -9999),
                Arguments.of("salePrice", "9999"),
                Arguments.of("originalPrice", 29_999),
                Arguments.of("expiresAt", "hom-nay-9999"),
                Arguments.of("expiresAt", 1_766_000_000),
                Arguments.of("dishName", "   "),
                Arguments.of("dishName", 9999),
                Arguments.of("dishName", "a".repeat(151)),
                Arguments.of("restaurantName", "a".repeat(151)),
                Arguments.of("recipientName", "a".repeat(101)),
                Arguments.of("recipientName", ""),
                Arguments.of("recipientPhone", "0".repeat(16)),
                Arguments.of("deliveryStreet", "a".repeat(256)),
                Arguments.of("deliveryWard", "a".repeat(101)),
                Arguments.of("deliveryProvince", "a".repeat(101)),
                Arguments.of("deliveryNote", "a".repeat(256)),
                Arguments.of("deliveryNote", 9999),
                Arguments.of("dishImageUrl", "u".repeat(501)),
                Arguments.of("dishImageUrl", 9999));
    }

    @ParameterizedTest
    @MethodSource("wrongValues")
    void aWrongTypeValueOrLengthIsAnInvalidEventThatNeverRepeatsTheValue(String field, Object value) {
        InvalidEventException ex = assertInvalid(event().with(field, value), field);

        String text = String.valueOf(value);
        if (text.length() >= 4 && !text.isBlank()) {
            assertThat(ex.getMessage()).doesNotContain(text);
        }
    }

    private static InvalidEventException assertInvalid(FlashSaleEventFixtures fixtures, String field) {
        InvalidEventException ex = org.assertj.core.api.Assertions.catchThrowableOfType(InvalidEventException.class,
                () -> read(fixtures));
        assertThat(ex).as("phải là thông điệp hỏng: %s", field).isNotNull();
        assertThat(ex.getMessage()).contains(field).doesNotContain(FlashSaleEventFixtures.MARKS);
        assertThat(ex.getCause()).isNull();
        return ex;
    }

    @Test
    void itIsExpiredExactlyWhenExpiresAtIsNotAfterNow() {
        FlashSaleReservedEvent read = read(event().expiresAt(EXPIRES));

        assertThat(read.expiredAt(EXPIRES.minusMillis(1))).as("còn 1 ms").isFalse();
        assertThat(read.expiredAt(EXPIRES)).as("đúng ranh giới").isTrue();
        assertThat(read.expiredAt(EXPIRES.plusMillis(1))).as("quá 1 ms").isTrue();
    }

    @Test
    void anEventWithoutAKnownShapeStillNeedsTheEnvelope() {
        assertThatThrownBy(() -> read(event().without("eventId"))).isInstanceOf(InvalidEventException.class);
    }
}
