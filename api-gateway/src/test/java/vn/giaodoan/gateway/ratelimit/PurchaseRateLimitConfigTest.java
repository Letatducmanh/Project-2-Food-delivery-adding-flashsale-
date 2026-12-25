package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.http.client.ReactorResourceFactory;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import vn.giaodoan.gateway.ApiGatewayApplication;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestKeyPair;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Hai biến {@code FLASHSALE_PURCHASE_RATE} và {@code FLASHSALE_PURCHASE_BURST} của đường mua (tính năng 014, T092 G3;
 * FR-201, FR-401; research.md D223): đổi giá trị hợp lệ thì ngưỡng đổi theo; giá trị sai thì Gateway không khởi động và lỗi
 * nói đúng về cấu hình này.
 */
@TestPropertySource(properties = {"FLASHSALE_PURCHASE_RATE=1", "FLASHSALE_PURCHASE_BURST=3"})
class PurchaseRateLimitConfigTest extends GatewayIntegrationTest {

    private static final String PURCHASE = "/api/flashsale-service/reservations";
    private static final String SESSIONS = "/api/flashsale-service/sessions";
    private static final int RATE = 1;
    private static final int BURST = 3;

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @Test
    void validValuesMoveTheThresholdOfThePurchasePathOnly() {
        String customer = TestTokenFactory.valid("buy-config", "CUSTOMER");
        long start = System.nanoTime();
        List<EntityExchangeResult<byte[]>> answers = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            answers.add(withToken(customer).post().uri(PURCHASE).contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                    .exchange().expectBody().returnResult());
        }
        long seconds = Duration.ofNanos(System.nanoTime() - start).toSeconds();

        assertThat(answers.getFirst().getResponseHeaders().getFirst("X-RateLimit-Replenish-Rate")).isEqualTo("1");
        assertThat(answers.getFirst().getResponseHeaders().getFirst("X-RateLimit-Burst-Capacity")).isEqualTo("3");
        assertThat(answers.stream().filter(answer -> answer.getStatus().value() == 200).count())
                .as("số yêu cầu qua").isBetween((long) BURST, BURST + RATE * (seconds + 1));
        assertThat(answers.stream().filter(answer -> answer.getStatus().value() == 429)).isNotEmpty();
        withToken(customer).get().uri(SESSIONS).exchange()
                .expectHeader().valueEquals("X-RateLimit-Burst-Capacity", "20")
                .expectHeader().valueEquals("X-RateLimit-Replenish-Rate", "10");
    }

    /** Đối chứng cho hai test giá trị sai bên dưới: cùng cách khởi động, giá trị mặc định thì chạy. */
    @Test
    void theDefaultValuesStartInTheSameWay() throws Exception {
        String seen = startWith("2", "5");
        assertThat(seen).startsWith("VẪN khởi động; 40 lần mua").contains("200(còn 4)", "429(còn 0)")
                .contains("GET sessions: 200", "order-service: 200");
    }

    /** Lỗi phải nêu tên hai biến và giá trị nhận được; không khởi động vì lý do khác thì test vẫn đỏ. */
    @ParameterizedTest(name = "rate={0}, burst={1}")
    @CsvSource({"0,5", "-1,5", "2,0", "2,-1", "5,4", "5,2"})
    void anOutOfRangeValueStopsTheGatewayAndTheErrorNamesBothValues(String rate, String burst) throws Exception {
        assertThat(startWith(rate, burst)).startsWith("không khởi động")
                .contains("FLASHSALE_PURCHASE_RATE = " + rate + ",", "FLASHSALE_PURCHASE_BURST = " + burst + ".");
    }

    /** Giá trị không phải số bị chặn khi đọc cấu hình, nên lỗi chỉ nêu đúng khóa bị sai và giá trị của nó. */
    @ParameterizedTest(name = "rate={0}, burst={1}")
    @CsvSource({"abc,5,rate", "2,abc,burst"})
    void aValueThatIsNotANumberStopsTheGatewayAndTheErrorNamesIt(String rate, String burst, String key) throws Exception {
        assertThat(startWith(rate, burst)).startsWith("không khởi động")
                .contains("'app.gateway.purchase-limit." + key + "'", "\"abc\"");
    }

    /** Khởi động một Gateway khác với hai giá trị này; trả hành vi quan sát được, hoặc cả chuỗi nguyên nhân của lỗi. */
    private static String startWith(String rate, String burst) throws Exception {
        List<String> args = new ArrayList<>(List.of("--server.port=0", "--management.server.port=0",
                "--spring.data.redis.host=" + RedisTestSupport.host(),
                "--spring.data.redis.port=" + RedisTestSupport.port(),
                "--spring.security.oauth2.resourceserver.jwt.public-key-location=" + TestKeyPair.publicKeyLocation(),
                "--FLASHSALE_PURCHASE_RATE=" + rate, "--FLASHSALE_PURCHASE_BURST=" + burst));
        for (String name : SERVICE_NAMES) {
            args.add("--spring.cloud.discovery.client.simple.instances." + name + "[0].uri=" + mock().baseUrl());
        }
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ApiGatewayApplication.class)
                .initializers(PurchaseRateLimitConfigTest::useOwnNettyResources)
                .profiles("test").run(args.toArray(String[]::new))) {
            String base = "http://localhost:" + context.getEnvironment().getProperty("local.server.port");
            List<String> buys = new ArrayList<>();
            long start = System.nanoTime();
            for (int i = 0; i < 40; i++) {
                buys.add(call(base + PURCHASE, "POST"));
            }
            long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
            long passed = buys.stream().filter(answer -> answer.startsWith("200")).count();
            return "VẪN khởi động; 40 lần mua trong " + millis + " ms, " + passed + " lần qua: " + buys + "; GET sessions: " + call(base + SESSIONS, "GET")
                    + "; order-service: " + call(base + "/api/order-service/ping", "GET");
        } catch (RuntimeException ex) {
            StringBuilder causes = new StringBuilder("không khởi động");
            for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
                causes.append("\n").append(cause);
            }
            return causes.toString();
        }
    }

    /**
     * Mặc định, đóng một ứng dụng sẽ giải phóng tài nguyên Reactor Netty dùng chung cả JVM, làm hỏng service giả và Gateway
     * của các lớp test khác.
     */
    private static void useOwnNettyResources(ConfigurableApplicationContext context) {
        ((GenericApplicationContext) context).registerBean(ReactorResourceFactory.class, () -> {
            ReactorResourceFactory factory = new ReactorResourceFactory();
            factory.setUseGlobalResources(false);
            return factory;
        });
    }

    private static String call(String url, String method) throws Exception {
        try (HttpClient http = HttpClient.newHttpClient()) {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + TestTokenFactory.valid("buy-wrong", "CUSTOMER"))
                    .header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString("POST".equals(method) ? "{}" : ""))
                    .build(), HttpResponse.BodyHandlers.ofString());
            return response.statusCode() + response.headers().firstValue("X-RateLimit-Remaining")
                    .map(left -> "(còn " + left + ")").orElse("");
        }
    }
}
