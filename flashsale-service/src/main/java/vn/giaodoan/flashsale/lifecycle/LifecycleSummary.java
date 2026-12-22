package vn.giaodoan.flashsale.lifecycle;

import java.util.List;

/**
 * Số liệu của một lượt {@code LifecycleService.runOnce} (FR-306; research.md D191).
 *
 * @param loaded           số phiên được nạp trước có ghi thêm khóa Redis mới (nạp lặp không có gì mới thì không tính)
 * @param opened           số phiên chuyển {@code SCHEDULED → ACTIVE}
 * @param closed           số phiên chuyển {@code ACTIVE → ENDED}
 * @param lapsed           số phiên chưa từng mở mà qua giờ kết thúc, chuyển thẳng {@code SCHEDULED → ENDED} (đóng bù)
 * @param cleaned          số phiên đã hủy được dọn khóa Redis mồ côi (có khóa bị xóa)
 * @param stale            số lần mở bị rollback vì có đăng ký {@code APPROVED} mới lọt vào giữa nạp và mở
 * @param failedSessionIds mã các phiên lỗi (Redis, restaurant-service hoặc database); lỗi một phiên không dừng lượt
 */
public record LifecycleSummary(int loaded, int opened, int closed, int lapsed, int cleaned, int stale,
        List<Long> failedSessionIds) {

    public LifecycleSummary {
        failedSessionIds = List.copyOf(failedSessionIds);
    }

    /** {@code true} nếu lượt có làm hoặc gặp việc gì (để ghi INFO; lượt không có việc chỉ ghi DEBUG). */
    public boolean hadWork() {
        return loaded + opened + closed + lapsed + cleaned + stale > 0 || !failedSessionIds.isEmpty();
    }
}
