package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

/**
 * Đường IPN của VNPay (chính thức từ tính năng 011) công khai và không bị giới hạn tần suất: từ chối nhầm IPN làm mất
 * đơn đã trả tiền. {@code /vnpay/return} không còn là đường công khai (D158): khách quay về qua giao diện, không qua
 * Gateway, nên đường này cần token như mọi đường khác của payment-service.
 */
class PublicVnpayRouteTest extends GatewayIntegrationTest {

    private static final String IPN = "/api/payment-service/vnpay/ipn";
    private static final String RETURN = "/api/payment-service/vnpay/return";

    @Test
    void hundredCallsFromOneAddressNeverGet429Or401() {
        WebClient webClient = WebClient.builder().baseUrl("http://localhost:" + port()).build();

        List<Integer> statuses = Flux.range(0, 100)
                .flatMap(i -> webClient.get().uri(IPN)
                        .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())), 25)
                .collectList()
                .block(Duration.ofSeconds(30));

        assertThat(statuses).hasSize(100).containsOnly(200);
    }

    @Test
    void noRateLimitHeadersOnTheIpnRoute() {
        anonymous().get().uri(IPN)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("X-RateLimit-Remaining");
    }

    /** D158: không còn route và đường công khai cho {@code /vnpay/return}; không token thì {@code 401}. */
    @Test
    void theReturnPathIsNoLongerPublicAndNeedsAToken() {
        assertStandardError(anonymous().get().uri(RETURN).exchange(), 401, "UNAUTHENTICATED");
    }
}
