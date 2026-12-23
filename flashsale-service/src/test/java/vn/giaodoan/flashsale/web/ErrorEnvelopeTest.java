package vn.giaodoan.flashsale.web;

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
 * Phong bì lỗi chung của flashsale-service (tasks.md T015; research.md D201; contracts/common.md mục 2–4): bốn trường như
 * Gateway và các service khác, {@code errors} chỉ khi có lỗi theo trường, {@code details} chỉ khi có. {@code {sessionId}}
 * hoặc {@code {itemId}} sai kiểu là {@code 404} (không phải {@code 400}).
 */
class ErrorEnvelopeTest {

    record Payload(@NotBlank String name, Integer quantity) {
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/plain")
        String plain() {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.SESSION_NOT_SCHEDULED, "Phiên không còn sắp diễn ra",
                    List.of(), Map.of("currentStatus", "ACTIVE"));
        }

        @GetMapping("/probe/field-errors")
        String fieldErrors() {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    List.of(new FieldError("startAt", "Giờ bắt đầu phải ở tương lai")));
        }

        @GetMapping("/probe/no-details")
        String noDetails() {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.VERSION_CONFLICT, "Phiên đã được thay đổi");
        }

        @GetMapping("/probe/boom")
        String boom() {
            throw new IllegalStateException(
                    "Failing row contains (Phiên bí mật, 0901234567), jdbc:postgresql://x/flashsale_db");
        }

        @PostMapping(value = "/probe/json", consumes = MediaType.APPLICATION_JSON_VALUE)
        String json(@Valid @RequestBody Payload payload) {
            return "ok";
        }

        @GetMapping("/probe/page")
        String page(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
            PageParams.validate(page, size, 100);
            return "ok";
        }

        @GetMapping("/admin/sessions/{sessionId}")
        String session(@PathVariable long sessionId) {
            return "session " + sessionId;
        }

        @PostMapping("/admin/items/{itemId}/approve")
        String approve(@PathVariable long itemId) {
            return "approve " + itemId;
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
    void envelopeHasTheFourCommonFieldsAndDetailsOnlyWhenTheErrorCarriesThem() throws Exception {
        mvc.perform(get("/probe/plain"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("SESSION_NOT_SCHEDULED"))
                .andExpect(jsonPath("$.message").value("Phiên không còn sắp diễn ra"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.details.currentStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void noErrorsOrDetailsWhenThereAreNone() throws Exception {
        mvc.perform(get("/probe/no-details"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VERSION_CONFLICT"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void fieldErrorsAreListedInErrors() throws Exception {
        mvc.perform(get("/probe/field-errors"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("startAt"))
                .andExpect(jsonPath("$.errors[0].message").value("Giờ bắt đầu phải ở tương lai"))
                .andExpect(jsonPath("$.details").doesNotExist());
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
                        .content("{ \"name\": \"bí-mật-trong-thân\", không phải json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContain("bí-mật-trong-thân", "không phải json");
    }

    @ParameterizedTest
    // Không có "1.5": Jackson mặc định chấp nhận số thực cho trường kiểu int (cắt phần thập phân), như order-service
    @ValueSource(strings = {"99999999999999999999", "2147483648", "\"abc\""})
    void aNumberBeyondTheTypeOrOfTheWrongTypeIs400ValidationErrorNot500(String quantity) throws Exception {
        MvcResult result = mvc.perform(post("/probe/json").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Phiên\",\"quantity\":" + quantity + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain(quantity.replace("\"", ""));
    }

    @Test
    void beanValidationFailureListsTheField() throws Exception {
        mvc.perform(post("/probe/json").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void wrongContentTypeIs415KeepingTheHttpStatusWithValidationError() throws Exception {
        mvc.perform(post("/probe/json").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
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

    // ----- {sessionId} và {itemId} không phải số → 404 -----

    @ParameterizedTest
    // "0x10" không có ở đây: Spring đọc số hex của tham số kiểu long ("0x10" → 16), nên không phải lỗi sai kiểu
    @ValueSource(strings = {"abc", "1.5", "99999999999999999999", "1e3"})
    void aSessionIdThatIsNotANumberIs404SessionNotFound(String sessionId) throws Exception {
        mvc.perform(get("/admin/sessions/" + sessionId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "99999999999999999999", "1e3"})
    void anItemIdThatIsNotANumberIs404ItemNotFound(String itemId) throws Exception {
        mvc.perform(post("/admin/items/" + itemId + "/approve"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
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
                .doesNotContain("IllegalStateException", "Failing row", "0901234567", "Phiên bí mật", "jdbc");
        assertThat(logs.list).hasSize(1);
        ILoggingEvent event = logs.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getThrowableProxy()).as("không kèm stack trace").isNull();
        assertThat(event.getFormattedMessage()).contains("IllegalStateException", "GET", "/probe/boom", correlationId);
        assertThat(event.getFormattedMessage())
                .doesNotContain("Failing row", "0901234567", "Phiên bí mật", "jdbc", "flashsale_db");
    }

    // ----- phân trang -----

    @Test
    void pageAndSizeErrorsAreGatheredIntoOne400() throws Exception {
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
        assertThatThrownBy(() -> PageParams.validate(-1, 20, 100)).isInstanceOf(ApiException.class);
    }

    @Test
    void pageResponseHasTheFiveFieldsOfTheContract() {
        PageResponse<String> page = new PageResponse<>(List.of("a"), 0, 20, 1L, 1);

        assertThat(page.content()).containsExactly("a");
        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalElements()).isEqualTo(1L);
        assertThat(page.totalPages()).isEqualTo(1);
    }

    // ----- danh sách mã lỗi khớp hợp đồng: 013 contracts/common.md mục 3 và 014 contracts/purchase-api.md (FR-405) -----

    @Test
    void errorCodesAreExactlyThoseOfTheContract() {
        Set<String> contract = Set.of("VALIDATION_ERROR", "UNAUTHENTICATED", "FORBIDDEN", "SESSION_NOT_FOUND",
                "ITEM_NOT_FOUND", "DISH_NOT_FOUND", "NOT_FOUND", "METHOD_NOT_ALLOWED", "SESSION_OVERLAP",
                "SESSION_NOT_SCHEDULED", "VERSION_CONFLICT", "ITEM_ALREADY_REGISTERED", "ITEM_ALREADY_REVIEWED",
                "RESTAURANT_SERVICE_UNAVAILABLE", "INTERNAL_ERROR",
                // đường mua (tính năng 014)
                "SESSION_NOT_STARTED", "SESSION_ENDED", "ITEM_WITHDRAWN", "LIMIT_EXCEEDED", "ALREADY_RESERVED",
                "SOLD_OUT", "PURCHASE_BUSY", "RESERVATION_UNAVAILABLE");

        Set<String> actual = Arrays.stream(ErrorCode.values()).map(Enum::name).collect(Collectors.toSet());

        assertThat(actual).isEqualTo(contract);
    }
}
