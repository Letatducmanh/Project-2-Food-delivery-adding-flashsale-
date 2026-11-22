package vn.giaodoan.restaurant.document;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Giấy tờ cơ sở (bảng {@code restaurant_documents}, V1). Một nhà hàng có nhiều dòng theo thời gian cho mỗi loại giấy
 * (giấy hiện hành và bất biến: FR-014a, FR-014b). V1 không có cột {@code version} nên KHÔNG dùng {@code @Version}:
 * bất biến do mã giữ dưới khóa dòng {@code restaurants} (D9). {@code expiry_date} không ánh xạ (không nhập ở 004).
 */
@Entity
@Table(name = "restaurant_documents")
public class RestaurantDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Cùng database nên V1 có khóa ngoại, nhưng giữ {@code Long} cho đơn giản (không {@code @ManyToOne}). */
    @Column(name = "restaurant_id", nullable = false)
    private Long restaurantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false, length = 30)
    private DocumentType docType;

    /** Tên tệp gốc đã làm sạch (tối đa 255), chỉ để hiển thị; tên lưu trên đĩa do hệ thống sinh. */
    @Column(name = "file_name", nullable = false, length = 255)
    private String originalName;

    /** Khóa tương đối {@code <UUID>.<pdf|jpg|png>} trong kho tệp, không phải đường dẫn tuyệt đối. */
    @Column(name = "file_url", nullable = false, length = 500)
    private String storageKey;

    /** {@code application/pdf}, {@code image/jpeg} hoặc {@code image/png} (V1: {@code ck_restaurant_documents_mime}). */
    @Column(name = "content_type", nullable = false, length = 50)
    private String contentType;

    /** Từ 1 đến 10485760 byte (V1: {@code ck_restaurant_documents_size}). */
    @Column(name = "file_size_bytes", nullable = false)
    private Integer fileSizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DocumentStatus status;

    /** Lý do từ chối; bắt buộc khi {@code REJECTED} (V1: {@code ck_restaurant_documents_reject}). */
    @Column(name = "review_note", length = 500)
    private String reviewNote;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    protected RestaurantDocument() {
    }

    /** Giấy mới tải lên: trạng thái chờ xem. */
    public static RestaurantDocument pending(Long restaurantId, DocumentType docType, String originalName,
            String storageKey, String contentType, int fileSizeBytes, Instant now) {
        RestaurantDocument document = new RestaurantDocument();
        document.restaurantId = restaurantId;
        document.docType = docType;
        document.originalName = originalName;
        document.storageKey = storageKey;
        document.contentType = contentType;
        document.fileSizeBytes = fileSizeBytes;
        document.status = DocumentStatus.PENDING;
        document.uploadedAt = now;
        return document;
    }

    public Long getId() {
        return id;
    }

    public Long getRestaurantId() {
        return restaurantId;
    }

    public DocumentType getDocType() {
        return docType;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public String getContentType() {
        return contentType;
    }

    public Integer getFileSizeBytes() {
        return fileSizeBytes;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentStatus status) {
        this.status = status;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public Long getReviewedBy() {
        return reviewedBy;
    }

    public void setReviewedBy(Long reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }
}
