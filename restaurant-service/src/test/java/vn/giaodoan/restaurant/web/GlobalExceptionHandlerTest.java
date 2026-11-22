package vn.giaodoan.restaurant.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

/** Lỗi theo contracts/restaurant-api.md mục 17: bốn trường chung, thêm {@code errors[]} khi lỗi theo trường. */
class GlobalExceptionHandlerTest {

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

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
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
}
