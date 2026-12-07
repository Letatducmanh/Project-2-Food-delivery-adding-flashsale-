package vn.giaodoan.order.order;

import org.springframework.http.HttpStatus;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/** Quá 9999 đơn trong một ngày: {@code 503 ORDER_CODE_EXHAUSTED} (research.md D86). */
public class OrderCodeExhaustedException extends ApiException {

    public OrderCodeExhaustedException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.ORDER_CODE_EXHAUSTED, "Hệ thống tạm ngưng nhận đơn trong ngày");
    }
}
