package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.restaurant.restaurant.InputNormalizer;

/**
 * Chuẩn hóa tên danh mục (research.md D19, D31, FR-006): bỏ khoảng trắng hai đầu rồi chuẩn hóa Unicode NFC, 1 đến 100
 * ký tự sau chuẩn hóa. NFC để hai cách gõ cùng một chữ có dấu (dựng sẵn và tổ hợp) thành một tên: {@code lower()} của
 * PostgreSQL không gộp hai dạng này nên chỉ mục {@code uq_menu_categories_name_ci} không tự bắt được.
 */
class CategoryNameNormalizerTest {

    @Test
    void theNfdFormOfAVietnameseNameBecomesTheNfcForm() {
        String nfc = "Món chính";
        String nfd = Normalizer.normalize(nfc, Normalizer.Form.NFD);
        assertThat(nfd).isNotEqualTo(nfc);

        assertThat(InputNormalizer.categoryName(nfd)).contains(nfc);
        assertThat(InputNormalizer.categoryName(nfc)).contains(nfc);
    }

    @Test
    void outerWhitespaceIsRemovedBeforeNormalising() {
        assertThat(InputNormalizer.categoryName("  Đồ uống \t")).contains("Đồ uống");
    }

    @Test
    void innerWhitespaceAndCaseAreKept() {
        assertThat(InputNormalizer.categoryName("Món  CHÍNH")).contains("Món  CHÍNH");
    }

    @Test
    void anUnaccentedNameStaysDifferentFromTheAccentedOne() {
        assertThat(InputNormalizer.categoryName("Mon chinh")).contains("Mon chinh");
        assertThat(InputNormalizer.categoryName("Mon chinh")).isNotEqualTo(InputNormalizer.categoryName("Món chính"));
    }

    @Test
    void lengthIsCountedAfterNormalisation() {
        // 100 chữ có dấu dạng tổ hợp (mỗi chữ 2 ký tự) rút về 100 ký tự sau NFC
        String nfd = Normalizer.normalize("ế".repeat(100), Normalizer.Form.NFD);
        assertThat(nfd.length()).isGreaterThan(100);
        assertThat(InputNormalizer.categoryName(nfd)).isPresent();

        assertThat(InputNormalizer.categoryName("a".repeat(100))).isPresent();
        assertThat(InputNormalizer.categoryName("a".repeat(101))).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t\n"})
    void blankNamesAreRejected(String raw) {
        assertThat(InputNormalizer.categoryName(raw)).isEmpty();
    }
}
