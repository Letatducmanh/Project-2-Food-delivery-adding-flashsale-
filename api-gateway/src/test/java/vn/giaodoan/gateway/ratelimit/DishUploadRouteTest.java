package vn.giaodoan.gateway.ratelimit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import java.util.stream.Stream;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Giới hạn kích thước theo route của thực đơn (specs/005-thuc-don/contracts/gateway-delta.md mục 2 và 5; research.md
 * D22): hai đường tải ảnh món, {@code POST /restaurants/me/dishes} (thêm món) và {@code PUT /restaurants/me/dishes/{id}}
 * (sửa món), chấp nhận thân tới 6 MiB do route {@code restaurant-service-dish-upload} (T030); mọi đường khác của
 * restaurant-service giữ 1 MiB của route chung, và route tải hồ sơ của 004 vẫn nhận 21 MiB (không hồi quy).
 *
 * <p>MỌI mức kích thước trong test là bội số của {@code MIB = 1024 * 1024} byte: {@code 6MB} trong cấu hình là kiểu
 * {@code DataSize} (MB = 1024 * 1024 byte), tức 6 MiB = 6 291 456 byte. Như {@code RestaurantUploadRouteTest},
 * {@code RequestSize} chỉ đọc {@code Content-Length}; thân chunked không bị đo (restaurant-service tự chặn 5 MiB mỗi ảnh).
 */
class DishUploadRouteTest extends GatewayIntegrationTest {

    private static final int MIB = 1024 * 1024;
    private static final String BASE = "/api/restaurant-service";
    private static final String ADD_DISH = BASE + "/restaurants/me/dishes";
    private static final String EDIT_DISH = BASE + "/restaurants/me/dishes/31";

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

    static Stream<Arguments> uploadRoutes() {
        return Stream.of(Arguments.of(HttpMethod.POST, ADD_DISH), Arguments.of(HttpMethod.PUT, EDIT_DISH));
    }

    private void assertReaches(HttpMethod method, String path, int bytes) {
        send(method, path, bytes)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.bytes").isEqualTo(bytes)
                .jsonPath("$.contentLength").isEqualTo(bytes)
                .jsonPath("$.transferEncoding").isEqualTo("");
    }

    // ===== hai đường tải ảnh món: giới hạn 6 MiB =====

    @ParameterizedTest(name = "{0} {1} 100 KiB → tới service")
    @MethodSource("uploadRoutes")
    void aSmallBodyReachesTheService(HttpMethod method, String path) {
        assertReaches(method, path, 100 * 1024);
    }

    @ParameterizedTest(name = "{0} {1} 5 MiB → 200")
    @MethodSource("uploadRoutes")
    void fiveMebibytesReachTheService(HttpMethod method, String path) {
        assertReaches(method, path, 5 * MIB);
    }

    @ParameterizedTest(name = "{0} {1} đúng 6 MiB (6 291 456 byte) → 200")
    @MethodSource("uploadRoutes")
    void exactlySixMebibytesPass(HttpMethod method, String path) {
        assertReaches(method, path, 6 * MIB);
    }

    @ParameterizedTest(name = "{0} {1} 6 MiB + 1 byte → 413 PAYLOAD_TOO_LARGE")
    @MethodSource("uploadRoutes")
    void oneByteOverSixMebibytesIs413(HttpMethod method, String path) {
        assertStandardError(send(method, path, 6 * MIB + 1), 413, "PAYLOAD_TOO_LARGE");
    }

    @ParameterizedTest(name = "{0} {1} 22 MiB → 413 PAYLOAD_TOO_LARGE")
    @MethodSource("uploadRoutes")
    void twentyTwoMebibytesIs413(HttpMethod method, String path) {
        assertStandardError(send(method, path, 22 * MIB), 413, "PAYLOAD_TOO_LARGE");
    }

    // ===== mọi đường khác giữ 1 MiB (route chung) =====

    @Test
    void twoMebibytesPutToThePriceIs413BecauseOnlyOneSegmentFollowsDishes() {
        assertStandardError(send(HttpMethod.PUT, EDIT_DISH + "/price", 2 * MIB), 413, "PAYLOAD_TOO_LARGE");
    }

    @Test
    void aGetToTheOwnerImageGoesThroughTheCommonRoute() {
        merchant().get().uri(EDIT_DISH + "/image")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("GET")
                .jsonPath("$.path").isEqualTo("/restaurants/me/dishes/31/image");
    }

    @Test
    void twoMebibytesDeleteOnADishIs413BecauseOnlyPostAndPutUseTheUploadRoute() {
        assertStandardError(send(HttpMethod.DELETE, EDIT_DISH, 2 * MIB), 413, "PAYLOAD_TOO_LARGE");
    }

    @Test
    void twoMebibytesToAnAdminDishPathIs413() {
        assertStandardError(withToken(TestTokenFactory.valid("1", "ADMIN")).post()
                .uri(BASE + "/admin/dishes/31/reject")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(new byte[2 * MIB])
                .exchange(), 413, "PAYLOAD_TOO_LARGE");
    }

    // ===== không hồi quy 004 =====

    @Test
    void theRestaurantSubmissionRouteOfFeature004StillAccepts21Mebibytes() {
        assertReaches(HttpMethod.POST, BASE + "/restaurants/me", 21 * MIB);
    }
}
