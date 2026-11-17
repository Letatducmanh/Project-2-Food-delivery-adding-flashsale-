package vn.giaodoan.identity.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.io.Resource;

/**
 * Thuộc tính {@code app.security.*}.
 *
 * @param accessTokenTtl       thời gian sống của token truy cập (mặc định 15 phút)
 * @param refreshTokenTtl      thời gian sống của token làm mới (mặc định 7 ngày)
 * @param blacklistClockSkew   độ lệch đồng hồ Gateway chấp nhận cho {@code exp}; cộng vào TTL blacklist (mặc định 60 giây)
 * @param jwtPrivateKeyLocation vị trí khóa bí mật PKCS#8 dạng PEM; không có giá trị mặc định
 */
@ConfigurationProperties("app.security")
public record SecurityProperties(
        @DefaultValue("15m") Duration accessTokenTtl,
        @DefaultValue("7d") Duration refreshTokenTtl,
        @DefaultValue("60s") Duration blacklistClockSkew,
        Resource jwtPrivateKeyLocation) {
}
