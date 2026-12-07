package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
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
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 1 kịch bản 8, SC-006 (tính năng 007; mẫu {@code ConcurrentDishEditTest}): hai tab cùng {@code version} cho đúng
 * một {@code 200} và một {@code 409 STALE_VERSION}; tệp của yêu cầu thua bị xóa; không bao giờ có hai logo; sau mỗi vòng
 * số tệp trong {@code restaurants/} bằng số cột ảnh khác {@code NULL}. Mỗi kịch bản đua lặp {@value #ROUNDS} vòng.
 * Phase 4 (T067): logo song song với mô tả cùng {@code version}, và hai tab cùng sửa mô tả, không mất cập nhật.
 */
class ConcurrentRestaurantMediaTest extends MerchantIntegrationTest {

    private static final int ROUNDS = 20;

    private ExecutorService pool;
    private long id;

    @BeforeEach
    void startPool() {
        pool = Executors.newFixedThreadPool(2);
        id = fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).create().restaurant().getId();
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

    private Response put(String slot, long version, byte[] image, String contentType) {
        return putMultipart(ME + "/" + slot, owner(), new Multipart().field("version", Long.toString(version))
                .file("image", "anh", contentType, image));
    }

    private Response clear(String slot, long version) {
        return delete(ME + "/" + slot + "?version=" + version, owner());
    }

    private Response describe(long version, String description) {
        return putJson(ME + "/description", owner(),
                JSON.writeValueAsString(Map.of("version", version, "description", description)));
    }

    private long version() {
        return ((Number) restaurantRow(id).get("version")).longValue();
    }

    /** Số tệp trong kho bằng số cột ảnh khác {@code NULL}, và đúng các khóa đó; không {@code .part}. */
    private void assertStoreMatchesColumns(int round) {
        Map<String, Object> row = restaurantRow(id);
        List<String> keys = new ArrayList<>();
        for (String column : List.of("logo_url", "cover_image_url")) {
            if (row.get(column) != null) {
                keys.add((String) row.get(column));
            }
        }
        assertThat(StoreState.restaurantImageFiles(dishImagesDir())).as("vòng %d: tệp so với cột", round)
                .containsExactlyInAnyOrderElementsOf(keys);
        assertThat(StoreState.filesIn(dishImagesDir())).as("vòng %d", round).noneMatch(n -> n.endsWith(".part"));
    }

    private static void assertOneWinnerOneStale(List<Response> responses, int round) {
        assertThat(responses.stream().map(Response::status).sorted().toList())
                .as("vòng %d: %s", round, responses.stream().map(Response::text).toList())
                .containsExactly(200, 409);
        Response loser = responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertThat(loser.json().get("code").asString()).as("vòng %d", round).isEqualTo("STALE_VERSION");
    }

    @Test
    void twoTabsSettingTheLogoWithTheSameVersionGiveOneSuccessAndOneStaleVersion() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long version = version();

            List<Response> responses = race(() -> put("logo", version, TestFiles.jpeg(), "image/jpeg"),
                    () -> put("logo", version, TestFiles.png(), "image/png"));

            assertOneWinnerOneStale(responses, round);
            String winnerExtension = responses.get(0).status() == 200 ? ".jpg" : ".png";
            assertThat((String) restaurantRow(id).get("logo_url")).as("vòng %d: cột trỏ tệp của bên thắng", round)
                    .endsWith(winnerExtension);
            assertThat(version()).isEqualTo(version + 1);
            assertThat(StoreState.restaurantImageFiles(dishImagesDir())).as("vòng %d: đúng một logo", round)
                    .hasSize(1);
            assertStoreMatchesColumns(round);
        }
    }

    @Test
    void logoAndCoverInParallelWithTheSameVersionGiveExactlyOneSuccess() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long version = version();

            List<Response> responses = race(() -> put("logo", version, TestFiles.jpeg(), "image/jpeg"),
                    () -> put("cover", version, TestFiles.png(), "image/png"));

            assertOneWinnerOneStale(responses, round);
            assertThat(version()).isEqualTo(version + 1);
            assertStoreMatchesColumns(round);
        }
    }

    @Test
    void settingAndClearingTheLogoInParallelStayConsistent() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            if (restaurantRow(id).get("logo_url") == null) {
                assertThat(put("logo", version(), TestFiles.jpeg(), "image/jpeg").status()).isEqualTo(200);
            }
            long version = version();

            List<Response> responses = race(() -> put("logo", version, TestFiles.png(), "image/png"),
                    () -> clear("logo", version));

            assertOneWinnerOneStale(responses, round);
            boolean setWon = responses.get(0).status() == 200;
            Object logo = restaurantRow(id).get("logo_url");
            if (setWon) {
                assertThat((String) logo).as("vòng %d", round).endsWith(".png");
            } else {
                assertThat(logo).as("vòng %d", round).isNull();
            }
            assertThat(StoreState.restaurantImageFiles(dishImagesDir())).as("vòng %d: không bao giờ hai logo", round)
                    .hasSizeLessThanOrEqualTo(1);
            assertStoreMatchesColumns(round);
        }
    }

    @Test
    void theLogoAndTheDescriptionInParallelWithTheSameVersionGiveExactlyOneSuccess() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long version = version();
            Object logoBefore = restaurantRow(id).get("logo_url");
            Object descriptionBefore = restaurantRow(id).get("description");
            String description = "Mô tả vòng " + round;

            List<Response> responses = race(() -> put("logo", version, TestFiles.jpeg(), "image/jpeg"),
                    () -> describe(version, description));

            assertOneWinnerOneStale(responses, round);
            Map<String, Object> row = restaurantRow(id);
            if (responses.get(0).status() == 200) {
                assertThat(row.get("logo_url")).as("vòng %d: logo của bên thắng", round).isNotEqualTo(logoBefore)
                        .isNotNull();
                assertThat(row.get("description")).as("vòng %d: mô tả không đổi", round).isEqualTo(descriptionBefore);
            } else {
                assertThat(row.get("description")).as("vòng %d: mô tả của bên thắng", round).isEqualTo(description);
                assertThat(row.get("logo_url")).as("vòng %d: logo không đổi", round).isEqualTo(logoBefore);
            }
            assertThat(version()).isEqualTo(version + 1);
            assertStoreMatchesColumns(round);
        }
    }

    @Test
    void twoTabsEditingTheDescriptionGiveOneSuccessAndTheWinnerText() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long version = version();
            String first = "Tab một, vòng " + round;
            String second = "Tab hai, vòng " + round;

            List<Response> responses = race(() -> describe(version, first), () -> describe(version, second));

            assertOneWinnerOneStale(responses, round);
            String winner = responses.get(0).status() == 200 ? first : second;
            assertThat(restaurantRow(id).get("description")).as("vòng %d", round).isEqualTo(winner);
            Response okOne = responses.stream().filter(r -> r.status() == 200).findFirst().orElseThrow();
            assertThat(okOne.json().get("description").asString()).isEqualTo(winner);
            assertThat(version()).isEqualTo(version + 1);
        }
    }
}
