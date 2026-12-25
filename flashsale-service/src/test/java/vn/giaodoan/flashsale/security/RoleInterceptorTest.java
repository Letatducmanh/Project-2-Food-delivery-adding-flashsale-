package vn.giaodoan.flashsale.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import vn.giaodoan.flashsale.web.GlobalExceptionHandler;

/**
 * Lớp kiểm vai trò thứ hai của flashsale-service (tasks.md T013; research.md D201; contracts/common.md mục 1), sau Gateway:
 * {@code /admin}, {@code /admin/**} đòi {@code ADMIN}; {@code /merchant}, {@code /merchant/**} đòi {@code MERCHANT};
 * {@code /sessions} (đường công khai) và mọi đường khác không đòi gì. Thiếu hoặc sai {@code X-User-Id} thì
 * {@code 401 UNAUTHENTICATED}, kiểm TRƯỚC vai trò; sai vai trò thì {@code 403 FORBIDDEN}. Đường được so bằng
 * {@code PathPattern} của Spring MVC nên viết đường khác đi không tới được hàm xử lý mà bỏ qua luật.
 */
class RoleInterceptorTest {

    @RestController
    static class ProbeController {

        @RequestMapping({"/admin", "/admin/sessions", "/admin/sessions/{id}", "/admin/sessions/{id}/cancel",
                "/admin/sessions/{id}/items", "/admin/items/{itemId}/approve", "/admin/items/{itemId}/reject"})
        String adminPaths() {
            return "ok";
        }

        @RequestMapping({"/merchant", "/merchant/sessions", "/merchant/items"})
        String merchantPaths() {
            return "ok";
        }

        @RequestMapping({"/reservations", "/reservations/{id}"})
        String customerPaths() {
            return "ok";
        }

        /** Đường công khai: không đòi danh tính. */
        @GetMapping("/sessions")
        String publicSessions() {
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

    static Stream<MockHttpServletRequestBuilder> adminRequests() {
        return Stream.of(get("/admin/sessions"), post("/admin/sessions"), put("/admin/sessions/7"),
                post("/admin/sessions/7/cancel"), get("/admin/sessions/7/items"), post("/admin/items/31/approve"),
                post("/admin/items/31/reject"), get("/admin"), delete("/admin/sessions/7"));
    }

    static Stream<MockHttpServletRequestBuilder> merchantRequests() {
        return Stream.of(get("/merchant/sessions"), get("/merchant/items"), post("/merchant/items"), get("/merchant"));
    }

    // ----- 401: thiếu hoặc sai X-User-Id, kiểm trước vai trò -----

    @ParameterizedTest
    @MethodSource("adminRequests")
    void adminPathsWithoutUserIdAre401EvenWithTheRightRole(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.header("X-User-Roles", "ADMIN"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @ParameterizedTest
    @MethodSource("merchantRequests")
    void merchantPathsWithoutUserIdAre401EvenWithTheRightRole(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "-5", "abc", "1.5", "+7", "99999999999999999999", "7 8", "0x10"})
    void userIdThatIsNotAPositiveIntegerIs401(String userId) throws Exception {
        mvc.perform(get("/admin/sessions").header("X-User-Id", userId).header("X-User-Roles", "ADMIN"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/merchant/items").header("X-User-Id", userId).header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void missingUserIdIsCheckedBeforeTheRole() throws Exception {
        // sai vai trò VÀ thiếu X-User-Id: 401, không phải 403
        mvc.perform(get("/admin/sessions").header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/merchant/items"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ----- ADMIN -----

    @ParameterizedTest
    @MethodSource("adminRequests")
    void adminPathsAreOpenToAdmins(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.header("X-User-Id", "1").header("X-User-Roles", "ADMIN")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "MERCHANT", "MERCHANT,CUSTOMER", "", " ", "admin", "ADMINS"})
    void adminPathsWithOtherRolesAre403(String roles) throws Exception {
        for (RequestBuilder request : adminRequests()
                .map(builder -> builder.header("X-User-Id", "42").header("X-User-Roles", roles))
                .toList()) {
            mvc.perform(request)
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void adminPathsWithoutRolesHeaderAre403() throws Exception {
        mvc.perform(get("/admin/sessions").header("X-User-Id", "42"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    // ----- MERCHANT -----

    @ParameterizedTest
    @MethodSource("merchantRequests")
    void merchantPathsAreOpenToMerchants(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.header("X-User-Id", "77").header("X-User-Roles", "MERCHANT")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "ADMIN", "CUSTOMER,ADMIN", "", "merchant"})
    void merchantPathsWithOtherRolesAre403(String roles) throws Exception {
        for (RequestBuilder request : merchantRequests()
                .map(builder -> builder.header("X-User-Id", "77").header("X-User-Roles", roles))
                .toList()) {
            mvc.perform(request).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @Test
    void anAdminRoleDoesNotOpenMerchantPathsAndViceVersa() throws Exception {
        mvc.perform(get("/merchant/items").header("X-User-Id", "1").header("X-User-Roles", "ADMIN"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/sessions").header("X-User-Id", "77").header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isForbidden());
    }

    // ----- X-User-Roles nhiều vai trò, khoảng trắng -----

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", " ADMIN ", "MERCHANT,ADMIN", "MERCHANT , ADMIN", "ADMIN,,CUSTOMER"})
    void rolesHeaderWithSpacesAndSeveralRolesIsReadCorrectly(String roles) throws Exception {
        mvc.perform(get("/admin/sessions").header("X-User-Id", "1").header("X-User-Roles", roles))
                .andExpect(status().isOk());
    }

    @Test
    void currentUserIsResolvedFromGatewayHeaders() throws Exception {
        mvc.perform(get("/probe/current-user").header("X-User-Id", " 42 ").header("X-User-Roles", "MERCHANT, ADMIN"))
                .andExpect(status().isOk())
                .andExpect(content().string("42:ADMIN|MERCHANT"));
    }

    @Test
    void currentUserWithoutValidUserIdIs401() throws Exception {
        mvc.perform(get("/probe/current-user").header("X-User-Roles", "ADMIN"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ----- CUSTOMER (đường mua, tính năng 014, FR-102) -----

    static Stream<MockHttpServletRequestBuilder> customerRequests() {
        return Stream.of(post("/reservations"), get("/reservations"), get("/reservations/1"), delete("/reservations/1"));
    }

    @ParameterizedTest
    @MethodSource("customerRequests")
    void reservationPathsAreOpenToCustomers(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request.header("X-User-Id", "55").header("X-User-Roles", "CUSTOMER")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"MERCHANT", "ADMIN", "MERCHANT,ADMIN", "", "customer"})
    void reservationPathsWithOtherRolesAre403(String roles) throws Exception {
        for (RequestBuilder request : customerRequests()
                .map(builder -> builder.header("X-User-Id", "55").header("X-User-Roles", roles))
                .toList()) {
            mvc.perform(request).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-5", "abc"})
    void reservationPathsWithoutAValidUserIdAre401BeforeTheRole(String userId) throws Exception {
        for (RequestBuilder request : customerRequests()
                .map(builder -> builder.header("X-User-Id", userId).header("X-User-Roles", "MERCHANT"))
                .toList()) {
            mvc.perform(request).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/reservations/", "//reservations", "/reservations/1/"})
    void alternativeSpellingsOfTheReservationPathNeverReachAHandlerWithoutTheRule(String path) throws Exception {
        mvc.perform(get("/").with(request -> {
                    request.setRequestURI(path);
                    return request;
                }))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                        .as("đường %s", path).isIn(401, 404));
    }

    // ----- đường công khai và đường không có luật -----

    @Test
    void thePublicSessionsPathNeedsNoIdentity() throws Exception {
        mvc.perform(get("/sessions")).andExpect(status().isOk());
        mvc.perform(get("/sessions").header("X-User-Id", "abc")).andExpect(status().isOk());
    }

    // ----- viết đường khác đi không lọt qua luật -----

    @ParameterizedTest
    @ValueSource(strings = {"/admin/", "//admin/sessions", "/admin/sessions/", "//admin/items/31/approve",
            "/merchant/", "//merchant/items", "/merchant/items/"})
    void alternativeSpellingsNeverReachAHandlerWithoutTheRule(String path) throws Exception {
        // Không danh tính: hoặc luật bắt (401), hoặc không có hàm xử lý (404); không bao giờ 200. Đặt thẳng requestURI vì
        // get("//admin/sessions") bị hiểu là URI có authority "admin" và đường /sessions (đường công khai)
        mvc.perform(get("/").with(request -> {
                    request.setRequestURI(path);
                    return request;
                }))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                        .as("đường %s", path).isIn(401, 404));
    }
}
