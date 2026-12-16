package vn.giaodoan.payment.mock;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.MediaType;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.payment.security.CurrentUser;
import vn.giaodoan.payment.web.FieldChecks;

/**
 * {@code POST /payments/orders/{orderId}/mock-result} (tính năng 012, FR-572; research.md D161, D162; contracts/
 * payment-api-delta.md mục 2): trang Mock của giao diện báo "thanh toán thành công/thất bại". Nằm dưới {@code /payments/**}
 * nên {@code RoleInterceptor} (và luật của Gateway) đã đòi vai trò {@code CUSTOMER}; không sửa hai chỗ đó. Chỉ tồn tại khi
 * {@code app.payment.provider=mock} ({@link ConditionalOnMockPayment}); ở chế độ {@code vnpay} đường này trả {@code 404}.
 *
 * <p>Thân JSON được đọc và kiểm ngay trong lớp này (cùng cách với {@code PaymentController}) để mọi lỗi đi qua phong bì lỗi
 * chung: không có thân, không phải JSON hoặc {@code outcome} sai → {@code 400 VALIDATION_ERROR}; sai {@code Content-Type} →
 * {@code 415}. Đường không nhận mã giao dịch hay tham số {@code vnp_*} từ client.
 */
@RestController
@ConditionalOnMockPayment
@RequestMapping("/payments/orders")
public class MockPaymentController {

    /** Thân hợp lệ chỉ có một trường ngắn; đọc quá mức này là không hợp lệ (chặn thân khổng lồ). */
    private static final int MAX_BODY_BYTES = 1024;

    private final MockPaymentService service;
    private final JsonMapper jsonMapper;

    public MockPaymentController(MockPaymentService service, JsonMapper jsonMapper) {
        this.service = service;
        this.jsonMapper = jsonMapper;
    }

    @PostMapping("/{orderId}/mock-result")
    public MockResultResponse mockResult(CurrentUser user, @PathVariable long orderId, HttpServletRequest request)
            throws HttpMediaTypeNotSupportedException, IOException {
        if (orderId <= 0) {
            throw FieldChecks.invalid();
        }
        requireJson(request);
        MockResultRequest body = readBody(request);
        return service.complete(user.userId(), orderId, body);
    }

    /** Không phải JSON (hoặc thiếu {@code Content-Type}) thì {@code 415}, mã lỗi {@code VALIDATION_ERROR}. */
    private static void requireJson(HttpServletRequest request) throws HttpMediaTypeNotSupportedException {
        MediaType contentType = null;
        if (request.getContentType() != null) {
            try {
                contentType = MediaType.parseMediaType(request.getContentType());
            } catch (IllegalArgumentException e) {
                // coi như không hỗ trợ
            }
        }
        if (contentType == null || !MediaType.APPLICATION_JSON.isCompatibleWith(contentType)) {
            throw new HttpMediaTypeNotSupportedException(contentType, List.of(MediaType.APPLICATION_JSON));
        }
    }

    private MockResultRequest readBody(HttpServletRequest request) throws IOException {
        byte[] bytes = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length == 0 || bytes.length > MAX_BODY_BYTES) {
            throw FieldChecks.invalid();
        }
        JsonNode root;
        try {
            root = jsonMapper.readTree(bytes);
        } catch (JacksonException e) {
            throw FieldChecks.invalid();
        }
        JsonNode outcome = root == null ? null : root.get("outcome");
        if (root == null || !root.isObject() || outcome == null || !outcome.isString()) {
            throw FieldChecks.invalid();
        }
        MockResultRequest body = new MockResultRequest(outcome.asString());
        if (!body.isValid()) {
            throw FieldChecks.invalid();
        }
        return body;
    }
}
