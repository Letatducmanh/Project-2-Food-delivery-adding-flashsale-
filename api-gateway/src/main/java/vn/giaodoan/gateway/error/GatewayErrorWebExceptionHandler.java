package vn.giaodoan.gateway.error;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeoutException;

import io.netty.channel.ConnectTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.PrematureCloseException;

/**
 * Chuyển mọi lỗi định tuyến sang lỗi chuẩn (contracts/gateway-http.md mục 4):
 * không có route → 404, không có instance hoặc không kết nối được → 503,
 * phản hồi không hợp lệ → 502, hết thời gian chờ → 504.
 * Chạy trước handler lỗi mặc định của Spring Boot (order -1).
 *
 * <p><b>Thứ tự ưu tiên khi chọn mã lỗi</b> (xem {@link #resolve}): duyệt chuỗi nguyên nhân từ ngoại lệ
 * ngoài cùng vào trong, ngoại lệ ngoài cùng thắng; ở mỗi tầng áp dụng lần lượt:
 * <ol>
 *   <li>{@link ResponseStatusException}: ánh xạ theo mã trạng thái của nó (kể cả 504, 503 do Gateway đặt);</li>
 *   <li>{@link TimeoutException} hoặc {@link ConnectTimeoutException} → {@code GATEWAY_TIMEOUT};</li>
 *   <li>{@link PrematureCloseException} (kết nối đóng giữa chừng) → {@code BAD_GATEWAY};</li>
 *   <li>{@link ConnectException} hoặc {@link UnknownHostException} → {@code SERVICE_UNAVAILABLE};</li>
 *   <li>không khớp tầng nào → {@code INTERNAL_ERROR}.</li>
 * </ol>
 * Chỉ có tác dụng khi phản hồi chưa commit: nếu đầu phản hồi đã gửi đi thì không đổi được mã trạng thái
 * (xem hạn chế "phản hồi bị cắt giữa chừng" trong contracts/gateway-http.md).
 */
@Component
@Order(-2)
public class GatewayErrorWebExceptionHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorWebExceptionHandler.class);

    private final ErrorResponseWriter writer;

    public GatewayErrorWebExceptionHandler(ErrorResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(ex);
        }
        ErrorCode code = resolve(ex);
        // Chỉ ghi đường dẫn và loại lỗi, không ghi chuỗi truy vấn (có thể chứa token WebSocket)
        log.warn("Lỗi tại cổng: {} {} -> {} ({})",
                exchange.getRequest().getMethod(),
                exchange.getRequest().getPath().value(),
                code,
                ex.getClass().getSimpleName());
        return writer.write(exchange, code);
    }

    /** Ánh xạ ngoại lệ sang mã lỗi chuẩn; tách riêng để test đơn vị được. */
    static ErrorCode resolve(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof ResponseStatusException rse) {
                return fromStatus(rse.getStatusCode());
            }
            if (t instanceof TimeoutException || t instanceof ConnectTimeoutException) {
                return ErrorCode.GATEWAY_TIMEOUT;
            }
            if (t instanceof PrematureCloseException) {
                return ErrorCode.BAD_GATEWAY;
            }
            if (t instanceof ConnectException || t instanceof UnknownHostException) {
                return ErrorCode.SERVICE_UNAVAILABLE;
            }
        }
        return ErrorCode.INTERNAL_ERROR;
    }

    private static ErrorCode fromStatus(HttpStatusCode status) {
        return switch (status.value()) {
            case 401 -> ErrorCode.UNAUTHENTICATED;
            case 403 -> ErrorCode.FORBIDDEN;
            case 404 -> ErrorCode.NOT_FOUND;
            case 413 -> ErrorCode.PAYLOAD_TOO_LARGE;
            case 429 -> ErrorCode.TOO_MANY_REQUESTS;
            case 502 -> ErrorCode.BAD_GATEWAY;
            case 503 -> ErrorCode.SERVICE_UNAVAILABLE;
            case 504 -> ErrorCode.GATEWAY_TIMEOUT;
            default -> status.is4xxClientError() ? ErrorCode.BAD_REQUEST : ErrorCode.INTERNAL_ERROR;
        };
    }
}
