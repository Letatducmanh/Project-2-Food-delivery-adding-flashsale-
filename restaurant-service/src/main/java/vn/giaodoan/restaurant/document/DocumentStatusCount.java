package vn.giaodoan.restaurant.document;

/** Một dòng kết quả của truy vấn đếm giấy gộp theo (nhà hàng, trạng thái). */
public record DocumentStatusCount(Long restaurantId, DocumentStatus status, long count) {
}
