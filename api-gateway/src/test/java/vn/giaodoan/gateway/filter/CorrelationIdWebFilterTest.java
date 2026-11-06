package vn.giaodoan.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.security.web.server.WebFilterChainProxy;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.server.WebFilter;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

class CorrelationIdWebFilterTest extends GatewayIntegrationTest {

    private static final String HEADER = "X-Correlation-Id";

    @Autowired
    private ApplicationContext context;

    @Test
    void generatesUuidWhenHeaderMissing() {
        String id = client().get().uri("/api/order-service/ping").exchange()
                .expectStatus().isOk()
                .returnResult(String.class).getResponseHeaders().getFirst(HEADER);

        assertThat(UUID.fromString(id)).isNotNull();
    }

    @Test
    void replacesHeaderThatIsNotUuid() {
        String id = client().get().uri("/api/order-service/ping")
                .header(HEADER, "khong-phai-uuid")
                .exchange()
                .returnResult(String.class).getResponseHeaders().getFirst(HEADER);

        assertThat(id).isNotEqualTo("khong-phai-uuid");
        assertThat(UUID.fromString(id)).isNotNull();
    }

    @Test
    void keepsValidUuidAndDownstreamReceivesSameValue() {
        String incoming = UUID.randomUUID().toString();

        client().get().uri("/api/order-service/echo")
                .header(HEADER, incoming)
                .exchange()
                .expectHeader().valueEquals(HEADER, incoming)
                .expectBody()
                .jsonPath("$.headers['x-correlation-id'][0]").isEqualTo(incoming);
    }

    @Test
    void downstreamReceivesGeneratedValueWhenHeaderIsInvalid() {
        String responseId = client().get().uri("/api/order-service/echo")
                .header(HEADER, "khong-phai-uuid")
                .exchange()
                .returnResult(String.class).getResponseHeaders().getFirst(HEADER);

        assertThat(UUID.fromString(responseId)).isNotNull();
        client().get().uri("/api/order-service/echo")
                .header(HEADER, responseId)
                .exchange()
                .expectBody()
                .jsonPath("$.headers['x-correlation-id'][0]").isEqualTo(responseId);
    }

    @Test
    void runsBeforeSecurityFilterChain() {
        List<WebFilter> filters = orderedFilters();

        assertThat(indexOf(filters, CorrelationIdWebFilter.class))
                .isLessThan(indexOf(filters, WebFilterChainProxy.class));
    }

    @Test
    void runsBeforeCorsFilter() {
        List<WebFilter> filters = orderedFilters();

        assertThat(indexOf(filters, CorrelationIdWebFilter.class))
                .isLessThan(indexOf(filters, CorsWebFilter.class));
    }

    /** Thứ tự mà WebHttpHandlerBuilder dùng để dựng chuỗi filter. */
    private List<WebFilter> orderedFilters() {
        return context.getBeanProvider(WebFilter.class).orderedStream().toList();
    }

    private static int indexOf(List<WebFilter> filters, Class<? extends WebFilter> type) {
        return IntStream.range(0, filters.size())
                .filter(i -> type.isInstance(filters.get(i)))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Không có filter " + type.getSimpleName()));
    }
}
