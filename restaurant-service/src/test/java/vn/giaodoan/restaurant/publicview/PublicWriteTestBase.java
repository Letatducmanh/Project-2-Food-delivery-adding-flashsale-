package vn.giaodoan.restaurant.publicview;

import java.util.List;
import java.util.Map;

import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.MenuCategory;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;

/**
 * Mười bảy thao tác ghi của 004 và 005 làm thay đổi dữ liệu công khai (specs/006-khach-xem-quan/data-model.md mục 4,
 * W01 đến W17), dùng chung cho {@code CacheInvalidationTest} (đệm bị xóa) và {@code RedisDownTest} (Redis dừng mà thao
 * tác vẫn thành công). {@link #seedAll()} dựng dữ liệu mà MỖI thao tác dùng một phần riêng, nên chạy đủ mười bảy thao tác
 * liên tiếp trên cùng một bộ dữ liệu.
 */
abstract class PublicWriteTestBase extends MenuIntegrationTest {

    /** Chủ của hai hồ sơ chờ duyệt dùng cho W16 và W17. */
    private static final long APPROVE_OWNER = 61;
    private static final long REJECT_OWNER = 62;

    /** Mã mỗi thứ mà một thao tác dùng. {@code restaurant} là quán đã duyệt của {@link #OWNER}. */
    record Seed(long restaurant, long categoryMain, long categoryDrink, long categoryTemp, long dishEdit,
            long dishCategory, long dishPrice, long dishAvailability, long dishDelete, long dishInTemp,
            long dishApprove, long dishReject, long dishRemove, long restaurantToApprove, long restaurantToReject) {
    }

    /** Mã HTTP của mỗi thao tác khi thành công. */
    static int expectedStatus(int operation) {
        return switch (operation) {
            case 1, 7 -> 201;
            case 6, 10 -> 204;
            default -> 200;
        };
    }

    /** Quán chịu tác động của thao tác {@code operation} (W16 và W17 là hai quán chờ duyệt). */
    static long affectedRestaurant(int operation, Seed seed) {
        return switch (operation) {
            case 16 -> seed.restaurantToApprove();
            case 17 -> seed.restaurantToReject();
            default -> seed.restaurant();
        };
    }

    Seed seedAll() {
        long restaurant = fixtures().restaurant(OWNER).name("Quán thử").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).deliveryFee(15_000).create().restaurant().getId();
        MenuCategory main = dishes().category(restaurant, "Món chính", 0);
        MenuCategory drink = dishes().category(restaurant, "Đồ uống", 1);
        MenuCategory temp = dishes().category(restaurant, "Tạm", 2);
        long dishEdit = approvedDish(restaurant, "Phở sửa", main);
        long dishCategory = approvedDish(restaurant, "Phở đổi nhóm", main);
        long dishPrice = approvedDish(restaurant, "Phở đổi giá", main);
        long dishAvailability = approvedDish(restaurant, "Phở hết món", main);
        long dishDelete = approvedDish(restaurant, "Phở xóa", main);
        long dishInTemp = approvedDish(restaurant, "Phở nhóm tạm", temp);
        long dishRemove = approvedDish(restaurant, "Phở bị gỡ", main);
        long dishApprove = dishes().dish(restaurant).name("Phở chờ duyệt").category(main).status(DishStatus.PENDING)
                .create().getId();
        long dishReject = dishes().dish(restaurant).name("Phở chờ từ chối").category(main).status(DishStatus.PENDING)
                .create().getId();
        long toApprove = fixtures().restaurant(APPROVE_OWNER).name("Quán chờ duyệt").approval(ApprovalStatus.PENDING)
                .license(DocumentStatus.APPROVED).safetyCertificate(DocumentStatus.APPROVED).create().restaurant()
                .getId();
        long toReject = fixtures().restaurant(REJECT_OWNER).name("Quán sẽ bị từ chối")
                .approval(ApprovalStatus.PENDING).create().restaurant().getId();
        return new Seed(restaurant, main.getId(), drink.getId(), temp.getId(), dishEdit, dishCategory, dishPrice,
                dishAvailability, dishDelete, dishInTemp, dishApprove, dishReject, dishRemove, toApprove, toReject);
    }

    private long approvedDish(long restaurant, String name, MenuCategory category) {
        Dish dish = dishes().dish(restaurant).name(name).price(50_000).category(category).status(DishStatus.APPROVED)
                .create();
        return dish.getId();
    }

    private long dishVersion(long dishId) {
        return ((Number) dishRow(dishId).get("version")).longValue();
    }

    private long restaurantVersion(long restaurantId) {
        return ((Number) restaurantRow(restaurantId).get("version")).longValue();
    }

    /** Thực hiện thao tác W{@code operation} (1 đến 17) bằng yêu cầu HTTP thật tới service. */
    Response run(int operation, Seed seed) {
        return switch (operation) {
            case 1 -> postMultipart(RestaurantRequests.DISHES_PATH, owner(), RestaurantRequests.validDish());
            case 2 -> putMultipart(dishUrl(seed.dishEdit()), owner(), RestaurantRequests
                    .validDishEdit(dishVersion(seed.dishEdit())));
            case 3 -> putJson(dishUrl(seed.dishCategory()) + "/category", owner(), json(Map.of(
                    "version", dishVersion(seed.dishCategory()), "categoryId", seed.categoryDrink())));
            case 4 -> putJson(dishUrl(seed.dishPrice()) + "/price", owner(), json(Map.of(
                    "version", dishVersion(seed.dishPrice()), "price", 70_000)));
            case 5 -> putJson(dishUrl(seed.dishAvailability()) + "/availability", owner(),
                    json(Map.of("available", false)));
            case 6 -> delete(dishUrl(seed.dishDelete()), owner());
            case 7 -> postJson(RestaurantRequests.CATEGORIES_PATH, owner(), json(Map.of("name", "Tráng miệng")));
            case 8 -> putJson(RestaurantRequests.categoryPath(seed.categoryDrink()), owner(),
                    json(Map.of("name", "Nước uống")));
            case 9 -> putJson(RestaurantRequests.CATEGORIES_PATH + "/order", owner(),
                    json(Map.of("categoryIds", reorderedCategoryIds(seed))));
            case 10 -> delete(RestaurantRequests.categoryPath(seed.categoryTemp()), owner());
            case 11 -> put(owner(), updateBody(restaurantVersion(seed.restaurant()), "Quán đổi tên"));
            case 12 -> putJson(ME + "/operating-status", owner(), json(Map.of("status", "PAUSED")));
            case 13 -> approveDish(seed.dishApprove(), admin());
            case 14 -> rejectDish(seed.dishReject(), "Ảnh món không rõ", admin());
            case 15 -> removeDish(seed.dishRemove(), "Món vi phạm quy định", admin());
            case 16 -> approveRestaurant(seed.restaurantToApprove(), admin());
            case 17 -> rejectRestaurant(seed.restaurantToReject(), reasonJson("Hồ sơ chưa đạt yêu cầu"), admin());
            default -> throw new IllegalArgumentException("Không có thao tác W" + operation);
        };
    }

    /** Mọi mã danh mục hiện có của quán (W07 có thể đã thêm một), danh mục "Đồ uống" đứng đầu. */
    private List<Long> reorderedCategoryIds(Seed seed) {
        List<Long> ids = new java.util.ArrayList<>(jdbc.queryForList(
                "SELECT id FROM menu_categories WHERE restaurant_id = ? ORDER BY id", Long.class, seed.restaurant()));
        ids.remove(Long.valueOf(seed.categoryDrink()));
        ids.add(0, seed.categoryDrink());
        return ids;
    }

    static String json(Map<String, ?> body) {
        return JSON.writeValueAsString(body);
    }
}
