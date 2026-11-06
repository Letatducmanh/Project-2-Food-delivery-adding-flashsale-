package vn.giaodoan.gateway.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import vn.giaodoan.gateway.error.ErrorCode;
import vn.giaodoan.gateway.error.ErrorResponseWriter;

/** Đã đăng nhập nhưng thiếu vai trò, hoặc đường bị chặn → 403 {@code FORBIDDEN} theo lỗi chuẩn. */
@Component
public class GatewayAccessDeniedHandler implements ServerAccessDeniedHandler {

    private final ErrorResponseWriter writer;

    public GatewayAccessDeniedHandler(ErrorResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, AccessDeniedException denied) {
        return writer.write(exchange, ErrorCode.FORBIDDEN);
    }
}
