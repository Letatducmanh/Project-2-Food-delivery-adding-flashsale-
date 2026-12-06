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

        PublicSearchParams withNull = PublicSearchParams.of(0, 20, null, lookup, null, false, null, null);
        PublicSearchParams withNone = PublicSearchParams.of(0, 20, new String[0], lookup, null, false, null, null);

        assertThat(withNull.cuisineId()).isNull();
        assertThat(withNone.cuisineId()).isNull();
        assertThat(lookup.calls).isEmpty();
    }

    @Test
    void anEmptyCuisineIsTheSameAsAbsent() {
        CountingLookup lookup = new CountingLookup();

        PublicSearchParams params = PublicSearchParams.of(0, 20, new String[] {""}, lookup, null, false, null, null);

        assertThat(params.cuisineId()).isNull();
        assertThat(lookup.calls).isEmpty();
    }

    @Test
    void anActiveSlugIsLookedUpOnceAndGivesItsId() {
        CountingLookup lookup = new CountingLookup();

        PublicSearchParams params = PublicSearchParams.of(2, 50, new String[] {"bun-pho-mien"}, lookup, null, false, null, null);

        assertThat(params.cuisineId()).isEqualTo((short) 2);
        assertThat(params.page()).isEqualTo(2);
        assertThat(params.size()).isEqualTo(50);
        assertThat(lookup.calls).containsExactly("bun-pho-mien");
    }

    @Test
    void anUnknownOrInactiveSlugIsAnErrorAtCuisine() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {"khong-co"}, lookup, null, false, null, null));

        assertThat(fieldsOf(errors)).containsExactly("cuisine");
        assertThat(errors.get(0).message()).isEqualTo("Loại hình không tồn tại hoặc đã ngừng dùng");
        assertThat(errors.get(0).message()).isEqualTo(PublicSearchParams.CUISINE_UNKNOWN);
        assertThat(lookup.calls).containsExactly("khong-co");
    }

    @Test
    void severalValuesAreAnErrorAtCuisineEvenWhenAllAreValid() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> two = errorsOf(
                () -> PublicSearchParams.of(0, 20, new String[] {"com", "bun-pho-mien"}, lookup, null, false, null, null));
        assertThat(fieldsOf(two)).containsExactly("cuisine");
        assertThat(two.get(0).message()).isEqualTo("Chỉ được chọn một loại hình")
                .isEqualTo(PublicSearchParams.CUISINE_SEVERAL);
        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {"com", "com"}, lookup, null, false, null, null))))
                .containsExactly("cuisine");
        assertThat(lookup.calls).as("không tra database khi đã biết là sai").isEmpty();
    }

    @Test
    void aCommaIsPartOfTheValueNotASeparator() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(
                () -> PublicSearchParams.of(0, 20, new String[] {"com,bun-pho-mien"}, lookup, null, false, null, null));

        assertThat(fieldsOf(errors)).containsExactly("cuisine");
        assertThat(lookup.calls).containsExactly("com,bun-pho-mien");
    }

    @Test
    void aNulCharacterIsAnErrorAtCuisineAndTheDatabaseIsNeverAsked() {
        CountingLookup lookup = new CountingLookup();

        for (String value : List.of("\u0000", "com\u0000", "\u0000com", "co\u0000m", "\u0000\u0000")) {
            assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {value}, lookup, null, false, null, null))))
                    .as("giá trị chứa U+0000").containsExactly("cuisine");
        }
        assertThat(lookup.calls).isEmpty();
    }

    @Test
    void aNulCharacterIsTheSameErrorAsAnUnknownSlug() {
        CountingLookup lookup = new CountingLookup();

        FieldError unknown = errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {"khong-co"}, lookup, null, false, null, null)).get(0);
        FieldError nul = errorsOf(() -> PublicSearchParams.of(0, 20, new String[] {"com\u0000"}, lookup, null, false, null, null)).get(0);

        assertThat(nul).isEqualTo(unknown);
        assertThat(nul.message()).isEqualTo("Loại hình không tồn tại hoặc đã ngừng dùng");
    }

    // ===== gom lỗi =====

    @Test
    void everyErrorIsCollectedIntoOneResponse() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(() -> PublicSearchParams.of(-1, 101, new String[] {"khong-co"}, lookup, null, false, null, null));

        assertThat(fieldsOf(errors)).containsExactly("cuisine", "page", "size");
        assertThat(errors.get(1).message()).isEqualTo("Số trang phải từ 0 trở lên");
        assertThat(errors.get(2).message()).isEqualTo("Kích thước trang phải từ 1 đến 100");
    }

    @Test
    void aBadCuisineAndABadSizeGiveBothMessages() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(() -> PublicSearchParams.of(0, 101, new String[] {"a\u0000"}, lookup, null, false, null, null));

        assertThat(fieldsOf(errors)).containsExactly("cuisine", "size");
        assertThat(errors.get(1).message()).isEqualTo("Kích thước trang phải từ 1 đến 100");
    }

    @Test
    void pagingRulesAreUnchanged() {
        CountingLookup lookup = new CountingLookup();

        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(-1, 20, null, lookup, null, false, null, null)))).containsExactly("page");
        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 0, null, lookup, null, false, null, null)))).containsExactly("size");
        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 101, null, lookup, null, false, null, null)))).containsExactly("size");
        assertThat(PublicSearchParams.of(0, 1, null, lookup, null, false, null, null).size()).isEqualTo(1);
        assertThat(PublicSearchParams.of(0, 100, null, lookup, null, false, null, null).size()).isEqualTo(100);
        assertThat(PublicSearchParams.of(3, 20, null, lookup, null, false, null, null).offset()).isEqualTo(60);
        assertThat(PublicSearchParams.of(Integer.MAX_VALUE, 100, null, lookup, null, false, null, null).offset())
                .isEqualTo(Integer.MAX_VALUE * 100L);
        assertThat(PublicSearchParams.of(0, 20, null, lookup, null, false, null, null).totalPages(0)).isZero();
        assertThat(PublicSearchParams.of(0, 20, null, lookup, null, false, null, null).totalPages(21)).isEqualTo(2);
    }

    // ===== q (Phase 7) =====

    private static PublicSearchParams withKeyword(String q, boolean required) {
        return PublicSearchParams.of(0, 20, null, new CountingLookup(), q, required, null, null);
    }

    @Test
    void anAbsentKeywordIsFineOnTheRestaurantListAndAnErrorOnTheDishList() {
        for (String q : new String[] {null, "", "   ", " ", String.valueOf((char) 0), String.valueOf((char) 0).repeat(3)}) {
            assertThat(withKeyword(q, false).keyword()).as("danh sách quán, q=[" + q + "]").isNull();
            List<FieldError> errors = errorsOf(() -> withKeyword(q, true));
            assertThat(fieldsOf(errors)).as("danh sách món, q=[" + q + "]").containsExactly("q");
            assertThat(errors.get(0).message()).isEqualTo("Từ khóa là bắt buộc");
        }
    }

    @Test
    void theKeywordIsNormalisedAndKeptWhenItsLengthIsValid() {
        assertThat(withKeyword("  Bún   bò ", false).keyword()).isEqualTo("Bún bò");
        assertThat(withKeyword("bún", true).keyword()).isEqualTo("bún");
        assertThat(withKeyword("ph" + (char) 0 + "o", true).keyword()).isEqualTo("pho");
    }

    @Test
    void theKeywordLengthBoundsAreOneTooShortAndOneHundredFiftyOneTooLong() {
        for (boolean required : new boolean[] {false, true}) {
            assertThat(withKeyword("ab", required).keyword()).isEqualTo("ab");
            assertThat(withKeyword("a".repeat(150), required).keyword()).hasSize(150);
            for (String bad : new String[] {"a", " a ", "a" + (char) 0, "a".repeat(151), "a".repeat(151) + (char) 0}) {
                List<FieldError> errors = errorsOf(() -> withKeyword(bad, required));
                assertThat(fieldsOf(errors)).as("q=[" + bad.length() + " ký tự], bắt buộc=" + required)
                        .containsExactly("q");
                assertThat(errors.get(0).message()).isEqualTo("Từ khóa phải từ 2 đến 150 ký tự");
            }
        }
    }

    @Test
    void keywordErrorsAreCollectedWithCuisineAndPagingErrorsInOneResponse() {
        CountingLookup lookup = new CountingLookup();

        List<FieldError> errors = errorsOf(
                () -> PublicSearchParams.of(-1, 101, new String[] {"khong-co"}, lookup, "a", true, null, null));

        assertThat(fieldsOf(errors)).containsExactly("q", "cuisine", "page", "size");
        assertThat(errors.get(2).message()).isEqualTo("Số trang phải từ 0 trở lên");
        assertThat(errors.get(3).message()).isEqualTo("Kích thước trang phải từ 1 đến 100");
    }

    @Test
    void aValidKeywordWithAnotherBadFieldStillReportsOnlyTheOtherField() {
        List<FieldError> errors = errorsOf(() -> PublicSearchParams.of(0, 0, null, new CountingLookup(), "pho", true, null, null));

        assertThat(fieldsOf(errors)).containsExactly("size");
    }

    @Test
    void theKeywordIsKeptAlongsideTheCuisineId() {
        PublicSearchParams params = PublicSearchParams.of(1, 10, new String[] {"com"}, new CountingLookup(), "pho",
                false, null, null);

        assertThat(params.keyword()).isEqualTo("pho");
        assertThat(params.cuisineId()).isEqualTo((short) 1);
        assertThat(params.page()).isEqualTo(1);
        assertThat(params.size()).isEqualTo(10);
    }

    // ===== minPrice, maxPrice (Phase 8) =====

    private static PublicSearchParams withPrice(String min, String max) {
        return PublicSearchParams.of(0, 20, null, new CountingLookup(), null, false, min, max);
    }

    @Test
    void anAbsentOrEmptyPriceMeansNoLimit() {
        for (String empty : new String[] {null, ""}) {
            PublicSearchParams params = withPrice(empty, empty);
            assertThat(params.minPrice()).isNull();
            assertThat(params.maxPrice()).isNull();
            assertThat(params.hasPriceFilter()).isFalse();
        }
    }

    @Test
    void onlyTheGivenEndIsKept() {
        PublicSearchParams onlyMin = withPrice("20000", null);
        PublicSearchParams onlyMax = withPrice("", "50000");

        assertThat(onlyMin.minPrice()).isEqualTo(20_000L);
        assertThat(onlyMin.maxPrice()).isNull();
        assertThat(onlyMin.hasPriceFilter()).isTrue();
        assertThat(onlyMax.minPrice()).isNull();
        assertThat(onlyMax.maxPrice()).isEqualTo(50_000L);
        assertThat(onlyMax.hasPriceFilter()).isTrue();
    }

    @Test
    void theEffectiveRangeDefaultsToZeroAndLongMaxValue() {
        assertThat(withPrice("20000", null).effectiveMin()).isEqualTo(20_000L);
        assertThat(withPrice("20000", null).effectiveMax()).isEqualTo(Long.MAX_VALUE);
        assertThat(withPrice(null, "50000").effectiveMin()).isZero();
        assertThat(withPrice(null, "50000").effectiveMax()).isEqualTo(50_000L);
    }

    @Test
    void digitsOnlyZeroAndUpToEighteenDigitsAreValid() {
        assertThat(withPrice("0", "0").minPrice()).isZero();
        assertThat(withPrice("0", "0").maxPrice()).isZero();
        assertThat(withPrice("1", "1").hasPriceFilter()).isTrue();
        assertThat(withPrice("007", "0007").minPrice()).isEqualTo(7L);
        assertThat(withPrice("999999999999999999", null).minPrice()).isEqualTo(999_999_999_999_999_999L);
        assertThat(withPrice(null, "999999999999999999").maxPrice()).isEqualTo(999_999_999_999_999_999L);
        assertThat(withPrice("000000000000000001", null).minPrice()).isEqualTo(1L);
    }

    @Test
    void aBadPriceIsAnErrorAtItsOwnField() {
        for (String bad : new String[] {"-1", "-0", "1.5", "1,5", "+5", "abc", "1e3", "0x10", " 5", "5 ", " ", "	",
                "٣", "½", "1000000000000000000", "0000000000000000001", "99999999999999999999", "NaN"}) {
            List<FieldError> min = errorsOf(() -> withPrice(bad, null));
            assertThat(fieldsOf(min)).as("minPrice=[" + bad + "]").containsExactly("minPrice");
            assertThat(min.get(0).message()).isEqualTo("Giá thấp nhất phải là số nguyên từ 0, tối đa 18 chữ số");
            List<FieldError> max = errorsOf(() -> withPrice(null, bad));
            assertThat(fieldsOf(max)).as("maxPrice=[" + bad + "]").containsExactly("maxPrice");
            assertThat(max.get(0).message()).isEqualTo("Giá cao nhất phải là số nguyên từ 0, tối đa 18 chữ số");
        }
    }

    @Test
    void aMaxPriceBelowTheMinPriceIsAnErrorAtMaxPrice() {
        List<FieldError> errors = errorsOf(() -> withPrice("50000", "49999"));

        assertThat(fieldsOf(errors)).containsExactly("maxPrice");
        assertThat(errors.get(0).message()).isEqualTo("Giá cao nhất không được nhỏ hơn giá thấp nhất");
        assertThat(fieldsOf(errorsOf(() -> withPrice("1", "0")))).containsExactly("maxPrice");
        assertThat(fieldsOf(errorsOf(() -> withPrice("999999999999999999", "0")))).containsExactly("maxPrice");
        // Bằng nhau là hợp lệ; một đầu thì không có gì để so sánh
        assertThat(withPrice("50000", "50000").hasPriceFilter()).isTrue();
        assertThat(withPrice("999999999999999999", null).maxPrice()).isNull();
        assertThat(withPrice(null, "0").minPrice()).isNull();
    }

    @Test
    void theRangeOrderIsNotComparedWhenAnEndIsAlreadyBad() {
        assertThat(fieldsOf(errorsOf(() -> withPrice("abc", "1")))).containsExactly("minPrice");
        assertThat(fieldsOf(errorsOf(() -> withPrice("5", "abc")))).containsExactly("maxPrice");
        assertThat(fieldsOf(errorsOf(() -> withPrice("abc", "def")))).containsExactly("minPrice", "maxPrice");
    }

    @Test
    void everyBadFieldIsCollectedInTheContractOrder() {
        List<FieldError> errors = errorsOf(() -> PublicSearchParams.of(-1, 0, new String[] {"khong-co"},
                new CountingLookup(), "a", true, "-1", "abc"));

        assertThat(fieldsOf(errors)).containsExactly("q", "cuisine", "minPrice", "maxPrice", "page", "size");
        assertThat(fieldsOf(errorsOf(() -> PublicSearchParams.of(0, 20, null, new CountingLookup(), null, true, "9",
                "1")))).containsExactly("q", "maxPrice");
    }

    @Test
    void thePriceDoesNotChangeTheOtherParameters() {
        PublicSearchParams params = PublicSearchParams.of(2, 30, new String[] {"com"}, new CountingLookup(), "pho",
                false, "1000", "2000");

        assertThat(params.page()).isEqualTo(2);
        assertThat(params.size()).isEqualTo(30);
        assertThat(params.cuisineId()).isEqualTo((short) 1);
        assertThat(params.keyword()).isEqualTo("pho");
        assertThat(params.minPrice()).isEqualTo(1000L);
        assertThat(params.maxPrice()).isEqualTo(2000L);
    }
}
