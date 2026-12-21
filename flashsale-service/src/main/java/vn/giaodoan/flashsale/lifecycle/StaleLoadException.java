package vn.giaodoan.flashsale.lifecycle;

/**
 * Giữa lúc nạp và lúc mở có đăng ký {@code APPROVED} mới ngoài tập đã nạp hoặc đã bỏ qua (Admin duyệt đúng lúc; research.md
 * D196). Ném TRONG giao dịch mở để rollback cả câu {@code UPDATE} lẫn dòng outbox; phiên giữ {@code SCHEDULED} và lượt sau
 * nạp món mới rồi mở. Không phải lỗi hệ thống.
 */
public class StaleLoadException extends RuntimeException {

    public StaleLoadException(long sessionId, int unseenItems) {
        super("Phiên " + sessionId + " có " + unseenItems + " đăng ký APPROVED mới chưa được nạp");
    }
}
