package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;

/**
 * FR-001, spec C7 (quickstart "Tạm ngưng nhận đơn"): quán đã duyệt quản lý được thực đơn dù đang tạm ngưng
 * ({@code PAUSED}, mặc định sau duyệt) hay đang mở ({@code OPEN}); thao tác thực đơn không kiểm và không đổi cờ nhận đơn.
 */
class PausedRestaurantMenuTest extends MenuIntegrationTest {

    private Response ok(Response response, int status) {
        assertThat(response.status()).as(response.text()).isEqualTo(status);
        return response;
    }

    @ParameterizedTest(name = "quán {0} quản lý được thực đơn, cờ nhận đơn giữ nguyên")
    @EnumSource(value = OperatingStatus.class, names = { "PAUSED", "OPEN" })
    void anApprovedRestaurantManagesItsMenuWhateverItsOperatingStatus(OperatingStatus operating) {
        long restaurantId = fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(operating)
                .create().restaurant().getId();
        Map<String, Object> restaurantRow = restaurantRow(restaurantId);

        long categoryId = ok(postJson(MENU_CATEGORIES, owner(), "{\"name\":\"Món chính\"}"), 201).json().get("id")
                .asLong();
        createDish(owner(), RestaurantRequests.validDish().field("categoryId", Long.toString(categoryId)));
        long approved = dishes().dish(restaurantId).status(DishStatus.APPROVED).create().getId();
        ok(putJson(dishUrl(approved) + "/price", owner(), "{\"version\":0,\"price\":60000}"), 200);
        ok(putJson(dishUrl(approved) + "/availability", owner(), "{\"available\":false}"), 200);
        ok(delete(dishUrl(approved), owner()), 204);
        ok(delete(RestaurantRequests.categoryPath(categoryId), owner()), 204);

        assertThat(restaurantRow(restaurantId)).as("cả operating_status, version").isEqualTo(restaurantRow);
        assertThat(restaurantRow.get("operating_status")).isEqualTo(operating.name());
    }
}
