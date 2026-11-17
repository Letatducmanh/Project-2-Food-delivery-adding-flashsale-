package vn.giaodoan.identity.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.identity.config.SecurityProperties;
import vn.giaodoan.identity.session.RefreshToken;
import vn.giaodoan.identity.session.RefreshTokenGenerator;
import vn.giaodoan.identity.session.RefreshTokenRepository;
import vn.giaodoan.identity.user.Role;
import vn.giaodoan.identity.user.User;
import vn.giaodoan.identity.user.UserRepository;
import vn.giaodoan.identity.user.UserStatus;
import vn.giaodoan.identity.web.ApiException;
import vn.giaodoan.identity.web.ClientInfo;
import vn.giaodoan.identity.web.ErrorCode;

/**
 * Đăng nhập (UC08). Không lộ email có tồn tại hay không (FR-012): mọi nhánh đều thực hiện đúng một lần so sánh
 * BCrypt cùng cost (email không tồn tại và mật khẩu quá dài so với bản băm giả dựng lúc khởi động) và trả cùng một
 * lỗi. Thứ tự: tìm user, so mật khẩu, mới kiểm tra {@code LOCKED}: sai mật khẩu của tài khoản khóa không lộ trạng
 * thái khóa. Không log mật khẩu hay token.
 */
@Service
public class LoginService {

    /** Đăng ký không thể tạo mật khẩu dài hơn 64; chuỗi dài hơn chắc chắn sai nên không so với bản băm thật. */
    static final int MAX_PASSWORD_LENGTH = 64;

    static final String INVALID_CREDENTIALS_MESSAGE = "Email hoặc mật khẩu không đúng";
    static final String ACCOUNT_LOCKED_MESSAGE = "Tài khoản đã bị khóa";

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService accessTokenService;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final SecurityProperties properties;
    private final Clock clock;

    /** Bản băm giả cùng cost, băm một lần lúc khởi động. */
    private final String dummyHash;

    public LoginService(UserRepository userRepository, RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder, AccessTokenService accessTokenService,
            RefreshTokenGenerator refreshTokenGenerator, SecurityProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.accessTokenService = accessTokenService;
        this.refreshTokenGenerator = refreshTokenGenerator;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("mat-khau-gia-de-can-bang-thoi-gian");
    }

    @Transactional
    public LoginResponse login(LoginRequest request, ClientInfo client) {
        String email = InputNormalizer.email(request.email());
        String password = request.password();

        User user = userRepository.findByEmail(email).orElse(null);
        boolean tooLong = password.length() > MAX_PASSWORD_LENGTH;
        boolean comparable = user != null && !tooLong && user.getPasswordHash() != null;

        // Đúng một lần matches ở mọi nhánh; nhánh không so được với bản băm thật thì so với bản băm giả
        boolean matches = passwordEncoder.matches(password, comparable ? user.getPasswordHash() : dummyHash);
        if (!comparable || !matches) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_CREDENTIALS,
                    INVALID_CREDENTIALS_MESSAGE);
        }
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new ApiException(HttpStatus.FORBIDDEN, ErrorCode.ACCOUNT_LOCKED, ACCOUNT_LOCKED_MESSAGE);
        }

        Instant now = clock.instant();
        List<String> roles = user.getRoles().stream().map(Role::getCode).map(Enum::name).sorted().toList();
        IssuedAccessToken accessToken = accessTokenService.issue(user.getId(), roles);

        String refreshToken = refreshTokenGenerator.generate();
        refreshTokenRepository.save(RefreshToken.issue(user.getId(), refreshTokenGenerator.hash(refreshToken),
                client.userAgent(), client.ipAddress(), now.plus(properties.refreshTokenTtl()), now));
        userRepository.updateLastLoginAt(user.getId(), now);

        return new LoginResponse(accessToken.token(), "Bearer", accessToken.expiresInSeconds(), refreshToken,
                properties.refreshTokenTtl().toSeconds(),
                new LoginResponse.UserSummary(user.getId(), user.getEmail(), user.getFullName(), roles));
    }
}
