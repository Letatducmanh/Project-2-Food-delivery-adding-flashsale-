package vn.giaodoan.payment.manual;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import feign.Feign;
import feign.FeignException;
import feign.Request;
import feign.Retryer;
import feign.Util;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.cloud.openfeign.support.SpringMvcContract;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.gateway.PaymentGatewayException;
import vn.giaodoan.payment.gateway.PaymentUrl;
import vn.giaodoan.payment.gateway.PaymentUrlBuilder;
import vn.giaodoan.payment.gateway.PaymentUrlRequest;
import vn.giaodoan.payment.gateway.RefundCommand;
import vn.giaodoan.payment.gateway.RefundOutcome;
import vn.giaodoan.payment.gateway.TransactionLookup;
import vn.giaodoan.payment.gateway.TransactionStatusResult;
import vn.giaodoan.payment.gateway.VnpayApiClient;
import vn.giaodoan.payment.gateway.VnpayPaymentGateway;
import vn.giaodoan.payment.gateway.VnpaySigner;

/**
 * <b>T126 (thủ công)</b>: thử tay {@code createPaymentUrl}, {@code querydr} và {@code refund} trên sandbox VNPay thật để xác
 * nhận ba giả định chưa kiểm của research.md D145: U1 (số tiền hoàn nhân 100), U2 (HMAC-SHA512, cùng khóa, chuỗi nối
 * {@code |} không mã hóa URL) và U5 (dùng lại {@code vnp_RequestId}).
 *
 * <p><b>Mặc định bị bỏ qua</b>: chỉ chạy khi biến môi trường {@code VNPAY_SANDBOX=1}. Không cần Docker, không cần Spring
 * context: dựng thẳng {@link VnpayPaymentGateway} (THẬT) với {@link VnpayApiClient} OpenFeign đặt giống
 * {@code VnpayFeignConfiguration} (không thử lại, không log, bộ mã hóa và giải mã chuỗi). Gọi từng bước riêng bằng
 * {@code -Dtest=VnpaySandboxManualTest#step1_printPaymentUrl} (hoặc {@code step2_queryTransaction},
 * {@code step3_refund}); cách chạy bằng PowerShell nằm trong báo cáo kèm theo.
 *
 * <p><b>Cấu hình</b> (chỉ từ biến môi trường, không giá trị nào trong tệp): {@code VNPAY_TMN_CODE},
 * {@code VNPAY_HASH_SECRET} (bắt buộc); {@code VNPAY_URL}, {@code VNPAY_API_URL}, {@code VNPAY_RETURN_URL},
 * {@code VNPAY_SERVER_IP} (tùy chọn, cùng mặc định như {@code application.yml}).
 *
 * <p><b>Không bao giờ in</b>: khóa băm, mã đối tác ({@code vnp_TmnCode} đầy đủ), chữ ký ({@code vnp_SecureHash}) và liên kết
 * thanh toán. Chuỗi ký in ra thay {@code vnp_TmnCode} bằng {@code <TmnCode>}. Liên kết thanh toán chỉ được ghi vào
 * {@code target/t126-payment-url.txt} (thư mục {@code target/} không vào Git).
 *
 * <p>Vì {@link VnpayPaymentGateway} chỉ trả kết quả đã gọn (không lộ chuỗi ký, không cho chọn {@code vnp_TransactionType}
 * hay cách nhân số tiền), bước 2 và 3 gọi thêm <b>một lần</b> thẳng {@link VnpayApiClient} + {@link VnpaySigner} bằng cùng
 * thứ tự trường như gateway để in chuỗi ký và mọi trường của phản hồi. Bước 2 sau đó còn gọi gateway thật; bước 3 chỉ gọi
 * gateway thật khi {@code T126_VIA_GATEWAY=1} (tránh gửi lệnh hoàn hai lần).
 */
@EnabledIfEnvironmentVariable(named = "VNPAY_SANDBOX", matches = "1")
class VnpaySandboxManualTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> OBJECT_MAP = new TypeReference<>() {
    };
    private static final Path PAYMENT_URL_FILE = Paths.get("target", "t126-payment-url.txt");
    private static final String ORDER_CODE = "T126";

    // Thứ tự trường ký: sao đúng từ VnpayPaymentGateway (D145). Đổi ở đó thì đổi ở đây.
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

    /** Nguồn biến môi trường; thay được để kiểm chính tệp này mà không cần sandbox thật. */
    static Function<String, String> env = System::getenv;

    // ------------------------------------------------------------------ bước 1

    /** Dựng liên kết thanh toán, ghi ra {@code target/t126-payment-url.txt}, KHÔNG in liên kết. */
    @Test
    void step1_printPaymentUrl() throws IOException {
        Settings settings = Settings.fromEnvironment();
        VnpayPaymentGateway gateway = settings.gateway();

        Instant now = Instant.now(Clock.systemUTC()).truncatedTo(ChronoUnit.SECONDS);
        String createDate = PaymentUrlBuilder.vnpDate(now);
        String txnRef = ORDER_CODE + createDate;
        long amount = amountFromEnvironment();
        String clientIp = optional("T126_CLIENT_IP", "127.0.0.1");
        PaymentUrl url = gateway.createPaymentUrl(
                new PaymentUrlRequest(txnRef, amount, ORDER_CODE, clientIp, now, now.plus(Duration.ofMinutes(15))));

        Files.createDirectories(PAYMENT_URL_FILE.getParent());
        Files.writeString(PAYMENT_URL_FILE, url.url() + System.lineSeparator(), StandardCharsets.UTF_8);

        System.out.println("[T126 bước 1] Đã ghi liên kết thanh toán vào " + PAYMENT_URL_FILE.toAbsolutePath()
                + " (không in ra log). Mở liên kết đó trong trình duyệt, thanh toán bằng thẻ thử của sandbox.");
        System.out.println("[T126 bước 1] T126_TXN_REF=" + txnRef);
        System.out.println("[T126 bước 1] T126_CREATE_DATE=" + createDate + " (yyyyMMddHHmmss, GMT+7)");
        System.out.println("[T126 bước 1] T126_AMOUNT=" + amount + " đồng (liên kết gửi vnp_Amount = " + amount * 100 + ")");
        System.out.println("[T126 bước 1] Hạn liên kết: 15 phút. Sau khi thanh toán, lấy vnp_TransactionNo từ trang kết quả "
                + "hoặc từ bước 2 (querydr). Bước 3 dùng T126_CREATE_DATE làm vnp_TransactionDate (vnp_PayDate chỉ cần khi "
                + "T126_TXN_DATE_SOURCE=pay).");
    }

    // ------------------------------------------------------------------ bước 2

    /** Gọi {@code querydr}: in chuỗi ký (không hash, không khóa) và các trường của phản hồi, rồi gọi gateway thật. */
    @Test
    void step2_queryTransaction() {
        Settings settings = Settings.fromEnvironment();
        String txnRef = required("T126_TXN_REF");
        String createDate = required("T126_CREATE_DATE");

        // (a) Gọi trực tiếp để thấy chuỗi ký và mọi trường của phản hồi
        Map<String, String> request = baseRequest(settings, newRequestId(), "querydr");
        request.put("vnp_TxnRef", txnRef);
        request.put("vnp_OrderInfo", "Truy van giao dich " + ORDER_CODE);
        request.put("vnp_TransactionDate", createDate);
        System.out.println("[T126 bước 2] Gọi querydr trực tiếp (một lần).");
        callAndPrint(settings, request, QUERY_REQUEST, QUERY_RESPONSE);

        // (b) Gọi gateway thật (đường mã chạy thật)
        System.out.println("[T126 bước 2] Gọi VnpayPaymentGateway.queryTransaction (đường mã thật).");
        try {
            TransactionStatusResult result = settings.gateway().queryTransaction(
                    new TransactionLookup(txnRef, null, PaymentUrlBuilder.parseVnpDate(createDate), ORDER_CODE));
            System.out.println("[T126 bước 2] Kết quả gateway: status=" + result.status() + ", responseCode="
                    + result.responseCode() + ", transactionStatus=" + result.transactionStatus() + ", transactionNo="
                    + result.transactionNo() + ", bankCode=" + result.bankCode() + ", amount(đồng)=" + result.amount()
                    + ", payDate=" + result.payDate());
        } catch (PaymentGatewayException e) {
            System.out.println("[T126 bước 2] Gateway ném PaymentGatewayException: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ bước 3

    /**
     * Gọi {@code refund}: in chuỗi ký (không hash, không khóa) và các trường của phản hồi.
     *
     * <p>{@code vnp_TransactionDate} mặc định lấy từ {@code T126_CREATE_DATE} (giống bước 2 và thiết kế: {@code created_at}
     * của giao dịch gốc, data-model.md), cho cả đường gọi trực tiếp lẫn {@code T126_VIA_GATEWAY=1}. Biến tùy chọn
     * {@code T126_TXN_DATE_SOURCE}: {@code create} (mặc định) hoặc {@code pay} (dùng {@code T126_PAY_DATE}, khi đó bắt buộc,
     * để thử trường hợp VNPay đòi ngày thanh toán).
     *
     * <p>Biến khác: {@code T126_TXN_REF}, {@code T126_TXN_NO}, {@code T126_AMOUNT} (đồng), {@code T126_REQUEST_ID},
     * {@code T126_TYPE} ({@code 02} hoàn toàn phần, {@code 03} hoàn một phần; mặc định {@code 02}),
     * {@code T126_AMOUNT_X100} ({@code 1} = nhân 100 như mã chạy thật, mặc định; {@code 0} = gửi số đồng nguyên để thử U1),
     * {@code T126_VIA_GATEWAY=1} (thêm: gọi {@link VnpayPaymentGateway#refund} thật thay cho gọi trực tiếp).
     */
    @Test
    void step3_refund() {
        Settings settings = Settings.fromEnvironment();
        String txnRef = required("T126_TXN_REF");
        String txnNo = required("T126_TXN_NO");
        String dateSource = optional("T126_TXN_DATE_SOURCE", "create");
        if (!dateSource.equals("create") && !dateSource.equals("pay")) {
            throw new IllegalStateException("T126_TXN_DATE_SOURCE phải là create hoặc pay");
        }
        String dateVariable = dateSource.equals("pay") ? "T126_PAY_DATE" : "T126_CREATE_DATE";
        String transactionDate = required(dateVariable);
        System.out.println("[T126 bước 3] vnp_TransactionDate lấy từ " + dateVariable + " (nguồn: " + dateSource + "): "
                + transactionDate);
        long amount = amountFromEnvironment();
        String requestId = required("T126_REQUEST_ID");
        String type = optional("T126_TYPE", "02");
        boolean times100 = !"0".equals(optional("T126_AMOUNT_X100", "1"));
        boolean viaGateway = "1".equals(optional("T126_VIA_GATEWAY", "0"));
        if (!type.equals("02") && !type.equals("03")) {
            throw new IllegalStateException("T126_TYPE phải là 02 hoặc 03");
        }

        if (viaGateway) {
            if (!type.equals("02") || !times100) {
                throw new IllegalStateException(
                        "T126_VIA_GATEWAY=1 chỉ chạy đường mã thật: T126_TYPE=02 và T126_AMOUNT_X100=1 (mặc định)");
            }
            System.out.println("[T126 bước 3] Gọi VnpayPaymentGateway.refund (đường mã thật), một lần, không thử lại.");
            try {
                RefundOutcome outcome = settings.gateway().refund(new RefundCommand(requestId, txnRef, amount, txnNo,
                        PaymentUrlBuilder.parseVnpDate(transactionDate), ORDER_CODE));
                System.out.println("[T126 bước 3] Kết quả gateway: success=" + outcome.success() + ", responseCode="
                        + outcome.responseCode() + ", transactionNo=" + outcome.transactionNo() + ", detail="
                        + outcome.detail());
            } catch (PaymentGatewayException e) {
                System.out.println("[T126 bước 3] Gateway ném PaymentGatewayException: " + e.getMessage());
            }
            return;
        }

        Map<String, String> request = baseRequest(settings, requestId, "refund");
        request.put("vnp_TransactionType", type);
        request.put("vnp_TxnRef", txnRef);
        request.put("vnp_Amount", Long.toString(times100 ? Math.multiplyExact(amount, 100L) : amount));
        request.put("vnp_OrderInfo", "Hoan tien don hang " + ORDER_CODE);
        request.put("vnp_TransactionNo", txnNo);
        request.put("vnp_TransactionDate", transactionDate);
        request.put("vnp_CreateBy", "system");
        System.out.println("[T126 bước 3] Gọi refund trực tiếp (một lần): vnp_TransactionType=" + type + ", vnp_Amount="
                + request.get("vnp_Amount") + (times100 ? " (đồng × 100)" : " (số đồng nguyên, không nhân)")
                + ", vnp_RequestId=" + requestId);
        callAndPrint(settings, request, REFUND_REQUEST, REFUND_RESPONSE);
    }

    // ------------------------------------------------------------------ chi tiết

    /** Cấu hình đọc từ biến môi trường và các đối tượng dựng từ đó. */
    private record Settings(PaymentProperties properties, VnpayApiClient client) {

        static Settings fromEnvironment() {
            PaymentProperties.Vnpay vnpay = new PaymentProperties.Vnpay(required("VNPAY_TMN_CODE"),
                    required("VNPAY_HASH_SECRET"),
                    optional("VNPAY_URL", "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html"),
                    optional("VNPAY_API_URL", "https://sandbox.vnpayment.vn/merchant_webapi/api/transaction"),
                    optional("VNPAY_RETURN_URL", "http://localhost:5173/thanh-toan/ket-qua"),
                    optional("VNPAY_SERVER_IP", "127.0.0.1"), "other");
            PaymentProperties properties = new PaymentProperties(PaymentProperties.Provider.VNPAY, vnpay,
                    new PaymentProperties.Mock("https://mock.vnpay.invalid/paymentv2/vpcpay.html", "accept", "unknown"),
                    new PaymentProperties.Link(Duration.ofSeconds(2)));
            // Giống VnpayFeignConfiguration: không thử lại, không log, bộ mã hóa/giải mã chuỗi, hạn chờ 5 giây nối và 20 giây đọc
            VnpayApiClient client = Feign.builder()
                    .contract(new SpringMvcContract())
                    .retryer(Retryer.NEVER_RETRY)
                    .logLevel(feign.Logger.Level.NONE)
                    .options(new Request.Options(Duration.ofSeconds(5), Duration.ofSeconds(20), false))
                    .encoder((object, bodyType, template) -> template.body(String.valueOf(object)))
                    .decoder((response, type) -> {
                        if (response.body() == null) {
                            return null;
                        }
                        try (java.io.Reader reader = response.body().asReader(StandardCharsets.UTF_8)) {
                            return Util.toString(reader);
                        }
                    })
                    .target(VnpayApiClient.class, vnpay.apiUrl());
            return new Settings(properties, client);
        }

        VnpayPaymentGateway gateway() {
            return new VnpayPaymentGateway(properties, client, Clock.systemUTC());
        }

        String tmnCode() {
            return properties.vnpay().tmnCode();
        }

        String secret() {
            return properties.vnpay().hashSecret();
        }
    }

    private static Map<String, String> baseRequest(Settings settings, String requestId, String command) {
        Map<String, String> request = new LinkedHashMap<>();
        request.put("vnp_RequestId", requestId);
        request.put("vnp_Version", "2.1.0");
        request.put("vnp_Command", command);
        request.put("vnp_TmnCode", settings.tmnCode());
        request.put("vnp_CreateDate", PaymentUrlBuilder.vnpDate(Instant.now(Clock.systemUTC())));
        request.put("vnp_IpAddr", settings.properties().vnpay().serverIp());
        return request;
    }

    /** Ký, in chuỗi ký, gọi một lần, kiểm chữ ký phản hồi, in chuỗi ký phản hồi và các trường (đã che). */
    private static void callAndPrint(Settings settings, Map<String, String> request, List<String> requestOrder,
            List<String> responseOrder) {
        String secret = settings.secret();
        System.out.println("[T126] Chuỗi ký của yêu cầu (trước khi băm; vnp_TmnCode che thành <TmnCode>): "
                + signingString(settings, request, requestOrder));
        request.put("vnp_SecureHash", VnpaySigner.signPipe(values(request, requestOrder), secret));

        String body;
        try {
            body = settings.client().post(JSON.writeValueAsString(request));
        } catch (FeignException e) {
            System.out.println("[T126] API trả HTTP " + e.status() + ". Thân (đã che mã đối tác): "
                    + abbreviate(mask(settings, e.contentUTF8())));
            throw new AssertionError("API trả HTTP " + e.status());
        } catch (RuntimeException e) {
            throw new AssertionError("Không gọi được API (" + e.getClass().getSimpleName() + ")");
        }

        Map<String, String> response = parse(settings, body);
        boolean signatureValid = VnpaySigner.verifyPipe(values(response, responseOrder), response.get("vnp_SecureHash"),
                secret);
        System.out.println("[T126] Chuỗi ký của phản hồi (vnp_TmnCode che): " + signingString(settings, response, responseOrder));
        System.out.println("[T126] Chữ ký phản hồi khớp bản tính lại bằng thứ tự trường của D145: " + signatureValid);
        response.forEach((name, value) -> {
            if (!"vnp_SecureHash".equals(name)) {
                System.out.println("[T126]   " + name + " = " + (value == null ? "(null)"
                        : "vnp_TmnCode".equals(name) ? "<TmnCode>" : mask(settings, value)));
            }
        });
        System.out.println("[T126]   vnp_SecureHash = (không in)");
    }

    private static String signingString(Settings settings, Map<String, String> fields, List<String> order) {
        List<String> shown = new ArrayList<>(order.size());
        for (String name : order) {
            String value = fields.get(name);
            shown.add("vnp_TmnCode".equals(name) && value != null ? "<TmnCode>" : value);
        }
        return VnpaySigner.pipeString(shown);
    }

    private static List<String> values(Map<String, String> fields, List<String> order) {
        List<String> values = new ArrayList<>(order.size());
        for (String name : order) {
            values.add(fields.get(name));
        }
        return values;
    }

    private static Map<String, String> parse(Settings settings, String body) {
        Map<String, Object> raw;
        try {
            raw = JSON.readValue(body, OBJECT_MAP);
        } catch (RuntimeException e) {
            System.out.println("[T126] Phản hồi không phải JSON. Thân (đã che mã đối tác): " + abbreviate(mask(settings, body)));
            throw new AssertionError("Phản hồi không phải JSON");
        }
        Map<String, String> response = new LinkedHashMap<>();
        if (raw != null) {
            raw.forEach((name, value) -> response.put(name, value == null ? null : String.valueOf(value)));
        }
        return response;
    }

    /** Che mã đối tác và khóa nếu lỡ xuất hiện trong văn bản sắp in. */
    private static String mask(Settings settings, String text) {
        if (text == null) {
            return null;
        }
        String masked = text;
        for (String secret : List.of(settings.tmnCode(), settings.secret())) {
            if (secret != null && !secret.isBlank()) {
                masked = masked.replace(secret, "***");
            }
        }
        return masked;
    }

    private static String abbreviate(String text) {
        return text != null && text.length() > 600 ? text.substring(0, 600) + "…" : text;
    }

    private static String newRequestId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static long amountFromEnvironment() {
        String value = optional("T126_AMOUNT", "10000");
        try {
            long amount = Long.parseLong(value.strip());
            if (amount <= 0) {
                throw new IllegalStateException("T126_AMOUNT phải > 0 (đồng)");
            }
            return amount;
        } catch (NumberFormatException e) {
            throw new IllegalStateException("T126_AMOUNT phải là số nguyên (đồng)");
        }
    }

    private static String required(String name) {
        String value = env.apply(name);
        if (value == null || value.isBlank()) {
            // Chỉ nêu TÊN biến, không giá trị
            throw new IllegalStateException("Thiếu biến môi trường " + name);
        }
        return value.strip();
    }

    private static String optional(String name, String fallback) {
        String value = env.apply(name);
        return value == null || value.isBlank() ? fallback : value.strip();
    }
}
