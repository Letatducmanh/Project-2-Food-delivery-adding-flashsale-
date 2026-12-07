package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * Story 2 kịch bản 1 đến 5, FR-003, D65, D74 (tính năng 007, contracts/merchant-media-api.md mục 5): {@code PUT
 * /restaurants/me/description} đặt, sửa, xóa mô tả. Chuẩn hóa theo thứ tự D74 ({@code \r\n} thành {@code \n}, từ chối ký
 * tự điều khiển nhóm {@code Cc} khác {@code \n}, cắt khoảng trắng hai đầu, trống là xóa và lưu {@code NULL}, tối đa 500
 * code point). Mô tả sau chuẩn hóa bằng giá trị đang lưu thì không ghi, không tăng {@code version}. {@code description}
 * vắng, {@code null} hay không phải chuỗi là {@code 400} tại {@code description}. Việc đo #3: chuỗi JSON có ký tự thay thế
 * đơn lẻ (lone surrogate).
 */
class RestaurantDescriptionWriteTest extends MerchantIntegrationTest {

    private static final String PATH = ME + "/description";
    private static final String CONTROL_MESSAGE = "Mô tả không được chứa ký tự điều khiển (kể cả tab)";
    private static final String INVALID_CHARACTER_MESSAGE = "Mô tả chứa ký tự không hợp lệ";
    private static final String TOO_LONG_MESSAGE = "Mô tả tối đa 500 ký tự";
    private static final String MISSING_MESSAGE = "Thiếu mô tả; gửi chuỗi rỗng để xóa";
    private static final String VERSION_MESSAGE = "Thiếu số phiên bản hoặc không hợp lệ";
    private static final String EMOJI = "🍜";

    private long restaurant(ApprovalStatus approval) {
        return fixtures().restaurant(OWNER).approval(approval).create().restaurant().getId();
    }

    private long restaurantWithDescription(String description) {
        return fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).description(description).create()
                .restaurant().getId();
    }

    private static String body(long version, String description) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", version);
        body.put("description", description);
        return JSON.writeValueAsString(body);
    }

    private Response putDescription(String description) {
        return putJson(PATH, owner(), body(versionSeenBy(owner()), description));
    }

    private Object column(long id) {
        return restaurantRow(id).get("description");
    }

    private static JsonNode ok(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private String messageAt(Response response, String field) {
        for (JsonNode error : response.json().path("errors")) {
            if (error.get("field").asString().equals(field)) {
                return error.get("message").asString();
            }
        }
        return null;
    }

    private void assertRejectedAt(Response response, String field, String message, Map<String, ?> before) {
        assertError(response, 400, "VALIDATION_ERROR", field);
        assertThat(messageAt(response, field)).isEqualTo(message);
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    // ===== đặt, sửa, xóa =====

    @Test
    void settingADescriptionBumpsTheVersionOnceAndKeepsTheApprovalState() {
        long id = restaurant(ApprovalStatus.APPROVED);
        JsonNode before = myView(owner());
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        JsonNode view = ok(putDescription("Quán phở gia truyền.\nMở cửa từ sáng."));

        assertThat(view.get("description").asString()).isEqualTo("Quán phở gia truyền.\nMở cửa từ sáng.");
        assertThat(view.get("version").asLong()).isEqualTo(before.get("version").asLong() + 1);
        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("reviewedAt")).isEqualTo(before.get("reviewedAt"));
        assertThat(column(id)).isEqualTo("Quán phở gia truyền.\nMở cửa từ sáng.");
        assertThat(queueIds(adminQueue())).doesNotContain(id);
        Map<String, List<Map<String, Object>>> after = TableDump.take(jdbc);
        for (String table : List.of("restaurant_cuisines", "restaurant_documents", "outbox_events")) {
            assertThat(after.get(table)).as(table).isEqualTo(dump.get(table));
        }
        assertThat(myView(owner()).get("description").asString()).isEqualTo("Quán phở gia truyền.\nMở cửa từ sáng.");
    }

    @Test
    void editingReplacesTheOldDescription() {
        long id = restaurantWithDescription("Mô tả cũ");

        JsonNode view = ok(putDescription("Mô tả mới"));

        assertThat(view.get("description").asString()).isEqualTo("Mô tả mới");
        assertThat(column(id)).isEqualTo("Mô tả mới");
    }

    @Test
    void aRejectedRestaurantCanSetItsDescription() {
        long id = restaurant(ApprovalStatus.REJECTED);

        JsonNode view = ok(putDescription("Quán mới"));

        assertThat(view.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(column(id)).isEqualTo("Quán mới");
    }

    @ParameterizedTest(name = "xóa bằng \"{0}\"")
    @ValueSource(strings = { "", "   ", "\n\n", " \r\n " })
    void aBlankDescriptionClearsItAndStoresNull(String blank) {
        long id = restaurantWithDescription("Mô tả sẽ bị xóa");
        long version = versionSeenBy(owner());

        JsonNode view = ok(putDescription(blank));

        assertThat(view.has("description")).isTrue();
        assertThat(view.get("description").isNull()).isTrue();
        assertThat(view.get("version").asLong()).isEqualTo(version + 1);
        assertThat(jdbc.queryForObject("SELECT description IS NULL FROM restaurants WHERE id = ?", Boolean.class, id))
                .as("NULL, không phải chuỗi rỗng").isTrue();
    }

    @ParameterizedTest(name = "gửi lại đúng mô tả đang có: \"{0}\"")
    @ValueSource(strings = { "Mô tả y hệt", "  Mô tả y hệt  ", "Mô tả y hệt\r\n" })
    void sendingTheSameDescriptionChangesNothing(String same) {
        restaurantWithDescription("Mô tả y hệt");
        JsonNode before = myView(owner());
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        JsonNode view = ok(putDescription(same));

        assertThat(view).isEqualTo(before);
        assertThat(TableDump.take(jdbc)).isEqualTo(dump);
    }

    @ParameterizedTest(name = "xóa khi chưa có: \"{0}\"")
    @ValueSource(strings = { "", "  \n " })
    void clearingAnAbsentDescriptionChangesNothing(String blank) {
        restaurant(ApprovalStatus.APPROVED);
        JsonNode before = myView(owner());
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        JsonNode view = ok(putDescription(blank));

        assertThat(view).isEqualTo(before);
        assertThat(TableDump.take(jdbc)).isEqualTo(dump);
    }

    // ===== chuẩn hóa =====

    @Test
    void crlfBecomesLf() {
        long id = restaurant(ApprovalStatus.APPROVED);

        ok(putDescription("a\r\nb"));

        assertThat(column(id)).isEqualTo("a\nb");
    }

    @Test
    void surroundingWhitespaceIsTrimmed() {
        long id = restaurant(ApprovalStatus.APPROVED);

        ok(putDescription(" abc "));

        assertThat(column(id)).isEqualTo("abc");
    }

    @Test
    void fiveHundredCharactersAreAcceptedAndFiveHundredOneAreNot() {
        long id = restaurant(ApprovalStatus.APPROVED);
        ok(putDescription("a".repeat(500)));
        assertThat(column(id)).isEqualTo("a".repeat(500));
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        assertRejectedAt(putDescription("b".repeat(501)), "description", TOO_LONG_MESSAGE, dump);
    }

    @Test
    void fiveHundredEmojiAreAcceptedAndFiveHundredOneAreNot() {
        long id = restaurant(ApprovalStatus.APPROVED);
        ok(putDescription(EMOJI.repeat(500)));
        assertThat(column(id)).isEqualTo(EMOJI.repeat(500));
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        assertRejectedAt(putDescription(EMOJI.repeat(501)), "description", TOO_LONG_MESSAGE, dump);
    }

    @ParameterizedTest(name = "ký tự điều khiển U+{0}")
    @ValueSource(strings = { "0000", "0009", "000D", "0085", "007F", "001B" })
    void controlCharactersAre400AtDescriptionNot500(String hex) {
        long id = restaurantWithDescription("Mô tả cũ");
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);
        String control = new String(Character.toChars(Integer.parseInt(hex, 16)));

        assertRejectedAt(putDescription("trước" + control + "sau"), "description", CONTROL_MESSAGE, dump);
        assertThat(column(id)).isEqualTo("Mô tả cũ");
    }

    @Test
    void htmlLikeTextIsStoredAndReturnedVerbatim() {
        long id = restaurant(ApprovalStatus.APPROVED);
        String text = "<script>alert(1)</script> &amp; < & \"ngon\"";

        Response response = putDescription(text);

        assertThat(ok(response).get("description").asString()).isEqualTo(text);
        assertThat(column(id)).isEqualTo(text);
        assertThat(response.text()).doesNotContain("&lt;").doesNotContain("&amp;amp;");
    }

    // ===== thân sai =====

    @ParameterizedTest(name = "description = {0}")
    @ValueSource(strings = { "VANG", "null", "123", "[]", "{}", "true" })
    void aDescriptionThatIsMissingNullOrNotAStringIs400(String raw) {
        restaurantWithDescription("Mô tả cũ");
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);
        long version = versionSeenBy(owner());
        String json = raw.equals("VANG") ? "{\"version\":" + version + "}"
                : "{\"version\":" + version + ",\"description\":" + raw + "}";

        assertRejectedAt(putJson(PATH, owner(), json), "description", MISSING_MESSAGE, dump);
    }

    @ParameterizedTest(name = "version = {0}")
    @ValueSource(strings = { "VANG", "null", "\"1\"", "1.5", "-1", "[]", "99999999999999999999" })
    void anInvalidVersionIs400AtVersion(String raw) {
        restaurant(ApprovalStatus.APPROVED);
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);
        String json = raw.equals("VANG") ? "{\"description\":\"Mô tả\"}"
                : "{\"version\":" + raw + ",\"description\":\"Mô tả\"}";

        assertRejectedAt(putJson(PATH, owner(), json), "version", VERSION_MESSAGE, dump);
    }

    @Test
    void aBadVersionAndABadDescriptionAreGroupedInOneResponse() {
        restaurant(ApprovalStatus.APPROVED);
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        Response response = putJson(PATH, owner(), "{\"version\":\"x\",\"description\":7}");

        assertError(response, 400, "VALIDATION_ERROR", "version", "description");
        assertThat(TableDump.take(jdbc)).isEqualTo(dump);
    }

    @Test
    void aBadVersionWithAControlCharacterIs400AtVersionOnly() {
        restaurant(ApprovalStatus.APPROVED);

        Response response = putJson(PATH, owner(), "{\"version\":\"x\",\"description\":\"a\\u0000b\"}");

        assertError(response, 400, "VALIDATION_ERROR", "version");
    }

    @Test
    void aMissingBodyIs400AtVersionAndDescription() {
        restaurant(ApprovalStatus.APPROVED);
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        Response response = putWithoutBody(PATH, owner());

        assertError(response, 400, "VALIDATION_ERROR", "version", "description");
        assertThat(TableDump.take(jdbc)).isEqualTo(dump);
    }

    @ParameterizedTest(name = "thân \"{0}\": 400")
    @ValueSource(strings = { "", "{ \"version\": ", "khong phai json", "[1, 2]", "\"chuoi\"" })
    void aBodyThatIsNotAJsonObjectIs400Not415(String raw) {
        restaurant(ApprovalStatus.APPROVED);
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        Response response = putJson(PATH, owner(), raw);

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(TableDump.take(jdbc)).isEqualTo(dump);
    }

    // ===== việc đo #3 =====

    /**
     * Việc đo #3: U+D800 đứng riêng trong chuỗi JSON (ký tự thay thế đơn lẻ, JSON hợp lệ về cú pháp) không được thành
     * {@code 500}. Kết quả đo ghi ở tasks.md T064.
     */
    @Test
    void aLoneSurrogateIsNeverA500() {
        long id = restaurantWithDescription("Mô tả cũ");
        long version = versionSeenBy(owner());

        Response response = putJson(PATH, owner(), "{\"version\":" + version + ",\"description\":\"a\\ud800b\"}");

        assertThat(response.status()).as(response.text()).isNotEqualTo(500);
        assertThat(get(ME, owner()).status()).as("hồ sơ vẫn đọc được").isEqualTo(200);
        System.out.println("ĐO #3: mã " + response.status() + ", thân " + response.text() + ", cột "
                + column(id) + ", GET " + get(ME, owner()).json().get("description"));
    }

    /**
     * Xử lý sau việc đo #3: ký tự thay thế đứng riêng bị từ chối {@code 400} tại {@code description} ("Mô tả chứa ký tự
     * không hợp lệ"); bảng (cột mô tả, {@code version}) không đổi; hai khóa đệm công khai và số thế hệ còn nguyên.
     */
    @Test
    void aLoneSurrogateIs400AtDescriptionAndChangesNothingNotEvenTheCache() {
        long id = restaurantWithDescription("Mô tả cũ");
        long version = versionSeenBy(owner());
        RedisTestSupport.set("restaurant:detail::" + id, "{\"v\":2,\"data\":{}}");
        RedisTestSupport.set("restaurant:menu::" + id, "{\"v\":1,\"data\":{}}");
        String generation = RedisTestSupport.get("restaurant:gen::" + id);
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);

        Response response = putJson(PATH, owner(), "{\"version\":" + version + ",\"description\":\"a\\ud800b\"}");

        assertRejectedAt(response, "description", INVALID_CHARACTER_MESSAGE, dump);
        assertThat(column(id)).isEqualTo("Mô tả cũ");
        assertThat(versionSeenBy(owner())).isEqualTo(version);
        assertThat(RedisTestSupport.get("restaurant:gen::" + id)).isEqualTo(generation);
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).contains("restaurant:detail::" + id,
                "restaurant:menu::" + id);
    }
}
