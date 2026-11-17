package vn.giaodoan.identity.user;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Tài khoản (bảng {@code users}). Không ánh xạ {@code google_id}, {@code avatar_url}, {@code email_verified_at},
 * {@code locked_reason}, {@code locked_by}: ngoài phạm vi tính năng 002. Ràng buộc nằm ở V1 (không sửa):
 * {@code uq_users_email}, {@code uq_users_phone} (chỉ mục riêng phần), {@code ck_users_email_lc}.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Đã chuẩn hóa chữ thường, duy nhất, tối đa 255. */
    @Column(name = "email", nullable = false, length = 255)
    private String email;

    /** BCrypt cost 10; luôn khác NULL với tài khoản tạo ở 002. */
    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    /** Bắt buộc, tối đa 100. */
    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    /** 10 chữ số liền (đã chuẩn hóa); duy nhất khi khác NULL. Admin seed có NULL. */
    @Column(name = "phone", length = 15)
    private String phone;

    /** Mã đặt ACTIVE tường minh khi tạo: mặc định của cột là UNVERIFIED. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UserStatus status;

    /** Chỉ đọc: UC30 (khóa tài khoản) sau này mới ghi. */
    @Column(name = "locked_at", insertable = false, updatable = false)
    private Instant lockedAt;

    /** Chỉ đọc qua ORM: đăng nhập cập nhật bằng câu UPDATE riêng (không đi qua {@code @Version}). */
    @Column(name = "last_login_at", insertable = false, updatable = false)
    private Instant lastLoginAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Integer version;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    protected User() {
    }

    /** Tạo tài khoản mới: trạng thái luôn {@link UserStatus#ACTIVE} (giai đoạn 1, chưa xác thực email). */
    public static User register(String fullName, String email, String phone, String passwordHash, Role role,
            Instant now) {
        User user = new User();
        user.fullName = fullName;
        user.email = email;
        user.phone = phone;
        user.passwordHash = passwordHash;
        user.status = UserStatus.ACTIVE;
        user.createdAt = now;
        user.updatedAt = now;
        user.roles.add(role);
        return user;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPhone() {
        return phone;
    }

    public UserStatus getStatus() {
        return status;
    }

    public Instant getLockedAt() {
        return lockedAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Set<Role> getRoles() {
        return roles;
    }
}
