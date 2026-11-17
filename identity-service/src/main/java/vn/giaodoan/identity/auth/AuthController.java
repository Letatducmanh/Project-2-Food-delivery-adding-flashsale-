package vn.giaodoan.identity.auth;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.identity.user.RoleCode;

/** Các đường {@code /auth/**} của identity-service (Gateway thêm tiền tố {@code /api/identity-service}). */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final RegistrationService registrationService;

    public AuthController(RegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    /** Đăng ký khách hàng: vai trò luôn là CUSTOMER, mọi trường vai trò gửi thừa bị bỏ qua. */
    @PostMapping("/register/customer")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse registerCustomer(@RequestBody RegisterRequest request) {
        return registrationService.register(request, RoleCode.CUSTOMER);
    }
}
