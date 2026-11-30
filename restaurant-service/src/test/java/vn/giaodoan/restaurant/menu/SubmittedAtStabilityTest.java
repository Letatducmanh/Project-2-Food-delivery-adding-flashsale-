package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;

/**
 * Bất biến D21 (data-model.md mục 7): {@code submitted_at} chỉ do mã tạo món và mã gửi lại ghi. Với món đang chờ duyệt,
 * không tác động nào làm đổi nó hay đổi thứ tự hàng chờ, kể cả tác động không qua mã (khóa ngoại
 * {@code ON DELETE SET NULL}, cập nhật SQL {@code rating_*} của tính năng sau; đó là lý do hàng chờ dùng
 * {@code submitted_at} thay {@code updated_at}).
 */
class SubmittedAtStabilityTest extends MenuIntegrationTest {

    private static final Instant OLD = Instant.parse("2026-11-20T08:00:00Z");

    private long restaurantId;

    private void restaurant() {
        restaurantId = approvedRestaurantOf(OWNER).getId();
    }

    private Dish pendingAt(Instant submittedAt) {
        return dishes().dish(restaurantId).submittedAt(submittedAt).create();
    }

    private List<Long> queue() {
        return pageIds(get(ADMIN_DISHES + "/pending", admin()).json());
    }

    @Test
    void aNewDishHasTheSubmissionTimeSetByTheCodeEqualToItsCreationTime() {
        restaurant();
        Instant before = Instant.now().minusSeconds(5);

        JsonNode view = createDish(owner(), RestaurantRequests.validDish());

        long id = view.get("id").asLong();
        assertThat(submittedAtOf(id)).isBetween(before, Instant.now().plusSeconds(5))
                .isEqualTo(instant(dishRow(id).get("created_at")))
                .isEqualTo(Instant.parse(view.get("submittedAt").asString()));
    }

    @Test
    void deletingTheCategoryAndUpdatingRatingsKeepTheSubmissionTimeAndTheQueueOrder() {
        restaurant();
        MenuCategory category = dishes().category(restaurantId, "Món chính", 0);
        Dish first = dishes().dish(restaurantId).category(category).submittedAt(OLD).create();
        Dish second = pendingAt(OLD.plusSeconds(60));
        Dish third = pendingAt(OLD.plusSeconds(120));
        assertThat(queue()).containsExactly(first.getId(), second.getId(), third.getId());

        assertThat(delete(RestaurantRequests.categoryPath(category.getId()), owner()).status()).isEqualTo(204);
        assertThat(jdbc.update("UPDATE dishes SET rating_avg = 4.5, rating_count = 12 WHERE id = ?", first.getId()))
                .isEqualTo(1);

        assertThat(dishRow(first.getId()).get("category_id")).isNull();
        assertThat(submittedAtOf(first.getId())).isEqualTo(OLD);
        assertThat(queue()).containsExactly(first.getId(), second.getId(), third.getId());
        assertThat(outboxCount()).isZero();
    }

    @Test
    void theLockedOwnerOperationsOnAPendingDishDoNotMoveTheSubmissionTime() {
        restaurant();
        MenuCategory category = dishes().category(restaurantId, "Món chính", 0);
        Dish dish = pendingAt(OLD);
        Dish later = pendingAt(OLD.plusSeconds(60));
        Map<String, Object> row = dishRow(dish.getId());
        String url = dishUrl(dish.getId());

        assertError(putMultipart(url, owner(), new Multipart().field("version", "0").field("name", "Tên khác")), 409,
                "DISH_LOCKED");
        assertError(putJson(url + "/price", owner(), "{\"version\":0,\"price\":60000}"), 409, "DISH_LOCKED");
        assertError(putJson(url + "/category", owner(),
                "{\"version\":0,\"categoryId\":" + category.getId() + "}"), 409, "DISH_LOCKED");
        assertError(putJson(url + "/availability", owner(), "{\"available\":false}"), 409, "DISH_LOCKED");

        assertThat(dishRow(dish.getId())).isEqualTo(row);
        assertThat(queue()).containsExactly(dish.getId(), later.getId());
    }

    @Test
    void editingAnApprovedDishGivesANewerSubmissionTimeAtTheEndOfTheQueue() {
        restaurant();
        Dish approved = dishes().dish(restaurantId).submittedAt(OLD).status(DishStatus.APPROVED).create();
        Dish waiting = pendingAt(OLD.plusSeconds(3600));
        Instant before = Instant.now().minusSeconds(5);

        Response response = putMultipart(dishUrl(approved.getId()), owner(),
                new Multipart().field("version", "0").field("name", "Tên mới"));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(submittedAtOf(approved.getId())).isAfter(OLD).isAfter(before);
        assertThat(queue()).containsExactly(waiting.getId(), approved.getId());
    }

    @ParameterizedTest(name = "đổi giá món APPROVED thành {0} không đổi submitted_at")
    @ValueSource(longs = { 60_000, 55_000 })
    void changingThePriceOfAnApprovedDishKeepsTheSubmissionTime(long price) {
        restaurant();
        Dish approved = dishes().dish(restaurantId).submittedAt(OLD).status(DishStatus.APPROVED).create();

        Response response = putJson(dishUrl(approved.getId()) + "/price", owner(),
                "{\"version\":0,\"price\":" + price + "}");

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(submittedAtOf(approved.getId())).isEqualTo(OLD);
        assertThat(queue()).isEmpty();
    }
}
