package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.annotation.DirtiesContext;
import vn.giaodoan.restaurant.cache.PublicCacheInvalidator;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RedisTestSupport;

/**
 * Lượt đọc chạy đồng thời với thao tác ghi không nạp bản cũ vào đệm (tính năng 006, FR-022a; Story 6 kịch bản 10), trên
 * PostgreSQL và Redis thật, hai script Lua chạy thật.
 *
 * <p>Cách chặn lượt đọc: {@code @MockitoSpyBean} bọc {@link PublicRestaurantQuery}; hàm đọc gọi hàm thật (đã đọc xong
 * database) rồi dừng ở một chốt cho tới khi test thả. Trong lúc đó test đổi dữ liệu và làm mất hiệu lực đệm trong một
 * giao dịch.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CacheConcurrencyTest extends MenuIntegrationTest {

    @MockitoSpyBean
    private PublicRestaurantQuery query;

    @MockitoSpyBean
    private StringRedisTemplate redis;

    @Autowired
    private PublicCacheInvalidator invalidator;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    private long id;
    private Dish dish;
    private String detailKey;
    private String menuKey;
    private String generationKey;

    @BeforeEach
    void restaurantWithADish() {
        id = fixtures().restaurant(OWNER).name("Tên cũ").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create().restaurant().getId();
        dish = dishes().dish(id).name("Cơm tấm").price(40_000).status(DishStatus.APPROVED).create();
        detailKey = "restaurant:detail::" + id;
        menuKey = "restaurant:menu::" + id;
        generationKey = "restaurant:gen::" + id;
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }

    private String ok(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.text();
    }

    /** Chặn lượt đọc đầu tiên ngay sau khi nó đọc xong database. */
    private record Gate(CountDownLatch databaseRead, CountDownLatch release) {

        Gate() {
            this(new CountDownLatch(1), new CountDownLatch(1));
        }

        Answer<Object> answer() {
            return invocation -> {
                Object result = invocation.callRealMethod();
                databaseRead.countDown();
                assertThat(release.await(20, TimeUnit.SECONDS)).as("test thả lượt đọc").isTrue();
                return result;
            };
        }
    }

    /**
     * Lượt đọc đã đọc database cũ, thao tác ghi hoàn tất, rồi lượt đọc mới nạp đệm: bản cũ không được vào đệm.
     */
    private void assertStaleReadIsNotCached(Gate gate, String path, String key, String oldText, String newText,
            Runnable write) throws Exception {
        CompletableFuture<String> slow = CompletableFuture.supplyAsync(() -> ok(path));
        assertThat(gate.databaseRead().await(20, TimeUnit.SECONDS)).as("lượt đọc đã đọc database").isTrue();
        transaction().executeWithoutResult(status -> {
            write.run();
            invalidator.invalidateAfterCommit(id);
        });
        gate.release().countDown();

        assertThat(slow.get(20, TimeUnit.SECONDS)).contains(oldText);
        assertThat(RedisTestSupport.keys(key)).as("bản cũ không được nạp").isEmpty();
        assertThat(RedisTestSupport.get(generationKey)).isEqualTo("1");
        assertThat(ok(path)).contains(newText).doesNotContain(oldText);
        assertThat(RedisTestSupport.get(key)).contains(newText).doesNotContain(oldText);
    }

    @Test
    void aSlowDetailReadDoesNotCacheTheOldValue() throws Exception {
        Gate gate = new Gate();
        doAnswer(gate.answer()).doCallRealMethod().when(query).detail(id);

        assertStaleReadIsNotCached(gate, "/restaurants/" + id, detailKey, "Tên cũ", "Tên mới",
                () -> jdbc.update("UPDATE restaurants SET name = 'Tên mới' WHERE id = ?", id));
    }

    @Test
    void aSlowMenuReadDoesNotCacheTheOldValue() throws Exception {
        Gate gate = new Gate();
        doAnswer(gate.answer()).doCallRealMethod().when(query).menu(id);

        assertStaleReadIsNotCached(gate, "/restaurants/" + id + "/menu", menuKey, "40000", "45000",
                () -> jdbc.update("UPDATE dishes SET price = 45000 WHERE id = ?", dish.getId()));
    }

    // ===== lượt đọc chậm đua với thao tác ghi thật qua HTTP (T094) =====

    /** Thao tác ghi thật: gọi đường HTTP của chủ quán hoặc Admin và khẳng định thành công; đệm do đường đó làm mất hiệu lực. */
    private Runnable httpWrite(java.util.function.Supplier<Response> call) {
        return () -> assertThat(call.get().status()).isEqualTo(200);
    }

    private void assertRealWriteRace(Gate gate, String path, String key, String oldText, String newText,
            java.util.function.Supplier<Response> write) throws Exception {
        CompletableFuture<String> slow = CompletableFuture.supplyAsync(() -> ok(path));
        assertThat(gate.databaseRead().await(20, TimeUnit.SECONDS)).as("lượt đọc đã đọc database").isTrue();
        httpWrite(write).run();
        gate.release().countDown();

        assertThat(slow.get(20, TimeUnit.SECONDS)).contains(oldText);
        assertThat(RedisTestSupport.keys(key)).as("bản cũ không được nạp").isEmpty();
        assertThat(RedisTestSupport.get(generationKey)).as("đúng một lần làm mất hiệu lực").isEqualTo("1");
        assertThat(ok(path)).contains(newText).doesNotContain(oldText);
    }

    @Test
    void aSlowMenuReadRacingARealPriceChangeDoesNotCacheTheOldPrice() throws Exception {
        Gate gate = new Gate();
        doAnswer(gate.answer()).doCallRealMethod().when(query).menu(id);
        long version = ((Number) dishRow(dish.getId()).get("version")).longValue();

        assertRealWriteRace(gate, "/restaurants/" + id + "/menu", menuKey, "40000", "45000",
                () -> putJson(dishUrl(dish.getId()) + "/price", owner(),
                        "{\"version\":" + version + ",\"price\":45000}"));
    }

    @Test
    void aSlowDetailReadRacingARealRestaurantUpdateDoesNotCacheTheOldName() throws Exception {
        Gate gate = new Gate();
        doAnswer(gate.answer()).doCallRealMethod().when(query).detail(id);
        long version = ((Number) restaurantRow(id).get("version")).longValue();

        assertRealWriteRace(gate, "/restaurants/" + id, detailKey, "Tên cũ", "Tên mới",
                () -> put(owner(), updateBody(version, "Tên mới")));
    }

    @Test
    void aSlowMenuReadRacingAnAdminRemovalDoesNotCacheTheRemovedDish() throws Exception {
        Gate gate = new Gate();
        doAnswer(gate.answer()).doCallRealMethod().when(query).menu(id);

        assertRealWriteRace(gate, "/restaurants/" + id + "/menu", menuKey, "Cơm tấm", "\"categories\":[]",
                () -> removeDish(dish.getId(), "Món vi phạm quy định", admin()));
    }

    // ===== làm mất hiệu lực =====

    private String nameSeenByAnotherConnection() throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement("SELECT name FROM restaurants WHERE id = ?")) {
            statement.setLong(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getString(1);
            }
        }
    }

    @Test
    void theInvalidationScriptIsSentAfterTheCommit() throws SQLException {
        List<String> seenWhenInvalidating = new CopyOnWriteArrayList<>();
        doAnswer(invocation -> {
            List<?> keys = invocation.getArgument(1);
            if (keys.size() == 3) {
                seenWhenInvalidating.add(nameSeenByAnotherConnection());
            }
            return invocation.callRealMethod();
        }).when(redis).execute(any(RedisScript.class), anyList(), any(Object[].class));

        transaction().executeWithoutResult(status -> {
            jdbc.update("UPDATE restaurants SET name = 'Tên mới' WHERE id = ?", id);
            invalidator.invalidateAfterCommit(id);
            try {
                // Đối chứng: trước commit, kết nối khác còn thấy dữ liệu cũ
                assertThat(nameSeenByAnotherConnection()).isEqualTo("Tên cũ");
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
            assertThat(seenWhenInvalidating).as("chưa gửi script trước commit").isEmpty();
        });

        assertThat(seenWhenInvalidating).containsExactly("Tên mới");
    }

    @Test
    void theInvalidationDeletesBothKeysAndRaisesTheGenerationWithoutExpiry() {
        ok("/restaurants/" + id);
        ok("/restaurants/" + id + "/menu");
        assertThat(RedisTestSupport.keys("restaurant:*")).containsExactly(detailKey, menuKey);

        transaction().executeWithoutResult(status -> invalidator.invalidateAfterCommit(id));

        assertThat(RedisTestSupport.keys("restaurant:*")).containsExactly(generationKey);
        assertThat(RedisTestSupport.get(generationKey)).isEqualTo("1");
        assertThat(RedisTestSupport.ttlMillis(generationKey)).as("khóa gen không đặt hạn").isEqualTo(-1);

        transaction().executeWithoutResult(status -> invalidator.invalidateAfterCommit(id));

        assertThat(RedisTestSupport.get(generationKey)).isEqualTo("2");
        assertThat(RedisTestSupport.ttlMillis(generationKey)).isEqualTo(-1);
    }

    @Test
    void aReadAfterAnInvalidationCachesAgain() {
        transaction().executeWithoutResult(status -> invalidator.invalidateAfterCommit(id));

        ok("/restaurants/" + id);
        ok("/restaurants/" + id + "/menu");

        assertThat(RedisTestSupport.keys("restaurant:*")).containsExactly(detailKey, generationKey, menuKey);
    }

    @Test
    void aRollbackLeavesTheCacheAndTheGenerationAlone() {
        String cached = ok("/restaurants/" + id);

        transaction().executeWithoutResult(status -> {
            jdbc.update("UPDATE restaurants SET name = 'Tên mới' WHERE id = ?", id);
            invalidator.invalidateAfterCommit(id);
            status.setRollbackOnly();
        });

        assertThat(RedisTestSupport.keys("restaurant:*")).containsExactly(detailKey);
        assertThat(ok("/restaurants/" + id)).isEqualTo(cached);
    }

    @Test
    void invalidatingOutsideATransactionIsAProgrammingError() {
        assertThatThrownBy(() -> invalidator.invalidateAfterCommit(id)).isInstanceOf(IllegalStateException.class);
    }
}
