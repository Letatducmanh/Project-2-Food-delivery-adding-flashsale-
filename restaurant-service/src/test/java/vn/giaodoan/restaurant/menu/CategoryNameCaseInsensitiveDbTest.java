package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.text.Normalizer;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Tên danh mục không trùng trong một quán, KHÔNG phân biệt hoa thường, ở tầng SQL thuần trên PostgreSQL 16 thật
 * (research.md D19, FR-006, FR-040): chỉ mục {@code uq_menu_categories_name_ci ON (restaurant_id, lower(name))} của V3.
 * Kết quả của {@code lower()} phụ thuộc locale của cụm cơ sở dữ liệu, nên test đọc và ghi cấu hình thật vào thông báo;
 * dạng Unicode tổ hợp (NFD) KHÔNG bị chỉ mục chặn ở tầng SQL (mã ứng dụng chuẩn hóa NFC, kiểm ở API).
 */
class CategoryNameCaseInsensitiveDbTest extends RestaurantIntegrationTest {

    private static final String INDEX = "uq_menu_categories_name_ci";

    private long approvedRestaurant(long ownerId) {
        return fixtures().restaurant(ownerId).approval(ApprovalStatus.APPROVED).create().restaurant().getId();
    }

    private void insert(long restaurantId, String name) {
        jdbc.update("INSERT INTO menu_categories (restaurant_id, name) VALUES (?, ?)", restaurantId, name);
    }

    private int count(long restaurantId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM menu_categories WHERE restaurant_id = ?", Integer.class,
                restaurantId);
    }

    @Test
    void theDatabaseLocaleIsReportedBecauseLowerDependsOnIt() {
        Map<String, Object> locale = jdbc.queryForMap(
                "SELECT datcollate, datctype FROM pg_database WHERE datname = current_database()");

        // Kết quả của lower() với chữ có dấu phụ thuộc cấu hình này; testcontainers postgres:16 dùng en_US.utf8
        assertThat(String.valueOf(locale.get("datctype")).toLowerCase())
                .as("datctype=%s datcollate=%s", locale.get("datctype"), locale.get("datcollate"))
                .containsAnyOf("utf8", "utf-8");
    }

    @ParameterizedTest(name = "lower({0}) = {1}")
    @CsvSource({ "Ế,ế", "Ề,ề", "Ể,ể", "Ễ,ễ", "Ệ,ệ", "Đ,đ", "Ô,ô", "Ơ,ơ", "Ư,ư", "Ạ,ạ", "Ả,ả", "Ã,ã", "Á,á", "À,à",
            "Ỹ,ỹ", "Ỵ,ỵ", "Ứ,ứ", "Ữ,ữ", "Ợ,ợ", "Ở,ở", "ĐỒ UỐNG,đồ uống", "MÓN CHÍNH,món chính",
            "TRÁNG MIỆNG,tráng miệng" })
    void lowerMapsCapitalVietnameseLettersToTheirSmallForms(String upper, String expected) {
        String actual = jdbc.queryForObject("SELECT lower(?)", String.class, upper);

        assertThat(actual).isEqualTo(expected);
    }

    @Test
    void namesThatDifferOnlyInCaseAreRejectedInTheSameRestaurant() {
        long restaurantId = approvedRestaurant(1);
        insert(restaurantId, "Món chính");

        for (String duplicate : List.of("MÓN CHÍNH", "món chính", "Món Chính", "mÓN cHÍNH")) {
            assertThatThrownBy(() -> insert(restaurantId, duplicate)).as(duplicate)
                    .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining(INDEX);
        }
        assertThat(count(restaurantId)).isEqualTo(1);
    }

    @Test
    void capitalAccentedLettersAreFoldedByTheIndex() {
        long restaurantId = approvedRestaurant(1);
        insert(restaurantId, "Đồ uống");

        assertThatThrownBy(() -> insert(restaurantId, "ĐỒ UỐNG")).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(INDEX);
        insert(restaurantId, "Ế");
        assertThatThrownBy(() -> insert(restaurantId, "ế")).hasMessageContaining(INDEX);
    }

    @Test
    void anUnaccentedNameIsADifferentNameFromTheAccentedOne() {
        long restaurantId = approvedRestaurant(1);
        insert(restaurantId, "Món chính");

        insert(restaurantId, "Mon chinh");

        assertThat(count(restaurantId)).isEqualTo(2);
    }

    @Test
    void theSameNameIsAllowedInAnotherRestaurant() {
        long first = approvedRestaurant(1);
        long second = approvedRestaurant(2);

        insert(first, "Món chính");
        insert(second, "Món chính");
        insert(second, "Đồ uống");

        assertThat(count(first)).isEqualTo(1);
        assertThat(count(second)).isEqualTo(2);
    }

    @Test
    void theDecomposedNfdFormIsNotFoldedByTheSqlIndexSoTheApplicationNormalisesToNfc() {
        long restaurantId = approvedRestaurant(1);
        String nfc = "Món chính";
        String nfd = Normalizer.normalize(nfc, Normalizer.Form.NFD);
        assertThat(nfd).isNotEqualTo(nfc);

        insert(restaurantId, nfc);
        // Ở tầng SQL thuần hai dạng là hai tên khác nhau: chỉ mục không chặn (đó là lý do mã chuẩn hóa NFC, D19)
        insert(restaurantId, nfd);

        assertThat(count(restaurantId)).isEqualTo(2);
    }

    @Test
    void theOriginalCaseSensitiveConstraintOfV1StillExists() {
        long restaurantId = approvedRestaurant(1);
        insert(restaurantId, "Món chính");

        assertThatThrownBy(() -> insert(restaurantId, "Món chính")).hasMessageContaining("uq_menu_categories_name");
    }
}
