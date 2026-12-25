package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;

import io.github.resilience4j.bulkhead.Bulkhead;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Hoàn tác Redis của Phase P1 (tính năng 014, T018; US1-17, FR-109 ngoại lệ; research.md D209, D210): chỉ khi chắc chắn
 * cơ sở dữ liệu chưa ghi gì (bước 1 từ chối, hoặc không mở được giao dịch). Đây là test đỏ của đột biến S4 và S10.
 */
class ReserveServiceRollbackTest extends FlashSaleIntegrationTest {

    private static final long CUSTOMER = 501;

    @Autowired
    private ReserveService service;

    @Autowired
    private PurchaseValidator validator;

    @Autowired
    private ReservationLookup lookup;

    @Autowired
    private ReservationReader reader;

    @Autowired
    private Bulkhead purchaseBulkhead;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private DataSourceProperties dataSourceProperties;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private FlashSaleProperties properties;

    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    private ActiveSession session;
    private long itemId;
    private SaleState untouched;

    @BeforeEach
    void oneLoadedItem() {
        session = activeSession();
        itemId = loadedItem(session, 901, 10, 3, null);
        untouched = saleState(itemId);
        logged.start();
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).addAppender(logged);
    }

    @AfterEach
    void stopCapturing() {
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).detachAppender(logged);
    }

    private String order() {
        return body("itemId", itemId, "quantity", 2, "recipientName", "Nguyễn Văn A", "recipientPhone", "0901234567",
                "deliveryStreet", "12 Lê Lợi", "deliveryWard", "Bến Nghé", "deliveryProvince", "TP. Hồ Chí Minh");
    }

    private void assertRefused(ReserveService target, HttpStatus status, ErrorCode code) {
        ApiException refusal = catchThrowableOfType(ApiException.class, () -> target.purchase(CUSTOMER, order()));
        assertThat(refusal).as("phải bị từ chối").isNotNull();
        assertThat(refusal.code()).isEqualTo(code);
        assertThat(refusal.status()).isEqualTo(status);
    }

    private ReserveService serviceWith(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        ReservationWriter writer = new ReservationWriter(jdbcTemplate, transactionManager, jsonMapper, properties);
        return new ReserveService(validator, redis, writer, reader, lookup, jdbc, properties, clock, purchaseBulkhead);
    }

    private List<String> warnings() {
        return logged.list.stream().filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    @ParameterizedTest
    @CsvSource({"SCHEDULED, SESSION_NOT_STARTED", "ENDED, SESSION_ENDED", "CANCELLED, SESSION_ENDED"})
    void aSessionThatIsNotActiveInTheDatabaseGivesRedisBack(String status, ErrorCode code) {
        jdbc.update("UPDATE flash_sale_sessions SET status = ?, cancel_reason = 'test' WHERE id = ?", status,
                session.id());

        assertRefused(service, HttpStatus.CONFLICT, code);

        assertThat(saleState(itemId)).isEqualTo(untouched);
    }

    @Test
    void anItemNoLongerApprovedInTheDatabaseGivesRedisBack() {
        jdbc.update("UPDATE flash_sale_items SET status = 'REMOVED', review_note = 'test' WHERE id = ?", itemId);

        assertRefused(service, HttpStatus.CONFLICT, ErrorCode.ITEM_WITHDRAWN);

        assertThat(saleState(itemId)).isEqualTo(untouched);
    }

    /** Trình quản lý giao dịch không bao giờ mở được giao dịch. */
    private static final class NoTransaction implements PlatformTransactionManager {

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
    }

    @Test
    void aTransactionThatCannotBeOpenedGivesRedisBack() {
        assertRefused(serviceWith(jdbc, new NoTransaction()), HttpStatus.SERVICE_UNAVAILABLE,
                ErrorCode.RESERVATION_UNAVAILABLE);

        assertThat(saleState(itemId)).isEqualTo(untouched);
        assertThat(warnings()).singleElement().asString().contains(Long.toString(itemId), "501");
    }

    @Test
    void anExhaustedConnectionPoolGivesRedisBack() throws SQLException {
        try (HikariDataSource small = new HikariDataSource()) {
            small.setJdbcUrl(dataSourceProperties.getUrl() != null ? dataSourceProperties.getUrl()
                    : dataSource.unwrap(HikariDataSource.class).getJdbcUrl());
            small.setUsername(dataSource.unwrap(HikariDataSource.class).getUsername());
            small.setPassword(dataSource.unwrap(HikariDataSource.class).getPassword());
            small.setMaximumPoolSize(1);
            small.setConnectionTimeout(250);
            DataSourceTransactionManager transactionManager = new DataSourceTransactionManager(small);

            try (Connection held = small.getConnection()) {
                // đúng là pool cạn ném ngoại lệ mà mã đường mua dựa vào
                assertThatThrownBy(() -> transactionManager.getTransaction(new DefaultTransactionDefinition()))
                        .isInstanceOf(CannotCreateTransactionException.class);

                assertRefused(serviceWith(new JdbcTemplate(small), transactionManager), HttpStatus.SERVICE_UNAVAILABLE,
                        ErrorCode.RESERVATION_UNAVAILABLE);
            }
        }

        assertThat(saleState(itemId)).isEqualTo(untouched);
    }

    @Test
    void anUpdateThatStillFindsNoRowOnTheRetryGivesRedisBack() {
        jdbc.update("UPDATE flash_sale_sessions SET status = 'SCHEDULED' WHERE id = ?", session.id());
        JdbcTemplate alwaysSeemsSellable = new JdbcTemplate(dataSource) {
            @Override
            public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
                if (sql.stripLeading().startsWith("SELECT s.status")) {
                    return super.query("SELECT 'ACTIVE' AS session_status, 'APPROVED' AS item_status", rowMapper);
                }
                return super.query(sql, rowMapper, args);
            }
        };

        assertRefused(serviceWith(alwaysSeemsSellable, new DataSourceTransactionManager(dataSource)),
                HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.RESERVATION_UNAVAILABLE);

        assertThat(saleState(itemId)).isEqualTo(untouched);
    }

    /**
     * Lỗi cơ sở dữ liệu khác: chưa biết đã ghi hay chưa nên KHÔNG hoàn tác (research.md D210, giai đoạn P1). Bảng suất bán
     * bị đổi tên nên cả phép đọc lại của P2 cũng sẽ không đọc được: kết quả này không đổi khi P2 thêm phép đọc lại.
     */
    @Test
    void anotherDatabaseErrorIsUnavailableAndRedisKeepsTheSlots() {
        jdbc.execute("ALTER TABLE flash_sale_items RENAME TO items_hidden");
        try {
            assertRefused(service, HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.RESERVATION_UNAVAILABLE);
        } finally {
            jdbc.execute("ALTER TABLE items_hidden RENAME TO flash_sale_items");
        }

        assertThat(saleState(itemId)).satisfies(state -> {
            assertThat(state.stock()).isEqualTo("8");
            assertThat(state.buyers()).containsExactly("501");
            assertThat(state.reservations()).isZero();
            assertThat(state.outboxRows()).isZero();
        });
        assertThat(warnings()).singleElement().asString().contains(Long.toString(itemId), "501");
    }
}
