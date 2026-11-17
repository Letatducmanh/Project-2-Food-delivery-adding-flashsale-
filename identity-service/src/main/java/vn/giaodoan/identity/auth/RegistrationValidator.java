package vn.giaodoan.identity.auth;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;
import vn.giaodoan.identity.web.FieldError;

/**
 * Kiểm tra dữ liệu đăng ký (FR-007) trên dữ liệu ĐÃ chuẩn hóa. Không dùng chú thích Bean Validation vì phải kiểm
 * sau khi chuẩn hóa (bỏ khoảng trắng và dấu chấm của số điện thoại, đổi chữ thường email).
 */
@Component
public class RegistrationValidator {

    static final int MAX_FULL_NAME = 100;
    static final int MAX_EMAIL = 255;

    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s.]+(\\.[^@\\s.]+)+");
    private static final Pattern PHONE = Pattern.compile("0\\d{9}");

    public List<FieldError> validate(String fullName, String email, String phone, String password) {
        List<FieldError> errors = new ArrayList<>();
        if (fullName == null || fullName.isBlank()) {
            errors.add(new FieldError("fullName", "Họ tên không được để trống"));
        } else if (fullName.length() > MAX_FULL_NAME) {
            errors.add(new FieldError("fullName", "Họ tên tối đa " + MAX_FULL_NAME + " ký tự"));
        }
        if (email == null || email.isEmpty()) {
            errors.add(new FieldError("email", "Email không được để trống"));
        } else if (email.length() > MAX_EMAIL) {
            errors.add(new FieldError("email", "Email tối đa " + MAX_EMAIL + " ký tự"));
        } else if (!EMAIL.matcher(email).matches()) {
            errors.add(new FieldError("email", "Email không đúng định dạng"));
        }
        if (phone == null || !PHONE.matcher(phone).matches()) {
            errors.add(new FieldError("phone", "Số điện thoại gồm 10 chữ số, bắt đầu bằng 0"));
        }
        if (!PasswordRules.isValid(password)) {
            errors.add(new FieldError("password", PasswordRules.MESSAGE));
        }
        return errors;
    }
}
