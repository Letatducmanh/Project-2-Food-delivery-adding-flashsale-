package vn.giaodoan.gateway.security;

import java.util.List;

import org.springframework.http.HttpMethod;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authorization.ServerAccessDeniedHandler;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import vn.giaodoan.gateway.config.GatewayProperties;

/**
 * Phần dùng chung của các {@code SecurityWebFilterChain}: cổng không có phiên, không CSRF, không form đăng
 * nhập; lỗi 401/403 luôn theo lỗi chuẩn. Các chuỗi khác nhau ở bộ lọc đường dẫn và bộ xác thực.
 */
final class SecurityChains {

    /** Thứ tự chuỗi (nhỏ hơn chạy trước): quản trị → bị chặn → công khai → WebSocket → mặc định. */
    static final int MANAGEMENT = 0;
    static final int DENIED = 1;
    static final int PUBLIC = 2;
    static final int WEBSOCKET = 3;
    static final int DEFAULT = 4;

    private SecurityChains() {
    }

    /** Cấu hình không phiên, không CSRF, không đăng nhập mặc định của Spring Security, lỗi theo lỗi chuẩn. */
    static ServerHttpSecurity stateless(ServerHttpSecurity http, ServerAuthenticationEntryPoint entryPoint,
            ServerAccessDeniedHandler accessDeniedHandler) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                // Không ép Cache-Control lên phản hồi của service phía sau
                .headers(headers -> headers.cache(ServerHttpSecurity.HeaderSpec.CacheSpec::disable))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
    }

    /**
     * Bộ xác thực bearer JWT. {@code bearerTokenConverter} null nghĩa là bộ mặc định (chỉ đọc header
     * {@code Authorization}).
     */
    static ServerHttpSecurity bearer(ServerHttpSecurity http, ReactiveJwtDecoder decoder, JwtRolesConverter roles,
            ServerAuthenticationEntryPoint entryPoint, ServerAccessDeniedHandler accessDeniedHandler,
            ServerBearerTokenAuthenticationConverter bearerTokenConverter) {
        return http.oauth2ResourceServer(resourceServer -> {
            resourceServer
                    .jwt(jwt -> jwt.jwtDecoder(decoder).jwtAuthenticationConverter(roles))
                    .authenticationEntryPoint(entryPoint)
                    .accessDeniedHandler(accessDeniedHandler);
            if (bearerTokenConverter != null) {
                resourceServer.bearerTokenConverter(bearerTokenConverter);
            }
        });
    }

    /** Kiểm tra thu hồi ngay sau bước xác thực. */
    static ServerHttpSecurity revocation(ServerHttpSecurity http, RevocationChecker checker,
            ServerAuthenticationEntryPoint entryPoint) {
        return http.addFilterAfter(new RevocationWebFilter(checker, entryPoint), SecurityWebFiltersOrder.AUTHENTICATION);
    }

    /** Luật vai trò rồi "mọi đường còn lại phải đăng nhập" (FR-025). */
    static void roleRulesThenAuthenticated(ServerHttpSecurity.AuthorizeExchangeSpec authorize,
            List<GatewayProperties.RoleRule> rules) {
        for (GatewayProperties.RoleRule rule : rules) {
            if (rule.roles().isEmpty()) {
                throw new IllegalStateException("app.gateway.role-rules: luật '" + rule.pattern() + "' chưa khai báo vai trò");
            }
            String[] roles = rule.roles().toArray(String[]::new);
            if (rule.methods().isEmpty()) {
                authorize.pathMatchers(rule.pattern()).hasAnyRole(roles);
            } else {
                for (String method : rule.methods()) {
                    authorize.pathMatchers(HttpMethod.valueOf(method.toUpperCase()), rule.pattern()).hasAnyRole(roles);
                }
            }
        }
        authorize.anyExchange().authenticated();
    }

    /** Khớp khi đường dẫn thuộc một trong các mẫu; danh sách rỗng thì không khớp gì. */
    static ServerWebExchangeMatcher paths(List<String> patterns) {
        if (patterns.isEmpty()) {
            return exchange -> ServerWebExchangeMatcher.MatchResult.notMatch();
        }
        return ServerWebExchangeMatchers.pathMatchers(patterns.toArray(String[]::new));
    }
}
