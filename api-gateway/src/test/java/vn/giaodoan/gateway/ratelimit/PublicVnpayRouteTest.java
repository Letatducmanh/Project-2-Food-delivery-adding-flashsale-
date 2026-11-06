package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

/** Hai route VNPay (tạm) công khai và không bị giới hạn tần suất: từ chối nhầm IPN làm mất đơn đã trả tiền. */
class PublicVnpayRouteTest extends GatewayIntegrationTest {

    @ParameterizedTest
    @ValueSource(strings = {"/api/payment-service/vnpay/ipn", "/api/payment-service/vnpay/return"})
    void hundredCallsFromOneAddressNeverGet429Or401(String path) {
        WebClient webClient = WebClient.builder().baseUrl("http://localhost:" + port()).build();

        List<Integer> statuses = Flux.range(0, 100)
                .flatMap(i -> webClient.get().uri(path)
                        .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())), 25)
                .collectList()
                .block(Duration.ofSeconds(30));

        assertThat(statuses).hasSize(100).containsOnly(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/payment-service/vnpay/ipn", "/api/payment-service/vnpay/return"})
    void noRateLimitHeadersOnVnpayRoutes(String path) {
        anonymous().get().uri(path)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("X-RateLimit-Remaining");
    }
}
