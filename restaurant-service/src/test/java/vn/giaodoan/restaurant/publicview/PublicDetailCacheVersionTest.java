package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.RedisTestSupport;

/**
 * Phiên bản phong bì {@code v} của đệm chi tiết quán (tính năng 007, FR-015, Story 4 kịch bản 3; research.md D72): bản
 * {@code v = 1} do 006 nạp bị coi là hỏng và thay bằng bản đọc từ database; bản {@code v = 2} thiếu {@code hasLogo} hoặc
 * {@code hasCover} cũng bị thay; thực đơn và danh sách loại hình giữ {@code v = 1} và không bị đụng.
 *
 * <p>Quán dùng ở đây CÓ logo, ảnh bìa và mô tả: nếu bản đệm sai bị nhận nhầm thì phản hồi sẽ lệch sự thật của database.
 */
class PublicDetailCacheVersionTest extends PublicWriteTestBase {

    private static final String LOGO_KEY = "11111111-1111-1111-1111-111111111111.jpg";
    private static final String COVER_KEY = "22222222-2222-2222-2222-222222222222.png";
    private static final String DESCRIPTION = "Quán phở gia truyền.\nMở cửa từ sáng.";

    private long id;
    private String detailKey;
    private String menuKey;

    @BeforeEach
    void anApprovedRestaurantWithMedia() {
        id = fixtures().restaurant(OWNER).name("Phở Bát Đá").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).deliveryFee(15_000).description(DESCRIPTION).logoKey(LOGO_KEY)
                .coverKey(COVER_KEY).create().restaurant().getId();
        detailKey = "restaurant:detail::" + id;
        menuKey = "restaurant:menu::" + id;
    }

    private JsonNode readDetail() {
        Response response = get("/restaurants/" + id, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    /** Bản chi tiết hiện hành bỏ đi các trường được liệt kê (dáng của một bản đệm cũ hoặc hỏng). */
    private String entryWithout(int version, String... removedFields) {
        ObjectNode data = (ObjectNode) readDetail();
        for (String field : removedFields) {
            data.remove(field);
        }
        RedisTestSupport.del(detailKey);
        return "{\"v\":" + version + ",\"data\":" + JSON.writeValueAsString(data) + "}";
    }

    private static void assertFullDetail(JsonNode detail) {
        assertThat(detail.get("hasLogo").asBoolean()).isTrue();
        assertThat(detail.get("hasCover").asBoolean()).isTrue();
        assertThat(detail.get("description").asString()).isEqualTo(DESCRIPTION);
    }

    @Test
    void aVersionOneEntryFromTheOldBuildIsReplacedByAVersionTwoEntryFromTheDatabase() {
        RedisTestSupport.set(detailKey, entryWithout(1, "hasLogo", "hasCover", "description"));

        JsonNode detail = readDetail();

        assertFullDetail(detail);
        assertThat(RedisTestSupport.get(detailKey)).startsWith("{\"v\":2,\"data\":");
        assertThat(RedisTestSupport.get(detailKey)).contains("\"hasLogo\":true", "\"hasCover\":true");
    }

    @Test
    void aVersionTwoEntryMissingHasLogoIsBrokenAndReplaced() {
        String stale = entryWithout(2, "hasLogo");
        RedisTestSupport.set(detailKey, stale);

        JsonNode detail = readDetail();

        // Nếu bộ đọc nhận nhầm, trường thiếu thành false và phản hồi lệch sự thật (quán CÓ logo)
        assertThat(detail.get("hasLogo").asBoolean()).as("hasLogo lấy từ database, không phải mặc định false").isTrue();
        assertFullDetail(detail);
        assertThat(RedisTestSupport.get(detailKey)).isNotEqualTo(stale).contains("\"hasLogo\":true");
    }

    @Test
    void aVersionTwoEntryMissingHasCoverIsBrokenAndReplaced() {
        String stale = entryWithout(2, "hasCover");
        RedisTestSupport.set(detailKey, stale);

        JsonNode detail = readDetail();

        assertThat(detail.get("hasCover").asBoolean()).as("hasCover lấy từ database, không phải mặc định false").isTrue();
        assertFullDetail(detail);
        assertThat(RedisTestSupport.get(detailKey)).isNotEqualTo(stale).contains("\"hasCover\":true");
    }

    @Test
    void aVersionTwoEntryWithAnExplicitNullDescriptionIsAcceptedAsIs() {
        long other = fixtures().restaurant(OWNER + 1).name("Quán không mô tả").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create().restaurant().getId();
        String key = "restaurant:detail::" + other;
        Response first = get("/restaurants/" + other, Identity.anonymous());
        assertThat(first.json().get("description").isNull()).isTrue();
        assertThat(first.json().has("description")).as("trường có mặt dù là null").isTrue();
        String cached = RedisTestSupport.get(key);
        assertThat(cached).startsWith("{\"v\":2,\"data\":").contains("\"description\":null");

        Response second = get("/restaurants/" + other, Identity.anonymous());

        assertThat(second.status()).isEqualTo(200);
        assertThat(second.json().get("description").isNull()).isTrue();
        assertThat(RedisTestSupport.get(key)).isEqualTo(cached);
    }

    @Test
    void theMenuEntryStaysVersionOneAndIsNotReplaced() {
        Response menu = get("/restaurants/" + id + "/menu", Identity.anonymous());
        assertThat(menu.status()).isEqualTo(200);
        String cached = RedisTestSupport.get(menuKey);
        assertThat(cached).startsWith("{\"v\":1,\"data\":");

        Response again = get("/restaurants/" + id + "/menu", Identity.anonymous());

        assertThat(again.text()).isEqualTo(menu.text());
        assertThat(RedisTestSupport.get(menuKey)).isEqualTo(cached);
    }

    @Test
    void theCuisineListStaysVersionOneAndIsAccepted() {
        Response first = get("/cuisine-types", Identity.anonymous());
        assertThat(first.status()).isEqualTo(200);
        String cached = RedisTestSupport.get("cuisine-types::all");
        assertThat(cached).startsWith("{\"v\":1,\"data\":");

        Response second = get("/cuisine-types", Identity.anonymous());

        assertThat(second.text()).isEqualTo(first.text());
        assertThat(RedisTestSupport.get("cuisine-types::all")).isEqualTo(cached);
    }

    @Test
    void aHundredReadsNeverLeaveAVersionOneDetailEntry() {
        RedisTestSupport.set(detailKey, entryWithout(1, "hasLogo", "hasCover", "description"));

        for (int i = 0; i < 100; i++) {
            assertFullDetail(readDetail());
            assertThat(RedisTestSupport.get(detailKey)).startsWith("{\"v\":2,");
        }
        assertThat(RedisTestSupport.keys("restaurant:detail::*")).isEqualTo(List.of(detailKey));
    }
}
