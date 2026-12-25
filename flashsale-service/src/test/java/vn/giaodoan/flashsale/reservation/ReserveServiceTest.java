package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Đường mua ở tầng dịch vụ với Redis và PostgreSQL THẬT, đồng hồ giả (tính năng 014, T017; "Independent Test" US1,
 * US1-2 đến US1-8, US1-13; FR-110, FR-111, FR-112, FR-114, FR-115). Đây là test đỏ của đột biến S9.
 */
class ReserveServiceTest extends FlashSaleIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long OTHER = 502;
    private static final Instant NOW = Instant.parse("2030-01-03T05:00:00.250Z");

    @Autowired
    private ReserveService service;

    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    private ActiveSession session;
    private long itemA;

    @BeforeEach
    void oneSaleWithThreeSlotsAtMostTwoPerCustomer() {
        clock.setInstant(NOW);
        session = activeSession();
        itemA = loadedItem(session, 901, 3, 2, null);
        logged.start();
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).addAppender(logged);
    }

    @AfterEach
    void stopCapturing() {
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).detachAppender(logged);
    }

    private static String order(long itemId, int quantity) {
        return body("itemId", itemId, "quantity", quantity, "recipientName", "Nguyễn Văn A", "recipientPhone",
                "0901234567", "deliveryStreet", "12 Lê Lợi", "deliveryWard", "Bến Nghé", "deliveryProvince",
                "TP. Hồ Chí Minh");
    }

    private ApiException refused(long customerId, long itemId, int quantity) {
        ApiException refusal = catchThrowableOfType(ApiException.class,
                () -> service.purchase(customerId, order(itemId, quantity)));
        assertThat(refusal).as("phải bị từ chối").isNotNull();
        return refusal;
    }

    /** Bị từ chối đúng mã, đúng HTTP, và không gì ở Redis hay cơ sở dữ liệu thay đổi. */
    private ApiException assertRefusedWithoutAnyChange(long customerId, long itemId, int quantity, HttpStatus status,
            ErrorCode code) {
        SaleState before = saleState(itemId);
        ApiException refusal = refused(customerId, itemId, quantity);
        assertThat(refusal.code()).isEqualTo(code);
        assertThat(refusal.status()).isEqualTo(status);
        assertThat(saleState(itemId)).isEqualTo(before);
        return refusal;
    }

    private List<String> warnings() {
        return logged.list.stream().filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    @Test
    void theIndependentTestOfStoryOne() {
        ReservationWriter.Reservation held = service.purchase(CUSTOMER, order(itemA, 2));

        assertThat(held.quantity()).isEqualTo(2);
        assertThat(held.unitPrice()).isEqualTo(30000);
        assertThat(held.status()).isEqualTo("RESERVED");
        assertThat(held.createdAt()).isEqualTo(NOW);
        assertThat(held.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(saleState(itemA)).satisfies(state -> {
            assertThat(state.stock()).isEqualTo("1");
            assertThat(state.buyers()).containsExactly("501");
            assertThat(state.buyersExpireAt()).isEqualTo(state.stockExpireAt());
            assertThat(state.soldQuantity()).isEqualTo(2);
            assertThat(state.reservations()).isEqualTo(1);
            assertThat(state.outboxRows()).isEqualTo(1);
        });

        ApiException again = assertRefusedWithoutAnyChange(CUSTOMER, itemA, 1, HttpStatus.CONFLICT,
                ErrorCode.ALREADY_RESERVED);
        assertThat(again.details()).containsOnly(
                org.assertj.core.api.Assertions.entry("reservationId", held.reservationId()),
                org.assertj.core.api.Assertions.entry("expiresAt", held.expiresAt()));
        assertRefusedWithoutAnyChange(OTHER, itemA, 3, HttpStatus.CONFLICT, ErrorCode.LIMIT_EXCEEDED);
        assertRefusedWithoutAnyChange(OTHER, itemA, 2, HttpStatus.CONFLICT, ErrorCode.SOLD_OUT);

        assertThat(service.purchase(OTHER, order(itemA, 1)).quantity()).isEqualTo(1);
        assertThat(saleState(itemA).stock()).isEqualTo("0");

        clock.setInstant(session.endAt());
        assertRefusedWithoutAnyChange(777, itemA, 1, HttpStatus.CONFLICT, ErrorCode.SESSION_ENDED);
    }

    @Test
    void theTimeIsCutToMillisecondsOnceForTheWholeRequest() {
        clock.setInstant(Instant.parse("2030-01-03T05:00:00.123456789Z"));

        ReservationWriter.Reservation held = service.purchase(CUSTOMER, order(itemA, 1));

        assertThat(held.createdAt()).isEqualTo(clock.instant().truncatedTo(ChronoUnit.MILLIS));
        assertThat(held.expiresAt()).isEqualTo(Instant.parse("2030-01-03T05:05:00.123Z"));
    }

    @Test
    void beforeTheStartIsNotStarted() {
        clock.setInstant(session.startAt().minusMillis(1));

        assertRefusedWithoutAnyChange(CUSTOMER, itemA, 1, HttpStatus.CONFLICT, ErrorCode.SESSION_NOT_STARTED);
    }

    @Test
    void anItemWithdrawnInRedisIsRefused() {
        redis.opsForHash().put("fs:item:" + itemA, "status", "REMOVED");

        assertRefusedWithoutAnyChange(CUSTOMER, itemA, 1, HttpStatus.CONFLICT, ErrorCode.ITEM_WITHDRAWN);
    }

    @Test
    void anInvalidBodyNeverReachesRedis() {
        redis.delete("fs:stock:" + itemA);

        assertThatThrownBy(() -> service.purchase(CUSTOMER, "{}"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_ERROR));
        assertThat(warnings()).isEmpty();
    }

    @Test
    void alreadyReservedNeverCarriesAnotherCustomersReservation() {
        service.purchase(CUSTOMER, order(itemA, 1));
        // khách thứ hai có trong tập người mua nhưng không có lượt giữ (lệch do sự cố)
        redis.opsForSet().add("fs:buyers:" + itemA, Long.toString(OTHER));

        ApiException refusal = assertRefusedWithoutAnyChange(OTHER, itemA, 1, HttpStatus.CONFLICT,
                ErrorCode.ALREADY_RESERVED);

        assertThat(refusal.details()).isNull();
        assertThat(warnings()).singleElement().asString().contains(Long.toString(itemA), "502");
    }

    @Test
    void aReleasedReservationIsNotReported() {
        service.purchase(CUSTOMER, order(itemA, 1));
        jdbc.update("""
                UPDATE flash_sale_reservations SET status = 'RELEASED', release_reason = 'PAYMENT_TIMEOUT',
                    released_at = now()""");

        assertThat(refused(CUSTOMER, itemA, 1).details()).isNull();
    }

    @Test
    void aDatabaseErrorDuringTheLookupIsStill409WithoutDetails() {
        service.purchase(CUSTOMER, order(itemA, 1));
        SaleState before = saleState(itemA);
        ApiException refusal;
        jdbc.execute("ALTER TABLE flash_sale_reservations RENAME TO reservations_hidden");
        try {
            refusal = refused(CUSTOMER, itemA, 1);
        } finally {
            jdbc.execute("ALTER TABLE reservations_hidden RENAME TO flash_sale_reservations");
        }

        assertThat(refusal.code()).isEqualTo(ErrorCode.ALREADY_RESERVED);
        assertThat(refusal.status()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(refusal.details()).isNull();
        assertThat(saleState(itemA)).isEqualTo(before);
        assertThat(warnings()).singleElement().asString().contains(Long.toString(itemA), "501");
    }

    @Test
    void twoItemsAreIndependent() {
        long itemB = loadedItem(session, 902, 5, 1, "https://example.com/b.jpg");
        service.purchase(CUSTOMER, order(itemA, 2));
        SaleState stateOfA = saleState(itemA);

        ReservationWriter.Reservation second = service.purchase(CUSTOMER, order(itemB, 1));

        assertThat(second.itemId()).isEqualTo(itemB);
        assertThat(saleState(itemB).stock()).isEqualTo("4");
        assertThat(saleState(itemB).soldQuantity()).isEqualTo(1);
        assertThat(saleState(itemA)).extracting(SaleState::stock, SaleState::buyers, SaleState::soldQuantity)
                .containsExactly(stateOfA.stock(), stateOfA.buyers(), stateOfA.soldQuantity());
    }

    /** Giá trong Redis lệch cơ sở dữ liệu (Edge Cases): phản hồi, lượt giữ và sự kiện đều theo cơ sở dữ liệu. */
    @Test
    void thePriceAlwaysComesFromTheDatabaseEvenWhenRedisDisagrees() {
        redis.opsForHash().put("fs:item:" + itemA, "salePrice", "11111");
        redis.opsForHash().put("fs:item:" + itemA, "originalPrice", "99999");
        jdbc.update("UPDATE flash_sale_items SET sale_price = 27000, original_price = 45000 WHERE id = ?", itemA);

        ReservationWriter.Reservation held = service.purchase(CUSTOMER, order(itemA, 2));

        assertThat(held.unitPrice()).isEqualTo(27000);
        assertThat(jdbc.queryForObject("SELECT unit_price FROM flash_sale_reservations WHERE item_id = ?", Long.class,
                itemA)).isEqualTo(27000);
        assertThat(jdbc.queryForMap("""
                SELECT (payload ->> 'salePrice')::bigint AS sale, (payload ->> 'originalPrice')::bigint AS original
                FROM outbox_events WHERE event_type = 'FlashSaleReserved'"""))
                .containsEntry("sale", 27000L).containsEntry("original", 45000L);
    }

    @Test
    void anItemThatWasNeverLoadedIsNotFoundWithoutAWarning() {
        jdbc.update("UPDATE flash_sale_sessions SET status = 'SCHEDULED' WHERE id = ?", session.id());
        long unloaded = fixtures.insertApprovedItem(session.id(), 903, 5, 1, null);

        ApiException refusal = refused(CUSTOMER, unloaded, 1);

        assertThat(refusal.code()).isEqualTo(ErrorCode.ITEM_NOT_FOUND);
        assertThat(refusal.status()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(warnings()).isEmpty();
        assertThat(redis.hasKey("fs:stock:" + unloaded)).isFalse();
    }

    @Test
    void aKeyLostWhileTheSessionIsActiveIsNotFoundAndWarns() {
        redis.delete("fs:stock:" + itemA);

        ApiException refusal = refused(CUSTOMER, itemA, 1);

        assertThat(refusal.code()).isEqualTo(ErrorCode.ITEM_NOT_FOUND);
        assertThat(warnings()).singleElement().asString()
                .contains(Long.toString(itemA), Long.toString(session.id()));
        assertThat(redis.hasKey("fs:stock:" + itemA)).isFalse();
    }

    @Test
    void anUnknownItemIsNotFound() {
        assertThat(refused(CUSTOMER, 999_999, 1).code()).isEqualTo(ErrorCode.ITEM_NOT_FOUND);
    }

    @Test
    void theRestaurantServiceIsNeverCalledOnThePurchasePath() {
        ReservationWriter.Reservation held = service.purchase(CUSTOMER, order(itemA, 1));

        assertThat(held.reservationId()).isNotEqualTo(new UUID(0, 0));
        assertThat(RESTAURANT.receivedDishIds()).isEmpty();
        assertThat(RESTAURANT.receivedQueries()).isEmpty();
    }
}
