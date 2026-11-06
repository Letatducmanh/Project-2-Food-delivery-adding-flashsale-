-- =====================================================================
-- Khởi tạo PostgreSQL cho toàn hệ thống (chạy MỘT lần khi tạo container)
-- Đặt file này vào thư mục được mount tới /docker-entrypoint-initdb.d
--
-- Database per Service: một container PostgreSQL chứa 6 database riêng,
-- mỗi service nghiệp vụ có tài khoản riêng và chỉ kết nối được database
-- của chính mình. Bảng do Flyway của từng service tạo (V1__init_schema.sql).
--
-- Mật khẩu dưới đây chỉ dùng cho môi trường dev; khi demo/triển khai hãy
-- đổi và truyền qua biến môi trường của Docker Compose.
-- =====================================================================

CREATE ROLE identity_svc     LOGIN PASSWORD 'identity_dev_pwd';
CREATE ROLE restaurant_svc   LOGIN PASSWORD 'restaurant_dev_pwd';
CREATE ROLE order_svc        LOGIN PASSWORD 'order_dev_pwd';
CREATE ROLE payment_svc      LOGIN PASSWORD 'payment_dev_pwd';
CREATE ROLE flashsale_svc    LOGIN PASSWORD 'flashsale_dev_pwd';
CREATE ROLE notification_svc LOGIN PASSWORD 'notification_dev_pwd';

CREATE DATABASE identity_db     OWNER identity_svc     ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE restaurant_db   OWNER restaurant_svc   ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE order_db        OWNER order_svc        ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE payment_db      OWNER payment_svc      ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE flashsale_db    OWNER flashsale_svc    ENCODING 'UTF8' TEMPLATE template0;
CREATE DATABASE notification_db OWNER notification_svc ENCODING 'UTF8' TEMPLATE template0;

-- Không cho tài khoản khác kết nối chéo (giữ đúng ranh giới service)
REVOKE CONNECT ON DATABASE identity_db     FROM PUBLIC;
REVOKE CONNECT ON DATABASE restaurant_db   FROM PUBLIC;
REVOKE CONNECT ON DATABASE order_db        FROM PUBLIC;
REVOKE CONNECT ON DATABASE payment_db      FROM PUBLIC;
REVOKE CONNECT ON DATABASE flashsale_db    FROM PUBLIC;
REVOKE CONNECT ON DATABASE notification_db FROM PUBLIC;

-- Trong PostgreSQL 15+ schema public chỉ thuộc chủ database; đặt lại cho chắc
\connect identity_db
ALTER SCHEMA public OWNER TO identity_svc;
\connect restaurant_db
ALTER SCHEMA public OWNER TO restaurant_svc;
-- Tìm kiếm tiếng Việt không dấu ("bun bo" tìm ra "Bún bò") và tìm gần đúng
CREATE EXTENSION IF NOT EXISTS unaccent;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
\connect order_db
ALTER SCHEMA public OWNER TO order_svc;
\connect payment_db
ALTER SCHEMA public OWNER TO payment_svc;
\connect flashsale_db
ALTER SCHEMA public OWNER TO flashsale_svc;
\connect notification_db
ALTER SCHEMA public OWNER TO notification_svc;
