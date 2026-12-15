package vn.giaodoan.payment.web;

import org.springframework.http.HttpStatus;

/** Lỗi dữ liệu đầu vào chung của các đường quản trị: {@code 400 VALIDATION_ERROR}, thông báo không nêu giá trị người gọi gửi. */
public final class FieldChecks {

    private FieldChecks() {
    }

    public static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ");
    }
}
