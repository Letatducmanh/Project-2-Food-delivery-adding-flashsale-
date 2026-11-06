package vn.giaodoan.gateway.filter;

import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.http.server.reactive.ServerHttpResponseDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import vn.giaodoan.gateway.error.ErrorCode;
import vn.giaodoan.gateway.error.ErrorResponseWriter;

/**
 * Bảo đảm 413 và 429 do filter của Gateway sinh ra có thân lỗi chuẩn (FR-017, contracts/gateway-http.md mục 4).
 * {@code RequestSize} và {@code RequestRateLimiter} chỉ đặt mã trạng thái rồi gọi {@code setComplete()} (thân rỗng);
 * bộ bọc này chặn {@code setComplete()} và ghi lỗi chuẩn thay vào. Phản hồi 413/429 do service phía sau tự sinh
 * luôn có thân (đi qua {@code writeWith}) nên không bị đụng tới. Header {@code errorMessage} của {@code RequestSize}
 * (có kích thước thân và giới hạn) bị bỏ vì là chi tiết nội bộ; header {@code X-RateLimit-*} được giữ.
 *
 * <p>Order -85: sau chuỗi bảo mật và {@code AccessTokenQueryStripWebFilter}, trước khi định tuyến.
 */
@Component
@Order(-85)
public class StandardErrorBodyFilter implements WebFilter {

    private static final String REQUEST_SIZE_DETAIL_HEADER = "errorMessage";

    private final ErrorResponseWriter writer;

    public StandardErrorBodyFilter(ErrorResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpResponse decorated = new ServerHttpResponseDecorator(exchange.getResponse()) {
            @Override
            public Mono<Void> setComplete() {
                if (isCommitted()) {
                    return super.setComplete();
                }
                HttpStatus status = status();
                if (status == HttpStatus.CONTENT_TOO_LARGE) {
                    getHeaders().remove(REQUEST_SIZE_DETAIL_HEADER);
                    return writer.write(exchange, ErrorCode.PAYLOAD_TOO_LARGE);
                }
                if (status == HttpStatus.TOO_MANY_REQUESTS) {
                    return writer.write(exchange, ErrorCode.TOO_MANY_REQUESTS);
                }
                return super.setComplete();
            }

            private HttpStatus status() {
                return getStatusCode() == null ? null : HttpStatus.resolve(getStatusCode().value());
            }
        };
        return chain.filter(exchange.mutate().response(decorated).build());
    }
}
