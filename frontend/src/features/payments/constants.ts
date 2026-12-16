// Hằng số nhịp và giới hạn của giao diện thanh toán (specs/012-giao-dien-thanh-toan/research.md D169, D172, D173).
// Không có hằng số nào nói "10 phút": hạn thanh toán luôn lấy từ server (FR-534, D174).

/** Trang kết quả: hỏi payment-service mỗi 2 giây trong cửa sổ chờ. */
export const RESULT_POLL_MS = 2000

/** Cửa sổ chờ kết quả của trang kết quả (đo bằng đồng hồ đơn điệu, không phải hạn thanh toán). */
export const RESULT_WINDOW_MS = 60_000

/** `PREPARING` khi lấy liên kết: tổng thời gian thử lại tối đa. */
export const PREPARING_TOTAL_MS = 15_000

/** `retryAfterSeconds` của server được kẹp trong [PREPARING_MIN_S, PREPARING_MAX_S]. */
export const PREPARING_MIN_S = 1
export const PREPARING_MAX_S = 5

/** Danh sách đơn và chi tiết đơn chờ thanh toán: làm mới mỗi 5 giây. */
export const LIST_POLL_MS = 5000

/** Hết 15 giây vẫn chưa có liên kết thanh toán (`PREPARING`): câu chung của bảng khởi động và nút "Thanh toán". */
export const PAYMENT_LINK_TIMED_OUT_MESSAGE = "Đơn đã được tạo nhưng chưa lấy được liên kết thanh toán. Bấm Thử lại sau vài giây."
