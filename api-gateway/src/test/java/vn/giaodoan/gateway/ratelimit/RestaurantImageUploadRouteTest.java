package vn.giaodoan.gateway.ratelimit;

import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Giới hạn kích thước theo route của ảnh quán (specs/007-anh-mo-ta-quan/contracts/gateway-delta.md mục 1.3; research.md
 * D70; FR-016): {@code PUT /restaurants/me/logo} và {@code PUT /restaurants/me/cover} chấp nhận thân tới 6 MiB do route
 * {@code restaurant-service-restaurant-image-upload} (ảnh 5 MiB cộng khoảng 1 MiB phần biểu mẫu). {@code PUT
 * /restaurants/me/description}, {@code DELETE} và {@code GET} giữ 1 MiB của route chung. Route tải ảnh món (005) và route
 * nộp hồ sơ (004, 21 MiB) không hồi quy.
 *
 * <p>MỌI mức kích thước là bội số của {@code MIB = 1024 * 1024} byte ({@code 6MB} trong cấu hình là {@code DataSize}, MB =
 * 1024 * 1024 byte). {@code RequestSize} chỉ đọc {@code Content-Length}; thân chunked không bị đo (restaurant-service tự
 * chặn 5 MiB mỗi ảnh).
 */
class RestaurantImageUploadRouteTest extends GatewayIntegrationTest {

    private static final int MIB = 1024 * 1024;
    private static final String BASE = "/api/restaurant-service";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    private WebTestClient merchant() {
        return withToken(TestTokenFactory.valid("42", "MERCHANT"));
    }

    private WebTestClient.ResponseSpec send(HttpMethod method, String path, int bytes) {
        return merchant().method(method).uri(path)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(new byte[bytes])
                .exchange();
    }

    private void assertReaches(HttpMethod method, String path, int bytes) {
        send(method, path, bytes)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.bytes").isEqualTo(bytes)
                .jsonPath("$.contentLength").isEqualTo(bytes)
                .jsonPath("$.transferEncoding").isEqualTo("");
    }

    static Stream<String> imagePaths() {
        return Stream.of(BASE + "/restaurants/me/logo", BASE + "/restaurants/me/cover");
    }

    // ===== hai đường đặt ảnh quán: giới hạn 6 MiB =====

    @ParameterizedTest(name = "PUT {0} 100 KiB → tới service")
    @MethodSource("imagePaths")
    void aSmallBodyReachesTheService(String path) {
        assertReaches(HttpMethod.PUT, path, 100 * 1024);
    }

    @ParameterizedTest(name = "PUT {0} 5 MiB → 200")
    @MethodSource("imagePaths")
    void fiveMebibytesReachTheService(String path) {
        assertReaches(HttpMethod.PUT, path, 5 * MIB);
    }

    @ParameterizedTest(name = "PUT {0} đúng 6 MiB (6 291 456 byte) → 200")
    @MethodSource("imagePaths")
    void exactlySixMebibytesPass(String path) {
        assertReaches(HttpMethod.PUT, path, 6 * MIB);
    }

    @ParameterizedTest(name = "PUT {0} 6 MiB + 1 byte → 413 PAYLOAD_TOO_LARGE")
    @MethodSource("imagePaths")
    void oneByteOverSixMebibytesIs413(String path) {
        assertStandardError(send(HttpMethod.PUT, path, 6 * MIB + 1), 413, "PAYLOAD_TOO_LARGE");
    }

    @ParameterizedTest(name = "PUT {0} 22 MiB → 413 PAYLOAD_TOO_LARGE")
    @MethodSource("imagePaths")
    void twentyTwoMebibytesIs413(String path) {
        assertStandardError(send(HttpMethod.PUT, path, 22 * MIB), 413, "PAYLOAD_TOO_LARGE");
    }

    @ParameterizedTest(name = "PUT {0} có giới hạn tần suất")
    @MethodSource("imagePaths")
    void theUploadRouteKeepsTheRateLimit(String path) {
        merchant().put().uri(path)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(new byte[16])
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-RateLimit-Remaining");
    }

    // ===== mọi đường khác giữ 1 MiB (route chung) =====

    @Test
    void twoMebibytesPutToTheDescriptionIs413() {
        assertStandardError(send(HttpMethod.PUT, BASE + "/restaurants/me/description", 2 * MIB), 413,
                "PAYLOAD_TOO_LARGE");
    }

    @ParameterizedTest(name = "{0} {1} 2 MiB → 413 vì chỉ PUT dùng route tải ảnh")
    @MethodSource("otherMethodsOnTheImagePaths")
    void onlyPutUsesTheUploadRoute(HttpMethod method, String path) {
        assertStandardError(send(method, path, 2 * MIB), 413, "PAYLOAD_TOO_LARGE");
    }

    static Stream<Arguments> otherMethodsOnTheImagePaths() {
        return imagePaths().flatMap(path -> Stream.of(HttpMethod.DELETE, HttpMethod.POST)
                .map(method -> Arguments.of(method, path)));
    }

    @ParameterizedTest(name = "GET {0} đi qua route chung")
    @MethodSource("imagePaths")
    void aGetToTheOwnerImageGoesThroughTheCommonRoute(String path) {
        merchant().get().uri(path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("GET")
                .jsonPath("$.path").isEqualTo(path.substring(BASE.length()));
    }

    @ParameterizedTest(name = "PUT {0} 2 MiB → 413 vì không phải đường ảnh quán")
    @ValueSource(strings = {"/restaurants/me/logo/x", "/restaurants/me/logos", "/restaurants/me/dishes/31/price",
            "/restaurants/me/operating-status"})
    void otherPutPathsKeepOneMebibyte(String path) {
        assertStandardError(send(HttpMethod.PUT, BASE + path, 2 * MIB), 413, "PAYLOAD_TOO_LARGE");
    }

    // ===== không hồi quy =====

    @Test
    void theDishUploadRouteOf005StillAcceptsSixMebibytes() {
        assertReaches(HttpMethod.POST, BASE + "/restaurants/me/dishes", 6 * MIB);
        assertReaches(HttpMethod.PUT, BASE + "/restaurants/me/dishes/31", 6 * MIB);
    }

    @Test
    void theRestaurantSubmissionRouteOf004StillAccepts21Mebibytes() {
        assertReaches(HttpMethod.POST, BASE + "/restaurants/me", 21 * MIB);
    }
}
