package vn.giaodoan.flashsale.support;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Máy chủ giả đóng vai restaurant-service cho flashsale-service (research.md D202; sao từ order-service): dùng {@link HttpServer} của JDK, không
 * thêm thư viện. Chỉ phục vụ {@code GET /internal/order-lookup?dishIds=...} theo hợp đồng
 * contracts/restaurant-internal-api.md; mọi đường khác trả 404; một yêu cầu có HƠN 31 mã trả 400 như thật (giới hạn của đường đó).
 *
 * <p>Test nạp món và quán ({@link #putRestaurant}, {@link #putDish}), ép trả mã lỗi ({@link #respondWithStatus}), làm chậm
 * ({@link #delayMillis}), đếm số yêu cầu đã nhận ({@link #requestCount}), tắt hẳn ({@link #stop}) để kết nối bị từ chối rồi
 * bật lại trên CÙNG cổng ({@link #restart}). Một máy chủ dùng chung cả JVM test (cổng chọn lúc chạy).
 */
public final class FakeRestaurantServer {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String LOOKUP_PATH = "/internal/order-lookup";
    /** Giới hạn số mã của một lời gọi order-lookup (specs/008-order-service/contracts/restaurant-internal-api.md). */
    private static final int MAX_IDS_PER_REQUEST = 31;

    private static final FakeRestaurantServer SHARED = new FakeRestaurantServer();

    private final Map<Long, Map<String, Object>> dishes = new ConcurrentHashMap<>();
    private final Map<Long, Map<String, Object>> restaurants = new ConcurrentHashMap<>();
    private final List<String> receivedQueries = new CopyOnWriteArrayList<>();
    private final List<List<Long>> receivedDishIds = new CopyOnWriteArrayList<>();
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicInteger forcedStatus = new AtomicInteger();
    private final AtomicInteger failFromRequest = new AtomicInteger();
    private final AtomicInteger failFromStatus = new AtomicInteger();
    private final AtomicInteger failOnlyRequest = new AtomicInteger();
    private final AtomicLong delayMillis = new AtomicLong();
    private final ExecutorService executor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "fake-restaurant");
        thread.setDaemon(true);
        return thread;
    });

    private final int port;
    private HttpServer server;

    private FakeRestaurantServer() {
        this.server = bind(0);
        this.port = server.getAddress().getPort();
        server.start();
    }

    /** Máy chủ dùng chung cả JVM test. */
    public static FakeRestaurantServer shared() {
        return SHARED;
    }

    public int port() {
        return port;
    }

    /** Địa chỉ gốc cho {@code spring.cloud.discovery.client.simple.instances.restaurant-service[0].uri}. */
    public String baseUrl() {
        return "http://127.0.0.1:" + port;
    }

    // ---------------------------------------------------------------- dữ liệu

    public FakeRestaurantServer putRestaurant(long id, String name, long ownerId, String approvalStatus,
            String operatingStatus, long deliveryFee) {
        Map<String, Object> restaurant = new LinkedHashMap<>();
        restaurant.put("id", id);
        restaurant.put("name", name);
        restaurant.put("ownerId", ownerId);
        restaurant.put("approvalStatus", approvalStatus);
        restaurant.put("operatingStatus", operatingStatus);
        restaurant.put("deliveryFee", deliveryFee);
        restaurants.put(id, restaurant);
        return this;
    }

    /** Quán đã duyệt, đang nhận đơn. */
    public FakeRestaurantServer putOpenRestaurant(long id, String name, long ownerId, long deliveryFee) {
        return putRestaurant(id, name, ownerId, "APPROVED", "OPEN", deliveryFee);
    }

    public FakeRestaurantServer putDish(long id, long restaurantId, String name, long price, String approvalStatus,
            boolean deleted, boolean available, boolean hasImage) {
        Map<String, Object> dish = new LinkedHashMap<>();
        dish.put("id", id);
        dish.put("restaurantId", restaurantId);
        dish.put("name", name);
        dish.put("price", price);
        dish.put("approvalStatus", approvalStatus);
        dish.put("deleted", deleted);
        dish.put("available", available);
        dish.put("hasImage", hasImage);
        dishes.put(id, dish);
        return this;
    }

    /** Gỡ hẳn một món khỏi máy chủ giả (restaurant-service không còn trả món đó). */
    public FakeRestaurantServer removeDish(long id) {
        dishes.remove(id);
        return this;
    }

    /** Món đã duyệt, chưa xóa, còn bán, có ảnh. */
    public FakeRestaurantServer putSellableDish(long id, long restaurantId, String name, long price) {
        return putDish(id, restaurantId, name, price, "APPROVED", false, true, true);
    }

    // ---------------------------------------------------------------- hành vi

    /** Ép mọi yêu cầu trả mã {@code status} (thân JSON nhỏ); {@code 0} là trả dữ liệu bình thường. */
    public void respondWithStatus(int status) {
        forcedStatus.set(status);
    }

    /** Từ yêu cầu thứ {@code requestNumber} trở đi (đếm từ 1 kể từ {@link #reset}) trả mã {@code status}; các yêu cầu trước vẫn bình thường. */
    public void respondWithStatusFromRequest(int requestNumber, int status) {
        failFromStatus.set(status);
        failFromRequest.set(requestNumber);
    }

    /** CHỈ yêu cầu thứ {@code requestNumber} (đếm từ 1 kể từ {@link #reset}) trả mã {@code status}; các yêu cầu khác bình thường. */
    public void respondWithStatusOnRequest(int requestNumber, int status) {
        failFromStatus.set(status);
        failOnlyRequest.set(requestNumber);
    }

    /** Chờ {@code millis} mili giây trước khi trả lời mỗi yêu cầu. */
    public void delayMillis(long millis) {
        delayMillis.set(millis);
    }

    /** Số yêu cầu tới {@code /internal/order-lookup} đã nhận từ lần {@link #reset} gần nhất. */
    public int requestCount() {
        return requestCount.get();
    }

    /** Danh sách mã món của từng yêu cầu đã nhận, theo thứ tự (để đếm lô và kiểm kích thước lô). */
    public List<List<Long>> receivedDishIds() {
        return List.copyOf(receivedDishIds);
    }

    /** Chuỗi truy vấn của từng yêu cầu đã nhận, theo thứ tự. */
    public List<String> receivedQueries() {
        return List.copyOf(receivedQueries);
    }

    /** Xóa dữ liệu, bộ đếm, mã ép và độ trễ; bật lại nếu đang tắt. */
    public synchronized void reset() {
        dishes.clear();
        restaurants.clear();
        receivedQueries.clear();
        receivedDishIds.clear();
        requestCount.set(0);
        forcedStatus.set(0);
        failFromRequest.set(0);
        failFromStatus.set(0);
        failOnlyRequest.set(0);
        delayMillis.set(0);
        if (server == null) {
            restart();
        }
    }

    /** Tắt hẳn: cổng đóng, lời gọi tới bị từ chối kết nối. */
    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    /** Bật lại trên đúng cổng cũ (sau {@link #stop}). */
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
            if (!LOOKUP_PATH.equals(exchange.getRequestURI().getPath())) {
                write(exchange, 404, Map.of("code", "NOT_FOUND"));
                return;
            }
            int number = requestCount.incrementAndGet();
            String query = exchange.getRequestURI().getRawQuery();
            receivedQueries.add(query == null ? "" : query);
            long delay = delayMillis.get();
            if (delay > 0) {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            int status = forcedStatus.get();
            if (status == 0 && failFromRequest.get() > 0 && number >= failFromRequest.get()) {
                status = failFromStatus.get();
            }
            if (status == 0 && failOnlyRequest.get() > 0 && number == failOnlyRequest.get()) {
                status = failFromStatus.get();
            }
            if (status != 0) {
                write(exchange, status, Map.of("code", "FORCED", "status", status));
                return;
            }
            Set<Long> ids = dishIds(query);
            receivedDishIds.add(new ArrayList<>(ids));
            if (ids.size() > MAX_IDS_PER_REQUEST) {
                write(exchange, 400, Map.of("code", "VALIDATION_ERROR"));
                return;
            }
            write(exchange, 200, lookup(ids));
        }
    }

    private Map<String, Object> lookup(Set<Long> ids) {
        List<Map<String, Object>> foundDishes = new ArrayList<>();
        Set<Long> restaurantIds = new LinkedHashSet<>();
        for (Long id : ids) {
            Map<String, Object> dish = dishes.get(id);
            if (dish != null) {
                foundDishes.add(dish);
                restaurantIds.add((Long) dish.get("restaurantId"));
            }
        }
        List<Map<String, Object>> foundRestaurants = new ArrayList<>();
        for (Long id : restaurantIds) {
            Map<String, Object> restaurant = restaurants.get(id);
            if (restaurant != null) {
                foundRestaurants.add(restaurant);
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dishes", foundDishes);
        body.put("restaurants", foundRestaurants);
        return body;
    }

    private static Set<Long> dishIds(String rawQuery) {
        Set<Long> ids = new LinkedHashSet<>();
        if (rawQuery == null) {
            return ids;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0 || !"dishIds".equals(pair.substring(0, eq))) {
                continue;
            }
            String value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            for (String part : value.split(",")) {
                if (!part.isBlank()) {
                    ids.add(Long.parseLong(part.strip()));
                }
            }
        }
        return ids;
    }

    private static void write(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
