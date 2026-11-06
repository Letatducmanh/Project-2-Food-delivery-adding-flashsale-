package vn.giaodoan.gateway.security;

import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

/**
 * Kiểm tra token đã bị thu hồi chưa bằng đúng một lệnh {@code MGET} (contracts/auth-token.md mục 3 và 4):
 * <ul>
 *   <li>{@code auth:blacklist:{jti}} tồn tại → token đã đăng xuất;</li>
 *   <li>{@code auth:user-revoked:{sub}} = {@code T} (epoch giây) và {@code iat} ≤ {@code T} → tài khoản bị khóa
 *       sau (hoặc đúng lúc) khi token được cấp; token cấp sau {@code T} không bị chặn bởi lý do này.</li>
 * </ul>
 * Redis lỗi hoặc không trả lời kịp ({@link #TIMEOUT}) → {@link ResponseStatusException} 503 và log cảnh báo.
 * Log không ghi {@code jti}, {@code sub} hay token.
 */
@Component
public class RevocationChecker {

    static final String BLACKLIST_PREFIX = "auth:blacklist:";
    static final String USER_REVOKED_PREFIX = "auth:user-revoked:";

    /** Cùng cỡ với timeout Redis ở application.yml, để Redis treo cũng ra 503 nhanh. */
    static final Duration TIMEOUT = Duration.ofMillis(500);

    private static final Logger log = LoggerFactory.getLogger(RevocationChecker.class);

    private final ReactiveStringRedisTemplate redis;

    public RevocationChecker(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    /** {@code true} nếu token đã bị thu hồi. */
    public Mono<Boolean> isRevoked(Jwt jwt) {
        List<String> keys = List.of(BLACKLIST_PREFIX + jwt.getId(), USER_REVOKED_PREFIX + jwt.getSubject());
        return redis.opsForValue().multiGet(keys)
                .timeout(TIMEOUT)
                .map(values -> revoked(jwt, values))
                .onErrorMap(RevocationChecker::unavailable);
    }

    private static boolean revoked(Jwt jwt, List<String> values) {
        if (values.get(0) != null) {
            return true;
        }
        String lockedAt = values.get(1);
        if (lockedAt == null) {
            return false;
        }
        try {
            return jwt.getIssuedAt().getEpochSecond() <= Long.parseLong(lockedAt.trim());
        } catch (NumberFormatException e) {
            // Giá trị hỏng: từ chối cho an toàn thay vì bỏ qua việc khóa tài khoản
            log.warn("Giá trị auth:user-revoked không phải epoch giây; coi token là đã bị thu hồi");
            return true;
        }
    }

    private static Throwable unavailable(Throwable cause) {
        log.warn("Không kiểm tra được trạng thái thu hồi token (Redis lỗi hoặc quá hạn): {}",
                cause.getClass().getSimpleName());
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Redis không khả dụng", cause);
    }
}
