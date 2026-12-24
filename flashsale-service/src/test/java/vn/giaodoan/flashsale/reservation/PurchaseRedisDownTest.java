package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import io.github.resilience4j.bulkhead.Bulkhead;

import io.lettuce.core.ClientOptions;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.TcpRelay;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Redis của đường mua bị lỗi (tính năng 014, T048; US2-5, FR-117, FR-203; research.md D210, D212): {@code 503}, không ghi
 * cơ sở dữ liệu, tự hồi phục; chỉ cảnh báo đối soát khi lệnh CÓ THỂ đã chạy. Đây là test đỏ của đột biến B2.
 */
class PurchaseRedisDownTest extends FlashSaleIntegrationTest {

    private static final String[] PII = {"BIMATTEN", "0901234567", "BIMATDUONG", "BIMATPHUONG", "BIMATTINH"};

    @Autowired
    private PurchaseValidator validator;

    @Autowired
    private ReservationWriter writer;

    @Autowired
    private ReservationReader reader;

    @Autowired
    private ReservationLookup lookup;

    @Autowired
    private FlashSaleProperties properties;

    @Autowired
    private Bulkhead purchaseBulkhead;

    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    private long itemId;

    @BeforeEach
    void oneLoadedItem() {
        itemId = loadedItem(activeSession(), 901, 10, 3, null);
        logged.list.clear();
        logged.start();
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).addAppender(logged);
    }

    @AfterEach
    void stopCapturing() {
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).detachAppender(logged);
    }

    private String order() {
        return body("itemId", itemId, "quantity", 2, "recipientName", "BIMATTEN", "recipientPhone", "0901234567",
                "deliveryStreet", "BIMATDUONG", "deliveryWard", "BIMATPHUONG", "deliveryProvince", "BIMATTINH");
    }

    private int send(long customer) throws Exception {
        return mvc.perform(asCustomer(customer, json(post("/reservations"), order()))).andReturn().getResponse()
                .getStatus();
    }

    private List<String> warnings() {
        return logged.list.stream().filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    private void assertNothingInTheDatabase() {
        assertThat(fixtures.reservationCount(itemId)).isZero();
        assertThat(fixtures.soldQuantity(itemId)).isZero();
        assertThat(fixtures.outboxCount()).isZero();
    }

    @Test
    void whileRedisDoesNotAnswerEveryRequestIs503AndNothingIsWritten() throws Exception {
        pauseRedis();

        for (long customer = 501; customer <= 503; customer++) {
            assertThat(send(customer)).isEqualTo(503);
        }

        assertNothingInTheDatabase();
    }

    @Test
    void aTimedOutCommandLeavesAWarningThatCanBeReconciled() throws Exception {
        pauseRedis();

        assertThat(send(501)).isEqualTo(503);

        assertThat(warnings()).singleElement().asString()
                .contains("món " + itemId, "khách 501", "số lượng 2", "QueryTimeoutException")
                .containsPattern("mã giữ chỗ [0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                .doesNotContain(PII);
    }

    @Test
    void theSameServiceSellsAgainOnceRedisIsBack() throws Exception {
        pauseRedis();
        assertThat(send(501)).isEqualTo(503);

        unpauseRedis();

        // khách khác: lệnh của khách 501 đang nằm trong đường truyền có thể đã chạy sau khi Redis trở lại (A10)
        assertThat(send(502)).isEqualTo(201);
    }

    // ------------------------------------------------------------------ lệnh chắc chắn chưa chạy

    /** Kết nối riêng, cấu hình như service: mất kết nối thì từ chối lệnh ngay. */
    private static LettuceConnectionFactory connectionTo(int port) {
        LettuceConnectionFactory factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration("127.0.0.1",
                port), LettuceClientConfiguration.builder()
                        .commandTimeout(Duration.ofSeconds(10))
                        .shutdownTimeout(Duration.ZERO)
                        .clientOptions(ClientOptions.builder()
                                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                                .build())
                        .build());
        factory.afterPropertiesSet();
        factory.start();
        return factory;
    }

    private void assertUnavailableWithoutAWarning(LettuceConnectionFactory factory) {
        ReserveService target = new ReserveService(validator, new StringRedisTemplate(factory), writer, reader, lookup,
                jdbc, properties, clock, purchaseBulkhead);

        ApiException refusal = catchThrowableOfType(ApiException.class, () -> target.purchase(501, order()));

        assertThat(refusal).as("phải bị từ chối").isNotNull();
        assertThat(refusal.code()).isEqualTo(ErrorCode.RESERVATION_UNAVAILABLE);
        assertThat(refusal.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(warnings()).isEmpty();
        assertNothingInTheDatabase();
        assertThat(saleState(itemId).stock()).isEqualTo("10");
    }

    @Test
    void aCommandRejectedBecauseTheConnectionIsDownIsNotWarned() throws Exception {
        LettuceConnectionFactory shared = (LettuceConnectionFactory) redis.getConnectionFactory();
        try (TcpRelay relay = new TcpRelay(shared.getHostName(), shared.getPort())) {
            LettuceConnectionFactory factory = connectionTo(relay.port());
            try {
                factory.getConnection().ping();
                relay.cut();
                Thread.sleep(1000);

                assertUnavailableWithoutAWarning(factory);
            } finally {
                factory.destroy();
            }
        }
    }

    @Test
    void aRedisThatCannotBeReachedAtAllIsNotWarned() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        LettuceConnectionFactory factory = connectionTo(closedPort);
        try {
            assertUnavailableWithoutAWarning(factory);
        } finally {
            factory.destroy();
        }
    }
}
