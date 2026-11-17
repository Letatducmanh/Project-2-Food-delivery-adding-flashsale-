package vn.giaodoan.identity.auth;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.identity.user.RoleCode;
import vn.giaodoan.identity.web.ApiException;
import vn.giaodoan.identity.web.ClientInfo;
import vn.giaodoan.identity.web.ErrorCode;
import vn.giaodoan.identity.web.FieldError;

/** Các đường {@code /auth/**} của identity-service (Gateway thêm tiền tố {@code /api/identity-service}). */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final RegistrationService registrationService;
    private final LoginService loginService;
    private final RefreshService refreshService;
    private final LogoutService logoutService;

    public AuthController(RegistrationService registrationService, LoginService loginService,
            RefreshService refreshService, LogoutService logoutService) {
        this.registrationService = registrationService;
        this.loginService = loginService;
        this.refreshService = refreshService;
        this.logoutService = logoutService;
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

    /**
     * Đăng xuất thiết bị hiện tại. Cần đã đăng nhập: Gateway kiểm tra token rồi gắn {@code X-User-Id},
     * {@code X-Token-Id}, {@code X-Token-Expires-At}. Thiếu hoặc sai định dạng số thì 400 (không xảy ra qua Gateway;
     * bảo vệ khi gọi thẳng). Header đọc dạng chuỗi rồi tự kiểm tra để mọi trường hợp đều ra {@code VALIDATION_ERROR}.
     */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody LogoutRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Token-Id", required = false) String tokenId,
            @RequestHeader(value = "X-Token-Expires-At", required = false) String expiresAt) {
        logoutService.logout(request, requiredNumber("X-User-Id", userId), requiredText("X-Token-Id", tokenId),
                requiredNumber("X-Token-Expires-At", expiresAt));
    }

    private static String requiredText(String header, String value) {
        if (value == null || value.isBlank()) {
            throw invalidHeader(header);
        }
        return value;
    }

    private static long requiredNumber(String header, String value) {
        try {
            return Long.parseLong(requiredText(header, value).trim());
        } catch (NumberFormatException e) {
            throw invalidHeader(header);
        }
    }

    private static ApiException invalidHeader(String header) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError(header, "Header " + header + " thiếu hoặc không hợp lệ")));
    }
}
