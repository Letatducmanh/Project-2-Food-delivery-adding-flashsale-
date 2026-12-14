package vn.giaodoan.payment.gateway;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import feign.FeignException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.payment.config.PaymentProperties;

/**
 * Cổng VNPay thật (research.md D145, D147, D148), dùng khi {@code app.payment.provider=vnpay}.
 *
 * <ul>
 *   <li>{@link #createPaymentUrl}: thuần, dùng chung bộ dựng với Mock (chỉ khác địa chỉ gốc {@code pay-url}).</li>
 *   <li>{@link #refund} và {@link #queryTransaction}: {@code POST api-url} qua {@link VnpayApiClient}; yêu cầu ký bằng
 *       chuỗi nối {@code |} theo đúng thứ tự trường ở D145; phản hồi phải đúng chữ ký, sai thì ném
 *       {@link PaymentGatewayException} và không trả kết quả. Phản hồi lỗi không chữ ký thì ngoại lệ mang mã đó.</li>
 * </ul>
 *
 * <p><b>Chưa tính là xong thật cho tới khi sinh viên xác nhận T126:</b> U1 (số tiền hoàn nhân 100, gói ở
 * {@link #toVnpAmount}), U2 (HMAC-SHA512, cùng khóa, chuỗi nối {@code |} không mã hóa URL) và U5 (dùng lại
 * {@code vnp_RequestId}). Mock và mọi phần khác không bị chặn.
 *
 * <p>Thông báo lỗi chỉ chứa mã HTTP, tên lớp lỗi hoặc mã phản hồi, không địa chỉ, khóa hay thông điệp thô (D146).
 */
@Component
@ConditionalOnProperty(prefix = "app.payment", name = "provider", havingValue = "vnpay")
public class VnpayPaymentGateway implements PaymentGateway {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> OBJECT_MAP = new TypeReference<>() {
    };
    private static final String VERSION = "2.1.0";
    private static final String CREATE_BY = "system";
    private static final Pattern RESPONSE_CODE = Pattern.compile("[0-9]{2}");

    private static final List<String> REFUND_REQUEST = List.of("vnp_RequestId", "vnp_Version", "vnp_Command", "vnp_TmnCode",
            "vnp_TransactionType", "vnp_TxnRef", "vnp_Amount", "vnp_TransactionNo", "vnp_TransactionDate", "vnp_CreateBy",
            "vnp_CreateDate", "vnp_IpAddr", "vnp_OrderInfo");
    private static final List<String> QUERY_REQUEST = List.of("vnp_RequestId", "vnp_Version", "vnp_Command", "vnp_TmnCode",
            "vnp_TxnRef", "vnp_TransactionDate", "vnp_CreateDate", "vnp_IpAddr", "vnp_OrderInfo");
    private static final List<String> REFUND_RESPONSE = List.of("vnp_ResponseId", "vnp_Command", "vnp_ResponseCode",
            "vnp_Message", "vnp_TmnCode", "vnp_TxnRef", "vnp_Amount", "vnp_BankCode", "vnp_PayDate", "vnp_TransactionNo",
            "vnp_TransactionType", "vnp_TransactionStatus", "vnp_OrderInfo");
    private static final List<String> QUERY_RESPONSE = List.of("vnp_ResponseId", "vnp_Command", "vnp_ResponseCode",
            "vnp_Message", "vnp_TmnCode", "vnp_TxnRef", "vnp_Amount", "vnp_BankCode", "vnp_PayDate", "vnp_TransactionNo",
            "vnp_TransactionType", "vnp_TransactionStatus", "vnp_OrderInfo", "vnp_PromotionCode", "vnp_PromotionAmount");

    private final PaymentProperties properties;
    private final VnpayApiClient client;
    private final Clock clock;

    public VnpayPaymentGateway(PaymentProperties properties, VnpayApiClient client, Clock clock) {
        this.properties = properties;
        this.client = client;
        this.clock = clock;
    }

    @Override
    public PaymentUrl createPaymentUrl(PaymentUrlRequest request) {
        PaymentProperties.Vnpay vnpay = properties.vnpay();
        return new PaymentUrl(
                PaymentUrlBuilder.build(vnpay.payUrl(), vnpay.tmnCode(), vnpay, vnpay.hashSecret(), request));
    }

    @Override
    public RefundOutcome refund(RefundCommand command) {
        Map<String, String> request = baseRequest(command.requestId(), "refund");
        request.put("vnp_TransactionType", "02");
        request.put("vnp_TxnRef", command.txnRef());
        request.put("vnp_Amount", toVnpAmount(command.amount()));
        request.put("vnp_OrderInfo", "Hoan tien don hang " + command.orderCode());
        request.put("vnp_TransactionNo", command.transactionNo());
        request.put("vnp_TransactionDate", PaymentUrlBuilder.vnpDate(command.transactionDate()));
        request.put("vnp_CreateBy", CREATE_BY);

        Map<String, String> response = call(request, REFUND_REQUEST, REFUND_RESPONSE);

        String code = response.get("vnp_ResponseCode");
        if ("00".equals(code)) {
            return new RefundOutcome(true, code, response.get("vnp_TransactionNo"), null);
        }
        return new RefundOutcome(false, code, null, "vnp_ResponseCode " + code);
    }

    @Override
    public TransactionStatusResult queryTransaction(TransactionLookup lookup) {
        Map<String, String> request = baseRequest(newRequestId(), "querydr");
        request.put("vnp_TxnRef", lookup.txnRef());
        request.put("vnp_OrderInfo", "Truy van giao dich " + lookup.orderCode());
        request.put("vnp_TransactionDate", PaymentUrlBuilder.vnpDate(lookup.transactionDate()));

        Map<String, String> response = call(request, QUERY_REQUEST, QUERY_RESPONSE);

        String code = response.get("vnp_ResponseCode");
        if ("91".equals(code)) {
            return new TransactionStatusResult(TransactionStatusResult.Status.NOT_FOUND, code, null, null, null, null,
                    null);
        }
        if (!"00".equals(code)) {
            throw new PaymentGatewayException("querydr trả vnp_ResponseCode " + code);
        }
        String transactionStatus = response.get("vnp_TransactionStatus");
        TransactionStatusResult.Status status = switch (transactionStatus == null ? "" : transactionStatus) {
            case "00" -> TransactionStatusResult.Status.PAID;
            case "01" -> TransactionStatusResult.Status.PENDING;
            default -> TransactionStatusResult.Status.FAILED;
        };
        return new TransactionStatusResult(status, code, transactionStatus, response.get("vnp_TransactionNo"),
                response.get("vnp_BankCode"), fromVnpAmount(response.get("vnp_Amount")),
                PaymentUrlBuilder.parseVnpDate(response.get("vnp_PayDate")));
    }

    // ------------------------------------------------------------------ chi tiết

    /**
     * Đổi đồng sang đơn vị gửi cổng. Một hàm duy nhất (D145 U1): phần hoàn tiền của tài liệu không nêu nhân 100, mặc định
     * nhân 100 theo quy ước chung; sửa ở đây nếu T126 cho kết quả khác.
     */
    static String toVnpAmount(long dong) {
        return Long.toString(Math.multiplyExact(dong, 100L));
    }

    private static Long fromVnpAmount(String vnpAmount) {
        if (vnpAmount == null || vnpAmount.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(vnpAmount.strip()) / 100;
        } catch (NumberFormatException e) {
            throw new PaymentGatewayException("vnp_Amount của phản hồi không phải số");
        }
    }

    private static String newRequestId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private Map<String, String> baseRequest(String requestId, String command) {
        PaymentProperties.Vnpay vnpay = properties.vnpay();
        Map<String, String> request = new LinkedHashMap<>();
        request.put("vnp_RequestId", requestId);
        request.put("vnp_Version", VERSION);
        request.put("vnp_Command", command);
        request.put("vnp_TmnCode", vnpay.tmnCode());
        request.put("vnp_CreateDate", PaymentUrlBuilder.vnpDate(Instant.now(clock)));
        request.put("vnp_IpAddr", vnpay.serverIp());
        return request;
    }

    /** Ký yêu cầu, gọi API, kiểm chữ ký phản hồi. Mọi lỗi hạ tầng thành {@link PaymentGatewayException} an toàn. */
    private Map<String, String> call(Map<String, String> request, List<String> requestOrder, List<String> responseOrder) {
        String secret = properties.vnpay().hashSecret();
        request.put("vnp_SecureHash", VnpaySigner.signPipe(values(request, requestOrder), secret));

        String body;
        try {
            body = client.post(JSON.writeValueAsString(request));
        } catch (FeignException e) {
            throw new PaymentGatewayException(e.status() > 0 ? "Cổng thanh toán trả HTTP " + e.status()
                    : "Không gọi được cổng thanh toán (" + e.getClass().getSimpleName() + ")");
        } catch (RuntimeException e) {
            throw new PaymentGatewayException("Không gọi được cổng thanh toán (" + e.getClass().getSimpleName() + ")");
        }

        Map<String, String> response = parse(body);
        String signature = response.get("vnp_SecureHash");
        if (signature == null || signature.isBlank()) {
            // Cổng trả lỗi chung không ký (sandbox: {"vnp_ResponseCode":"99",...}): giữ mã gốc. Chỉ chép mã đúng dạng hai
            // chữ số; "00" không ký thì không bao giờ là thành công, rơi xuống lỗi chữ ký
            String code = response.get("vnp_ResponseCode");
            if (code != null && RESPONSE_CODE.matcher(code).matches() && !"00".equals(code)) {
                throw PaymentGatewayException.withResponseCode(code);
            }
        }
        if (!VnpaySigner.verifyPipe(values(response, responseOrder), signature, secret)) {
            throw new PaymentGatewayException("Phản hồi của cổng thanh toán sai chữ ký");
        }
        return response;
    }

    private static List<String> values(Map<String, String> fields, List<String> order) {
        List<String> values = new ArrayList<>(order.size());
        for (String name : order) {
            values.add(fields.get(name));
        }
        return values;
    }

    private static Map<String, String> parse(String body) {
        Map<String, Object> raw;
        try {
            raw = JSON.readValue(body, OBJECT_MAP);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new PaymentGatewayException("Phản hồi của cổng thanh toán không phải JSON");
        }
        if (raw == null) {
            throw new PaymentGatewayException("Phản hồi của cổng thanh toán rỗng");
        }
        Map<String, String> response = new LinkedHashMap<>();
        raw.forEach((name, value) -> response.put(name, value == null ? null : String.valueOf(value)));
        return response;
    }
}
