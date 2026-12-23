package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Dữ liệu nhận hàng không bao giờ vào nhật ký hay thân lỗi (tính năng 014, T022; US1-16, FR-113, SC-009). Gửi giá trị đánh
 * dấu qua đường thành công, sai dữ liệu, bị từ chối và lỗi cơ sở dữ liệu; quét mọi dòng của logger gốc.
 */
class PurchaseLogLeakTest extends FlashSaleIntegrationTest {

    private static final String PHONE = "0987654321";
    private static final String[] MARKS = {"BIMATTEN", "BIMATDUONG", "BIMATPHUONG", "BIMATTINH", "BIMATGHICHU", PHONE};

    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();
    private final List<String> errorBodies = new ArrayList<>();

    private long itemId;

    @BeforeEach
    void captureEverything() {
        itemId = loadedItem(activeSession(), 901, 10, 1, null);
        logged.start();
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).addAppender(logged);
    }

    @AfterEach
    void stopCapturing() {
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).detachAppender(logged);
    }

    private static String order(Object item, Object quantity, String phone) {
        return body("itemId", item, "quantity", quantity, "recipientName", "BIMATTEN", "recipientPhone", phone,
                "deliveryStreet", "BIMATDUONG", "deliveryWard", "BIMATPHUONG", "deliveryProvince", "BIMATTINH",
                "deliveryNote", "BIMATGHICHU");
    }

    private int send(long customer, String content) throws Exception {
        var response = mvc.perform(asCustomer(customer, json(post("/reservations"), content))).andReturn()
                .getResponse();
        if (response.getStatus() >= 400) {
            errorBodies.add(response.getContentAsString(StandardCharsets.UTF_8));
        }
        return response.getStatus();
    }

    private String everythingLogged() {
        StringBuilder all = new StringBuilder();
        for (ILoggingEvent event : logged.list) {
            all.append(event.getFormattedMessage()).append('\n');
            if (event.getThrowableProxy() != null) {
                all.append(ThrowableProxyUtil.asString(event.getThrowableProxy())).append('\n');
            }
        }
        return all.toString();
    }

    @Test
    void successInvalidAndRefusedRequestsLeakNothing() throws Exception {
        assertThat(send(501, order(itemId, 1, PHONE))).isEqualTo(201);
        assertThat(send(501, order(itemId, 1, PHONE))).isEqualTo(409);
        assertThat(send(502, order(itemId, 5, PHONE))).isEqualTo(409);
        assertThat(send(502, order(999_999, 1, PHONE))).isEqualTo(404);
        assertThat(send(502, order(itemId, "x", PHONE))).isEqualTo(400);
        assertThat(send(502, order(itemId, 1, PHONE + "99"))).isEqualTo(400);
        assertThat(send(502, "{\"recipientName\":\"BIMATTEN\",")).isEqualTo(400);

        assertThat(everythingLogged()).doesNotContain(MARKS);
        assertThat(String.join("\n", errorBodies)).doesNotContain(MARKS);
    }

    @Test
    void aDatabaseErrorThatEchoesTheRowLeaksNothing() throws Exception {
        // vi phạm CHECK: PostgreSQL trả kèm "Failing row contains (...)" gồm cả payload có dữ liệu cá nhân
        jdbc.execute("ALTER TABLE outbox_events ADD CONSTRAINT test_reject_all CHECK (retry_count < 0) NOT VALID");
        try {
            assertThat(send(501, order(itemId, 1, PHONE))).isEqualTo(503);
        } finally {
            jdbc.execute("ALTER TABLE outbox_events DROP CONSTRAINT test_reject_all");
        }

        assertThat(everythingLogged()).contains("Chưa giữ được suất").doesNotContain(MARKS)
                .doesNotContain("Failing row");
        assertThat(String.join("\n", errorBodies)).doesNotContain(MARKS);
    }
}
