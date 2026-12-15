package vn.giaodoan.order.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jayway.jsonpath.JsonPath;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phong bì lỗi chung của order-service (research.md D91, contracts/common.md mục 2–4): bốn trường như Gateway và
 * restaurant-service, {@code errors} chỉ khi có lỗi theo trường, {@code details} chỉ khi có. Lỗi sai kiểu của
 * {@code {orderId}} là {@code 404 ORDER_NOT_FOUND}, không phải {@code 400}.
 */
class ErrorEnvelopeTest {

    record Payload(@NotBlank String recipientName, Long expectedTotal) {
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/plain")
        String plain() {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CART_EMPTY, "Giỏ hàng trống");
        }

        @GetMapping("/probe/field-errors")
        String fieldErrors() {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    List.of(new FieldError("recipientPhone", "Số điện thoại không hợp lệ")));
        }

        @GetMapping("/probe/details")
        String details() {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CART_RESTAURANT_CONFLICT,
                    "Giỏ hàng đang có món của quán khác", List.of(),
                    Map.of("currentRestaurant", Map.of("id", 144, "name", "Bún Chả Hàng Mành")));
        }

        @GetMapping("/probe/boom")
        String boom() {
            throw new IllegalStateException(
                    "Failing row contains (Nguyễn Văn A, 0901234567, 12 Lý Thường Kiệt), jdbc:postgresql://x/order_db");
        }

        @PostMapping(value = "/probe/json", consumes = MediaType.APPLICATION_JSON_VALUE)
        String json(@Valid @RequestBody Payload payload) {
            return "ok";
        }

        @GetMapping("/probe/page")
        String page(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
            PageResponse.validate(page, size);
            return "ok";
        }

        @GetMapping("/orders/{orderId}")
        String order(@PathVariable long orderId) {
            return "order " + orderId;
        }

        @PostMapping("/merchant/orders/{orderId}/confirm")
        String confirm(@PathVariable long orderId) {
            return "confirm " + orderId;
        }
    }

    private MockMvc mvc;
    private ListAppender<ILoggingEvent> logs;
    private ch.qos.logback.classic.Logger handlerLogger;

    @BeforeEach
    void setUp() {
        handlerLogger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        handlerLogger.setLevel(Level.ALL);
        logs = new ListAppender<>();
        logs.start();
        handlerLogger.addAppender(logs);
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @AfterEach
    void tearDown() {
        handlerLogger.detachAppender(logs);
    }

    // ----- phong bì -----

    @Test
    void envelopeHasTheFourCommonFieldsAndNoErrorsOrDetailsWhenThereAreNone() throws Exception {
        mvc.perform(get("/probe/plain"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("CART_EMPTY"))
                .andExpect(jsonPath("$.message").value("Giỏ hàng trống"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void fieldErrorsAreListedInErrors() throws Exception {
        mvc.perform(get("/probe/field-errors"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("recipientPhone"))
                .andExpect(jsonPath("$.errors[0].message").value("Số điện thoại không hợp lệ"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void detailsAreIncludedOnlyWhenTheErrorCarriesThem() throws Exception {
        mvc.perform(get("/probe/details"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CART_RESTAURANT_CONFLICT"))
                .andExpect(jsonPath("$.details.currentRestaurant.id").value(144))
                .andExpect(jsonPath("$.details.currentRestaurant.name").value("Bún Chả Hàng Mành"))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void traceIdEqualsCorrelationIdOrIsAGeneratedUuid() throws Exception {
        String correlationId = "corr-" + UUID.randomUUID();
        mvc.perform(get("/probe/plain").header("X-Correlation-Id", correlationId))
                .andExpect(jsonPath("$.traceId").value(correlationId));

        MvcResult result = mvc.perform(get("/probe/plain")).andReturn();
        String traceId = JsonPath.read(result.getResponse().getContentAsString(), "$.traceId");
        assertThat(UUID.fromString(traceId)).isNotNull();
    }

    // ----- lỗi của khung xử lý -----

    @Test
    void malformedJsonIs400ValidationErrorWithoutTheBodyFragment() throws Exception {
        MvcResult result = mvc.perform(post("/probe/json").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"recipientName\": \"bí-mật-trong-thân\", không phải json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContain("bí-mật-trong-thân", "không phải json");
    }

    @Test
    void beanValidationFailureListsTheField() throws Exception {
        mvc.perform(post("/probe/json").contentType(MediaType.APPLICATION_JSON).content("{\"recipientName\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("recipientName"));
    }

    @Test
    void unknownPathIs404NotFound() throws Exception {
        mvc.perform(get("/probe/khong-co-duong-nay"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void wrongMethodIs405MethodNotAllowed() throws Exception {
        mvc.perform(get("/probe/json"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    // ----- {orderId} không phải số → 404 ORDER_NOT_FOUND -----

    @ParameterizedTest
    // "0x10" không có ở đây: Spring đọc số hex của tham số kiểu long ("0x10" → 16), nên không phải lỗi sai kiểu
    @ValueSource(strings = {"abc", "1.5", "99999999999999999999", "1e3"})
    void orderIdThatIsNotANumberIs404OrderNotFound(String orderId) throws Exception {
        mvc.perform(get("/orders/" + orderId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"))
                .andExpect(jsonPath("$.errors").doesNotExist());
        mvc.perform(post("/merchant/orders/" + orderId + "/confirm"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
    }

    @Test
    void otherTypeMismatchesStay400ValidationErrorAtTheirField() throws Exception {
        mvc.perform(get("/probe/page").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("page"));
    }

    // ----- lỗi không dự kiến -----

    @Test
    void unexpectedErrorIs500WithAGenericMessageAndTheLogHasNoOriginalMessage() throws Exception {
        String correlationId = "corr-" + UUID.randomUUID();

        MvcResult result = mvc.perform(get("/probe/boom").header("X-Correlation-Id", correlationId))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("Đã xảy ra lỗi, vui lòng thử lại sau"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContain("IllegalStateException", "Failing row", "0901234567", "Lý Thường Kiệt", "jdbc");
        assertThat(logs.list).hasSize(1);
        ILoggingEvent event = logs.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getThrowableProxy()).as("không kèm stack trace").isNull();
        assertThat(event.getFormattedMessage()).contains("IllegalStateException", "GET", "/probe/boom", correlationId);
        assertThat(event.getFormattedMessage())
                .doesNotContain("Failing row", "0901234567", "Nguyễn Văn A", "Lý Thường Kiệt", "jdbc", "order_db");
    }

    // ----- phân trang -----

    @Test
    void pageAndSizeErrorsAreGatheredIntoOne400WithTheMessagesOf006() throws Exception {
        mvc.perform(get("/probe/page").param("page", "-1").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].message").value("Số trang phải từ 0 trở lên"))
                .andExpect(jsonPath("$.errors[1].field").value("size"))
                .andExpect(jsonPath("$.errors[1].message").value("Kích thước trang phải từ 1 đến 100"));
        mvc.perform(get("/probe/page").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("size"));
        mvc.perform(get("/probe/page").param("page", "0").param("size", "100")).andExpect(status().isOk());
        mvc.perform(get("/probe/page").param("size", "1")).andExpect(status().isOk());
    }

    @Test
    void pageValidateThrowsApiException() {
        assertThatThrownBy(() -> PageResponse.validate(-1, 20)).isInstanceOf(ApiException.class);
    }

    // ----- danh sách mã lỗi khớp contracts/common.md mục 3 -----

    @Test
    void errorCodesAreExactlyThoseOfTheContract() {
        Set<String> contract = Set.of("VALIDATION_ERROR", "PAYMENT_METHOD_NOT_SUPPORTED", "UNAUTHENTICATED",
                "FORBIDDEN", "ORDER_NOT_FOUND", "DISH_NOT_FOUND", "CART_LINE_NOT_FOUND", "NOT_FOUND",
                "METHOD_NOT_ALLOWED", "CART_RESTAURANT_CONFLICT", "CART_FULL", "CART_QUANTITY_EXCEEDED",
                "DISH_UNAVAILABLE", "RESTAURANT_NOT_ACCEPTING_ORDERS", "CART_EMPTY", "PRICE_CHANGED",
                "ORDER_REQUEST_IN_PROGRESS", "INVALID_STATUS_TRANSITION", "RESTAURANT_SERVICE_UNAVAILABLE",
                "CART_STORE_UNAVAILABLE", "ORDER_CODE_EXHAUSTED", "INTERNAL_ERROR", "IDEMPOTENCY_KEY_REUSED");

        Set<String> actual = Arrays.stream(ErrorCode.values()).map(Enum::name).collect(Collectors.toSet());

        assertThat(actual).isEqualTo(contract);
    }
}
