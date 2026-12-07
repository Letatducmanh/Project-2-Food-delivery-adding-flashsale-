package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 4 kịch bản 5 (tính năng 007, Phase 5; mẫu {@code CacheConcurrencyTest} của 006): một lượt đọc chi tiết CHẬM (đã
 * đọc database cũ, bị giữ ở chốt) chạy đồng thời với đặt logo hoặc đặt mô tả qua API thật: sau khi cả hai xong, đệm KHÔNG
 * chứa bản cũ (số thế hệ làm lượt đọc chậm không nạp bản cũ). Nhiều lượt đọc trượt đệm đồng thời chỉ nạp bản {@code v} 2.
 * PostgreSQL và Redis thật, script Lua chạy thật.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RestaurantMediaCacheConcurrencyTest extends PublicWriteTestBase {

    @MockitoSpyBean
    private PublicRestaurantQuery query;

    private long id;
    private String detailKey;
    private String generationKey;

    @BeforeEach
    void approvedRestaurant() {
        id = fixtures().restaurant(OWNER).name("Quán đua").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create().restaurant().getId();
        detailKey = "restaurant:detail::" + id;
        generationKey = "restaurant:gen::" + id;
    }

    private JsonNode detail() {
        Response response = get("/restaurants/" + id, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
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
     * Lượt đọc chậm đã đọc database cũ; thao tác ghi thật hoàn tất (làm mất hiệu lực sau commit); rồi lượt đọc chậm mới
     * định nạp đệm: bản cũ không được vào đệm, lần đọc kế tiếp thấy bản mới.
     */
    private void assertSlowReadDoesNotCacheTheOldValue(String field, String oldValue, String newValue,
            Supplier<Response> write) throws Exception {
        Gate gate = new Gate();
        doAnswer(gate.answer()).doCallRealMethod().when(query).detail(id);

        CompletableFuture<JsonNode> slow = CompletableFuture.supplyAsync(this::detail);
        assertThat(gate.databaseRead().await(20, TimeUnit.SECONDS)).as("lượt đọc đã đọc database").isTrue();
        Response written = write.get();
        assertThat(written.status()).as(written.text()).isEqualTo(200);
        gate.release().countDown();

        assertThat(slow.get(20, TimeUnit.SECONDS).get(field).toString()).as("lượt đọc chậm trả bản cũ")
                .isEqualTo(oldValue);
        assertThat(RedisTestSupport.keys(detailKey)).as("bản cũ không được nạp").isEmpty();
        assertThat(RedisTestSupport.get(generationKey)).as("đúng một lần làm mất hiệu lực").isEqualTo("1");
        assertThat(detail().get(field).toString()).as("lần đọc kế tiếp thấy bản mới").isEqualTo(newValue);
        assertThat(RedisTestSupport.get(detailKey)).startsWith("{\"v\":2,");
    }

    @Test
    void aSlowDetailReadRacingALogoUploadDoesNotCacheTheOldFlag() throws Exception {
        long version = versionSeenBy(owner());

        assertSlowReadDoesNotCacheTheOldValue("hasLogo", "false", "true",
                () -> putMultipart(ME + "/logo", owner(), new Multipart().field("version", Long.toString(version))
                        .file("image", "anh.jpg", "image/jpeg", TestFiles.jpeg())));
    }

    @Test
    void aSlowDetailReadRacingADescriptionChangeDoesNotCacheTheOldDescription() throws Exception {
        long version = versionSeenBy(owner());

        assertSlowReadDoesNotCacheTheOldValue("description", "null", "\"Mô tả mới\"",
                () -> putJson(ME + "/description", owner(),
                        json(Map.of("version", version, "description", "Mô tả mới"))));
    }

    @Test
    void concurrentCacheMissesOnlyStoreTheV2Envelope() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        List<CompletableFuture<JsonNode>> reads = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            reads.add(CompletableFuture.supplyAsync(() -> {
                try {
                    assertThat(go.await(20, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                return detail();
            }));
        }
        go.countDown();

        for (CompletableFuture<JsonNode> read : reads) {
            JsonNode body = read.get(20, TimeUnit.SECONDS);
            assertThat(body.has("hasLogo")).isTrue();
            assertThat(body.has("hasCover")).isTrue();
            assertThat(body.has("description")).isTrue();
        }
        assertThat(RedisTestSupport.get(detailKey)).as("chỉ bản v 2 được nạp").startsWith("{\"v\":2,")
                .doesNotContain("{\"v\":1,");
    }
}
