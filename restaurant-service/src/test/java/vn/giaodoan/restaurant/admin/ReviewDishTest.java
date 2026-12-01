package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * US2, đường 19 và 20 ({@code POST /admin/dishes/{dishId}/approve|reject}; contracts/admin-dish-api.md mục 4, 5, 7;
 * FR-028, FR-029, FR-031; scenario 3 đến 6, 8) và việc chặn vai trò sai trên mọi đường Admin của phần này.
 */
class ReviewDishTest extends MenuIntegrationTest {

    private long restaurantId() {
        return approvedRestaurantOf(OWNER).getId();
    }

    private Dish pendingDish() {
        return dishes().dish(restaurantId()).submittedAt(Instant.parse("2026-11-20T08:00:00Z")).create();
    }

    // ----- duyệt -----

    @Test
    void approvingAPendingDishRecordsTheAdminAndTheTimeAndClearsTheNote() {
        Dish dish = pendingDish();
        Instant before = Instant.now().minusSeconds(5);

        Response response = approveDish(dish.getId(), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(Instant.parse(view.get("reviewedAt").asString())).isAfter(before)
                .isBefore(Instant.now().plusSeconds(5));
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("version").asInt()).isEqualTo(1);
        assertThat(view.get("requestType").asString()).isEqualTo("NEW");
        assertThat(view.get("restaurant").get("ownerId").asLong()).isEqualTo(OWNER);

        Map<String, Object> row = dishRow(dish.getId());
        assertThat(row.get("approval_status")).isEqualTo("APPROVED");
        assertThat(row.get("reviewed_by")).isEqualTo(ADMIN_ID);
        assertThat(instant(row.get("reviewed_at"))).isEqualTo(Instant.parse(view.get("reviewedAt").asString()));
        assertThat(row.get("review_note")).isNull();
        assertThat(submittedAtOf(dish.getId())).as("thời điểm gửi không đổi khi duyệt")
                .isEqualTo(Instant.parse("2026-11-20T08:00:00Z"));
        assertThat(pageIds(get(ADMIN_DISHES + "/pending", admin()).json())).isEmpty();
    }

    // ----- từ chối -----

    @Test
    void rejectingWithAReasonStoresTheTrimmedReasonTheAdminAndTheTime() {
        Dish dish = pendingDish();

        Response response = rejectDish(dish.getId(), "  Ảnh món không rõ  \n", admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(view.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(view.get("reviewNote").asString()).isEqualTo("Ảnh món không rõ");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(view.get("reviewedAt").isNull()).isFalse();
        Map<String, Object> row = dishRow(dish.getId());
        assertThat(row.get("approval_status")).isEqualTo("REJECTED");
        assertThat(row.get("review_note")).isEqualTo("Ảnh món không rõ");
        assertThat(row.get("reviewed_by")).isEqualTo(ADMIN_ID);
        assertThat(pageIds(get(ADMIN_DISHES + "/pending", admin()).json())).isEmpty();
    }

    @Test
    void aReasonOf500CharactersIsAccepted() {
        Dish dish = pendingDish();

        Response response = rejectDish(dish.getId(), "a".repeat(500), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat((String) dishRow(dish.getId()).get("review_note")).hasSize(500);
    }

    @ParameterizedTest(name = "thân {0} bị từ chối tại reason")
    @ValueSource(strings = { "{}", "{\"reason\":null}", "{\"reason\":\"\"}", "{\"reason\":\"   \"}",
            "{\"reason\":\"\\t\\n\"}" })
    void aMissingOrBlankReasonIsRejectedAndNothingChanges(String body) {
        Dish dish = pendingDish();
        Map<String, Object> before = dishRow(dish.getId());

        Response response = postJson(adminDishUrl(dish.getId()) + "/reject", admin(), body);

        assertError(response, 400, "VALIDATION_ERROR", "reason");
        assertThat(dishRow(dish.getId())).isEqualTo(before);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void aReasonOf501CharactersIsRejectedAndNothingChanges() {
        Dish dish = pendingDish();
        Map<String, Object> before = dishRow(dish.getId());

        assertError(rejectDish(dish.getId(), "a".repeat(501), admin()), 400, "VALIDATION_ERROR", "reason");

        assertThat(dishRow(dish.getId())).isEqualTo(before);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void aRejectWithoutABodyIsRejectedAtReason() {
        Dish dish = pendingDish();

        assertError(post(adminDishUrl(dish.getId()) + "/reject", admin()), 400, "VALIDATION_ERROR", "reason");

        assertThat(dishRow(dish.getId()).get("approval_status")).isEqualTo("PENDING");
    }

    @Test
    void theReviewerComesFromTheHeaderNotFromTheBody() {
        Dish dish = pendingDish();

        Response response = postJson(adminDishUrl(dish.getId()) + "/reject", admin(),
                "{\"reason\":\"Không đạt\",\"reviewedBy\":999,\"approvalStatus\":\"APPROVED\"}");

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(dishRow(dish.getId()).get("approval_status")).isEqualTo("REJECTED");
    }

    // ----- đã được xử lý, không tìm thấy -----

    @ParameterizedTest(name = "duyệt hoặc từ chối món {0} là ALREADY_PROCESSED")
    @EnumSource(value = DishStatus.class, names = { "APPROVED", "REJECTED", "REMOVED" })
    void aDishThatIsNoLongerPendingIsAlreadyProcessedAndNothingChanges(DishStatus status) {
        Dish dish = dishes().dish(restaurantId()).status(status).create();
        Map<String, Object> before = dishRow(dish.getId());

        assertError(approveDish(dish.getId(), admin()), 409, "ALREADY_PROCESSED");
        assertError(rejectDish(dish.getId(), "Không đạt", admin()), 409, "ALREADY_PROCESSED");

        assertThat(dishRow(dish.getId())).isEqualTo(before);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void aSecondDecisionOnTheSameDishIsAlreadyProcessed() {
        Dish dish = pendingDish();
        assertThat(approveDish(dish.getId(), admin()).status()).isEqualTo(200);
        Map<String, Object> after = dishRow(dish.getId());

        assertError(approveDish(dish.getId(), Identity.admin(88)), 409, "ALREADY_PROCESSED");
        assertError(rejectDish(dish.getId(), "Muộn", Identity.admin(88)), 409, "ALREADY_PROCESSED");

        assertThat(dishRow(dish.getId())).isEqualTo(after);
        assertThat(outboxCount()).isEqualTo(1);
    }

    @Test
    void aSoftDeletedOrUnknownDishIs404() {
        Dish deleted = dishes().dish(restaurantId()).deleted(Instant.now()).create();
        Map<String, Object> before = dishRow(deleted.getId());

        assertError(approveDish(deleted.getId(), admin()), 404, "DISH_NOT_FOUND");
        assertError(rejectDish(deleted.getId(), "Không đạt", admin()), 404, "DISH_NOT_FOUND");
        assertError(approveDish(987_654_321L, admin()), 404, "DISH_NOT_FOUND");
        assertError(post(ADMIN_DISHES + "/abc/approve", admin()), 404, "DISH_NOT_FOUND");
        assertError(postJson(ADMIN_DISHES + "/abc/reject", admin(), reasonJson("Không đạt")), 404,
                "DISH_NOT_FOUND");

        assertThat(dishRow(deleted.getId())).isEqualTo(before);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void theRestaurantStateIsNotCheckedWhenReviewingADish() {
        long rid = restaurantOf(OWNER, ApprovalStatus.PENDING).getId();
        Dish dish = dishes().dish(rid).create();

        assertThat(approveDish(dish.getId(), admin()).status()).isEqualTo(200);
    }

    // ----- chủ quán thấy kết quả -----

    @Test
    void theOwnerSeesTheNewStatusAndTheReasonOnTheMerchantRoute() {
        long rid = restaurantId();
        Dish rejected = dishes().dish(rid).create();
        Dish approved = dishes().dish(rid).create();

        assertThat(rejectDish(rejected.getId(), "Mô tả sai", admin()).status()).isEqualTo(200);
        assertThat(approveDish(approved.getId(), admin()).status()).isEqualTo(200);

        JsonNode seenRejected = get(dishUrl(rejected.getId()), owner()).json();
        assertThat(seenRejected.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(seenRejected.get("reviewNote").asString()).isEqualTo("Mô tả sai");
        assertThat(get(dishUrl(approved.getId()), owner()).json().get("approvalStatus").asString())
                .isEqualTo("APPROVED");
    }

    // ----- vai trò -----

    @Test
    void everyAdminDishRouteIsClosedToOtherRolesAndToNoIdentity() {
        Dish dish = pendingDish();
        Map<String, Object> before = dishRow(dish.getId());
        String one = adminDishUrl(dish.getId());

        for (Identity who : List.of(owner(), Identity.customer(9), new Identity(5L, "MERCHANT,CUSTOMER"),
                new Identity(5L, ""))) {
            assertError(get(ADMIN_DISHES + "/pending", who), 403, "FORBIDDEN");
            assertError(get(one, who), 403, "FORBIDDEN");
            assertError(get(one + "/image", who), 403, "FORBIDDEN");
            assertError(approveDish(dish.getId(), who), 403, "FORBIDDEN");
            assertError(rejectDish(dish.getId(), "Không đạt", who), 403, "FORBIDDEN");
        }
        Identity nobody = Identity.anonymous();
        assertError(get(ADMIN_DISHES + "/pending", nobody), 401, "UNAUTHENTICATED");
        assertError(get(one, nobody), 401, "UNAUTHENTICATED");
        assertError(get(one + "/image", nobody), 401, "UNAUTHENTICATED");
        assertError(approveDish(dish.getId(), nobody), 401, "UNAUTHENTICATED");
        assertError(rejectDish(dish.getId(), "Không đạt", nobody), 401, "UNAUTHENTICATED");

        assertThat(dishRow(dish.getId())).isEqualTo(before);
        assertThat(outboxCount()).isZero();
    }
}
