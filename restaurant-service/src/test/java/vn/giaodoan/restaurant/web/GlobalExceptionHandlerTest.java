package vn.giaodoan.restaurant.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.util.List;
import java.util.UUID;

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
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

/** Lỗi theo contracts/restaurant-api.md mục 17: bốn trường chung, thêm {@code errors[]} khi lỗi theo trường. */
class GlobalExceptionHandlerTest {

    /** Đường dẫn tuyệt đối của kho tệp: không bao giờ được xuất hiện trong thân lỗi hay log. */
    static final String SECRET_PATH = "C:\\data\\restaurant-documents\\4f9c1d2e.part";

    record Payload(@NotBlank String name, Integer count) {
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/api-error")
        String apiError() {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_ALREADY_EXISTS, "Tài khoản đã có nhà hàng",
                    List.of(new FieldError("businessLicense", "Tệp phải là PDF, JPEG hoặc PNG")));
        }

        @GetMapping("/probe/api-error-plain")
        String apiErrorPlain() {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND, "Không tìm thấy nhà hàng");
        }

        /** Ném mã lỗi của thực đơn (tính năng 005) với mã HTTP và trường lỗi cho trước (mã HTTP đặt ở nơi ném). */
        @GetMapping("/probe/menu-code/{code}/{status}")
        String menuCode(@PathVariable String code, @PathVariable int status) {
            throw new ApiException(HttpStatus.valueOf(status), ErrorCode.valueOf(code), "Thông báo của " + code,
                    List.of(new FieldError("name", "Lỗi tại trường")));
        }

        @GetMapping("/probe/too-large")
        String tooLarge() {
            throw new MaxUploadSizeExceededException(22_020_096L);
        }

        @GetMapping("/probe/multipart-broken")
        String multipartBroken() {
            throw new MultipartException("Chi tiết nội bộ: C:\\data\\restaurant-documents\\x.part không đọc được");
        }

        @GetMapping("/probe/boom")
        String boom() {
            throw new IllegalStateException(
                    "kết nối jdbc:postgresql://nội-bộ/restaurant_db thất bại, mật khẩu=abc, tệp C:\\data\\restaurant-documents");
        }

        @GetMapping("/probe/fs-no-such-file")
        String fsNoSuchFile() {
            throw new IllegalStateException("không đọc được tệp",
                    new UncheckedIOException(new NoSuchFileException(SECRET_PATH)));
        }

        @GetMapping("/probe/fs-access-denied")
        String fsAccessDenied() {
            throw new UncheckedIOException(new AccessDeniedException(SECRET_PATH, null, "từ chối truy cập"));
        }

        @PostMapping(value = "/probe/validated", consumes = MediaType.APPLICATION_JSON_VALUE)
        String validated(@Valid @RequestBody Payload payload) {
            return "ok";
        }

        @PostMapping(value = "/probe/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        String upload() {
            return "ok";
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

    @Test
    void apiExceptionKeepsStatusCodeMessageAndFieldErrors() throws Exception {
        mvc.perform(get("/probe/api-error"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("RESTAURANT_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.message").value("Tài khoản đã có nhà hàng"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.errors[0].field").value("businessLicense"))
                .andExpect(jsonPath("$.errors[0].message").value("Tệp phải là PDF, JPEG hoặc PNG"));
    }

    @ParameterizedTest(name = "{0} → HTTP {1}")
    @CsvSource({"DISH_NOT_FOUND,404", "CATEGORY_NOT_FOUND,404", "DISH_LOCKED,409", "DISH_REMOVED,409",
            "DISH_STATE_INVALID,409", "CATEGORY_NAME_TAKEN,409", "CATEGORY_LIST_CHANGED,409", "IMAGE_FILE_MISSING,500"})
    void everyMenuErrorCodeIsReturnedWithTheHttpStatusOfTheThrowSite(String code, int status) throws Exception {
        mvc.perform(get("/probe/menu-code/" + code + "/" + status))
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value("Thông báo của " + code))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void errorsAreOmittedWhenThereAreNone() throws Exception {
        mvc.perform(get("/probe/api-error-plain"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESTAURANT_NOT_FOUND"))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void traceIdEqualsCorrelationIdHeader() throws Exception {
        String correlationId = UUID.randomUUID().toString();

        mvc.perform(get("/probe/api-error-plain").header("X-Correlation-Id", correlationId))
                .andExpect(jsonPath("$.traceId").value(correlationId));
    }

    @Test
    void traceIdIsGeneratedUuidWhenHeaderIsMissing() throws Exception {
        MvcResult result = mvc.perform(get("/probe/api-error-plain")).andReturn();

        String traceId = JsonPath.read(result.getResponse().getContentAsString(), "$.traceId");
        assertThat(UUID.fromString(traceId)).isNotNull();
    }

    @Test
    void malformedJsonIs400ValidationErrorWithoutBodyFragment() throws Exception {
        MvcResult result = mvc.perform(post("/probe/validated").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"name\": \"bí-mật-trong-thân\", không phải json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Dữ liệu yêu cầu không hợp lệ"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .doesNotContain("bí-mật-trong-thân", "không phải json");
    }

    @Test
    void wrongTypeIs400ValidationError() throws Exception {
        mvc.perform(post("/probe/validated").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"a\",\"count\":\"không-phải-số\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void beanValidationFailureListsEachField() throws Exception {
        mvc.perform(post("/probe/validated").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty());
    }

    @Test
    void maxUploadSizeExceededIs413PayloadTooLargeWithoutErrors() throws Exception {
        mvc.perform(get("/probe/too-large"))
                .andExpect(status().isContentTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void brokenMultipartIs400ValidationErrorWithoutInternals() throws Exception {
        MvcResult result = mvc.perform(get("/probe/multipart-broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .doesNotContain("restaurant-documents", "x.part", "MultipartException");
    }

    @Test
    void wrongContentTypeIs415UnsupportedMediaType() throws Exception {
        mvc.perform(post("/probe/upload").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        mvc.perform(post("/probe/validated").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void unsupportedMethodIs405() throws Exception {
        mvc.perform(get("/probe/validated"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void unknownPathIs404NotFoundInTheStandardFormat() throws Exception {
        mvc.perform(get("/probe/khong-co-duong-nay"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void unexpectedExceptionIs500WithGenericMessageAndNoInternals() throws Exception {
        MvcResult result = mvc.perform(get("/probe/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn();

        String body = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("IllegalStateException", "jdbc", "mật khẩu=abc", "restaurant_db",
                "restaurant-documents", "C:\\");
    }

    // ----- lỗi hệ thống tệp: log không chứa đường dẫn tuyệt đối -----

    @Test
    void fileSystemErrorIsLoggedWithoutMessageStackTraceOrAbsolutePath() throws Exception {
        String correlationId = "corr-" + UUID.randomUUID();

        MvcResult result = mvc.perform(get("/probe/fs-no-such-file").header("X-Correlation-Id", correlationId))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn();

        assertThat(logs.list).hasSize(1);
        ILoggingEvent event = logs.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        String logged = event.getFormattedMessage();
        assertThat(logged).contains("NoSuchFileException", "GET", "/probe/fs-no-such-file", correlationId);
        assertThat(event.getThrowableProxy()).as("không kèm stack trace").isNull();
        assertThat(logged).doesNotContain("C:\\", "restaurant-documents", "4f9c1d2e", ".part");
        assertThat(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .doesNotContain("C:\\", "restaurant-documents", "4f9c1d2e", "NoSuchFileException");
    }

    @Test
    void accessDeniedIsHandledTheSameWayAndTheLogCarriesTheTraceIdOfTheResponse() throws Exception {
        MvcResult result = mvc.perform(get("/probe/fs-access-denied"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn();

        String traceId = JsonPath.read(result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                "$.traceId");
        assertThat(logs.list).hasSize(1);
        ILoggingEvent event = logs.list.get(0);
        assertThat(event.getFormattedMessage()).contains("AccessDeniedException", "/probe/fs-access-denied", traceId);
        assertThat(event.getThrowableProxy()).isNull();
        assertThat(event.getFormattedMessage()).doesNotContain("C:\\", "restaurant-documents", "từ chối truy cập");
    }

    @Test
    void errorsThatAreNotFileSystemErrorsLogOnlyTheExceptionClassNamesAndTheTraceId() throws Exception {
        String correlationId = "corr-" + UUID.randomUUID();

        mvc.perform(get("/probe/boom").header("X-Correlation-Id", correlationId))
                .andExpect(status().isInternalServerError());

        // Thông báo của ngoại lệ có thể chứa nội dung dòng bị từ chối của PostgreSQL ("Failing row contains (...)"), chuỗi kết
        // nối, đường dẫn kho: log không mang ngoại lệ (không throwable, không thông báo), chỉ tên lớp, vị trí khung đầu của
        // nguyên nhân gốc, phương thức, đường dẫn và traceId
        assertThat(logs.list).hasSize(1);
        ILoggingEvent event = logs.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getThrowableProxy()).isNull();
        assertThat(event.getFormattedMessage()).contains("IllegalStateException", "GET", "/probe/boom", correlationId,
                "tại ");
        assertThat(event.getFormattedMessage()).doesNotContain("jdbc", "mật khẩu=abc", "restaurant_db",
                "restaurant-documents", "C:\\");
    }
}
