package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.AdminIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US5, đường 10 của contracts/restaurant-api.md: danh sách quán đã duyệt có giấy tờ mới chờ xem
 * ({@code GET /admin/restaurants/pending-documents}).
 *
 * <p>Phủ: FR-032 (Admin xem được các quán đã duyệt có giấy mới chờ xem, tách khỏi hàng chờ hồ sơ lần đầu; mỗi quán một lần;
 * giấy đã xử lý xong thì quán biến mất), FR-028 (cùng cách phân trang như hàng chờ hồ sơ: {@code page} từ 0 mặc định 0,
 * {@code size} mặc định 20 tối đa 100), FR-016 và FR-040, FR-041 (chỉ {@code ADMIN}; không lộ đường dẫn tệp hay số điện thoại);
 * SC-002 (cùng nguyên tắc hàng chờ cho Admin); data-model.md mục 7 (truy vấn: quán {@code APPROVED} có giấy {@code PENDING},
 * nhóm theo quán, sắp theo {@code min(uploaded_at)} rồi {@code id}).
 *
 * <p>Dữ liệu dựng bằng {@code RestaurantFixtures} và {@code jdbc} (đặt {@code uploaded_at} từng giấy). Kỳ vọng lấy từ spec.md
 * (FR-032), data-model.md mục 7 và contracts/restaurant-api.md mục 10. Đường này do T079 bảo đảm: chuỗi cố định
 * {@code /admin/restaurants/pending-documents} được chọn trước đường biến {@code /admin/restaurants/{id}}. Viết trước mã
 * (test-first): ở lần chạy đầu đường rơi vào {@code /{id}} và trả {@code 400} tại {@code id} nên mọi ca đỏ, trừ ca vai trò
 * (RoleInterceptor chặn {@code 401}/{@code 403} trước nên xanh ngay từ đầu và vẫn xanh sau T079).
 */
class AdminPendingDocumentsTest extends AdminIntegrationTest {

    private static final String PATH = "/admin/restaurants/pending-documents";
    private static final Instant T0 = Instant.parse("2026-11-21T09:00:00Z");
    private static final Set<String> PAGE_FIELDS = Set.of("content", "page", "size", "totalElements", "totalPages");
    private static final Set<String> ITEM_FIELDS = Set.of("id", "name", "ownerId", "oldestPendingAt",
            "pendingDocuments");

    // ----- dựng dữ liệu và gọi đường -----

    /** Quán {@code APPROVED}, giấy phép có một giấy {@code PENDING} mới; thêm giấy ATTP {@code PENDING} khi đưa hai thời điểm. */
    private Created approvedWithPending(long owner, Instant createdAt, Instant... pendingUploadedAt) {
        var builder = fixtures().restaurant(owner).createdAt(createdAt).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).license(APPROVED, PENDING);
        builder = pendingUploadedAt.length == 2 ? builder.safetyCertificate(APPROVED, PENDING)
                : builder.safetyCertificate(APPROVED);
        Created created = builder.create();
        List<Long> pendingIds = created.documents().stream().filter(d -> d.getStatus() == PENDING)
                .map(d -> d.getId()).toList();
        assertThat(pendingIds).hasSize(pendingUploadedAt.length);
        for (int i = 0; i < pendingIds.size(); i++) {
            jdbc.update("UPDATE restaurant_documents SET uploaded_at = ? WHERE id = ?",
                    Timestamp.from(pendingUploadedAt[i]), pendingIds.get(i));
        }
        return created;
    }

    private List<Long> pendingIdsOf(Created created) {
        return created.documents().stream().filter(d -> d.getStatus() == PENDING).map(d -> d.getId()).toList();
    }

    private Response list(String query) {
        return get(PATH + query, admin());
    }

    private JsonNode page(String query) {
        Response response = list(query);
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : page.get("content")) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }

    // ===== chỉ quán APPROVED có giấy PENDING =====

    @Test
    void onlyApprovedRestaurantsWithAPendingDocumentAreListed() {
        long listed = approvedWithPending(1, T0, T0.plusSeconds(100)).restaurant().getId();
        fixtures().restaurant(2).createdAt(T0).approval(ApprovalStatus.APPROVED).create(); // đã duyệt, không giấy chờ
        fixtures().restaurant(3).createdAt(T0).create(); // PENDING lần đầu: giấy PENDING nhưng không thuộc danh sách này
        fixtures().restaurant(4).createdAt(T0).approval(ApprovalStatus.REJECTED).create(); // bị từ chối, giấy PENDING
        fixtures().restaurant(5).createdAt(T0).approval(ApprovalStatus.APPROVED).license(APPROVED, REJECTED)
                .create(); // giấy mới đã bị từ chối, không còn giấy chờ
        fixtures().restaurant(6).createdAt(T0).approval(ApprovalStatus.APPROVED).license(SUPERSEDED, APPROVED)
                .safetyCertificate(APPROVED, SUPERSEDED).create(); // chỉ có giấy đã thay

        JsonNode page = page("");

        assertThat(ids(page)).as("chỉ quán APPROVED có giấy PENDING").containsExactly(listed);
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
    }

    @Test
    void theFirstSubmissionQueueAndThisListAreDisjoint() {
        long approvedWithNewDocument = approvedWithPending(1, T0, T0.plusSeconds(100)).restaurant().getId();
        long firstSubmission = fixtures().restaurant(2).createdAt(T0).create().restaurant().getId();

        assertThat(ids(page(""))).containsExactly(approvedWithNewDocument);
        Response firstQueue = get("/admin/restaurants/pending", admin());
        assertThat(firstQueue.status()).as(firstQueue.text()).isEqualTo(200);
        assertThat(ids(firstQueue.json())).as("hàng chờ hồ sơ lần đầu").containsExactly(firstSubmission);
    }

    // ===== hình dạng phần tử =====

    @Test
    void eachItemHasExactlyTheDocumentedFieldsAndLeaksNoPathOrPhone() {
        Created created = approvedWithPending(42, T0, T0.plusSeconds(100));
        long pendingId = pendingIdsOf(created).get(0);

        Response response = list("");
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode body = response.json();
        assertThat(propertyNames(body)).isEqualTo(PAGE_FIELDS);
        JsonNode item = body.get("content").get(0);

        assertThat(propertyNames(item)).isEqualTo(ITEM_FIELDS);
        assertThat(item.get("id").asLong()).isEqualTo(created.restaurant().getId());
        assertThat(item.get("name").asString()).isEqualTo("Quán thử 42");
        assertThat(item.get("ownerId").asLong()).isEqualTo(42);
        assertThat(item.get("oldestPendingAt").asString()).isEqualTo(T0.plusSeconds(100).toString());
        JsonNode documents = item.get("pendingDocuments");
        assertThat(documents).hasSize(1);
        assertThat(propertyNames(documents.get(0))).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(documents.get(0).get("id").asLong()).isEqualTo(pendingId);
        assertThat(documents.get(0).get("docType").asString()).isEqualTo("BUSINESS_LICENSE");
        assertThat(documents.get(0).get("status").asString()).isEqualTo("PENDING");
        assertThat(documents.get(0).get("fileName").asString()).isEqualTo("gpkd.pdf");
        assertThat(documents.get(0).get("contentType").asString()).isEqualTo("application/pdf");

        List<String> keys = jdbc.queryForList("SELECT file_url FROM restaurant_documents", String.class);
        assertThat(keys).isNotEmpty();
        keys.forEach(key -> assertThat(response.text()).as("không lộ tên tệp lưu").doesNotContain(key));
        assertThat(response.text()).doesNotContain(documentsDir().toString()).doesNotContain("0901234567")
                .doesNotContain("file_url").doesNotContain("phone");
    }

    @Test
    void aRestaurantWithTwoPendingDocumentsAppearsOnceCarryingBothAndTheEarliestUploadTime() {
        Created created = approvedWithPending(1, T0, T0.plusSeconds(500), T0.plusSeconds(100));
        List<Long> pending = pendingIdsOf(created);
        assertThat(pending).hasSize(2);

        JsonNode page = page("");

        assertThat(page.get("content")).as("xuất hiện đúng một lần").hasSize(1);
        assertThat(page.get("totalElements").asLong()).isEqualTo(1);
        JsonNode item = page.get("content").get(0);
        assertThat(item.get("oldestPendingAt").asString())
                .as("thời điểm nộp sớm nhất của các giấy PENDING (không tính giấy APPROVED đã nộp từ T0)")
                .isEqualTo(T0.plusSeconds(100).toString());
        List<Long> carried = new ArrayList<>();
        for (JsonNode document : item.get("pendingDocuments")) {
            assertThat(document.get("status").asString()).isEqualTo("PENDING");
            carried.add(document.get("id").asLong());
        }
        assertThat(carried).containsExactlyInAnyOrderElementsOf(pending);
        assertThat(item.get("pendingDocuments").toString()).as("không mang giấy APPROVED").doesNotContain("\"APPROVED\"");
    }

    // ===== thứ tự =====

    @Test
    void orderedByOldestPendingAtThenIdNotByInsertOrderOrCreatedAt() {
        // thứ tự tạo (cũng là thứ tự id): r1, r2, r3, r4; created_at đặt ngược để không trùng với thứ tự cần kiểm
        long r1 = approvedWithPending(1, T0.plusSeconds(900), T0.plusSeconds(300)).restaurant().getId();
        long r2 = approvedWithPending(2, T0.plusSeconds(800), T0.plusSeconds(100)).restaurant().getId();
        long r3 = approvedWithPending(3, T0.plusSeconds(700), T0.plusSeconds(200)).restaurant().getId();
        long r4 = approvedWithPending(4, T0.plusSeconds(600), T0.plusSeconds(100)).restaurant().getId();
        assertThat(List.of(r1, r2, r3, r4)).isSorted();

        JsonNode page = page("");

        assertThat(ids(page)).as("(100, r2), (100, r4) trùng thời điểm nên theo id; rồi 200, rồi 300")
                .containsExactly(r2, r4, r3, r1);
        List<String> times = new ArrayList<>();
        for (JsonNode item : page.get("content")) {
            times.add(item.get("oldestPendingAt").asString());
        }
        assertThat(times).containsExactly(T0.plusSeconds(100).toString(), T0.plusSeconds(100).toString(),
                T0.plusSeconds(200).toString(), T0.plusSeconds(300).toString());
    }

    // ===== phân trang =====

    private List<Long> fiveRestaurantsByPendingTime() {
        List<Long> ids = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            ids.add(approvedWithPending(i, T0, T0.plusSeconds(i * 100L)).restaurant().getId());
        }
        return ids;
    }

    @Test
    void theDefaultPageIsZeroOfSizeTwenty() {
        List<Long> all = fiveRestaurantsByPendingTime();

        JsonNode page = page("");

        assertThat(propertyNames(page)).isEqualTo(PAGE_FIELDS);
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("totalElements").asLong()).isEqualTo(5);
        assertThat(page.get("totalPages").asInt()).isEqualTo(1);
        assertThat(ids(page)).containsExactlyElementsOf(all);
    }

    @Test
    void pagesSplitTheListInOrder() {
        List<Long> all = fiveRestaurantsByPendingTime();

        JsonNode first = page("?page=0&size=2");
        JsonNode second = page("?page=1&size=2");
        JsonNode third = page("?page=2&size=2");
        JsonNode beyond = page("?page=3&size=2");

        assertThat(ids(first)).containsExactly(all.get(0), all.get(1));
        assertThat(ids(second)).containsExactly(all.get(2), all.get(3));
        assertThat(ids(third)).containsExactly(all.get(4));
        assertThat(ids(beyond)).isEmpty();
        for (JsonNode page : List.of(first, second, third, beyond)) {
            assertThat(page.get("size").asInt()).isEqualTo(2);
            assertThat(page.get("totalElements").asLong()).isEqualTo(5);
            assertThat(page.get("totalPages").asInt()).isEqualTo(3);
        }
        assertThat(first.get("page").asInt()).isZero();
        assertThat(second.get("page").asInt()).isEqualTo(1);
        assertThat(beyond.get("page").asInt()).isEqualTo(3);
    }

    @Test
    void aSizeOfOneHundredIsAcceptedAsTheMaximum() {
        fiveRestaurantsByPendingTime();

        JsonNode page = page("?size=100");

        assertThat(page.get("size").asInt()).isEqualTo(100);
        assertThat(page.get("content")).hasSize(5);
    }

    static Stream<Arguments> invalidPaging() {
        return Stream.of(
                Arguments.of("?size=0", new String[] { "size" }),
                Arguments.of("?size=101", new String[] { "size" }),
                Arguments.of("?size=-5", new String[] { "size" }),
                Arguments.of("?page=-1", new String[] { "page" }),
                Arguments.of("?page=-1&size=0", new String[] { "page", "size" }),
                Arguments.of("?page=abc", new String[] { "page" }),
                Arguments.of("?size=xyz", new String[] { "size" }),
                Arguments.of("?page=1.5", new String[] { "page" }));
    }

    @ParameterizedTest(name = "{0} → 400 tại đúng trường")
    @MethodSource("invalidPaging")
    void aBadPageOrSizeIs400AtThatFieldAndChangesNothing(String query, String[] fields) {
        approvedWithPending(1, T0, T0.plusSeconds(100));
        var tablesBefore = TableDump.take(jdbc);

        Response response = list(query);

        assertError(response, 400, "VALIDATION_ERROR", fields);
        assertThat(TableDump.take(jdbc)).isEqualTo(tablesBefore);
    }

    // ===== xử lý xong thì biến mất =====

    @Test
    void aRestaurantDisappearsOnceTheAdminHasProcessedAllItsPendingDocuments() {
        Created x = approvedWithPending(1, T0, T0.plusSeconds(100), T0.plusSeconds(200));
        Created y = approvedWithPending(2, T0, T0.plusSeconds(300));
        long xId = x.restaurant().getId();
        long yId = y.restaurant().getId();
        List<Long> xPending = pendingIdsOf(x);
        long yPending = pendingIdsOf(y).get(0);
        assertThat(ids(page(""))).containsExactly(xId, yId);

        assertThat(approveDocument(xId, xPending.get(0), admin()).status()).isEqualTo(200);
        JsonNode afterFirst = page("");
        assertThat(ids(afterFirst)).as("còn một giấy chờ nên quán vẫn ở danh sách").containsExactly(xId, yId);
        assertThat(afterFirst.get("content").get(0).get("pendingDocuments")).hasSize(1);
        assertThat(afterFirst.get("content").get(0).get("pendingDocuments").get(0).get("id").asLong())
                .isEqualTo(xPending.get(1));
        assertThat(afterFirst.get("content").get(0).get("oldestPendingAt").asString())
                .as("oldestPendingAt tính lại theo giấy chờ còn lại")
                .isEqualTo(T0.plusSeconds(200).toString());

        assertThat(rejectDocument(xId, xPending.get(1), reasonJson("Ảnh mờ"), admin()).status()).isEqualTo(200);
        assertThat(ids(page(""))).as("xử lý hết giấy chờ thì quán biến mất").containsExactly(yId);

        assertThat(approveDocument(yId, yPending, admin()).status()).isEqualTo(200);
        JsonNode empty = page("");
        assertThat(empty.get("content")).isEmpty();
        assertThat(empty.get("totalElements").asLong()).isZero();
        assertThat(empty.get("totalPages").asInt()).isZero();
        assertThat(outboxCount()).as("xử lý giấy không sự kiện").isZero();
    }

    @Test
    void anEmptyListIsAnEmptyPage() {
        fixtures().restaurant(1).createdAt(T0).approval(ApprovalStatus.APPROVED).create();

        JsonNode page = page("");

        assertThat(propertyNames(page)).isEqualTo(PAGE_FIELDS);
        assertThat(page.get("content")).isEmpty();
        assertThat(page.get("page").asInt()).isZero();
        assertThat(page.get("size").asInt()).isEqualTo(20);
        assertThat(page.get("totalElements").asLong()).isZero();
        assertThat(page.get("totalPages").asInt()).isZero();
    }

    @Test
    void readingTheListChangesNothing() {
        fiveRestaurantsByPendingTime();
        var tablesBefore = TableDump.take(jdbc);
        StoreState storeBefore = StoreState.take(jdbc, documentsDir());

        Response response = list("?page=0&size=2");

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(TableDump.take(jdbc)).as("chỉ đọc, không đổi dữ liệu").isEqualTo(tablesBefore);
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(storeBefore);
        assertThat(outboxCount()).isZero();
    }

    // ===== quyền =====

    @Test
    void onlyAnAdminCanListRestaurantsWithPendingDocuments() {
        approvedWithPending(1, T0, T0.plusSeconds(100));

        Response merchant = get(PATH, Identity.merchant(1));
        Response customer = get(PATH, Identity.customer(1));
        Response anonymous = get(PATH, Identity.anonymous());

        assertError(merchant, 403, "FORBIDDEN");
        assertError(customer, 403, "FORBIDDEN");
        assertError(anonymous, 401, "UNAUTHENTICATED");
        assertThat(merchant.text()).as("thân lỗi không lộ dữ liệu").doesNotContain("Quán thử");
    }
}
