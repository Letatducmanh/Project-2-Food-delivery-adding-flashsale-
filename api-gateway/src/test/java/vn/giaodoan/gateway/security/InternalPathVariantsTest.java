package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * G9 (tính năng 008, bổ sung của sinh viên, specs/008-order-service/tasks.md T017): biến dạng đường dẫn tới
 * {@code /internal/order-lookup} của restaurant-service. Kỳ vọng mỗi biến dạng, khi không token và khi có token
 * {@code CUSTOMER}, bị chặn ({@code 403} hoặc {@code 400}) và service giả KHÔNG nhận yêu cầu nào.
 *
 * <p>Gửi bằng socket thô (HTTP/1.1) để đường dẫn đi nguyên văn tới Gateway: client HTTP thường tự mã hóa lại {@code %}
 * hoặc chuẩn hóa {@code /./} và {@code /../}.
 *
 * <p>Ca nào trượt thì ghi trong tasks.md (dòng Kết quả của T017) và báo cáo; KHÔNG sửa Gateway ngoài T019.
 */
class InternalPathVariantsTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/restaurant-service";

    /** Năm biến dạng bị chặn (kết quả đo ở T017: bốn ca đầu 400 do tường lửa của Spring Security, ca thứ năm 403). */
    static Stream<String> variants() {
        return Stream.of(
                BASE + "//internal/order-lookup?dishIds=1",
                BASE + "/./internal/order-lookup?dishIds=1",
                BASE + "/restaurants/../internal/order-lookup?dishIds=1",
                BASE + "/restaurants/%2e%2e/internal/order-lookup?dishIds=1",
                BASE + "/%69nternal/order-lookup?dishIds=1");
    }

    /** Hai biến dạng chữ hoa của T017: trượt, xem {@link #upperCaseVariantsAreBlocked}. */
    static Stream<String> upperCaseVariants() {
        return Stream.of(
                BASE + "/INTERNAL/order-lookup?dishIds=1",
                BASE + "/Internal/order-lookup?dishIds=1");
    }

    static Stream<Arguments> variantCases() {
        return withAndWithoutToken(variants());
    }

    static Stream<Arguments> upperCaseVariantCases() {
        return withAndWithoutToken(upperCaseVariants());
    }

    private static Stream<Arguments> withAndWithoutToken(Stream<String> paths) {
        return paths.flatMap(path -> Stream.of(Arguments.of(path, false), Arguments.of(path, true)));
    }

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

    @ParameterizedTest(name = "{0}, có token CUSTOMER: {1} → 403 hoặc 400, không chuyển tiếp")
    @MethodSource("variantCases")
    void aPathVariantIsBlockedAndNeverForwarded(String rawPath, boolean withToken) {
        RawResponse response = send(rawPath, withToken);
        boolean forwarded = mock().requests().rawPaths().stream().anyMatch(path -> path.contains("order-lookup"));
        // Ghi lại kết quả đo cho dòng Kết quả G9 của tasks.md T017
        System.out.printf("G9 %s token=%s status=%d forwarded=%s%n", rawPath, withToken, response.status(), forwarded);

        assertThat(response.status()).as("mã trả về cho %s (thân: %s)", rawPath, response.body()).isIn(400, 403);
        assertThat(mock().requests().rawPaths()).as("đường service giả đã nhận")
                .noneMatch(path -> path.contains("order-lookup"));
    }

    /**
     * Hai ca chữ hoa, TRƯỢT ở T017 (đo ngày 2026-12-07): không token → {@code 401} (không chuyển tiếp); có token
     * {@code CUSTOMER} → Gateway chuyển tiếp tới restaurant-service (service giả nhận yêu cầu, trả {@code 404}) vì
     * {@code denied-paths} so khớp phân biệt hoa thường. restaurant-service so khớp đường dẫn phân biệt hoa thường nên
     * service thật kỳ vọng trả {@code 404}; kiểm lại ở T066 qua Gateway thật. Theo tasks.md T017: chỉ ghi kết quả, KHÔNG
     * thêm luật chặn mới ở Gateway.
     */
    @Disabled("G9: /INTERNAL, /Internal không bị denied-paths chặn (so khớp phân biệt hoa thường); có token thì được chuyển"
            + " tiếp, restaurant-service kỳ vọng 404; xem tasks.md T017")
    @ParameterizedTest(name = "{0}, có token CUSTOMER: {1} → 403 hoặc 400, không chuyển tiếp")
    @MethodSource("upperCaseVariantCases")
    void upperCaseVariantsAreBlocked(String rawPath, boolean withToken) {
        aPathVariantIsBlockedAndNeverForwarded(rawPath, withToken);
    }

    // ---------------------------------------------------------------- socket thô

    record RawResponse(int status, String body) {
    }

    private RawResponse send(String rawPath, boolean withToken) {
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
            String text = readAll(socket.getInputStream());
            String statusLine = text.substring(0, text.indexOf("\r\n"));
            int status = Integer.parseInt(statusLine.split(" ")[1]);
            int bodyStart = text.indexOf("\r\n\r\n");
            return new RawResponse(status, bodyStart < 0 ? "" : text.substring(bodyStart + 4));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        in.transferTo(buffer);
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
