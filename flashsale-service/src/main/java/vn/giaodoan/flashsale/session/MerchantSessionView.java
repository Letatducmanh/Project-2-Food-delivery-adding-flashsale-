package vn.giaodoan.flashsale.session;

import java.time.Instant;

/** Phiên ở API Merchant (contracts/common.md mục 6): KHÔNG có {@code cancelReason}, {@code version}, {@code createdBy}. */
public record MerchantSessionView(
        long id,
        String name,
        Instant startAt,
        Instant endAt,
        SessionStatus status,
        Instant createdAt,
        Instant updatedAt) {

    public static MerchantSessionView of(FlashSaleSession session) {
        return new MerchantSessionView(session.getId(), session.getName(), session.getStartAt(), session.getEndAt(),
                session.getStatus(), session.getCreatedAt(), session.getUpdatedAt());
    }
}
