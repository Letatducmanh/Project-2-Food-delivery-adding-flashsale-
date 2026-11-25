package vn.giaodoan.restaurant.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;

/**
 * Kiểm chính các hàm trợ giúp của {@link MerchantIntegrationTest} và {@link AdminIntegrationTest} (không qua đường HTTP
 * nào): một hàm kiểm tra chỉ đáng tin khi có ca chứng minh nó thật sự bắt được lỗi. Dữ liệu dựng bằng
 * {@link RestaurantFixtures} và {@code jdbc}; mọi ca phải XANH ngay. Các hàm được kiểm: {@code assertStoreMatchesRows},
 * {@code assertNoPartFiles}, {@code assertDocumentInvariant}, {@code assertCuisines}.
 */
class MerchantHelpersTest extends MerchantIntegrationTest {

    private Created restaurantWithHistory() {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.REJECTED).cuisines(2, 1)
                .license(SUPERSEDED, REJECTED).safetyCertificate(APPROVED, PENDING).create();
    }

    private void insertDocument(long restaurantId, String docType, String status) {
        jdbc.update("INSERT INTO restaurant_documents (restaurant_id, doc_type, file_name, file_url, content_type, "
                + "file_size_bytes, status, review_note) VALUES (?, ?, 'them.pdf', ?, 'application/pdf', 10, ?, ?)",
                restaurantId, docType, "them-" + System.nanoTime() + ".pdf", status,
                status.equals("REJECTED") ? "lý do" : null);
    }

    // ===== assertStoreMatchesRows và assertNoPartFiles =====

    @Test
    void storeMatchesRowsPassesWithADocumentHistoryWhereEveryRowHasItsFile() {
        restaurantWithHistory();

        assertThat(StoreState.filesIn(documentsDir())).hasSize(4);
        assertThatCode(this::assertStoreMatchesRows).doesNotThrowAnyException();
        assertThatCode(this::assertNoPartFiles).doesNotThrowAnyException();
    }

    @Test
    void storeMatchesRowsPassesWithAnEmptyStoreAndNoRows() {
        assertThatCode(this::assertStoreMatchesRows).doesNotThrowAnyException();
    }

    @Test
    void storeMatchesRowsFailsOnAnOrphanFile() throws IOException {
        restaurantWithHistory();
        Files.write(documentsDir().resolve("mo-coi.pdf"), TestFiles.pdf());

        assertThatThrownBy(this::assertStoreMatchesRows).isInstanceOf(AssertionError.class);
    }

    @Test
    void storeMatchesRowsFailsWhenARowPointsToAMissingFile() throws IOException {
        Created created = restaurantWithHistory();
        String key = (String) documentRow(created.documents().get(0).getId()).get("file_url");
        Files.delete(documentsDir().resolve(key));

        assertThatThrownBy(this::assertStoreMatchesRows).isInstanceOf(AssertionError.class);
    }

    @Test
    void anExtraPartFileIsCaughtByBothHelpers() throws IOException {
        restaurantWithHistory();
        Files.write(documentsDir().resolve("dang-ghi-do.part"), TestFiles.pdf());

        assertThatThrownBy(this::assertNoPartFiles).isInstanceOf(AssertionError.class);
        assertThatThrownBy(this::assertStoreMatchesRows).isInstanceOf(AssertionError.class);
    }

    /** Dòng giấy trỏ tới chính tệp {@code .part}: không còn là mồ côi, nên chỉ kiểm {@code .part} mới bắt được. */
    @Test
    void aPartFileThatIsReferencedByARowIsStillCaught() throws IOException {
        Created created = restaurantWithHistory();
        long documentId = created.documents().get(0).getId();
        String key = (String) documentRow(documentId).get("file_url");
        Path partFile = documentsDir().resolve(key.replace(".pdf", ".part"));
        Files.move(documentsDir().resolve(key), partFile);
        jdbc.update("UPDATE restaurant_documents SET file_url = ? WHERE id = ?", partFile.getFileName().toString(),
                documentId);

        assertThat(StoreState.filesIn(documentsDir())).as("tên tệp trong kho khớp file_url, không mồ côi")
                .contains(partFile.getFileName().toString());
        assertThatThrownBy(this::assertStoreMatchesRows).isInstanceOf(AssertionError.class);
    }

    // ===== assertDocumentInvariant =====

    @Test
    void documentInvariantPassesOnValidHistories() {
        long id = restaurantWithHistory().restaurant().getId();
        insertDocument(id, "BUSINESS_LICENSE", "SUPERSEDED");
        insertDocument(id, "BUSINESS_LICENSE", "SUPERSEDED");

        assertThatCode(() -> assertDocumentInvariant(id)).doesNotThrowAnyException();
    }

    @Test
    void documentInvariantPassesWithOneApprovedAndOnePendingOfTheSameType() {
        long id = fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .license(APPROVED, PENDING).safetyCertificate(APPROVED, REJECTED).create().restaurant().getId();

        assertThatCode(() -> assertDocumentInvariant(id)).doesNotThrowAnyException();
    }

    @Test
    void documentInvariantFailsOnTwoApprovedRowsOfTheSameType() {
        long id = restaurantWithHistory().restaurant().getId();
        insertDocument(id, "FOOD_SAFETY_CERTIFICATE", "APPROVED");

        assertThatThrownBy(() -> assertDocumentInvariant(id)).isInstanceOf(AssertionError.class);
    }

    @Test
    void documentInvariantFailsOnTwoPendingRowsOfTheSameType() {
        long id = restaurantWithHistory().restaurant().getId();
        insertDocument(id, "FOOD_SAFETY_CERTIFICATE", "PENDING");

        assertThatThrownBy(() -> assertDocumentInvariant(id)).isInstanceOf(AssertionError.class);
    }

    @Test
    void documentInvariantFailsOnAPendingAndARejectedRowOfTheSameType() {
        long id = restaurantWithHistory().restaurant().getId();
        insertDocument(id, "BUSINESS_LICENSE", "PENDING");

        assertThatThrownBy(() -> assertDocumentInvariant(id)).isInstanceOf(AssertionError.class);
    }

    @Test
    void documentInvariantLooksOnlyAtTheGivenRestaurant() {
        long good = restaurantWithHistory().restaurant().getId();
        long bad = fixtures().restaurant(OWNER + 1).createdAt(T0).create().restaurant().getId();
        insertDocument(bad, "BUSINESS_LICENSE", "PENDING");

        assertThatCode(() -> assertDocumentInvariant(good)).doesNotThrowAnyException();
        assertThatThrownBy(() -> assertDocumentInvariant(bad)).isInstanceOf(AssertionError.class);
    }

    // ===== assertCuisines =====

    @Test
    void cuisinesPassesWithTheExactOrderAndPositions() {
        long two = fixtures().restaurant(OWNER).createdAt(T0).cuisines(2, 1).create().restaurant().getId();
        long one = fixtures().restaurant(OWNER + 1).createdAt(T0).cuisines(3).create().restaurant().getId();

        assertThatCode(() -> assertCuisines(two, List.of(2, 1))).doesNotThrowAnyException();
        assertThatCode(() -> assertCuisines(one, List.of(3))).doesNotThrowAnyException();
    }

    @Test
    void cuisinesFailsOnTheWrongOrder() {
        long id = fixtures().restaurant(OWNER).createdAt(T0).cuisines(2, 1).create().restaurant().getId();

        assertThatThrownBy(() -> assertCuisines(id, List.of(1, 2))).isInstanceOf(AssertionError.class);
    }

    @Test
    void cuisinesFailsOnAWrongNumberOfRows() {
        long id = fixtures().restaurant(OWNER).createdAt(T0).cuisines(2).create().restaurant().getId();

        assertThatThrownBy(() -> assertCuisines(id, List.of(2, 1))).isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> assertCuisines(id, List.of())).isInstanceOf(AssertionError.class);
    }

    @Test
    void cuisinesFailsOnAWrongPosition() {
        long id = fixtures().restaurant(OWNER).createdAt(T0).cuisines(2).create().restaurant().getId();
        jdbc.update("UPDATE restaurant_cuisines SET position = 2 WHERE restaurant_id = ?", id);

        assertThat(cuisineIdsOf(id)).as("thứ tự mã vẫn đúng, chỉ position sai").containsExactly(2);
        assertThatThrownBy(() -> assertCuisines(id, List.of(2))).isInstanceOf(AssertionError.class);
    }
}
