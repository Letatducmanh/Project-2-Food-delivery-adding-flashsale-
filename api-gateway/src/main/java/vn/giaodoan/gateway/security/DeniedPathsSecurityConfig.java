package vn.giaodoan.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import vn.giaodoan.gateway.config.GatewayProperties;

/**
 * Chuỗi đứng đầu cho {@code app.gateway.denied-paths} (đường quản trị nội bộ, FR-033): không có bộ xác thực,
 * mọi yêu cầu → 403, có token hay không đều vậy. Kiểm trước xác thực nên người ngoài không phân biệt được
 * "cần token" với "bị chặn".
 */
@Configuration(proxyBeanMethods = false)
public class DeniedPathsSecurityConfig {

    @Bean
    @Order(SecurityChains.DENIED)
    SecurityWebFilterChain deniedPathsChain(ServerHttpSecurity http, GatewayProperties properties,
            GatewayAuthenticationEntryPoint entryPoint, GatewayAccessDeniedHandler accessDeniedHandler) {
        SecurityChains.stateless(http, entryPoint, accessDeniedHandler);
        // Yêu cầu chưa xác thực bị từ chối cũng phải ra 403 chứ không phải 401
        http.exceptionHandling(handling -> handling.authenticationEntryPoint(
                (exchange, ex) -> accessDeniedHandler.handle(exchange, new AccessDeniedException("Đường bị chặn"))));
        http.securityMatcher(SecurityChains.paths(properties.deniedPaths()));
        http.authorizeExchange(authorize -> authorize.anyExchange().denyAll());
        return http.build();
    }
}
