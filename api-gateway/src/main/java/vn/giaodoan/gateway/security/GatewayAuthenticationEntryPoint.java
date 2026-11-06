package vn.giaodoan.gateway.security;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import vn.giaodoan.gateway.error.ErrorCode;
import vn.giaodoan.gateway.error.ErrorResponseWriter;

/** Chưa xác thực hoặc token không hợp lệ → 401 {@code UNAUTHENTICATED} theo lỗi chuẩn (không kèm {@code WWW-Authenticate}). */
@Component
public class GatewayAuthenticationEntryPoint implements ServerAuthenticationEntryPoint {

    private final ErrorResponseWriter writer;

    public GatewayAuthenticationEntryPoint(ErrorResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public Mono<Void> commence(ServerWebExchange exchange, AuthenticationException ex) {
        return writer.write(exchange, ErrorCode.UNAUTHENTICATED);
    }
}
