package vn.giaodoan.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import vn.giaodoan.gateway.config.GatewayProperties;

/**
 * Chuỗi thứ ba cho {@code app.gateway.ws-token-paths}: trình duyệt không đặt được header khi mở WebSocket nên
 * đường này còn nhận token ở tham số {@code access_token} trên URL (ngoài header {@code Authorization}).
 * Chỉ chuỗi này bật {@code setAllowUriQueryParameter(true)}; các chuỗi khác bỏ qua tham số đó.
 * Cũng kiểm thu hồi và áp luật vai trò như chuỗi mặc định.
 */
@Configuration(proxyBeanMethods = false)
public class WebSocketSecurityConfig {

    @Bean
    @Order(SecurityChains.WEBSOCKET)
    SecurityWebFilterChain webSocketChain(ServerHttpSecurity http, GatewayProperties properties,
            ReactiveJwtDecoder decoder, JwtRolesConverter roles, GatewayAuthenticationEntryPoint entryPoint,
            GatewayAccessDeniedHandler accessDeniedHandler, RevocationChecker checker) {
        ServerBearerTokenAuthenticationConverter tokenConverter = new ServerBearerTokenAuthenticationConverter();
        tokenConverter.setAllowUriQueryParameter(true);

        SecurityChains.stateless(http, entryPoint, accessDeniedHandler);
        http.securityMatcher(SecurityChains.paths(properties.wsTokenPaths()));
        SecurityChains.bearer(http, decoder, roles, entryPoint, accessDeniedHandler, tokenConverter);
        SecurityChains.revocation(http, checker, entryPoint);
        http.authorizeExchange(authorize -> SecurityChains.roleRulesThenAuthenticated(authorize, properties.roleRules()));
        return http.build();
    }
}
