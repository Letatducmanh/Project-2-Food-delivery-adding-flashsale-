package vn.giaodoan.identity.web;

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

/** Lỗi theo contracts/identity-api.md mục 5: bốn trường chung, thêm {@code errors[]} khi lỗi theo trường. */
class GlobalExceptionHandlerTest {

    record Payload(@NotBlank String name, Integer count) {
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/api-error")
        String apiError() {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CONFLICT, "Dữ liệu bị trùng",
                    List.of(new FieldError("email", "Email đã được dùng")));
        }

        @GetMapping("/probe/api-error-plain")
        String apiErrorPlain() {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_CREDENTIALS,
                    "Email hoặc mật khẩu không đúng");
        }

        @GetMapping("/probe/boom")
        String boom() {
            throw new IllegalStateException("kết nối jdbc:postgresql://nội-bộ/identity_db thất bại, mật khẩu=abc");
        }

        @PostMapping("/probe/validated")
        String validated(@Valid @RequestBody Payload payload) {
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
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value("Dữ liệu bị trùng"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[0].message").value("Email đã được dùng"));
    }

    @Test
    void errorsAreOmittedWhenThereAreNone() throws Exception {
        mvc.perform(get("/probe/api-error-plain"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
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
    void malformedJsonIs400ValidationError() throws Exception {
        mvc.perform(post("/probe/validated").contentType(MediaType.APPLICATION_JSON).content("{ không phải json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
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
    void unsupportedMethodIs405() throws Exception {
        mvc.perform(get("/probe/validated"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void unexpectedExceptionIs500WithGenericMessageAndNoInternals() throws Exception {
        MvcResult result = mvc.perform(get("/probe/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("IllegalStateException", "jdbc", "mật khẩu=abc", "identity_db");
    }
}
