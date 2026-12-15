package vn.giaodoan.payment.web;

import java.util.List;

/**
 * Trang kết quả, cùng định dạng với {@code PageResponse} của restaurant-service (contracts/restaurant-api.md mục 0):
 * {@code page} tính từ 0, {@code size} mặc định 20 tối đa 100.
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;
}
