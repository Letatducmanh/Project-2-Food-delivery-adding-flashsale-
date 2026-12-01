package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Đường đọc công khai không đọc danh tính (tính năng 006, FR-005): header {@code X-User-Id}, {@code X-User-Roles} bất
 * kỳ, kể cả sai định dạng, không đổi phản hồi; đường của chủ quán giữ nguyên quy tắc của 004.
 */
class PublicAnonymousIdentityTest extends RestaurantIntegrationTest {

    private static final long OWNER = 42;

    @BeforeEach
    void restaurants() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN).create();
        fixtures().restaurant(43).approval(ApprovalStatus.PENDING).create();
    }

    @ParameterizedTest(name = "X-User-Id={0}, X-User-Roles={1}")
    @CsvSource({
            "42, MERCHANT",
            "43, MERCHANT",
            "1, ADMIN",
            "abc, MERCHANT",
            "-1, ADMIN",
            "99999999999999999999, CUSTOMER",
            "42, 'garbage,,;'",
            "'', ''",
    })
    void anyIdentityHeadersLeaveTheListUnchanged(String userId, String roles) {
        String anonymous = get("/restaurants", Identity.anonymous()).text();

        Response response = getWith("/restaurants", Identity.anonymous(), "X-User-Id", userId, "X-User-Roles", roles);

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.text()).isEqualTo(anonymous);
    }

    @Test
    void onlyOneOfTheTwoHeadersAlsoLeavesTheListUnchanged() {
        String anonymous = get("/restaurants", Identity.anonymous()).text();

        assertThat(getWith("/restaurants", Identity.anonymous(), "X-User-Id", "abc").text()).isEqualTo(anonymous);
        assertThat(getWith("/restaurants", Identity.anonymous(), "X-User-Roles", "ADMIN").text()).isEqualTo(anonymous);
    }

    @Test
    void theOwnRestaurantPathStillRequiresAMerchant() {
        assertThat(get("/restaurants/me", Identity.anonymous()).status()).isEqualTo(401);
        assertThat(get("/restaurants/me", Identity.customer(OWNER)).status()).isEqualTo(403);
        assertThat(get("/restaurants/me", Identity.admin(1)).status()).isEqualTo(403);
        assertThat(get("/restaurants/me", Identity.merchant(OWNER)).status()).isEqualTo(200);
    }
}
