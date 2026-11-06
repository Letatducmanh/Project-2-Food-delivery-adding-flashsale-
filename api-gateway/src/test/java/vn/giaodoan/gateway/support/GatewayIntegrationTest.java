package vn.giaodoan.gateway.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.netty.http.client.HttpClient;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.gateway.mockservice.MockDownstreamApplication;

/**
 * Lớp cơ sở cho test tích hợp: khởi động gateway thật trên cổng ngẫu nhiên với khóa công khai tạm
 * (TestKeyPair), Redis thật (RedisTestSupport) và route test trỏ tới service giả.
 *
 * <p>{@link #client()} tự gắn sẵn token hợp lệ (vai trò CUSTOMER) nên test US2 không vỡ khi US3 bật
 * xác thực. Test cần "không token" dùng {@link #anonymous()}; cần token khác dùng {@link #withToken}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class GatewayIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> ERROR_FIELDS = Set.of("code", "message", "timestamp", "traceId");

    /** Service giả dùng chung cho cả JVM test. */
    private static final MockDownstreamApplication.Running MOCK = MockDownstreamApplication.start();

    /** Sáu tên service có route thật trong application.yml; mỗi tên có một instance tĩnh trỏ tới service giả. */
    protected static final List<String> SERVICE_NAMES = List.of(
            "identity-service", "restaurant-service", "order-service",
            "payment-service", "flashsale-service", "notification-service");

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        RedisTestSupport.register(registry);
        registry.add("spring.security.oauth2.resourceserver.jwt.public-key-location", TestKeyPair::publicKeyLocation);
        // Eureka tắt ở profile test; instance khai báo tĩnh (SimpleDiscoveryClient) vì cổng service giả chọn lúc chạy
        for (String name : SERVICE_NAMES) {
            registry.add("spring.cloud.discovery.client.simple.instances." + name + "[0].uri", MOCK::baseUrl);
        }
    }

    @Value("${local.server.port}")
    private int port;

    /** Cổng HTTP ngẫu nhiên của gateway đang chạy trong test. */
    protected int port() {
        return port;
    }

    protected static MockDownstreamApplication.Running mock() {
        return MOCK;
    }

    /** Client có sẵn header {@code Authorization} với token hợp lệ, vai trò mặc định CUSTOMER. */
    protected WebTestClient client() {
        return withToken(TestTokenFactory.valid("1", "CUSTOMER"));
    }

    /** Client gắn token cho trước. */
    protected WebTestClient withToken(String token) {
        return builder().defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token).build();
    }

    /** Client không có header {@code Authorization}. */
    protected WebTestClient anonymous() {
        return builder().build();
    }

    private WebTestClient.Builder builder() {
        // Mỗi yêu cầu một kết nối mới: Reactor Netty đóng kết nối sau khi từ chối yêu cầu có Upgrade: websocket,
        // nên dùng lại kết nối trong pool chung của client làm test chập chờn "Connection prematurely closed"
        return WebTestClient.bindToServer(new ReactorClientHttpConnector(HttpClient.newConnection()))
                .baseUrl("http://localhost:" + port)
                .responseTimeout(Duration.ofSeconds(10));
    }

    /**
     * Khẳng định phản hồi là lỗi chuẩn: đúng mã HTTP, đúng bốn trường, {@code code} khớp,
     * {@code message} không rỗng, {@code timestamp} là ISO-8601, và {@code traceId} bằng header
     * {@code X-Correlation-Id} của chính phản hồi đó.
     */
    protected void assertStandardError(WebTestClient.ResponseSpec response, int status, String code) {
        assertStandardError(response.expectStatus().isEqualTo(status).expectBody().returnResult(), code);
    }

    /** Như trên cho phản hồi đã đọc xong (mã trạng thái do người gọi tự kiểm). */
    protected void assertStandardError(EntityExchangeResult<byte[]> result, String code) {
        assertThat(result.getResponseHeaders().getContentType())
                .as("Content-Type của lỗi chuẩn")
                .isNotNull()
                .satisfies(type -> assertThat(MediaType.APPLICATION_JSON.isCompatibleWith(type)).isTrue());

        @SuppressWarnings("unchecked")
        Map<String, Object> body = JSON.readValue(result.getResponseBody(), Map.class);
        assertThat(body.keySet()).as("bốn trường của lỗi chuẩn").containsExactlyInAnyOrderElementsOf(ERROR_FIELDS);
        assertThat(body.get("code")).isEqualTo(code);
        assertThat((String) body.get("message")).isNotBlank();
        assertThat(Instant.parse((String) body.get("timestamp"))).isNotNull();

        String correlationId = result.getResponseHeaders().getFirst("X-Correlation-Id");
        assertThat(correlationId).as("header X-Correlation-Id của phản hồi").isNotBlank();
        assertThat(UUID.fromString(correlationId)).isNotNull();
        assertThat(body.get("traceId")).as("traceId bằng X-Correlation-Id").isEqualTo(correlationId);
    }
}
