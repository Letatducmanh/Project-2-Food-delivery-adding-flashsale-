package vn.giaodoan.identity.revocation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.giaodoan.identity.config.SecurityProperties;
import vn.giaodoan.identity.web.ApiException;
import vn.giaodoan.identity.web.ErrorCode;

/**
 * Danh sách thu hồi token truy cập ở Redis: khóa {@code auth:blacklist:{jti}} = {@code "1"} (Gateway của 001 chỉ
 * kiểm tra khóa này có tồn tại). TTL = {@code max(exp − now, 0) + blacklistClockSkew}, với {@code exp − now} làm
 * tròn lên giây. Độ lệch khớp độ lệch {@code exp} mà Gateway chấp nhận: token vừa hết hạn dưới ngần ấy giây vẫn qua
 * được Gateway nên khóa phải sống thêm đúng khoảng đó (research.md D6). Luôn ghi, kể cả khi {@code exp ≤ now}.
 */
@Component
public class AccessTokenBlacklist {

    static final String KEY_PREFIX = "auth:blacklist:";
    static final String UNAVAILABLE_MESSAGE = "Hệ thống tạm thời không xử lý được, vui lòng thử lại";

    private static final Logger log = LoggerFactory.getLogger(AccessTokenBlacklist.class);

    private final StringRedisTemplate redis;
    private final SecurityProperties properties;
    private final Clock clock;

    public AccessTokenBlacklist(StringRedisTemplate redis, SecurityProperties properties, Clock clock) {
        this.redis = redis;
        this.properties = properties;
        this.clock = clock;
    }

    /** @param exp thời điểm hết hạn của token truy cập, epoch giây (giá trị của header {@code X-Token-Expires-At}) */
    public long ttlSeconds(long exp) {
        Duration remaining = Duration.between(clock.instant(), Instant.ofEpochSecond(exp));
        // Làm tròn lên giây: getSeconds() làm tròn xuống (kể cả số âm) nên có phần lẻ thì cộng thêm 1
        long remainingSeconds = remaining.getSeconds() + (remaining.getNano() > 0 ? 1 : 0);
        return Math.max(remainingSeconds, 0) + properties.blacklistClockSkew().toSeconds();
    }

    /**
     * Ghi khóa blacklist cho token truy cập. Mọi lỗi Redis (mất kết nối, quá thời hạn, ...) đều là
     * {@link DataAccessException} và thành 503 để người gọi thử lại; không đưa {@code jti} vào log.
     */
    public void blacklist(String jti, long exp) {
        try {
            redis.opsForValue().set(KEY_PREFIX + jti, "1", Duration.ofSeconds(ttlSeconds(exp)));
        } catch (DataAccessException e) {
            log.warn("Không ghi được blacklist token truy cập vào Redis: {}", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.SERVICE_UNAVAILABLE,
                    UNAVAILABLE_MESSAGE);
        }
    }
}
