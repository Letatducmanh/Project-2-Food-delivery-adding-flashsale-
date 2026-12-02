package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Kiểm tham số của đường danh sách và tìm kiếm công khai (tính năng 006; specs/006-khach-xem-quan/contracts/public-api.md
 * mục 1; research.md D53). Tra loại hình là một hàm truyền vào nên test đếm được số lần gọi database.
 */
class PublicSearchParamsTest {

    private static final Map<String, Short> ACTIVE = Map.of("com", (short) 1, "bun-pho-mien", (short) 2);

    /** Hàm tra slug giả, đếm số lần được gọi. */
    private static final class CountingLookup implements java.util.function.Function<String, Optional<Short>> {
        final List<String> calls = new ArrayList<>();

        @Override
        public Optional<Short> apply(String slug) {
            calls.add(slug);
            return Optional.ofNullable(ACTIVE.get(slug));
        }
    }

    private static List<FieldError> errorsOf(Runnable call) {
        ApiException error = org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, call::run);
        assertThat(error.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
        return error.errors();
    }

    private static List<String> fieldsOf(List<FieldError> errors) {
        return errors.stream().map(FieldError::field).toList();
    }

    // ===== cuisine =====

    @Test
    void anAbsentCuisineMeansNoFilterAndNoLookup() {
        CountingLookup lookup = new CountingLookup();

        PublicSearchParams withNull = PublicSearchParams.of(0, 20, null, lookup);
        PublicSearchParams withNone = PublicSearchParams.of(0, 20, new String[0], lookup);

        assertThat(withNull.cuisineId()).isNull();
        assertThat(withNone.cuisineId()).isNull();
        assertThat(lookup.calls).isEmpty();
    }

    @Test
    void anEmptyCuisineIsTheSameAsAbsent() {
        CountingLookup lookup = new CountingLookup();

        PublicSearchParams params = PublicSearchParams.of(0, 20, new String[] {""}, lookup);

        assertThat(params.cuisineId()).isNull();
        assertThat(lookup.calls).isEmpty();
    }

    @Test
    void anActiveSlugIsLookedUpOnceAndGivesItsId() {
        CountingLookup lookup = new CountingLookup();

        PublicSearchParams params = PublicSearchParams.of(2, 50, new String[] {"bun-pho-mien"}, lookup);

        assertThat(params.cuisineId()).isEqualTo((short) 2);
        assertThat(params.page()).isEqualTo(2);
        assertThat(params.size()).isEqualTo(50);
        assertThat(lookup.calls).containsExactly("bun-pho-mien");
    }

    @Test
    void anUnknownOrInactiveSlugIsAnErrorAtCuisine() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {"khong-co"}, lookup));

        assertThat(fieldsOf(errors)).containsExactly("cuisine");
        assertThat(errors.get(0).message()).isNotBlank();
        assertThat(lookup.calls).containsExactly("khong-co");
    }

    @Test
    void severalValuesAreAnErrorAtCuisineEvenWhenAllAreValid() {
        CountingLookup lookup = new CountingLookup();

        assertThat(fieldsOf(errorsOf(
                () -> PublicSearchParams.of(0, 20, new String[] {"com", "bun-pho-mien"}, lookup))))
                .containsExactly("cuisine");
        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {"com", "com"}, lookup))))
                .containsExactly("cuisine");
        assertThat(lookup.calls).as("không tra database khi đã biết là sai").isEmpty();
    }

    @Test
    void aCommaIsPartOfTheValueNotASeparator() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(
                () -> PublicSearchParams.of(0, 20, new String[] {"com,bun-pho-mien"}, lookup));

        assertThat(fieldsOf(errors)).containsExactly("cuisine");
        assertThat(lookup.calls).containsExactly("com,bun-pho-mien");
    }

    @Test
    void aNulCharacterIsAnErrorAtCuisineAndTheDatabaseIsNeverAsked() {
        CountingLookup lookup = new CountingLookup();

        for (String value : List.of("\u0000", "com\u0000", "\u0000com", "co\u0000m", "\u0000\u0000")) {
            assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {value}, lookup))))
                    .as("giá trị chứa U+0000").containsExactly("cuisine");
        }
        assertThat(lookup.calls).isEmpty();
    }

    @Test
    void aNulCharacterIsTheSameErrorAsAnUnknownSlug() {
        CountingLookup lookup = new CountingLookup();

        FieldError unknown = errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {"khong-co"}, lookup)).get(0);
        FieldError nul = errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {"com\u0000"}, lookup)).get(0);

        assertThat(nul).isEqualTo(unknown);
    }

    // ===== gom lỗi =====

    @Test
    void everyErrorIsCollectedIntoOneResponse() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(() -> PublicSearchParams.of(-1, 101, new String[] {"khong-co"}, lookup));

        assertThat(fieldsOf(errors)).containsExactly("cuisine", "page", "size");
        assertThat(errors.get(1).message()).isEqualTo("Số trang phải từ 0 trở lên");
        assertThat(errors.get(2).message()).isEqualTo("Kích thước trang phải từ 1 đến 100");
    }

    @Test
    void aBadCuisineAndABadSizeGiveBothMessages() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(() -> PublicSearchParams.of(0, 101, new String[] {"a\u0000"}, lookup));

        assertThat(fieldsOf(errors)).containsExactly("cuisine", "size");
        assertThat(errors.get(1).message()).isEqualTo("Kích thước trang phải từ 1 đến 100");
    }

    @Test
    void pagingRulesAreUnchanged() {
        CountingLookup lookup = new CountingLookup();

        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(-1, 20, null, lookup)))).containsExactly("page");
        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 0, null, lookup)))).containsExactly("size");
        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 101, null, lookup)))).containsExactly("size");
        assertThat(PublicSearchParams.of(0, 1, null, lookup).size()).isEqualTo(1);
        assertThat(PublicSearchParams.of(0, 100, null, lookup).size()).isEqualTo(100);
        assertThat(PublicSearchParams.of(3, 20, null, lookup).offset()).isEqualTo(60);
        assertThat(PublicSearchParams.of(Integer.MAX_VALUE, 100, null, lookup).offset())
                .isEqualTo(Integer.MAX_VALUE * 100L);
        assertThat(PublicSearchParams.of(0, 20, null, lookup).totalPages(0)).isZero();
        assertThat(PublicSearchParams.of(0, 20, null, lookup).totalPages(21)).isEqualTo(2);
    }
}
