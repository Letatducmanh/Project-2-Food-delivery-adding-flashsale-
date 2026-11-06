package vn.giaodoan.gateway.routing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

/** Thời gian chờ phản hồi được rút ngắn xuống 1 giây để test chạy nhanh; giá trị thật ở application.yml. */
@TestPropertySource(properties = "spring.cloud.gateway.server.webflux.httpclient.response-timeout=1s")
class DownstreamFailureTest extends GatewayIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void slowServiceIs504() {
        assertStandardError(client().get().uri("/api/order-service/slow?ms=3000").exchange(), 504, "GATEWAY_TIMEOUT");
    }

    @Test
    void connectionClosedBeforeResponseIs502() {
        assertStandardError(client().get().uri("/api/order-service/abort").exchange(), 502, "BAD_GATEWAY");
    }

    @Test
    void errorMessagesLeakNoInternalDetail() {
        for (String path : new String[] {"/api/order-service/slow?ms=3000", "/api/order-service/abort"}) {
            byte[] body = client().get().uri(path).exchange().expectBody().returnResult().getResponseBody();
            @SuppressWarnings("unchecked")
            Map<String, Object> json = JSON.readValue(body, Map.class);
            assertThat((String) json.get("message"))
                    .doesNotContain("127.0.0.1", "localhost", "Exception", "java.", "netty", "reactor", "timeout");
        }
    }
}
