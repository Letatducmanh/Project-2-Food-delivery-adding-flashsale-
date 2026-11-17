package vn.giaodoan.identity.outbox;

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
 * Sự kiện chờ phát (Transactional Outbox), bảng {@code outbox_events}. Ở 002 chỉ {@code INSERT} ở trạng thái
 * {@code PENDING}; chưa có job đọc và phát lên Kafka.
 */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent implements Persistable<UUID> {

    static final String USER_REGISTERED = "UserRegistered";
    static final String USER_EVENTS_TOPIC = "user-events";
    static final String USER_AGGREGATE = "User";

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

    /** Sự kiện {@code UserRegistered} ở trạng thái chờ phát, topic {@code user-events}. */
    public static OutboxEvent userRegistered(UUID id, Long userId, String payloadJson, Instant now) {
        OutboxEvent event = new OutboxEvent();
        event.id = id;
        event.aggregateType = USER_AGGREGATE;
        event.aggregateId = Long.toString(userId);
        event.eventType = USER_REGISTERED;
        event.topic = USER_EVENTS_TOPIC;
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

    public String getLastError() {
        return lastError;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
