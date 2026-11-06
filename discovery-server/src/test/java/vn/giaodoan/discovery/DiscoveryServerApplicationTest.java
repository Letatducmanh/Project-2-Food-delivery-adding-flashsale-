package vn.giaodoan.discovery;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Khởi động Eureka Server thật trên cổng ngẫu nhiên rồi đăng ký, đọc lại và gỡ một instance thử bằng
 * REST API của Eureka. Bộ nhớ đệm đọc được tắt để danh sách phản ánh ngay thay đổi.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "management.server.port=-1",
                "eureka.server.use-read-only-response-cache=false"})
class DiscoveryServerApplicationTest {

    private static final String APP = "TEST-SERVICE";
    private static final String INSTANCE_ID = "test-service-1";

    private static final String INSTANCE_JSON = """
            {"instance": {
              "instanceId": "%s", "hostName": "localhost", "app": "%s", "ipAddr": "127.0.0.1",
              "status": "UP", "port": {"$": 9999, "@enabled": "true"},
              "dataCenterInfo": {"@class": "com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo", "name": "MyOwn"}
            }}""".formatted(INSTANCE_ID, APP);

    private final HttpClient http = HttpClient.newHttpClient();

    @Value("${local.server.port}")
    private int port;

    @Test
    void registersThenCancelsInstanceAndListReflectsIt() throws Exception {
        assertThat(get("/eureka/apps/" + APP).statusCode()).as("chưa đăng ký").isEqualTo(404);

        HttpResponse<String> registered = send(HttpRequest.newBuilder(uri("/eureka/apps/" + APP))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(INSTANCE_JSON)));
        assertThat(registered.statusCode()).isEqualTo(204);

        HttpResponse<String> listed = get("/eureka/apps");
        assertThat(listed.statusCode()).isEqualTo(200);
        assertThat(listed.body()).contains(APP).contains(INSTANCE_ID);

        HttpResponse<String> cancelled = send(HttpRequest.newBuilder(uri("/eureka/apps/" + APP + "/" + INSTANCE_ID)).DELETE());
        assertThat(cancelled.statusCode()).isEqualTo(200);

        assertThat(get("/eureka/apps/" + APP).statusCode()).as("sau khi gỡ").isEqualTo(404);
        assertThat(get("/eureka/apps").body()).doesNotContain(INSTANCE_ID);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(HttpRequest.newBuilder(uri(path)).GET());
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.header("Accept", "application/json").build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
