package vn.giaodoan.gateway.filter;

import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;

/**
 * Ghi một dòng log cho mỗi yêu cầu: phương thức, đường dẫn, mã trạng thái, thời gian xử lý và mã truy vết.
 *
 * <p>Đường dẫn được ghi KHÔNG kèm chuỗi truy vấn vì chuỗi truy vấn có thể chứa {@code access_token}
 * của WebSocket. Mã truy vết được ghi tường minh trong thông điệp, không dựa vào MDC (luồng reactive
 * đổi liên tục). Không bật wiretap của Netty, vì wiretap ghi cả header và thân.
 *
 * <p>Mã trạng thái lấy ngay trước khi phản hồi được gửi đi (kể cả lỗi chuẩn do handler lỗi ghi ra, chạy
 * sau chuỗi filter). Kết nối bị cắt trước khi gửi phản hồi thì ghi mã {@code -}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class AccessLogWebFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(AccessLogWebFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        long start = System.nanoTime();
        AtomicBoolean logged = new AtomicBoolean();

        exchange.getResponse().beforeCommit(() -> {
            logOnce(exchange, start, logged);
            return Mono.empty();
        });
        // Lỗi: handler lỗi chạy SAU khi Mono này kết thúc, nên để beforeCommit ghi mã trạng thái thật
        return chain.filter(exchange).doFinally(signal -> {
            if (signal != SignalType.ON_ERROR) {
                logOnce(exchange, start, logged);
            }
        });
    }

    private static void logOnce(ServerWebExchange exchange, long start, AtomicBoolean logged) {
        if (!logged.compareAndSet(false, true)) {
            return;
        }
        HttpStatusCode status = exchange.getResponse().getStatusCode();
        String correlationId = exchange.getAttributeOrDefault(CorrelationIdWebFilter.ATTRIBUTE, "-");
        log.info("{} {} -> {} in {} ms correlationId={}",
                exchange.getRequest().getMethod(),
                exchange.getRequest().getPath().value(),
                status == null ? "-" : status.value(),
                (System.nanoTime() - start) / 1_000_000,
                correlationId);
    }
}
