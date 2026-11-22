package vn.giaodoan.restaurant.document;

/**
 * Loại giấy tờ, khớp {@code ck_restaurant_documents_type} của V1. Ở tính năng 004 chỉ hai loại đầu được dùng;
 * {@code OTHER} có trong ràng buộc nên được khai báo để đọc dữ liệu không lỗi.
 */
public enum DocumentType {
    BUSINESS_LICENSE,
    FOOD_SAFETY_CERTIFICATE,
    OTHER
}
