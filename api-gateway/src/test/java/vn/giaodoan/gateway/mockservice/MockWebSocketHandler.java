package vn.giaodoan.gateway.mockservice;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Handler WebSocket giả ở {@code /ws}: chấp nhận bắt tay, ghi lại header và chuỗi truy vấn của
 * yêu cầu bắt tay (để test đọc {@code X-User-Id}, {@code X-User-Roles} và kiểm tra không có
 * {@code Authorization}/{@code access_token}), nhận khung STOMP {@code CONNECT} và trả {@code CONNECTED}.
 */
public class MockWebSocketHandler implements WebSocketHandler {

    /**
     * @param path    đường dẫn bắt tay
     * @param query   chuỗi truy vấn thô, null nếu không có
     * @param headers header của yêu cầu bắt tay, khóa viết thường
     */
    public record Handshake(String path, String query, Map<String, List<String>> headers) {
    }

    private final AtomicReference<Handshake> lastHandshake = new AtomicReference<>();

    /** Lần bắt tay gần nhất, null nếu chưa có. */
    public Handshake lastHandshake() {
        return lastHandshake.get();
    }

    public void reset() {
        lastHandshake.set(null);
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        var info = session.getHandshakeInfo();
        Map<String, List<String>> headers = new LinkedHashMap<>();
        info.getHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values));
        lastHandshake.set(new Handshake(info.getUri().getPath(), info.getUri().getRawQuery(), headers));

        Flux<WebSocketMessage> replies = session.receive()
                .map(WebSocketMessage::getPayloadAsText)
                .filter(frame -> frame.startsWith("CONNECT") || frame.startsWith("STOMP"))
                .map(frame -> session.textMessage("CONNECTED\nversion:1.2\n\n\0"));
        return session.send(replies);
    }
}
