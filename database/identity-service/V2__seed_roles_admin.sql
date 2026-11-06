-- =====================================================================
-- identity_db  ·  V2__seed_roles_admin.sql
-- Nạp 3 vai trò và tài khoản Admin tạo sẵn (Admin không tự đăng ký).
-- Mật khẩu mặc định: Admin@123 (BCrypt cost 10) – đổi ngay sau lần đăng nhập đầu (UC10.2).
-- =====================================================================
INSERT INTO roles (id, code, name) VALUES
    (1, 'CUSTOMER', 'Khách hàng'),
    (2, 'MERCHANT', 'Chủ nhà hàng'),
    (3, 'ADMIN',    'Quản trị viên');

INSERT INTO users (email, password_hash, full_name, status, email_verified_at)
VALUES ('admin@giaodoan.local',
        '$2a$10$gjPGuJ8ZSFpazuBEF2YNGu0HNuKj1GTWi3WyVfYE.xuKpnCIoBGvu',
        'Quản trị viên hệ thống', 'ACTIVE', now());

INSERT INTO user_roles (user_id, role_id)
SELECT id, 3 FROM users WHERE email = 'admin@giaodoan.local';
