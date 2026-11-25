package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US3, đường 5 của contracts/restaurant-api.md: gửi lại hồ sơ bị từ chối ({@code POST /restaurants/me/resubmit}).
 *
 * <p>Phủ: FR-018 (gửi lại đưa hồ sơ về chờ duyệt, xóa lý do, người và thời điểm từ chối cũ; không giới hạn số lần), FR-019
 * (giấy hiện hành không hợp lệ thì từ chối và nêu loại; giấy chờ xem hoặc hợp lệ không chặn), FR-020 (chỉ gửi lại được khi bị
 * từ chối), FR-014a (giấy hiện hành), FR-016, FR-021 (không thông báo chủ động), FR-028 (vị trí ở hàng chờ theo thời điểm gửi
 * lần đầu), FR-037 và FR-038 (gửi lại không ghi sự kiện; mỗi lần Admin từ chối ghi đúng một sự kiện), FR-040, FR-041; SC-008
 * (ba vòng từ chối rồi gửi lại).
 *
 * <p>Hồ sơ dựng bằng {@code RestaurantFixtures}. Mọi ca khẳng định phản hồi, bảng {@code restaurants},
 * {@code restaurant_documents}, {@code outbox_events} và kho tệp, và {@code outbox_events} KHÔNG đổi số dòng (T054 hoãn phần
 * này cho các test sau). Kỳ vọng lấy từ spec.md (FR-018 đến FR-020), data-model.md mục 4 và 5, contracts/restaurant-api.md
 * mục 5 và contracts/restaurant-events.md mục 4. Ca gửi lại thật sự gọi {@code POST /restaurants/me/resubmit} rồi
 * {@code GET /admin/restaurants/pending} để xem hồ sơ xuất hiện lại.
 */
class ResubmitTest extends MerchantIntegrationTest {

    private static final String RESUBMIT = ME + "/resubmit";

    private Created rejected(long ownerId, Instant createdAt) {
        return fixtures().restaurant(ownerId).createdAt(createdAt).approval(ApprovalStatus.REJECTED)
                .reviewNote("Địa chỉ không khớp giấy phép").create();
    }

    private Created rejectedWith(DocumentStatus[] license, DocumentStatus[] certificate) {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.REJECTED)
                .reviewNote("Địa chỉ không khớp giấy phép").license(license).safetyCertificate(certificate).create();
    }

    private List<Map<String, Object>> events() {
        return jdbc.queryForList(
                "SELECT event_type, aggregate_id, payload->>'reason' AS reason FROM outbox_events ORDER BY created_at, id");
    }

    // ----- thành công -----

    @Test
    void resubmittingARejectedRestaurantMakesItPendingAndClearsTheOldRejection() {
        Created created = rejected(OWNER, T0);
        long id = created.restaurant().getId();
        JsonNode before = myView(owner());
        assertThat(before.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(before.get("reviewNote").asString()).isEqualTo("Địa chỉ không khớp giấy phép");
        long version = before.get("version").asLong();
        long outboxBefore = outboxCount();
        StoreState storeBefore = StoreState.take(jdbc, documentsDir());
        Instant updatedBefore = instant(restaurantRow(id).get("updated_at"));
        var documentsBefore = jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id");
        var cuisinesBefore = jdbc.queryForList("SELECT * FROM restaurant_cuisines ORDER BY position");

        Response response = resubmit(owner(), version);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(id);
        assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(view.get("reviewNote").isNull()).as("reviewNote trong phản hồi").isTrue();
        assertThat(view.get("reviewedBy").isNull()).as("reviewedBy trong phản hồi").isTrue();
        assertThat(view.get("reviewedAt").isNull()).as("reviewedAt trong phản hồi").isTrue();
        assertThat(view.get("version").asLong()).isEqualTo(version + 1);
        assertThat(view.get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(view.get("submittedAt").asString()).isEqualTo("2026-11-21T09:00:00Z");
        assertThat(view.get("documents")).hasSize(2);

        Map<String, Object> row = restaurantRow(id);
        assertThat(row.get("approval_status")).isEqualTo("PENDING");
        assertThat(row.get("review_note")).as("review_note trong DB").isNull();
        assertThat(row.get("reviewed_by")).as("reviewed_by trong DB").isNull();
        assertThat(row.get("reviewed_at")).as("reviewed_at trong DB").isNull();
        assertThat(row.get("operating_status")).isEqualTo("PAUSED");
        assertThat(((Number) row.get("version")).longValue()).isEqualTo(version + 1);
        assertThat(instant(row.get("updated_at"))).isAfter(updatedBefore);
        assertThat(row.get("created_at")).as("created_at không đổi").isNotNull();
        assertThat(instant(row.get("created_at"))).isEqualTo(T0);
        assertThat(row.get("name")).as("thông tin quán không đổi").isEqualTo(created.restaurant().getName());

        assertThat(outboxCount()).as("gửi lại không ghi sự kiện").isEqualTo(outboxBefore).isZero();
        assertThat(jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id")).as("giấy tờ không đổi")
                .isEqualTo(documentsBefore);
        assertThat(jdbc.queryForList("SELECT * FROM restaurant_cuisines ORDER BY position")).as("loại hình không đổi")
                .isEqualTo(cuisinesBefore);
        assertThat(StoreState.take(jdbc, documentsDir())).as("kho tệp và số dòng không đổi").isEqualTo(storeBefore);
        assertStoreMatchesRows();

        JsonNode after = myView(owner());
        assertThat(after.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(after.get("reviewNote").isNull()).isTrue();
    }

    // ----- điều kiện về giấy hiện hành (FR-019, FR-014a) -----

    static Stream<Arguments> documentsThatDoNotBlockResubmit() {
        return Stream.of(
                Arguments.of("cả hai còn PENDING (Admin từ chối hồ sơ trước khi xem giấy)", new DocumentStatus[] { PENDING },
                        new DocumentStatus[] { PENDING }),
                Arguments.of("cả hai đã APPROVED", new DocumentStatus[] { APPROVED }, new DocumentStatus[] { APPROVED }),
                Arguments.of("một APPROVED một PENDING", new DocumentStatus[] { APPROVED },
                        new DocumentStatus[] { PENDING }),
                Arguments.of("giấy phép đã tải lại (SUPERSEDED rồi PENDING)", new DocumentStatus[] { SUPERSEDED, PENDING },
                        new DocumentStatus[] { APPROVED }),
                Arguments.of("giấy hiện hành là APPROVED dù còn một dòng REJECTED cũ (FR-014a)",
                        new DocumentStatus[] { REJECTED, APPROVED }, new DocumentStatus[] { PENDING }));
    }

    @ParameterizedTest(name = "gửi lại khi {0} → 200")
    @MethodSource("documentsThatDoNotBlockResubmit")
    void aPendingOrApprovedCurrentDocumentDoesNotBlockResubmit(String label, DocumentStatus[] license,
            DocumentStatus[] certificate) {
        Created created = rejectedWith(license, certificate);
        long id = created.restaurant().getId();
        long version = versionSeenBy(owner());
        List<String> licenseBefore = statusesOf(id, "BUSINESS_LICENSE");
        List<String> certificateBefore = statusesOf(id, "FOOD_SAFETY_CERTIFICATE");

        Response response = resubmit(owner(), version);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("PENDING");
        assertThat(restaurantRow(id).get("review_note")).isNull();
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).as("giấy phép không đổi").isEqualTo(licenseBefore);
        assertThat(statusesOf(id, "FOOD_SAFETY_CERTIFICATE")).as("giấy ATTP không đổi").isEqualTo(certificateBefore);
        assertThat(outboxCount()).isZero();
        assertDocumentInvariant(id);
        assertStoreMatchesRows();
    }

    static Stream<Arguments> rejectedCurrentDocuments() {
        return Stream.of(
                Arguments.of("giấy phép bị REJECTED", new DocumentStatus[] { REJECTED }, new DocumentStatus[] { APPROVED },
                        new String[] { "BUSINESS_LICENSE" }),
                Arguments.of("giấy ATTP bị REJECTED", new DocumentStatus[] { PENDING }, new DocumentStatus[] { REJECTED },
                        new String[] { "FOOD_SAFETY_CERTIFICATE" }),
                Arguments.of("cả hai bị REJECTED", new DocumentStatus[] { REJECTED }, new DocumentStatus[] { REJECTED },
                        new String[] { "BUSINESS_LICENSE", "FOOD_SAFETY_CERTIFICATE" }),
                Arguments.of("giấy phép REJECTED sau một dòng SUPERSEDED", new DocumentStatus[] { SUPERSEDED, REJECTED },
                        new DocumentStatus[] { PENDING }, new String[] { "BUSINESS_LICENSE" }));
    }

    @ParameterizedTest(name = "gửi lại khi {0} → 409 DOCUMENTS_REJECTED")
    @MethodSource("rejectedCurrentDocuments")
    void aRejectedCurrentDocumentBlocksResubmitAndNamesTheTypes(String label, DocumentStatus[] license,
            DocumentStatus[] certificate, String[] expectedTypes) {
        Created created = rejectedWith(license, certificate);
        long version = versionSeenBy(owner());
        var before = TableDump.take(jdbc);
        StoreState storeBefore = StoreState.take(jdbc, documentsDir());

        Response response = resubmit(owner(), version);

        assertError(response, 409, "DOCUMENTS_REJECTED", expectedTypes);
        assertThat(response.json().get("errors")).allSatisfy(error -> assertThat(error.get("message").asString())
                .as("thông báo nêu cần tải lại").containsIgnoringCase("tải lại"));
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before);
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(storeBefore);
        assertThat(outboxCount()).isZero();
        assertThat(restaurantRow(created.restaurant().getId()).get("approval_status")).isEqualTo("REJECTED");
    }

    @Test
    void uploadingAReplacementForTheRejectedDocumentUnblocksResubmit() {
        Created created = rejectedWith(new DocumentStatus[] { REJECTED }, new DocumentStatus[] { APPROVED });
        long id = created.restaurant().getId();
        assertError(resubmit(owner(), versionSeenBy(owner())), 409, "DOCUMENTS_REJECTED", "BUSINESS_LICENSE");

        Response uploaded = uploadPdf(owner(), "BUSINESS_LICENSE");
        assertThat(uploaded.status()).as(uploaded.text()).isEqualTo(201);
        Response response = resubmit(owner(), versionSeenBy(owner()));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).containsExactly("SUPERSEDED", "PENDING");
        assertThat(outboxCount()).isZero();
        assertDocumentInvariant(id);
        assertStoreMatchesRows();
    }

    // ----- trạng thái hồ sơ (FR-020) -----

    @ParameterizedTest(name = "gửi lại khi hồ sơ {0} → 409 RESTAURANT_STATE_INVALID")
    @EnumSource(value = ApprovalStatus.class, names = { "PENDING", "APPROVED" })
    void resubmittingARestaurantThatIsNotRejectedIs409AndChangesNothing(ApprovalStatus status) {
        fixtures().restaurant(OWNER).createdAt(T0).approval(status).create();
        long version = versionSeenBy(owner());
        var before = TableDump.take(jdbc);
        StoreState storeBefore = StoreState.take(jdbc, documentsDir());

        Response response = resubmit(owner(), version);

        assertError(response, 409, "RESTAURANT_STATE_INVALID");
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before);
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(storeBefore);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void resubmittingWhenThereIsNoRestaurantIs404() {
        Response response = resubmit(owner(), 0);

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    @Test
    void anotherOwnerCannotResubmitThisRestaurantAndItStaysRejected() {
        long id = rejected(OWNER, T0).restaurant().getId();
        long version = versionSeenBy(owner());
        var before = TableDump.take(jdbc);

        Response response = resubmit(Identity.merchant(OWNER + 1), version);

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("REJECTED");
    }

    @Test
    void onlyAMerchantCanResubmit() {
        rejected(OWNER, T0);
        var before = TableDump.take(jdbc);

        Response asAdmin = resubmit(admin(), 0);
        Response asCustomer = resubmit(Identity.customer(OWNER), 0);
        Response anonymous = resubmit(Identity.anonymous(), 0);

        assertError(asAdmin, 403, "FORBIDDEN");
        assertError(asCustomer, 403, "FORBIDDEN");
        assertError(anonymous, 401, "UNAUTHENTICATED");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    // ----- vị trí ở hàng chờ (FR-028) -----

    static Stream<Arguments> queuePositions() {
        // created_at của hồ sơ nộp lại so với hai hồ sơ PENDING khác (mốc +100 s và +200 s so với T0)
        return Stream.of(
                Arguments.of("cũ nhất", 0, List.of("B", "A", "C")),
                Arguments.of("ở giữa", 150, List.of("A", "B", "C")),
                Arguments.of("mới nhất", 300, List.of("A", "C", "B")));
    }

    @ParameterizedTest(name = "hồ sơ gửi lại có created_at {0} nằm đúng vị trí theo created_at cũ")
    @MethodSource("queuePositions")
    void aResubmittedRestaurantReappearsInTheQueueByItsOldCreatedAt(String label, int offsetSeconds,
            List<String> expectedOrder) {
        long a = fixtures().restaurant(1).createdAt(T0.plusSeconds(100)).create().restaurant().getId();
        long c = fixtures().restaurant(3).createdAt(T0.plusSeconds(200)).create().restaurant().getId();
        long b = rejected(2, T0.plusSeconds(offsetSeconds)).restaurant().getId();
        Identity merchantB = Identity.merchant(2);
        assertThat(queueIds(adminQueue())).as("hồ sơ bị từ chối chưa ở hàng chờ").containsExactly(a, c);
        Map<String, Long> byName = Map.of("A", a, "B", b, "C", c);

        Response response = resubmit(merchantB, versionSeenBy(merchantB));
        assertThat(response.status()).as(response.text()).isEqualTo(200);

        JsonNode queue = adminQueue();
        assertThat(queueIds(queue)).as("thứ tự hàng chờ sau khi gửi lại")
                .isEqualTo(expectedOrder.stream().map(byName::get).toList());
        assertThat(queue.get("totalElements").asLong()).isEqualTo(3);
        JsonNode item = queue.get("content").get(expectedOrder.indexOf("B"));
        assertThat(item.get("id").asLong()).isEqualTo(b);
        assertThat(item.get("submittedAt").asString()).isEqualTo(T0.plusSeconds(offsetSeconds).toString());
        assertThat(item.get("documentCounts").get("pending").asInt()).isEqualTo(2);
        assertThat(instant(restaurantRow(b).get("created_at")))
                .as("created_at không đổi khi gửi lại").isEqualTo(T0.plusSeconds(offsetSeconds));
        assertThat(outboxCount()).isZero();
    }

    // ----- SC-008: lặp từ chối rồi gửi lại -----

    @Test
    void threeRoundsOfRejectThenResubmitAlwaysEndPendingWithTheOldReasonGone() {
        Created created = rejected(OWNER, T0);
        long id = created.restaurant().getId();
        // phần tử khác trong hàng chờ để chứng minh hồ sơ gửi lại về đúng chỗ ở mọi vòng
        long other = fixtures().restaurant(9).createdAt(T0.plusSeconds(500)).create().restaurant().getId();
        StoreState storeBefore = StoreState.take(jdbc, documentsDir());

        for (int round = 1; round <= 3; round++) {
            String reason = "Lý do từ chối vòng " + round;
            long eventsBeforeResubmit = outboxCount();

            Response resubmitted = resubmit(owner(), versionSeenBy(owner()));

            assertThat(resubmitted.status()).as("vòng %d gửi lại: %s", round, resubmitted.text()).isEqualTo(200);
            JsonNode view = resubmitted.json();
            assertThat(view.get("approvalStatus").asString()).as("vòng %d", round).isEqualTo("PENDING");
            assertThat(view.get("reviewNote").isNull()).as("vòng %d: lý do cũ biến mất", round).isTrue();
            assertThat(view.get("reviewedBy").isNull()).isTrue();
            assertThat(view.get("reviewedAt").isNull()).isTrue();
            assertThat(restaurantRow(id).get("review_note")).as("vòng %d: review_note trong DB", round).isNull();
            assertThat(outboxCount()).as("vòng %d: gửi lại không ghi sự kiện", round).isEqualTo(eventsBeforeResubmit);
            assertThat(queueIds(adminQueue())).as("vòng %d: hồ sơ ở hàng chờ theo created_at cũ", round)
                    .containsExactly(id, other);

            Response rejectedByAdmin = rejectRestaurant(id, reasonJson(reason), admin());

            assertThat(rejectedByAdmin.status()).as("vòng %d từ chối: %s", round, rejectedByAdmin.text()).isEqualTo(200);
            assertThat(rejectedByAdmin.json().get("approvalStatus").asString()).isEqualTo("REJECTED");
            assertThat(rejectedByAdmin.json().get("reviewNote").asString()).isEqualTo(reason);
            assertThat(myView(owner()).get("reviewNote").asString()).as("chủ quán thấy lý do mới").isEqualTo(reason);
            assertThat(outboxCount()).as("vòng %d: mỗi lần Admin từ chối ghi thêm đúng một sự kiện", round)
                    .isEqualTo(round);
            assertThat(queueIds(adminQueue())).as("vòng %d: hồ sơ bị từ chối rời hàng chờ", round)
                    .containsExactly(other);
            assertDocumentInvariant(id);
        }

        List<Map<String, Object>> events = events();
        assertThat(events).hasSize(3);
        assertThat(events).extracting(event -> event.get("event_type")).containsOnly("RestaurantRejected");
        assertThat(events).extracting(event -> event.get("aggregate_id")).containsOnly(String.valueOf(id));
        assertThat(events).extracting(event -> event.get("reason")).containsExactlyInAnyOrder(
                "Lý do từ chối vòng 1", "Lý do từ chối vòng 2", "Lý do từ chối vòng 3");

        Response last = resubmit(owner(), versionSeenBy(owner()));
        assertThat(last.status()).as(last.text()).isEqualTo(200);
        assertThat(last.json().get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(last.json().get("reviewNote").isNull()).isTrue();
        assertThat(outboxCount()).as("lần gửi lại cuối không ghi thêm sự kiện").isEqualTo(3);
        assertThat(StoreState.filesIn(documentsDir())).as("ba vòng không đụng tới kho tệp")
                .isEqualTo(storeBefore.files());
        assertStoreMatchesRows();
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).containsExactly("PENDING");
        assertThat(statusesOf(id, "FOOD_SAFETY_CERTIFICATE")).containsExactly("PENDING");
    }
}
