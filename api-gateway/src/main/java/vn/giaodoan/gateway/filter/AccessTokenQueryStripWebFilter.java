package vn.giaodoan.gateway.filter;

import java.net.URI;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

/**
 * Gỡ tham số {@code access_token} khỏi URL của MỌI yêu cầu ngay sau khi chuỗi bảo mật đã đọc nó và TRƯỚC khi
 * định tuyến. Nếu để đến filter của route thì log DEBUG của {@code RoutePredicateHandlerMapping} (ghi nguyên
 * URL của yêu cầu) đã chứa token. Ở route thường tham số không có tác dụng xác thực (chỉ đường WebSocket đọc
 * nó) nhưng vẫn bị gỡ để token người dùng không bao giờ tới service hay vào log. Bản
 * {@code RemoveRequestParameter=access_token} ở route WebSocket giữ làm lớp bảo vệ thứ hai.
 *
 * <p>Order -90: sau {@code WebFilterChainProxy} của Spring Security (-100) nên bước xác thực vẫn đọc được token.
 */
@Component
@Order(-90)
public class AccessTokenQueryStripWebFilter implements WebFilter {

    static final String PARAMETER = "access_token";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!exchange.getRequest().getQueryParams().containsKey(PARAMETER)) {
            return chain.filter(exchange);
        }
        URI stripped = UriComponentsBuilder.fromUri(exchange.getRequest().getURI())
                .replaceQueryParam(PARAMETER)
                .build(true)
                .toUri();
        if (!StringUtils.hasLength(stripped.getRawQuery())) {
            stripped = URI.create(stripped.toString().replaceAll("\\?$", ""));
        }
        URI uri = stripped;
        return chain.filter(exchange.mutate().request(request -> request.uri(uri)).build());
    }
}
