package vn.giaodoan.flashsale.support;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/**
 * Máy chủ giả đóng vai order-service cho flashsale-service (tính năng 015, T056), chỉ phục vụ
 * {@code GET /internal/flash-sale-orders} theo specs/015-fs-don-hoan-kho/contracts/order-internal-api.md. Mỗi mã được hỏi có
 * một phần tử; mã chưa nạp đơn thì {@code found = false}. Dùng {@link HttpServer} của JDK, không thêm thư viện.
 *
 * <p>KHÔNG đăng ký ở {@code FlashSaleIntegrationTest}: mỗi lớp test cần nó tự đăng ký địa chỉ của
 * {@code order-service} bằng {@code @DynamicPropertySource}.
 */
public final class FakeOrderServer {

    public static final String PROPERTY = "spring.cloud.discovery.client.simple.instances.order-service[0].uri";

    private static final String PATH = "/internal/flash-sale-orders";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Map<UUID, List<Map<String, Object>>> entries = new ConcurrentHashMap<>();
    private final Set<UUID> omitted = ConcurrentHashMap.newKeySet();
    private final List<List<UUID>> requests = new CopyOnWriteArrayList<>();
    private final ExecutorService executor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "fake-order");
        thread.setDaemon(true);
        return thread;
    });

    private volatile int status;
    private volatile String rawBody;
    private volatile long delayMillis;
    private volatile Consumer<List<UUID>> beforeReply = ids -> {
    };

    private final int port;
    private HttpServer server;

    public FakeOrderServer() {
        this.server = bind(0);
        this.port = server.getAddress().getPort();
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    // ---------------------------------------------------------------- dữ liệu

    /** Đơn của một lượt giữ; {@code cancelReason} chỉ đặt khi {@code status} là {@code CANCELLED}. */
    public void order(UUID reservationId, long orderId, String status, String cancelReason) {
        entry(reservationId, fields(reservationId, true, orderId, status, cancelReason));
    }

    public void order(UUID reservationId, long orderId, String status) {
        order(reservationId, orderId, status, null);
    }

    /** Phần tử tùy ý, để dựng phản hồi sai hợp đồng. */
    @SafeVarargs
    public final void entry(UUID reservationId, Map<String, Object>... replies) {
        entries.put(reservationId, List.of(replies));
    }

    public static Map<String, Object> fields(UUID reservationId, Boolean found, Long orderId, String status,
            String cancelReason) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("reservationId", reservationId.toString());
        fields.put("found", found);
        fields.put("orderId", orderId);
        fields.put("status", status);
        fields.put("cancelReason", cancelReason);
        return fields;
    }

    /** Mã này không có phần tử nào trong phản hồi. */
    public void omit(UUID reservationId) {
        omitted.add(reservationId);
    }

    // ---------------------------------------------------------------- hành vi

    public void respondWithStatus(int httpStatus) {
        status = httpStatus;
    }

    /** Trả {@code 200} với thân cho sẵn (JSON hỏng, rỗng). */
    public void respondWithBody(String body) {
        rawBody = body;
    }

    public void delayMillis(long millis) {
        delayMillis = millis;
    }

    /** Chạy ngay trước khi trả lời, với các mã của yêu cầu. */
    public void beforeReply(Consumer<List<UUID>> hook) {
        beforeReply = hook;
    }

    /** Mã của từng yêu cầu đã nhận, theo thứ tự. */
    public List<List<UUID>> requests() {
        return List.copyOf(requests);
    }

    public synchronized void reset() {
        entries.clear();
        omitted.clear();
        requests.clear();
        status = 0;
        rawBody = null;
        delayMillis = 0;
        beforeReply = ids -> {
        };
        restart();
    }

    /** Tắt hẳn: kết nối bị từ chối. */
    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    public synchronized void restart() {
        if (server == null) {
            server = bind(port);
            server.start();
        }
    }

    // ---------------------------------------------------------------- xử lý yêu cầu

    private HttpServer bind(int bindPort) {
        try {
            HttpServer created = HttpServer.create(new InetSocketAddress("127.0.0.1", bindPort), 0);
            created.createContext("/", this::handle);
            created.setExecutor(executor);
            return created;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!PATH.equals(exchange.getRequestURI().getPath())) {
                write(exchange, 404, "{}");
                return;
            }
            List<UUID> ids = ids(exchange.getRequestURI().getRawQuery());
            requests.add(ids);
            beforeReply.accept(ids);
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            if (status != 0) {
                write(exchange, status, rawBody != null ? rawBody : "{\"code\":\"FORCED\"}");
                return;
            }
            if (rawBody != null) {
                write(exchange, 200, rawBody);
                return;
            }
            if (ids.isEmpty() || ids.size() > 50) {
                write(exchange, 400, "{\"code\":\"VALIDATION_ERROR\"}");
                return;
            }
            List<Map<String, Object>> orders = new ArrayList<>();
            for (UUID id : ids) {
                if (!omitted.contains(id)) {
                    orders.addAll(entries.getOrDefault(id, List.of(fields(id, false, null, null, null))));
                }
            }
            write(exchange, 200, JSON.writeValueAsString(Map.of("orders", orders)));
        }
    }

    private static List<UUID> ids(String rawQuery) {
        List<UUID> ids = new ArrayList<>();
        if (rawQuery != null) {
            for (String pair : rawQuery.split("&")) {
                if (pair.startsWith("reservationIds=")) {
                    ids.add(UUID.fromString(URLDecoder.decode(pair.substring("reservationIds=".length()),
                            StandardCharsets.UTF_8)));
                }
            }
        }
        return ids;
    }

    private static void write(HttpExchange exchange, int httpStatus, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(httpStatus, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }
}
