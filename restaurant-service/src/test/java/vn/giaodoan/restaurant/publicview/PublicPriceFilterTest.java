package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.PublicResponseAssertions;
import vn.giaodoan.restaurant.support.RedisTestSupport;

/**
 * Lọc theo khoảng giá món và kết hợp với loại hình, từ khóa (tính năng 006, Story 5 kịch bản 1 đến 6, SC-005;
 * specs/006-khach-xem-quan/contracts/public-api.md mục 1 đến 3). Mã loại hình theo {@code V2}: 2 = {@code bun-pho-mien},
 * 3 = {@code banh-mi-xoi}, 5 = {@code tra-sua-do-uong}. Giá món luôn dương ({@code ck_dishes_price}).
 */
class PublicPriceFilterTest extends MenuIntegrationTest {

    private static final String RESTAURANTS = "/restaurants";
    private static final String DISHES = "/dishes";

    private long nextOwner = 100;

    private long restaurant(String name, OperatingStatus operating, String avg, int count, int... cuisines) {
        long id = fixtures().restaurant(nextOwner++).name(name).approval(ApprovalStatus.APPROVED).operating(operating)
                .cuisines(cuisines).create().restaurant().getId();
        jdbc.update("UPDATE restaurants SET rating_avg = ?, rating_count = ? WHERE id = ?", new BigDecimal(avg), count,
                id);
        return id;
    }

    private long restaurant(String name, int... cuisines) {
        return restaurant(name, OperatingStatus.OPEN, "0.00", 0, cuisines);
    }

    private long dish(long restaurantId, String name, long price) {
        return dishes().dish(restaurantId).name(name).price(price).status(DishStatus.APPROVED).create().getId();
    }

    private JsonNode ok(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(path + " → " + response.text()).isEqualTo(200);
        return response.json();
    }

    private List<Long> ids(String path) {
        List<Long> ids = new ArrayList<>();
        ok(path).get("content").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private JsonNode badRequest(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(path + " → " + response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        return response.json();
    }

    private static List<String> fieldNames(JsonNode error) {
        List<String> fields = new ArrayList<>();
        error.get("errors").forEach(item -> fields.add(item.get("field").asString()));
        return fields;
    }

    // ===== đầu mút bao gồm, một đầu =====

    @Test
    void aPriceEqualToEitherEndOfTheRangeIsInsideIt() {
        long atMin = restaurant("Quán đúng đầu thấp");
        long atMax = restaurant("Quán đúng đầu cao");
        long below = restaurant("Quán dưới khoảng");
        long above = restaurant("Quán trên khoảng");
        long inside = restaurant("Quán trong khoảng");
        dish(atMin, "Món a", 20_000);
        dish(atMax, "Món b", 50_000);
        dish(below, "Món c", 19_999);
        dish(above, "Món d", 50_001);
        dish(inside, "Món e", 35_000);

        assertThat(ids(RESTAURANTS + "?minPrice=20000&maxPrice=50000")).containsExactlyInAnyOrder(atMin, atMax,
                inside);
        assertThat(ids(RESTAURANTS + "?minPrice=20001&maxPrice=49999")).containsExactly(inside);
        assertThat(ids(RESTAURANTS + "?minPrice=20000&maxPrice=20000")).containsExactly(atMin);
        assertThat(ids(RESTAURANTS + "?minPrice=50000&maxPrice=50000")).containsExactly(atMax);
    }

    @Test
    void aPriceEqualToEitherEndIsInsideTheRangeOnTheDishListToo() {
        long shop = restaurant("Quán phở");
        long atMin = dish(shop, "Phở tái", 20_000);
        long atMax = dish(shop, "Phở chín", 50_000);
        dish(shop, "Phở nạm", 19_999);
        dish(shop, "Phở gầu", 50_001);
        long inside = dish(shop, "Phở bò viên", 35_000);

        assertThat(ids(DISHES + "?q=pho&minPrice=20000&maxPrice=50000")).containsExactlyInAnyOrder(atMin, atMax,
                inside);
        assertThat(ids(DISHES + "?q=pho&minPrice=20001&maxPrice=49999")).containsExactly(inside);
        assertThat(ids(DISHES + "?q=pho&minPrice=20000&maxPrice=20000")).containsExactly(atMin);
        assertThat(ok(DISHES + "?q=pho&minPrice=20000&maxPrice=50000").get("totalElements").asLong()).isEqualTo(3);
    }

    @Test
    void anOpenEndedRangeAppliesOnlyTheEndThatWasGiven() {
        long cheap = restaurant("Quán rẻ");
        long middle = restaurant("Quán vừa");
        long dear = restaurant("Quán đắt");
        dish(cheap, "Món rẻ", 10_000);
        dish(middle, "Món vừa", 50_000);
        dish(dear, "Món đắt", 900_000);

        assertThat(ids(RESTAURANTS + "?minPrice=50000")).containsExactlyInAnyOrder(middle, dear);
        assertThat(ids(RESTAURANTS + "?minPrice=50001")).containsExactly(dear);
        assertThat(ids(RESTAURANTS + "?maxPrice=50000")).containsExactlyInAnyOrder(cheap, middle);
        assertThat(ids(RESTAURANTS + "?maxPrice=49999")).containsExactly(cheap);
        assertThat(ids(RESTAURANTS + "?minPrice=0")).containsExactlyInAnyOrder(cheap, middle, dear);
        assertThat(ids(RESTAURANTS + "?minPrice=1&maxPrice=")).containsExactlyInAnyOrder(cheap, middle, dear);
        assertThat(ids(RESTAURANTS + "?minPrice=&maxPrice=50000")).containsExactlyInAnyOrder(cheap, middle);
    }

    @Test
    void anOpenEndedRangeAppliesOnlyTheEndThatWasGivenOnTheDishList() {
        long shop = restaurant("Quán cơm");
        long cheap = dish(shop, "Cơm rẻ", 10_000);
        long middle = dish(shop, "Cơm vừa", 50_000);
        long dear = dish(shop, "Cơm đắt", 900_000);

        assertThat(ids(DISHES + "?q=com&minPrice=50000")).containsExactlyInAnyOrder(middle, dear);
        assertThat(ids(DISHES + "?q=com&maxPrice=50000")).containsExactlyInAnyOrder(cheap, middle);
        assertThat(ids(DISHES + "?q=com&maxPrice=9999")).isEmpty();
        assertThat(ids(DISHES + "?q=com&minPrice=900001")).isEmpty();
        assertThat(ids(DISHES + "?q=com&minPrice=0")).containsExactlyInAnyOrder(cheap, middle, dear);
    }

    // ===== món hết, chỉ món công khai, quán chưa có món =====

    @Test
    void anUnavailableDishCountsLikeAnAvailableOne() {
        long shop = restaurant("Quán hết món");
        long soldOut = dishes().dish(shop).name("Phở hết").price(40_000).status(DishStatus.APPROVED).available(false)
                .create().getId();

        assertThat(ids(RESTAURANTS + "?minPrice=40000&maxPrice=40000")).containsExactly(shop);
        JsonNode dishList = ok(DISHES + "?q=pho&minPrice=40000&maxPrice=40000");
        assertThat(dishList.get("content").get(0).get("id").asLong()).isEqualTo(soldOut);
        assertThat(dishList.get("content").get(0).get("available").asBoolean()).isFalse();
    }

    @Test
    void onlyPublicDishesAreConsidered() {
        long onlyHidden = restaurant("Quán chỉ món ẩn");
        long hasPublic = restaurant("Quán có món công khai");
        for (DishStatus status : List.of(DishStatus.PENDING, DishStatus.REJECTED, DishStatus.REMOVED)) {
            dishes().dish(onlyHidden).name("Món " + status).price(30_000).status(status).create();
        }
        dishes().dish(onlyHidden).name("Món đã xóa").price(30_000).status(DishStatus.APPROVED)
                .deleted(Instant.now()).create();
        dishes().dish(hasPublic).name("Món ẩn trong khoảng").price(30_000).status(DishStatus.PENDING).create();
        long visible = dish(hasPublic, "Món công khai ngoài khoảng", 90_000);
        long visibleInside = dish(hasPublic, "Món công khai trong khoảng", 31_000);

        assertThat(ids(RESTAURANTS + "?minPrice=30000&maxPrice=32000")).containsExactly(hasPublic);
        assertThat(ids(RESTAURANTS + "?minPrice=30000&maxPrice=30000")).isEmpty();
        assertThat(ids(DISHES + "?q=mon&minPrice=1&maxPrice=100000")).containsExactlyInAnyOrder(visible,
                visibleInside);
        assertThat(ids(DISHES + "?q=mon&minPrice=30000&maxPrice=30000")).isEmpty();
    }

    @Test
    void aDishOfARestaurantThatIsNotApprovedNeverCounts() {
        long pending = fixtures().restaurant(nextOwner++).name("Quán chờ").approval(ApprovalStatus.PENDING).create()
                .restaurant().getId();
        long rejected = fixtures().restaurant(nextOwner++).name("Quán bị từ chối")
                .approval(ApprovalStatus.REJECTED).create().restaurant().getId();
        dish(pending, "Món của quán chờ", 30_000);
        dish(rejected, "Món của quán từ chối", 30_000);

        assertThat(ids(RESTAURANTS + "?minPrice=1")).isEmpty();
        assertThat(ids(DISHES + "?q=mon&minPrice=1")).isEmpty();
    }

    @Test
    void anApprovedRestaurantWithoutDishesIsListedButNeverMatchesAPriceFilter() {
        long empty = restaurant("Quán chưa có món");
        long withDish = restaurant("Quán có món");
        dish(withDish, "Món", 20_000);

        assertThat(ids(RESTAURANTS)).containsExactlyInAnyOrder(empty, withDish);
        assertThat(ids(RESTAURANTS + "?minPrice=0")).containsExactly(withDish);
        assertThat(ids(RESTAURANTS + "?maxPrice=999999999999999999")).containsExactly(withDish);
        assertThat(ids(RESTAURANTS + "?minPrice=0&maxPrice=999999999999999999")).containsExactly(withDish);
    }

    // ===== không có từ khóa: chỉ đường quán =====

    @Test
    void withoutAKeywordOnlyTheRestaurantListIsAvailableAndItKeepsTheDefaultOrder() {
        long pausedBest = restaurant("Quán nghỉ", OperatingStatus.PAUSED, "5.00", 100);
        long openLow = restaurant("Quán mở thấp", OperatingStatus.OPEN, "3.00", 5);
        long openHigh = restaurant("Quán mở cao", OperatingStatus.OPEN, "4.50", 1);
        long outside = restaurant("Quán ngoài khoảng", OperatingStatus.OPEN, "5.00", 100);
        for (long id : List.of(pausedBest, openLow, openHigh)) {
            dish(id, "Món " + id, 30_000);
        }
        dish(outside, "Món đắt", 500_000);

        assertThat(ids(RESTAURANTS + "?minPrice=1&maxPrice=100000")).containsExactly(openHigh, openLow, pausedBest);
        // Đường món đòi từ khóa, kể cả khi có lọc giá
        assertThat(fieldNames(badRequest(DISHES + "?minPrice=1&maxPrice=100000"))).containsExactly("q");
    }

    // ===== rỗng, giá trị biên =====

    @Test
    void noResultIsAnEmptyPageWithZeroTotal() {
        long shop = restaurant("Quán phở");
        dish(shop, "Phở bò", 50_000);

        for (String query : List.of("?minPrice=60000", "?maxPrice=40000", "?minPrice=50001&maxPrice=50002",
                "?minPrice=1&maxPrice=49999")) {
            JsonNode json = ok(RESTAURANTS + query);
            assertThat(json.get("content").size()).as(query).isZero();
            assertThat(json.get("totalElements").asLong()).as(query).isZero();
            assertThat(json.get("totalPages").asInt()).as(query).isZero();
        }
        JsonNode dishList = ok(DISHES + "?q=pho&maxPrice=40000");
        assertThat(dishList.get("content").size()).isZero();
        assertThat(dishList.get("totalElements").asLong()).isZero();
        assertThat(dishList.get("totalPages").asInt()).isZero();
    }

    @Test
    void maxPriceZeroIsValidAndMatchesNothingBecausePricesArePositive() {
        long shop = restaurant("Quán phở");
        dish(shop, "Phở bò", 1);

        assertThat(ok(RESTAURANTS + "?maxPrice=0").get("totalElements").asLong()).isZero();
        assertThat(ok(DISHES + "?q=pho&maxPrice=0").get("totalElements").asLong()).isZero();
        assertThat(ids(RESTAURANTS + "?minPrice=1&maxPrice=1")).containsExactly(shop);
        assertThat(ids(RESTAURANTS + "?minPrice=0&maxPrice=0")).isEmpty();
    }

    @Test
    void eighteenDigitsAreValidOnBothEnds() {
        long shop = restaurant("Quán đắt");
        dish(shop, "Món đắt", 50_000);

        assertThat(ids(RESTAURANTS + "?minPrice=999999999999999999")).isEmpty();
        assertThat(ids(RESTAURANTS + "?maxPrice=999999999999999999")).containsExactly(shop);
        assertThat(ids(RESTAURANTS + "?minPrice=000000000000050000&maxPrice=999999999999999999")).containsExactly(shop);
        assertThat(ids(DISHES + "?q=mon&minPrice=999999999999999999")).isEmpty();
        assertThat(ids(DISHES + "?q=mon&maxPrice=999999999999999999")).hasSize(1);
    }

    @Test
    void leadingZerosAreJustDigits() {
        long shop = restaurant("Quán");
        dish(shop, "Món", 7);

        assertThat(ids(RESTAURANTS + "?minPrice=007&maxPrice=0007")).containsExactly(shop);
    }

    // ===== phân trang và tổng =====

    @Test
    void aRestaurantWithManyDishesInTheRangeIsListedAndCountedOnce() {
        long many = restaurant("Quán nhiều món", OperatingStatus.OPEN, "4.00", 10);
        for (int i = 0; i < 6; i++) {
            dish(many, "Món " + i, 30_000 + i);
        }
        long other = restaurant("Quán khác", OperatingStatus.OPEN, "3.00", 10);
        dish(other, "Món khác", 30_000);
        long third = restaurant("Quán thứ ba", OperatingStatus.PAUSED, "5.00", 10);
        dish(third, "Món ba", 30_001);

        JsonNode json = ok(RESTAURANTS + "?minPrice=30000&maxPrice=30005&size=2");
        assertThat(json.get("totalElements").asLong()).isEqualTo(3);
        assertThat(json.get("totalPages").asInt()).isEqualTo(2);
        List<Long> seen = new ArrayList<>(ids(RESTAURANTS + "?minPrice=30000&maxPrice=30005&size=2&page=0"));
        seen.addAll(ids(RESTAURANTS + "?minPrice=30000&maxPrice=30005&size=2&page=1"));
        assertThat(seen).containsExactly(many, other, third);
        assertThat(ids(RESTAURANTS + "?minPrice=30000&maxPrice=30005&size=2&page=2")).isEmpty();
        assertThat(ok(DISHES + "?q=mon&minPrice=30000&maxPrice=30005").get("totalElements").asLong()).isEqualTo(8);
    }

    // ===== tổ hợp loại hình × giá × từ khóa so với tập tính độc lập (SC-005) =====

    private record Shop(long id, String name, boolean approved, Set<Integer> cuisines) {
    }

    private record Item(long id, long shopId, String name, long price, boolean visible) {
    }

    /** Bỏ dấu và chữ thường giống {@code fn_search_text} với các chữ có trong dữ liệu thử. */
    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace('đ', 'd')
                .replace('Đ', 'D').toLowerCase(Locale.ROOT);
    }

    @Test
    void everyCombinationOfCuisinePriceAndKeywordEqualsTheIndependentlyComputedSet() {
        List<Shop> shops = new ArrayList<>();
        List<Item> items = new ArrayList<>();
        String[][] shopNames = {{"Phở Hà Nội", "2"}, {"Cơm tấm Sài Gòn", "3"}, {"Phở cơm văn phòng", "2,3"},
                {"Trà sữa Phở", "5"}, {"Bánh mì Hội An", "3,5"}, {"Quán không món", "2"}, {"Lẩu Thái", "5,2"}};
        for (String[] spec : shopNames) {
            Set<Integer> cuisines = new HashSet<>();
            int[] cuisineIds = java.util.Arrays.stream(spec[1].split(",")).mapToInt(Integer::parseInt).toArray();
            for (int cuisineId : cuisineIds) {
                cuisines.add(cuisineId);
            }
            long id = restaurant(spec[0], cuisineIds);
            shops.add(new Shop(id, spec[0], true, cuisines));
        }
        long pendingId = fixtures().restaurant(nextOwner++).name("Phở chờ duyệt").approval(ApprovalStatus.PENDING)
                .cuisines(2).create().restaurant().getId();
        shops.add(new Shop(pendingId, "Phở chờ duyệt", false, Set.of(2)));

        String[] dishNames = {"Phở bò", "Cơm gà", "Bánh mì pate", "Trà đào", "Phở gà", "Cơm sườn", "Lẩu bò", "Nước cam"};
        long[] prices = {15_000, 25_000, 25_001, 40_000, 55_000, 80_000, 120_000};
        int counter = 0;
        for (Shop shop : shops) {
            if (shop.name().equals("Quán không món")) {
                continue;
            }
            for (int i = 0; i < 5; i++) {
                String name = dishNames[(counter + i) % dishNames.length];
                long price = prices[(counter * 3 + i * 2) % prices.length];
                boolean hidden = (counter + i) % 4 == 3;
                boolean deleted = (counter + i) % 7 == 6;
                boolean soldOut = (counter + i) % 5 == 4;
                var builder = dishes().dish(shop.id()).name(name + " " + counter + i).price(price)
                        .status(hidden ? DishStatus.REJECTED : DishStatus.APPROVED).available(!soldOut);
                if (deleted) {
                    builder.deleted(Instant.now());
                }
                long id = builder.create().getId();
                items.add(new Item(id, shop.id(), name + " " + counter + i, price,
                        !hidden && !deleted && shop.approved()));
            }
            counter++;
        }

        record Case(Integer cuisine, Long min, Long max, String keyword) {
        }
        List<Case> cases = new ArrayList<>();
        for (Integer cuisine : new Integer[] {null, 2, 3, 5}) {
            for (Long[] range : new Long[][] {{null, null}, {25_000L, null}, {null, 25_000L}, {25_000L, 25_000L},
                    {25_001L, 80_000L}, {0L, 15_000L}, {130_000L, null}, {26_000L, 39_999L}}) {
                for (String keyword : new String[] {null, "pho", "com", "Phở bò", "bo", "xyz"}) {
                    cases.add(new Case(cuisine, range[0], range[1], keyword));
                }
            }
        }
        String[] slugs = {null, null, "bun-pho-mien", "banh-mi-xoi", null, "tra-sua-do-uong"};
        int checked = 0;
        for (Case c : cases) {
            StringBuilder query = new StringBuilder("size=100");
            if (c.cuisine() != null) {
                query.append("&cuisine=").append(slugs[c.cuisine()]);
            }
            if (c.min() != null) {
                query.append("&minPrice=").append(c.min());
            }
            if (c.max() != null) {
                query.append("&maxPrice=").append(c.max());
            }
            if (c.keyword() != null) {
                query.append("&q=").append(java.net.URLEncoder.encode(c.keyword(),
                        java.nio.charset.StandardCharsets.UTF_8));
            }
            String key = c.keyword() == null ? null : fold(c.keyword());
            boolean priceFilter = c.min() != null || c.max() != null;

            List<Item> priceMatches = items.stream().filter(Item::visible)
                    .filter(item -> (c.min() == null || item.price() >= c.min())
                            && (c.max() == null || item.price() <= c.max()))
                    .toList();
            Set<Long> expectedShops = shops.stream().filter(Shop::approved)
                    .filter(shop -> c.cuisine() == null || shop.cuisines().contains(c.cuisine()))
                    .filter(shop -> key == null || fold(shop.name()).contains(key))
                    .filter(shop -> !priceFilter || priceMatches.stream().anyMatch(item -> item.shopId() == shop.id()))
                    .map(Shop::id).collect(Collectors.toSet());
            List<Long> actualShops = ids(RESTAURANTS + "?" + query);
            assertThat(actualShops).as("quán: %s", c).hasSize(expectedShops.size())
                    .containsExactlyInAnyOrderElementsOf(expectedShops);
            assertThat(ok(RESTAURANTS + "?" + query).get("totalElements").asLong()).as("tổng quán: %s", c)
                    .isEqualTo(expectedShops.size());

            if (key != null) {
                Set<Long> shopsOfCuisine = shops.stream().filter(shop -> c.cuisine() == null
                        || shop.cuisines().contains(c.cuisine())).map(Shop::id).collect(Collectors.toSet());
                Set<Long> expectedDishes = priceMatches.stream().filter(item -> shopsOfCuisine.contains(item.shopId()))
                        .filter(item -> fold(item.name()).contains(key)).map(Item::id).collect(Collectors.toSet());
                assertThat(ids(DISHES + "?" + query)).as("món: %s", c).hasSize(expectedDishes.size())
                        .containsExactlyInAnyOrderElementsOf(expectedDishes);
                assertThat(ok(DISHES + "?" + query).get("totalElements").asLong()).as("tổng món: %s", c)
                        .isEqualTo(expectedDishes.size());
                for (JsonNode item : ok(DISHES + "?" + query).get("content")) {
                    long price = item.get("price").asLong();
                    assertThat(c.min() == null || price >= c.min()).as("giá món %s: %s", price, c).isTrue();
                    assertThat(c.max() == null || price <= c.max()).as("giá món %s: %s", price, c).isTrue();
                }
            }
            checked++;
        }
        assertThat(checked).isEqualTo(4 * 8 * 6);
        // Tập dữ liệu thử phải đủ phong phú: có tổ hợp có kết quả và tổ hợp rỗng, cả hai đường
        assertThat(ids(RESTAURANTS + "?size=100&minPrice=25000&maxPrice=80000&q=pho")).isNotEmpty();
        assertThat(ids(DISHES + "?size=100&minPrice=25000&maxPrice=80000&q=pho")).isNotEmpty();
        assertThat(ids(DISHES + "?size=100&q=xyz")).isEmpty();
    }

    // ===== lỗi =====

    @ParameterizedTest(name = "minPrice={0} → 400 tại minPrice")
    @ValueSource(strings = {"-1", "-0", "1.5", "1.0", "1,5", "%2B5", "+5", "abc", "1e3", "0x10", "%205", "5%20",
            "%E0%A5%A9", "%D9%A3", "1000000000000000000", "0000000000000000001", "99999999999999999999",
            "%C2%BD", "NaN"})
    void aBadMinPriceIsAFieldError(String value) {
        JsonNode error = badRequest(RESTAURANTS + "?minPrice=" + value);

        assertThat(fieldNames(error)).containsExactly("minPrice");
        assertThat(error.get("errors").get(0).get("message").asString()).isNotBlank();
    }

    @ParameterizedTest(name = "maxPrice={0} → 400 tại maxPrice")
    @ValueSource(strings = {"-1", "1.5", "+5", "abc", "1e3", "%205", "1000000000000000000", "99999999999999999999"})
    void aBadMaxPriceIsAFieldError(String value) {
        JsonNode error = badRequest(RESTAURANTS + "?maxPrice=" + value);

        assertThat(fieldNames(error)).containsExactly("maxPrice");
    }

    @Test
    void theSamePriceErrorsApplyOnTheDishList() {
        assertThat(fieldNames(badRequest(DISHES + "?q=pho&minPrice=-1"))).containsExactly("minPrice");
        assertThat(fieldNames(badRequest(DISHES + "?q=pho&maxPrice=abc"))).containsExactly("maxPrice");
        assertThat(fieldNames(badRequest(DISHES + "?q=pho&minPrice=9&maxPrice=1"))).containsExactly("maxPrice");
    }

    @Test
    void aMaxPriceBelowTheMinPriceIsAnErrorAtMaxPriceNeverSilentlySwapped() {
        long shop = restaurant("Quán");
        dish(shop, "Món", 50_000);

        JsonNode error = badRequest(RESTAURANTS + "?minPrice=60000&maxPrice=40000");

        assertThat(fieldNames(error)).containsExactly("maxPrice");
        assertThat(error.get("errors").get(0).get("message").asString()).isEqualTo("Giá cao nhất không được nhỏ hơn giá thấp nhất");
        // Bằng nhau là hợp lệ
        assertThat(ok(RESTAURANTS + "?minPrice=50000&maxPrice=50000").get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void aBadMinPriceDoesNotAlsoReportTheRangeOrder() {
        // minPrice sai thì không so sánh với maxPrice
        assertThat(fieldNames(badRequest(RESTAURANTS + "?minPrice=abc&maxPrice=1"))).containsExactly("minPrice");
        assertThat(fieldNames(badRequest(RESTAURANTS + "?minPrice=5&maxPrice=abc"))).containsExactly("maxPrice");
    }

    @Test
    void everyBadFieldIsReportedInOneResponseInTheContractOrder() {
        JsonNode error = badRequest(RESTAURANTS
                + "?q=a&cuisine=khong-co&minPrice=-1&maxPrice=abc&page=-1&size=0");

        assertThat(fieldNames(error)).containsExactly("q", "cuisine", "minPrice", "maxPrice", "page", "size");
        assertThat(error.get("errors").size()).isEqualTo(6);
        assertThat(fieldNames(badRequest(DISHES + "?minPrice=-1&maxPrice=abc&cuisine=a&page=-1&size=101")))
                .containsExactly("q", "cuisine", "minPrice", "maxPrice", "page", "size");
        assertThat(fieldNames(badRequest(DISHES + "?q=pho&minPrice=9&maxPrice=1&size=101")))
                .containsExactly("maxPrice", "size");
    }

    @Test
    void aGoodPriceIsNotReportedWhenOtherFieldsAreBad() {
        assertThat(fieldNames(badRequest(RESTAURANTS + "?minPrice=1&maxPrice=2&size=0"))).containsExactly("size");
    }

    @Test
    void anEmptyPriceIsAbsentOnBothEnds() {
        long shop = restaurant("Quán");
        dish(shop, "Món", 50_000);
        String all = ok(RESTAURANTS).toString();

        assertThat(ok(RESTAURANTS + "?minPrice=&maxPrice=").toString()).isEqualTo(all);
        assertThat(ok(RESTAURANTS + "?minPrice=").toString()).isEqualTo(all);
        assertThat(ids(RESTAURANTS + "?minPrice=&maxPrice=")).containsExactly(shop);
    }

    // ===== đệm, danh tính, số câu SQL =====

    @Test
    void thePriceFilterCreatesNoRedisKey() {
        long shop = restaurant("Quán phở");
        dish(shop, "Phở bò", 50_000);

        ok(RESTAURANTS + "?minPrice=1&maxPrice=100000");
        ok(DISHES + "?q=pho&minPrice=1&maxPrice=100000");

        assertThat(RedisTestSupport.keys("*")).isEmpty();
    }

    @Test
    void theFilteredResponsesCarryNoInternalField() {
        long shop = restaurant("Quán phở", 2);
        dish(shop, "Phở bò", 50_000);

        PublicResponseAssertions.assertNoInternalFields(ok(RESTAURANTS + "?minPrice=1&maxPrice=100000"));
        PublicResponseAssertions.assertNoInternalFields(ok(DISHES + "?q=pho&minPrice=1&maxPrice=100000"));
    }

    @Test
    void anyIdentityHeaderLeavesTheFilteredListsUnchanged() {
        long shop = restaurant("Quán phở");
        dish(shop, "Phở bò", 50_000);
        String restaurants = get(RESTAURANTS + "?minPrice=1&maxPrice=100000", Identity.anonymous()).text();
        String dishList = get(DISHES + "?q=pho&minPrice=1&maxPrice=100000", Identity.anonymous()).text();

        for (Identity who : List.of(Identity.customer(5), Identity.merchant(7), Identity.admin(1))) {
            assertThat(get(RESTAURANTS + "?minPrice=1&maxPrice=100000", who).text()).isEqualTo(restaurants);
            assertThat(get(DISHES + "?q=pho&minPrice=1&maxPrice=100000", who).text()).isEqualTo(dishList);
        }
    }

    private List<String> statementsOf(String path) {
        Logger jdbcLogger = (Logger) LoggerFactory.getLogger("org.springframework.jdbc.core.JdbcTemplate");
        Logger hibernateLogger = (Logger) LoggerFactory.getLogger("org.hibernate.SQL");
        Level jdbcLevel = jdbcLogger.getLevel();
        Level hibernateLevel = hibernateLogger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        jdbcLogger.setLevel(Level.DEBUG);
        hibernateLogger.setLevel(Level.DEBUG);
        jdbcLogger.addAppender(appender);
        hibernateLogger.addAppender(appender);
        try {
            ok(path);
            return List.copyOf(appender.list).stream()
                    .filter(event -> event.getLoggerName().equals("org.hibernate.SQL")
                            || event.getFormattedMessage().startsWith("Executing prepared SQL statement"))
                    .map(event -> event.getFormattedMessage().replaceAll("\\(\\?(, \\?)*\\)", "(?)"))
                    .toList();
        } finally {
            jdbcLogger.detachAppender(appender);
            hibernateLogger.detachAppender(appender);
            jdbcLogger.setLevel(jdbcLevel);
            hibernateLogger.setLevel(hibernateLevel);
        }
    }

    @Test
    void theNumberOfSqlStatementsDoesNotGrowWithTheNumberOfDishes() {
        long first = restaurant("Phở một");
        dish(first, "Phở bò một", 50_000);
        String range = "minPrice=1&maxPrice=100000";
        List<String> restaurantsWithOne = statementsOf(RESTAURANTS + "?" + range);
        List<String> restaurantsKeywordWithOne = statementsOf(RESTAURANTS + "?q=pho&" + range);
        List<String> dishesWithOne = statementsOf(DISHES + "?q=pho&" + range);

        for (int i = 0; i < 12; i++) {
            long more = restaurant("Phở thêm " + i, 2);
            for (int j = 0; j < 5; j++) {
                dish(more, "Phở món " + i + " " + j, 10_000 + j);
            }
        }
        List<String> restaurantsWithMany = statementsOf(RESTAURANTS + "?size=100&" + range);
        List<String> restaurantsKeywordWithMany = statementsOf(RESTAURANTS + "?size=100&q=pho&" + range);
        List<String> dishesWithMany = statementsOf(DISHES + "?size=100&q=pho&" + range);

        System.out.println("PublicPriceFilterTest SQL quán: " + restaurantsWithMany);
        System.out.println("PublicPriceFilterTest SQL quán + từ khóa: " + restaurantsKeywordWithMany);
        System.out.println("PublicPriceFilterTest SQL món: " + dishesWithMany);
        // Đếm, lấy trang, loại hình của cả trang; thêm một câu chuẩn hóa khi có từ khóa; món: chuẩn hóa, đếm, lấy trang
        assertThat(restaurantsWithOne).hasSize(3);
        assertThat(restaurantsWithMany).containsExactlyElementsOf(restaurantsWithOne);
        assertThat(restaurantsKeywordWithOne).hasSize(4);
        assertThat(restaurantsKeywordWithMany).containsExactlyElementsOf(restaurantsKeywordWithOne);
        assertThat(dishesWithOne).hasSize(3);
        assertThat(dishesWithMany).containsExactlyElementsOf(dishesWithOne);
        // Không có lọc giá thì câu lệnh không có mệnh đề giá
        assertThat(String.join(" ", statementsOf(RESTAURANTS))).doesNotContain("d.price >=", "d.price <=");
        assertThat(String.join(" ", statementsOf(DISHES + "?q=pho"))).doesNotContain("d.price >=", "d.price <=");
        // Có lọc giá thì luôn gắn cả hai đầu, không dùng ? IS NULL OR
        assertThat(String.join(" ", restaurantsWithMany)).contains("d.price >= ?", "d.price <= ?")
                .doesNotContain("IS NULL OR");
        assertThat(String.join(" ", statementsOf(RESTAURANTS + "?minPrice=5"))).contains("d.price >= ?", "d.price <= ?");
        assertThat(String.join(" ", statementsOf(DISHES + "?q=pho&maxPrice=5"))).contains("d.price >= ?",
                "d.price <= ?");
    }
}
