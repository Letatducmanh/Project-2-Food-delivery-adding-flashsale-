package vn.giaodoan.gateway.error;

import java.util.UUID;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.gateway.filter.CorrelationIdWebFilter;

/**
 * Ghi {@link ErrorResponse} dạng JSON cho mọi lỗi do cổng sinh ra.
 * Dùng chung cho handler lỗi định tuyến, 401, 403 và các filter giới hạn.
 */
@Component
public class ErrorResponseWriter {

    private final JsonMapper jsonMapper;

    public ErrorResponseWriter(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public Mono<Void> write(ServerWebExchange exchange, ErrorCode errorCode) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.empty();
        }
        byte[] body = jsonMapper.writeValueAsBytes(ErrorResponse.of(errorCode, traceId(exchange)));
        response.setStatusCode(errorCode.status());
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().setContentLength(body.length);
        DataBuffer buffer = response.bufferFactory().wrap(body);
        return response.writeWith(Mono.just(buffer));
    }

    private static String traceId(ServerWebExchange exchange) {
        String fromAttribute = exchange.getAttribute(CorrelationIdWebFilter.ATTRIBUTE);
        if (fromAttribute != null) {
            return fromAttribute;
        }
        String fromHeader = exchange.getResponse().getHeaders().getFirst(CorrelationIdWebFilter.HEADER);
        return fromHeader != null ? fromHeader : UUID.randomUUID().toString();
    }
}
