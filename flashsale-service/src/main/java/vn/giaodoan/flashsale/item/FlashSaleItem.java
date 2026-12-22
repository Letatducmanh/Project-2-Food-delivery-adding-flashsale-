package vn.giaodoan.flashsale.item;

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
 * Đăng ký món vào phiên (bảng {@code flash_sale_items}, data-model.md mục 3). Mỗi món một lần mỗi phiên
 * ({@code uq_flash_sale_items_session_dish}). Các cột tên quán, tên món, ảnh, giá gốc là BẢN CHỤP lúc đăng ký lấy từ
 * restaurant-service. Duyệt và từ chối ghi bằng câu {@code UPDATE} có điều kiện (JDBC, research.md D190), không qua thực
 * thể này; {@code sold_quantity} luôn 0 ở tính năng 013.
 */
@Entity
@Table(name = "flash_sale_items")
public class FlashSaleItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "restaurant_id", nullable = false)
    private Long restaurantId;

    @Column(name = "restaurant_name", nullable = false, length = 150)
    private String restaurantName;

    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "dish_id", nullable = false)
    private Long dishId;

    @Column(name = "dish_name", nullable = false, length = 150)
    private String dishName;

    @Column(name = "dish_image_url", length = 500)
    private String dishImageUrl;

    @Column(name = "original_price", nullable = false)
    private Long originalPrice;

    @Column(name = "sale_price", nullable = false)
    private Long salePrice;

    @Column(name = "total_quantity", nullable = false)
    private Integer totalQuantity;

    @Column(name = "max_per_customer", nullable = false)
    private Integer maxPerCustomer;

    @Column(name = "sold_quantity", nullable = false)
    private Integer soldQuantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private ItemStatus status;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    protected FlashSaleItem() {
    }

    /** Đăng ký mới ở {@code PENDING}; mọi giá trị lấy từ máy chủ (restaurant-service, {@code X-User-Id}), không từ yêu cầu. */
    public FlashSaleItem(long sessionId, long restaurantId, String restaurantName, long merchantId, long dishId,
            String dishName, String dishImageUrl, long originalPrice, long salePrice, int totalQuantity,
            int maxPerCustomer, Instant now) {
        this.sessionId = sessionId;
        this.restaurantId = restaurantId;
        this.restaurantName = restaurantName;
        this.merchantId = merchantId;
        this.dishId = dishId;
        this.dishName = dishName;
        this.dishImageUrl = dishImageUrl;
        this.originalPrice = originalPrice;
        this.salePrice = salePrice;
        this.totalQuantity = totalQuantity;
        this.maxPerCustomer = maxPerCustomer;
        this.soldQuantity = 0;
        this.status = ItemStatus.PENDING;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public Long getRestaurantId() {
        return restaurantId;
    }

    public String getRestaurantName() {
        return restaurantName;
    }

    public Long getMerchantId() {
        return merchantId;
    }

    public Long getDishId() {
        return dishId;
    }

    public String getDishName() {
        return dishName;
    }

    public String getDishImageUrl() {
        return dishImageUrl;
    }

    public Long getOriginalPrice() {
        return originalPrice;
    }

    public Long getSalePrice() {
        return salePrice;
    }

    public Integer getTotalQuantity() {
        return totalQuantity;
    }

    public Integer getMaxPerCustomer() {
        return maxPerCustomer;
    }

    public Integer getSoldQuantity() {
        return soldQuantity;
    }

    public ItemStatus getStatus() {
        return status;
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
