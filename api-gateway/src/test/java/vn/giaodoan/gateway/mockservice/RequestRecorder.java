package vn.giaodoan.gateway.mockservice;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Ghi lại đường dẫn THÔ (chưa giải mã) của MỌI yêu cầu tới service giả, trước khi chọn hàm xử lý, kể cả yêu cầu không khớp
 * đường nào (service giả trả 404). Test dùng để khẳng định Gateway KHÔNG chuyển tiếp một yêu cầu (tính năng 008, đường
 * {@code /internal/**} bị chặn, specs/008-order-service/contracts/gateway-delta.md G1–G3, G9). Service giả dùng chung cả
 * JVM test, nên test xóa bản ghi trước khi gọi và chỉ lọc đường mình quan tâm.
 */
public class RequestRecorder implements WebFilter {

    private final List<String> rawPaths = new CopyOnWriteArrayList<>();

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        rawPaths.add(exchange.getRequest().getURI().getRawPath());
        return chain.filter(exchange);
    }

    /** Đường dẫn thô đã nhận, theo thứ tự, từ lần {@link #clear()} gần nhất. */
    public List<String> rawPaths() {
        return List.copyOf(rawPaths);
    }

    public void clear() {
        rawPaths.clear();
    }
}
