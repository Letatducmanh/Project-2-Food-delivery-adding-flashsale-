package vn.giaodoan.payment.gateway;

/**
 * Liên kết thanh toán đã ký. Chứa mã đối tác và chữ ký nên {@link #toString()} không in giá trị: không bao giờ ghi liên
 * này vào log (research.md D146).
 */
public record PaymentUrl(String url) {

    @Override
    public String toString() {
        return "PaymentUrl[***]";
    }
}
