package vn.giaodoan.gateway.ratelimit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Giới hạn kích thước theo route của restaurant-service (specs/004-nha-hang/contracts/gateway-delta.md mục 2 và 4;
 * research.md D3, phương án A): hai đường tải tệp bằng {@code POST} ({@code /restaurants/me} nộp hồ sơ và
 * {@code /restaurants/me/documents/*} nộp giấy tờ) chấp nhận thân tới 21 MiB do route {@code restaurant-service-upload}
 * (T085); mọi đường khác của restaurant-service giữ 1 MiB của route chung.
 *
 * <p>MỌI mức kích thước trong test là bội số của {@code MIB = 1024 * 1024} byte. {@code 21MB} trong cấu hình Spring
 * ({@code maxSize: 21MB} của {@code RequestSize} ở Gateway, {@code spring.servlet.multipart.max-request-size: 21MB} ở
 * service) là kiểu {@code DataSize}, trong đó {@code MB} = 1024 * 1024 byte, tức <b>21 MiB = 22 020 096 byte</b>, không
 * phải 21 000 000 byte. Nếu ca sát biên cho kết quả khác, sửa cấu hình hoặc test theo hành vi thật và báo sinh viên.
 *
 * <p>Viết trước mã (test-first): ở lần chạy đầu các ca 20 MiB và đúng 21 MiB tới hai đường tải tệp đỏ vì chưa có route
 * riêng nên route chung 1 MiB trả {@code 413}; các ca còn lại xanh ngay vì route chung đã giới hạn 1 MiB (nên 21 MiB + 1
 * byte, 22 MiB, 2 MiB tới đường khác đều đã {@code 413}) và vì thân chunked không bị đo. Chúng vẫn phải xanh sau T085
 * (21 MiB + 1 byte và 22 MiB bị {@code 413} từ giới hạn 21 MiB của route mới).
 *
 * <p>Hạn chế đã biết (cùng {@code RequestSizeTest}, quan sát ở 001): {@code RequestSize} của Gateway chỉ đọc
 * {@code Content-Length}; thân chunked KHÔNG bị đo, kể cả 22 MiB tới hai đường tải tệp. Test ghi nhận đúng hành vi đó để
 * thất bại nếu bản Gateway sau này đổi. restaurant-service tự giới hạn multipart ở 21 MiB và từng tệp ở 10 MiB
 * (research.md D8) nên đây không phải lỗ hổng, chỉ là vòng ngoài không đo được.
 *
 * <p>Chỗ suy ra mà gateway-delta.md không viết trực tiếp: đúng 1 MiB tới {@code resubmit} còn qua và 1 MiB + 1 byte bị
 * {@code 413} ({@code 1MB} cũng là {@code DataSize}); {@code POST} 2 MiB tới đường Admin và tới đường con
 * {@code /restaurants/me/documents/BUSINESS_LICENSE/file} (không phải một đoạn sau {@code documents}) vẫn bị {@code 413}
 * (mục 2: "mọi đường khác giữ 1 MB"); thân 2 MiB của {@code GET} bị {@code 413} (route chung đo mọi phương thức).
 */
class RestaurantUploadRouteTest extends GatewayIntegrationTest {

    private static final int MIB = 1024 * 1024;
    private static final String BASE = "/api/restaurant-service";
    private static final String SUBMIT = BASE + "/restaurants/me";
    private static final String UPLOAD_DOCUMENT = BASE + "/restaurants/me/documents/BUSINESS_LICENSE";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        // Bộ đếm giới hạn tần suất khóa theo người dùng; dọn để các ca không ảnh hưởng nhau
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    private WebTestClient merchant() {
        return withToken(TestTokenFactory.valid("42", "MERCHANT"));
    }

    private WebTestClient.ResponseSpec send(WebTestClient client, HttpMethod method, String path, int bytes) {
        return client.method(method).uri(path)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(new byte[bytes])
                .exchange();
    }

    private void assertReaches(String path, int bytes) {
        send(merchant(), HttpMethod.POST, path, bytes)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.bytes").isEqualTo(bytes)
                .jsonPath("$.contentLength").isEqualTo(bytes)
                .jsonPath("$.transferEncoding").isEqualTo("");
    }

    private void assertTooLarge(WebTestClient client, HttpMethod method, String path, int bytes) {
        assertStandardError(send(client, method, path, bytes), 413, "PAYLOAD_TOO_LARGE");
    }

    // ===== hai đường tải tệp: giới hạn 21 MiB =====

    @ParameterizedTest(name = "POST 100 KiB tới {0} → tới service")
    @ValueSource(strings = {SUBMIT, UPLOAD_DOCUMENT})
    void aSmallBodyReachesTheServiceOnBothUploadPaths(String path) {
        assertReaches(path, 100 * 1024);
    }

    @ParameterizedTest(name = "POST 20 MiB tới {0} → 200")
    @ValueSource(strings = {SUBMIT, UPLOAD_DOCUMENT})
    void twentyMebibytesReachTheServiceOnBothUploadPaths(String path) {
        assertReaches(path, 20 * MIB);
    }

    @ParameterizedTest(name = "POST đúng 21 MiB (22 020 096 byte) tới {0} → 200")
    @ValueSource(strings = {SUBMIT, UPLOAD_DOCUMENT})
    void exactlyTwentyOneMebibytesPassOnBothUploadPaths(String path) {
        assertReaches(path, 21 * MIB);
    }

    @ParameterizedTest(name = "POST 21 MiB + 1 byte tới {0} → 413 PAYLOAD_TOO_LARGE")
    @ValueSource(strings = {SUBMIT, UPLOAD_DOCUMENT})
    void oneByteOverTwentyOneMebibytesIs413OnBothUploadPaths(String path) {
        assertTooLarge(merchant(), HttpMethod.POST, path, 21 * MIB + 1);
    }

    @ParameterizedTest(name = "POST 22 MiB tới {0} → 413 PAYLOAD_TOO_LARGE")
    @ValueSource(strings = {SUBMIT, UPLOAD_DOCUMENT})
    void twentyTwoMebibytesIs413OnBothUploadPaths(String path) {
        assertTooLarge(merchant(), HttpMethod.POST, path, 22 * MIB);
    }

    // ===== mọi đường khác của restaurant-service giữ 1 MiB (route chung) =====

    @Test
    void twoMebibytesToResubmitIs413BecauseItUsesTheCommonRoute() {
        assertTooLarge(merchant(), HttpMethod.POST, BASE + "/restaurants/me/resubmit", 2 * MIB);
    }

    @Test
    void twoMebibytesPutToTheRestaurantIs413BecauseOnlyPostUsesTheUploadRoute() {
        assertTooLarge(merchant(), HttpMethod.PUT, SUBMIT, 2 * MIB);
    }

    @Test
    void exactlyOneMebibyteToResubmitStillPassesTheCommonRoute() {
        send(merchant(), HttpMethod.POST, BASE + "/restaurants/me/resubmit", MIB)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("POST")
                .jsonPath("$.path").isEqualTo("/restaurants/me/resubmit");
    }

    @Test
    void oneByteOverOneMebibyteToResubmitIs413() {
        assertTooLarge(merchant(), HttpMethod.POST, BASE + "/restaurants/me/resubmit", MIB + 1);
    }

    @Test
    void aGetToTheRestaurantGoesThroughTheCommonRouteAndReachesTheService() {
        merchant().get().uri(SUBMIT)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("GET")
                .jsonPath("$.path").isEqualTo("/restaurants/me");
    }

    @Test
    void aGetWithATwoMebibyteBodyIs413BecauseTheCommonRouteMeasuresEveryMethod() {
        assertTooLarge(merchant(), HttpMethod.GET, SUBMIT, 2 * MIB);
    }

    @Test
    void twoMebibytesToASubPathOfDocumentsIs413BecauseOnlyOneSegmentFollowsDocuments() {
        assertTooLarge(merchant(), HttpMethod.POST, UPLOAD_DOCUMENT + "/file", 2 * MIB);
    }

    @Test
    void twoMebibytesToAnAdminPathIs413() {
        assertTooLarge(withToken(TestTokenFactory.valid("1", "ADMIN")), HttpMethod.POST,
                BASE + "/admin/restaurants/7/reject", 2 * MIB);
    }

    // ===== hạn chế đã biết: thân chunked không bị đo =====

    @ParameterizedTest(name = "thân chunked 22 MiB tới {0} → vẫn tới service (không bị đo)")
    @ValueSource(strings = {SUBMIT, UPLOAD_DOCUMENT})
    void aChunkedBodyIsNotMeasuredEvenAboveTheUploadLimit(String path) {
        merchant().post().uri(path)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(Flux.range(0, 22).map(i -> new byte[MIB]), byte[].class)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.bytes").isEqualTo(22 * MIB)
                .jsonPath("$.transferEncoding").isEqualTo("chunked")
                .jsonPath("$.contentLength").isEqualTo(-1);
    }
}
