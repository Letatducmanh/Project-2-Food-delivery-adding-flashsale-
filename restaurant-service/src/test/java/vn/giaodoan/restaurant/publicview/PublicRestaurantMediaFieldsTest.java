package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.PublicResponseAssertions;
import vn.giaodoan.restaurant.support.SqlStatements;

/**
 * Các trường thêm vào phản hồi công khai của 006 (tính năng 007, D71; contracts/public-api-delta.md): danh sách quán (P1)
 * thêm {@code hasLogo} Ở CUỐI; chi tiết quán (P3) thêm {@code hasLogo}, {@code hasCover}, {@code description} Ở CUỐI; tìm
 * món (P2) và thực đơn (P4) không đổi. Số câu SQL cố định của 006 không tăng: P1 3 (4 khi có {@code q}), P2 3, P3 1, P4 2.
 */
class PublicRestaurantMediaFieldsTest extends MenuIntegrationTest {

    private static final String LOGO_KEY = "11111111-1111-1111-1111-111111111111.jpg";
    private static final String COVER_KEY = "22222222-2222-2222-2222-222222222222.png";
    private static final String DESCRIPTION = "Quán phở gia truyền.\n\nMở cửa từ sáng, \"ngon\" & <đậm đà>.";

    private long nextOwner = 100;

    private long restaurant(String name, String logo, String cover, String description) {
        return fixtures().restaurant(nextOwner++).name(name).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).deliveryFee(15_000).cuisines(2).logoKey(logo).coverKey(cover)
                .description(description).create().restaurant().getId();
    }

    private long dish(long restaurantId, String name, long price) {
        return dishes().dish(restaurantId).name(name).price(price).status(DishStatus.APPROVED).create().getId();
    }

    private JsonNode ok(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(path + " " + response.text()).isEqualTo(200);
        return response.json();
    }

    private static List<String> order(JsonNode object) {
        return new ArrayList<>(object.propertyNames());
    }

    private static boolean flagOf(JsonNode page, long id, String field) {
        for (JsonNode item : page.get("content")) {
            if (item.get("id").asLong() == id) {
                return item.get(field).asBoolean();
            }
        }
        throw new AssertionError("Không thấy quán " + id + " trong " + page);
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    // ===== P1: danh sách quán =====

    @Test
    void theListItemEndsWithHasLogoAndTheSixOldFieldsKeepTheirOrder() {
        restaurant("Phở một", LOGO_KEY, null, null);

        JsonNode item = ok("/restaurants").get("content").get(0);

        assertThat(order(item)).isEqualTo(List.of("id", "name", "cuisines", "ratingAvg", "ratingCount", "deliveryFee",
                "operatingStatus", "hasLogo"));
        assertThat(item.has("hasCover")).isFalse();
        assertThat(item.has("description")).isFalse();
    }

    @Test
    void hasLogoIsTrueOnlyForARestaurantThatHasALogoAndNeverLeaksTheKey() {
        long withLogo = restaurant("Quán có logo", LOGO_KEY, COVER_KEY, DESCRIPTION);
        long coverOnly = restaurant("Quán chỉ có bìa", null, COVER_KEY, DESCRIPTION);
        long none = restaurant("Quán trơn", null, null, null);

        Response response = get("/restaurants", Identity.anonymous());
        JsonNode page = response.json();

        assertThat(flagOf(page, withLogo, "hasLogo")).isTrue();
        assertThat(flagOf(page, coverOnly, "hasLogo")).isFalse();
        assertThat(flagOf(page, none, "hasLogo")).isFalse();
        assertThat(response.text()).doesNotContain(LOGO_KEY, COVER_KEY, "logoKey", "coverKey", "logo_url", "hasCover",
                "Quán phở gia truyền");
        PublicResponseAssertions.assertNoInternalFields(page);
    }

    @Test
    void hasLogoIsCorrectUnderSearchCuisineAndPriceFilters() {
        long withLogo = restaurant("Phở có logo", LOGO_KEY, null, null);
        long without = restaurant("Phở không logo", null, null, null);
        dish(withLogo, "Phở bò", 30_000);
        dish(without, "Phở gà", 30_000);

        JsonNode byName = ok("/restaurants?q=pho");
        JsonNode byCuisine = ok("/restaurants?cuisine=bun-pho-mien");
        JsonNode byPrice = ok("/restaurants?minPrice=20000&maxPrice=40000");
        JsonNode byAll = ok("/restaurants?q=pho&cuisine=bun-pho-mien&minPrice=20000&maxPrice=40000");

        for (JsonNode page : List.of(byName, byCuisine, byPrice, byAll)) {
            assertThat(ids(page)).containsExactlyInAnyOrder(withLogo, without);
            assertThat(flagOf(page, withLogo, "hasLogo")).isTrue();
            assertThat(flagOf(page, without, "hasLogo")).isFalse();
        }
    }

    @Test
    void theFlagDoesNotChangeOrderingPaginationOrTotals() {
        long first = restaurant("Quán một", LOGO_KEY, null, null);
        long second = restaurant("Quán hai", null, null, null);
        long third = restaurant("Quán ba", LOGO_KEY, COVER_KEY, DESCRIPTION);

        JsonNode all = ok("/restaurants");
        List<Long> orderBefore = ids(all);
        jdbc.update("UPDATE restaurants SET logo_url = NULL WHERE id IN (?, ?)", first, third);
        JsonNode stripped = ok("/restaurants");

        assertThat(ids(stripped)).as("thứ tự không phụ thuộc logo").isEqualTo(orderBefore);
        assertThat(stripped.get("totalElements").asLong()).isEqualTo(all.get("totalElements").asLong()).isEqualTo(3);
        assertThat(ids(ok("/restaurants?size=2&page=0"))).hasSize(2);
        assertThat(ids(ok("/restaurants?size=2&page=1"))).hasSize(1);
        assertThat(ok("/restaurants?size=2&page=1").get("totalPages").asInt()).isEqualTo(2);
        assertThat(List.of(first, second, third)).containsExactlyInAnyOrderElementsOf(orderBefore);
    }

    // ===== P3: chi tiết quán =====

    @Test
    void theDetailEndsWithHasLogoHasCoverDescriptionAndTheTenOldFieldsKeepTheirOrder() {
        long id = restaurant("Phở một", LOGO_KEY, COVER_KEY, DESCRIPTION);

        Response response = get("/restaurants/" + id, Identity.anonymous());

        assertThat(response.status()).isEqualTo(200);
        assertThat(order(response.json())).isEqualTo(List.of("id", "name", "street", "ward", "province", "cuisines",
                "ratingAvg", "ratingCount", "deliveryFee", "operatingStatus", "hasLogo", "hasCover", "description"));
        assertThat(response.json().get("hasLogo").asBoolean()).isTrue();
        assertThat(response.json().get("hasCover").asBoolean()).isTrue();
        assertThat(response.json().get("description").asString()).isEqualTo(DESCRIPTION);
        assertThat(response.text()).doesNotContain(LOGO_KEY, COVER_KEY, "logoKey", "coverKey", "logo_url",
                "cover_image_url", "phone", "ownerId");
        PublicResponseAssertions.assertNoInternalFields(response.json());
    }

    @Test
    void anAbsentDescriptionIsAnExplicitNullAndTheFlagsAreFalse() {
        long id = restaurant("Quán trơn", null, null, null);

        JsonNode detail = ok("/restaurants/" + id);

        assertThat(detail.has("description")).as("trường có mặt dù là null").isTrue();
        assertThat(detail.get("description").isNull()).isTrue();
        assertThat(detail.get("hasLogo").asBoolean()).isFalse();
        assertThat(detail.get("hasCover").asBoolean()).isFalse();
    }

    @Test
    void theDescriptionIsReturnedVerbatimWithoutHtmlEscaping() {
        long id = restaurant("Quán ký tự", null, null, DESCRIPTION);

        Response response = get("/restaurants/" + id, Identity.anonymous());

        assertThat(response.json().get("description").asString()).isEqualTo(DESCRIPTION);
        assertThat(response.text()).contains("<đậm đà>").contains("&").doesNotContain("&lt;").doesNotContain("&amp;");
    }

    @Test
    void theCoverFlagIsIndependentOfTheLogoFlag() {
        long coverOnly = restaurant("Chỉ bìa", null, COVER_KEY, null);
        long logoOnly = restaurant("Chỉ logo", LOGO_KEY, null, null);

        assertThat(ok("/restaurants/" + coverOnly).get("hasLogo").asBoolean()).isFalse();
        assertThat(ok("/restaurants/" + coverOnly).get("hasCover").asBoolean()).isTrue();
        assertThat(ok("/restaurants/" + logoOnly).get("hasLogo").asBoolean()).isTrue();
        assertThat(ok("/restaurants/" + logoOnly).get("hasCover").asBoolean()).isFalse();
    }

    // ===== P2 và P4 không đổi =====

    @Test
    void dishSearchAndMenuAreUnchanged() {
        long id = restaurant("Phở một", LOGO_KEY, COVER_KEY, DESCRIPTION);
        dish(id, "Phở bò", 40_000);

        JsonNode search = ok("/dishes?q=pho");
        JsonNode menu = ok("/restaurants/" + id + "/menu");

        JsonNode dishItem = search.get("content").get(0);
        assertThat(order(dishItem)).isEqualTo(List.of("id", "name", "price", "available", "restaurant"));
        assertThat(order(dishItem.get("restaurant"))).isEqualTo(List.of("id", "name", "operatingStatus", "deliveryFee"));
        assertThat(order(menu)).isEqualTo(List.of("restaurantId", "categories"));
        JsonNode menuDish = menu.get("categories").get(0).get("dishes").get(0);
        assertThat(order(menuDish)).isEqualTo(List.of("id", "name", "description", "price", "available"));
        assertThat(search.toString() + menu).doesNotContain("hasLogo", "hasCover", LOGO_KEY, COVER_KEY,
                "Quán phở gia truyền");
    }

    // ===== số câu SQL cố định =====

    @Test
    void theNumberOfSqlStatementsStaysAtTheFixedCountsOf006() {
        long id = restaurant("Phở một", LOGO_KEY, COVER_KEY, DESCRIPTION);
        dish(id, "Phở bò", 40_000);

        List<String> list = SqlStatements.during(() -> ok("/restaurants"));
        List<String> listWithQuery = SqlStatements.during(() -> ok("/restaurants?q=pho"));
        List<String> dishSearch = SqlStatements.during(() -> ok("/dishes?q=pho"));
        List<String> detail = SqlStatements.during(() -> ok("/restaurants/" + id));
        List<String> menu = SqlStatements.during(() -> ok("/restaurants/" + id + "/menu"));

        assertThat(list).as("P1").hasSize(3);
        assertThat(listWithQuery).as("P1 có q").hasSize(4);
        assertThat(dishSearch).as("P2").hasSize(3);
        assertThat(detail).as("P3").hasSize(1);
        assertThat(menu).as("P4").hasSize(2);
    }
}
