package vn.giaodoan.restaurant.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.web.GlobalExceptionHandler;

/**
 * Phân quyền lớp service (research.md D13): đọc {@code X-User-Id} và {@code X-User-Roles} do Gateway gắn, tự kiểm lại
 * vai trò. {@code /restaurants/me/**} đòi {@code MERCHANT}, {@code /admin/**} đòi {@code ADMIN}, {@code /cuisine-types}
 * không đòi gì. Không có thân yêu cầu hay JWT nào được giải mã ở đây.
 */
class RoleInterceptorTest {

    @RestController
    static class ProbeController {

        @GetMapping("/restaurants/me")
        String myRestaurant() {
            return "ok";
        }

        @PutMapping("/restaurants/me")
        String updateMyRestaurant() {
            return "ok";
        }

        @PostMapping("/restaurants/me/documents/{docType}")
        String uploadDocument() {
            return "ok";
        }

        @GetMapping("/restaurants/me/documents/{documentId}/file")
        String downloadDocument() {
            return "ok";
        }

        @GetMapping("/admin/restaurants/pending")
        String pending() {
            return "ok";
        }

        @PostMapping("/admin/restaurants/{id}/approve")
        String approve() {
            return "ok";
        }

        @GetMapping("/cuisine-types")
        String cuisineTypes() {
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

    // ----- 401: thiếu hoặc sai X-User-Id -----

    @Test
    void merchantPathsWithoutUserIdAre401Unauthenticated() throws Exception {
        for (var request : new org.springframework.test.web.servlet.RequestBuilder[] {
                get("/restaurants/me").header("X-User-Roles", "MERCHANT"),
                put("/restaurants/me").header("X-User-Roles", "MERCHANT"),
                post("/restaurants/me/documents/BUSINESS_LICENSE").header("X-User-Roles", "MERCHANT"),
                get("/restaurants/me/documents/5/file").header("X-User-Roles", "MERCHANT") }) {
            mvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                    .andExpect(jsonPath("$.traceId").isNotEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "abc", "0", "-5", "1.5", "+7", " ", "", "99999999999999999999", "7 8", "0x10" })
    void userIdThatIsNotAPositiveIntegerIs401(String userId) throws Exception {
        mvc.perform(get("/restaurants/me").header("X-User-Id", userId).header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/admin/restaurants/pending").header("X-User-Id", userId).header("X-User-Roles", "ADMIN"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void missingUserIdIsCheckedBeforeRoles() throws Exception {
        mvc.perform(get("/admin/restaurants/pending"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    // ----- /restaurants/me/**: MERCHANT -----

    @ParameterizedTest
    @ValueSource(strings = { "CUSTOMER", "ADMIN", "CUSTOMER,ADMIN", "", " ", "MERCHANTS", "MERCHANT_X", "merchant" })
    void merchantPathsWithOtherRolesAre403Forbidden(String roles) throws Exception {
        mvc.perform(get("/restaurants/me").header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(post("/restaurants/me/documents/FOOD_SAFETY_CERTIFICATE")
                        .header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void merchantPathsWithoutRolesHeaderAre403() throws Exception {
        mvc.perform(get("/restaurants/me").header("X-User-Id", "42"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "MERCHANT", "CUSTOMER,MERCHANT", "MERCHANT,CUSTOMER", " CUSTOMER , MERCHANT ",
            "CUSTOMER,  MERCHANT", "MERCHANT ,ADMIN" })
    void merchantPathsAreOpenToMerchantIgnoringSpacesAroundCommas(String roles) throws Exception {
        mvc.perform(get("/restaurants/me").header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isOk());
        mvc.perform(put("/restaurants/me").header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isOk());
        mvc.perform(post("/restaurants/me/documents/BUSINESS_LICENSE")
                        .header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isOk());
        mvc.perform(get("/restaurants/me/documents/5/file").header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isOk());
    }

    // ----- /admin/**: ADMIN -----

    @ParameterizedTest
    @ValueSource(strings = { "MERCHANT", "CUSTOMER", "CUSTOMER,MERCHANT", "", "ADMINISTRATOR" })
    void adminPathsWithoutAdminRoleAre403(String roles) throws Exception {
        mvc.perform(get("/admin/restaurants/pending").header("X-User-Id", "1").header("X-User-Roles", roles))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(post("/admin/restaurants/7/approve").header("X-User-Id", "1").header("X-User-Roles", roles))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "ADMIN", "MERCHANT, ADMIN", "ADMIN ,CUSTOMER" })
    void adminPathsAreOpenToAdmin(String roles) throws Exception {
        mvc.perform(get("/admin/restaurants/pending").header("X-User-Id", "1").header("X-User-Roles", roles))
                .andExpect(status().isOk());
        mvc.perform(post("/admin/restaurants/7/approve").header("X-User-Id", "1").header("X-User-Roles", roles))
                .andExpect(status().isOk());
    }

    @Test
    void merchantRoleDoesNotOpenAdminPathsAndAdminRoleDoesNotOpenMerchantPaths() throws Exception {
        mvc.perform(get("/restaurants/me").header("X-User-Id", "1").header("X-User-Roles", "ADMIN"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/restaurants/pending").header("X-User-Id", "42").header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isForbidden());
    }

    // ----- đường công khai và danh tính -----

    @Test
    void cuisineTypesNeedsNoIdentityAtAll() throws Exception {
        mvc.perform(get("/cuisine-types")).andExpect(status().isOk());
        mvc.perform(get("/cuisine-types").header("X-User-Id", "abc").header("X-User-Roles", "")).andExpect(status().isOk());
    }

    @Test
    void currentUserIsResolvedFromGatewayHeaders() throws Exception {
        mvc.perform(get("/probe/current-user").header("X-User-Id", "42").header("X-User-Roles", " CUSTOMER , MERCHANT "))
                .andExpect(status().isOk())
                .andExpect(content().string("42:CUSTOMER|MERCHANT"));
    }

    @Test
    void currentUserWithoutValidUserIdIs401() throws Exception {
        mvc.perform(get("/probe/current-user").header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}
