package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.PublicResponseAssertions;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * Tìm quán và món bằng từ khóa (tính năng 006, Story 4 kịch bản 1 đến 5, 7, 8; SC-004;
 * specs/006-khach-xem-quan/contracts/public-api.md mục 1 đến 3): {@code GET /restaurants?q=} và {@code GET /dishes?q=}.
 * Mã loại hình theo {@code V2}: 2 = {@code bun-pho-mien}, 3 = {@code banh-mi-xoi}.
 */
class PublicSearchTest extends MenuIntegrationTest {

    private static final String RESTAURANTS = "/restaurants";
    private static final String DISHES = "/dishes";

    private long nextOwner = 100;

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private long restaurant(String name, OperatingStatus operating, String avg, int count, int... cuisines) {
        long id = fixtures().restaurant(nextOwner++).name(name).approval(ApprovalStatus.APPROVED).operating(operating)
                .cuisines(cuisines).create().restaurant().getId();
        jdbc.update("UPDATE restaurants SET rating_avg = ?, rating_count = ? WHERE id = ?", new BigDecimal(avg), count,
                id);
        return id;
    }

    private long restaurant(String name) {
        return restaurant(name, OperatingStatus.OPEN, "0.00", 0);
    }

    private long dish(long restaurantId, String name) {
        return dishes().dish(restaurantId).name(name).price(50_000).status(DishStatus.APPROVED).create().getId();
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

    private List<String> names(String path) {
        List<String> names = new ArrayList<>();
        ok(path).get("content").forEach(item -> names.add(item.get("name").asString()));
        return names;
    }

    private JsonNode badRequest(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(path + " → " + response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        return response.json();
    }

    private static List<String> errorFieldNames(JsonNode error) {
        List<String> fields = new ArrayList<>();
        error.get("errors").forEach(item -> fields.add(item.get("field").asString()));
        return fields;
    }

    // ===== không dấu, có dấu, hoa, thường, NFD =====

    @Test
    void everySpellingOfTheSameKeywordGivesTheSameSetInBothLists() {
        long shop = restaurant("Bún bò Huế Cô Ba");
        long dish = dish(shop, "Bún bò Huế giò heo");
        restaurant("Cơm tấm Sài Gòn");

        for (String keyword : List.of("bun bo", "BUN BO", "Bun Bo", "bún bò", "BÚN BÒ", "bún bò",
                "  bun   bo  ", "bun bo", "bun\tbo")) {
            assertThat(ids(RESTAURANTS + "?q=" + enc(keyword))).as(keyword).containsExactly(shop);
            assertThat(ids(DISHES + "?q=" + enc(keyword))).as(keyword).containsExactly(dish);
        }
    }

    @Test
    void theLetterDWithStrokeIsFoundByD() {
        long shop = restaurant("Đồng Quê");
        long dish = dish(shop, "Đậu hũ sốt cà");

        assertThat(ids(RESTAURANTS + "?q=dong")).containsExactly(shop);
        assertThat(ids(RESTAURANTS + "?q=" + enc("ĐỒNG"))).containsExactly(shop);
        assertThat(ids(DISHES + "?q=dau%20hu")).containsExactly(dish);
        assertThat(ids(DISHES + "?q=" + enc("đậu hũ"))).containsExactly(dish);
        assertThat(ids(DISHES + "?q=" + enc("ĐẬU"))).containsExactly(dish);
    }

    @Test
    void aDishCarriesTheFieldsOfTheContractAndAnUnavailableDishStillAppears() {
        long shop = restaurant("Quán Phở", OperatingStatus.PAUSED, "0.00", 0);
        jdbc.update("UPDATE restaurants SET delivery_fee = 15000 WHERE id = ?", shop);
        long dish = dishes().dish(shop).name("Phở tái nạm").price(59_000).status(DishStatus.APPROVED).available(false)
                .create().getId();

        JsonNode json = ok(DISHES + "?q=pho");

        assertThat(json.propertyNames()).containsExactlyInAnyOrder("content", "page", "size", "totalElements",
                "totalPages");
        JsonNode item = json.get("content").get(0);
        assertThat(item.propertyNames()).containsExactlyInAnyOrder("id", "name", "price", "available", "restaurant");
        assertThat(item.get("id").asLong()).isEqualTo(dish);
        assertThat(item.get("name").asString()).isEqualTo("Phở tái nạm");
        assertThat(item.get("price").asLong()).isEqualTo(59_000);
        assertThat(item.get("available").asBoolean()).isFalse();
        JsonNode owner = item.get("restaurant");
        assertThat(owner.propertyNames()).containsExactlyInAnyOrder("id", "name", "operatingStatus", "deliveryFee");
        assertThat(owner.get("id").asLong()).isEqualTo(shop);
        assertThat(owner.get("name").asString()).isEqualTo("Quán Phở");
        assertThat(owner.get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(owner.get("deliveryFee").asLong()).isEqualTo(15_000);
        assertThat(json.get("totalElements").asLong()).isEqualTo(1);
        PublicResponseAssertions.assertNoInternalFields(json);
        assertThat(get(DISHES + "?q=pho", Identity.anonymous()).text()).doesNotContain("/image");
    }

    @Test
    void aRestaurantItemInASearchHasTheSameFieldsAsTheList() {
        restaurant("Phở Hà Nội", OperatingStatus.OPEN, "4.50", 3, 2, 5);

        JsonNode item = ok(RESTAURANTS + "?q=pho").get("content").get(0);

        assertThat(item.propertyNames()).containsExactlyInAnyOrder("id", "name", "cuisines", "ratingAvg",
                "ratingCount", "deliveryFee", "operatingStatus", "hasLogo");
        assertThat(item.get("cuisines").size()).isEqualTo(2);
        assertThat(item.get("ratingAvg").decimalValue()).isEqualByComparingTo("4.50");
        PublicResponseAssertions.assertNoInternalFields(ok(RESTAURANTS + "?q=pho"));
    }

    @Test
    void aRestaurantWithoutDishesStillMatchesByItsName() {
        long shop = restaurant("Bánh mì Hội An");

        assertThat(ids(RESTAURANTS + "?q=banh%20mi")).containsExactly(shop);
        assertThat(ids(DISHES + "?q=banh%20mi")).isEmpty();
    }

    @Test
    void theKeywordDoesNotMatchTheOtherSideOfThePair() {
        long shop = restaurant("Quán A");
        dish(shop, "Gỏi cuốn");
        restaurant("Gỏi cuốn Đà Nẵng");

        // Quán chỉ khớp theo tên quán, không theo tên món của quán; món chỉ khớp theo tên món
        assertThat(names(RESTAURANTS + "?q=goi")).containsExactly("Gỏi cuốn Đà Nẵng");
        assertThat(names(DISHES + "?q=goi")).containsExactly("Gỏi cuốn");
        assertThat(names(DISHES + "?q=quan")).isEmpty();
    }

    @Test
    void aMisspelledOrReorderedKeywordDoesNotMatch() {
        long shop = restaurant("Quán Huế");
        dish(shop, "Bún bò Huế");

        assertThat(ids(DISHES + "?q=bun%20hue")).isEmpty();
        assertThat(ids(DISHES + "?q=bun%20bo%20hue")).hasSize(1);
        assertThat(ids(DISHES + "?q=hue%20bo")).isEmpty();
        assertThat(ids(DISHES + "?q=bunn")).isEmpty();
    }

    @Test
    void noMatchIsAnEmptyPageNotAnError() {
        long shop = restaurant("Quán Phở");
        dish(shop, "Phở bò");

        for (String path : List.of(RESTAURANTS, DISHES)) {
            JsonNode json = ok(path + "?q=khongco");
            assertThat(json.get("content").size()).isZero();
            assertThat(json.get("totalElements").asLong()).isZero();
            assertThat(json.get("totalPages").asInt()).isZero();
        }
    }

    // ===== xếp hạng khớp =====

    @Test
    void anExactNameComesBeforeAPrefixWhichComesBeforeAContains() {
        // Tạo theo thứ tự ngược với thứ tự mong đợi để thứ tự theo mã không trùng hợp
        restaurant("Quán bún bò", OperatingStatus.OPEN, "5.00", 100);
        restaurant("Bún bò Huế Cô Ba", OperatingStatus.OPEN, "4.00", 10);
        restaurant("Bún bò", OperatingStatus.PAUSED, "0.00", 0);

        assertThat(names(RESTAURANTS + "?q=bun%20bo")).containsExactly("Bún bò", "Bún bò Huế Cô Ba", "Quán bún bò");
        assertThat(names(RESTAURANTS + "?q=BUN%20BO")).containsExactly("Bún bò", "Bún bò Huế Cô Ba", "Quán bún bò");
    }

    @Test
    void anExactDishNameComesBeforeAPrefixWhichComesBeforeAContains() {
        long shop = restaurant("Quán");
        dish(shop, "Một phần bún bò");
        dish(shop, "Bún bò giò heo");
        dish(shop, "Bún bò");

        assertThat(names(DISHES + "?q=bun%20bo")).containsExactly("Bún bò", "Bún bò giò heo", "Một phần bún bò");
    }

    @Test
    void withinTheSameRankRestaurantsFollowTheDefaultOrder() {
        long pausedBest = restaurant("Phở A", OperatingStatus.PAUSED, "5.00", 100);
        long openLow = restaurant("Phở B", OperatingStatus.OPEN, "3.00", 5);
        long openHigh = restaurant("Phở C", OperatingStatus.OPEN, "4.00", 5);
        long openSameLowMore = restaurant("Phở D", OperatingStatus.OPEN, "3.00", 9);

        assertThat(ids(RESTAURANTS + "?q=pho")).containsExactly(openHigh, openSameLowMore, openLow, pausedBest);
    }

    @Test
    void withinTheSameRankDishesOfAnOpenRestaurantComeFirstThenByDishId() {
        long paused = restaurant("Quán nghỉ", OperatingStatus.PAUSED, "0.00", 0);
        long open = restaurant("Quán mở", OperatingStatus.OPEN, "0.00", 0);
        long first = dish(paused, "Cơm gà một");
        long second = dish(open, "Cơm gà hai");
        long third = dish(open, "Cơm gà ba");
        long fourth = dish(paused, "Cơm gà bốn");

        assertThat(ids(DISHES + "?q=com%20ga")).containsExactly(second, third, first, fourth);
    }

    @Test
    void theRankComesBeforeOpenStatusAndRating() {
        long pausedExact = restaurant("Phở", OperatingStatus.PAUSED, "0.00", 0);
        long openContains = restaurant("Quán phở ngon", OperatingStatus.OPEN, "5.00", 100);
        long pausedDish = dish(pausedExact, "Phở");
        long openDish = dish(openContains, "Phở tái");

        assertThat(ids(RESTAURANTS + "?q=pho")).containsExactly(pausedExact, openContains);
        assertThat(ids(DISHES + "?q=pho")).containsExactly(pausedDish, openDish);
    }

    // ===== hai danh sách phân trang riêng =====

    @Test
    void theTwoListsPageIndependentlyAndEachTotalIsItsOwn() {
        List<Long> shops = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            shops.add(restaurant("Phở số " + i, OperatingStatus.OPEN, "3.00", 5));
        }
        List<Long> dishIds = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            dishIds.add(dish(shops.get(0), "Phở món " + i));
        }

        JsonNode restaurantsPage = ok(RESTAURANTS + "?q=pho&size=2&page=1");
        JsonNode dishesPage = ok(DISHES + "?q=pho&size=2&page=2");

        assertThat(restaurantsPage.get("content").size()).isEqualTo(1);
        assertThat(restaurantsPage.get("totalElements").asLong()).isEqualTo(3);
        assertThat(restaurantsPage.get("totalPages").asInt()).isEqualTo(2);
        assertThat(dishesPage.get("content").size()).isEqualTo(1);
        assertThat(dishesPage.get("totalElements").asLong()).isEqualTo(5);
        assertThat(dishesPage.get("totalPages").asInt()).isEqualTo(3);
        List<Long> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            seen.addAll(ids(DISHES + "?q=" + enc("phở món") + "&size=2&page=" + page));
        }
        assertThat(seen).containsExactlyElementsOf(dishIds);
    }

    // ===== ký tự đặc biệt =====

    @Test
    void percentUnderscoreAndBackslashMatchOnlyTheirOwnText() {
        long shop = restaurant("Quán");
        long percent = dish(shop, "Giảm 50% hôm nay");
        dish(shop, "Giảm 500 hôm nay");
        long underscore = dish(shop, "Món a_b");
        dish(shop, "Món axb");
        long backslash = dish(shop, "Món x\\y");
        dish(shop, "Món xy");
        long quote = dish(shop, "Món O'Brien");

        assertThat(ids(DISHES + "?q=" + enc("50%"))).containsExactly(percent);
        assertThat(ids(DISHES + "?q=" + enc("a_b"))).containsExactly(underscore);
        assertThat(ids(DISHES + "?q=" + enc("x\\y"))).containsExactly(backslash);
        assertThat(ids(DISHES + "?q=" + enc("O'Brien"))).containsExactly(quote);
        assertThat(ids(DISHES + "?q=" + enc("%%"))).isEmpty();
        assertThat(ids(DISHES + "?q=" + enc("__"))).isEmpty();
        assertThat(ids(DISHES + "?q=" + enc("\\\\"))).isEmpty();
        assertThat(ids(RESTAURANTS + "?q=" + enc("%%"))).isEmpty();
    }

    @Test
    void fullWidthPercentDoesNotMatchEverything() {
        long shop = restaurant("Quán Alpha");
        dish(shop, "Món Beta");

        // Database đổi ％ thành %: nếu thoát trước khi chuẩn hóa thì mẫu %%%% khớp tất cả
        assertThat(ids(RESTAURANTS + "?q=" + enc("％％"))).isEmpty();
        assertThat(ids(DISHES + "?q=" + enc("％％"))).isEmpty();
        assertThat(ids(DISHES + "?q=" + enc("＿＿"))).isEmpty();
        assertThat(ids(DISHES + "?q=" + enc("＼＼"))).isEmpty();
    }

    @Test
    void aFullWidthPercentIsLiteralTextLikeAnyOther() {
        long shop = restaurant("Quán");
        long dish = dish(shop, "Giảm 50% hôm nay");

        assertThat(ids(DISHES + "?q=" + enc("50％"))).containsExactly(dish);
    }

    @Test
    void aKeywordThatIsEmptyAfterTheDatabaseNormalisedItGivesAnEmptyPage() {
        long shop = restaurant("Quán Alpha");
        dish(shop, "Món Beta");

        // Hai dấu thanh tổ hợp đứng một mình: database trả chuỗi rỗng, mẫu %% sẽ khớp tất cả
        for (String path : List.of(RESTAURANTS, DISHES)) {
            JsonNode json = ok(path + "?q=" + enc("́́"));
            assertThat(json.get("content").size()).as(path).isZero();
            assertThat(json.get("totalElements").asLong()).as(path).isZero();
            assertThat(json.get("totalPages").asInt()).as(path).isZero();
        }
    }

    // ===== tham số q =====

    @Test
    void anEmptyKeywordOnTheRestaurantListIsLikeNoKeyword() {
        long first = restaurant("Quán một");
        long second = restaurant("Quán hai");
        String all = ok(RESTAURANTS).toString();

        assertThat(ids(RESTAURANTS + "?q=")).containsExactlyInAnyOrder(first, second);
        assertThat(ok(RESTAURANTS + "?q=").toString()).isEqualTo(all);
        assertThat(ok(RESTAURANTS + "?q=%20%20").toString()).isEqualTo(all);
        assertThat(ok(RESTAURANTS + "?q=%C2%A0").toString()).as("chỉ có NBSP").isEqualTo(all);
    }

    @Test
    void theDishListNeedsAKeyword() {
        for (String path : List.of(DISHES, DISHES + "?q=", DISHES + "?q=%20%20", DISHES + "?q=a", DISHES + "?q=%20a%20",
                DISHES + "?q=" + "a".repeat(151), DISHES + "?q=%00%00", DISHES + "?q=%00a%00")) {
            JsonNode error = badRequest(path);
            assertThat(errorFieldNames(error)).as(path).containsExactly("q");
            assertThat(error.get("errors").get(0).get("message").asString()).as(path).isNotBlank();
        }
    }

    @Test
    void theKeywordLengthIsCheckedOnTheRestaurantListToo() {
        assertThat(errorFieldNames(badRequest(RESTAURANTS + "?q=a"))).containsExactly("q");
        assertThat(errorFieldNames(badRequest(RESTAURANTS + "?q=" + "a".repeat(151)))).containsExactly("q");
        assertThat(ok(RESTAURANTS + "?q=ab").get("totalElements").asLong()).isZero();
        assertThat(ok(RESTAURANTS + "?q=" + "a".repeat(150)).get("totalElements").asLong()).isZero();
    }

    @Test
    void aNulCharacterInTheKeywordIsDroppedNotAnError() {
        long shop = restaurant("Quán Phở");
        long dish = dish(shop, "Phở bò");

        Response nul = get(DISHES + "?q=ph%00o", Identity.anonymous());
        System.out.println("PublicSearchTest q=ph%00o → " + nul.status() + " " + nul.text());

        assertThat(nul.status()).isEqualTo(200);
        assertThat(nul.text()).isEqualTo(get(DISHES + "?q=pho", Identity.anonymous()).text());
        assertThat(ids(DISHES + "?q=ph%00o")).containsExactly(dish);
        assertThat(ids(RESTAURANTS + "?q=ph%00o")).containsExactly(shop);
        assertThat(ids(DISHES + "?q=%00pho%00")).containsExactly(dish);
    }

    @Test
    void aKeywordOfOnlyNulCharactersIsLikeNoKeywordOnTheRestaurantList() {
        long first = restaurant("Quán một");
        long second = restaurant("Quán hai");

        Response response = get(RESTAURANTS + "?q=%00%00", Identity.anonymous());
        System.out.println("PublicSearchTest q=%00%00 → " + response.status() + " " + response.text());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.text()).isEqualTo(get(RESTAURANTS, Identity.anonymous()).text());
        assertThat(ids(RESTAURANTS + "?q=%00%00")).containsExactlyInAnyOrder(first, second);
    }

    @Test
    void theKeywordCombinesWithTheCuisineFilterInBothLists() {
        long noodleShop = restaurant("Phở Hà Nội", OperatingStatus.OPEN, "0.00", 0, 2);
        long riceShop = restaurant("Phở Cơm", OperatingStatus.OPEN, "0.00", 0, 3);
        long noodleDish = dish(noodleShop, "Phở bò");
        dish(riceShop, "Phở gà");

        assertThat(ids(RESTAURANTS + "?q=pho&cuisine=bun-pho-mien")).containsExactly(noodleShop);
        assertThat(ids(RESTAURANTS + "?q=pho&cuisine=banh-mi-xoi")).containsExactly(riceShop);
        assertThat(ids(DISHES + "?q=pho&cuisine=bun-pho-mien")).containsExactly(noodleDish);
        assertThat(ids(DISHES + "?q=pho&cuisine=hai-san")).isEmpty();
        assertThat(ids(DISHES + "?q=pho")).hasSize(2);
        assertThat(ok(DISHES + "?q=pho&cuisine=bun-pho-mien").get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void aBadCuisineOnTheDishListIsAFieldErrorAndComesWithAKeywordError() {
        assertThat(errorFieldNames(badRequest(DISHES + "?q=pho&cuisine=khong-co"))).containsExactly("cuisine");
        assertThat(errorFieldNames(badRequest(DISHES + "?q=a&cuisine=khong-co&size=0")))
                .containsExactly("q", "cuisine", "size");
    }

    // ===== phương thức, danh tính, đệm =====

    @Test
    void otherMethodsAreNotAllowedOnTheDishList() {
        for (String method : List.of("POST", "PUT", "DELETE", "PATCH")) {
            Response response = call(method, DISHES + "?q=pho", Identity.anonymous());
            assertThat(response.status()).as(method).isEqualTo(405);
            assertThat(response.json().get("code").asString()).isEqualTo("METHOD_NOT_ALLOWED");
        }
    }

    @Test
    void headIsAllowedOnTheDishList() {
        Response response = call("HEAD", DISHES + "?q=pho", Identity.anonymous());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        assertThat(response.body()).isEmpty();
    }

    @Test
    void searchCreatesNoRedisKey() {
        long shop = restaurant("Quán Phở");
        dish(shop, "Phở bò");

        ok(RESTAURANTS + "?q=pho");
        ok(DISHES + "?q=pho");
        ok(DISHES + "?q=khongco&cuisine=com");

        assertThat(RedisTestSupport.keys("*")).isEmpty();
    }

    @Test
    void anyIdentityHeaderLeavesTheSearchUnchanged() {
        long shop = restaurant("Quán Phở");
        dish(shop, "Phở bò");
        String restaurants = get(RESTAURANTS + "?q=pho", Identity.anonymous()).text();
        String dishes = get(DISHES + "?q=pho", Identity.anonymous()).text();

        for (Identity who : List.of(Identity.customer(5), Identity.merchant(7), Identity.admin(1))) {
            assertThat(get(RESTAURANTS + "?q=pho", who).text()).isEqualTo(restaurants);
            assertThat(get(DISHES + "?q=pho", who).text()).isEqualTo(dishes);
        }
    }

    // ===== không ghi dữ liệu (FR-001) =====

    private Map<String, List<Map<String, Object>>> snapshot() {
        Map<String, List<Map<String, Object>>> dump = TableDump.take(jdbc);
        dump.put("dishes", jdbc.queryForList("SELECT * FROM dishes ORDER BY id"));
        dump.put("menu_categories", jdbc.queryForList("SELECT * FROM menu_categories ORDER BY id"));
        return dump;
    }

    @Test
    void thePublicPathsChangeNoData() {
        long shop = restaurant("Quán Phở", OperatingStatus.OPEN, "4.00", 3, 2);
        dishes().category(shop, "Món chính", 0);
        dish(shop, "Phở bò");
        fixtures().restaurant(nextOwner++).approval(ApprovalStatus.PENDING).create();
        Map<String, List<Map<String, Object>>> before = snapshot();

        for (String path : List.of(RESTAURANTS, RESTAURANTS + "?q=pho", RESTAURANTS + "?cuisine=bun-pho-mien",
                DISHES + "?q=pho", RESTAURANTS + "/" + shop, RESTAURANTS + "/" + shop + "/menu",
                RESTAURANTS + "/" + shop, RESTAURANTS + "/" + shop + "/menu")) {
            assertThat(get(path, Identity.anonymous()).status()).as(path).isEqualTo(200);
        }

        assertThat(snapshot()).isEqualTo(before);
        assertThat(before.get("dishes")).hasSize(1);
    }

    // ===== số câu lệnh SQL =====

    /** Câu lệnh SQL (qua {@code JdbcTemplate} hoặc Hibernate) chạy trong một lượt gọi. */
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
    void theNumberOfSqlStatementsDoesNotGrowWithTheNumberOfResults() {
        long shop = restaurant("Phở một");
        dish(shop, "Phở bò một");
        List<String> restaurantsWithOne = statementsOf(RESTAURANTS + "?q=pho");
        List<String> dishesWithOne = statementsOf(DISHES + "?q=pho");

        for (int i = 0; i < 24; i++) {
            long more = restaurant("Phở thêm " + i);
            dish(more, "Phở bò thêm " + i);
        }
        List<String> restaurantsWithMany = statementsOf(RESTAURANTS + "?q=pho&size=100");
        List<String> dishesWithMany = statementsOf(DISHES + "?q=pho&size=100");

        // Tìm quán: chuẩn hóa từ khóa, đếm, lấy trang, loại hình của cả trang. Tìm món: chuẩn hóa từ khóa, đếm, lấy trang
        System.out.println("PublicSearchTest SQL tìm quán: " + restaurantsWithMany);
        System.out.println("PublicSearchTest SQL tìm món: " + dishesWithMany);
        assertThat(restaurantsWithOne).hasSize(4);
        assertThat(restaurantsWithMany).containsExactlyElementsOf(restaurantsWithOne);
        assertThat(dishesWithOne).hasSize(3);
        assertThat(dishesWithMany).containsExactlyElementsOf(dishesWithOne);
        // Trang rỗng: không hỏi loại hình của quán
        assertThat(statementsOf(RESTAURANTS + "?q=pho&page=9")).hasSize(3);
        assertThat(statementsOf(DISHES + "?q=pho&page=9")).hasSize(3);
        // Từ khóa rỗng sau chuẩn hóa: chỉ một câu hỏi bỏ dấu, không chạy truy vấn nào khác
        assertThat(statementsOf(RESTAURANTS + "?q=" + enc("́́"))).hasSize(1);
        assertThat(statementsOf(DISHES + "?q=" + enc("́́"))).hasSize(1);
        // Không có từ khóa: như Phase 3 (đếm, lấy trang, loại hình)
        assertThat(statementsOf(RESTAURANTS)).hasSize(3);
    }

    @Test
    void everyStatementOfTheSearchIsAReadOnlySelect() {
        long shop = restaurant("Phở một");
        dish(shop, "Phở bò");

        for (String path : List.of(RESTAURANTS + "?q=pho", DISHES + "?q=pho")) {
            assertThat(statementsOf(path)).as(path).allMatch(sql -> sql.contains("[SELECT ")
                    && !sql.toUpperCase().matches("(?s).*\\b(INSERT|UPDATE|DELETE)\\b.*"));
        }
    }
}
