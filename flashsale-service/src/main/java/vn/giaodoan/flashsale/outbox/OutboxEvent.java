package vn.giaodoan.flashsale.outbox;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/**
 * Sự kiện chờ phát (Transactional Outbox), bảng {@code outbox_events} (sao từ order-service). Entity này chỉ
 * dùng để {@code INSERT} ở trạng thái {@code PENDING} (013, research.md D199); bộ phát của 014 đọc và cập nhật dòng bằng JDBC
 * ({@link OutboxRelayRepository}).
 */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent implements Persistable<UUID> {

    static final String SESSION_AGGREGATE = "FlashSaleSession";
    /** {@code aggregate_type} của {@code FlashSaleReserved} (tính năng 014; ghi bằng JDBC ở {@code ReservationWriter}). */
    public static final String RESERVATION_AGGREGATE = "FlashSaleReservation";
    public static final String SESSION_EVENTS_TOPIC = "flashsale-events";

    /** Sinh trong ứng dụng; cũng là {@code payload.eventId}. */
    @Id
    private UUID id;

    @Column(name = "aggregate_type", nullable = false, length = 50)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, length = 50)
    private String aggregateId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(name = "topic", nullable = false, length = 50)
    private String topic;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private OutboxStatus status;

    @Column(name = "retry_count", nullable = false)
    private Short retryCount;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    /** Id do ứng dụng gán nên Spring Data cần biết đối tượng còn mới để dùng persist thay vì merge. */
    @Transient
    private boolean isNew = true;

    protected OutboxEvent() {
    }

    /**
     * Sự kiện của một phiên ở trạng thái chờ phát: {@code aggregate_type = FlashSaleSession}, {@code topic =
     * flashsale-events}, {@code status = PENDING}, {@code retry_count = 0}.
     *
     * @param id          mã sự kiện (cũng là {@code payload.eventId})
     * @param sessionId   mã phiên (thành {@code aggregate_id} dạng chuỗi, khóa message Kafka sau này)
     * @param eventType   {@code FlashSaleSessionStarted}
     * @param payloadJson nội dung JSON đã dựng sẵn
     * @param now         thời điểm ghi
     */
    public static OutboxEvent pending(UUID id, long sessionId, String eventType, String payloadJson, Instant now) {
        OutboxEvent event = new OutboxEvent();
        event.id = id;
        event.aggregateType = SESSION_AGGREGATE;
        event.aggregateId = Long.toString(sessionId);
        event.eventType = eventType;
        event.topic = SESSION_EVENTS_TOPIC;
        event.payload = payloadJson;
        event.status = OutboxStatus.PENDING;
        event.retryCount = 0;
        event.createdAt = now;
        return event;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getTopic() {
        return topic;
    }

    public String getPayload() {
        return payload;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public Short getRetryCount() {
        return retryCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
