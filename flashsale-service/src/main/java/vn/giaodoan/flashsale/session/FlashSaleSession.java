package vn.giaodoan.flashsale.session;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Phiên Flash Sale (bảng {@code flash_sale_sessions}, data-model.md mục 2). Hai phiên chưa hủy không chồng khung giờ
 * (ràng buộc {@code ex_flash_sale_sessions_overlap}, nửa khoảng). {@code version} là khóa lạc quan: Admin sửa phiên đúng lúc
 * bộ lập lịch mở nó (research.md D190). Thời gian là {@code TIMESTAMPTZ}, lưu UTC.
 */
@Entity
@Table(name = "flash_sale_sessions")
public class FlashSaleSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 1–100 ký tự sau khi cắt khoảng trắng hai đầu. */
    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private SessionStatus status;

    /** 1–255 ký tự; bắt buộc khi {@code CANCELLED} ({@code ck_flash_sale_sessions_cancel}). */
    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    protected FlashSaleSession() {
    }

    public FlashSaleSession(String name, Instant startAt, Instant endAt, long createdBy, Instant now) {
        this.name = name;
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = SessionStatus.SCHEDULED;
        this.createdBy = createdBy;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Sửa tên và khung giờ (chỉ khi {@code SCHEDULED}; người gọi đã kiểm). */
    public void edit(String name, Instant startAt, Instant endAt, Instant now) {
        this.name = name;
        this.startAt = startAt;
        this.endAt = endAt;
        this.updatedAt = now;
    }

    /** Hủy phiên kèm lý do (chỉ khi {@code SCHEDULED}; người gọi đã kiểm). */
    public void cancel(String reason, Instant now) {
        this.status = SessionStatus.CANCELLED;
        this.cancelReason = reason;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public SessionStatus getStatus() {
        return status;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Integer getVersion() {
        return version;
    }
}
