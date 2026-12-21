package vn.giaodoan.flashsale.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;

/**
 * Kiểm dữ liệu tạo, sửa, hủy phiên (tasks.md T022; FR-102, FR-104, FR-105; research.md D201): tên 1–100 ký tự sau khi cắt
 * khoảng trắng hai đầu; giờ là chuỗi ISO-8601 CÓ múi giờ (thiếu múi giờ hoặc không phân tích được là lỗi trường, không phải
 * lỗi JSON chung); giờ bắt đầu sau thời điểm của đồng hồ; giờ kết thúc sau giờ bắt đầu; lý do hủy 1–255 ký tự không toàn
 * khoảng trắng. Thuần: không cần Spring.
 */
class SessionValidationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");
    private static final String START = "2026-12-20T05:00:00Z";
    private static final String END = "2026-12-20T06:00:00Z";

    private static List<FieldError> errorsOf(String name, String startAt, String endAt, Integer version,
            boolean versionRequired) {
        try {
            SessionValidator.validate(name, startAt, endAt, version, versionRequired, NOW);
            return List.of();
        } catch (ApiException ex) {
            assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_ERROR);
            return ex.errors();
        }
    }

    private static List<String> fieldsOf(List<FieldError> errors) {
        return errors.stream().map(FieldError::field).toList();
    }

    @Test
    void aValidRequestIsParsedAndTheNameIsTrimmed() {
        SessionValidator.Parsed parsed = SessionValidator.validate("  Flash Sale trưa 12h  ", START, END, null, false, NOW);

        assertThat(parsed.name()).isEqualTo("Flash Sale trưa 12h");
        assertThat(parsed.startAt()).isEqualTo(Instant.parse(START));
        assertThat(parsed.endAt()).isEqualTo(Instant.parse(END));
    }

    @Test
    void aOneHundredCharacterNameIsAcceptedAndOneHundredAndOneIsNot() {
        assertThat(errorsOf("a".repeat(100), START, END, null, false)).isEmpty();
        assertThat(fieldsOf(errorsOf("a".repeat(101), START, END, null, false))).containsExactly("name");
        // khoảng trắng hai đầu không tính vào độ dài
        assertThat(errorsOf(" " + "a".repeat(100) + " ", START, END, null, false)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t"})
    void aBlankNameIsAFieldError(String name) {
        assertThat(fieldsOf(errorsOf(name, START, END, null, false))).containsExactly("name");
    }

    @Test
    void aMissingNameIsAFieldError() {
        assertThat(fieldsOf(errorsOf(null, START, END, null, false))).containsExactly("name");
    }

    @Test
    void aTimeWithAnOffsetIsAcceptedAndStoredAsUtc() {
        SessionValidator.Parsed parsed = SessionValidator.validate("Phiên", "2026-12-20T12:00:00+07:00",
                "2026-12-20T13:00:00+07:00", null, false, NOW);

        assertThat(parsed.startAt()).isEqualTo(Instant.parse("2026-12-20T05:00:00Z"));
        assertThat(parsed.endAt()).isEqualTo(Instant.parse("2026-12-20T06:00:00Z"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-20T12:00:00", "2026-12-20", "20/12/2026 12:00", "không phải giờ", "", " ",
            "2026-12-20T12:00:00+25:00"})
    void aStartWithoutAZoneOrNotParsableIsAFieldErrorOnStartAt(String startAt) {
        assertThat(fieldsOf(errorsOf("Phiên", startAt, END, null, false))).containsExactly("startAt");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-20T13:00:00", "không phải giờ", ""})
    void anEndWithoutAZoneOrNotParsableIsAFieldErrorOnEndAt(String endAt) {
        assertThat(fieldsOf(errorsOf("Phiên", START, endAt, null, false))).containsExactly("endAt");
    }

    @Test
    void missingTimesAreFieldErrorsOnBothFields() {
        assertThat(fieldsOf(errorsOf("Phiên", null, null, null, false))).containsExactly("startAt", "endAt");
    }

    @Test
    void theStartMustBeAfterTheClockNotEqualOrBefore() {
        assertThat(fieldsOf(errorsOf("Phiên", NOW.toString(), "2026-12-18T01:00:00Z", null, false)))
                .containsExactly("startAt");
        assertThat(fieldsOf(errorsOf("Phiên", "2026-12-17T23:59:59Z", "2026-12-18T01:00:00Z", null, false)))
                .containsExactly("startAt");
        assertThat(errorsOf("Phiên", NOW.plusMillis(1).toString(), "2026-12-18T01:00:00Z", null, false)).isEmpty();
    }

    @Test
    void theEndMustBeAfterTheStartNotEqualOrBefore() {
        assertThat(fieldsOf(errorsOf("Phiên", START, START, null, false))).containsExactly("endAt");
        assertThat(fieldsOf(errorsOf("Phiên", START, "2026-12-20T04:59:59Z", null, false))).containsExactly("endAt");
    }

    @Test
    void everyWrongFieldIsReportedAtOnce() {
        assertThat(fieldsOf(errorsOf(" ", "2026-12-17T00:00:00Z", "2026-12-16T00:00:00Z", null, false)))
                .containsExactly("name", "startAt", "endAt");
    }

    @Test
    void theVersionIsRequiredOnlyWhenAskedFor() {
        assertThat(fieldsOf(errorsOf("Phiên", START, END, null, true))).containsExactly("version");
        assertThat(errorsOf("Phiên", START, END, 3, true)).isEmpty();
        assertThat(fieldsOf(errorsOf("Phiên", START, END, -1, true))).containsExactly("version");
    }

    // ----- lý do hủy -----

    @Test
    void aCancelReasonIsOneToTwoHundredFiftyFiveCharactersAndNotBlank() {
        assertThat(SessionValidator.validateReason("  Trùng sự kiện khác  ")).isEqualTo("Trùng sự kiện khác");
        assertThat(SessionValidator.validateReason("a".repeat(255))).hasSize(255);
        for (String bad : new String[] {null, "", "   ", "\t", "a".repeat(256)}) {
            assertThatThrownBy(() -> SessionValidator.validateReason(bad))
                    .isInstanceOf(ApiException.class)
                    .satisfies(ex -> assertThat(((ApiException) ex).errors()).extracting(FieldError::field)
                            .containsExactly("reason"));
        }
    }
}
