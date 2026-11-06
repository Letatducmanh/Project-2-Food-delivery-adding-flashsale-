package vn.giaodoan.gateway.security;

import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Chặn token đã thu hồi ngay sau bước xác thực. KHÔNG phải bean: SecurityConfig của chuỗi WebSocket và chuỗi
 * mặc định tự tạo và gắn bằng {@code addFilterAfter(..., AUTHENTICATION)}, nên chuỗi công khai và chuỗi bị chặn
 * không bao giờ chạy nó. Yêu cầu chưa xác thực đi tiếp để bước phân quyền trả 401.
 */
public class RevocationWebFilter implements WebFilter {

    private final RevocationChecker checker;
    private final ServerAuthenticationEntryPoint entryPoint;

    public RevocationWebFilter(RevocationChecker checker, ServerAuthenticationEntryPoint entryPoint) {
        this.checker = checker;
        this.entryPoint = entryPoint;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .flatMap(authentication -> checker.isRevoked(authentication.getToken()))
                // Không có xác thực Jwt: coi như chưa thu hồi, để phần còn lại của chuỗi quyết định
                .defaultIfEmpty(false)
                .flatMap(revoked -> revoked ? reject(exchange) : chain.filter(exchange));
    }

    private Mono<Void> reject(ServerWebExchange exchange) {
        return entryPoint.commence(exchange, new OAuth2AuthenticationException("invalid_token"));
    }
}
