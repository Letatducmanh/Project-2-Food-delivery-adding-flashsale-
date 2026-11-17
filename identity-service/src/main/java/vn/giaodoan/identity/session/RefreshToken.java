package vn.giaodoan.identity.session;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Một phiên đăng nhập của một thiết bị (bảng {@code refresh_tokens}). Chỉ lưu bản băm SHA-256 của token, không lưu
 * token gốc. Làm mới không sửa dòng này (không xoay vòng, không gia hạn); đăng xuất đặt {@code revoked_at}.
 */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** FK {@code users(id)} {@code ON DELETE CASCADE}; để dạng số, không {@code @ManyToOne}, tránh nạp thừa. */
    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** SHA-256 hex thường, 64 ký tự, duy nhất ({@code uq_refresh_tokens_hash}). Cột {@code CHAR(64)}. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    /** NULL = còn hiệu lực. */
    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RefreshToken() {
    }

    public static RefreshToken issue(Long userId, String tokenHash, String userAgent, String ipAddress,
            Instant expiresAt, Instant now) {
        RefreshToken token = new RefreshToken();
        token.userId = userId;
        token.tokenHash = tokenHash;
        token.userAgent = userAgent;
        token.ipAddress = ipAddress;
        token.expiresAt = expiresAt;
        token.createdAt = now;
        return token;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
