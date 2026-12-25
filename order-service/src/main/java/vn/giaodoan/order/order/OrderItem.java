package vn.giaodoan.order.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Dòng món của đơn, bảng {@code order_items} (data-model.md mục 1.2): bản chụp tên, ảnh, đơn giá lúc đặt.
 * {@code original_price} chỉ đơn Flash Sale có (tính năng 015); đơn thường để {@code NULL}.
 */
@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private long orderId;

    @Column(name = "dish_id", nullable = false)
    private long dishId;

    @Column(name = "dish_name", nullable = false, length = 150)
    private String dishName;

    @Column(name = "dish_image_url", length = 500)
    private String dishImageUrl;

    @Column(name = "unit_price", nullable = false)
    private long unitPrice;

    @Column(name = "original_price")
    private Long originalPrice;

    @Column(name = "quantity", nullable = false)
    private short quantity;

    @Column(name = "note", length = 200)
    private String note;

    @Column(name = "line_total", nullable = false)
    private long lineTotal;

    protected OrderItem() {
    }

    public static OrderItem of(long orderId, long dishId, String dishName, String dishImageUrl, long unitPrice,
            int quantity, String note, long lineTotal) {
        OrderItem item = new OrderItem();
        item.orderId = orderId;
        item.dishId = dishId;
        item.dishName = dishName;
        item.dishImageUrl = dishImageUrl;
        item.unitPrice = unitPrice;
        item.quantity = (short) quantity;
        item.note = note;
        item.lineTotal = lineTotal;
        return item;
    }

    /** Dòng món duy nhất của đơn Flash Sale: đơn giá là giá sale, giữ lại giá gốc (tính năng 015, research.md D228). */
    public static OrderItem flashSale(long orderId, long dishId, String dishName, String dishImageUrl, long unitPrice,
            long originalPrice, int quantity, long lineTotal) {
        OrderItem item = of(orderId, dishId, dishName, dishImageUrl, unitPrice, quantity, null, lineTotal);
        item.originalPrice = originalPrice;
        return item;
    }

    public Long getId() {
        return id;
    }

    public long getOrderId() {
        return orderId;
    }

    public long getDishId() {
        return dishId;
    }

    public String getDishName() {
        return dishName;
    }

    public String getDishImageUrl() {
        return dishImageUrl;
    }

    public long getUnitPrice() {
        return unitPrice;
    }

    public Long getOriginalPrice() {
        return originalPrice;
    }

    public int getQuantity() {
        return quantity;
    }

    public String getNote() {
        return note;
    }

    public long getLineTotal() {
        return lineTotal;
    }
}
