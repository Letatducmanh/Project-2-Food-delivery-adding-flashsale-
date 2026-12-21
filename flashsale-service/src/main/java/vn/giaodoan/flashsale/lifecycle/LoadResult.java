package vn.giaodoan.flashsale.lifecycle;

import java.util.Set;

/**
 * Kết quả một lượt nạp (research.md D194, D196): {@code loadedItemIds} là mọi đăng ký {@code APPROVED} có đủ hai khóa Redis
 * sau lượt này (kể cả món đã nạp từ trước); {@code skippedItemIds} là đăng ký {@code APPROVED} bị bỏ qua vì không còn đủ điều
 * kiện (đăng ký vẫn {@code APPROVED} trong database). Lúc mở phiên, hai tập này dùng để kiểm không có đăng ký {@code APPROVED}
 * mới lọt vào giữa chừng.
 */
public record LoadResult(Set<Long> loadedItemIds, Set<Long> skippedItemIds) {

    public LoadResult {
        loadedItemIds = Set.copyOf(loadedItemIds);
        skippedItemIds = Set.copyOf(skippedItemIds);
    }
}
