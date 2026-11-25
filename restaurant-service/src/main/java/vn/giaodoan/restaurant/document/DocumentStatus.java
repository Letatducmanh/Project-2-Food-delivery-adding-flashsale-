package vn.giaodoan.restaurant.document;

/** Trạng thái giấy tờ, khớp {@code ck_restaurant_documents_status} của V1 (data-model.md mục 4). */
public enum DocumentStatus {
    PENDING,
    APPROVED,
    REJECTED,
    SUPERSEDED
}
