package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Luật vai trò và đường công khai của flashsale-service ở Gateway (tính năng 013, tasks.md T017; research.md D187;
 * specs/013-fs-phien/contracts/gateway-delta.md mục 4, F1–F11): {@code /admin}, {@code /admin/**} chỉ {@code ADMIN};
 * {@code /merchant}, {@code /merchant/**} chỉ {@code MERCHANT}; đúng một đường công khai {@code /sessions} (khớp MỌI phương
 * thức nên Gateway cho qua cả {@code POST}: flashsale-service tự trả {@code 405}); mọi đường khác cần token; đường
 * {@code /internal/**} bị chặn. Máy chủ giả nhận mọi phương thức.
 */
class FlashSaleRoutesTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/flashsale-service";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @BeforeEach
    void clearRecorder() {
        mock().requests().clear();
    }

    private WebTestClient as(String userId, String role) {
        return withToken(TestTokenFactory.valid(userId, role));
    }

    private static WebTestClient.ResponseSpec call(WebTestClient client, HttpMethod method, String path) {
        WebTestClient.RequestBodySpec request = client.method(method).uri(path);
        if (method == HttpMethod.POST || method == HttpMethod.PATCH || method == HttpMethod.PUT) {
            return request.bodyValue("{}").exchange();
        }
        return request.exchange();
    }

    static Stream<Arguments> adminCalls() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/admin/sessions"),
                Arguments.of(HttpMethod.POST, "/admin/sessions"),
                Arguments.of(HttpMethod.PUT, "/admin/sessions/1"),
                Arguments.of(HttpMethod.POST, "/admin/sessions/1/cancel"),
                Arguments.of(HttpMethod.GET, "/admin/sessions/1/items"),
                Arguments.of(HttpMethod.POST, "/admin/items/1/approve"),
                Arguments.of(HttpMethod.POST, "/admin/items/1/reject"));
    }

    static Stream<Arguments> merchantCalls() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/merchant/sessions"),
                Arguments.of(HttpMethod.GET, "/merchant/items"),
                Arguments.of(HttpMethod.POST, "/merchant/items"));
    }

    // ----- F1, F2: đường công khai /sessions -----

    @Test
    void thePublicSessionsPathNeedsNoTokenAndCarriesNoIdentity() {
        anonymous().get().uri(BASE + "/sessions")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("GET")
                .jsonPath("$.path").isEqualTo("/sessions")
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist()
                .jsonPath("$.headers['authorization']").doesNotExist();
    }

    @Test
    void spoofedIdentityHeadersNeverReachTheServiceOnThePublicPath() {
        anonymous().get().uri(BASE + "/sessions")
                .header("X-User-Id", "999")
                .header("X-User-Roles", "ADMIN")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist();
    }

    @ParameterizedTest(name = "không token {0} /sessions: Gateway cho qua (mẫu công khai khớp mọi phương thức)")
    @ValueSource(strings = {"POST", "PUT", "DELETE", "PATCH"})
    void aWriteToThePublicPathIsNotBlockedByTheGatewaySoTheServiceMustAnswer405(String method) {
        // Hành vi CÓ CHỦ ĐÍCH của mẫu công khai (gateway-delta.md mục 3): Gateway không chặn; flashsale-service trả 405
        // cho phương thức khác GET/HEAD (kiểm ở PublicSessionApiTest của service). Vì vậy đường ghi KHÔNG BAO GIỜ được đặt
        // dưới /sessions.
        call(anonymous(), HttpMethod.valueOf(method), BASE + "/sessions")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo(method)
                .jsonPath("$.path").isEqualTo("/sessions")
                .jsonPath("$.headers['x-user-id']").doesNotExist();
    }

    // ----- F3: ADMIN qua được đường của Admin -----

    @ParameterizedTest(name = "ADMIN {0} {1} → chuyển tiếp")
    @MethodSource("adminCalls")
    void anAdminReachesTheAdminPaths(HttpMethod method, String path) {
        call(as("1", "ADMIN"), method, BASE + path)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo(method.name())
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("1")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("ADMIN");
    }

    // ----- F4: vai trò khác ở đường của Admin → 403, service giả không nhận -----

    static Stream<Arguments> otherRolesOnAdminPaths() {
        return adminCalls().flatMap(call -> Stream.of("CUSTOMER", "MERCHANT")
                .map(role -> Arguments.of(role, call.get()[0], call.get()[1])));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnAdminPaths")
    void aCustomerOrAMerchantOnTheAdminPathsIs403AndNothingIsForwarded(String role, HttpMethod method, String path) {
        assertStandardError(call(as("7", role), method, BASE + path), 403, "FORBIDDEN");
        assertThat(mock().requests().rawPaths()).as("đường service giả đã nhận").noneMatch(p -> p.contains("admin"));
    }

    // ----- F5: MERCHANT qua được đường của chủ quán -----

    @ParameterizedTest(name = "MERCHANT {0} {1} → chuyển tiếp")
    @MethodSource("merchantCalls")
    void aMerchantReachesTheMerchantPaths(HttpMethod method, String path) {
        call(as("77", "MERCHANT"), method, BASE + path)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("77")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("MERCHANT");
    }

    // ----- F6: vai trò khác ở đường của chủ quán → 403 -----

    static Stream<Arguments> otherRolesOnMerchantPaths() {
        return merchantCalls().flatMap(call -> Stream.of("CUSTOMER", "ADMIN")
                .map(role -> Arguments.of(role, call.get()[0], call.get()[1])));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnMerchantPaths")
    void aCustomerOrAnAdminOnTheMerchantPathsIs403AndNothingIsForwarded(String role, HttpMethod method, String path) {
        assertStandardError(call(as("7", role), method, BASE + path), 403, "FORBIDDEN");
        assertThat(mock().requests().rawPaths()).as("đường service giả đã nhận").noneMatch(p -> p.contains("merchant"));
    }

    // ----- F7: không token ở đường Admin và chủ quán → 401 -----

    static Stream<Arguments> everyProtectedCall() {
        return Stream.concat(adminCalls(), merchantCalls());
    }

    @ParameterizedTest(name = "không token {0} {1} → 401 UNAUTHENTICATED")
    @MethodSource("everyProtectedCall")
    void withoutATokenEveryAdminAndMerchantPathIs401(HttpMethod method, String path) {
        assertStandardError(call(anonymous(), method, BASE + path), 401, "UNAUTHENTICATED");
    }

    @ParameterizedTest(name = "đường gốc {0} không token → 401")
    @ValueSource(strings = {"/admin", "/merchant"})
    void theBareAdminAndMerchantPathsAreProtectedToo(String path) {
        assertStandardError(anonymous().get().uri(BASE + path).exchange(), 401, "UNAUTHENTICATED");
        assertStandardError(as("7", "CUSTOMER").get().uri(BASE + path).exchange(), 403, "FORBIDDEN");
    }

    // ----- F8: mọi đường khác không công khai -----

    @ParameterizedTest(name = "đường {0} không công khai → 401 UNAUTHENTICATED")
    @ValueSource(strings = {"/sessions/1", "/sessions/1/items", "/sessions/", "/anything", "/items/1/reserve",
            "/reservations"})
    void everyOtherShapeIsNotPublic(String path) {
        assertStandardError(anonymous().get().uri(BASE + path).exchange(), 401, "UNAUTHENTICATED");
    }

    // ----- F9: đường nội bộ bị chặn -----

    @ParameterizedTest(name = "{0} /internal/x → 403 FORBIDDEN, không chuyển tiếp")
    @ValueSource(strings = {"ANONYMOUS", "CUSTOMER", "MERCHANT", "ADMIN"})
    void internalPathsAreDeniedForEveryCaller(String caller) {
        WebTestClient client = caller.equals("ANONYMOUS") ? anonymous() : as("7", caller);
        assertStandardError(client.get().uri(BASE + "/internal/x").exchange(), 403, "FORBIDDEN");
        assertThat(mock().requests().rawPaths()).as("đường service giả đã nhận")
                .noneMatch(path -> path.toLowerCase(Locale.ROOT).contains("internal"));
    }

    // ----- F10: không hồi quy -----

    @Test
    void theOtherServicesRoutesBehaveAsBefore() {
        anonymous().get().uri("/api/restaurant-service/restaurants").exchange().expectStatus().isOk();
        assertStandardError(anonymous().get().uri("/api/order-service/cart").exchange(), 401, "UNAUTHENTICATED");
        as("7", "CUSTOMER").get().uri("/api/order-service/cart").exchange().expectStatus().isOk();
    }

    // ----- tính năng 014: đường mua POST /reservations (FR-102; contracts/gateway-delta.md) -----

    @Test
    void aCustomerReachesThePurchasePathWithItsIdentityThroughItsOwnRoute() {
        call(as("501", "CUSTOMER"), HttpMethod.POST, BASE + "/reservations")
                .expectStatus().isOk()
                // mức giới hạn riêng của route mua, không phải 20 của route chung
                .expectHeader().valueEquals("X-RateLimit-Burst-Capacity", "5")
                .expectHeader().valueEquals("X-RateLimit-Replenish-Rate", "2")
                .expectBody()
                .jsonPath("$.method").isEqualTo("POST")
                .jsonPath("$.path").isEqualTo("/reservations")
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("501")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("CUSTOMER");
    }

    static Stream<Arguments> otherRolesOnReservationPaths() {
        return Stream.of("MERCHANT", "ADMIN").flatMap(role -> Stream.of(
                Arguments.of(role, HttpMethod.POST, "/reservations"),
                Arguments.of(role, HttpMethod.GET, "/reservations"),
                Arguments.of(role, HttpMethod.GET, "/reservations/1")));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnReservationPaths")
    void aMerchantOrAnAdminOnTheReservationPathsIs403AndNothingIsForwarded(String role, HttpMethod method,
            String path) {
        assertStandardError(call(as("7", role), method, BASE + path), 403, "FORBIDDEN");
        assertThat(mock().requests().rawPaths()).as("đường service giả đã nhận")
                .noneMatch(p -> p.contains("reservations"));
    }

    @ParameterizedTest(name = "không token {0} /reservations → 401 UNAUTHENTICATED")
    @ValueSource(strings = {"GET", "POST", "PUT", "DELETE", "PATCH"})
    void withoutATokenThePurchasePathIs401ForEveryMethod(String method) {
        assertStandardError(call(anonymous(), HttpMethod.valueOf(method), BASE + "/reservations"), 401,
                "UNAUTHENTICATED");
        assertThat(mock().requests().rawPaths()).as("đường service giả đã nhận")
                .noneMatch(p -> p.contains("reservations"));
    }

    // ----- F11: biến dạng đường dẫn không bao giờ lọt tới đường Admin -----

    static Stream<String> variants() {
        return Stream.of(
                BASE + "//admin/sessions",
                BASE + "/./admin/sessions",
                BASE + "/sessions/../admin/sessions");
    }

    static Stream<Arguments> variantCases() {
        return variants().flatMap(path -> Stream.of(Arguments.of(path, false), Arguments.of(path, true)));
    }

    @ParameterizedTest(name = "{0}, có token CUSTOMER: {1} → không bao giờ tới đường Admin")
    @MethodSource("variantCases")
    void aPathVariantNeverReachesAnAdminHandlerForAnAnonymousOrCustomerCaller(String rawPath, boolean withToken) {
        int status = sendRaw(rawPath, withToken);
        // Ghi lại kết quả đo cho tinh-nang-013-ket-qua.md
        System.out.printf("F11 %s token=%s status=%d forwarded=%s%n", rawPath, withToken, status,
                mock().requests().rawPaths());

        assertThat(status).as("mã trả về cho %s", rawPath).isIn(400, 401, 403, 404);
        assertThat(mock().requests().rawPaths()).as("đường service giả đã nhận")
                .noneMatch(path -> path.contains("admin"));
    }

    private int sendRaw(String rawPath, boolean withToken) {
        StringBuilder request = new StringBuilder()
                .append("GET ").append(rawPath).append(" HTTP/1.1\r\n")
                .append("Host: localhost:").append(port()).append("\r\n");
        if (withToken) {
            request.append("Authorization: Bearer ").append(TestTokenFactory.valid("7", "CUSTOMER")).append("\r\n");
        }
        request.append("Connection: close\r\n\r\n");
        try (Socket socket = new Socket("localhost", port())) {
            socket.setSoTimeout(10_000);
            OutputStream out = socket.getOutputStream();
            out.write(request.toString().getBytes(StandardCharsets.US_ASCII));
            out.flush();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            socket.getInputStream().transferTo(buffer);
            String text = buffer.toString(StandardCharsets.UTF_8);
            return Integer.parseInt(text.substring(0, text.indexOf("\r\n")).split(" ")[1]);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
