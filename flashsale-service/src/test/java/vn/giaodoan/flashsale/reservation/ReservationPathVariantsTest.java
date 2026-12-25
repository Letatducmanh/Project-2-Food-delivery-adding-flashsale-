package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Viết đường dẫn khác đi, gửi bằng socket thô tới cổng Tomcat THẬT của service (tính năng 014, T020;
 * contracts/gateway-delta.md mục 5, dạng sau {@code StripPrefix}). MockMvc không qua bước phân tích đường của Tomcat nên
 * không dùng được ở đây. Kết quả từng ca được in ra để đối chiếu với phía Gateway (T027).
 */
class ReservationPathVariantsTest extends FlashSaleIntegrationTest {

    private long itemId;

    @BeforeEach
    void oneLoadedItem() {
        itemId = loadedItem(activeSession(), 901, 10, 1, null);
    }

    /** Ca đối chứng: chính đường mua, qua cùng socket, phải mua được; nếu không thì mọi 404 bên dưới vô nghĩa. */
    @Test
    void theExactPathBuys() {
        assertThat(send("/reservations")).isEqualTo(201);
        assertThat(saleState(itemId).stock()).isEqualTo("9");
    }

    @ParameterizedTest
    @ValueSource(strings = {"//reservations", "/./reservations", "/sessions/../reservations",
            "/sessions/%2e%2e/reservations", "/%72eservations", "/reservations/", "/reservations;a=b",
            "/reservations%2F", "/Reservations", "/x/reservations"})
    void aVariantIsOnlyMeasuredHereAndReportedToTheGate(String path) {
        SaleState before = saleState(itemId);

        int status = send(path);

        boolean bought = !saleState(itemId).equals(before);
        System.out.printf("SERVICE %s status=%d bought=%s%n", path, status, bought);
        // không ca nào được làm service lỗi; mua được hay không phải khớp với mã trả
        assertThat(status).isIn(201, 400, 404);
        assertThat(bought).isEqualTo(status == 201);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/reservations/", "/Reservations", "/x/reservations"})
    void theseShapesAre404AndTakeNoStock(String path) {
        SaleState before = saleState(itemId);

        assertThat(send(path)).isEqualTo(404);

        assertThat(saleState(itemId)).isEqualTo(before);
    }

    private int send(String rawPath) {
        String body = body("itemId", itemId, "quantity", 1, "recipientName", "An", "recipientPhone", "0901234567",
                "deliveryStreet", "12", "deliveryWard", "Ben Nghe", "deliveryProvince", "HCM");
        String head = "POST " + rawPath + " HTTP/1.1\r\nHost: localhost:" + port + "\r\n"
                + "X-User-Id: 501\r\nX-User-Roles: CUSTOMER\r\nContent-Type: application/json\r\n"
                + "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\nConnection: close\r\n\r\n";
        try (Socket socket = new Socket("localhost", port)) {
            socket.setSoTimeout(30_000);
            OutputStream out = socket.getOutputStream();
            // Một lần ghi: máy chủ có thể từ chối và đóng kết nối ngay sau phần tiêu đề, ghi thân riêng sẽ gặp SocketException
            out.write((head + body).getBytes(StandardCharsets.UTF_8));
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
