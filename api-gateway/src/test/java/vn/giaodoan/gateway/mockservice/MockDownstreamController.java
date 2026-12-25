package vn.giaodoan.gateway.mockservice;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.AbstractServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.netty.Connection;
import reactor.netty.http.server.HttpServerResponse;

/**
 * Service giả cho test của gateway. Chỉ nằm trong {@code src/test}, không phải module chính thức.
 * Đường dẫn ở đây là đường dẫn service thật sự nhận được sau khi cổng cắt tiền tố {@code /api/<tên>}.
 */
@RestController
public class MockDownstreamController {

    /** Trả 200 kèm đường dẫn đã nhận. */
    @RequestMapping("/ping")
    public Mono<Map<String, Object>> ping(ServerHttpRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("message", "pong");
        body.put("path", request.getPath().value());
        return Mono.just(body);
    }

    /**
     * Trả lại phương thức, đường dẫn, tham số truy vấn và toàn bộ header đã nhận (khóa header viết thường).
     * {@code /auth/**} đóng vai các đường của identity-service (đăng ký, đăng nhập, làm mới, đăng xuất);
     * {@code /cuisine-types}, {@code /restaurants/**} và {@code /admin/**} đóng vai restaurant-service;
     * {@code /cart/**}, {@code /orders/**}, {@code /merchant/**} đóng vai order-service (tính năng 008);
     * {@code /sessions} đóng vai đường công khai của flashsale-service (tính năng 013; {@code /admin/**} và
     * {@code /merchant/**} dùng chung với các service khác); {@code /reservations} và {@code /reservations/**} đóng vai
     * đường mua của flashsale-service (tính năng 014);
     * {@code /vnpay/ipn} và {@code /payments}, {@code /payments/**} đóng vai payment-service (tính năng 011: IPN công
     * khai; liên kết thanh toán và trạng thái thanh toán của khách; {@code /vnpay/return} không còn ánh xạ, D158);
     * {@code /internal/**} đóng vai đường nội bộ (nếu Gateway lỡ chuyển tiếp thì test thấy 200 và bản ghi của
     * {@link RequestRecorder}).
     */
    @RequestMapping({"/echo", "/vnpay/ipn", "/auth/**", "/cuisine-types", "/restaurants/**",
            "/admin/**", "/dishes/**", "/cart", "/cart/**", "/orders", "/orders/**", "/merchant/**", "/payments",
            "/payments/**", "/sessions", "/reservations", "/reservations/**", "/internal", "/internal/**"})
    public Mono<Map<String, Object>> echo(ServerHttpRequest request) {
        Map<String, Object> headers = new LinkedHashMap<>();
        request.getHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("method", request.getMethod().name());
        body.put("path", request.getPath().value());
        body.put("query", new LinkedHashMap<>(request.getQueryParams()));
        body.put("headers", headers);
        return Mono.just(body);
    }

    /** Ngủ {@code ms} mili giây rồi trả 200, để kiểm tra hết thời gian chờ (504). */
    @RequestMapping("/slow")
    public Mono<Map<String, Object>> slow(@RequestParam(defaultValue = "1000") long ms) {
        return Mono.delay(Duration.ofMillis(ms)).map(ignored -> Map.of("sleptMs", (Object) ms));
    }

    /** Trả đúng mã trạng thái yêu cầu. */
    @RequestMapping("/status/{code}")
    public Mono<ResponseEntity<Map<String, Object>>> status(@PathVariable int code) {
        return Mono.just(ResponseEntity.status(HttpStatusCode.valueOf(code)).body(Map.of("status", (Object) code)));
    }

    /**
     * Đóng kết nối TRƯỚC khi gửi bất cứ byte nào của phản hồi, để cổng thấy "kết nối đóng trước phản hồi"
     * và trả 502. Nếu đã gửi đầu phản hồi 200 thì cổng không còn đổi được trạng thái nữa.
     */
    @RequestMapping("/abort")
    public Mono<Void> abort(ServerWebExchange exchange) {
        if (exchange.getResponse() instanceof AbstractServerHttpResponse response
                && response.getNativeResponse() instanceof HttpServerResponse nativeResponse) {
            nativeResponse.withConnection(Connection::dispose);
            return Mono.never();
        }
        return Mono.error(new IllegalStateException("Không lấy được kết nối gốc để ngắt"));
    }

    /** Nhận thân và trả số byte đã đọc, để kiểm tra giới hạn kích thước. */
    @PostMapping("/upload")
    public Mono<Map<String, Object>> upload(ServerHttpRequest request, @RequestBody Flux<DataBuffer> body) {
        return countBody(request, body);
    }

    /**
     * Hai đường tải tệp của restaurant-service (nộp hồ sơ và nộp giấy tờ, chỉ {@code POST}): đếm byte như
     * {@link #upload}, trả {@code bytes}, {@code contentLength}, {@code transferEncoding} để kiểm giới hạn kích thước
     * theo route (route {@code restaurant-service-upload} so với route chung). Mẫu đường cụ thể hơn nên thắng mẫu
     * {@code /restaurants/**} của {@link #echo}; các phương thức khác tới hai đường này vẫn do {@link #echo} trả.
     */
    @PostMapping({"/restaurants/me", "/restaurants/me/documents/**"})
    public Mono<Map<String, Object>> restaurantUpload(ServerHttpRequest request, @RequestBody Flux<DataBuffer> body) {
        return countBody(request, body);
    }

    /**
     * Hai đường tải ảnh món của restaurant-service (tính năng 005: thêm món {@code POST /restaurants/me/dishes} và sửa
     * món {@code PUT /restaurants/me/dishes/{id}}): đếm byte như {@link #upload}. Chỉ {@code POST} và {@code PUT} tới đúng
     * hai mẫu này; {@code GET}, {@code DELETE} và các đường con ({@code .../price}, {@code .../image}) vẫn do
     * {@link #echo} trả (mẫu {@code /restaurants/**}), nên test biết đường nào đã đi qua route nào.
     */
    @RequestMapping(path = {"/restaurants/me/dishes", "/restaurants/me/dishes/*"},
            method = {org.springframework.web.bind.annotation.RequestMethod.POST,
                    org.springframework.web.bind.annotation.RequestMethod.PUT})
    public Mono<Map<String, Object>> dishUpload(ServerHttpRequest request, @RequestBody Flux<DataBuffer> body) {
        return countBody(request, body);
    }

    /**
     * Hai đường đặt ảnh quán của restaurant-service (tính năng 007: {@code PUT /restaurants/me/logo} và
     * {@code PUT /restaurants/me/cover}): đếm byte như {@link #upload}. Chỉ {@code PUT}; {@code GET} và {@code DELETE}
     * tới hai đường này vẫn do {@link #echo} trả (mẫu {@code /restaurants/**}), nên test biết đường nào đã đi qua route
     * {@code restaurant-service-restaurant-image-upload}.
     */
    @org.springframework.web.bind.annotation.PutMapping({"/restaurants/me/logo", "/restaurants/me/cover"})
    public Mono<Map<String, Object>> restaurantImageUpload(ServerHttpRequest request,
            @RequestBody Flux<DataBuffer> body) {
        return countBody(request, body);
    }

    private static Mono<Map<String, Object>> countBody(ServerHttpRequest request, Flux<DataBuffer> body) {
        // Báo lại cách thân được gửi tới service để test biết gateway chuyển tiếp dạng Content-Length hay chunked
        String transferEncoding = request.getHeaders().getFirst("Transfer-Encoding");
        long contentLength = request.getHeaders().getContentLength();
        return body.map(buffer -> {
                    int size = buffer.readableByteCount();
                    DataBufferUtils.release(buffer);
                    return (long) size;
                })
                .reduce(0L, Long::sum)
                .map(total -> {
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("bytes", total);
                    result.put("transferEncoding", transferEncoding == null ? "" : transferEncoding);
                    result.put("contentLength", contentLength);
                    return result;
                });
    }
}
