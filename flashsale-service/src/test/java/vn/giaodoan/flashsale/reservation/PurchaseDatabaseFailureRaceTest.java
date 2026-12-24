package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * C5 (tính năng 014, T058; US2-10): tranh 30 suất trong khi khoảng 20% giao dịch hỏng lúc ghi outbox. Test đỏ của đột biến
 * S1 và S6.
 */
class PurchaseDatabaseFailureRaceTest extends PurchaseConcurrencyTestBase {

    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    @BeforeEach
    void breakSomeTransactions() {
        jdbc.execute("""
                CREATE FUNCTION test_sometimes_break() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF random() < 0.2 THEN RAISE EXCEPTION 'test: hỏng ngẫu nhiên'; END IF;
                    RETURN NEW;
                END $$""");
        jdbc.execute("CREATE TRIGGER test_sometimes_break BEFORE INSERT ON outbox_events "
                + "FOR EACH ROW EXECUTE FUNCTION test_sometimes_break()");
        logged.start();
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).addAppender(logged);
    }

    @AfterEach
    void repair() {
        ((Logger) LoggerFactory.getLogger(ReserveService.class)).detachAppender(logged);
        jdbc.execute("DROP TRIGGER IF EXISTS test_sometimes_break ON outbox_events");
        jdbc.execute("DROP FUNCTION IF EXISTS test_sometimes_break()");
    }

    @Test
    void failedTransactionsGiveTheirSlotsBackAndTheInvariantsHold() throws Exception {
        long failures = 0;
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            long itemId = newItem(30, 3);

            List<Answer> answers = race(itemId, buyers(100, 3));

            assertThat(answers.stream().filter(answer -> !answer.succeeded())).extracting(Answer::refusal)
                    .isSubsetOf(ErrorCode.SOLD_OUT, ErrorCode.RESERVATION_UNAVAILABLE);
            long failed = answers.stream().filter(answer -> answer.refusal() == ErrorCode.RESERVATION_UNAVAILABLE)
                    .count();
            assertThat(spy.rollbacks()).as("lần %d: mỗi giao dịch hỏng hoàn tác một lần", iteration)
                    .isEqualTo((int) failed);
            assertInvariants(itemId, 30, answers);
            failures += failed;
        }
        assertThat(failures).as("trigger phải thật sự làm hỏng một số giao dịch").isPositive();
        assertThat(logged.list).extracting(ILoggingEvent::getFormattedMessage)
                .as("không có nhánh đọc lại không được").noneMatch(message -> message.contains("không đọc lại được"));
    }
}
