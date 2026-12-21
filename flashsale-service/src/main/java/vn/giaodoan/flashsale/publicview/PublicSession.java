package vn.giaodoan.flashsale.publicview;

import java.time.Instant;
import java.util.List;

import vn.giaodoan.flashsale.session.SessionStatus;

/**
 * Phiên ở đường công khai (contracts/public-api.md). {@code itemsAvailable} là {@code false} chỉ ở phiên {@code ACTIVE} khi
 * không đọc được Redis; khi đó {@code items} là danh sách rỗng (D200).
 */
public record PublicSession(
        long sessionId,
        String name,
        Instant startAt,
        Instant endAt,
        SessionStatus status,
        boolean itemsAvailable,
        List<PublicItem> items) {
}
