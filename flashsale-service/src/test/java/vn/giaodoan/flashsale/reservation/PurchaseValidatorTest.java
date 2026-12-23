package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;

/**
 * Kiểm và chuẩn hóa thân {@code POST /reservations} (tính năng 014, T012; US1-9, FR-103; contracts/purchase-api.md mục 2;
 * quy tắc giao hàng sao từ {@code PlaceOrderValidator} của 008). Không cần Spring hay Docker.
 */
class PurchaseValidatorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final PurchaseValidator validator = new PurchaseValidator(JSON);

    private static Map<String, Object> validBody() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("itemId", 31);
        body.put("quantity", 2);
        body.put("recipientName", "Nguyễn Văn A");
        body.put("recipientPhone", "090 123.4567");
        body.put("deliveryStreet", "12 Lê Lợi");
        body.put("deliveryWard", "Bến Nghé");
        body.put("deliveryProvince", "TP. Hồ Chí Minh");
        body.put("deliveryNote", "Gọi trước khi giao");
        return body;
    }

    private PurchaseRequest validate(Map<String, Object> body) {
        return validator.validate(JSON.writeValueAsString(body));
    }

    private static Map<String, Object> with(String field, Object value) {
        Map<String, Object> body = validBody();
        body.put(field, value);
        return body;
    }

    private void assertRejected(String rawBody, String... fields) {
        assertThatThrownBy(() -> validator.validate(rawBody))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(ex.errors()).extracting(FieldError::field).containsExactlyInAnyOrder(fields);
                    assertThat(ex.details()).isNull();
                });
    }

    private void assertFieldRejected(String field, Object value) {
        assertRejected(JSON.writeValueAsString(with(field, value)), field);
    }

    @Test
    void aValidBodyIsReadAndThePhoneIsNormalised() {
        assertThat(validate(validBody())).isEqualTo(new PurchaseRequest(31, 2, "Nguyễn Văn A", "0901234567",
                "12 Lê Lợi", "Bến Nghé", "TP. Hồ Chí Minh", "Gọi trước khi giao"));
    }

    @Test
    void textIsTrimmedAndABlankNoteBecomesNull() {
        Map<String, Object> body = with("recipientName", "  Bình  ");
        body.put("deliveryNote", "   ");

        PurchaseRequest request = validate(body);

        assertThat(request.recipientName()).isEqualTo("Bình");
        assertThat(request.deliveryNote()).isNull();
    }

    @Test
    void aMissingNoteIsNullAndUnknownFieldsAreIgnored() {
        Map<String, Object> body = validBody();
        body.remove("deliveryNote");
        body.put("customerId", 999);
        body.put("unitPrice", 1);

        assertThat(validate(body).deliveryNote()).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 99})
    void quantityAtBothBoundsIsAccepted(int quantity) {
        assertThat(validate(with("quantity", quantity)).quantity()).isEqualTo(quantity);
    }

    static List<Object> badQuantities() {
        return java.util.Arrays.asList(null, 0, -1, 100, 1.5, "1", true, 4_294_967_297L);
    }

    @ParameterizedTest
    @MethodSource("badQuantities")
    void quantityOutsideOneToNinetyNineIsRejected(Object quantity) {
        assertFieldRejected("quantity", quantity);
    }

    static List<Object> badItemIds() {
        return java.util.Arrays.asList(null, 0, -31, 1.5, "31", true,
                new java.math.BigInteger("99999999999999999999"));
    }

    @ParameterizedTest
    @MethodSource("badItemIds")
    void itemIdThatIsNotAPositiveIntegerIsRejected(Object itemId) {
        assertFieldRejected("itemId", itemId);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "090123456", "09012345678", "1901234567", "+84901234567", "090-123-4567", "09012345ab"})
    void aPhoneThatDoesNotMatchTheRuleIsRejected(String phone) {
        assertFieldRejected("recipientPhone", phone);
    }

    @ParameterizedTest
    @ValueSource(strings = {"recipientName:100", "deliveryStreet:255", "deliveryWard:100", "deliveryProvince:100",
            "deliveryNote:255"})
    void theLengthLimitCountsCodePoints(String rule) {
        String field = rule.substring(0, rule.indexOf(':'));
        int max = Integer.parseInt(rule.substring(rule.indexOf(':') + 1));

        // ký tự ngoài BMP: hai đơn vị UTF-16 nhưng là một code point
        assertThat(validate(with(field, "🍜".repeat(max)))).isNotNull().extracting(PurchaseRequest::itemId)
                .isEqualTo(31L);
        assertFieldRejected(field, "a".repeat(max + 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"recipientName", "deliveryStreet", "deliveryWard", "deliveryProvince"})
    void aRequiredTextThatIsMissingBlankOrNotAStringIsRejected(String field) {
        assertFieldRejected(field, null);
        assertFieldRejected(field, "   ");
        assertFieldRejected(field, 12);
    }

    @Test
    void everyErrorIsCollectedIntoOneAnswer() {
        assertRejected("{}", "itemId", "quantity", "recipientName", "recipientPhone", "deliveryStreet", "deliveryWard",
                "deliveryProvince");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "{", "[]", "31", "\"x\"", "null"})
    void aBodyThatIsNotAJsonObjectIsRejected(String rawBody) {
        assertRejected(rawBody);
    }

    @Test
    void errorMessagesNeverRepeatWhatTheCallerSent() {
        Map<String, Object> body = validBody();
        body.put("recipientName", "BIMATTEN".repeat(20));
        body.put("recipientPhone", "BIMATSDT");
        body.put("deliveryStreet", "BIMATDUONG".repeat(40));

        assertThatThrownBy(() -> validate(body))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(
                        ex.getMessage() + ex.errors().stream().map(FieldError::toString).toList())
                        .doesNotContain("BIMAT"));
    }

    @Test
    void theRequestDoesNotPrintPersonalData() {
        assertThat(validate(validBody()).toString()).contains("31").doesNotContain("Nguyễn", "0901234567", "Lê Lợi");
    }
}
