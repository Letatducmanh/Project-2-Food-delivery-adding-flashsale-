package vn.giaodoan.restaurant.restaurant;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Nhà hàng (bảng {@code restaurants}, V1). Không ánh xạ {@code open_time}, {@code close_time}, {@code rating_avg},
 * {@code rating_count}: ngoài phạm vi (hoặc do DB tự điền như {@code search_text} qua trigger
 * {@code trg_restaurants_search_text}). Các cột đó cho phép NULL hoặc có mặc định nên INSERT không ánh xạ chúng vẫn hợp
 * lệ. Từ tính năng 007 có ánh xạ {@code description}, {@code logo_url} (thành {@link #getLogoKey()}) và
 * {@code cover_image_url} (thành {@link #getCoverKey()}); hai cột {@code *_url} giữ KHÓA TỆP trong kho ảnh quán, không
 * phải URL. Ràng buộc nằm ở V1 (không sửa): {@code uq_restaurants_owner}, {@code ck_restaurants_reject},
 * {@code ck_restaurants_open_only_approved}, {@code ck_restaurants_fee}.
 */
@Entity
@Table(name = "restaurants")
public class Restaurant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Chủ quán: tham chiếu logic tới {@code identity_db.users.id}, không {@code @ManyToOne}, không khóa ngoại. */
    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    /** Đã bỏ khoảng trắng hai đầu, tối đa 150. */
    @Column(name = "name", nullable = false, length = 150)
    private String name;

    /** 10 chữ số liền (đã chuẩn hóa). */
    @Column(name = "phone", nullable = false, length = 15)
    private String phone;

    @Column(name = "street", nullable = false, length = 255)
    private String street;

    @Column(name = "ward", nullable = false, length = 100)
    private String ward;

    @Column(name = "province", nullable = false, length = 100)
    private String province;

    /** Đồng, không âm; trần 1 000 000 chỉ kiểm ở mã (V1 chỉ chặn số âm). */
    @Column(name = "delivery_fee", nullable = false)
    private long deliveryFee;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 20)
    private ApprovalStatus approvalStatus;

    /** Lý do từ chối hồ sơ; bắt buộc khi {@code REJECTED} (V1: {@code ck_restaurants_reject}). */
    @Column(name = "review_note", length = 500)
    private String reviewNote;

    /** Admin duyệt hoặc từ chối: tham chiếu logic tới {@code identity_db.users.id}. */
    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "operating_status", nullable = false, length = 10)
    private OperatingStatus operatingStatus;

    /** Mô tả quán đã chuẩn hóa (tối đa 500 code point ở mã, cột cho 1000); {@code null} là chưa có, không bao giờ rỗng. */
    @Column(name = "description", length = 1000)
    private String description;

    /** Khóa tệp logo {@code <UUID>.<jpg|png>} trong kho ảnh quán (cột {@code logo_url}); {@code null} là chưa có. */
    @Column(name = "logo_url", length = 500)
    private String logoKey;

    /** Khóa tệp ảnh bìa {@code <UUID>.<jpg|png>} trong kho ảnh quán (cột {@code cover_image_url}); {@code null} là chưa có. */
    @Column(name = "cover_image_url", length = 500)
    private String coverKey;

    /** Thời điểm gửi hồ sơ lần đầu; mã tự đặt khi tạo (không dựa vào mặc định của cột). */
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** V1 không có trigger cho cột này nên mã tự đặt khi tạo và trong {@link #touchUpdatedAt()}. */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Khóa lạc quan; gửi ra client và nhận lại ở sửa thông tin và gửi lại hồ sơ. */
    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    protected Restaurant() {
    }

    /** Nhà hàng mới: chờ duyệt, tạm ngưng nhận đơn (FR-005). */
    public static Restaurant newPending(Long ownerId, String name, String phone, String street, String ward,
            String province, long deliveryFee, Instant now) {
        Restaurant restaurant = new Restaurant();
        restaurant.ownerId = ownerId;
        restaurant.name = name;
        restaurant.phone = phone;
        restaurant.street = street;
        restaurant.ward = ward;
        restaurant.province = province;
        restaurant.deliveryFee = deliveryFee;
        restaurant.approvalStatus = ApprovalStatus.PENDING;
        restaurant.operatingStatus = OperatingStatus.PAUSED;
        restaurant.createdAt = now;
        restaurant.updatedAt = now;
        return restaurant;
    }

    /**
     * Đặt {@code updated_at} một cách tường minh. Mọi thao tác ghi của chủ quán gọi hàm này với một thời điểm LỚN HƠN
     * giá trị đang lưu, để thực thể luôn ở trạng thái "đã đổi" và {@code version} luôn tăng đúng 1 (không dựa vào việc
     * có cột nào khác đổi hay không).
     */
    public void markUpdated(Instant at) {
        this.updatedAt = at;
    }

    @PreUpdate
    void touchUpdatedAt() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getStreet() {
        return street;
    }

    public void setStreet(String street) {
        this.street = street;
    }

    public String getWard() {
        return ward;
    }

    public void setWard(String ward) {
        this.ward = ward;
    }

    public String getProvince() {
        return province;
    }

    public void setProvince(String province) {
        this.province = province;
    }

    public long getDeliveryFee() {
        return deliveryFee;
    }

    public void setDeliveryFee(long deliveryFee) {
        this.deliveryFee = deliveryFee;
    }

    public ApprovalStatus getApprovalStatus() {
        return approvalStatus;
    }

    public void setApprovalStatus(ApprovalStatus approvalStatus) {
        this.approvalStatus = approvalStatus;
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

    public OperatingStatus getOperatingStatus() {
        return operatingStatus;
    }

    public void setOperatingStatus(OperatingStatus operatingStatus) {
        this.operatingStatus = operatingStatus;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getLogoKey() {
        return logoKey;
    }

    public void setLogoKey(String logoKey) {
        this.logoKey = logoKey;
    }

    public String getCoverKey() {
        return coverKey;
    }

    public void setCoverKey(String coverKey) {
        this.coverKey = coverKey;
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
