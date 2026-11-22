package vn.giaodoan.restaurant.document;

/**
 * Một giấy tờ trong {@code RestaurantView} (contracts/restaurant-api.md mục 0). Đường dẫn lưu trên đĩa không có ở đây
 * và không bao giờ xuất hiện. Thời gian là chuỗi ISO-8601 UTC.
 */
public record DocumentView(
        Long id,
        DocumentType docType,
        String fileName,
        String contentType,
        Integer fileSizeBytes,
        DocumentStatus status,
        String reviewNote,
        Long reviewedBy,
        String reviewedAt,
        String uploadedAt) {

    public static DocumentView from(RestaurantDocument document) {
        return new DocumentView(document.getId(), document.getDocType(), document.getOriginalName(),
                document.getContentType(), document.getFileSizeBytes(), document.getStatus(),
                document.getReviewNote(), document.getReviewedBy(),
                document.getReviewedAt() == null ? null : document.getReviewedAt().toString(),
                document.getUploadedAt().toString());
    }
}
