package vn.giaodoan.order.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.order.web.GlobalExceptionHandler;

/**
 * Lớp kiểm vai trò thứ hai của order-service (research.md D90, contracts/common.md mục 1), sau Gateway: {@code /cart},
 * {@code /cart/**}, {@code /orders}, {@code /orders/**} đòi {@code CUSTOMER}; {@code /merchant/orders},
 * {@code /merchant/orders/**} đòi {@code MERCHANT}. Thiếu hoặc sai {@code X-User-Id} → {@code 401 UNAUTHENTICATED}, kiểm
 * TRƯỚC vai trò; sai vai trò → {@code 403 FORBIDDEN}. Đường được so bằng {@code PathPattern} của Spring MVC, nên viết
 * đường khác đi ({@code /cart/}, {@code //cart}) không tới được hàm xử lý mà bỏ qua luật.
 */
class RoleInterceptorTest {

    @RestController
    static class ProbeController {

        @RequestMapping({"/cart", "/cart/items", "/cart/items/{lineId}", "/orders", "/orders/{orderId}",
                "/orders/{orderId}/cancel"})
        String customerPaths() {
            return "ok";
        }

        @RequestMapping({"/merchant/orders/pending", "/merchant/orders/in-progress", "/merchant/orders/{orderId}",
                "/merchant/orders/{orderId}/confirm", "/merchant/orders/{orderId}/reject"})
        String merchantPaths() {
            return "ok";
        }

        /** Đường không có luật: không đòi danh tính. */
        @GetMapping("/probe/open")
        String open() {
            return "ok";
        }

        @GetMapping("/probe/current-user")
        String currentUser(CurrentUser user) {
            return user.userId() + ":" + String.join("|", user.roles().stream().sorted().toList());
        }
    }

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(new RoleInterceptor())
                .setCustomArgumentResolvers(new CurrentUserResolver())
                .build();
    }

    static Stream<MockHttpServletRequestBuilder> customerRequests() {
        return Stream.of(get("/cart"), post("/cart/items"), patch("/cart/items/x"), delete("/cart/items/x"),
                delete("/cart"), get("/orders"), post("/orders"), get("/orders/1"), post("/orders/1/cancel"));
    }

    static Stream<MockHttpServletRequestBuilder> merchantRequests() {
        return Stream.of(get("/merchant/orders/pending"), get("/merchant/orders/in-progress"),
                get("/merchant/orders/1"), post("/merchant/orders/1/confirm"), post("/merchant/orders/1/reject"));
    }

    // ----- 401: thiếu hoặc sai X-User-Id, kiểm trước vai trò -----

    @ParameterizedTest
    @MethodSource("customerRequests")
    void customerPathsWithoutUserIdAre401EvenWithTheRightRole(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "-5", "abc", "1.5", "+7", "99999999999999999999", "7 8", "0x10"})
    void userIdThatIsNotAPositiveIntegerIs401(String userId) throws Exception {
        mvc.perform(get("/cart").header("X-User-Id", userId).header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/merchant/orders/pending").header("X-User-Id", userId).header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void missingUserIdIsCheckedBeforeTheRole() throws Exception {
        // sai vai trò VÀ thiếu X-User-Id: 401, không phải 403
        mvc.perform(get("/merchant/orders/pending").header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ----- CUSTOMER -----

    @ParameterizedTest
    @MethodSource("customerRequests")
    void customerPathsAreOpenToCustomers(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.header("X-User-Id", "42").header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"MERCHANT", "ADMIN", "MERCHANT,ADMIN", "", " ", "customer", "CUSTOMERS"})
    void customerPathsWithOtherRolesAre403(String roles) throws Exception {
        for (RequestBuilder request : customerRequests()
                .map(builder -> builder.header("X-User-Id", "42").header("X-User-Roles", roles))
                .toList()) {
            mvc.perform(request)
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void customerPathsWithoutRolesHeaderAre403() throws Exception {
        mvc.perform(get("/cart").header("X-User-Id", "42"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // ----- MERCHANT -----

    @ParameterizedTest
    @MethodSource("merchantRequests")
    void merchantPathsAreOpenToMerchants(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.header("X-User-Id", "77").header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "ADMIN", "CUSTOMER,ADMIN", "", "merchant"})
    void merchantPathsWithOtherRolesAre403(String roles) throws Exception {
        for (RequestBuilder request : merchantRequests()
                .map(builder -> builder.header("X-User-Id", "77").header("X-User-Roles", roles))
                .toList()) {
            mvc.perform(request)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void aCustomerRoleDoesNotOpenMerchantPathsAndViceVersa() throws Exception {
        mvc.perform(get("/merchant/orders/1").header("X-User-Id", "42").header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/orders/1").header("X-User-Id", "77").header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isForbidden());
    }

    // ----- X-User-Roles nhiều vai trò, khoảng trắng -----

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", " CUSTOMER ", "MERCHANT,CUSTOMER", "MERCHANT , CUSTOMER", "CUSTOMER,,ADMIN"})
    void rolesHeaderWithSpacesAndSeveralRolesIsReadCorrectly(String roles) throws Exception {
        mvc.perform(get("/orders").header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isOk());
    }

    @Test
    void currentUserIsResolvedFromGatewayHeaders() throws Exception {
        mvc.perform(get("/probe/current-user").header("X-User-Id", " 42 ").header("X-User-Roles", "MERCHANT, CUSTOMER"))
                .andExpect(status().isOk())
                .andExpect(content().string("42:CUSTOMER|MERCHANT"));
    }

    @Test
    void currentUserWithoutValidUserIdIs401() throws Exception {
        mvc.perform(get("/probe/current-user").header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void pathsWithoutARuleNeedNoIdentity() throws Exception {
        mvc.perform(get("/probe/open")).andExpect(status().isOk());
    }

    // ----- viết đường khác đi không lọt qua luật -----

    @ParameterizedTest
    @ValueSource(strings = {"/cart/", "//cart", "/orders/", "//orders/1", "/merchant/orders/1/", "//merchant/orders/1"})
    void alternativeSpellingsNeverReachAHandlerWithoutTheRule(String path) throws Exception {
        // Không danh tính: hoặc luật bắt (401), hoặc không có hàm xử lý (404); không bao giờ 200
        mvc.perform(get(path))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                        .as("đường %s", path).isIn(401, 404));
    }
}
