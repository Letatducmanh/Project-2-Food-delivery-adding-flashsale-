package vn.giaodoan.identity.revocation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import vn.giaodoan.identity.config.SecurityProperties;

/**
 * TTL của khóa blacklist = {@code max(exp − now, 0) + blacklistClockSkew}, với {@code exp − now} làm tròn lên giây
 * (research.md D6). {@code exp} là số nguyên giây như header {@code X-Token-Expires-At}; {@code now} có thể có phần
 * lẻ. Độ lệch lấy từ cấu hình, không viết cứng.
 */
class AccessTokenBlacklistTtlTest {

    private static final Instant T = Instant.parse("2026-11-17T03:00:00Z");

    private static AccessTokenBlacklist blacklist(Instant now, Duration skew) {
        SecurityProperties properties = new SecurityProperties(Duration.ofMinutes(15), Duration.ofDays(7), skew, null);
        return new AccessTokenBlacklist(mock(StringRedisTemplate.class), properties, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static long exp(long offsetSeconds) {
        return T.getEpochSecond() + offsetSeconds;
    }

    @Test
    void liveTokenKeepsRemainingLifetimePlusSkew() {
        assertThat(blacklist(T, Duration.ofSeconds(60)).ttlSeconds(exp(900))).isEqualTo(960);
        assertThat(blacklist(T, Duration.ofSeconds(60)).ttlSeconds(exp(1))).isEqualTo(61);
    }

    @Test
    void expiredOrJustExpiredTokenGetsOnlyTheSkew() {
        AccessTokenBlacklist blacklist = blacklist(T, Duration.ofSeconds(60));

        assertThat(blacklist.ttlSeconds(exp(0))).isEqualTo(60);
        assertThat(blacklist.ttlSeconds(exp(-1))).isEqualTo(60);
        assertThat(blacklist.ttlSeconds(exp(-30))).isEqualTo(60);
        assertThat(blacklist.ttlSeconds(exp(-59))).isEqualTo(60);
        assertThat(blacklist.ttlSeconds(exp(-3600))).isEqualTo(60);
    }

    @Test
    void fractionalSecondsOfNowRoundTheRemainingLifetimeUp() {
        Instant now = T.plusMillis(400);

        // exp − now = 0,6 s → làm tròn lên 1 → 1 + 60
        assertThat(blacklist(now, Duration.ofSeconds(60)).ttlSeconds(exp(1))).isEqualTo(61);
        // exp − now = 900 − 0,4 = 899,6 s → 900 → 960
        assertThat(blacklist(now, Duration.ofSeconds(60)).ttlSeconds(exp(900))).isEqualTo(960);
        // exp = T đã qua 0,4 s: exp − now = −0,4 s → max(…, 0) = 0 → chỉ còn độ lệch
        assertThat(blacklist(now, Duration.ofSeconds(60)).ttlSeconds(exp(0))).isEqualTo(60);
    }

    @Test
    void skewComesFromConfigurationNotFromAConstant() {
        AccessTokenBlacklist blacklist = blacklist(T, Duration.ofSeconds(90));

        assertThat(blacklist.ttlSeconds(exp(900))).isEqualTo(990);
        assertThat(blacklist.ttlSeconds(exp(1))).isEqualTo(91);
        assertThat(blacklist.ttlSeconds(exp(0))).isEqualTo(90);
        assertThat(blacklist.ttlSeconds(exp(-30))).isEqualTo(90);
        assertThat(blacklist.ttlSeconds(exp(-3600))).isEqualTo(90);
        assertThat(blacklist(T.plusMillis(400), Duration.ofSeconds(90)).ttlSeconds(exp(1))).isEqualTo(91);
    }
}
