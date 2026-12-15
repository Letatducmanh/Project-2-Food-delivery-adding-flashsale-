package vn.giaodoan.payment.ipn;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /vnpay/ipn} (ngoài: {@code /api/payment-service/vnpay/ipn}), công khai, chỉ chữ ký VNPay bảo vệ (D148). Tham số
 * đọc từ {@code getParameterMap()} nên đã giải mã %; luôn trả HTTP 200 và JSON {@code {RspCode, Message}}. KHÔNG có xử lý nào
 * cho {@code /vnpay/return}: trình duyệt về thẳng trang kết quả của frontend và chỉ hỏi trạng thái (FR-136).
 */
@RestController
public class VnpayIpnController {

    private final VnpayIpnService service;

    public VnpayIpnController(VnpayIpnService service) {
        this.service = service;
    }

    @GetMapping("/vnpay/ipn")
    public IpnResponse ipn(HttpServletRequest request) {
        Map<String, String> params = new LinkedHashMap<>();
        request.getParameterMap().forEach((name, values) -> {
            if (values != null && values.length > 0) {
                params.put(name, values[0]);
            }
        });
        return service.process(params);
    }
}
