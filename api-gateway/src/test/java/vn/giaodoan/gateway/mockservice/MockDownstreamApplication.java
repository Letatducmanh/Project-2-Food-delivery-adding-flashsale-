package vn.giaodoan.gateway.mockservice;

import java.util.Map;

import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.reactive.HttpHandler;
import org.springframework.http.server.reactive.ReactorHttpHandlerAdapter;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.reactive.config.EnableWebFlux;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.server.support.WebSocketHandlerAdapter;
import org.springframework.web.server.adapter.WebHttpHandlerBuilder;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

/**
 * Khởi động service giả trên cổng ngẫu nhiên, không qua Spring Boot (nên không kéo theo cấu hình
 * Gateway, Security hay Eureka của ứng dụng chính). Chỉ nằm trong {@code src/test}.
 */
@Configuration
@EnableWebFlux
public class MockDownstreamApplication {

    /** Service giả đang chạy. */
    public static final class Running implements AutoCloseable {

        private final AnnotationConfigApplicationContext context;
        private final DisposableServer server;

        private Running(AnnotationConfigApplicationContext context, DisposableServer server) {
            this.context = context;
            this.server = server;
        }

        public int port() {
            return server.port();
        }

        /** Địa chỉ gốc dùng cho {@code uri} của route test; dùng 127.0.0.1 để tránh nhầm IPv6. */
        public String baseUrl() {
            return "http://127.0.0.1:" + port();
        }

        public MockWebSocketHandler webSocketHandler() {
            return context.getBean(MockWebSocketHandler.class);
        }

        /** Bộ ghi đường dẫn mọi yêu cầu đã nhận (tính năng 008). */
        public RequestRecorder requests() {
            return context.getBean(RequestRecorder.class);
        }

        @Override
        public void close() {
            server.disposeNow();
            context.close();
        }
    }

    public static Running start() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(MockDownstreamApplication.class, MockDownstreamController.class);
        context.refresh();
        HttpHandler handler = WebHttpHandlerBuilder.applicationContext(context).build();
        DisposableServer server = HttpServer.create()
                .port(0)
                .handle(new ReactorHttpHandlerAdapter(handler))
                .bindNow();
        return new Running(context, server);
    }

    @Bean
    RequestRecorder requestRecorder() {
        return new RequestRecorder();
    }

    @Bean
    MockWebSocketHandler mockWebSocketHandler() {
        return new MockWebSocketHandler();
    }

    @Bean
    HandlerMapping webSocketMapping(MockWebSocketHandler handler) {
        return new SimpleUrlHandlerMapping(Map.of("/ws", handler), -1);
    }

    @Bean
    WebSocketHandlerAdapter webSocketHandlerAdapter() {
        return new WebSocketHandlerAdapter();
    }
}
