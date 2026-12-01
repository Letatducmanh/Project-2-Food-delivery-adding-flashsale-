package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.StoreState;

/**
 * US1, điều kiện chung của mọi đường thực đơn (contracts/menu-api.md đầu tài liệu; FR-001, FR-002, scenario 4, 5, 8):
 * chỉ quán {@code APPROVED} quản lý thực đơn; quán tạm ngưng nhận đơn vẫn làm được; sai vai trò chặn ở lớp kiểm vai trò.
 */
class UnapprovedRestaurantMenuTest extends MenuIntegrationTest {

    private static final String MESSAGE = "Chỉ quán đã duyệt mới quản lý thực đơn";

    private void assertUnapprovedEverywhere(long someDishId) {
        Response list = get(MENU_DISHES, owner());
        assertError(list, 409, "RESTAURANT_STATE_INVALID");
        assertThat(list.json().get("message").asString()).isEqualTo(MESSAGE);

        Response one = get(dishUrl(someDishId), owner());
        assertError(one, 409, "RESTAURANT_STATE_INVALID");
        assertThat(one.json().get("message").asString()).isEqualTo(MESSAGE);

        Response add = addDish(owner(), RestaurantRequests.validDish());
        assertError(add, 409, "RESTAURANT_STATE_INVALID");
        assertThat(add.json().get("message").asString()).isEqualTo(MESSAGE);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dishes", Long.class)).isZero();
        assertThat(StoreState.filesIn(dishImagesDir())).isEmpty();
        assertThat(outboxCount()).isZero();
    }

    @ParameterizedTest(name = "quán {0} bị chặn ở GET, GET một món và POST")
    @EnumSource(value = ApprovalStatus.class, names = { "PENDING", "REJECTED" })
    void anUnapprovedRestaurantIs409OnListViewAndCreate(ApprovalStatus status) {
        restaurantOf(OWNER, status);

        assertUnapprovedEverywhere(1L);
    }

    @Test
    void aMerchantWhoNeverSubmittedARestaurantGets404NotFoundNotA500() {
        assertError(get(MENU_DISHES, owner()), 404, "RESTAURANT_NOT_FOUND");
        assertError(get(dishUrl(1), owner()), 404, "RESTAURANT_NOT_FOUND");
        assertError(addDish(owner(), RestaurantRequests.validDish()), 404, "RESTAURANT_NOT_FOUND");
        assertError(get(dishUrl(1) + "/image", owner()), 404, "RESTAURANT_NOT_FOUND");
    }

    @ParameterizedTest(name = "quán đã duyệt ở trạng thái nhận đơn {0} vẫn thêm được món")
    @EnumSource(OperatingStatus.class)
    void anApprovedRestaurantCreatesDishesWhetherPausedOrOpen(OperatingStatus operating) {
        Restaurant restaurant = fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(operating)
                .create().restaurant();

        Response response = addDish(owner(), RestaurantRequests.validDish());

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.json().get("restaurantId").asLong()).isEqualTo(restaurant.getId());
        assertThat(get(MENU_DISHES, owner()).status()).isEqualTo(200);
        assertThat(restaurantRow(restaurant.getId()).get("operating_status")).isEqualTo(operating.name());
    }

    @Test
    void customerAndAdminCannotCallTheMerchantRoutes() {
        approvedRestaurantOf(OWNER);

        for (Identity who : new Identity[] { Identity.customer(OWNER), Identity.admin(OWNER) }) {
            assertError(get(MENU_DISHES, who), 403, "FORBIDDEN");
            assertError(get(dishUrl(1), who), 403, "FORBIDDEN");
            assertError(addDish(who, RestaurantRequests.validDish()), 403, "FORBIDDEN");
            assertError(get(dishUrl(1) + "/image", who), 403, "FORBIDDEN");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dishes", Long.class)).isZero();
        assertThat(StoreState.filesIn(dishImagesDir())).isEmpty();
    }

    @Test
    void noIdentityIs401() {
        approvedRestaurantOf(OWNER);

        assertError(get(MENU_DISHES, Identity.anonymous()), 401, "UNAUTHENTICATED");
        assertError(get(dishUrl(1), Identity.anonymous()), 401, "UNAUTHENTICATED");
        assertError(addDish(Identity.anonymous(), RestaurantRequests.validDish()), 401, "UNAUTHENTICATED");
        assertError(get(dishUrl(1) + "/image", Identity.anonymous()), 401, "UNAUTHENTICATED");
    }

    @Test
    void aRestaurantIdOrOwnerIdSentInTheBodyIsIgnoredAndTheRestaurantComesFromTheHeader() {
        Restaurant mine = approvedRestaurantOf(OWNER);
        Restaurant theirs = approvedRestaurantOf(OTHER_OWNER);

        Response response = addDish(owner(), RestaurantRequests.validDish()
                .field("restaurantId", Long.toString(theirs.getId())).field("ownerId", Long.toString(OTHER_OWNER)));

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        long id = response.json().get("id").asLong();
        assertThat(dishRow(id).get("restaurant_id")).isEqualTo(mine.getId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dishes WHERE restaurant_id = ?", Long.class,
                theirs.getId())).isZero();
    }
}
