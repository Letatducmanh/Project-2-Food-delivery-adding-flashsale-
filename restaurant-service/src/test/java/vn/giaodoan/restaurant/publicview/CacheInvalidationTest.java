package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import tools.jackson.databind.JsonNode;
import org.springframework.test.annotation.DirtiesContext;
import vn.giaodoan.restaurant.cache.PublicCacheInvalidator;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.outbox.DishEventWriter;
import vn.giaodoan.restaurant.outbox.RestaurantEventWriter;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantRequests;

/**
 * Mười bảy thao tác ghi của 004 và 005 làm mất hiệu lực đệm chi tiết và thực đơn sau commit (tính năng 006, FR-020,
 * FR-021; specs/006-khach-xem-quan/data-model.md mục 4, W01 đến W17). Mỗi thao tác: nạp đệm, gọi đường HTTP ghi thật,
 * số thế hệ tăng đúng 1, hai khóa dữ liệu bị xóa, lần đọc công khai kế tiếp đúng. Cả bộ chạy trên Redis thật.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CacheInvalidationTest extends PublicWriteTestBase {

    @MockitoSpyBean
    private DishEventWriter dishEvents;

    @MockitoSpyBean
    private RestaurantEventWriter restaurantEvents;

    @Autowired
    private PublicCacheInvalidator invalidator;

    private Seed seed;

    @BeforeEach
    void seedData() {
        seed = seedAll();
    }

    // ===== khung dùng chung =====

    private static String detailKey(long id) {
        return "restaurant:detail::" + id;
    }

    private static String menuKey(long id) {
        return "restaurant:menu::" + id;
    }

    private static String generationKey(long id) {
        return "restaurant:gen::" + id;
    }

    private long generation(long id) {
        String value = RedisTestSupport.get(generationKey(id));
        return value.isEmpty() ? 0 : Long.parseLong(value);
    }

    private JsonNode publicJson(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(path + " " + response.text()).isEqualTo(200);
        return response.json();
    }

    private JsonNode detail(long id) {
        return publicJson("/restaurants/" + id);
    }

    private JsonNode menu(long id) {
        return publicJson("/restaurants/" + id + "/menu");
    }

    /** Nạp cả hai khóa dữ liệu bằng lượt đọc công khai thật. */
    private void prime(long id) {
        detail(id);
        menu(id);
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).contains(detailKey(id), menuKey(id));
    }

    /** Quán chưa duyệt không đọc được để nạp: đặt sẵn hai khóa bằng tay. */
    private void primeByHand(long id) {
        RedisTestSupport.set(detailKey(id), "{\"v\":1,\"data\":{}}");
        RedisTestSupport.set(menuKey(id), "{\"v\":1,\"data\":{}}");
    }

    /**
     * Thao tác W{@code operation}: nạp đệm, ghi, rồi khẳng định số thế hệ của quán tăng đúng 1, hai khóa dữ liệu đã
     * xóa và thao tác thành công như thường (mã HTTP đúng).
     */
    private Response writeAndExpectInvalidation(int operation) {
        long id = affectedRestaurant(operation, seed);
        if (operation >= 16) {
            primeByHand(id);
        } else {
            prime(id);
        }
        long before = generation(id);

        Response response = run(operation, seed);

        assertThat(response.status()).as("W%02d %s", operation, response.text()).isEqualTo(expectedStatus(operation));
        assertThat(generation(id)).as("số thế hệ sau W%02d", operation).isEqualTo(before + 1);
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).as("khóa còn lại sau W%02d", operation)
                .containsExactly(generationKey(id));
        return response;
    }

    private static List<String> dishNames(JsonNode menu) {
        List<String> names = new ArrayList<>();
        menu.get("categories").forEach(group -> group.get("dishes").forEach(dish -> names.add(dish.get("name").asString())));
        return names;
    }

    private static JsonNode group(JsonNode menu, String name) {
        for (JsonNode group : menu.get("categories")) {
            if (!group.get("name").isNull() && group.get("name").asString().equals(name)) {
                return group;
            }
        }
        return null;
    }

    // ===== khung =====

    @Test
    void invalidatingOutsideATransactionIsAProgrammingError() {
        assertThatThrownBy(() -> invalidator.invalidateAfterCommit(seed.restaurant()))
                .isInstanceOf(IllegalStateException.class);
    }

    // ===== W01 đến W06: món của chủ quán =====

    @Test
    void w01CreateDish() {
        long id = seed.restaurant();
        List<String> before = dishNames(menu(id));

        writeAndExpectInvalidation(1);

        // Món mới chờ duyệt nên thực đơn không đổi
        assertThat(dishNames(menu(id))).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM dishes WHERE name = 'Bún bò Huế'", Long.class))
                .isEqualTo(1);
    }

    @Test
    void w02EditDish() {
        writeAndExpectInvalidation(2);

        // Sửa món đã duyệt thì gửi duyệt lại: món biến khỏi thực đơn
        assertThat(dishNames(menu(seed.restaurant()))).doesNotContain("Phở sửa", "Bún bò Huế đặc biệt");
    }

    @Test
    void w03ChangeDishCategory() {
        writeAndExpectInvalidation(3);

        JsonNode menu = menu(seed.restaurant());
        assertThat(groupDishNames(group(menu, "Đồ uống"))).containsExactly("Phở đổi nhóm");
        assertThat(groupDishNames(group(menu, "Món chính"))).doesNotContain("Phở đổi nhóm");
    }

    @Test
    void w04ChangePrice() {
        // Món đã duyệt: giá mới hiện ngay
        writeAndExpectInvalidation(4);
        assertThat(prices(menu(seed.restaurant()))).contains(70_000L);

        // Món bị từ chối được gửi lại khi đổi giá: vẫn xóa đệm, thực đơn không đổi vì món chưa hiện
        long rejected = dishes().dish(seed.restaurant()).name("Món bị từ chối").status(DishStatus.REJECTED)
                .create().getId();
        prime(seed.restaurant());
        long before = generation(seed.restaurant());
        long version = ((Number) dishRow(rejected).get("version")).longValue();

        Response response = putJson(dishUrl(rejected) + "/price", owner(), json(Map.of("version", version, "price", 30_000)));

        assertThat(response.status()).isEqualTo(200);
        assertThat(generation(seed.restaurant())).isEqualTo(before + 1);
        assertThat(RedisTestSupport.keys("restaurant:*::" + seed.restaurant())).containsExactly(generationKey(seed.restaurant()));
        assertThat(dishNames(menu(seed.restaurant()))).doesNotContain("Món bị từ chối");
    }

    private static List<Long> prices(JsonNode menu) {
        List<Long> prices = new ArrayList<>();
        menu.get("categories").forEach(group -> group.get("dishes").forEach(dish -> prices.add(dish.get("price").asLong())));
        return prices;
    }

    @Test
    void w05SetAvailability() {
        writeAndExpectInvalidation(5);

        JsonNode dish = group(menu(seed.restaurant()), "Món chính").get("dishes");
        boolean found = false;
        for (JsonNode item : dish) {
            if (item.get("name").asString().equals("Phở hết món")) {
                assertThat(item.get("available").asBoolean()).isFalse();
                found = true;
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    void w06DeleteDish() {
        writeAndExpectInvalidation(6);

        assertThat(dishNames(menu(seed.restaurant()))).doesNotContain("Phở xóa");
    }

    // ===== W07 đến W10: danh mục =====

    @Test
    void w07CreateCategory() {
        long id = seed.restaurant();
        JsonNode before = menu(id);

        writeAndExpectInvalidation(7);

        // Danh mục rỗng không hiện nên thực đơn không đổi
        assertThat(menu(id)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM menu_categories WHERE name = 'Tráng miệng'", Long.class))
                .isEqualTo(1);
    }

    @Test
    void w08RenameCategory() {
        writeAndExpectInvalidation(8);
        assertThat(group(menu(seed.restaurant()), "Nước uống")).isNull();
        // "Đồ uống" chưa có món công khai nên chưa hiện: dùng danh mục có món để thấy tên mới
        long main = seed.categoryMain();
        prime(seed.restaurant());
        long generation = generation(seed.restaurant());

        assertThat(putJson(RestaurantRequests.categoryPath(main), owner(), json(Map.of("name", "Món chính mới")))
                .status()).isEqualTo(200);

        assertThat(generation(seed.restaurant())).isEqualTo(generation + 1);
        assertThat(group(menu(seed.restaurant()), "Món chính mới")).isNotNull();
        assertThat(group(menu(seed.restaurant()), "Món chính")).isNull();

        // Đổi thành đúng tên đang có vẫn xóa đệm (D43)
        prime(seed.restaurant());
        generation = generation(seed.restaurant());
        assertThat(putJson(RestaurantRequests.categoryPath(main), owner(), json(Map.of("name", "Món chính mới")))
                .status()).isEqualTo(200);
        assertThat(generation(seed.restaurant())).isEqualTo(generation + 1);
    }

    @Test
    void w09ReorderCategories() {
        // Hai danh mục cùng có món công khai để thứ tự nhìn thấy được
        dishes().dish(seed.restaurant()).name("Trà đào")
                .category(categoryRepository.findById(seed.categoryDrink()).orElseThrow())
                .status(DishStatus.APPROVED).create();
        List<String> before = names(menu(seed.restaurant()));
        assertThat(before.indexOf("Món chính")).isLessThan(before.indexOf("Đồ uống"));

        writeAndExpectInvalidation(9);

        List<String> after = names(menu(seed.restaurant()));
        assertThat(after.indexOf("Đồ uống")).isLessThan(after.indexOf("Món chính"));

        // Sắp đúng thứ tự đang có vẫn xóa đệm (D43)
        prime(seed.restaurant());
        long generation = generation(seed.restaurant());
        assertThat(putJson(RestaurantRequests.CATEGORIES_PATH + "/order", owner(), json(Map.of("categoryIds",
                List.of(seed.categoryDrink(), seed.categoryMain(), seed.categoryTemp())))).status()).isEqualTo(200);
        assertThat(generation(seed.restaurant())).isEqualTo(generation + 1);
    }

    private static List<String> names(JsonNode menu) {
        List<String> names = new ArrayList<>();
        menu.get("categories").forEach(group -> names.add(group.get("name").isNull() ? null : group.get("name").asString()));
        return names;
    }

    @Test
    void w10DeleteCategory() {
        assertThat(group(menu(seed.restaurant()), "Tạm")).isNotNull();

        writeAndExpectInvalidation(10);

        JsonNode menu = menu(seed.restaurant());
        assertThat(group(menu, "Tạm")).isNull();
        // Món của danh mục bị xóa sang nhóm không tên, đứng cuối
        JsonNode last = menu.get("categories").get(menu.get("categories").size() - 1);
        assertThat(last.get("name").isNull()).isTrue();
        assertThat(groupDishNames(last)).containsExactly("Phở nhóm tạm");
    }

    private static List<String> groupDishNames(JsonNode group) {
        List<String> names = new ArrayList<>();
        group.get("dishes").forEach(dish -> names.add(dish.get("name").asString()));
        return names;
    }

    // ===== W11 và W12: hồ sơ quán =====

    @Test
    void w11UpdateRestaurant() {
        writeAndExpectInvalidation(11);

        JsonNode detail = detail(seed.restaurant());
        assertThat(detail.get("name").asString()).isEqualTo("Quán đổi tên");
        assertThat(detail.get("street").asString()).isEqualTo("99 Lê Lợi");
        assertThat(detail.get("deliveryFee").asLong()).isEqualTo(20_000);
        List<Integer> cuisines = new ArrayList<>();
        detail.get("cuisines").forEach(cuisine -> cuisines.add(cuisine.get("id").asInt()));
        assertThat(cuisines).containsExactly(2, 1);
    }

    @Test
    void w12SetOperatingStatus() {
        assertThat(detail(seed.restaurant()).get("operatingStatus").asString()).isEqualTo("OPEN");

        writeAndExpectInvalidation(12);

        assertThat(detail(seed.restaurant()).get("operatingStatus").asString()).isEqualTo("PAUSED");
    }

    // ===== W13 đến W15: Admin quyết định món =====

    @Test
    void w13ApproveDish() {
        assertThat(dishNames(menu(seed.restaurant()))).doesNotContain("Phở chờ duyệt");

        writeAndExpectInvalidation(13);

        assertThat(dishNames(menu(seed.restaurant()))).contains("Phở chờ duyệt");
    }

    @Test
    void w14RejectDish() {
        writeAndExpectInvalidation(14);

        assertThat(dishNames(menu(seed.restaurant()))).doesNotContain("Phở chờ từ chối");
    }

    @Test
    void w15RemoveDish() {
        assertThat(dishNames(menu(seed.restaurant()))).contains("Phở bị gỡ");

        writeAndExpectInvalidation(15);

        assertThat(dishNames(menu(seed.restaurant()))).doesNotContain("Phở bị gỡ");
    }

    // ===== W16 và W17: Admin duyệt hồ sơ quán =====

    @Test
    void w16ApproveRestaurant() {
        long id = seed.restaurantToApprove();
        assertThat(get("/restaurants/" + id, Identity.anonymous()).status()).isEqualTo(404);

        writeAndExpectInvalidation(16);

        assertThat(detail(id).get("name").asString()).isEqualTo("Quán chờ duyệt");
        assertThat(menu(id).get("categories").size()).isZero();
    }

    @Test
    void w17RejectRestaurant() {
        long id = seed.restaurantToReject();

        writeAndExpectInvalidation(17);

        assertThat(get("/restaurants/" + id, Identity.anonymous()).status()).isEqualTo(404);
        assertThat(get("/restaurants/" + id + "/menu", Identity.anonymous()).status()).isEqualTo(404);
    }

    // ===== không xóa đệm =====

    /** Khẳng định thao tác không làm đổi số thế hệ và không xóa khóa nào của quán {@code id}. */
    private void assertCacheUntouched(long id, long generationBefore, Response response, int status, String code) {
        assertThat(response.status()).as(response.text()).isEqualTo(status);
        if (code != null) {
            assertThat(response.json().get("code").asString()).isEqualTo(code);
        }
        assertThat(generation(id)).isEqualTo(generationBefore);
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).contains(detailKey(id), menuKey(id));
    }

    @Test
    void noInvalidationOnRejectedOrRolledBackWrite() {
        long id = seed.restaurant();
        prime(id);
        long before = generation(id);
        long staleVersion = 9_999;

        // 409 STALE_VERSION
        assertCacheUntouched(id, before, putJson(dishUrl(seed.dishPrice()) + "/price", owner(),
                json(Map.of("version", staleVersion, "price", 70_000))), 409, "STALE_VERSION");
        assertCacheUntouched(id, before, put(owner(), updateBody(staleVersion, "Tên mới")), 409, "STALE_VERSION");
        // Món đang chờ duyệt bị khóa
        assertCacheUntouched(id, before, putMultipart(dishUrl(seed.dishApprove()), owner(), RestaurantRequests
                .validDishEdit(((Number) dishRow(seed.dishApprove()).get("version")).longValue())), 409, "DISH_LOCKED");
        // 400
        assertCacheUntouched(id, before, putJson(dishUrl(seed.dishPrice()) + "/price", owner(),
                json(Map.of("version", ((Number) dishRow(seed.dishPrice()).get("version")).longValue(), "price", -1))),
                400, "VALIDATION_ERROR");
        assertCacheUntouched(id, before, postJson(RestaurantRequests.CATEGORIES_PATH, owner(), json(Map.of("name", " "))),
                400, "VALIDATION_ERROR");
        // 404 và 409 khác
        assertCacheUntouched(id, before, delete(dishUrl(987_654_321L), owner()), 404, "DISH_NOT_FOUND");
        assertCacheUntouched(id, before, putJson(RestaurantRequests.CATEGORIES_PATH + "/order", owner(),
                json(Map.of("categoryIds", List.of(seed.categoryMain())))), 409, "CATEGORY_LIST_CHANGED");
        assertCacheUntouched(id, before, postJson(RestaurantRequests.CATEGORIES_PATH, owner(),
                json(Map.of("name", "Món chính"))), 409, "CATEGORY_NAME_TAKEN");
        // Admin quyết định lần hai trên món đã xử lý
        assertThat(approveDish(seed.dishApprove(), admin()).status()).isEqualTo(200);
        long afterFirstDecision = generation(id);
        prime(id);
        assertCacheUntouched(id, afterFirstDecision, approveDish(seed.dishApprove(), admin()), 409, "ALREADY_PROCESSED");
        assertCacheUntouched(id, afterFirstDecision, removeDish(seed.dishReject(), "Không đủ điều kiện", admin()), 409,
                "DISH_STATE_INVALID");
    }

    @Test
    void noInvalidationWhenWritingTheEventFailsAndTheTransactionRollsBack() {
        long id = seed.restaurant();
        prime(id);
        long before = generation(id);
        doThrow(new IllegalStateException("mô phỏng: không ghi được sự kiện")).when(dishEventsTarget())
                .writeApproved(any(), any(), any());

        Response response = approveDish(seed.dishApprove(), admin());

        assertThat(response.status()).isEqualTo(500);
        assertThat(generation(id)).isEqualTo(before);
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).contains(detailKey(id), menuKey(id));
        assertThat(dishRow(seed.dishApprove()).get("approval_status")).isEqualTo("PENDING");
    }

    @Test
    void noInvalidationWhenWritingTheRestaurantEventFails() {
        long id = seed.restaurantToApprove();
        primeByHand(id);
        doThrow(new IllegalStateException("mô phỏng: không ghi được sự kiện")).when(restaurantEventsTarget())
                .writeApproved(any(), any());

        Response response = approveRestaurant(id, admin());

        assertThat(response.status()).isEqualTo(500);
        assertThat(generation(id)).isZero();
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).containsExactly(detailKey(id), menuKey(id));
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("PENDING");
    }

    /** Spy nằm bên trong proxy giao dịch (xem {@code DishEventTest}): stub phải đặt trên đối tượng đích. */
    private DishEventWriter dishEventsTarget() {
        return AopTestUtils.getUltimateTargetObject(dishEvents);
    }

    private RestaurantEventWriter restaurantEventsTarget() {
        return AopTestUtils.getUltimateTargetObject(restaurantEvents);
    }

    @Test
    void noInvalidationOnUnchangedWrite() {
        long id = seed.restaurant();
        prime(id);
        long before = generation(id);
        long editVersion = ((Number) dishRow(seed.dishEdit()).get("version")).longValue();

        // W02: đúng tên và mô tả đang có
        assertCacheUntouched(id, before, putMultipart(dishUrl(seed.dishEdit()), owner(), new RestaurantRequests.Multipart()
                .field("version", Long.toString(editVersion)).field("name", "Phở sửa")
                .field("description", (String) dishRow(seed.dishEdit()).get("description"))), 200, null);
        // W03: đúng danh mục đang có
        assertCacheUntouched(id, before, putJson(dishUrl(seed.dishCategory()) + "/category", owner(), json(Map.of(
                "version", ((Number) dishRow(seed.dishCategory()).get("version")).longValue(),
                "categoryId", seed.categoryMain()))), 200, null);
        // W04: đúng giá đang có
        assertCacheUntouched(id, before, putJson(dishUrl(seed.dishPrice()) + "/price", owner(), json(Map.of(
                "version", ((Number) dishRow(seed.dishPrice()).get("version")).longValue(), "price", 50_000))), 200,
                null);
        // W05: đúng trạng thái còn món đang có
        assertCacheUntouched(id, before, putJson(dishUrl(seed.dishAvailability()) + "/availability", owner(),
                json(Map.of("available", true))), 200, null);
        // W12: đúng tình trạng nhận đơn đang có
        assertCacheUntouched(id, before, putJson(ME + "/operating-status", owner(), json(Map.of("status", "OPEN"))), 200,
                null);
    }

    @Test
    void noInvalidationForNonPublicWrites() {
        long id = seed.restaurant();
        prime(id);
        long before = generation(id);

        // Nộp hồ sơ lần đầu của một chủ quán khác
        Response submitted = postMultipart(RestaurantRequests.SUBMIT_PATH, Identity.merchant(71),
                RestaurantRequests.validSubmit());
        assertThat(submitted.status()).as(submitted.text()).isEqualTo(201);
        long newRestaurant = submitted.json().get("id").asLong();

        // Gửi lại hồ sơ đã bị từ chối
        long rejected = fixtures().restaurant(72).approval(ApprovalStatus.REJECTED).create().restaurant().getId();
        long rejectedVersion = ((Number) restaurantRow(rejected).get("version")).longValue();
        assertThat(postJson(ME + "/resubmit", Identity.merchant(72), json(Map.of("version", rejectedVersion))).status())
                .isEqualTo(200);

        // Nộp giấy tờ mới (quán đã duyệt của chủ quán đang thử)
        assertThat(uploadPdf(owner(), "BUSINESS_LICENSE").status()).isEqualTo(201);

        // Admin duyệt và từ chối giấy tờ của quán chờ duyệt
        long pending = seed.restaurantToReject();
        List<Long> documentIds = jdbc.queryForList(
                "SELECT id FROM restaurant_documents WHERE restaurant_id = ? ORDER BY id", Long.class, pending);
        assertThat(approveDocument(pending, documentIds.get(0), admin()).status()).isEqualTo(200);
        assertThat(rejectDocument(pending, documentIds.get(1), reasonJson("Giấy mờ"), admin()).status())
                .isEqualTo(200);

        assertThat(generation(id)).isEqualTo(before);
        assertThat(generation(newRestaurant)).isZero();
        assertThat(generation(rejected)).isZero();
        assertThat(generation(pending)).isZero();
        assertThat(RedisTestSupport.keys("restaurant:gen::*")).isEmpty();
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).containsExactly(detailKey(id), menuKey(id));
    }
}
