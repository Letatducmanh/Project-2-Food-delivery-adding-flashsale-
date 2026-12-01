package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * US1, đường 6 (research.md D33): {@code page} từ 0, {@code size} từ 1 đến 100 (mặc định 0 và 20); ngoài khoảng hoặc không
 * phải số là {@code 400 VALIDATION_ERROR} tại {@code page} hoặc {@code size}, cùng cách {@code PageResponse.validate} của
 * 004.
 */
class PaginationValidationTest extends MenuIntegrationTest {

    private void menu() {
        long rid = approvedRestaurantOf(OWNER).getId();
        dishes().dish(rid).create();
    }

    private Response list(String query) {
        return get(MENU_DISHES + query, owner());
    }

    @Test
    void theDefaultsArePageZeroAndSize20() {
        menu();

        JsonNode page = list("").json();

        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
    }

    @Test
    void size100IsAcceptedAndSize1IsAccepted() {
        menu();

        assertThat(list("?size=100").status()).isEqualTo(200);
        assertThat(list("?size=100").json().get("size").asInt()).isEqualTo(100);
        assertThat(list("?size=1").status()).isEqualTo(200);
    }

    @Test
    void size101IsRejectedAtSize() {
        menu();

        assertError(list("?size=101"), 400, "VALIDATION_ERROR", "size");
    }

    @ParameterizedTest(name = "size={0} bị từ chối")
    @ValueSource(strings = { "0", "-1", "1000", "abc", "1.5" })
    void aBadSizeIsRejectedAtSize(String size) {
        menu();

        assertError(list("?size=" + size), 400, "VALIDATION_ERROR", "size");
    }

    @ParameterizedTest(name = "page={0} bị từ chối")
    @ValueSource(strings = { "-1", "abc", "1.5" })
    void aBadPageIsRejectedAtPage(String page) {
        menu();

        assertError(list("?page=" + page), 400, "VALIDATION_ERROR", "page");
    }

    @Test
    void aBadPageAndABadSizeAreBothReported() {
        menu();

        assertError(list("?page=-1&size=0"), 400, "VALIDATION_ERROR", "page", "size");
    }
}
