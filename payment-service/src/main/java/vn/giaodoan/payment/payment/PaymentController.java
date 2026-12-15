package vn.giaodoan.payment.payment;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.payment.security.CurrentUser;
import vn.giaodoan.payment.web.ApiException;
import vn.giaodoan.payment.web.ClientIp;
import vn.giaodoan.payment.web.ErrorCode;

/**
 * Hai đường của khách (contracts/payment-api.md mục 2, 3): {@code POST /payments/orders/{orderId}/payment-link} và
 * {@code GET /payments/orders/{orderId}}. Danh tính từ {@code X-User-Id} do Gateway gắn; vai trò kiểm ở
 * {@code RoleInterceptor}. Không có {@code @Scheduled}, không có {@code @KafkaListener}.
 */
@RestController
@RequestMapping("/payments/orders")
public class PaymentController {

    private final PaymentLinkService links;
    private final PaymentQueryService queries;

    public PaymentController(PaymentLinkService links, PaymentQueryService queries) {
        this.links = links;
        this.queries = queries;
    }

    /** {@code 201} khi cấp liên kết, {@code 200} khi {@code PREPARING}. */
    @PostMapping("/{orderId}/payment-link")
    public ResponseEntity<PaymentLinkResponse> createLink(CurrentUser user, @PathVariable long orderId,
            HttpServletRequest request) throws HttpMediaTypeNotSupportedException, IOException {
        requirePositive(orderId);
        requireJsonWhenThereIsABody(request);
        PaymentLinkResponse response = links.createLink(user.userId(), orderId, ClientIp.resolve(request));
        return ResponseEntity.status(response.created() ? HttpStatus.CREATED : HttpStatus.OK).body(response);
    }

    @GetMapping("/{orderId}")
    public PaymentView get(CurrentUser user, @PathVariable long orderId) {
        requirePositive(orderId);
        return queries.get(user.userId(), orderId);
    }

    private static void requirePositive(long orderId) {
        if (orderId <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ");
        }
    }

    /**
     * Đường này không nhận thân yêu cầu; nếu khách vẫn gửi thân thì phải là JSON, ngược lại {@code 415} (mã lỗi
     * {@code VALIDATION_ERROR}, giữ mã HTTP 415; payment-api.md mục 1). Không có thân thì không kiểm {@code Content-Type}.
     *
     * <p>"Có thân" nghĩa là đọc được ít nhất một byte từ luồng vào. Không dựa vào {@code Content-Length} hay
     * {@code Transfer-Encoding}: Gateway chuyển một POST không thân thành {@code Transfer-Encoding: chunked} rỗng (phát hiện
     * bởi smoke-011 V2), và đó là "không có thân". Đường này không đọc thân ở nơi nào khác nên byte vừa đọc không cần trả lại.
     */
    private static void requireJsonWhenThereIsABody(HttpServletRequest request)
            throws HttpMediaTypeNotSupportedException, IOException {
        boolean hasBody = request.getInputStream().read() != -1;
        if (!hasBody) {
            return;
        }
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
}
