package vn.giaodoan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.IllegalTransactionStateException;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.flashsale.lifecycle.LifecycleSummary;
import vn.giaodoan.flashsale.lifecycle.LifecycleTestBase;
import vn.giaodoan.flashsale.lifecycle.RecordingLifecycleHookConfig;

/**
 * Sự kiện {@code FlashSaleSessionStarted} ghi vào outbox CÙNG giao dịch mở phiên (tasks.md T062; FR-315, SC-012; research.md
 * D196, D199; contracts/flashsale-events.md). Thứ tự trong giao dịch: UPDATE, ghi outbox, rồi kiểm lại tập {@code APPROVED}
 * (có mã mới thì {@code StaleLoadException}, rollback CẢ UPDATE LẪN outbox): ca ép rollback xảy ra SAU khi dòng outbox đã
 * được ghi, nên test lộ được dòng outbox mồ côi. Là test đỏ của ĐỘT BIẾN M6 ({@code MANDATORY} thành
 * {@code REQUIRES_NEW}). Không có bộ phát và không có Kafka: dòng giữ {@code PENDING}.
 */
@Import(RecordingLifecycleHookConfig.class)
class OutboxSameTransactionTest extends LifecycleTestBase {

    @Autowired
    private RecordingLifecycleHookConfig.Recording hook;

    @Autowired
    private FlashSaleEventWriter writer;

    @BeforeEach
    void clearTheSeam() {
        hook.clear();
    }

    @Test
    void anOpenedSessionHasExactlyOneOutboxRowWithTheContractFields() {
        long item1 = approvedItem(901, 10);
        long item2 = approvedItem(902, 20);
        Instant openedAt = START.plusSeconds(3);

        lifecycle.runOnce(openedAt);

        Map<String, Object> row = onlyOutboxRow();
        assertThat(row.get("aggregate_type")).isEqualTo("FlashSaleSession");
        assertThat(row.get("aggregate_id")).isEqualTo(Long.toString(sessionId));
        assertThat(row.get("event_type")).isEqualTo("FlashSaleSessionStarted");
        assertThat(row.get("topic")).isEqualTo("flashsale-events");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        JsonNode payload = payloadOf(row);
        assertThat(UUID.fromString(payload.get("eventId").asString())).isEqualTo(row.get("id"));
        assertThat(payload.get("eventType").asString()).isEqualTo("FlashSaleSessionStarted");
        assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(openedAt);
        assertThat(payload.get("sessionId").asLong()).isEqualTo(sessionId);
        assertThat(payload.get("name").asString()).isEqualTo("Flash Sale trưa");
        assertThat(Instant.parse(payload.get("startAt").asString())).isEqualTo(START);
        assertThat(Instant.parse(payload.get("endAt").asString())).isEqualTo(END);
        assertThat(payload.get("itemCount").asInt()).isEqualTo(2);
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("eventId", "eventType", "occurredAt", "sessionId",
                "name", "startAt", "endAt", "itemCount");
        assertThat(fsKeys()).contains("fs:stock:" + item1, "fs:stock:" + item2);
    }

    @Test
    void whenTheOpenRollsBackBecauseANewApprovalSlippedIn_theUpdateAndTheOutboxRowAreBothRolledBack() {
        approvedItem(901, 10);
        // đăng ký APPROVED mới lọt vào giữa nạp và mở: món 999 có ở restaurant-service nhưng chưa được nạp
        RESTAURANT.putSellableDish(999, RESTAURANT_ID, "Món 999", 50_000);
        hook.actOnNextLoads(id -> fixtures.insertItem(id, 999, RESTAURANT_ID, MERCHANT, 10, "APPROVED"));

        LifecycleSummary summary = lifecycle.runOnce(START);

        assertThat(statusOf(sessionId)).as("rollback thu hồi UPDATE: vẫn SCHEDULED").isEqualTo("SCHEDULED");
        assertThat(fixtures.sessionVersion(sessionId)).isZero();
        assertThat(fixtures.outboxCount()).as("rollback thu hồi cả dòng outbox đã ghi trước bước kiểm lại").isZero();
        assertThat(summary.opened()).isZero();
        assertThat(summary.stale()).isEqualTo(1);
        assertThat(summary.failedSessionIds()).isEmpty();

        // lượt sau: nạp món mới rồi mở bình thường, đúng một dòng outbox, itemCount gồm món mới
        hook.clear();
        lifecycle.runOnce(START.plusSeconds(5));

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(payloadOf(onlyOutboxRow()).get("itemCount").asInt()).isEqualTo(2);
    }

    @Test
    void anOpenedLateAndAnEmptySessionStillWriteTheEvent() {
        approvedItem(901, 10);
        lifecycle.runOnce(START.plus(Duration.ofMinutes(20)));
        long empty = scheduledSession("Phiên rỗng", END.plusSeconds(3600), END.plusSeconds(7200));

        lifecycle.runOnce(END.plusSeconds(3600));

        assertThat(statusOf(empty)).isEqualTo("ACTIVE");
        assertThat(fixtures.outboxCount()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?", Integer.class,
                Long.toString(empty))).isEqualTo(1);
    }

    @Test
    void aSessionThatEndsDirectlyOrIsCancelledWritesNoEvent() {
        long lapsed = scheduledSession("Quá hạn", END.plusSeconds(100), END.plusSeconds(200));
        long cancelled = fixtures.insertSession("Đã hủy", END.plusSeconds(300), END.plusSeconds(400), "CANCELLED");

        lifecycle.runOnce(END.plusSeconds(500));

        assertThat(statusOf(lapsed)).isEqualTo("ENDED");
        assertThat(statusOf(cancelled)).isEqualTo("CANCELLED");
        assertThat(fixtures.outboxCount()).isZero();
    }

    @Test
    void theWriterRefusesToRunOutsideATransaction() {
        approvedItem(901, 10);
        var session = sessionRepository.findById(sessionId).orElseThrow();

        assertThatThrownBy(() -> writer.writeSessionStarted(session, 1, START))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThat(fixtures.outboxCount()).isZero();
    }
}
