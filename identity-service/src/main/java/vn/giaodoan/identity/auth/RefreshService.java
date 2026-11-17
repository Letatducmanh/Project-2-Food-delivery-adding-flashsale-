package vn.giaodoan.identity.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.identity.session.RefreshToken;
import vn.giaodoan.identity.session.RefreshTokenGenerator;
import vn.giaodoan.identity.session.RefreshTokenRepository;
import vn.giaodoan.identity.user.Role;
import vn.giaodoan.identity.user.User;
import vn.giaodoan.identity.user.UserRepository;
import vn.giaodoan.identity.user.UserStatus;
import vn.giaodoan.identity.web.ApiException;
import vn.giaodoan.identity.web.ErrorCode;

/**
 * Làm mới token truy cập (UC08). Chỉ đọc: không xoay vòng, không gia hạn, không ghi gì vào DB (FR-019). Giao dịch
 * {@code readOnly} để mọi lần ghi ngoài ý muốn bị chặn ở tầng JDBC. Hết hạn, đã thu hồi và không tồn tại cho cùng
 * một lỗi và cùng một thông điệp, không nói lý do.
 */
@Service
public class RefreshService {

    static final String INVALID_REFRESH_TOKEN_MESSAGE = "Phiên đăng nhập không hợp lệ hoặc đã hết hạn, vui lòng đăng nhập lại";

    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final UserRepository userRepository;
    private final AccessTokenService accessTokenService;
    private final Clock clock;

    public RefreshService(RefreshTokenRepository refreshTokenRepository, RefreshTokenGenerator refreshTokenGenerator,
            UserRepository userRepository, AccessTokenService accessTokenService, Clock clock) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenGenerator = refreshTokenGenerator;
        this.userRepository = userRepository;
        this.accessTokenService = accessTokenService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RefreshResponse refresh(RefreshRequest request) {
        Instant now = clock.instant();
        RefreshToken session = refreshTokenRepository
                .findByTokenHash(refreshTokenGenerator.hash(request.refreshToken()))
                .filter(token -> token.getRevokedAt() == null && token.getExpiresAt().isAfter(now))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_REFRESH_TOKEN,
                        INVALID_REFRESH_TOKEN_MESSAGE));

        // user_id có khóa ngoại ON DELETE CASCADE nên user luôn tồn tại khi dòng phiên còn
        User user = userRepository.findById(session.getUserId()).orElseThrow(() -> new ApiException(
                HttpStatus.UNAUTHORIZED, ErrorCode.INVALID_REFRESH_TOKEN, INVALID_REFRESH_TOKEN_MESSAGE));
        if (user.getStatus() == UserStatus.LOCKED) {
            throw new ApiException(HttpStatus.FORBIDDEN, ErrorCode.ACCOUNT_LOCKED, LoginService.ACCOUNT_LOCKED_MESSAGE);
        }

        // Vai trò hiện tại của user ở thời điểm làm mới, không phải lúc đăng nhập
        List<String> roles = user.getRoles().stream().map(Role::getCode).map(Enum::name).sorted().toList();
        IssuedAccessToken accessToken = accessTokenService.issue(user.getId(), roles);
        return new RefreshResponse(accessToken.token(), "Bearer", accessToken.expiresInSeconds());
    }
}
