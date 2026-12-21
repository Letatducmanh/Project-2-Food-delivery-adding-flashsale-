package vn.giaodoan.flashsale.session;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;

/**
 * Kiểm dữ liệu tạo, sửa và hủy phiên (FR-102, FR-104, FR-105; research.md D201). Thuần, không phụ thuộc Spring. Giờ nhận là
 * CHUỖI ISO-8601 có múi giờ (thiếu múi giờ hoặc không phân tích được là lỗi tại đúng trường, không phải lỗi JSON chung),
 * lưu UTC. Mọi trường sai được báo cùng lúc, theo thứ tự {@code name}, {@code startAt}, {@code endAt}, {@code version}.
 */
public final class SessionValidator {

    static final int NAME_MAX = 100;
    static final int REASON_MAX = 255;

    private SessionValidator() {
    }

    /** Dữ liệu đã kiểm và chuẩn hóa ({@code version} là {@code null} khi không đòi). */
    public record Parsed(String name, Instant startAt, Instant endAt, Integer version) {
    }

    /**
     * @param versionRequired {@code true} khi sửa hoặc hủy (số phiên bản của yêu cầu là bắt buộc)
     * @param now             thời điểm của đồng hồ service: giờ bắt đầu phải SAU thời điểm này
     */
    public static Parsed validate(String name, String startAt, String endAt, Integer version, boolean versionRequired,
            Instant now) {
        List<FieldError> errors = new ArrayList<>();

        String trimmedName = name == null ? "" : name.strip();
        int nameLength = trimmedName.codePointCount(0, trimmedName.length());
        if (nameLength < 1 || nameLength > NAME_MAX) {
            errors.add(new FieldError("name", "Tên phiên phải từ 1 đến " + NAME_MAX + " ký tự"));
        }

        Instant start = parseTime(startAt);
        if (start == null) {
            errors.add(new FieldError("startAt", "Giờ bắt đầu phải theo ISO-8601 và có múi giờ"));
        } else if (!start.isAfter(now)) {
            errors.add(new FieldError("startAt", "Giờ bắt đầu phải ở tương lai"));
        }

        Instant end = parseTime(endAt);
        if (end == null) {
            errors.add(new FieldError("endAt", "Giờ kết thúc phải theo ISO-8601 và có múi giờ"));
        } else if (start != null && !end.isAfter(start)) {
            errors.add(new FieldError("endAt", "Giờ kết thúc phải sau giờ bắt đầu"));
        }

        if (versionRequired) {
            if (version == null) {
                errors.add(new FieldError("version", "Số phiên bản là bắt buộc"));
            } else if (version < 0) {
                errors.add(new FieldError("version", "Số phiên bản không hợp lệ"));
            }
        }

        if (!errors.isEmpty()) {
            throw invalid(errors);
        }
        return new Parsed(trimmedName, start, end, version);
    }

    /** Lý do hủy: 1–255 ký tự, không toàn khoảng trắng; trả lý do đã cắt khoảng trắng hai đầu. */
    public static String validateReason(String reason) {
        String trimmed = reason == null ? "" : reason.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length < 1 || length > REASON_MAX) {
            throw invalid(List.of(new FieldError("reason", "Lý do hủy phải từ 1 đến " + REASON_MAX + " ký tự")));
        }
        return trimmed;
    }

    /** Số phiên bản của yêu cầu hủy: bắt buộc, không âm. Gộp lỗi {@code reason} và {@code version} thành một phản hồi. */
    public static void validateCancel(String reason, Integer version) {
        List<FieldError> errors = new ArrayList<>();
        String trimmed = reason == null ? "" : reason.strip();
        int length = trimmed.codePointCount(0, trimmed.length());
        if (length < 1 || length > REASON_MAX) {
            errors.add(new FieldError("reason", "Lý do hủy phải từ 1 đến " + REASON_MAX + " ký tự"));
        }
        if (version == null) {
            errors.add(new FieldError("version", "Số phiên bản là bắt buộc"));
        } else if (version < 0) {
            errors.add(new FieldError("version", "Số phiên bản không hợp lệ"));
        }
        if (!errors.isEmpty()) {
            throw invalid(errors);
        }
    }

    private static Instant parseTime(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value.strip()).toInstant();
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static ApiException invalid(List<FieldError> errors) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
    }
}
