package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * FR-021, FR-038, scenario 7 và 8: sửa đồng thời không ghi đè. Hai tab cùng {@code version} cho đúng một {@code 200} và
 * một {@code 409 STALE_VERSION}. Admin xử lý một món {@code PENDING} đúng lúc chủ quán sửa: quyết định của Admin luôn
 * thành công và không bị ghi đè; chủ quán đến trước nhận {@code DISH_LOCKED}, đến sau nhận {@code STALE_VERSION} (quyết
 * định của Admin làm {@code version} tăng), mở lại món rồi sửa thì thành công. Chỉ dùng duyệt và từ chối; ca Admin gỡ ở
 * T084. Mỗi kịch bản đua lặp {@value #ROUNDS} vòng.
 */
class ConcurrentDishEditTest extends MenuIntegrationTest {

    private static final int ROUNDS = 20;

    private ExecutorService pool;
    private long restaurantId;

    @BeforeEach
    void startPool() {
        pool = Executors.newFixedThreadPool(2);
        restaurantId = approvedRestaurantOf(OWNER).getId();
    }

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    private List<Response> race(Supplier<Response> first, Supplier<Response> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Callable<Response> a = () -> {
            ready.countDown();
            assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
            return first.get();
        };
        Callable<Response> b = () -> {
            ready.countDown();
            assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
            return second.get();
        };
        Future<Response> fa = pool.submit(a);
        Future<Response> fb = pool.submit(b);
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        return List.of(fa.get(60, TimeUnit.SECONDS), fb.get(60, TimeUnit.SECONDS));
    }

    private Response edit(long dishId, long version, String name) {
        Multipart form = new Multipart().field("version", Long.toString(version)).field("name", name)
                .file("image", "moi.jpg", "image/jpeg", TestFiles.jpeg());
        return putMultipart(dishUrl(dishId), owner(), form);
    }

    @ParameterizedTest(name = "hai tab cùng version sửa món {0}")
    @EnumSource(value = DishStatus.class, names = { "REJECTED", "APPROVED" })
    void twoTabsWithTheSameVersionGiveOneSuccessAndOneStaleVersion(DishStatus status) throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = dishes().dish(restaurantId).status(status).create().getId();

            List<Response> responses = race(() -> edit(id, 0, "Tên của tab A"), () -> edit(id, 0, "Tên của tab B"));

            assertThat(responses.stream().map(Response::status).sorted().toList())
                    .as("vòng %d: %s", round, responses.stream().map(Response::text).toList())
                    .containsExactly(200, 409);
            Response loser = responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
            assertThat(loser.json().get("code").asString()).as("vòng %d", round).isEqualTo("STALE_VERSION");
            String winnerName = responses.get(0).status() == 200 ? "Tên của tab A" : "Tên của tab B";
            Map<String, Object> row = dishRow(id);
            assertThat(row.get("name")).as("vòng %d: không ghi đè", round).isEqualTo(winnerName);
            assertThat(row.get("version")).as("đổi đúng một lần").isEqualTo(1);
            assertThat(row.get("approval_status")).isEqualTo("PENDING");
            assertImagesMatchRows();
            assertNoDishImageParts();
        }
    }

    @ParameterizedTest(name = "Admin {0} đúng lúc chủ quán sửa món PENDING")
    @ValueSource(strings = { "reject", "approve" })
    void anAdminDecisionRacingAnOwnerEditIsNeverOverwritten(String decision) throws Exception {
        boolean reject = decision.equals("reject");
        String decided = reject ? "REJECTED" : "APPROVED";
        for (int round = 1; round <= ROUNDS; round++) {
            long id = dishes().dish(restaurantId).name("Tên gốc").create().getId();

            List<Response> responses = race(
                    () -> reject ? rejectDish(id, "Không đạt", admin()) : approveDish(id, admin()),
                    () -> edit(id, 0, "Tên chủ quán sửa"));

            Response adminResponse = responses.get(0);
            Response ownerResponse = responses.get(1);
            assertThat(adminResponse.status()).as("vòng %d: %s", round, adminResponse.text()).isEqualTo(200);
            assertThat(ownerResponse.status()).as("vòng %d: %s", round, ownerResponse.text()).isEqualTo(409);
            assertThat(ownerResponse.json().get("code").asString()).as("vòng %d", round)
                    .isIn("DISH_LOCKED", "STALE_VERSION");
            Map<String, Object> row = dishRow(id);
            assertThat(row.get("approval_status")).as("quyết định của Admin còn nguyên").isEqualTo(decided);
            assertThat(row.get("name")).isEqualTo("Tên gốc");
            assertThat(row.get("review_note")).isEqualTo(reject ? "Không đạt" : null);
            assertThat(row.get("reviewed_by")).isEqualTo(ADMIN_ID);
            assertThat(row.get("version")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?", Long.class,
                    String.valueOf(id))).isEqualTo(1L);

            // mở lại món lấy version mới rồi sửa: thành công, không mất dữ liệu của quyết định (sự kiện đã ghi)
            long version = get(dishUrl(id), owner()).json().get("version").asLong();
            Response retry = edit(id, version, "Tên chủ quán sửa");
            assertThat(retry.status()).as("vòng %d: %s", round, retry.text()).isEqualTo(200);
            assertThat(dishRow(id).get("approval_status")).isEqualTo("PENDING");
            assertThat(dishRow(id).get("name")).isEqualTo("Tên chủ quán sửa");
            assertImagesMatchRows();
            assertNoDishImageParts();
        }
    }

    @ParameterizedTest(name = "Admin {0} trước, chủ quán sửa bằng version cũ: STALE_VERSION")
    @ValueSource(strings = { "reject", "approve" })
    void whenTheAdminGoesFirstTheOldVersionIsStaleAndAReloadedEditSucceeds(String decision) {
        long id = dishes().dish(restaurantId).name("Tên gốc").create().getId();
        Response decided = decision.equals("reject") ? rejectDish(id, "Không đạt", admin()) : approveDish(id, admin());
        assertThat(decided.status()).isEqualTo(200);

        assertError(edit(id, 0, "Tên chủ quán sửa"), 409, "STALE_VERSION");

        assertThat(edit(id, 1, "Tên chủ quán sửa").status()).isEqualTo(200);
        assertThat(dishRow(id).get("approval_status")).isEqualTo("PENDING");
    }

    @Test
    void whenTheOwnerGoesFirstThePendingDishIsLockedAndTheAdminStillDecides() {
        long id = dishes().dish(restaurantId).create().getId();

        assertError(edit(id, 0, "Tên chủ quán sửa"), 409, "DISH_LOCKED");

        assertThat(approveDish(id, admin()).status()).isEqualTo(200);
        assertImagesMatchRows();
    }
}
