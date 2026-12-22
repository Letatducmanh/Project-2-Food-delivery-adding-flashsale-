package vn.giaodoan.flashsale.web;

import java.util.List;

import org.springframework.data.domain.Page;

/** Trang kết quả (contracts/common.md mục 4): {@code page} tính từ 0, kích thước theo {@code app.flashsale.paging.*}. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> of(Page<?> page, List<T> content) {
        return new PageResponse<>(content, page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages());
    }
}
