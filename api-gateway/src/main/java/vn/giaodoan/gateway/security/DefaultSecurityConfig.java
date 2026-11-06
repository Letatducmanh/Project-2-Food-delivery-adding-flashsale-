package vn.giaodoan.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ApplicationContext;
import vn.giaodoan.gateway.config.GatewayProperties;

/**
 * Chuỗi cuối (mọi đường không thuộc chuỗi nào khác): bộ xác thực bearer chỉ nhận header
 * {@code Authorization}, áp {@code app.gateway.role-rules}, mọi đường còn lại phải đăng nhập.
 * Cùng một chuỗi quản trị nhỏ cho {@code /actuator/health} ở cổng quản trị (8081).
 */
@Configuration(proxyBeanMethods = false)
public class DefaultSecurityConfig {

    @Bean
    @Order(SecurityChains.DEFAULT)
    SecurityWebFilterChain defaultSecurityChain(ServerHttpSecurity http, GatewayProperties properties,
            ReactiveJwtDecoder decoder, JwtRolesConverter roles, GatewayAuthenticationEntryPoint entryPoint,
            GatewayAccessDeniedHandler accessDeniedHandler, RevocationChecker checker) {
        SecurityChains.stateless(http, entryPoint, accessDeniedHandler);
        SecurityChains.bearer(http, decoder, roles, entryPoint, accessDeniedHandler, null);
        SecurityChains.revocation(http, checker, entryPoint);
        http.authorizeExchange(authorize -> SecurityChains.roleRulesThenAuthenticated(authorize, properties.roleRules()));
        return http.build();
    }

    /**
     * Chỉ {@code /actuator/health} và chỉ trên cổng quản trị: Docker gọi nó không có token. Cổng chính (8080)
     * không khớp chuỗi này nên {@code /actuator/health} ở đó vẫn là 401 (không token) hoặc 404 (có token).
     */
    @Bean
    @Order(SecurityChains.MANAGEMENT)
    SecurityWebFilterChain managementHealthChain(ServerHttpSecurity http, GatewayAuthenticationEntryPoint entryPoint,
            GatewayAccessDeniedHandler accessDeniedHandler) {
        ServerWebExchangeMatcher health = ServerWebExchangeMatchers.pathMatchers("/actuator/health", "/actuator/health/**");
        SecurityChains.stateless(http, entryPoint, accessDeniedHandler);
        http.securityMatcher(exchange -> isManagementContext(exchange.getApplicationContext())
                ? health.matches(exchange)
                : ServerWebExchangeMatcher.MatchResult.notMatch());
        http.authorizeExchange(authorize -> authorize.anyExchange().permitAll());
        return http.build();
    }

    private static boolean isManagementContext(ApplicationContext context) {
        return context != null && WebServerApplicationContext.hasServerNamespace(context, "management");
    }
}
