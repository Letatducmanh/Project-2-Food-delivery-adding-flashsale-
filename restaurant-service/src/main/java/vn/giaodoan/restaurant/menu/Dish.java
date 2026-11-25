package vn.giaodoan.restaurant.menu;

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
 * Món ăn (bảng {@code dishes}, V1 và V3; data-model.md mục 4). KHÔNG ánh xạ {@code display_order}, {@code rating_avg},
 * {@code rating_count}, {@code search_text}: cột có {@code DEFAULT} hoặc do trigger {@code trg_dishes_search_text} tự điền,
 * {@code INSERT} bỏ qua chúng. Ràng buộc nằm ở V1 (không sửa): {@code ck_dishes_price}, {@code ck_dishes_approval},
 * {@code ck_dishes_reason}, khóa ngoại ghép {@code fk_dishes_category}.
 *
 * <p>Quy tắc nghiệp vụ (ma trận trạng thái) nằm ở {@link DishRules}; lớp này chỉ đổi dữ liệu theo từng chuyển trạng thái.
 */
@Entity
@Table(name = "dishes")
public class Dish {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "restaurant_id", nullable = false)
    private Long restaurantId;

    /** Danh mục của chính quán (khóa ngoại ghép ở cơ sở dữ liệu); {@code null} khi chưa chọn hoặc danh mục đã xóa. */
    @Column(name = "category_id")
    private Long categoryId;

    /** {@code VARCHAR(150) NOT NULL}, đã bỏ khoảng trắng hai đầu. */
    @Column(name = "name", nullable = false, length = 150)
    private String name;

    /** {@code VARCHAR(1000)}, {@code null} khi không có mô tả. */
    @Column(name = "description", length = 1000)
    private String description;

    /** Cột {@code image_url VARCHAR(500)}: khóa tệp tương đối {@code <UUID>.<jpg|png>}, không đường dẫn tuyệt đối. */
    @Column(name = "image_url", length = 500)
    private String imageKey;

    /** Đồng; {@code BIGINT NOT NULL}, {@code ck_dishes_price CHECK (price > 0)}; trần 10 000 000 chỉ ở mã. */
    @Column(name = "price", nullable = false)
    private long price;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, length = 20)
    private DishStatus approvalStatus;

    /** Lý do từ chối hoặc gỡ; bắt buộc khi {@code REJECTED}, {@code REMOVED} ({@code ck_dishes_reason}); tối đa 500. */
    @Column(name = "review_note", length = 500)
    private String reviewNote;

    /** Admin xử lý gần nhất: tham chiếu logic tới {@code identity_db.users.id}, không khóa ngoại. */
    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    /** Cột {@code is_available BOOLEAN NOT NULL DEFAULT true}. */
    @Column(name = "is_available", nullable = false)
    private boolean available;

    /** Xóa mềm; mọi truy vấn lọc {@code deleted_at IS NULL}. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** V3: thời điểm gửi duyệt gần nhất; chỉ {@link #submitNew} và {@link #resubmit} ghi. */
    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    /** V3: món đã từng có quyết định của Admin rồi được gửi lại ("món sửa lại"); không bao giờ về {@code false}. */
    @Column(name = "resubmitted", nullable = false)
    private boolean resubmitted;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** V1 không có trigger cho cột này nên mã tự đặt khi tạo và trong {@link #markUpdated} và {@link #touchUpdatedAt}. */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Khóa lạc quan; gửi ra client và nhận lại ở sửa, đổi giá, đổi danh mục. */
    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    protected Dish() {
    }

    /**
     * Món mới (FR-013): chờ duyệt, còn món, {@code createdAt = updatedAt = submittedAt = now} (cùng MỘT giá trị),
     * {@code resubmitted = false}. Tạo món chính là gửi duyệt; không có trạng thái nháp.
     */
    public static Dish submitNew(Long restaurantId, Long categoryId, String name, String description, String imageKey,
            long price, Instant now) {
        Dish dish = new Dish();
        dish.restaurantId = restaurantId;
        dish.categoryId = categoryId;
        dish.name = name;
        dish.description = description;
        dish.imageKey = imageKey;
        dish.price = price;
        dish.approvalStatus = DishStatus.PENDING;
        dish.available = true;
        dish.resubmitted = false;
        dish.submittedAt = now;
        dish.createdAt = now;
        dish.updatedAt = now;
        return dish;
    }

    /**
     * Gửi lại (FR-018, FR-023): về chờ duyệt, xóa lý do và người, thời điểm xử lý cũ, đặt thời điểm gửi mới,
     * {@code resubmitted = true}. Gọi sau khi {@link DishRules} cho phép; thay đổi nội dung do tầng gọi đặt trước.
     */
    public void resubmit(Instant now) {
        this.approvalStatus = DishStatus.PENDING;
        this.reviewNote = null;
        this.reviewedBy = null;
        this.reviewedAt = null;
        this.submittedAt = now;
        this.resubmitted = true;
        this.updatedAt = now;
    }

    /** Admin duyệt (FR-028): đã duyệt, xóa lý do cũ nếu có, ghi người và thời điểm duyệt. */
    public void approve(Long adminId, Instant now) {
        this.approvalStatus = DishStatus.APPROVED;
        this.reviewNote = null;
        this.reviewedBy = adminId;
        this.reviewedAt = now;
        this.updatedAt = now;
    }

    /** Admin từ chối (FR-029): lý do đã chuẩn hóa, người và thời điểm từ chối. */
    public void reject(Long adminId, String reason, Instant now) {
        this.approvalStatus = DishStatus.REJECTED;
        this.reviewNote = reason;
        this.reviewedBy = adminId;
        this.reviewedAt = now;
        this.updatedAt = now;
    }

    /** Admin gỡ (FR-030): trạng thái cuối; {@code resubmitted} và {@code submittedAt} giữ nguyên. */
    public void remove(Long adminId, String reason, Instant now) {
        this.approvalStatus = DishStatus.REMOVED;
        this.reviewNote = reason;
        this.reviewedBy = adminId;
        this.reviewedAt = now;
        this.updatedAt = now;
    }

    /** Xóa mềm (FR-025): giữ bản ghi, đặt thời điểm xóa. */
    public void softDelete(Instant now) {
        this.deletedAt = now;
        this.updatedAt = now;
    }

    /**
     * Đặt {@code updated_at} một cách tường minh để thực thể luôn ở trạng thái "đã đổi" và {@code version} tăng đúng 1
     * khi một thao tác đổi dữ liệu (cùng cách {@code Restaurant#markUpdated}).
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

    public Long getRestaurantId() {
        return restaurantId;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getImageKey() {
        return imageKey;
    }

    public void setImageKey(String imageKey) {
        this.imageKey = imageKey;
    }

    public long getPrice() {
        return price;
    }

    public void setPrice(long price) {
        this.price = price;
    }

    public DishStatus getApprovalStatus() {
        return approvalStatus;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public Long getReviewedBy() {
        return reviewedBy;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public boolean isResubmitted() {
        return resubmitted;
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

    /** Dành cho test và fixture: đặt trạng thái trực tiếp (dữ liệu dựng sẵn), không qua quy tắc nghiệp vụ. */
    public void setApprovalStatus(DishStatus approvalStatus) {
        this.approvalStatus = approvalStatus;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public void setReviewedBy(Long reviewedBy) {
        this.reviewedBy = reviewedBy;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public void setResubmitted(boolean resubmitted) {
        this.resubmitted = resubmitted;
    }
}
