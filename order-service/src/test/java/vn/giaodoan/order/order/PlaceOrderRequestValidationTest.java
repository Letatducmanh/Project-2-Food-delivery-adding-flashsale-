package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Kiểm header {@code Idempotency-Key} và thân của {@code POST /orders} (FR-020, contracts/order-api.md mục 1, D88 bước
 * 2, 4, 5). Giỏ trống: thân hợp lệ đi tới bước 6 và nhận {@code 409 CART_EMPTY}, nghĩa là đã qua mọi bước kiểm trước đó.
 */
class PlaceOrderRequestValidationTest extends OrderIntegrationTest {

    private static final Identity ME = asCustomer(501);

    static Map<String, Object> validBody() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("paymentMethod", "COD");
        body.put("expectedTotal", 105_000);
        body.put("recipientName", "Nguyễn Văn A");
        body.put("recipientPhone", "090 123 4567");
        body.put("deliveryStreet", "12 Lý Thường Kiệt");
        body.put("deliveryWard", "Phường Hàng Bài");
        body.put("deliveryProvince", "Hà Nội");
        body.put("deliveryNote", "Gọi trước khi tới");
        return body;
    }

    private Response place(Map<String, Object> body, String key) {
        String json = JSON.writeValueAsString(body);
        return key == null ? postJson("/orders", ME, json) : postJson("/orders", ME, json, "Idempotency-Key", key);
    }

    private Response place(Map<String, Object> body) {
        return place(body, UUID.randomUUID().toString());
    }

    private static List<String> fieldsOf(JsonNode body) {
        List<String> fields = new ArrayList<>();
        if (body.has("errors")) {
            body.get("errors").forEach(error -> fields.add(error.get("field").asString()));
        }
        return fields;
    }

    private static void assertValidationError(Response response, String... fields) {
        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(fieldsOf(response.json())).containsExactlyInAnyOrder(fields);
    }

    private static void assertPassedValidation(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(409);
        assertThat(response.json().get("code").asString()).isEqualTo("CART_EMPTY");
    }

    @Test
    void aValidRequestWithAUuidKeyPassesValidation() {
        assertPassedValidation(place(validBody()));
    }

    @Test
    void aMissingKeyIs400AtTheKeyField() {
        assertValidationError(place(validBody(), null), "Idempotency-Key");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "abcdefg", "a b c d e f", "abc/defgh", "abcdefgh.ij", "abc+defgh"})
    void aMalformedKeyIs400AtTheKeyField(String key) {
        assertValidationError(place(validBody(), key), "Idempotency-Key");
    }

    @Test
    void keyLengthBoundsAre8And64() {
        assertPassedValidation(place(validBody(), "abcdefgh"));
        assertPassedValidation(place(validBody(), "a".repeat(64)));
        assertPassedValidation(place(validBody(), "A_b-9".repeat(4)));
        assertValidationError(place(validBody(), "a".repeat(65)), "Idempotency-Key");
    }

    @Test
    void aKeyErrorComesBeforeBodyErrors() {
        assertValidationError(place(Map.of(), "short"), "Idempotency-Key");
    }

    @Test
    void everyFieldErrorIsGatheredAtOnce() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("paymentMethod", "CASH");
        body.put("expectedTotal", -1);
        body.put("recipientName", "   ");
        body.put("recipientPhone", "+84901234567");
        body.put("deliveryStreet", "");
        body.put("deliveryWard", "x".repeat(101));
        body.put("deliveryProvince", null);
        body.put("deliveryNote", "y".repeat(256));

        assertValidationError(place(body), "paymentMethod", "expectedTotal", "recipientName", "recipientPhone",
                "deliveryStreet", "deliveryWard", "deliveryProvince", "deliveryNote");
    }

    @Test
    void missingFieldsAreReported() {
        assertValidationError(place(new LinkedHashMap<>()), "paymentMethod", "expectedTotal", "recipientName",
                "recipientPhone", "deliveryStreet", "deliveryWard", "deliveryProvince");
    }

    @ParameterizedTest
    @ValueSource(strings = {"+84901234567", "090-123-4567", "090123456", "09012345678", "1901234567", "abcdefghij"})
    void invalidPhonesAreRejected(String phone) {
        Map<String, Object> body = validBody();
        body.put("recipientPhone", phone);

        assertValidationError(place(body), "recipientPhone");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0901234567", "090 123 4567", "090.123.4567", " 0901 234 567 "})
    void phonesAreNormalizedByRemovingSpacesAndDots(String phone) {
        Map<String, Object> body = validBody();
        body.put("recipientPhone", phone);

        assertPassedValidation(place(body));
    }

    @Test
    void lengthBoundsOfTheAddressFields() {
        Map<String, Object> body = validBody();
        body.put("recipientName", "n".repeat(100));
        body.put("deliveryStreet", "s".repeat(255));
        body.put("deliveryWard", "w".repeat(100));
        body.put("deliveryProvince", "p".repeat(100));
        body.put("deliveryNote", "d".repeat(255));
        assertPassedValidation(place(body));

        body.put("recipientName", "n".repeat(101));
        body.put("deliveryStreet", "s".repeat(256));
        body.put("deliveryProvince", "p".repeat(101));
        assertValidationError(place(body), "recipientName", "deliveryStreet", "deliveryProvince");
    }

    @Test
    void anEmptyDeliveryNoteIsAcceptedAsNoNote() {
        Map<String, Object> body = validBody();
        body.put("deliveryNote", "   ");
        assertPassedValidation(place(body));

        body.remove("deliveryNote");
        assertPassedValidation(place(body));
    }

    @Test
    void expectedTotalMustBeAWholeNumberOfAtLeastZero() {
        Map<String, Object> body = validBody();
        body.put("expectedTotal", 0);
        assertPassedValidation(place(body));

        body.put("expectedTotal", 1.5);
        assertValidationError(place(body), "expectedTotal");

        body.put("expectedTotal", "105000");
        assertValidationError(place(body), "expectedTotal");
    }

    @Test
    void vnpayWithAValidBodyPassesValidation() {
        Map<String, Object> body = validBody();
        body.put("paymentMethod", "VNPAY");

        // FR-101: VNPAY qua kiểm tra đầu vào như COD (giỏ trống nên dừng ở CART_EMPTY); PAYMENT_METHOD_NOT_SUPPORTED
        // không còn phát (mã vẫn nằm trong ErrorCode, quyết định 2)
        Response response = place(body);

        assertPassedValidation(response);
        assertThat(response.json().get("code").asString()).isNotEqualTo("PAYMENT_METHOD_NOT_SUPPORTED");
    }

    @Test
    void anUnknownPaymentMethodIsStillAValidationError() {
        Map<String, Object> body = validBody();
        body.put("paymentMethod", "BITCOIN");

        assertValidationError(place(body), "paymentMethod");
    }

    @Test
    void vnpayWithFieldErrorsReportsTheFieldErrorsFirst() {
        Map<String, Object> body = validBody();
        body.put("paymentMethod", "VNPAY");
        body.put("recipientPhone", "123");

        assertValidationError(place(body), "recipientPhone");
    }

    @Test
    void aBodyThatIsNotAnObjectIs400() {
        Response response = postJson("/orders", ME, "[1,2]", "Idempotency-Key", UUID.randomUUID().toString());

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
    }
}
