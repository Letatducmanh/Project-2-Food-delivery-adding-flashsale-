package vn.giaodoan.gateway.filter;

import java.util.stream.Collectors;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Danh tính chỉ đi một chiều từ cổng xuống service (FR-019 đến FR-021):
 * <ul>
 *   <li>luôn xóa {@code X-User-Id}, {@code X-User-Roles} do người gọi gửi, kể cả ở route công khai;</li>
 *   <li>luôn xóa {@code Authorization}: service không giải mã JWT nên không cần nhận token;</li>
 *   <li>nếu yêu cầu đã xác thực thì đặt {@code X-User-Id} = {@code sub} và {@code X-User-Roles} = mã vai trò
 *       viết hoa nối bằng dấu phẩy, không khoảng trắng, không tiền tố {@code ROLE_}. Không có vai trò thì
 *       {@code X-User-Roles} có giá trị rỗng (nghĩa là không có vai trò).</li>
 * </ul>
 * Route công khai không có xác thực trong ngữ cảnh bảo mật nên không bao giờ nhận hai header danh tính.
 */
@Component
@Order(-1)
public class IdentityHeaderGlobalFilter implements GlobalFilter {

    public static final String USER_ID = "X-User-Id";
    public static final String USER_ROLES = "X-User-Roles";

    private static final String ROLE_PREFIX = "ROLE_";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(Authentication::isAuthenticated)
                .map(authentication -> forward(exchange, authentication))
                .switchIfEmpty(Mono.fromSupplier(() -> forward(exchange, null)))
                .flatMap(chain::filter);
    }

    private static ServerWebExchange forward(ServerWebExchange exchange, Authentication authentication) {
        return exchange.mutate().request(request -> request.headers(headers -> {
            headers.remove(USER_ID);
            headers.remove(USER_ROLES);
            headers.remove(HttpHeaders.AUTHORIZATION);
            if (authentication != null) {
                headers.set(USER_ID, authentication.getName());
                headers.set(USER_ROLES, roles(authentication));
            }
        })).build();
    }

    private static String roles(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .collect(Collectors.joining(","));
    }
}
