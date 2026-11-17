package vn.giaodoan.identity.auth;

import java.time.Clock;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.identity.revocation.AccessTokenBlacklist;
import vn.giaodoan.identity.session.RefreshToken;
import vn.giaodoan.identity.session.RefreshTokenGenerator;
import vn.giaodoan.identity.session.RefreshTokenRepository;
import vn.giaodoan.identity.web.ApiException;
import vn.giaodoan.identity.web.ErrorCode;

/**
 * Đăng xuất thiết bị hiện tại (UC08, research.md D6). Ba bước, đúng thứ tự:
 * <ol>
 *   <li>Kiểm tra: refresh token phải tồn tại và thuộc {@code X-User-Id}; ngược lại 400 với cùng một lỗi (không phân
 *       biệt "của người khác" và "không tồn tại"), chưa ghi gì. Token đúng chủ nhưng đã thu hồi hoặc đã hết hạn vẫn
 *       được chấp nhận để thử lại an toàn.</li>
 *   <li>Giao dịch DB riêng: đặt {@code revoked_at} nếu đang NULL, rồi commit.</li>
 *   <li>Sau commit mới ghi blacklist ở Redis. Redis lỗi thì 503 nhưng phiên đã bị thu hồi; gọi lại sẽ ghi tiếp.</li>
 * </ol>
 * Lớp này không {@code @Transactional}: bước Redis không bao giờ nằm trong giao dịch DB.
 */
@Service
public class LogoutService {

    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenGenerator refreshTokenGenerator;
    private final AccessTokenBlacklist blacklist;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public LogoutService(RefreshTokenRepository refreshTokenRepository, RefreshTokenGenerator refreshTokenGenerator,
            AccessTokenBlacklist blacklist, PlatformTransactionManager transactionManager, Clock clock) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.refreshTokenGenerator = refreshTokenGenerator;
        this.blacklist = blacklist;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * @param userId  {@code X-User-Id}
     * @param tokenId {@code X-Token-Id}: {@code jti} của token truy cập đang dùng
     * @param exp     {@code X-Token-Expires-At}: {@code exp} của token truy cập, epoch giây
     */
    public void logout(LogoutRequest request, long userId, String tokenId, long exp) {
        RefreshToken session = refreshTokenRepository
                .findByTokenHash(refreshTokenGenerator.hash(request.refreshToken()))
                .filter(token -> token.getUserId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_REFRESH_TOKEN,
                        RefreshService.INVALID_REFRESH_TOKEN_MESSAGE));

        transaction.executeWithoutResult(status -> refreshTokenRepository.revokeIfActive(session.getId(),
                clock.instant()));

        blacklist.blacklist(tokenId, exp);
    }
}
