package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.PublicResponseAssertions;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * {@code GET /restaurants} (tính năng 006, Story 1; specs/006-khach-xem-quan/contracts/public-api.md mục 1, 2, 6).
 */
class PublicRestaurantListTest extends RestaurantIntegrationTest {

    private static final String LIST = "/restaurants";

    private long nextOwner = 100;

    private long approved(OperatingStatus operating, String avg, int count) {
        long id = fixtures().restaurant(nextOwner++).approval(ApprovalStatus.APPROVED).operating(operating).create()
                .restaurant().getId();
        jdbc.update("UPDATE restaurants SET rating_avg = ?, rating_count = ? WHERE id = ?", new BigDecimal(avg), count,
                id);
        return id;
    }

    private JsonNode list(String query) {
        Response response = get(LIST + query, Identity.anonymous());
        assertThat(response.status()).isEqualTo(200);
        return response.json();
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private static Set<String> fields(JsonNode object) {
        return object.properties().stream().map(java.util.Map.Entry::getKey).collect(Collectors.toSet());
    }

    // ===== hình dạng =====

    @Test
    void anItemHasExactlyTheContractFields() {
        long id = fixtures().restaurant(1).name("Phở Bát Đá Ông Tư").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).deliveryFee(15_000).cuisines(5, 2).create().restaurant().getId();

        JsonNode page = list("");

        assertThat(fields(page)).containsExactlyInAnyOrder("content", "page", "size", "totalElements", "totalPages");
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        assertThat(page.get("totalPages").asInt()).isEqualTo(1);
        JsonNode item = page.get("content").get(0);
        assertThat(fields(item)).containsExactlyInAnyOrder("id", "name", "cuisines", "ratingAvg", "ratingCount",
                "deliveryFee", "operatingStatus", "hasLogo");
        assertThat(item.get("id").asLong()).isEqualTo(id);
        assertThat(item.get("name").asString()).isEqualTo("Phở Bát Đá Ông Tư");
        assertThat(item.get("deliveryFee").asLong()).isEqualTo(15_000);
        assertThat(item.get("operatingStatus").asString()).isEqualTo("OPEN");
        PublicResponseAssertions.assertNoInternalFields(page);
    }

    @Test
    void cuisinesFollowThePositionOrderOfEachRestaurant() {
        long first = fixtures().restaurant(1).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN)
                .cuisines(5, 2).create().restaurant().getId();
        long second = fixtures().restaurant(2).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN)
                .cuisines(3).create().restaurant().getId();

        JsonNode content = list("").get("content");

        assertThat(ids(list(""))).containsExactly(first, second);
        JsonNode cuisines = content.get(0).get("cuisines");
        assertThat(cuisines.size()).isEqualTo(2);
        assertThat(fields(cuisines.get(0))).containsExactlyInAnyOrder("id", "name", "slug", "icon", "position");
        assertThat(cuisines.get(0).get("id").asInt()).isEqualTo(5);
        assertThat(cuisines.get(0).get("position").asInt()).isEqualTo(1);
        assertThat(cuisines.get(1).get("id").asInt()).isEqualTo(2);
        assertThat(cuisines.get(1).get("position").asInt()).isEqualTo(2);
        assertThat(cuisines.get(0).get("name").asString())
                .isEqualTo(jdbc.queryForObject("SELECT name FROM cuisine_types WHERE id = 5", String.class));
        assertThat(cuisines.get(0).get("slug").asString())
                .isEqualTo(jdbc.queryForObject("SELECT slug FROM cuisine_types WHERE id = 5", String.class));
        assertThat(cuisines.get(0).get("icon").asString())
                .isEqualTo(jdbc.queryForObject("SELECT icon FROM cuisine_types WHERE id = 5", String.class));
        assertThat(content.get(1).get("cuisines").size()).isEqualTo(1);
        assertThat(content.get(1).get("cuisines").get(0).get("id").asInt()).isEqualTo(3);
    }

    @Test
    void aRestaurantWithoutRatingsShowsZeroWithTwoDecimals() {
        fixtures().restaurant(1).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN).create();

        assertThat(get(LIST, Identity.anonymous()).text()).contains("\"ratingAvg\":0.00,", "\"ratingCount\":0,");
    }

    @Test
    void anApprovedRestaurantWithoutAnyDishIsListed() {
        long id = approved(OperatingStatus.OPEN, "0.00", 0);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM dishes", Long.class)).isZero();
        assertThat(ids(list(""))).containsExactly(id);
    }

    @Test
    void anEmptyListIsNotAnError() {
        JsonNode page = list("");

        assertThat(page.get("content").size()).isZero();
        assertThat(page.get("totalElements").asLong()).isZero();
        assertThat(page.get("totalPages").asInt()).isZero();
    }

    @Test
    void theForbiddenFieldCheckReallyFails() {
        assertThatThrownBy(() -> PublicResponseAssertions
                .assertNoInternalFields(JSON.readTree("{\"content\":[{\"phone\":\"0901234567\"}]}")))
                .isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> PublicResponseAssertions
                .assertNoInternalFields(JSON.readTree("{\"content\":[{\"description\":\"x\"}]}")))
                .isInstanceOf(AssertionError.class);
        PublicResponseAssertions.assertNoInternalFields(
                JSON.readTree("{\"categories\":[{\"dishes\":[{\"description\":\"x\"}]}]}"));
    }

    // ===== thứ tự và phân trang =====

    @Test
    void openComesFirstThenRatingThenCountThenId() {
        long pausedBest = approved(OperatingStatus.PAUSED, "5.00", 100);
        long openMidFirst = approved(OperatingStatus.OPEN, "4.00", 10);
        long openTop = approved(OperatingStatus.OPEN, "4.50", 1);
        long openMidMore = approved(OperatingStatus.OPEN, "4.00", 20);
        long openMidSecond = approved(OperatingStatus.OPEN, "4.00", 10);
        long pausedNone = approved(OperatingStatus.PAUSED, "0.00", 0);

        assertThat(ids(list("")))
                .containsExactly(openTop, openMidMore, openMidFirst, openMidSecond, pausedBest, pausedNone);
    }

    @Test
    void walkingThroughThePagesShowsEveryRestaurantExactlyOnceInOrder() {
        List<Long> open = new ArrayList<>();
        List<Long> paused = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            paused.add(approved(OperatingStatus.PAUSED, "3.00", 5));
            if (i < 3) {
                open.add(approved(OperatingStatus.OPEN, "3.00", 5));
            }
        }
        List<Long> expected = new ArrayList<>(open);
        expected.addAll(paused);

        List<Long> seen = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JsonNode json = list("?size=3&page=" + page);
            assertThat(json.get("page").asInt()).isEqualTo(page);
            assertThat(json.get("size").asInt()).isEqualTo(3);
            assertThat(json.get("totalElements").asLong()).isEqualTo(7);
            assertThat(json.get("totalPages").asInt()).isEqualTo(3);
            seen.addAll(ids(json));
        }

        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @ParameterizedTest(name = "trang vượt dữ liệu {0} → rỗng")
    @CsvSource({"?page=1, 1, 20", "?page=99&size=100, 99, 100", "?page=2147483647&size=100, 2147483647, 100"})
    void aPageBeyondTheDataIsEmpty(String query, int page, int size) {
        approved(OperatingStatus.OPEN, "0.00", 0);

        JsonNode json = list(query);

        assertThat(json.get("content").size()).isZero();
        assertThat(json.get("page").asInt()).isEqualTo(page);
        assertThat(json.get("size").asInt()).isEqualTo(size);
        assertThat(json.get("totalElements").asLong()).isEqualTo(1);
        assertThat(json.get("totalPages").asInt()).isEqualTo(1);
    }

    @Test
    void theDefaultSizeIsTwentyAndTheMaximumIsOneHundred() {
        for (int i = 0; i < 21; i++) {
            approved(OperatingStatus.OPEN, "0.00", 0);
        }

        assertThat(ids(list(""))).hasSize(20);
        assertThat(ids(list("?page=1"))).hasSize(1);
        assertThat(ids(list("?size=100"))).hasSize(21);
        assertThat(ids(list("?size=1"))).hasSize(1);
    }

    @Test
    void emptyPagingParametersMeanTheDefaults() {
        JsonNode json = list("?page=&size=");

        assertThat(json.get("page").asInt()).isZero();
        assertThat(json.get("size").asInt()).isEqualTo(20);
    }

    @Test
    void anUnknownParameterIsIgnored() {
        long id = approved(OperatingStatus.OPEN, "0.00", 0);

        assertThat(ids(list("?unknown=1&sort=name"))).containsExactly(id);
    }

    // ===== lỗi =====

    @ParameterizedTest(name = "{0} → 400 tại {1}")
    @CsvSource({
            "?page=-1, page, Số trang phải từ 0 trở lên",
            "?size=0, size, Kích thước trang phải từ 1 đến 100",
            "?size=101, size, Kích thước trang phải từ 1 đến 100",
            "?size=-5, size, Kích thước trang phải từ 1 đến 100",
            "?size=abc, size, Giá trị không hợp lệ",
            "?page=abc, page, Giá trị không hợp lệ",
    })
    void aBadPagingParameterIsAFieldError(String query, String field, String message) {
        Response response = get(LIST + query, Identity.anonymous());

        assertThat(response.status()).isEqualTo(400);
        JsonNode json = response.json();
        assertThat(json.get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(json.get("errors").size()).isEqualTo(1);
        assertThat(json.get("errors").get(0).get("field").asString()).isEqualTo(field);
        assertThat(json.get("errors").get(0).get("message").asString()).isEqualTo(message);
    }

    @Test
    void badPageAndSizeAreReportedTogether() {
        Response response = get(LIST + "?page=-1&size=0", Identity.anonymous());

        assertThat(response.status()).isEqualTo(400);
        List<String> errorFields = new ArrayList<>();
        response.json().get("errors").forEach(error -> errorFields.add(error.get("field").asString()));
        assertThat(errorFields).containsExactly("page", "size");
    }

    // ===== người gọi và phương thức =====

    @Test
    void everyCallerSeesTheSameList() {
        approved(OperatingStatus.OPEN, "4.00", 2);
        approved(OperatingStatus.PAUSED, "0.00", 0);
        fixtures().restaurant(7).approval(ApprovalStatus.PENDING).create();

        String anonymous = get(LIST, Identity.anonymous()).text();

        assertThat(get(LIST, Identity.customer(5)).text()).isEqualTo(anonymous);
        // Chủ của quán đang chờ duyệt cũng không thấy quán mình ở danh sách công khai
        assertThat(get(LIST, Identity.merchant(7)).text()).isEqualTo(anonymous);
        assertThat(get(LIST, Identity.admin(1)).text()).isEqualTo(anonymous);
    }

    @Test
    void headIsAllowedLikeGet() {
        approved(OperatingStatus.OPEN, "0.00", 0);

        Response response = call("HEAD", LIST, Identity.anonymous());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        assertThat(response.body()).isEmpty();
    }

    @ParameterizedTest(name = "{0} /restaurants → 405")
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void otherMethodsAreNotAllowed(String method) {
        Response response = call(method, LIST, Identity.anonymous());

        assertThat(response.status()).isEqualTo(405);
        assertThat(response.json().get("code").asString()).isEqualTo("METHOD_NOT_ALLOWED");
    }

    // ===== đệm và số câu lệnh =====

    @Test
    void theListCreatesNoRedisKey() {
        approved(OperatingStatus.OPEN, "0.00", 0);

        list("");
        list("?page=3");

        assertThat(RedisTestSupport.keys("*")).isEmpty();
    }

    @Test
    void theNumberOfSqlStatementsDoesNotGrowWithTheNumberOfRestaurants() {
        approved(OperatingStatus.OPEN, "0.00", 0);
        List<String> withOne = statementsOf("");

        for (int i = 0; i < 24; i++) {
            approved(OperatingStatus.OPEN, "0.00", 0);
        }
        List<String> withTwentyFive = statementsOf("?size=100");

        // Đếm, lấy trang, lấy loại hình của cả trang
        assertThat(withOne).hasSize(3);
        assertThat(withTwentyFive).containsExactlyElementsOf(withOne);
        // Trang rỗng: không hỏi loại hình
        assertThat(statementsOf("?page=5")).hasSize(2);
    }

    /** Câu lệnh SQL (qua {@code JdbcTemplate} hoặc Hibernate) chạy trong một lượt gọi danh sách. */
    private List<String> statementsOf(String query) {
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
            list(query);
            return List.copyOf(appender.list).stream()
                    .filter(event -> event.getLoggerName().equals("org.hibernate.SQL")
                            || event.getFormattedMessage().startsWith("Executing prepared SQL statement"))
                    // Số dấu ? trong IN (...) theo số quán của trang: gộp lại để so câu lệnh
                    .map(event -> event.getFormattedMessage().replaceAll("\\(\\?(, \\?)*\\)", "(?)"))
                    .toList();
        } finally {
            jdbcLogger.detachAppender(appender);
            hibernateLogger.detachAppender(appender);
            jdbcLogger.setLevel(jdbcLevel);
            hibernateLogger.setLevel(hibernateLevel);
        }
    }
}
