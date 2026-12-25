package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Viết đường mua khác đi có lách được mức giới hạn chặt không (tính năng 014, T025; contracts/gateway-delta.md mục 5).
 * Socket thô, {@code POST} bằng token {@code CUSTOMER}. Mỗi ca phải thuộc một trong ba: không được chuyển tiếp; đi qua route
 * mua (nhận ra bằng mức dồn 5); hoặc được chuyển tiếp bằng một đường mà {@code PathPattern /reservations} của service KHÔNG
 * khớp. Kết quả từng ca được in ra cho T027.
 */
class PurchasePathVariantsTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/flashsale-service";
    private static final PathPattern PURCHASE_HANDLER = PathPatternParser.defaultInstance.parse("/reservations");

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

    private record Response(int status, boolean strictRoute) {
    }

    /** Ca đối chứng: chính đường mua phải đi qua route chặt. */
    @Test
    void theExactPathGoesThroughThePurchaseRoute() {
        assertThat(send(BASE + "/reservations")).isEqualTo(new Response(200, true));
        assertThat(mock().requests().rawPaths()).containsExactly("/reservations");
    }

    @ParameterizedTest
    @ValueSource(strings = {"//reservations", "/./reservations", "/sessions/../reservations",
            "/sessions/%2e%2e/reservations", "/%72eservations", "/reservations/", "/reservations;a=b",
            "/reservations%2F", "/Reservations"})
    void aVariantNeverReachesTheBuyHandlerOutsideTheStrictRoute(String variant) {
        Response response = send(BASE + variant);
        List<String> forwarded = mock().requests().rawPaths();
        System.out.printf("GATEWAY %s status=%d strict=%s forwarded=%s%n", variant, response.status(),
                response.strictRoute(), forwarded);

        if (!response.strictRoute()) {
            assertThat(forwarded).allSatisfy(path -> assertThat(
                    PURCHASE_HANDLER.matches(PathContainer.parsePath(path.split("\\?")[0])))
                    .as("đường %s được chuyển tiếp ngoài route chặt mà vẫn khớp hàm mua", path).isFalse());
        }
    }

    private Response send(String rawPath) {
        String body = "{}";
        String head = "POST " + rawPath + " HTTP/1.1\r\nHost: localhost:" + port() + "\r\nAuthorization: Bearer "
                + TestTokenFactory.valid("7", "CUSTOMER") + "\r\nContent-Type: application/json\r\nContent-Length: "
                + body.length() + "\r\nConnection: close\r\n\r\n";
        try (Socket socket = new Socket("localhost", port())) {
            socket.setSoTimeout(10_000);
            OutputStream out = socket.getOutputStream();
            // Một lần ghi: máy chủ có thể từ chối và đóng kết nối ngay sau phần tiêu đề, ghi thân riêng sẽ gặp SocketException
            out.write((head + body).getBytes(StandardCharsets.US_ASCII));
            out.flush();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            socket.getInputStream().transferTo(buffer);
            String text = buffer.toString(StandardCharsets.UTF_8);
            int status = Integer.parseInt(text.substring(0, text.indexOf("\r\n")).split(" ")[1]);
            return new Response(status,
                    text.toLowerCase(Locale.ROOT).contains("\r\nx-ratelimit-burst-capacity: 5\r\n"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
