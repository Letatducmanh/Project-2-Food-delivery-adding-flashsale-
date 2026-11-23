package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.AdminIntegrationTest;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US2, đường 9 của contracts/restaurant-api.md: hàng chờ hồ sơ của Admin ({@code GET /admin/restaurants/pending}).
 *
 * <p>Phủ: FR-028 (chỉ hồ sơ chờ duyệt, gửi sớm nhất trước, hồ sơ nộp lại giữ vị trí theo lần gửi đầu, phân trang mặc
 * định 20 tối đa 100), FR-040 (vai trò), FR-041 (lỗi chuẩn); acceptance scenario 1 và 10 của US2. Hồ sơ dựng bằng
 * {@code RestaurantFixtures}; mọi giá trị kỳ vọng lấy từ contracts/restaurant-api.md mục 9 và spec.md.
 */
class AdminQueueTest extends AdminIntegrationTest {

    private static final String PATH = "/admin/restaurants/pending";
    private static final Instant T0 = Instant.parse("2026-11-21T09:00:00Z");

    private static final Set<String> ITEM_FIELDS = Set.of("id", "name", "ownerId", "province", "submittedAt",
            "documentCounts");
    private static final Set<String> PAGE_FIELDS = Set.of("content", "page", "size", "totalElements", "totalPages");

    private JsonNode queue(String query) {
        Response response = get(PATH + query, admin());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        return response.json();
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : page.get("content")) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }

    // ----- chỉ hồ sơ chờ duyệt -----

    @Test
    void onlyPendingRestaurantsAreListed() {
        long pendingA = fixtures().restaurant(1).createdAt(T0).create().restaurant().getId();
        fixtures().restaurant(2).createdAt(T0.plusSeconds(1)).approval(ApprovalStatus.APPROVED).create();
        long pendingB = fixtures().restaurant(3).createdAt(T0.plusSeconds(2)).create().restaurant().getId();
        fixtures().restaurant(4).createdAt(T0.plusSeconds(3)).approval(ApprovalStatus.REJECTED).create();

        JsonNode page = queue("");

        assertThat(ids(page)).containsExactly(pendingA, pendingB);
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void anEmptyQueueIsAnEmptyPage() {
        fixtures().restaurant(2).approval(ApprovalStatus.APPROVED).create();

        JsonNode page = queue("");

        assertThat(propertyNames(page)).isEqualTo(PAGE_FIELDS);
        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("totalElements").asLong()).isZero();
        assertThat(page.get("totalPages").asInt()).isZero();
    }

    // ----- thứ tự -----

    @Test
    void orderedBySubmittedAtAscendingNotByInsertOrder() {
        long newest = fixtures().restaurant(1).createdAt(T0.plusSeconds(300)).create().restaurant().getId();
        long oldest = fixtures().restaurant(2).createdAt(T0).create().restaurant().getId();
        long middle = fixtures().restaurant(3).createdAt(T0.plusSeconds(100)).create().restaurant().getId();

        assertThat(ids(queue(""))).containsExactly(oldest, middle, newest);
    }

    @Test
    void sameSubmittedAtIsOrderedByIdAscending() {
        long first = fixtures().restaurant(1).createdAt(T0).create().restaurant().getId();
        long second = fixtures().restaurant(2).createdAt(T0).create().restaurant().getId();
        long third = fixtures().restaurant(3).createdAt(T0).create().restaurant().getId();

        assertThat(ids(queue(""))).containsExactly(first, second, third);
    }

    @Test
    void aResubmittedRestaurantKeepsItsPlaceByTheFirstSubmission() {
        // hồ sơ nộp lại có created_at là của lần gửi đầu (cũ), nhưng được ghi vào DB sau các hồ sơ mới hơn
        long newer = fixtures().restaurant(1).createdAt(T0.plusSeconds(500)).create().restaurant().getId();
        long resubmitted = fixtures().restaurant(2).createdAt(T0).create().restaurant().getId();

        JsonNode page = queue("");

        assertThat(ids(page)).containsExactly(resubmitted, newer);
        assertThat(page.get("content").get(0).get("submittedAt").asString()).isEqualTo("2026-11-21T09:00:00Z");
    }

    // ----- hình dạng phần tử -----

    @Test
    void eachItemHasExactlyTheDocumentedFields() {
        long id = fixtures().restaurant(42).name("Quán Bún Bò Cô Ba").createdAt(T0).create().restaurant().getId();

        JsonNode item = queue("").get("content").get(0);

        assertThat(propertyNames(item)).isEqualTo(ITEM_FIELDS);
        assertThat(item.get("id").asLong()).isEqualTo(id);
        assertThat(item.get("name").asString()).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(item.get("ownerId").asLong()).isEqualTo(42);
        assertThat(item.get("province").asString()).isEqualTo("TP. Hồ Chí Minh");
        assertThat(item.get("submittedAt").asString()).isEqualTo("2026-11-21T09:00:00Z");
        assertThat(propertyNames(item.get("documentCounts"))).isEqualTo(Set.of("pending", "approved", "rejected"));
    }

    @Test
    void documentCountsCountTheCurrentDocumentsByStatus() {
        long twoPending = fixtures().restaurant(1).createdAt(T0).create().restaurant().getId();
        long oneApproved = fixtures().restaurant(2).createdAt(T0.plusSeconds(1))
                .license(APPROVED).safetyCertificate(PENDING).create().restaurant().getId();
        long oneRejected = fixtures().restaurant(3).createdAt(T0.plusSeconds(2))
                .license(REJECTED).safetyCertificate(PENDING).create().restaurant().getId();
        long bothApproved = fixtures().restaurant(4).createdAt(T0.plusSeconds(3))
                .license(APPROVED).safetyCertificate(APPROVED).create().restaurant().getId();
        long bothRejected = fixtures().restaurant(5).createdAt(T0.plusSeconds(4))
                .license(REJECTED).safetyCertificate(REJECTED).create().restaurant().getId();

        JsonNode page = queue("");

        assertThat(ids(page)).containsExactly(twoPending, oneApproved, oneRejected, bothApproved, bothRejected);
        assertCounts(page.get("content").get(0), 2, 0, 0);
        assertCounts(page.get("content").get(1), 1, 1, 0);
        assertCounts(page.get("content").get(2), 1, 0, 1);
        assertCounts(page.get("content").get(3), 0, 2, 0);
        assertCounts(page.get("content").get(4), 0, 0, 2);
    }

    @Test
    void supersededDocumentsAreNotCounted() {
        fixtures().restaurant(1).createdAt(T0)
                .license(SUPERSEDED, SUPERSEDED, PENDING)
                .safetyCertificate(SUPERSEDED, REJECTED).create();

        JsonNode counts = queue("").get("content").get(0).get("documentCounts");

        assertThat(counts.get("pending").asInt()).isEqualTo(1);
        assertThat(counts.get("approved").asInt()).isZero();
        assertThat(counts.get("rejected").asInt()).isEqualTo(1);
    }

    private static void assertCounts(JsonNode item, int pending, int approved, int rejected) {
        JsonNode counts = item.get("documentCounts");
        assertThat(counts.get("pending").asInt()).as("pending của %s", item.get("id")).isEqualTo(pending);
        assertThat(counts.get("approved").asInt()).as("approved của %s", item.get("id")).isEqualTo(approved);
        assertThat(counts.get("rejected").asInt()).as("rejected của %s", item.get("id")).isEqualTo(rejected);
    }

    @Test
    void anItemNeverCarriesPhoneAddressOrFileDetails() {
        fixtures().restaurant(42).createdAt(T0).create();

        Response response = get(PATH, admin());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("content")).hasSize(1);
        String text = response.text();

        assertThat(text).doesNotContain("0901234567").doesNotContain("Nguyễn Trãi").doesNotContain("file_url")
                .doesNotContain("fileUrl").doesNotContain(documentsDir().toString());
    }

    // ----- phân trang -----

    private void createPendingRestaurants(int count) {
        for (int i = 0; i < count; i++) {
            fixtures().restaurant(1000 + i).createdAt(T0.plusSeconds(i)).create();
        }
    }

    @Test
    void defaultsArePageZeroSizeTwenty() {
        createPendingRestaurants(25);

        JsonNode page = queue("");

        assertThat(propertyNames(page)).isEqualTo(PAGE_FIELDS);
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("content")).hasSize(20);
        assertThat(page.get("totalElements").asLong()).isEqualTo(25);
        assertThat(page.get("totalPages").asInt()).isEqualTo(2);
    }

    @Test
    void theSecondPageHoldsTheRemainderInOrder() {
        createPendingRestaurants(25);
        List<Long> firstPage = ids(queue("?page=0&size=20"));

        JsonNode second = queue("?page=1&size=20");

        assertThat(second.get("page").asInt()).isEqualTo(1);
        assertThat(second.get("content")).hasSize(5);
        List<Long> all = new ArrayList<>(firstPage);
        all.addAll(ids(second));
        assertThat(all).doesNotHaveDuplicates().isSorted();
        assertThat(second.get("content").get(0).get("ownerId").asLong()).isEqualTo(1020);
    }

    @Test
    void aSmallPageSizeSplitsTheQueue() {
        createPendingRestaurants(5);

        JsonNode page = queue("?page=1&size=2");

        assertThat(page.get("size").asInt()).isEqualTo(2);
        assertThat(page.get("content")).hasSize(2);
        assertThat(page.get("totalElements").asLong()).isEqualTo(5);
        assertThat(page.get("totalPages").asInt()).isEqualTo(3);
        assertThat(page.get("content").get(0).get("ownerId").asLong()).isEqualTo(1002);
    }

    @Test
    void aPageBeyondTheEndIsEmptyButKeepsTheTotals() {
        createPendingRestaurants(3);

        JsonNode page = queue("?page=5&size=20");

        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("page").asInt()).isEqualTo(5);
        assertThat(page.get("totalElements").asLong()).isEqualTo(3);
        assertThat(page.get("totalPages").asInt()).isEqualTo(1);
    }

    @Test
    void sizeOneHundredIsTheAcceptedMaximum() {
        createPendingRestaurants(3);

        JsonNode page = queue("?size=100");

        assertThat(page.get("size").asInt()).isEqualTo(100);
        assertThat(page.get("content")).hasSize(3);
    }

    @ParameterizedTest(name = "{0} → 400 VALIDATION_ERROR")
    @ValueSource(strings = { "size=101", "size=0", "size=-5", "page=-1", "size=abc", "page=abc" })
    void outOfRangeOrMalformedPagingIs400(String query) {
        createPendingRestaurants(2);

        Response response = get(PATH + "?" + query, admin());

        assertError(response, 400, "VALIDATION_ERROR", query.substring(0, query.indexOf('=')));
        // traceId là UUID ngẫu nhiên có thể tự chứa "abc": kiểm trên thân đã bỏ traceId
        ObjectNode withoutTraceId = (ObjectNode) response.json();
        withoutTraceId.remove("traceId");
        assertThat(withoutTraceId.toString()).doesNotContain("abc");
    }

    @Test
    void readingTheQueueChangesNothing() {
        fixtures().restaurant(1).createdAt(T0).create();
        var before = TableDump.take(jdbc);

        queue("");

        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    // ----- vai trò -----

    @Test
    void aMerchantIs403() {
        fixtures().restaurant(1).create();

        assertError(get(PATH, Identity.merchant(1)), 403, "FORBIDDEN");
    }

    @Test
    void aCustomerIs403() {
        assertError(get(PATH, Identity.customer(1)), 403, "FORBIDDEN");
    }

    @Test
    void aMissingUserIdIs401() {
        assertError(get(PATH, Identity.anonymous()), 401, "UNAUTHENTICATED");
    }
}
