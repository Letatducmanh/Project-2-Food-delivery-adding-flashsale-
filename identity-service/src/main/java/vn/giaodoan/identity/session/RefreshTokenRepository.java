package vn.giaodoan.identity.session;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Thu hồi phiên bằng UPDATE có điều kiện {@code revoked_at IS NULL}: đăng xuất lặp lại không ghi đè thời điểm thu
     * hồi đầu tiên. Gọi trong một giao dịch của người gọi.
     *
     * @return số dòng đã đổi (0 nếu phiên đã bị thu hồi từ trước)
     */
    @Modifying
    @Query("UPDATE RefreshToken t SET t.revokedAt = :at WHERE t.id = :id AND t.revokedAt IS NULL")
    int revokeIfActive(@Param("id") Long id, @Param("at") Instant at);
}
