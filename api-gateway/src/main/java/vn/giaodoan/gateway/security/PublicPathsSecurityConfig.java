package vn.giaodoan.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import vn.giaodoan.gateway.config.GatewayProperties;

/**
 * Chuỗi thứ hai cho {@code app.gateway.public-paths}: KHÔNG có bộ xác thực bearer nên header
 * {@code Authorization} bị bỏ qua hoàn toàn (token hết hạn hay sai không gây 401) và route không có danh tính.
 */
@Configuration(proxyBeanMethods = false)
public class PublicPathsSecurityConfig {

    @Bean
    @Order(SecurityChains.PUBLIC)
    SecurityWebFilterChain publicPathsChain(ServerHttpSecurity http, GatewayProperties properties,
            GatewayAuthenticationEntryPoint entryPoint, GatewayAccessDeniedHandler accessDeniedHandler) {
        SecurityChains.stateless(http, entryPoint, accessDeniedHandler);
        http.securityMatcher(SecurityChains.paths(properties.publicPaths()));
        http.authorizeExchange(authorize -> authorize.anyExchange().permitAll());
        return http.build();
    }
}
