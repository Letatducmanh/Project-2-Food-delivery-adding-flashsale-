package vn.giaodoan.restaurant.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;
import static vn.giaodoan.restaurant.document.DocumentType.BUSINESS_LICENSE;
import static vn.giaodoan.restaurant.document.DocumentType.FOOD_SAFETY_CERTIFICATE;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Quy tắc giấy hiện hành và bất biến (data-model.md mục 4; FR-014a, FR-014b). Đơn vị thuần, không DB: dựng
 * {@link RestaurantDocument} trong bộ nhớ rồi áp kết quả {@link DocumentRules} lên danh sách.
 */
class DocumentRulesTest {

    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");
    private static int counter;

    /** Dòng giấy có id duy nhất như dòng đã lưu (id do DB sinh nên test gán bằng phản xạ). */
    private static RestaurantDocument doc(DocumentType type, DocumentStatus status) {
        RestaurantDocument document = RestaurantDocument.pending(1L, type, "tep.pdf", "khoa-" + (++counter) + ".pdf",
                "application/pdf", 10, T0.plusSeconds(counter));
        document.setStatus(status);
        ReflectionTestUtils.setField(document, "id", (long) counter);
        return document;
    }

    /** Bản sao cùng id, cùng trạng thái: giống đối tượng nạp lại khỏi DB hoặc bị tách khỏi phiên. */
    private static RestaurantDocument reloaded(RestaurantDocument original) {
        RestaurantDocument copy = RestaurantDocument.pending(original.getRestaurantId(), original.getDocType(),
                original.getOriginalName(), original.getStorageKey(), original.getContentType(),
                original.getFileSizeBytes(), original.getUploadedAt());
        copy.setStatus(original.getStatus());
        ReflectionTestUtils.setField(copy, "id", original.getId());
        return copy;
    }

    /** Dòng giấy chưa lưu (chưa có id). */
    private static RestaurantDocument unsaved(DocumentType type, DocumentStatus status) {
        RestaurantDocument document = doc(type, status);
        ReflectionTestUtils.setField(document, "id", null);
        return document;
    }

    private static List<RestaurantDocument> docs(RestaurantDocument... documents) {
        return new ArrayList<>(Arrays.asList(documents));
    }

    private static DocumentRules rules(List<RestaurantDocument> documents) {
        return DocumentRules.of(documents);
    }

    /** Bất biến FR-014b: mỗi loại tối đa một APPROVED và tối đa một PENDING/REJECTED. */
    private static void assertInvariant(List<RestaurantDocument> documents) {
        for (DocumentType type : DocumentType.values()) {
            long approved = documents.stream().filter(d -> d.getDocType() == type && d.getStatus() == APPROVED).count();
            long open = documents.stream()
                    .filter(d -> d.getDocType() == type && (d.getStatus() == PENDING || d.getStatus() == REJECTED))
                    .count();
            assertThat(approved).as("APPROVED của %s", type).isLessThanOrEqualTo(1);
            assertThat(open).as("PENDING/REJECTED của %s", type).isLessThanOrEqualTo(1);
        }
    }

    private static void applyUpload(List<RestaurantDocument> documents, DocumentType type,
            List<RestaurantDocument> toSupersede) {
        toSupersede.forEach(d -> d.setStatus(SUPERSEDED));
        documents.add(doc(type, PENDING));
    }

    // ----- giấy hiện hành -----

    @Test
    void currentIsTheApprovedRowWhenThereIsOne() {
        RestaurantDocument approved = doc(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument pending = doc(BUSINESS_LICENSE, PENDING);

        assertThat(rules(docs(approved, pending)).currentOf(BUSINESS_LICENSE)).containsSame(approved);
    }

    @Test
    void currentIsTheSinglePendingRowWhenThereIsNoApproved() {
        RestaurantDocument old = doc(BUSINESS_LICENSE, SUPERSEDED);
        RestaurantDocument pending = doc(BUSINESS_LICENSE, PENDING);

        assertThat(rules(docs(old, pending)).currentOf(BUSINESS_LICENSE)).containsSame(pending);
    }

    @Test
    void currentIsTheSingleRejectedRowWhenThereIsNoApproved() {
        RestaurantDocument rejected = doc(BUSINESS_LICENSE, REJECTED);

        assertThat(rules(docs(rejected)).currentOf(BUSINESS_LICENSE)).containsSame(rejected);
    }

    @Test
    void supersededRowIsNeverCurrent() {
        assertThat(rules(docs(doc(BUSINESS_LICENSE, SUPERSEDED), doc(BUSINESS_LICENSE, SUPERSEDED)))
                .currentOf(BUSINESS_LICENSE)).isEmpty();
    }

    @Test
    void noRowMeansMissing() {
        assertThat(rules(docs()).currentOf(BUSINESS_LICENSE)).isEmpty();
    }

    @Test
    void currentIsPerType() {
        RestaurantDocument license = doc(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument certificate = doc(FOOD_SAFETY_CERTIFICATE, REJECTED);
        DocumentRules rules = rules(docs(license, certificate));

        assertThat(rules.currentOf(BUSINESS_LICENSE)).containsSame(license);
        assertThat(rules.currentOf(FOOD_SAFETY_CERTIFICATE)).containsSame(certificate);
    }

    // ----- chủ quán nộp giấy khi quán REJECTED -----

    @Test
    void rejectedRestaurantMayReplaceAPendingCurrentDocument() {
        RestaurantDocument pending = doc(BUSINESS_LICENSE, PENDING);
        List<RestaurantDocument> all = docs(pending, doc(FOOD_SAFETY_CERTIFICATE, APPROVED));

        List<RestaurantDocument> toSupersede = rules(all).planUpload(ApprovalStatus.REJECTED, BUSINESS_LICENSE);

        assertThat(toSupersede).containsExactly(pending);
        applyUpload(all, BUSINESS_LICENSE, toSupersede);
        assertThat(pending.getStatus()).isEqualTo(SUPERSEDED);
        assertInvariant(all);
    }

    @Test
    void rejectedRestaurantMayReplaceARejectedCurrentDocument() {
        RestaurantDocument rejected = doc(BUSINESS_LICENSE, REJECTED);
        List<RestaurantDocument> all = docs(rejected);

        List<RestaurantDocument> toSupersede = rules(all).planUpload(ApprovalStatus.REJECTED, BUSINESS_LICENSE);

        assertThat(toSupersede).containsExactly(rejected);
        applyUpload(all, BUSINESS_LICENSE, toSupersede);
        assertThat(rules(all).currentOf(BUSINESS_LICENSE)).isPresent().get()
                .extracting(RestaurantDocument::getStatus).isEqualTo(PENDING);
        assertInvariant(all);
    }

    @Test
    void rejectedRestaurantCannotReplaceAnApprovedCurrentDocument() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED));

        assertThatThrownBy(() -> rules(all).planUpload(ApprovalStatus.REJECTED, BUSINESS_LICENSE))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.code()).isEqualTo(ErrorCode.DOCUMENT_LOCKED);
                });
    }

    @Test
    void rejectedRestaurantWithApprovedCurrentAndStalePendingStillCannotUpload() {
        // giấy hiện hành là dòng APPROVED dù còn một dòng PENDING cũ cùng loại
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED), doc(BUSINESS_LICENSE, PENDING));

        assertThatThrownBy(() -> rules(all).planUpload(ApprovalStatus.REJECTED, BUSINESS_LICENSE))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.DOCUMENT_LOCKED));
    }

    // ----- chủ quán nộp giấy khi quán PENDING -----

    @Test
    void pendingRestaurantCannotUploadAnything() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, PENDING), doc(FOOD_SAFETY_CERTIFICATE, PENDING));

        for (DocumentType type : List.of(BUSINESS_LICENSE, FOOD_SAFETY_CERTIFICATE)) {
            assertThatThrownBy(() -> rules(all).planUpload(ApprovalStatus.PENDING, type))
                    .isInstanceOfSatisfying(ApiException.class, ex -> {
                        assertThat(ex.status()).isEqualTo(HttpStatus.CONFLICT);
                        assertThat(ex.code()).isEqualTo(ErrorCode.RESTAURANT_LOCKED);
                    });
        }
    }

    @Test
    void restaurantStateIsCheckedBeforeDocumentState() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED));

        assertThatThrownBy(() -> rules(all).planUpload(ApprovalStatus.PENDING, BUSINESS_LICENSE))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.RESTAURANT_LOCKED));
    }

    // ----- chủ quán nộp giấy khi quán APPROVED -----

    @Test
    void approvedRestaurantSupersedesEveryOpenRowOfThatTypeAndKeepsTheApprovedRow() {
        RestaurantDocument approved = doc(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument pending = doc(BUSINESS_LICENSE, PENDING);
        RestaurantDocument otherType = doc(FOOD_SAFETY_CERTIFICATE, PENDING);
        List<RestaurantDocument> all = docs(approved, pending, otherType);

        List<RestaurantDocument> toSupersede = rules(all).planUpload(ApprovalStatus.APPROVED, BUSINESS_LICENSE);

        assertThat(toSupersede).containsExactly(pending);
        applyUpload(all, BUSINESS_LICENSE, toSupersede);
        assertThat(approved.getStatus()).isEqualTo(APPROVED);
        assertThat(pending.getStatus()).isEqualTo(SUPERSEDED);
        assertThat(otherType.getStatus()).isEqualTo(PENDING);
        assertInvariant(all);
    }

    @Test
    void approvedRestaurantSupersedesARejectedRowToo() {
        RestaurantDocument approved = doc(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument rejected = doc(BUSINESS_LICENSE, REJECTED);
        List<RestaurantDocument> all = docs(approved, rejected);

        List<RestaurantDocument> toSupersede = rules(all).planUpload(ApprovalStatus.APPROVED, BUSINESS_LICENSE);

        assertThat(toSupersede).containsExactly(rejected);
        applyUpload(all, BUSINESS_LICENSE, toSupersede);
        assertInvariant(all);
    }

    @Test
    void approvedRestaurantUploadingWhenNothingIsOpenSupersedesNothing() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED));

        List<RestaurantDocument> toSupersede = rules(all).planUpload(ApprovalStatus.APPROVED, BUSINESS_LICENSE);

        assertThat(toSupersede).isEmpty();
        applyUpload(all, BUSINESS_LICENSE, toSupersede);
        assertInvariant(all);
    }

    @Test
    void approvedRestaurantRepeatedUploadsKeepTheInvariant() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED));
        for (int i = 0; i < 5; i++) {
            applyUpload(all, BUSINESS_LICENSE, rules(all).planUpload(ApprovalStatus.APPROVED, BUSINESS_LICENSE));
            assertInvariant(all);
        }

        long superseded = all.stream().filter(d -> d.getStatus() == SUPERSEDED).count();
        assertThat(superseded).isEqualTo(4);
    }

    // ----- Admin duyệt giấy mới thay giấy APPROVED -----

    @Test
    void approvingANewDocumentSupersedesTheOldApprovedOneOfTheSameType() {
        RestaurantDocument oldApproved = doc(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument fresh = doc(BUSINESS_LICENSE, PENDING);
        RestaurantDocument otherTypeApproved = doc(FOOD_SAFETY_CERTIFICATE, APPROVED);
        List<RestaurantDocument> all = docs(oldApproved, fresh, otherTypeApproved);

        List<RestaurantDocument> toSupersede = rules(all).planApproval(fresh);

        assertThat(toSupersede).containsExactly(oldApproved);
        toSupersede.forEach(d -> d.setStatus(SUPERSEDED));
        fresh.setStatus(APPROVED);
        assertThat(otherTypeApproved.getStatus()).isEqualTo(APPROVED);
        assertInvariant(all);
    }

    @Test
    void approvingComparesRowsByIdNotByReference() {
        // service đã đặt giấy mới thành APPROVED rồi mới lập kế hoạch, và truyền bản nạp lại (khác tham chiếu, cùng id)
        RestaurantDocument oldApproved = doc(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument fresh = doc(BUSINESS_LICENSE, APPROVED);
        List<RestaurantDocument> all = docs(oldApproved, fresh);

        List<RestaurantDocument> toSupersede = rules(all).planApproval(reloaded(fresh));

        assertThat(toSupersede).containsExactly(oldApproved);
    }

    @Test
    void approvingKeepsTheApprovingRowEvenWhenTheListHoldsAnotherInstanceOfIt() {
        RestaurantDocument fresh = doc(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument freshAsLoaded = reloaded(fresh);

        assertThat(rules(docs(freshAsLoaded)).planApproval(fresh)).isEmpty();
    }

    @Test
    void differentRowsWithDifferentIdsAreNeverTheSameRow() {
        RestaurantDocument first = doc(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument second = doc(BUSINESS_LICENSE, APPROVED);

        assertThat(rules(docs(first, second)).planApproval(second)).containsExactly(first);
        assertThat(rules(docs(first, second)).planApproval(first)).containsExactly(second);
    }

    @Test
    void rowsWithoutIdFallBackToReferenceComparison() {
        RestaurantDocument first = unsaved(BUSINESS_LICENSE, APPROVED);
        RestaurantDocument second = unsaved(BUSINESS_LICENSE, APPROVED);

        // hai dòng đều chưa có id: không được coi là cùng một dòng chỉ vì cùng id null
        assertThat(rules(docs(first, second)).planApproval(second)).containsExactly(first);
        assertThat(rules(docs(first)).planApproval(first)).isEmpty();
    }

    @Test
    void approvingTheFirstDocumentSupersedesNothing() {
        RestaurantDocument fresh = doc(BUSINESS_LICENSE, PENDING);

        assertThat(rules(docs(fresh)).planApproval(fresh)).isEmpty();
    }

    // ----- điều kiện gửi lại hồ sơ -----

    @Test
    void rejectedCurrentNamesEveryTypeWhoseCurrentDocumentIsRejected() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, REJECTED), doc(FOOD_SAFETY_CERTIFICATE, REJECTED));

        assertThat(rules(all).rejectedCurrent()).containsExactly(BUSINESS_LICENSE, FOOD_SAFETY_CERTIFICATE);
    }

    @Test
    void rejectedCurrentNamesOnlyTheRejectedType() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED), doc(FOOD_SAFETY_CERTIFICATE, REJECTED));

        assertThat(rules(all).rejectedCurrent()).containsExactly(FOOD_SAFETY_CERTIFICATE);
    }

    @Test
    void rejectedCurrentIsEmptyWhenCurrentDocumentsArePendingOrApproved() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, PENDING), doc(FOOD_SAFETY_CERTIFICATE, APPROVED));

        assertThat(rules(all).rejectedCurrent()).isEmpty();
    }

    @Test
    void anOldRejectedRowBehindAnApprovedOneIsNotCurrent() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, REJECTED), doc(BUSINESS_LICENSE, APPROVED),
                doc(FOOD_SAFETY_CERTIFICATE, PENDING));

        assertThat(rules(all).rejectedCurrent()).isEmpty();
    }

    // ----- điều kiện duyệt hồ sơ -----

    @Test
    void restaurantCanBeApprovedWhenBothCurrentDocumentsAreApproved() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED), doc(FOOD_SAFETY_CERTIFICATE, APPROVED),
                doc(BUSINESS_LICENSE, SUPERSEDED));

        assertThat(rules(all).missingOrNotApproved()).isEmpty();
    }

    @Test
    void missingOrNotApprovedNamesTheTypeThatIsNotApproved() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED), doc(FOOD_SAFETY_CERTIFICATE, PENDING));

        assertThat(rules(all).missingOrNotApproved()).containsExactly(FOOD_SAFETY_CERTIFICATE);
    }

    @Test
    void missingOrNotApprovedNamesBothWhenNeitherIsApproved() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, REJECTED), doc(FOOD_SAFETY_CERTIFICATE, PENDING));

        assertThat(rules(all).missingOrNotApproved()).containsExactly(BUSINESS_LICENSE, FOOD_SAFETY_CERTIFICATE);
    }

    @Test
    void aMissingTypeCountsAsNotApproved() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED), doc(FOOD_SAFETY_CERTIFICATE, SUPERSEDED));

        assertThat(rules(all).missingOrNotApproved()).containsExactly(FOOD_SAFETY_CERTIFICATE);
        assertThat(rules(docs()).missingOrNotApproved()).containsExactly(BUSINESS_LICENSE, FOOD_SAFETY_CERTIFICATE);
    }

    @Test
    void otherDocumentTypeDoesNotCountTowardsApproval() {
        List<RestaurantDocument> all = docs(doc(BUSINESS_LICENSE, APPROVED), doc(DocumentType.OTHER, APPROVED));

        assertThat(rules(all).missingOrNotApproved()).containsExactly(FOOD_SAFETY_CERTIFICATE);
    }
}
