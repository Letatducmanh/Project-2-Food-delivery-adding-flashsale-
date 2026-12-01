package vn.giaodoan.restaurant.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.DishRepository;
import vn.giaodoan.restaurant.menu.MenuCategoryRepository;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;

/**
 * Lớp cơ sở chung cho test tích hợp của thực đơn và kiểm duyệt món (tính năng 005): dựng quán đã duyệt, danh mục và món ở
 * trạng thái bất kỳ bằng {@link DishFixtures}, gọi các đường của chủ quán và Admin, đọc DB và kho ảnh. Kế thừa
 * {@link MerchantIntegrationTest} (cùng {@code assertError}, {@code outboxCount}, {@code instant}, danh tính). Mọi giá trị
 * kỳ vọng nằm trong từng lớp test, không nằm ở đây.
 */
public abstract class MenuIntegrationTest extends MerchantIntegrationTest {

    protected static final String MENU_DISHES = "/restaurants/me/dishes";
    protected static final String MENU_CATEGORIES = "/restaurants/me/menu-categories";
    protected static final String ADMIN_DISHES = "/admin/dishes";

    /** Mã chủ quán thứ hai (kiểm quyền sở hữu). */
    protected static final long OTHER_OWNER = 43L;

    @Autowired
    protected DishRepository dishRepository;

    @Autowired
    protected MenuCategoryRepository categoryRepository;

    /** Tạo trực tiếp danh mục và món ở trạng thái bất kỳ (xem {@link DishFixtures}). */
    protected DishFixtures dishes() {
        return new DishFixtures(dishRepository, categoryRepository, dishImagesDir());
    }

    protected static Identity otherOwner() {
        return Identity.merchant(OTHER_OWNER);
    }

    /** Quán {@code APPROVED} của chủ quán {@code ownerId}, tạm ngưng nhận đơn (mặc định sau khi duyệt). */
    protected Restaurant approvedRestaurantOf(long ownerId) {
        return fixtures().restaurant(ownerId).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.PAUSED)
                .create().restaurant();
    }

    /** Quán của chủ quán {@code ownerId} ở trạng thái {@code approval} (không phải {@code APPROVED} để thử điều kiện chung). */
    protected Restaurant restaurantOf(long ownerId, ApprovalStatus approval) {
        return fixtures().restaurant(ownerId).approval(approval).create().restaurant();
    }

    // ----- gọi đường của chủ quán và Admin -----

    protected static String dishUrl(long dishId) {
        return RestaurantRequests.dishPath(dishId);
    }

    protected static String adminDishUrl(long dishId) {
        return ADMIN_DISHES + "/" + dishId;
    }

    /** Thêm món bằng {@code POST multipart} và trả {@code Response} (khẳng định ở test gọi). */
    protected Response addDish(Identity who, RestaurantRequests.Multipart form) {
        return postMultipart(MENU_DISHES, who, form);
    }

    /** Thêm món hợp lệ qua API, khẳng định {@code 201} và trả {@code DishView}. */
    protected JsonNode createDish(Identity who, RestaurantRequests.Multipart form) {
        Response response = addDish(who, form);
        assertThat(response.status()).as(response.text()).isEqualTo(201);
        return response.json();
    }

    protected Response approveDish(long dishId, Identity who) {
        return post(adminDishUrl(dishId) + "/approve", who);
    }

    protected Response rejectDish(long dishId, String reason, Identity who) {
        return postJson(adminDishUrl(dishId) + "/reject", who, reasonJson(reason));
    }

    protected Response removeDish(long dishId, String reason, Identity who) {
        return postJson(adminDishUrl(dishId) + "/remove", who, reasonJson(reason));
    }

    // ----- đọc DB -----

    protected Map<String, Object> dishRow(long id) {
        return jdbc.queryForMap("SELECT * FROM dishes WHERE id = ?", id);
    }

    protected Map<String, Object> categoryRow(long id) {
        return jdbc.queryForMap("SELECT * FROM menu_categories WHERE id = ?", id);
    }

    protected Instant submittedAtOf(long dishId) {
        return instant(dishRow(dishId).get("submitted_at"));
    }

    /** Hàng {@code outbox_events} của món (chỉ {@code aggregate_type = 'Dish'}), sự kiện cũ nhất trước. */
    protected List<Map<String, Object>> dishOutboxRows() {
        return jdbc.queryForList("SELECT * FROM outbox_events WHERE aggregate_type = 'Dish' ORDER BY created_at, id");
    }

    protected List<Long> pageIds(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : page.get("content")) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }

    // ----- kho ảnh -----

    /** Không có tệp {@code .part} nào trong kho ảnh (mọi lần ghi đã đổi tên hoặc đã dọn). */
    protected void assertNoDishImageParts() {
        assertThat(StoreState.filesIn(dishImagesDir())).as("tệp .part trong kho ảnh").noneMatch(n -> n.endsWith(".part"));
    }

    /**
     * Khóa tệp trong kho ảnh khớp đúng {@code dishes.image_url} của mọi món (kể cả món đã xóa mềm, vì tệp được giữ):
     * không tệp mồ côi và không bản ghi thiếu tệp.
     */
    protected void assertImagesMatchRows() {
        List<String> keysInDb = jdbc.queryForList("SELECT image_url FROM dishes WHERE image_url IS NOT NULL", String.class)
                .stream().sorted().toList();
        assertThat(StoreState.filesIn(dishImagesDir())).as("tệp trong kho ảnh so với dishes.image_url")
                .containsExactlyElementsOf(keysInDb);
    }
}
