package vn.giaodoan.payment.gateway;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Lời gọi tới API hoàn tiền và truy vấn của cổng VNPay (research.md D145, D147): {@code POST api-url} với JSON. OpenFeign
 * là HTTP client duy nhất của backend; đây là cổng thanh toán <b>bên ngoài</b>, không phải service nội bộ. Thân yêu cầu và
 * phản hồi là chuỗi JSON để {@link VnpayPaymentGateway} tự dựng, ký và kiểm chữ ký (không phụ thuộc bộ mã hóa của Spring).
 * Không thử lại, không log: xem {@link VnpayFeignConfiguration}.
 */
@FeignClient(name = "vnpay-api", url = "${app.payment.vnpay.api-url}", configuration = VnpayFeignConfiguration.class)
public interface VnpayApiClient {

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    String post(@RequestBody String json);
}
