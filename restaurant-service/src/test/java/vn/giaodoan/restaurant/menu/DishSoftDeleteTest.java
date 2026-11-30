package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US4, đường 13 ({@code DELETE .../dishes/{dishId}}; contracts/menu-api.md mục 8; FR-025, SC-004; scenario 6 và 7): xóa
 * mềm ở mọi trạng thái, không đòi {@code version}, giữ bản ghi và tệp ảnh. Món đã xóa biến mất khỏi mọi nơi đọc và mọi
 * thao tác sau đó của bất kỳ ai là {@code 404 DISH_NOT_FOUND}.
 */
class DishSoftDeleteTest extends MenuIntegrationTest {

    private static final Instant OLD = Instant.parse("2026-11-20T08:00:00Z");

    private long restaurantId;

    private Dish dishIn(DishStatus status) {
        restaurantId = approvedRestaurantOf(OWNER).getId();
        return dishes().dish(restaurantId).submittedAt(OLD).status(status).create();
    }

    private Response remove(long dishId) {
        return delete(dishUrl(dishId), owner());
    }

    private void assertDeleted(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
    }

    private List<Long> ownerList() {
        return pageIds(get(MENU_DISHES, owner()).json());
    }

    private List<Long> pendingQueue() {
        return pageIds(get(ADMIN_DISHES + "/pending", admin()).json());
    }

    @ParameterizedTest(name = "xóa món {0}: 204, giữ bản ghi và ảnh, biến mất khỏi mọi nơi đọc")
    @EnumSource(DishStatus.class)
    void aDishInAnyStateIsSoftDeleted(DishStatus status) {
        Dish dish = dishIn(status);
        Dish kept = dishes().dish(restaurantId).submittedAt(OLD).create();
        Map<String, Object> row = dishRow(dish.getId());
        Map<String, Object> keptRow = dishRow(kept.getId());
        Instant before = Instant.now().minusSeconds(5);
        assertThat(ownerList()).containsExactly(dish.getId(), kept.getId());
        if (status == DishStatus.PENDING) {
            assertThat(pendingQueue()).containsExactly(dish.getId(), kept.getId());
        }

        assertDeleted(remove(dish.getId()));

        Map<String, Object> after = dishRow(dish.getId());
        assertThat(after.get("deleted_at")).isNotNull();
        assertThat(instant(after.get("deleted_at"))).isAfter(before);
        assertThat(after.get("version")).isEqualTo(1);
        for (String column : new String[] { "approval_status", "review_note", "reviewed_by", "reviewed_at",
                "submitted_at", "resubmitted", "name", "price", "image_url", "is_available" }) {
            assertThat(after.get(column)).as(column).isEqualTo(row.get(column));
        }
        assertThat(Files.exists(dishImagesDir().resolve(dish.getImageKey()))).as("tệp ảnh còn trong kho").isTrue();
        assertImagesMatchRows();
        assertThat(ownerList()).containsExactly(kept.getId());
        assertThat(get(MENU_DISHES, owner()).json().get("totalElements").asLong()).isEqualTo(1);
        assertThat(pendingQueue()).containsExactly(kept.getId());
        assertError(get("/dishes/" + dish.getId() + "/image", Identity.anonymous()), 404, "DISH_NOT_FOUND");
        assertThat(dishRow(kept.getId())).as("món khác không bị đụng").isEqualTo(keptRow);
        assertThat(outboxCount()).as("xóa không ghi sự kiện").isZero();
    }

    @ParameterizedTest(name = "mọi thao tác sau khi xóa món {0} là 404")
    @EnumSource(DishStatus.class)
    void everyLaterOperationOnADeletedDishIs404(DishStatus status) {
        Dish dish = dishIn(status);
        long id = dish.getId();
        String publicImage = "/dishes/" + id + "/image";
        String etag = "\"" + dish.getImageKey() + "\"";
        assertDeleted(remove(id));
        Map<String, Object> row = dishRow(id);
        Multipart form = new Multipart().field("version", "1").field("name", "Tên khác")
                .file("image", "moi.jpg", "image/jpeg", TestFiles.jpeg());

        List<Response> responses = List.of(
                get(dishUrl(id), owner()),
                get(dishUrl(id) + "/image", owner()),
                putMultipart(dishUrl(id), owner(), form),
                putJson(dishUrl(id) + "/price", owner(), "{\"version\":1,\"price\":60000}"),
                putJson(dishUrl(id) + "/category", owner(), "{\"version\":1,\"categoryId\":null}"),
                putJson(dishUrl(id) + "/availability", owner(), "{\"available\":false}"),
                remove(id),
                get(adminDishUrl(id), admin()),
                get(adminDishUrl(id) + "/image", admin()),
                approveDish(id, admin()),
                rejectDish(id, "Không đạt", admin()),
                get(publicImage, Identity.anonymous()),
                getWith(publicImage, Identity.anonymous(), "If-None-Match", etag));

        for (int i = 0; i < responses.size(); i++) {
            Response response = responses.get(i);
            assertThat(response.status()).as("thao tác %d: %s", i, response.text()).isEqualTo(404);
            assertThat(response.json().get("code").asString()).as("thao tác %d", i).isEqualTo("DISH_NOT_FOUND");
        }
        assertThat(dishRow(id)).isEqualTo(row);
        assertImagesMatchRows();
        assertNoDishImageParts();
        assertThat(outboxCount()).as("Admin duyệt, từ chối món đã xóa không ghi sự kiện").isZero();
    }

    @Test
    void deletingNeedsNoVersionEvenAfterTheDishChanged() {
        Dish dish = dishIn(DishStatus.APPROVED);
        assertThat(putJson(dishUrl(dish.getId()) + "/availability", owner(), "{\"available\":false}").status())
                .isEqualTo(200);

        assertDeleted(remove(dish.getId()));

        assertThat(dishRow(dish.getId()).get("version")).isEqualTo(2);
        assertThat(dishRow(dish.getId()).get("deleted_at")).isNotNull();
    }

    @Test
    void aDishOfAnotherOwnerOrAnUnknownDishIs404AndStays() {
        dishIn(DishStatus.APPROVED);
        long other = approvedRestaurantOf(OTHER_OWNER).getId();
        Dish foreign = dishes().dish(other).status(DishStatus.APPROVED).create();
        Map<String, Object> row = dishRow(foreign.getId());

        assertError(remove(foreign.getId()), 404, "DISH_NOT_FOUND");
        assertError(remove(987_654_321L), 404, "DISH_NOT_FOUND");
        assertError(delete(MENU_DISHES + "/abc", owner()), 404, "DISH_NOT_FOUND");

        assertThat(dishRow(foreign.getId())).isEqualTo(row);
    }

    @Test
    void theCommonPreconditionsAndRolesApply() {
        assertError(remove(1), 404, "RESTAURANT_NOT_FOUND");

        long rid = restaurantOf(OWNER, ApprovalStatus.PENDING).getId();
        Dish dish = dishes().dish(rid).create();
        Map<String, Object> row = dishRow(dish.getId());
        assertError(remove(dish.getId()), 409, "RESTAURANT_STATE_INVALID");

        String url = dishUrl(dish.getId());
        assertError(delete(url, admin()), 403, "FORBIDDEN");
        assertError(delete(url, Identity.customer(OWNER)), 403, "FORBIDDEN");
        assertError(delete(url, Identity.anonymous()), 401, "UNAUTHENTICATED");
        assertThat(dishRow(dish.getId())).isEqualTo(row);
    }
}
