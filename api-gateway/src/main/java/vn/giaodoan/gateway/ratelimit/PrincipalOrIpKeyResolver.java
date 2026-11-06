package vn.giaodoan.gateway.ratelimit;

import java.net.InetSocketAddress;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Khóa đếm của {@code RequestRateLimiter} (FR-030): {@code user:<sub>} cho người dùng đã xác thực bằng JWT,
 * {@code ip:<địa chỉ nguồn>} cho người chưa đăng nhập.
 *
 * <p>KHÔNG BAO GIỜ đọc header {@code X-User-Id} (người gọi tự gửi được, né giới hạn bằng cách đổi giá trị):
 * danh tính lấy từ ngữ cảnh bảo mật do chính cổng đã xác thực. Địa chỉ nguồn là địa chỉ kết nối TCP, không
 * tin {@code X-Forwarded-For}; sau này có Nginx đứng trước thì mới tin giá trị do Nginx đặt. Trên Docker Desktop
 * (Windows) địa chỉ này có thể bị NAT thành một địa chỉ chung (hạn chế đã biết).
 *
 * <p>Tên bean {@code principalOrIpKeyResolver} được tham chiếu ở {@code application.yml}.
 */
@Component("principalOrIpKeyResolver")
public class PrincipalOrIpKeyResolver implements KeyResolver {

    static final String USER_PREFIX = "user:";
    static final String IP_PREFIX = "ip:";

    @Override
    public Mono<String> resolve(ServerWebExchange exchange) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(authentication -> authentication instanceof JwtAuthenticationToken && authentication.isAuthenticated())
                .map(Authentication::getName)
                .map(subject -> USER_PREFIX + subject)
                .switchIfEmpty(Mono.fromSupplier(() -> IP_PREFIX + sourceAddress(exchange)));
    }

    private static String sourceAddress(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        if (remote == null || remote.getAddress() == null) {
            return "unknown";
        }
        return remote.getAddress().getHostAddress();
    }
}
