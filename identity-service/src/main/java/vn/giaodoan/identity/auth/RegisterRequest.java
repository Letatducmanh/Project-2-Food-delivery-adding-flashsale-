package vn.giaodoan.identity.auth;

/**
 * Thân đăng ký (dùng chung cho khách hàng và đối tác). KHÔNG có trường vai trò: vai trò do điểm vào quyết định;
 * trường lạ gửi thừa (kể cả {@code role}, {@code roles}) bị bỏ qua khi đọc JSON. Dữ liệu được kiểm sau khi chuẩn hóa
 * ở {@link RegistrationValidator}, nên không đặt chú thích kiểm tra ở đây.
 */
public record RegisterRequest(String fullName, String email, String phone, String password) {

    /** Che mật khẩu: Spring ghi log DEBUG đối tượng yêu cầu bằng {@code toString()}. */
    @Override
    public String toString() {
        return "RegisterRequest[fullName=" + fullName + ", email=" + email + ", phone=" + phone + ", password=***]";
    }
}
