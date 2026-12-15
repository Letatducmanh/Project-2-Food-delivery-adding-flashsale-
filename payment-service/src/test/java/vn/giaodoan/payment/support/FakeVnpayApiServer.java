package vn.giaodoan.payment.support;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Máy chủ giả đóng vai API hoàn tiền và truy vấn của VNPay (research.md D145, D159; mẫu {@code FakeRestaurantServer}):
 * {@link HttpServer} của JDK, không thêm thư viện. Nhận {@code POST} JSON ở mọi đường dẫn bắt đầu bằng {@code /transaction},
 * ghi lại yêu cầu và kiểm chữ ký yêu cầu theo chuỗi nối {@code |} của D145 bằng bản cài đặt HMAC-SHA512 <b>viết riêng ở
 * đây</b> (không gọi mã đang kiểm), rồi trả phản hồi ký bằng cùng khóa.
 *
 * <p>Test điều khiển: mã phản hồi API ({@link #responseCode}), trạng thái giao dịch của {@code querydr}
 * ({@link #transactionStatus}), ký sai hoặc bỏ chữ ký phản hồi, mã HTTP ép, độ trễ, tắt hẳn rồi bật lại trên cùng cổng.
 * Khóa do test truyền vào (sinh ngẫu nhiên lúc chạy).
 */
public final class FakeVnpayApiServer {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, String>> STRING_MAP = new TypeReference<>() {
    };

    /** Thứ tự trường ký của yêu cầu {@code refund} (D145). */
    static final List<String> REFUND_REQUEST_FIELDS = List.of("vnp_RequestId", "vnp_Version", "vnp_Command", "vnp_TmnCode",
            "vnp_TransactionType", "vnp_TxnRef", "vnp_Amount", "vnp_TransactionNo", "vnp_TransactionDate", "vnp_CreateBy",
            "vnp_CreateDate", "vnp_IpAddr", "vnp_OrderInfo");
    /** Thứ tự trường ký của yêu cầu {@code querydr} (D145). */
    static final List<String> QUERY_REQUEST_FIELDS = List.of("vnp_RequestId", "vnp_Version", "vnp_Command", "vnp_TmnCode",
            "vnp_TxnRef", "vnp_TransactionDate", "vnp_CreateDate", "vnp_IpAddr", "vnp_OrderInfo");
    private static final List<String> REFUND_RESPONSE_FIELDS = List.of("vnp_ResponseId", "vnp_Command", "vnp_ResponseCode",
            "vnp_Message", "vnp_TmnCode", "vnp_TxnRef", "vnp_Amount", "vnp_BankCode", "vnp_PayDate", "vnp_TransactionNo",
            "vnp_TransactionType", "vnp_TransactionStatus", "vnp_OrderInfo");
    private static final List<String> QUERY_RESPONSE_FIELDS = List.of("vnp_ResponseId", "vnp_Command", "vnp_ResponseCode",
            "vnp_Message", "vnp_TmnCode", "vnp_TxnRef", "vnp_Amount", "vnp_BankCode", "vnp_PayDate", "vnp_TransactionNo",
            "vnp_TransactionType", "vnp_TransactionStatus", "vnp_OrderInfo", "vnp_PromotionCode", "vnp_PromotionAmount");

    /** Một yêu cầu đã nhận. {@code signatureValid}: chữ ký yêu cầu khớp bản tính lại bằng khóa của máy chủ giả. */
    public record Received(String path, String contentType, Map<String, String> fields, boolean signatureValid) {
    }

    private final String secret;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicInteger httpStatus = new AtomicInteger();
    private final AtomicLong delayMillis = new AtomicLong();
    private volatile String responseCode = "00";
    private volatile String transactionStatus = "00";
    private volatile boolean badSignature;
    private volatile boolean omitSignature;
    private final ExecutorService executor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "fake-vnpay-api");
        thread.setDaemon(true);
        return thread;
    });

    private final int port;
    private HttpServer server;

    public FakeVnpayApiServer(String secret) {
        this.secret = secret;
        this.server = bind(0);
        this.port = server.getAddress().getPort();
        server.start();
    }

    /** Địa chỉ gốc (không có đường dẫn). */
    public String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    /** Địa chỉ đầy đủ dùng làm {@code app.payment.vnpay.api-url}. */
    public String apiUrl() {
        return baseUrl() + "/transaction/api";
    }

    // ---------------------------------------------------------------- điều khiển

    /** {@code vnp_ResponseCode} của phản hồi (mặc định {@code 00}). */
    public void responseCode(String code) {
        this.responseCode = code;
    }

    /** {@code vnp_TransactionStatus} của phản hồi {@code querydr} (mặc định {@code 00}). */
    public void transactionStatus(String status) {
        this.transactionStatus = status;
    }

    /** Đổi một ký tự của chữ ký phản hồi. */
    public void badSignature(boolean value) {
        this.badSignature = value;
    }

    /** Không gửi {@code vnp_SecureHash} trong phản hồi. */
    public void omitSignature(boolean value) {
        this.omitSignature = value;
    }

    /** Ép mọi yêu cầu trả mã HTTP này; {@code 0} là phản hồi bình thường. */
    public void httpStatus(int status) {
        httpStatus.set(status);
    }

    /** Chờ trước khi trả lời mỗi yêu cầu. */
    public void delayMillis(long millis) {
        delayMillis.set(millis);
    }

    public int requestCount() {
        return requestCount.get();
    }

    public List<Received> received() {
        return List.copyOf(received);
    }

    public Received lastReceived() {
        return received.get(received.size() - 1);
    }

    /** Xóa yêu cầu đã nhận và đưa mọi điều khiển về mặc định; bật lại nếu đang tắt. */
    public synchronized void reset() {
        received.clear();
        requestCount.set(0);
        httpStatus.set(0);
        delayMillis.set(0);
        responseCode = "00";
        transactionStatus = "00";
        badSignature = false;
        omitSignature = false;
        if (server == null) {
            restart();
        }
    }

    /** Tắt hẳn: cổng đóng, kết nối bị từ chối. */
    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    /** Bật lại trên đúng cổng cũ. */
    public synchronized void restart() {
        if (server == null) {
            server = bind(port);
            server.start();
        }
    }

    // ---------------------------------------------------------------- bản cài đặt ký độc lập

    /** HMAC-SHA512 hex chữ thường của các giá trị nối bằng {@code |} (trường thiếu là chuỗi rỗng). */
    static String pipeSignature(String secret, Map<String, String> fields, List<String> order) {
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) {
                joined.append('|');
            }
            joined.append(fields.getOrDefault(order.get(i), ""));
        }
        return hmac(secret, joined.toString());
    }

    static String requestSignature(String secret, String command, Map<String, String> fields) {
        return pipeSignature(secret, fields, "refund".equals(command) ? REFUND_REQUEST_FIELDS : QUERY_REQUEST_FIELDS);
    }

    private static String hmac(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- xử lý yêu cầu

    private HttpServer bind(int bindPort) {
        try {
            HttpServer created = HttpServer.create(new InetSocketAddress("127.0.0.1", bindPort), 0);
            created.createContext("/transaction", this::handle);
            created.setExecutor(executor);
            return created;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> fields = new LinkedHashMap<>(JSON.readValue(body, STRING_MAP));
            String command = fields.getOrDefault("vnp_Command", "");
            boolean valid = requestSignature(secret, command, fields).equals(fields.get("vnp_SecureHash"));
            received.add(new Received(exchange.getRequestURI().getPath(), exchange.getRequestHeaders().getFirst("Content-Type"),
                    fields, valid));
            requestCount.incrementAndGet();

            long delay = delayMillis.get();
            if (delay > 0) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            int forced = httpStatus.get();
            if (forced != 0) {
                write(exchange, forced, "{\"error\":\"forced\"}");
                return;
            }
            write(exchange, 200, JSON.writeValueAsString(response(command, fields)));
        }
    }

    private Map<String, String> response(String command, Map<String, String> request) {
        boolean refund = "refund".equals(command);
        Map<String, String> body = new LinkedHashMap<>();
        body.put("vnp_ResponseId", UUID.randomUUID().toString().replace("-", ""));
        body.put("vnp_Command", command);
        body.put("vnp_ResponseCode", responseCode);
        body.put("vnp_Message", "00".equals(responseCode) ? "Success" : "Failure");
        body.put("vnp_TmnCode", request.get("vnp_TmnCode"));
        body.put("vnp_TxnRef", request.get("vnp_TxnRef"));
        body.put("vnp_Amount", refund ? request.get("vnp_Amount") : "10500000");
        body.put("vnp_BankCode", "NCB");
        body.put("vnp_PayDate", "20261209150311");
        body.put("vnp_TransactionNo", refund ? "14000002" : "14000001");
        body.put("vnp_TransactionType", refund ? "02" : "01");
        body.put("vnp_TransactionStatus", refund ? "05" : transactionStatus);
        body.put("vnp_OrderInfo", request.get("vnp_OrderInfo"));
        if (!refund) {
            body.put("vnp_PromotionCode", "");
            body.put("vnp_PromotionAmount", "");
        }
        if (!omitSignature) {
            String signature = pipeSignature(secret, body, refund ? REFUND_RESPONSE_FIELDS : QUERY_RESPONSE_FIELDS);
            if (badSignature) {
                signature = (signature.charAt(0) == 'a' ? "b" : "a") + signature.substring(1);
            }
            body.put("vnp_SecureHash", signature);
        }
        return body;
    }

    private static void write(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /** Dùng cho test cần danh sách mã yêu cầu theo thứ tự. */
    public List<String> requestIds() {
        List<String> ids = new ArrayList<>();
        for (Received r : received) {
            ids.add(r.fields().get("vnp_RequestId"));
        }
        return ids;
    }
}
