package vn.giaodoan.flashsale.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;

/**
 * Kiểm dữ liệu đăng ký món (tasks.md T037; FR-204, FR-206; research.md D200, D201): giá sale &gt; 0; số suất &ge; 1; hạn mức
 * 1–99, không vượt số suất, mặc định 1; thiếu trường bắt buộc là lỗi theo trường; mức giảm là phần nguyên (cắt xuống). Số
 * thực cho trường số nguyên bị TỪ CHỐI ({@code 400 VALIDATION_ERROR}), không bị cắt thành số nguyên: cấu hình Jackson của
 * T031. Lớp này chạy trong ngữ cảnh Spring để dùng đúng {@code JsonMapper} do Spring Boot cấu hình.
 */
class ItemValidationTest extends FlashSaleIntegrationTest {

    @Autowired
    private JsonMapper springJson;

    private static List<String> fieldsOf(Long sessionId, Long dishId, Long salePrice, Integer total, Integer max) {
        try {
            ItemValidator.validate(sessionId, dishId, salePrice, total, max);
            return List.of();
        } catch (ApiException ex) {
            assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
            return ex.errors().stream().map(FieldError::field).toList();
        }
    }

    @Test
    void aValidRequestIsAcceptedAndTheLimitDefaultsToOne() {
        ItemValidator.Parsed parsed = ItemValidator.validate(7L, 901L, 29_000L, 100, null);

        assertThat(parsed.sessionId()).isEqualTo(7L);
        assertThat(parsed.dishId()).isEqualTo(901L);
        assertThat(parsed.salePrice()).isEqualTo(29_000L);
        assertThat(parsed.totalQuantity()).isEqualTo(100);
        assertThat(parsed.maxPerCustomer()).isEqualTo(1);
        assertThat(ItemValidator.validate(7L, 901L, 29_000L, 100, 99).maxPerCustomer()).isEqualTo(99);
    }

    @Test
    void missingRequiredFieldsAreFieldErrorsInOrder() {
        assertThat(fieldsOf(null, null, null, null, null))
                .containsExactly("sessionId", "dishId", "salePrice", "totalQuantity");
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, -29_000})
    void aSalePriceThatIsNotPositiveIsAFieldError(long salePrice) {
        assertThat(fieldsOf(7L, 901L, salePrice, 10, 1)).containsExactly("salePrice");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void aTotalQuantityBelowOneIsAFieldError(int total) {
        assertThat(fieldsOf(7L, 901L, 29_000L, total, null)).containsExactly("totalQuantity");
    }

    @ParameterizedTest
    @CsvSource({"0, 10", "-1, 10", "100, 200", "11, 10"})
    void aLimitOutsideOneToNinetyNineOrAboveTheQuantityIsAFieldError(int max, int total) {
        assertThat(fieldsOf(7L, 901L, 29_000L, total, max)).containsExactly("maxPerCustomer");
    }

    @Test
    void theLimitMayEqualTheQuantity() {
        assertThat(fieldsOf(7L, 901L, 29_000L, 5, 5)).isEmpty();
        assertThat(fieldsOf(7L, 901L, 29_000L, 1, 1)).isEmpty();
    }

    @Test
    void idsMustBePositive() {
        assertThat(fieldsOf(0L, -3L, 29_000L, 10, 1)).containsExactly("sessionId", "dishId");
    }

    // ----- mức giảm -----

    @ParameterizedTest
    @CsvSource({"45000, 29000, 35", "80000, 59000, 26", "50000, 49999, 0", "100, 1, 99", "50000, 25000, 50",
            "3, 2, 33"})
    void theDiscountPercentIsTheFloorOfTheSavedShare(long original, long sale, int expected) {
        assertThat(DiscountCalculator.percent(original, sale)).isEqualTo(expected);
    }

    // ----- số thực cho trường số nguyên -----

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"sessionId\":7,\"dishId\":901,\"salePrice\":1500.9,\"totalQuantity\":10}",
            "{\"sessionId\":7,\"dishId\":901,\"salePrice\":1500,\"totalQuantity\":10.5}",
            "{\"sessionId\":7,\"dishId\":901,\"salePrice\":1500,\"totalQuantity\":10,\"maxPerCustomer\":1.2}",
            "{\"sessionId\":7.5,\"dishId\":901,\"salePrice\":1500,\"totalQuantity\":10}",
            "{\"sessionId\":7,\"dishId\":901.1,\"salePrice\":1500,\"totalQuantity\":10}"})
    void aFloatInAnIntegerFieldIsRejectedByTheConfiguredJsonMapper(String json) {
        assertThatThrownBy(() -> springJson.readValue(json, RegisterItemRequest.class))
                .isInstanceOf(MismatchedInputException.class);
    }

    @Test
    void wholeNumbersAreStillReadAndExtraFieldsAreIgnored() {
        RegisterItemRequest request = springJson.readValue(
                "{\"sessionId\":7,\"dishId\":901,\"salePrice\":29000,\"totalQuantity\":100,\"maxPerCustomer\":2,"
                        + "\"merchantId\":999,\"originalPrice\":1}", RegisterItemRequest.class);

        assertThat(request).isEqualTo(new RegisterItemRequest(7L, 901L, 29_000L, 100, 2));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"sessionId\":7,\"dishId\":901,\"salePrice\":1500.9,\"totalQuantity\":10}",
            "{\"sessionId\":7,\"dishId\":901,\"salePrice\":1500,\"totalQuantity\":10.5}",
            "{\"sessionId\":7,\"dishId\":901,\"salePrice\":1500,\"totalQuantity\":10,\"maxPerCustomer\":1.2}"})
    void aFloatInTheRequestBodyIs400ValidationErrorAndNothingIsStored(String json) throws Exception {
        clock.setInstant(Instant.parse("2026-12-18T00:00:00Z"));

        mvc.perform(asMerchant(77, json(post("/merchant/items"), json)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM flash_sale_items", Integer.class)).isZero();
    }
}
