package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * US2, đường 15 ({@code GET /admin/dishes/pending}; contracts/admin-dish-api.md mục 0 và 1; FR-026, scenario 1): chỉ món
 * {@code PENDING} chưa xóa mềm, gửi sớm nhất trước ({@code submittedAt} rồi {@code id}), ghi rõ món mới hay món sửa lại.
 */
class AdminDishQueueTest extends MenuIntegrationTest {

    private static final String QUEUE = ADMIN_DISHES + "/pending";
    private static final Set<String> ITEM_FIELDS = Set.of("id", "name", "price", "restaurantId", "restaurantName",
            "submittedAt", "requestType");
    private static final Set<String> PAGE_FIELDS = Set.of("content", "page", "size", "totalElements", "totalPages");
    private static final Instant BASE = Instant.parse("2026-11-20T08:00:00Z");

    private JsonNode queue(String query) {
        Response response = get(QUEUE + query, admin());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    @Test
    void onlyUndeletedPendingDishesAreInTheQueue() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish pending = dishes().dish(rid).submittedAt(BASE).create();
        dishes().dish(rid).status(DishStatus.APPROVED).create();
        dishes().dish(rid).status(DishStatus.REJECTED).create();
        dishes().dish(rid).status(DishStatus.REMOVED).create();
        dishes().dish(rid).deleted(Instant.now()).create();

        JsonNode page = queue("");

        assertThat(propertyNames(page)).isEqualTo(PAGE_FIELDS);
        assertThat(pageIds(page)).containsExactly(pending.getId());
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void eachRowHasExactlyTheDocumentedFieldsWithTheRestaurantName() {
        Restaurant restaurant = approvedRestaurantOf(OWNER);
        Dish dish = dishes().dish(restaurant.getId()).name("Bún bò Huế").price(55_000).submittedAt(BASE).create();

        JsonNode item = queue("").get("content").get(0);

        assertThat(propertyNames(item)).isEqualTo(ITEM_FIELDS);
        assertThat(item.get("id").asLong()).isEqualTo(dish.getId());
        assertThat(item.get("name").asString()).isEqualTo("Bún bò Huế");
        assertThat(item.get("price").asLong()).isEqualTo(55_000);
        assertThat(item.get("restaurantId").asLong()).isEqualTo(restaurant.getId());
        assertThat(item.get("restaurantName").asString()).isEqualTo(restaurant.getName());
        assertThat(Instant.parse(item.get("submittedAt").asString())).isEqualTo(submittedAtOf(dish.getId()))
                .isEqualTo(BASE);
        assertThat(item.get("requestType").asString()).isEqualTo("NEW");
    }

    @Test
    void theRequestTypeIsNewForAFirstSubmissionAndResubmissionForAResubmittedDish() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish fresh = dishes().dish(rid).submittedAt(BASE).create();
        Dish again = dishes().dish(rid).submittedAt(BASE.plusSeconds(60)).resubmitted(true).create();

        JsonNode content = queue("").get("content");

        assertThat(content.get(0).get("id").asLong()).isEqualTo(fresh.getId());
        assertThat(content.get(0).get("requestType").asString()).isEqualTo("NEW");
        assertThat(content.get(1).get("id").asLong()).isEqualTo(again.getId());
        assertThat(content.get(1).get("requestType").asString()).isEqualTo("RESUBMISSION");
    }

    @Test
    void theOrderIsBySubmittedAtThenByIdAndAResubmittedDishWithTheNewestTimeGoesLast() {
        long rid = approvedRestaurantOf(OWNER).getId();
        // tạo trước món sửa lại để id nhỏ nhất nhưng thời điểm gửi mới nhất
        Dish resubmitted = dishes().dish(rid).submittedAt(BASE.plusSeconds(3600)).resubmitted(true).create();
        Dish a = dishes().dish(rid).submittedAt(BASE).create();
        Dish b = dishes().dish(rid).submittedAt(BASE).create();
        Dish c = dishes().dish(rid).submittedAt(BASE).create();
        // id lớn nhất nhưng gửi sớm nhất: đứng đầu
        Dish earliest = dishes().dish(rid).submittedAt(BASE.minusSeconds(3600)).create();

        assertThat(pageIds(queue(""))).containsExactly(earliest.getId(), a.getId(), b.getId(), c.getId(),
                resubmitted.getId());
    }

    @Test
    void theQueueHoldsDishesOfEveryRestaurant() {
        Restaurant first = approvedRestaurantOf(OWNER);
        Restaurant second = approvedRestaurantOf(OTHER_OWNER);
        dishes().dish(second.getId()).submittedAt(BASE).create();
        dishes().dish(first.getId()).submittedAt(BASE.plusSeconds(1)).create();

        JsonNode content = queue("").get("content");

        assertThat(content.get(0).get("restaurantId").asLong()).isEqualTo(second.getId());
        assertThat(content.get(1).get("restaurantId").asLong()).isEqualTo(first.getId());
    }

    @Test
    void aSoftDeletedPendingDishIsAbsent() {
        long rid = approvedRestaurantOf(OWNER).getId();
        dishes().dish(rid).deleted(Instant.now()).create();

        JsonNode page = queue("");

        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("totalElements").asLong()).isZero();
    }

    @Test
    void aDishLeavesTheQueueWhenItIsApproved() {
        long rid = approvedRestaurantOf(OWNER).getId();
        Dish first = dishes().dish(rid).submittedAt(BASE).create();
        Dish second = dishes().dish(rid).submittedAt(BASE.plusSeconds(1)).create();

        assertThat(approveDish(first.getId(), admin()).status()).isEqualTo(200);

        assertThat(pageIds(queue(""))).containsExactly(second.getId());
    }

    @Test
    void theDefaultsArePageZeroAndSize20AndSize100IsAllowed() {
        approvedRestaurantOf(OWNER);

        JsonNode page = queue("");
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(queue("?size=100").get("size").asInt()).isEqualTo(100);
    }

    @Test
    void thePagesSplitTheQueueWithoutDuplicatesOrGaps() {
        long rid = approvedRestaurantOf(OWNER).getId();
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            expected.add(dishes().dish(rid).submittedAt(BASE).create().getId());
        }

        List<Long> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            seen.addAll(pageIds(queue("?page=" + page + "&size=2")));
        }

        assertThat(seen).containsExactlyElementsOf(expected);
        assertThat(queue("?page=0&size=2").get("totalElements").asLong()).isEqualTo(5);
        assertThat(queue("?page=0&size=2").get("totalPages").asInt()).isEqualTo(3);
    }

    @Test
    void aPagePastTheDataIsEmpty() {
        long rid = approvedRestaurantOf(OWNER).getId();
        dishes().dish(rid).create();

        JsonNode page = queue("?page=9");

        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0} bị từ chối tại size")
    @ValueSource(strings = { "?size=101", "?size=0", "?size=abc" })
    void aBadSizeIsRejected(String query) {
        assertError(get(QUEUE + query, admin()), 400, "VALIDATION_ERROR", "size");
    }

    @ParameterizedTest(name = "{0} bị từ chối tại page")
    @ValueSource(strings = { "?page=-1", "?page=abc" })
    void aBadPageIsRejected(String query) {
        assertError(get(QUEUE + query, admin()), 400, "VALIDATION_ERROR", "page");
    }

    @Test
    void merchantsAndCustomersAre403AndNoIdentityIs401() {
        approvedRestaurantOf(OWNER);

        assertError(get(QUEUE, owner()), 403, "FORBIDDEN");
        assertError(get(QUEUE, Identity.customer(9)), 403, "FORBIDDEN");
        assertError(get(QUEUE, Identity.anonymous()), 401, "UNAUTHENTICATED");
    }
}
