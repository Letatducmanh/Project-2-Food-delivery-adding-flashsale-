package vn.giaodoan.gateway.support;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.cloud.gateway.handler.predicate.PredicateDefinition;
import org.springframework.cloud.gateway.filter.FilterDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Flux;

/**
 * Route chỉ có trong test, thêm vào cạnh sáu route thật bằng một {@code RouteDefinitionLocator} (danh sách
 * route trong tệp profile sẽ thay thế cả danh sách thật nên không đặt ở {@code application-test.yml}):
 * <ul>
 *   <li>{@code /api/upload-test/**}: route upload mẫu, cần đăng nhập, {@code RequestSize} 10MB;</li>
 *   <li>{@code /api/public-limited/**}: route CÔNG KHAI có {@code RequestRateLimiter}, để kiểm khóa {@code ip:}
 *       và hành vi khi Redis lỗi mà không bị kiểm tra thu hồi (cần đăng nhập) chặn trước.
 *       Đã khai báo trong {@code app.gateway.public-paths} ở {@code application-test.yml}.</li>
 * </ul>
 * Cả hai trỏ tới service giả qua instance tĩnh của {@code order-service}.
 */
@Configuration(proxyBeanMethods = false)
public class TestRoutesConfig {

    @Bean
    RouteDefinitionLocator testRouteDefinitions() {
        return () -> Flux.just(
                route("test-upload", "/api/upload-test/**", filter("RequestSize", Map.of("maxSize", "10MB"))),
                route("test-public-limited", "/api/public-limited/**", rateLimiter()));
    }

    private static RouteDefinition route(String id, String path, FilterDefinition extra) {
        RouteDefinition route = new RouteDefinition();
        route.setId(id);
        route.setUri(URI.create("lb://order-service"));
        route.setPredicates(List.of(new PredicateDefinition("Path=" + path)));
        route.setFilters(List.of(new FilterDefinition("StripPrefix=2"), extra));
        return route;
    }

    private static FilterDefinition rateLimiter() {
        return filter("RequestRateLimiter", Map.of(
                "redis-rate-limiter.replenishRate", "10",
                "redis-rate-limiter.burstCapacity", "20",
                "redis-rate-limiter.requestedTokens", "1",
                "key-resolver", "#{@principalOrIpKeyResolver}"));
    }

    private static FilterDefinition filter(String name, Map<String, String> args) {
        FilterDefinition filter = new FilterDefinition();
        filter.setName(name);
        filter.setArgs(args);
        return filter;
    }
}
