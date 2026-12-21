package vn.giaodoan.flashsale.lifecycle;

/**
 * Điểm chèn CHỈ DÙNG CHO TEST (research.md D190, tasks.md T061, T074): {@code openSession} gọi {@link #afterLoad} SAU
 * {@code SessionLoader.load} và TRƯỚC khi mở giao dịch mở phiên, để test dựng được ca "có thay đổi giữa nạp và mở" một cách
 * xác định. Bean mặc định ({@link NoOpLifecycleHook}) không làm gì; chỉ test thay bằng bean {@code @Primary} trong
 * {@code @TestConfiguration}. Không có logic nghiệp vụ ở đây và không nuốt ngoại lệ.
 */
public interface LifecycleHook {

    default void afterLoad(long sessionId) {
    }
}
