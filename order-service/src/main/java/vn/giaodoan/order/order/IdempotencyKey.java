package vn.giaodoan.order.order;

import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;
import vn.giaodoan.order.web.FieldError;

/** Header {@code Idempotency-Key} của {@code POST /orders}: 8–64 ký tự {@code [A-Za-z0-9_-]} (research.md D87). */
public final class IdempotencyKey {

    public static final String HEADER = "Idempotency-Key";

    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{8,64}");

    private IdempotencyKey() {
    }

    /** Khóa hợp lệ, hoặc {@code 400 VALIDATION_ERROR} tại trường {@code Idempotency-Key} khi thiếu, rỗng hay sai. */
    public static String parse(String header) {
        if (header == null || !FORMAT.matcher(header).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    List.of(new FieldError(HEADER, "Khóa chống trùng phải gồm 8 đến 64 ký tự chữ, số, '_' hoặc '-'")));
        }
        return header;
    }
}
