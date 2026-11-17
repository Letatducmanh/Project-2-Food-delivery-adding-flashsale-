package vn.giaodoan.identity.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.identity.user.RoleCode;
import vn.giaodoan.identity.web.ClientInfo;

/** Các đường {@code /auth/**} của identity-service (Gateway thêm tiền tố {@code /api/identity-service}). */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final RegistrationService registrationService;
    private final LoginService loginService;
    private final RefreshService refreshService;

    public AuthController(RegistrationService registrationService, LoginService loginService,
            RefreshService refreshService) {
        this.registrationService = registrationService;
        this.loginService = loginService;
        this.refreshService = refreshService;
    }

    /** Đăng ký khách hàng: vai trò luôn là CUSTOMER, mọi trường vai trò gửi thừa bị bỏ qua. */
    @PostMapping("/register/customer")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse registerCustomer(@RequestBody RegisterRequest request) {
        return registrationService.register(request, RoleCode.CUSTOMER);
    }

    /** Đăng ký đối tác nhà hàng (chỉ bước tài khoản): cùng dịch vụ với khách hàng, chỉ khác vai trò MERCHANT. */
    @PostMapping("/register/merchant")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse registerMerchant(@RequestBody RegisterRequest request) {
        return registrationService.register(request, RoleCode.MERCHANT);
    }

    /** Đăng nhập: cấp token truy cập (15 phút) và token làm mới (7 ngày), tạo một phiên cho thiết bị này. */
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return loginService.login(request, ClientInfo.from(httpRequest));
    }

    /** Làm mới: chỉ cấp token truy cập mới, token làm mới giữ nguyên (không xoay vòng). Không đòi Authorization. */
    @PostMapping("/refresh")
    public RefreshResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return refreshService.refresh(request);
    }
}
