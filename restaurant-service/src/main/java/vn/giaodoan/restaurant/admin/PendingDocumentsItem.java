package vn.giaodoan.restaurant.admin;

import java.util.List;

import vn.giaodoan.restaurant.document.DocumentView;

/**
 * Một quán {@code APPROVED} có giấy mới chờ xem (contracts/restaurant-api.md mục 10). {@code oldestPendingAt} là
 * {@code min(uploaded_at)} của các giấy {@code PENDING} (ISO-8601 UTC); {@code pendingDocuments} chỉ gồm giấy
 * {@code PENDING}, dùng lại {@link DocumentView} nên không lộ đường dẫn tệp trong kho.
 */
public record PendingDocumentsItem(Long id, String name, Long ownerId, String oldestPendingAt,
        List<DocumentView> pendingDocuments) {
}
