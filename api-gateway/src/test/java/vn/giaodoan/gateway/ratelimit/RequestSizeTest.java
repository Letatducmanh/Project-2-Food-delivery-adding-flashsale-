package vn.giaodoan.gateway.ratelimit;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

/**
 * Giới hạn kích thước (FR-031): 1MB mặc định theo route, route upload mẫu {@code /api/upload-test/**} 10MB
 * (khai báo trong TestRoutesConfig). Hành vi với thân chunked được ghi ở research.md mục 3 việc 2.
 */
class RequestSizeTest extends GatewayIntegrationTest {

    private static final int MB = 1024 * 1024;

    @Test
    void twoMegabytesWithContentLengthToNormalRouteIs413StandardError() {
        assertStandardError(
                client().post().uri("/api/order-service/upload")
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .bodyValue(new byte[2 * MB])
                        .exchange(),
                413, "PAYLOAD_TOO_LARGE");
    }

    @Test
    void oneHundredKilobytesToNormalRouteIsAllowed() {
        client().post().uri("/api/order-service/upload")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(new byte[100 * 1024])
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.bytes").isEqualTo(100 * 1024);
    }

    @Test
    void tenMegabytesWithContentLengthToUploadRouteIsAllowed() {
        client().post().uri("/api/upload-test/upload")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(new byte[10 * MB])
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.bytes").isEqualTo(10 * MB);
    }

    @Test
    void elevenMegabytesToUploadRouteIs413() {
        assertStandardError(
                client().post().uri("/api/upload-test/upload")
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .bodyValue(new byte[11 * MB])
                        .exchange(),
                413, "PAYLOAD_TOO_LARGE");
    }

    /**
     * HẠN CHẾ ĐÃ BIẾT (quan sát 2026-10-31, research.md mục 3 việc 2): {@code RequestSize} của Gateway 5.0.4 chỉ
     * đọc header {@code Content-Length}. Thân chunked (không có Content-Length) KHÔNG bị giới hạn: 2MB chunked tới
     * route 1MB vẫn tới service. Test khẳng định đúng hành vi đó để thất bại nếu bản Gateway sau này đổi.
     */
    @Test
    void chunkedBodyIsNotLimitedByRequestSize() {
        chunked("/api/order-service/upload", 2)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.bytes").isEqualTo(2 * MB)
                .jsonPath("$.transferEncoding").isEqualTo("chunked")
                .jsonPath("$.contentLength").isEqualTo(-1);
    }

    @Test
    void chunkedTenMegabytesToUploadRouteIsAllowed() {
        chunked("/api/upload-test/upload", 10)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.bytes").isEqualTo(10 * MB)
                .jsonPath("$.transferEncoding").isEqualTo("chunked");
    }

    @Test
    void contentLengthBodyIsForwardedWithContentLength() {
        client().post().uri("/api/order-service/upload")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(new byte[1024])
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.contentLength").isEqualTo(1024)
                .jsonPath("$.transferEncoding").isEqualTo("");
    }

    /** Thân gửi dạng chunked (không có Content-Length): {@code megabytes} khối, mỗi khối 1MB. */
    private WebTestClient.ResponseSpec chunked(String path, int megabytes) {
        return client().post().uri(path)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(Flux.range(0, megabytes).map(i -> new byte[MB]), byte[].class)
                .exchange();
    }
}
