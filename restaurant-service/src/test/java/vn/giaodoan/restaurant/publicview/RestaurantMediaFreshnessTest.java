package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.SqlStatements;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 4 kịch bản 1 và 2, SC-005 (tính năng 007, Phase 5): đệm chi tiết quán luôn tươi sau sáu điểm W18 đến W23. Mỗi ca
 * nạp đệm bằng một lần {@code GET /restaurants/{id}} thật (khóa {@code restaurant:detail::{id}} có {@code v} 2), thực hiện
 * thao tác qua API chủ quán, rồi đọc lại: thấy dữ liệu mới NGAY. Thao tác bị từ chối ({@code 400}, {@code 409}) hoặc không
 * đổi gì để nguyên khóa và số thế hệ, và lần đọc kế tiếp trúng đệm với 0 câu SQL.
 */
class RestaurantMediaFreshnessTest extends PublicWriteTestBase {

    private long id;
    private String detailKey;
    private String generationKey;

    @BeforeEach
    void approvedRestaurant() {
        id = fixtures().restaurant(OWNER).name("Quán đệm").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create().restaurant().getId();
        detailKey = "restaurant:detail::" + id;
        generationKey = "restaurant:gen::" + id;
    }

    private long version() {
        return versionSeenBy(owner());
    }

    private Response setImage(String slot, long version, byte[] image, String contentType) {
        return putMultipart(ME + "/" + slot, owner(), new Multipart().field("version", Long.toString(version))
                .file("image", "anh", contentType, image));
    }

    private Response clearImage(String slot, long version) {
        return delete(ME + "/" + slot + "?version=" + version, owner());
    }

    private Response describe(long version, String description) {
        return putJson(ME + "/description", owner(), json(Map.of("version", version, "description", description)));
    }

    private JsonNode detail() {
        Response response = get("/restaurants/" + id, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private long generation() {
        String value = RedisTestSupport.get(generationKey);
        return value.isEmpty() ? 0 : Long.parseLong(value);
    }

    /** Nạp đệm bằng một lần đọc thật; khóa phải có bản {@code v} 2. */
    private JsonNode primeByRead() {
        JsonNode body = detail();
        assertThat(RedisTestSupport.get(detailKey)).as("đệm đã nạp").startsWith("{\"v\":2,");
        return body;
    }

    private String logoEtag() {
        return get("/restaurants/" + id + "/logo", Identity.anonymous()).header("ETag");
    }

    /** Thao tác thành công: khóa chi tiết mất, số thế hệ tăng 1, lần đọc kế tiếp thấy {@code expected} ngay. */
    private JsonNode writeAndReadFresh(String name, LongFunction<Response> operation) {
        primeByRead();
        long before = generation();

        Response response = operation.apply(version());

        assertThat(response.status()).as("%s %s", name, response.text()).isEqualTo(200);
        assertThat(RedisTestSupport.keys(detailKey)).as("%s: khóa chi tiết bị xóa", name).isEmpty();
        assertThat(generation()).as("%s: số thế hệ", name).isEqualTo(before + 1);
        JsonNode fresh = detail();
        assertThat(RedisTestSupport.get(detailKey)).as("%s: đệm nạp lại bản mới", name).startsWith("{\"v\":2,");
        return fresh;
    }

    // ===== W18, W19: logo =====

    @Test
    void w18SetAndReplaceTheLogoAreSeenImmediately() {
        assertThat(primeByRead().get("hasLogo").asBoolean()).isFalse();

        JsonNode set = writeAndReadFresh("W18 đặt logo",
                version -> setImage("logo", version, TestFiles.jpeg(), "image/jpeg"));
        assertThat(set.get("hasLogo").asBoolean()).isTrue();
        String first = logoEtag();

        JsonNode replaced = writeAndReadFresh("W18 thay logo",
                version -> setImage("logo", version, TestFiles.png(), "image/png"));
        assertThat(replaced.get("hasLogo").asBoolean()).isTrue();
        assertThat(logoEtag()).as("ảnh mới được phục vụ ngay").isNotEqualTo(first);
    }

    @Test
    void w19ClearTheLogoIsSeenImmediately() {
        assertThat(setImage("logo", version(), TestFiles.jpeg(), "image/jpeg").status()).isEqualTo(200);

        JsonNode cleared = writeAndReadFresh("W19 xóa logo", version -> clearImage("logo", version));

        assertThat(cleared.get("hasLogo").asBoolean()).isFalse();
        assertThat(get("/restaurants/" + id + "/logo", Identity.anonymous()).status()).isEqualTo(404);
    }

    // ===== W20, W21: ảnh bìa =====

    @Test
    void w20SetAndReplaceTheCoverAreSeenImmediately() {
        assertThat(primeByRead().get("hasCover").asBoolean()).isFalse();

        JsonNode set = writeAndReadFresh("W20 đặt ảnh bìa",
                version -> setImage("cover", version, TestFiles.jpeg(), "image/jpeg"));
        assertThat(set.get("hasCover").asBoolean()).isTrue();
        String first = get("/restaurants/" + id + "/cover", Identity.anonymous()).header("ETag");

        JsonNode replaced = writeAndReadFresh("W20 thay ảnh bìa",
                version -> setImage("cover", version, TestFiles.png(), "image/png"));
        assertThat(replaced.get("hasCover").asBoolean()).isTrue();
        assertThat(get("/restaurants/" + id + "/cover", Identity.anonymous()).header("ETag")).isNotEqualTo(first);
    }

    @Test
    void w21ClearTheCoverIsSeenImmediately() {
        assertThat(setImage("cover", version(), TestFiles.jpeg(), "image/jpeg").status()).isEqualTo(200);

        JsonNode cleared = writeAndReadFresh("W21 xóa ảnh bìa", version -> clearImage("cover", version));

        assertThat(cleared.get("hasCover").asBoolean()).isFalse();
    }

    // ===== W22, W23: mô tả =====

    @Test
    void w22SetAndEditTheDescriptionAreSeenImmediately() {
        assertThat(primeByRead().get("description").isNull()).isTrue();

        JsonNode set = writeAndReadFresh("W22 đặt mô tả", version -> describe(version, "Mô tả đầu tiên"));
        assertThat(set.get("description").asString()).isEqualTo("Mô tả đầu tiên");

        JsonNode edited = writeAndReadFresh("W22 sửa mô tả", version -> describe(version, "Mô tả đã sửa"));
        assertThat(edited.get("description").asString()).isEqualTo("Mô tả đã sửa");
    }

    @Test
    void w23ClearTheDescriptionIsSeenImmediately() {
        assertThat(describe(version(), "Mô tả sẽ xóa").status()).isEqualTo(200);

        JsonNode cleared = writeAndReadFresh("W23 xóa mô tả", version -> describe(version, ""));

        assertThat(cleared.get("description").isNull()).isTrue();
    }

    // ===== thao tác bị từ chối hoặc không đổi gì =====

    @Test
    void aRejectedOrNoOpWriteKeepsTheCacheAndTheNextReadHitsItWithoutSql() {
        assertThat(describe(version(), "Mô tả đang có").status()).isEqualTo(200);
        JsonNode cached = primeByRead();
        String cachedValue = RedisTestSupport.get(detailKey);
        long before = generation();
        long current = version();
        long stale = current + 5;

        List<Response> rejectedOrNoOp = List.of(
                setImage("logo", stale, TestFiles.jpeg(), "image/jpeg"),
                clearImage("cover", stale),
                describe(stale, "Mô tả khác"),
                setImage("logo", current, TestFiles.pdf(), "application/pdf"),
                describe(current, "a\tb"),
                describe(current, "x".repeat(501)),
                clearImage("logo", current),
                clearImage("cover", current),
                describe(current, "  Mô tả đang có  "));
        List<Integer> expected = List.of(409, 409, 409, 400, 400, 400, 200, 200, 200);
        for (int i = 0; i < rejectedOrNoOp.size(); i++) {
            Response response = rejectedOrNoOp.get(i);
            assertThat(response.status()).as("ca %d: %s", i, response.text()).isEqualTo(expected.get(i));
        }

        assertThat(version()).as("không ghi gì").isEqualTo(current);
        assertThat(generation()).as("số thế hệ không đổi").isEqualTo(before);
        assertThat(RedisTestSupport.get(detailKey)).as("khóa còn nguyên").isEqualTo(cachedValue);
        List<String> sql = SqlStatements.during(() -> assertThat(detail()).isEqualTo(cached));
        assertThat(sql).as("lần đọc trúng đệm không chạy SQL").isEmpty();
    }

    @Test
    void aCacheHitAfterAFreshWriteRunsNoSql() {
        primeByRead();
        writeAndReadFresh("W22", version -> describe(version, "Mô tả mới"));

        List<String> sql = SqlStatements.during(() -> assertThat(detail().get("description").asString())
                .isEqualTo("Mô tả mới"));

        assertThat(sql).isEmpty();
    }
}
