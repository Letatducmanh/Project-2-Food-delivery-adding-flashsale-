package vn.giaodoan.identity.user;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmail(String email);

    boolean existsByPhone(String phone);

    Optional<User> findByEmail(String email);

    /**
     * Cập nhật {@code last_login_at} bằng câu UPDATE riêng, không đi qua {@code @Version}: hai lần đăng nhập đồng
     * thời của cùng một người không gây lỗi khóa lạc quan.
     */
    @Modifying
    @Query("UPDATE User u SET u.lastLoginAt = :at WHERE u.id = :id")
    int updateLastLoginAt(@Param("id") Long id, @Param("at") Instant at);
}
