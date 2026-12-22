package vn.giaodoan.flashsale.session;

import java.time.Instant;

/**
 * Phiên ở API Admin (contracts/common.md mục 6). KHÔNG có {@code createdBy}. {@code cancelReason} là {@code null} khi chưa
 * hủy; {@code version} chỉ có ở bản Admin.
 */
public record AdminSessionView(
        long id,
        String name,
        Instant startAt,
        Instant endAt,
        SessionStatus status,
        String cancelReason,
        int version,
        Instant createdAt,
        Instant updatedAt) {

    public static AdminSessionView of(FlashSaleSession session) {
        return new AdminSessionView(session.getId(), session.getName(), session.getStartAt(), session.getEndAt(),
                session.getStatus(), session.getCancelReason(), session.getVersion(), session.getCreatedAt(),
                session.getUpdatedAt());
    }
}
