package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import io.github.resilience4j.bulkhead.Bulkhead;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.TransactionSystemException;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.security.CurrentUserResolver;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.ScriptSpyRedisTemplate;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.GlobalExceptionHandler;

/**
 * Giao dịch ghi báo lỗi sau khi Redis đã trừ suất (tính năng 014, T046; US1-11, US1-12, FR-109, FR-117, SC-004;
 * research.md D210): đọc lại thấy thì thành công, chắc chắn không có thì hoàn tác, không đọc được thì giữ nguyên. Đây là
 * test đỏ của đột biến S1, S2, S3.
 */
class ReserveFaultInjectionTest extends FlashSaleIntegrationTest {

    private static final long CUSTOMER = 501;

    @Autowired
    private PurchaseValidator validator;

    @Autowired
    private ReservationLookup lookup;

    @Autowired
    private ReservationWriter writer;

    @Autowired
    private ReservationReader reader;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private FlashSaleProperties properties;

    @Autowired
    private Bulkhead purchaseBulkhead;

    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    private ScriptSpyRedisTemplate spy;
    private ActiveSession session;
    private long itemId;
    /** Mã giữ chỗ mà bộ ghi giả đã nhận. */
    private final List<UUID> attempted = new ArrayList<>();

    @BeforeEach
    void oneLoadedItem() {
        session = activeSession();
        itemId = loadedItem(session, 901, 10, 3, null);
        spy = new ScriptSpyRedisTemplate(redis.getConnectionFactory());
        attempted.clear();
        logged.list.clear();
        logged.start();
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).addAppender(logged);
    }

    @AfterEach
    void stopCapturing() {
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).detachAppender(logged);
        jdbc.execute("DROP TRIGGER IF EXISTS test_break_outbox ON outbox_events");
        jdbc.execute("DROP FUNCTION IF EXISTS test_break_outbox()");
    }

    // ------------------------------------------------------------------ dựng cộng tác viên

    private ReserveService service(ReservationWriter usedWriter, ReservationReader usedReader) {
        return new ReserveService(validator, spy, usedWriter, usedReader, lookup, jdbc, properties, clock,
                purchaseBulkhead);
    }

    /** Ghi thật (đã commit) rồi mới ném: ứng dụng tưởng lỗi. */
    private ReservationWriter failingAfterCommit(Supplier<RuntimeException> failure) {
        return new ReservationWriter(jdbc, transactionManager, jsonMapper, properties) {
            @Override
            public Reservation write(long customerId, PurchaseRequest request, UUID reservationId, Instant now) {
                attempted.add(reservationId);
                super.write(customerId, request, reservationId, now);
                throw failure.get();
            }
        };
    }

    /** Ném ngay, chưa ghi gì. */
    private ReservationWriter failingWithoutWriting(Supplier<RuntimeException> failure) {
        return new ReservationWriter(jdbc, transactionManager, jsonMapper, properties) {
            @Override
            public Reservation write(long customerId, PurchaseRequest request, UUID reservationId, Instant now) {
                attempted.add(reservationId);
                throw failure.get();
            }
        };
    }

    /** Bộ đọc lại giả: đếm số lần được gọi và trả {@code UNKNOWN}. */
    private final class Unreadable extends ReservationReader {

        private int calls;

        private Unreadable() {
            super(jdbc, transactionManager, properties);
        }

        @Override
        public ReadBack read(long item, UUID reservationId) {
            calls++;
            return new ReadBack(Outcome.UNKNOWN, null);
        }
    }

    private void breakTheOutboxInsert() {
        jdbc.execute("""
                CREATE FUNCTION test_break_outbox() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'test: hỏng outbox'; END $$""");
        jdbc.execute("CREATE TRIGGER test_break_outbox BEFORE INSERT ON outbox_events "
                + "FOR EACH ROW EXECUTE FUNCTION test_break_outbox()");
    }

    // ------------------------------------------------------------------ trợ giúp khẳng định

    private String order() {
        return body("itemId", itemId, "quantity", 2, "recipientName", "Nguyễn Văn A", "recipientPhone", "0901234567",
                "deliveryStreet", "12 Lê Lợi", "deliveryWard", "Bến Nghé", "deliveryProvince", "TP. Hồ Chí Minh");
    }

    private ApiException refused(ReserveService target, HttpStatus status, ErrorCode code) {
        ApiException refusal = catchThrowableOfType(ApiException.class, () -> target.purchase(CUSTOMER, order()));
        assertThat(refusal).as("phải bị từ chối").isNotNull();
        assertThat(refusal.code()).isEqualTo(code);
        assertThat(refusal.status()).isEqualTo(status);
        return refusal;
    }

    private List<String> messages(Level level) {
        return logged.list.stream().filter(event -> event.getLevel() == level)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    private void assertRedisStillHolds() {
        assertThat(saleState(itemId).stock()).isEqualTo("8");
        assertThat(saleState(itemId).buyers()).containsExactly(Long.toString(CUSTOMER));
        assertThat(spy.rollbacks()).isZero();
    }

    static Stream<Supplier<RuntimeException>> failures() {
        return Stream.of(
                () -> new TransactionSystemException("test: mất kết nối lúc commit"),
                () -> new DataAccessResourceFailureException("test: mất kết nối"),
                () -> new IllegalStateException("test: lỗi bất kỳ"));
    }

    // ------------------------------------------------------------------ US1-11

    @Test
    void aRealWriteFailureLeavesRedisAsBeforeAndNothingInTheDatabase() {
        SaleState untouched = saleState(itemId);
        breakTheOutboxInsert();

        refused(service(writer, reader), HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.RESERVATION_UNAVAILABLE);

        assertThat(saleState(itemId)).isEqualTo(untouched);
        assertThat(spy.rollbacks()).isEqualTo(1);
    }

    @ParameterizedTest
    @MethodSource("failures")
    void anErrorWithNothingWrittenGivesRedisBack(Supplier<RuntimeException> failure) {
        SaleState untouched = saleState(itemId);

        refused(service(failingWithoutWriting(failure), reader), HttpStatus.SERVICE_UNAVAILABLE,
                ErrorCode.RESERVATION_UNAVAILABLE);

        assertThat(saleState(itemId)).isEqualTo(untouched);
        assertThat(spy.rollbacks()).isEqualTo(1);
    }

    @ParameterizedTest
    @MethodSource("failures")
    void aCommitThatOnlyLooksFailedSucceedsWithTheStoredData(Supplier<RuntimeException> failure) {
        ReserveService target = service(failingAfterCommit(failure), reader);
        ReservationWriter.Reservation[] result = new ReservationWriter.Reservation[1];

        assertThatCode(() -> result[0] = target.purchase(CUSTOMER, order())).doesNotThrowAnyException();

        assertThat(result[0].reservationId()).isEqualTo(attempted.get(0));
        assertThat(result[0].expiresAt()).isEqualTo(jdbc.queryForObject(
                "SELECT expires_at FROM flash_sale_reservations WHERE id = ?", OffsetDateTime.class, attempted.get(0))
                .toInstant());
        assertThat(result[0].itemId()).isEqualTo(itemId);
        assertThat(result[0].quantity()).isEqualTo(2);
        assertThat(result[0].unitPrice()).isEqualTo(30000);
        assertThat(result[0].status()).isEqualTo("RESERVED");
        assertRedisStillHolds();
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
        assertThat(fixtures.outboxCount()).isEqualTo(1);
    }

    @Test
    void theCustomerOfACommitThatOnlyLooksFailedGets201() throws Exception {
        ReserveService target = service(failingAfterCommit(() -> new TransactionSystemException("test")), reader);

        MvcResult result = MockMvcBuilders.standaloneSetup(new ReservationController(target))
                .setCustomArgumentResolvers(new CurrentUserResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build()
                .perform(json(asCustomer(CUSTOMER, post("/reservations")), order()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).contains(attempted.get(0).toString());
    }

    @Test
    void whenTheReadBackIsImpossibleRedisIsKeptAndTheWarningCanBeReconciled() {
        Unreadable unreadable = new Unreadable();

        refused(service(failingAfterCommit(() -> new TransactionSystemException("test")), unreadable),
                HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.RESERVATION_UNAVAILABLE);

        assertThat(unreadable.calls).isEqualTo(1);
        assertRedisStillHolds();
        assertThat(messages(Level.WARN)).singleElement().asString().contains("món " + itemId, "khách " + CUSTOMER,
                "số lượng 2", attempted.get(0).toString());
    }

    @Test
    void aStepOneRefusalThatCannotBeReadBackAlsoKeepsRedis() {
        refused(service(failingWithoutWriting(() -> ReservationWriter.refusal(ErrorCode.SESSION_ENDED)),
                new Unreadable()), HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.RESERVATION_UNAVAILABLE);

        assertRedisStillHolds();
    }

    // ------------------------------------------------------------------ US1-12

    /** Lượt giữ có trong cơ sở dữ liệu nhưng {@code fs:buyers} không có khách (Redis lệch). */
    private UUID existingReservation() {
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, expires_at,
                    created_at) VALUES (?, ?, ?, 30000, 1, 'RESERVED', ?, ?)""", id, itemId, CUSTOMER,
                now.plusSeconds(300).atOffset(ZoneOffset.UTC), now.atOffset(ZoneOffset.UTC));
        return id;
    }

    @Test
    void theOnePerCustomerConstraintGivesRedisBackAndAnswersAlreadyReserved() {
        UUID existing = existingReservation();
        SaleState untouched = saleState(itemId);

        ApiException refusal = refused(service(writer, reader), HttpStatus.CONFLICT, ErrorCode.ALREADY_RESERVED);

        assertThat(refusal.details()).containsEntry("reservationId", existing).containsKey("expiresAt");
        assertThat(saleState(itemId)).isEqualTo(untouched);
        assertNoDatabaseMessageWasLogged();
    }

    @Test
    void theNoOversellConstraintGivesRedisBackAndAnswersSoldOut() {
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = total_quantity WHERE id = ?", itemId);
        SaleState untouched = saleState(itemId);

        refused(service(writer, reader), HttpStatus.CONFLICT, ErrorCode.SOLD_OUT);

        assertThat(saleState(itemId)).isEqualTo(untouched);
        assertNoDatabaseMessageWasLogged();
    }

    private void assertNoDatabaseMessageWasLogged() {
        assertThat(logged.list).allSatisfy(event -> {
            assertThat(event.getThrowableProxy()).isNull();
            assertThat(event.getFormattedMessage()).doesNotContain("duplicate key", "violates", "Failing row");
        });
    }

    // ------------------------------------------------------------------ hoàn tác cũng lỗi; không mở được giao dịch

    private void assertGiveBackFailureIsReported(ReserveService target) {
        spy.failRollbackWith(new RedisSystemException("test: Redis lỗi khi hoàn tác", null));

        refused(target, HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.RESERVATION_UNAVAILABLE);

        assertThat(messages(Level.ERROR)).singleElement().asString().contains("món " + itemId, "khách " + CUSTOMER,
                "số lượng 2", "mã giữ chỗ ");
        assertThat(saleState(itemId).stock()).isEqualTo("8");
    }

    @Test
    void aFailingGiveBackAfterAWriteErrorIs503AndAnError() {
        breakTheOutboxInsert();

        assertGiveBackFailureIsReported(service(writer, reader));
    }

    @Test
    void aFailingGiveBackAfterAStepOneRefusalIs503AndAnError() {
        jdbc.update("UPDATE flash_sale_sessions SET status = 'ENDED' WHERE id = ?", session.id());

        assertGiveBackFailureIsReported(service(writer, reader));
    }

    private ReservationWriter writerThatCannotOpenATransaction() {
        PlatformTransactionManager none = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                throw new CannotCreateTransactionException("test: không mở được giao dịch");
            }

            @Override
            public void commit(TransactionStatus status) {
                throw new IllegalStateException("không có giao dịch");
            }

            @Override
            public void rollback(TransactionStatus status) {
                throw new IllegalStateException("không có giao dịch");
            }
        };
        return new ReservationWriter(jdbc, none, jsonMapper, properties);
    }

    @Test
    void aFailingGiveBackWhenNoTransactionWasOpenedIs503AndAnError() {
        assertGiveBackFailureIsReported(service(writerThatCannotOpenATransaction(), reader));
    }

    @Test
    void whenNoTransactionWasOpenedThereIsNoReadBack() {
        SaleState untouched = saleState(itemId);
        Unreadable unreadable = new Unreadable();

        refused(service(writerThatCannotOpenATransaction(), unreadable), HttpStatus.SERVICE_UNAVAILABLE,
                ErrorCode.RESERVATION_UNAVAILABLE);

        assertThat(unreadable.calls).isZero();
        assertThat(saleState(itemId)).isEqualTo(untouched);
    }
}
