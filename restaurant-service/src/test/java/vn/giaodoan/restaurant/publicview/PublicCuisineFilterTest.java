package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Lọc {@code GET /restaurants} theo loại hình (tính năng 006, Story 3 kịch bản 1 đến 3 và phần loại hình của Story 1
 * kịch bản 7; specs/006-khach-xem-quan/contracts/public-api.md mục 1). Mã loại hình theo {@code V2}: 2 =
 * {@code bun-pho-mien}, 3 = {@code banh-mi-xoi}, 5 = {@code tra-sua-do-uong}, 10 = {@code mon-chay}, 12 =
 * {@code hai-san}.
 */
class PublicCuisineFilterTest extends RestaurantIntegrationTest {

    private static final String LIST = "/restaurants";

    private long nextOwner = 100;

    private long approved(OperatingStatus operating, String avg, int count, int... cuisines) {
        long id = fixtures().restaurant(nextOwner++).approval(ApprovalStatus.APPROVED).operating(operating)
                .cuisines(cuisines).create().restaurant().getId();
        jdbc.update("UPDATE restaurants SET rating_avg = ?, rating_count = ? WHERE id = ?", new BigDecimal(avg), count,
                id);
        return id;
    }

    private long approved(int... cuisines) {
        return approved(OperatingStatus.OPEN, "0.00", 0, cuisines);
    }

    private JsonNode list(String query) {
        Response response = get(LIST + query, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private JsonNode badRequest(String query) {
        Response response = get(LIST + query, Identity.anonymous());
        assertThat(response.status()).as(query + " → " + response.text()).isEqualTo(400);
        JsonNode json = response.json();
        assertThat(json.get("code").asString()).isEqualTo("VALIDATION_ERROR");
        return json;
    }

    private static List<String> errorFields(JsonNode error) {
        List<String> fields = new ArrayList<>();
        error.get("errors").forEach(item -> fields.add(item.get("field").asString()));
        return fields;
    }

    // ===== khớp loại chính hoặc phụ =====

    @Test
    void aPrimaryOrSecondaryTypeMatchesAndEachRestaurantAppearsOnce() {
        long primaryNoodle = approved(2, 5);
        long secondaryNoodle = approved(5, 2);
        long other = approved(3);
        long drinksOnly = approved(5);

        JsonNode noodles = list("?cuisine=bun-pho-mien");
        JsonNode drinks = list("?cuisine=tra-sua-do-uong");

        assertThat(ids(noodles)).containsExactly(primaryNoodle, secondaryNoodle);
        assertThat(noodles.get("totalElements").asLong()).isEqualTo(2);
        assertThat(noodles.get("totalPages").asInt()).isEqualTo(1);
        // Quán có hai loại vẫn xuất hiện đúng một lần ở bộ lọc của từng loại
        assertThat(ids(drinks)).containsExactlyInAnyOrder(primaryNoodle, secondaryNoodle, drinksOnly);
        assertThat(drinks.get("totalElements").asLong()).isEqualTo(3);
        assertThat(ids(list("?cuisine=banh-mi-xoi"))).containsExactly(other);
    }

    @Test
    void theItemKeepsAllItsTypesNotOnlyTheFilteredOne() {
        approved(2, 5);

        JsonNode item = list("?cuisine=tra-sua-do-uong").get("content").get(0);

        assertThat(item.get("cuisines").size()).isEqualTo(2);
        assertThat(item.get("cuisines").get(0).get("slug").asString()).isEqualTo("bun-pho-mien");
        assertThat(item.get("cuisines").get(1).get("slug").asString()).isEqualTo("tra-sua-do-uong");
    }

    @Test
    void totalElementsAndPagesFollowTheFilter() {
        List<Long> matching = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            matching.add(approved(OperatingStatus.OPEN, "3.00", 5, 2));
            approved(OperatingStatus.OPEN, "3.00", 5, 3);
        }

        List<Long> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JsonNode json = list("?cuisine=bun-pho-mien&size=2&page=" + page);
            assertThat(json.get("totalElements").asLong()).isEqualTo(5);
            assertThat(json.get("totalPages").asInt()).isEqualTo(3);
            seen.addAll(ids(json));
        }

        assertThat(seen).containsExactlyElementsOf(matching);
        assertThat(list("?cuisine=bun-pho-mien&size=2&page=3").get("content").size()).isZero();
        assertThat(list("").get("totalElements").asLong()).isEqualTo(10);
    }

    @Test
    void theOrderIsTheSameAsTheUnfilteredList() {
        long pausedBest = approved(OperatingStatus.PAUSED, "5.00", 100, 2);
        long openLow = approved(OperatingStatus.OPEN, "3.00", 1, 2);
        long openHigh = approved(OperatingStatus.OPEN, "4.50", 1, 5, 2);
        approved(OperatingStatus.OPEN, "5.00", 100, 3);

        assertThat(ids(list("?cuisine=bun-pho-mien"))).containsExactly(openHigh, openLow, pausedBest);
    }

    // ===== rỗng =====

    @Test
    void aTypeWithoutAnyPublicRestaurantGivesAnEmptyPageNotAnError() {
        approved(2);

        JsonNode page = list("?cuisine=hai-san");

        assertThat(page.get("content").size()).isZero();
        assertThat(page.get("totalElements").asLong()).isZero();
        assertThat(page.get("totalPages").asInt()).isZero();
    }

    @Test
    void anEmptyCuisineIsTreatedAsAbsent() {
        long noodle = approved(2);
        long other = approved(3);

        assertThat(ids(list("?cuisine="))).containsExactly(noodle, other);
        assertThat(ids(list("?cuisine=&page=0&size=20"))).containsExactly(noodle, other);
    }

    @Test
    void restaurantsThatAreNotApprovedNeverAppear() {
        long visible = approved(2);
        for (ApprovalStatus status : List.of(ApprovalStatus.PENDING, ApprovalStatus.REJECTED)) {
            fixtures().restaurant(nextOwner++).approval(status).cuisines(2).create();
        }

        JsonNode page = list("?cuisine=bun-pho-mien");

        assertThat(ids(page)).containsExactly(visible);
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void aLongRestaurantNameIsReturnedInFull() {
        String name = "Quán " + "Bún bò Huế ".repeat(13).trim();
        assertThat(name.length()).isBetween(140, 150);
        fixtures().restaurant(nextOwner++).name(name).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).cuisines(2).create();

        JsonNode item = list("?cuisine=bun-pho-mien").get("content").get(0);

        assertThat(item.get("name").asString()).isEqualTo(name);
    }

    @Test
    void filteringCreatesNoRedisKey() {
        approved(2);

        list("?cuisine=bun-pho-mien");
        list("?cuisine=hai-san");

        assertThat(RedisTestSupport.keys("*")).isEmpty();
    }

    // ===== loại hình không dùng được =====

    @ParameterizedTest(name = "cuisine={0} → 400 tại cuisine")
    @ValueSource(strings = {"khong-ton-tai", "COM", "Bun-Pho-Mien", "com%20", "%20com", "b%C3%BAn-ph%E1%BB%9F", "com%27--",
            "com%3Bdrop", "..%2F..", "%25", "a,b", "com,bun-pho-mien", "a"})
    void anUnknownOrMalformedSlugIsAFieldError(String value) {
        approved(2);

        JsonNode error = badRequest("?cuisine=" + value);

        assertThat(errorFields(error)).containsExactly("cuisine");
        assertThat(error.get("errors").get(0).get("message").asString())
                .isEqualTo("Loại hình không tồn tại hoặc đã ngừng dùng");
    }

    @Test
    void aVeryLongSlugIsAFieldErrorToo() {
        assertThat(errorFields(badRequest("?cuisine=" + "a".repeat(500)))).containsExactly("cuisine");
    }

    @Test
    void aCommaIsPartOfOneValueNotASeparator() {
        approved(2);
        approved(3);

        // Cả hai slug đều tồn tại, nhưng "bun-pho-mien,banh-mi-xoi" là một giá trị không tồn tại
        assertThat(errorFields(badRequest("?cuisine=bun-pho-mien,banh-mi-xoi"))).containsExactly("cuisine");
        assertThat(errorFields(badRequest("?cuisine=bun-pho-mien%2Cbanh-mi-xoi"))).containsExactly("cuisine");
    }

    @Test
    void twoValuesAreRejectedEvenWhenBothAreValid() {
        approved(2);
        approved(3);

        JsonNode error = badRequest("?cuisine=bun-pho-mien&cuisine=banh-mi-xoi");
        assertThat(errorFields(error)).containsExactly("cuisine");
        assertThat(error.get("errors").get(0).get("message").asString()).isEqualTo("Chỉ được chọn một loại hình");
        assertThat(errorFields(badRequest("?cuisine=bun-pho-mien&cuisine=bun-pho-mien"))).containsExactly("cuisine");
    }

    @Test
    void aTypeThatIsNoLongerInUseIsRejectedAndComesBackWhenReactivated() {
        approved(10);
        assertThat(list("?cuisine=mon-chay").get("totalElements").asLong()).isEqualTo(1);

        jdbc.update("UPDATE cuisine_types SET is_active = FALSE WHERE slug = 'mon-chay'");
        try {
            assertThat(errorFields(badRequest("?cuisine=mon-chay"))).containsExactly("cuisine");
            // Quán vẫn công khai và vẫn lọc được theo loại khác
            assertThat(list("").get("totalElements").asLong()).isEqualTo(1);
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE slug = 'mon-chay'");
        }

        assertThat(list("?cuisine=mon-chay").get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void aBadCuisineAndABadSizeAreReportedInOneResponse() {
        JsonNode error = badRequest("?cuisine=khong-ton-tai&size=101");

        assertThat(errorFields(error)).containsExactly("cuisine", "size");
        assertThat(error.get("errors").get(1).get("message").asString()).isEqualTo("Kích thước trang phải từ 1 đến 100");
    }

    @Test
    void aBadCuisineAndBadPagingAreReportedInOneResponse() {
        JsonNode error = badRequest("?cuisine=khong-ton-tai&page=-1&size=0");

        assertThat(errorFields(error)).containsExactly("cuisine", "page", "size");
    }

    @Test
    void aNulCharacterIsAFieldErrorAtCuisine() {
        approved(2);

        Response response = get(LIST + "?cuisine=%00", Identity.anonymous());
        System.out.println("PublicCuisineFilterTest cuisine=%00 → " + response.status() + " " + response.text());

        assertThat(response.status()).isEqualTo(400);
        JsonNode json = response.json();
        assertThat(json.get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(errorFields(json)).containsExactly("cuisine");
        assertThat(errorFields(badRequest("?cuisine=com%00"))).containsExactly("cuisine");
        assertThat(errorFields(badRequest("?cuisine=%00com"))).containsExactly("cuisine");
    }
}
