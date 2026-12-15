# Mã SQL tạo các database – Đồ án 2

> **Cập nhật:** 2026-10-28; **2026-12-15** (chỉ thêm chú thích về `V2`, `V3` của payment-service ở mục 5.7, theo tiền lệ 005). File này chép **nguyên văn** các file SQL trong thư mục `database/` (bản mới nhất, đã chạy đạt trên PostgreSQL 16.15). Claude / Claude Code đọc để biết chính xác schema đang có, không cần hỏi lại sinh viên.
> - **Nguồn chuẩn** của cấu trúc bảng là các file `.sql` trên máy sinh viên và trong repo mã nguồn. File này là bản sao để mọi phiên làm việc đều đọc được. Nếu hai nơi lệch nhau, theo file `.sql` trong repo và báo sinh viên cập nhật file này.
> - Giải thích thiết kế, quan hệ, từ điển dữ liệu: `docs/thiet-ke-csdl.md`. Tiến độ và quyết định: `docs/tien-do-thiet-ke-csdl.md`.
> - Các `COMMENT ON ...` trong SQL (tiếng Việt) chính là mô tả cột; từ điển dữ liệu ở `thiet-ke-csdl.md` sinh ra từ đó.

## 1. Cách dùng

Trong repo mã nguồn:

- `database/postgres-init/00-create-databases.sql` mount vào `/docker-entrypoint-initdb.d` của container PostgreSQL 16 (chạy một lần khi tạo volume mới).
- `database/<service>/V1__init_schema.sql` và `V2__seed_*.sql` chép vào `<service>/src/main/resources/db/migration/` của từng service; Flyway chạy khi service khởi động; `spring.jpa.hibernate.ddl-auto=validate`.
- **Không sửa** `V1`/`V2` đã chạy trên database có dữ liệu thật; thay đổi schema bằng file mới `V3__...`. (Riêng `flashsale-service/V1` đã sửa ngày 2026-10-28 vì chưa service nào chạy Flyway.)

Chạy thử toàn bộ trên máy dev (container `pg-csdl`, cổng `15432`):

```powershell
docker run -d --name pg-csdl -e POSTGRES_PASSWORD=postgres -p 127.0.0.1:15432:5432 -v "${PWD}\database:/database" postgres:16
docker exec pg-csdl bash /database/test/chay-thu.sh
```

## 2. Tóm tắt schema

| Database | Service | Bảng nghiệp vụ | Bảng kỹ thuật | FK |
| --- | --- | --- | --- | --- |
| identity_db | identity-service | roles, users, user_roles, verification_tokens, refresh_tokens, addresses | outbox_events | 6 |
| restaurant_db | restaurant-service | cuisine_types, restaurants, restaurant_cuisines, restaurant_documents, menu_categories, dishes, dish_documents, completed_orders, completed_order_items, reviews, review_items | outbox_events, processed_events | 14 |
| order_db | order-service | vouchers, orders, order_items, order_status_history | outbox_events, processed_events | 3 |
| payment_db | payment-service | payments, payment_transactions, vnpay_ipn_logs, refunds | outbox_events, processed_events | 2 |
| flashsale_db | flashsale-service | flash_sale_sessions, flash_sale_items, flash_sale_reservations, flash_sale_reconciliations | outbox_events, processed_events | 3 |
| notification_db | notification-service | user_contacts, notifications, email_logs | processed_events | 0 |

Mật khẩu dev của 6 role theo mẫu `<service>_dev_pwd` (ví dụ `identity_dev_pwd`). Đổi trước khi demo.

## 3. Các thay đổi 2026-10-28 trong `flashsale_db` (so với bản 2026-10-20)

- `flash_sale_items.max_per_customer` (mặc định 1, 1–99, không vượt `total_quantity`): hạn mức số suất mỗi khách mua trong một lượt giữ.
- `flash_sale_reservations.quantity` (mặc định 1, 1–99): số suất của lượt giữ. Vẫn tối đa một lượt giữ chưa hoàn kho cho mỗi cặp (món, khách).
- `flash_sale_items.status` thêm `REMOVED` (Admin gỡ món khỏi phiên, UC35.3); ràng buộc `ck_flash_sale_items_reject` đổi tên thành `ck_flash_sale_items_reason`, áp cho `REJECTED` và `REMOVED`.
- `flash_sale_reconciliations.db_active_count` giữ tên nhưng là **tổng `quantity`** của các lượt giữ chưa hoàn kho.
- Việc so `quantity` với `max_per_customer` do Lua script và service kiểm tra (CHECK không so sánh được giữa hai bảng).

## 4. Kiểm thử

`database/test/kiem-thu-rang-buoc.sql` nạp dữ liệu mẫu nhất quán giữa 6 database rồi thử các trường hợp sai; mỗi ràng buộc chặn đúng in một dòng `OK:`. Kết quả ngày 2026-10-28 trên PostgreSQL 16.15 (chạy `chay-thu.sh` đầy đủ): **39 dòng `OK:`, 0 dòng `SAI:`** (29 phép thử ban đầu và 10 phép thử mới cho hạn mức, số lượng, gỡ món).

## 5. Mã nguồn

### 5.1 `database/postgres-init/00-create-databases.sql`

Khởi tạo PostgreSQL: tạo 6 tài khoản, 6 database, chặn kết nối chéo, extension `unaccent`, `pg_trgm`. Chạy **một lần** khi tạo container (mount vào `/docker-entrypoint-initdb.d`).

```sql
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
```

### 5.2 `database/identity-service/V1__init_schema.sql`

`identity_db`: roles, users, user_roles, verification_tokens, refresh_tokens, addresses, outbox_events (6 khóa ngoại).

```sql
-- =====================================================================
-- identity_db  ·  identity-service  ·  V1__init_schema.sql
-- Tài khoản, vai trò, token xác thực email/đặt lại mật khẩu, refresh token,
-- địa chỉ giao hàng, outbox sự kiện user-events.
-- Quy ước chung: tiền tính bằng BIGINT (đồng); thời gian TIMESTAMPTZ;
-- trạng thái là VARCHAR + CHECK (JPA @Enumerated(EnumType.STRING)).
-- =====================================================================

-- ---------------------------------------------------------------------
-- roles: vai trò (dữ liệu nạp sẵn ở V2)
-- ---------------------------------------------------------------------
CREATE TABLE roles (
    id    SMALLINT    PRIMARY KEY,
    code  VARCHAR(20) NOT NULL,
    name  VARCHAR(50) NOT NULL,
    CONSTRAINT uq_roles_code UNIQUE (code),
    CONSTRAINT ck_roles_code CHECK (code IN ('CUSTOMER', 'MERCHANT', 'ADMIN'))
);
COMMENT ON TABLE  roles      IS 'Vai trò người dùng, nạp sẵn 3 dòng: CUSTOMER, MERCHANT, ADMIN';
COMMENT ON COLUMN roles.id   IS 'Mã vai trò';
COMMENT ON COLUMN roles.code IS 'Mã vai trò; Gateway đưa vào header X-User-Roles';
COMMENT ON COLUMN roles.name IS 'Tên hiển thị (Khách hàng, Chủ nhà hàng, Quản trị viên)';

-- ---------------------------------------------------------------------
-- users: tài khoản (Customer, Merchant, Admin)
-- ---------------------------------------------------------------------
CREATE TABLE users (
    id                BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    email             VARCHAR(255) NOT NULL,
    password_hash     VARCHAR(100),
    google_id         VARCHAR(64),
    full_name         VARCHAR(100) NOT NULL,
    phone             VARCHAR(15),
    avatar_url        VARCHAR(500),
    status            VARCHAR(20)  NOT NULL DEFAULT 'UNVERIFIED',
    email_verified_at TIMESTAMPTZ,
    locked_reason     VARCHAR(255),
    locked_at         TIMESTAMPTZ,
    locked_by         BIGINT,
    last_login_at     TIMESTAMPTZ,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version           INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT uq_users_email      UNIQUE (email),
    CONSTRAINT fk_users_locked_by  FOREIGN KEY (locked_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_users_email_lc   CHECK (email = lower(email)),
    CONSTRAINT ck_users_status     CHECK (status IN ('UNVERIFIED', 'ACTIVE', 'LOCKED')),
    CONSTRAINT ck_users_credential CHECK (password_hash IS NOT NULL OR google_id IS NOT NULL),
    CONSTRAINT ck_users_locked     CHECK (status <> 'LOCKED' OR locked_at IS NOT NULL)
);
CREATE UNIQUE INDEX uq_users_phone     ON users (phone)     WHERE phone IS NOT NULL;
CREATE UNIQUE INDEX uq_users_google_id ON users (google_id) WHERE google_id IS NOT NULL;
CREATE INDEX idx_users_status_created  ON users (status, created_at DESC);

COMMENT ON TABLE  users                   IS 'Tài khoản người dùng: khách hàng, chủ nhà hàng, quản trị viên (Admin tạo sẵn ở V2)';
COMMENT ON COLUMN users.id                IS 'Mã người dùng; Gateway gắn vào header X-User-Id';
COMMENT ON COLUMN users.email             IS 'Email đăng nhập, lưu chữ thường, không đổi sau khi đăng ký';
COMMENT ON COLUMN users.password_hash     IS 'Mật khẩu băm BCrypt; NULL nếu tài khoản chỉ đăng nhập Google';
COMMENT ON COLUMN users.google_id         IS 'Mã tài khoản Google (claim sub) khi đăng nhập OAuth2 – Could';
COMMENT ON COLUMN users.full_name         IS 'Họ tên';
COMMENT ON COLUMN users.phone             IS 'Số điện thoại';
COMMENT ON COLUMN users.avatar_url        IS 'Đường dẫn ảnh đại diện';
COMMENT ON COLUMN users.status            IS 'UNVERIFIED: chưa xác thực email; ACTIVE: hoạt động; LOCKED: bị Admin khóa';
COMMENT ON COLUMN users.email_verified_at IS 'Thời điểm xác thực email (C01)';
COMMENT ON COLUMN users.locked_reason     IS 'Lý do khóa tài khoản (UC30)';
COMMENT ON COLUMN users.locked_at         IS 'Thời điểm bị khóa';
COMMENT ON COLUMN users.locked_by         IS 'Admin đã khóa tài khoản (tự tham chiếu users.id)';
COMMENT ON COLUMN users.last_login_at     IS 'Lần đăng nhập gần nhất';
COMMENT ON COLUMN users.created_at        IS 'Thời điểm tạo';
COMMENT ON COLUMN users.updated_at        IS 'Thời điểm cập nhật gần nhất';
COMMENT ON COLUMN users.version           IS 'Khóa lạc quan (JPA @Version)';

-- ---------------------------------------------------------------------
-- user_roles: người dùng – vai trò (N–N)
-- ---------------------------------------------------------------------
CREATE TABLE user_roles (
    user_id     BIGINT      NOT NULL,
    role_id     SMALLINT    NOT NULL,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT pk_user_roles      PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id)
);
CREATE INDEX idx_user_roles_role ON user_roles (role_id);

COMMENT ON TABLE  user_roles             IS 'Gán vai trò cho người dùng; hiện mỗi tài khoản được gán đúng 1 vai trò khi đăng ký';
COMMENT ON COLUMN user_roles.user_id     IS 'Người dùng';
COMMENT ON COLUMN user_roles.role_id     IS 'Vai trò';
COMMENT ON COLUMN user_roles.assigned_at IS 'Thời điểm gán vai trò';

-- ---------------------------------------------------------------------
-- verification_tokens: mã dùng một lần (xác thực email, đặt lại mật khẩu)
-- ---------------------------------------------------------------------
CREATE TABLE verification_tokens (
    id         BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL,
    purpose    VARCHAR(20) NOT NULL,
    token_hash CHAR(64)    NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_verification_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_verification_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_verification_tokens_purpose CHECK (purpose IN ('VERIFY_EMAIL', 'RESET_PASSWORD')),
    CONSTRAINT ck_verification_tokens_expiry  CHECK (expires_at > created_at)
);
CREATE INDEX idx_verification_tokens_user ON verification_tokens (user_id, purpose, created_at DESC);

COMMENT ON TABLE  verification_tokens            IS 'Mã dùng một lần cho C01 Xác thực email và UC09 Quên mật khẩu';
COMMENT ON COLUMN verification_tokens.id         IS 'Mã bản ghi';
COMMENT ON COLUMN verification_tokens.user_id    IS 'Người dùng nhận mã';
COMMENT ON COLUMN verification_tokens.purpose    IS 'VERIFY_EMAIL: xác thực email; RESET_PASSWORD: đặt lại mật khẩu';
COMMENT ON COLUMN verification_tokens.token_hash IS 'SHA-256 của mã gửi qua email; không lưu mã gốc';
COMMENT ON COLUMN verification_tokens.expires_at IS 'Hết hạn (gợi ý: xác thực email 24 giờ, đặt lại mật khẩu 15 phút)';
COMMENT ON COLUMN verification_tokens.used_at    IS 'Thời điểm đã dùng; khác NULL thì không dùng lại được';
COMMENT ON COLUMN verification_tokens.created_at IS 'Thời điểm tạo';

-- ---------------------------------------------------------------------
-- refresh_tokens: phiên đăng nhập (access token JWT không lưu DB)
-- ---------------------------------------------------------------------
CREATE TABLE refresh_tokens (
    id         BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id    BIGINT       NOT NULL,
    token_hash CHAR(64)     NOT NULL,
    user_agent VARCHAR(255),
    ip_address VARCHAR(45),
    expires_at TIMESTAMPTZ  NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
CREATE INDEX idx_refresh_tokens_user_active ON refresh_tokens (user_id) WHERE revoked_at IS NULL;

COMMENT ON TABLE  refresh_tokens            IS 'Refresh token theo từng phiên đăng nhập; đăng xuất hoặc bị khóa thì đặt revoked_at';
COMMENT ON COLUMN refresh_tokens.id         IS 'Mã phiên';
COMMENT ON COLUMN refresh_tokens.user_id    IS 'Chủ phiên';
COMMENT ON COLUMN refresh_tokens.token_hash IS 'SHA-256 của refresh token';
COMMENT ON COLUMN refresh_tokens.user_agent IS 'Trình duyệt/thiết bị';
COMMENT ON COLUMN refresh_tokens.ip_address IS 'Địa chỉ IP khi đăng nhập (IPv4/IPv6)';
COMMENT ON COLUMN refresh_tokens.expires_at IS 'Hết hạn (gợi ý 7 ngày)';
COMMENT ON COLUMN refresh_tokens.revoked_at IS 'Thời điểm thu hồi (đăng xuất UC08, khóa tài khoản UC30)';
COMMENT ON COLUMN refresh_tokens.created_at IS 'Thời điểm đăng nhập';

-- ---------------------------------------------------------------------
-- addresses: địa chỉ giao hàng của khách (UC12)
-- Địa giới 2 cấp từ 01/7/2025: tỉnh/thành phố – phường/xã (không còn quận/huyện)
-- ---------------------------------------------------------------------
CREATE TABLE addresses (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id         BIGINT       NOT NULL,
    label           VARCHAR(30),
    recipient_name  VARCHAR(100) NOT NULL,
    recipient_phone VARCHAR(15)  NOT NULL,
    street          VARCHAR(255) NOT NULL,
    ward            VARCHAR(100) NOT NULL,
    province        VARCHAR(100) NOT NULL,
    note            VARCHAR(255),
    is_default      BOOLEAN      NOT NULL DEFAULT false,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_addresses_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);
CREATE INDEX idx_addresses_user ON addresses (user_id);
CREATE UNIQUE INDEX uq_addresses_default ON addresses (user_id) WHERE is_default;

COMMENT ON TABLE  addresses                 IS 'Địa chỉ giao hàng của khách hàng (UC12); đơn hàng chép lại địa chỉ nên xóa ở đây không ảnh hưởng đơn cũ';
COMMENT ON COLUMN addresses.id              IS 'Mã địa chỉ';
COMMENT ON COLUMN addresses.user_id         IS 'Khách hàng sở hữu';
COMMENT ON COLUMN addresses.label           IS 'Nhãn gợi nhớ: Nhà, Công ty…';
COMMENT ON COLUMN addresses.recipient_name  IS 'Tên người nhận';
COMMENT ON COLUMN addresses.recipient_phone IS 'Số điện thoại người nhận';
COMMENT ON COLUMN addresses.street          IS 'Số nhà, tên đường, tòa nhà';
COMMENT ON COLUMN addresses.ward            IS 'Phường/xã';
COMMENT ON COLUMN addresses.province        IS 'Tỉnh/thành phố';
COMMENT ON COLUMN addresses.note            IS 'Chỉ dẫn thêm cho quán khi giao';
COMMENT ON COLUMN addresses.is_default      IS 'Địa chỉ mặc định; mỗi khách tối đa 1 (chỉ mục duy nhất có điều kiện)';
COMMENT ON COLUMN addresses.created_at      IS 'Thời điểm tạo';
COMMENT ON COLUMN addresses.updated_at      IS 'Thời điểm cập nhật';

-- ---------------------------------------------------------------------
-- outbox_events: Transactional Outbox cho topic user-events (Should)
-- ---------------------------------------------------------------------
CREATE TABLE outbox_events (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   VARCHAR(50)  NOT NULL,
    event_type     VARCHAR(50)  NOT NULL,
    topic          VARCHAR(50)  NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    retry_count    SMALLINT     NOT NULL DEFAULT 0,
    last_error     VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at        TIMESTAMPTZ,
    CONSTRAINT ck_outbox_events_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX idx_outbox_events_pending ON outbox_events (created_at) WHERE status = 'PENDING';

COMMENT ON TABLE  outbox_events                IS 'Sự kiện chờ đẩy lên Kafka, ghi cùng giao dịch với thay đổi nghiệp vụ; job định kỳ đọc PENDING rồi gửi';
COMMENT ON COLUMN outbox_events.id             IS 'eventId của message Kafka; bên nhận dùng để chống xử lý trùng';
COMMENT ON COLUMN outbox_events.aggregate_type IS 'Loại đối tượng phát sinh sự kiện (User)';
COMMENT ON COLUMN outbox_events.aggregate_id   IS 'Mã đối tượng; dùng làm key message để giữ thứ tự theo đối tượng';
COMMENT ON COLUMN outbox_events.event_type     IS 'UserRegistered, PasswordResetRequested';
COMMENT ON COLUMN outbox_events.topic          IS 'Topic Kafka đích (user-events)';
COMMENT ON COLUMN outbox_events.payload        IS 'Nội dung sự kiện dạng JSON';
COMMENT ON COLUMN outbox_events.status         IS 'PENDING: chờ gửi; SENT: đã gửi; FAILED: gửi lỗi quá số lần thử';
COMMENT ON COLUMN outbox_events.retry_count    IS 'Số lần gửi lỗi';
COMMENT ON COLUMN outbox_events.last_error     IS 'Lỗi gần nhất';
COMMENT ON COLUMN outbox_events.created_at     IS 'Thời điểm ghi sự kiện';
COMMENT ON COLUMN outbox_events.sent_at        IS 'Thời điểm gửi thành công; bản ghi SENT nên dọn sau vài ngày';
```

### 5.3 `database/identity-service/V2__seed_roles_admin.sql`

`identity_db`: 3 vai trò và tài khoản Admin mặc định (mật khẩu `Admin@123`, đổi trước khi demo).

```sql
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
```

### 5.4 `database/restaurant-service/V1__init_schema.sql`

`restaurant_db`: loại hình quán, nhà hàng, giấy tờ, danh mục món, món ăn, đơn hoàn tất (bản sao), đánh giá, outbox, processed_events (14 khóa ngoại).

```sql
-- =====================================================================
-- restaurant_db  ·  restaurant-service  ·  V1__init_schema.sql
-- Loại hình quán, nhà hàng, giấy tờ cơ sở, danh mục món, món ăn, giấy tờ món,
-- đơn đã hoàn tất (bản sao từ order-events) và đánh giá.
-- =====================================================================

-- Tìm kiếm tiếng Việt không dấu + tìm gần đúng (đều là extension "trusted")
CREATE EXTENSION IF NOT EXISTS unaccent;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Hàm chuẩn hóa chuỗi tìm kiếm: "Bún Bò Huế" -> "bun bo hue"
CREATE OR REPLACE FUNCTION fn_search_text(p_text TEXT)
RETURNS TEXT LANGUAGE sql STABLE AS
$$ SELECT lower(unaccent(coalesce(p_text, ''))) $$;

-- Trigger dùng chung: tự điền cột search_text từ cột name
CREATE OR REPLACE FUNCTION trg_fill_search_text()
RETURNS TRIGGER LANGUAGE plpgsql AS
$$
BEGIN
    NEW.search_text := fn_search_text(NEW.name);
    RETURN NEW;
END;
$$;

-- ---------------------------------------------------------------------
-- cuisine_types: loại hình quán (12 loại nạp sẵn ở V2)
-- ---------------------------------------------------------------------
CREATE TABLE cuisine_types (
    id            SMALLINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    name          VARCHAR(50)  NOT NULL,
    slug          VARCHAR(50)  NOT NULL,
    icon          VARCHAR(100) NOT NULL,
    display_order SMALLINT     NOT NULL,
    is_active     BOOLEAN      NOT NULL DEFAULT true,
    CONSTRAINT uq_cuisine_types_name UNIQUE (name),
    CONSTRAINT uq_cuisine_types_slug UNIQUE (slug)
);
COMMENT ON TABLE  cuisine_types               IS 'Loại hình quán (danh sách cố định 12 loại); dùng cho ô danh mục trang chủ và bộ lọc UC02';
COMMENT ON COLUMN cuisine_types.id            IS 'Mã loại hình';
COMMENT ON COLUMN cuisine_types.name          IS 'Tên loại hình (Cơm; Bún, phở, miến…)';
COMMENT ON COLUMN cuisine_types.slug          IS 'Chuỗi dùng trên URL bộ lọc (com, bun-pho-mien…)';
COMMENT ON COLUMN cuisine_types.icon          IS 'Tên/đường dẫn biểu tượng hiển thị';
COMMENT ON COLUMN cuisine_types.display_order IS 'Thứ tự hiển thị';
COMMENT ON COLUMN cuisine_types.is_active     IS 'Còn dùng hay không (UC33 – Could)';

-- ---------------------------------------------------------------------
-- restaurants: nhà hàng (mỗi Merchant sở hữu đúng 1 nhà hàng)
-- ---------------------------------------------------------------------
CREATE TABLE restaurants (
    id               BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    owner_id         BIGINT        NOT NULL,
    name             VARCHAR(150)  NOT NULL,
    description      VARCHAR(1000),
    phone            VARCHAR(15)   NOT NULL,
    street           VARCHAR(255)  NOT NULL,
    ward             VARCHAR(100)  NOT NULL,
    province         VARCHAR(100)  NOT NULL,
    logo_url         VARCHAR(500),
    cover_image_url  VARCHAR(500),
    open_time        TIME,
    close_time       TIME,
    delivery_fee     BIGINT        NOT NULL DEFAULT 0,
    approval_status  VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    review_note      VARCHAR(500),
    reviewed_by      BIGINT,
    reviewed_at      TIMESTAMPTZ,
    operating_status VARCHAR(10)   NOT NULL DEFAULT 'PAUSED',
    rating_avg       NUMERIC(3,2)  NOT NULL DEFAULT 0,
    rating_count     INTEGER       NOT NULL DEFAULT 0,
    search_text      VARCHAR(255)  NOT NULL DEFAULT '',
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version          INTEGER       NOT NULL DEFAULT 0,
    CONSTRAINT uq_restaurants_owner      UNIQUE (owner_id),
    CONSTRAINT ck_restaurants_approval   CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_restaurants_reject     CHECK (approval_status <> 'REJECTED' OR review_note IS NOT NULL),
    CONSTRAINT ck_restaurants_operating  CHECK (operating_status IN ('OPEN', 'PAUSED')),
    CONSTRAINT ck_restaurants_open_only_approved CHECK (operating_status = 'PAUSED' OR approval_status = 'APPROVED'),
    CONSTRAINT ck_restaurants_fee        CHECK (delivery_fee >= 0),
    CONSTRAINT ck_restaurants_rating     CHECK (rating_avg BETWEEN 0 AND 5 AND rating_count >= 0)
);
CREATE INDEX idx_restaurants_approval_created ON restaurants (approval_status, created_at);
CREATE INDEX idx_restaurants_public ON restaurants (operating_status, rating_avg DESC)
    WHERE approval_status = 'APPROVED';
CREATE INDEX idx_restaurants_search_trgm ON restaurants USING gin (search_text gin_trgm_ops);
CREATE TRIGGER trg_restaurants_search_text
    BEFORE INSERT OR UPDATE OF name ON restaurants
    FOR EACH ROW EXECUTE FUNCTION trg_fill_search_text();

COMMENT ON TABLE  restaurants                  IS 'Nhà hàng đối tác; tạo ở UC07 với trạng thái chờ duyệt, Admin duyệt ở UC31';
COMMENT ON COLUMN restaurants.id               IS 'Mã nhà hàng';
COMMENT ON COLUMN restaurants.owner_id         IS 'Merchant sở hữu (tham chiếu logic identity_db.users.id); mỗi Merchant 1 quán';
COMMENT ON COLUMN restaurants.name             IS 'Tên quán';
COMMENT ON COLUMN restaurants.description      IS 'Giới thiệu quán';
COMMENT ON COLUMN restaurants.phone            IS 'Số điện thoại quán';
COMMENT ON COLUMN restaurants.street           IS 'Số nhà, tên đường';
COMMENT ON COLUMN restaurants.ward             IS 'Phường/xã';
COMMENT ON COLUMN restaurants.province         IS 'Tỉnh/thành phố';
COMMENT ON COLUMN restaurants.logo_url         IS 'Ảnh đại diện quán';
COMMENT ON COLUMN restaurants.cover_image_url  IS 'Ảnh bìa';
COMMENT ON COLUMN restaurants.open_time        IS 'Giờ mở cửa (hiển thị)';
COMMENT ON COLUMN restaurants.close_time       IS 'Giờ đóng cửa (hiển thị)';
COMMENT ON COLUMN restaurants.delivery_fee     IS 'Phí giao hàng do quán tự đặt (quán tự giao), đơn vị đồng';
COMMENT ON COLUMN restaurants.approval_status  IS 'PENDING: chờ duyệt; APPROVED: đã duyệt; REJECTED: bị từ chối (sửa hồ sơ rồi gửi lại thì về PENDING)';
COMMENT ON COLUMN restaurants.review_note      IS 'Lý do từ chối hồ sơ (UC31.2), bắt buộc khi REJECTED';
COMMENT ON COLUMN restaurants.reviewed_by      IS 'Admin duyệt/từ chối (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN restaurants.reviewed_at      IS 'Thời điểm duyệt/từ chối';
COMMENT ON COLUMN restaurants.operating_status IS 'OPEN: đang nhận đơn; PAUSED: tạm ngưng (UC23.1). Chỉ quán đã duyệt mới được OPEN';
COMMENT ON COLUMN restaurants.rating_avg       IS 'Điểm trung bình = trung bình điểm các món được chấm (không tính đánh giá bị ẩn)';
COMMENT ON COLUMN restaurants.rating_count     IS 'Số lượt đánh giá (không tính đánh giá bị ẩn)';
COMMENT ON COLUMN restaurants.search_text      IS 'Tên quán đã bỏ dấu, chữ thường; trigger tự điền, dùng cho tìm kiếm';
COMMENT ON COLUMN restaurants.created_at       IS 'Thời điểm gửi hồ sơ';
COMMENT ON COLUMN restaurants.updated_at       IS 'Thời điểm cập nhật';
COMMENT ON COLUMN restaurants.version          IS 'Khóa lạc quan (JPA @Version)';

-- ---------------------------------------------------------------------
-- restaurant_cuisines: nhà hàng – loại hình (N–N, mỗi quán 1–2 loại)
-- ---------------------------------------------------------------------
CREATE TABLE restaurant_cuisines (
    restaurant_id   BIGINT   NOT NULL,
    cuisine_type_id SMALLINT NOT NULL,
    position        SMALLINT NOT NULL,
    CONSTRAINT pk_restaurant_cuisines PRIMARY KEY (restaurant_id, cuisine_type_id),
    CONSTRAINT uq_restaurant_cuisines_position UNIQUE (restaurant_id, position),
    CONSTRAINT fk_restaurant_cuisines_restaurant FOREIGN KEY (restaurant_id)   REFERENCES restaurants (id)   ON DELETE CASCADE,
    CONSTRAINT fk_restaurant_cuisines_cuisine    FOREIGN KEY (cuisine_type_id) REFERENCES cuisine_types (id),
    CONSTRAINT ck_restaurant_cuisines_position   CHECK (position IN (1, 2))
);
CREATE INDEX idx_restaurant_cuisines_cuisine ON restaurant_cuisines (cuisine_type_id, restaurant_id);

COMMENT ON TABLE  restaurant_cuisines                 IS 'Loại hình của quán; position chỉ nhận 1 hoặc 2 và không trùng nên mỗi quán tối đa 2 loại';
COMMENT ON COLUMN restaurant_cuisines.restaurant_id   IS 'Nhà hàng';
COMMENT ON COLUMN restaurant_cuisines.cuisine_type_id IS 'Loại hình';
COMMENT ON COLUMN restaurant_cuisines.position        IS '1: loại hình chính; 2: loại hình phụ';

-- ---------------------------------------------------------------------
-- restaurant_documents: giấy tờ cơ sở (UC07.2, UC22.1, UC31.1)
-- ---------------------------------------------------------------------
CREATE TABLE restaurant_documents (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    restaurant_id   BIGINT       NOT NULL,
    doc_type        VARCHAR(30)  NOT NULL,
    file_name       VARCHAR(255) NOT NULL,
    file_url        VARCHAR(500) NOT NULL,
    content_type    VARCHAR(50)  NOT NULL,
    file_size_bytes INTEGER      NOT NULL,
    expiry_date     DATE,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    review_note     VARCHAR(500),
    reviewed_by     BIGINT,
    reviewed_at     TIMESTAMPTZ,
    uploaded_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_restaurant_documents_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id) ON DELETE CASCADE,
    CONSTRAINT ck_restaurant_documents_type   CHECK (doc_type IN ('BUSINESS_LICENSE', 'FOOD_SAFETY_CERTIFICATE', 'OTHER')),
    CONSTRAINT ck_restaurant_documents_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'SUPERSEDED')),
    CONSTRAINT ck_restaurant_documents_mime   CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    CONSTRAINT ck_restaurant_documents_size   CHECK (file_size_bytes BETWEEN 1 AND 10485760),
    CONSTRAINT ck_restaurant_documents_reject CHECK (status <> 'REJECTED' OR review_note IS NOT NULL)
);
CREATE INDEX idx_restaurant_documents_restaurant ON restaurant_documents (restaurant_id, doc_type, uploaded_at DESC);
CREATE INDEX idx_restaurant_documents_pending    ON restaurant_documents (uploaded_at) WHERE status = 'PENDING';

COMMENT ON TABLE  restaurant_documents                 IS 'Giấy tờ cơ sở; cập nhật giấy mới thì thêm dòng PENDING, quán vẫn hoạt động; khi Admin duyệt giấy mới, giấy cũ cùng loại chuyển SUPERSEDED';
COMMENT ON COLUMN restaurant_documents.id              IS 'Mã giấy tờ';
COMMENT ON COLUMN restaurant_documents.restaurant_id   IS 'Nhà hàng';
COMMENT ON COLUMN restaurant_documents.doc_type        IS 'BUSINESS_LICENSE: giấy phép kinh doanh; FOOD_SAFETY_CERTIFICATE: giấy chứng nhận cơ sở đủ điều kiện ATTP; OTHER: khác';
COMMENT ON COLUMN restaurant_documents.file_name       IS 'Tên file gốc khi tải lên';
COMMENT ON COLUMN restaurant_documents.file_url        IS 'Đường dẫn file trong Docker volume';
COMMENT ON COLUMN restaurant_documents.content_type    IS 'Kiểu file cho phép: PDF, JPEG, PNG';
COMMENT ON COLUMN restaurant_documents.file_size_bytes IS 'Dung lượng (tối đa 10 MB)';
COMMENT ON COLUMN restaurant_documents.expiry_date     IS 'Ngày hết hạn ghi trên giấy (nếu có)';
COMMENT ON COLUMN restaurant_documents.status          IS 'PENDING: chờ xem; APPROVED: hợp lệ; REJECTED: không hợp lệ; SUPERSEDED: đã được thay bằng giấy mới';
COMMENT ON COLUMN restaurant_documents.review_note     IS 'Ghi chú của Admin, bắt buộc khi REJECTED';
COMMENT ON COLUMN restaurant_documents.reviewed_by     IS 'Admin xem giấy (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN restaurant_documents.reviewed_at     IS 'Thời điểm xem';
COMMENT ON COLUMN restaurant_documents.uploaded_at     IS 'Thời điểm tải lên';

-- ---------------------------------------------------------------------
-- menu_categories: danh mục món do quán tự đặt (UC24.1)
-- ---------------------------------------------------------------------
CREATE TABLE menu_categories (
    id            BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    restaurant_id BIGINT       NOT NULL,
    name          VARCHAR(100) NOT NULL,
    display_order SMALLINT     NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_menu_categories_name       UNIQUE (restaurant_id, name),
    CONSTRAINT uq_menu_categories_id_rest    UNIQUE (id, restaurant_id),
    CONSTRAINT fk_menu_categories_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id) ON DELETE CASCADE
);

COMMENT ON TABLE  menu_categories               IS 'Nhóm món trong thực đơn của quán (Món chính, Đồ uống…); khác loại hình quán';
COMMENT ON COLUMN menu_categories.id            IS 'Mã danh mục';
COMMENT ON COLUMN menu_categories.restaurant_id IS 'Nhà hàng sở hữu';
COMMENT ON COLUMN menu_categories.name          IS 'Tên danh mục, không trùng trong một quán';
COMMENT ON COLUMN menu_categories.display_order IS 'Thứ tự hiển thị trong thực đơn';
COMMENT ON COLUMN menu_categories.created_at    IS 'Thời điểm tạo';
COMMENT ON COLUMN menu_categories.updated_at    IS 'Thời điểm cập nhật';

-- ---------------------------------------------------------------------
-- dishes: món ăn (UC24, UC32)
-- ---------------------------------------------------------------------
CREATE TABLE dishes (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    restaurant_id   BIGINT        NOT NULL,
    category_id     BIGINT,
    name            VARCHAR(150)  NOT NULL,
    description     VARCHAR(1000),
    image_url       VARCHAR(500),
    price           BIGINT        NOT NULL,
    approval_status VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    review_note     VARCHAR(500),
    reviewed_by     BIGINT,
    reviewed_at     TIMESTAMPTZ,
    is_available    BOOLEAN       NOT NULL DEFAULT true,
    display_order   SMALLINT      NOT NULL DEFAULT 0,
    rating_avg      NUMERIC(3,2)  NOT NULL DEFAULT 0,
    rating_count    INTEGER       NOT NULL DEFAULT 0,
    search_text     VARCHAR(255)  NOT NULL DEFAULT '',
    deleted_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version         INTEGER       NOT NULL DEFAULT 0,
    CONSTRAINT fk_dishes_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    -- Khóa ngoại kép: danh mục phải thuộc đúng quán của món; xóa danh mục thì chỉ đặt category_id = NULL
    CONSTRAINT fk_dishes_category FOREIGN KEY (category_id, restaurant_id)
        REFERENCES menu_categories (id, restaurant_id) ON DELETE SET NULL (category_id),
    CONSTRAINT ck_dishes_price    CHECK (price > 0),
    CONSTRAINT ck_dishes_approval CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED', 'REMOVED')),
    CONSTRAINT ck_dishes_reason   CHECK (approval_status NOT IN ('REJECTED', 'REMOVED') OR review_note IS NOT NULL),
    CONSTRAINT ck_dishes_rating   CHECK (rating_avg BETWEEN 0 AND 5 AND rating_count >= 0)
);
-- Thực đơn công khai: chỉ món đã duyệt, chưa xóa (partial + composite index)
CREATE INDEX idx_dishes_public_menu ON dishes (restaurant_id, category_id, display_order)
    WHERE approval_status = 'APPROVED' AND deleted_at IS NULL;
-- Hàng chờ duyệt của Admin
-- Chú thích (005, không có trong V1): đã thay bằng idx_dishes_pending_queue (submitted_at, id) ở V3;
-- V3 thêm uq_menu_categories_name_ci, cột submitted_at, resubmitted.
CREATE INDEX idx_dishes_pending ON dishes (updated_at) WHERE approval_status = 'PENDING' AND deleted_at IS NULL;
-- Lọc theo khoảng giá (UC02.2)
CREATE INDEX idx_dishes_price ON dishes (price) WHERE approval_status = 'APPROVED' AND deleted_at IS NULL;
CREATE INDEX idx_dishes_search_trgm ON dishes USING gin (search_text gin_trgm_ops);
CREATE TRIGGER trg_dishes_search_text
    BEFORE INSERT OR UPDATE OF name ON dishes
    FOR EACH ROW EXECUTE FUNCTION trg_fill_search_text();

COMMENT ON TABLE  dishes                 IS 'Món ăn; chỉ hiển thị cho khách khi APPROVED, is_available và chưa xóa. Sửa tên/mô tả/ảnh/giấy tờ thì về PENDING; đổi giá, còn/hết món thì không';
COMMENT ON COLUMN dishes.id              IS 'Mã món';
COMMENT ON COLUMN dishes.restaurant_id   IS 'Nhà hàng';
COMMENT ON COLUMN dishes.category_id     IS 'Danh mục món (có thể NULL khi danh mục bị xóa)';
COMMENT ON COLUMN dishes.name            IS 'Tên món';
COMMENT ON COLUMN dishes.description     IS 'Mô tả món';
COMMENT ON COLUMN dishes.image_url       IS 'Ảnh món';
COMMENT ON COLUMN dishes.price           IS 'Giá bán hiện tại (đồng)';
COMMENT ON COLUMN dishes.approval_status IS 'PENDING: chờ duyệt (ẩn); APPROVED: đã duyệt; REJECTED: bị từ chối; REMOVED: Admin gỡ vì vi phạm';
COMMENT ON COLUMN dishes.review_note     IS 'Lý do từ chối (UC32.2) hoặc gỡ món (UC32.3)';
COMMENT ON COLUMN dishes.reviewed_by     IS 'Admin duyệt/từ chối/gỡ (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN dishes.reviewed_at     IS 'Thời điểm duyệt/từ chối/gỡ';
COMMENT ON COLUMN dishes.is_available    IS 'Còn món/hết món (UC23.2), không cần duyệt lại';
COMMENT ON COLUMN dishes.display_order   IS 'Thứ tự trong danh mục';
COMMENT ON COLUMN dishes.rating_avg      IS 'Điểm trung bình của món';
COMMENT ON COLUMN dishes.rating_count    IS 'Số lượt chấm điểm món';
COMMENT ON COLUMN dishes.search_text     IS 'Tên món bỏ dấu, chữ thường; trigger tự điền';
COMMENT ON COLUMN dishes.deleted_at      IS 'Xóa mềm (UC24.4): đơn cũ và Flash Sale vẫn tham chiếu được';
COMMENT ON COLUMN dishes.created_at      IS 'Thời điểm tạo';
COMMENT ON COLUMN dishes.updated_at      IS 'Thời điểm cập nhật';
COMMENT ON COLUMN dishes.version         IS 'Khóa lạc quan (JPA @Version)';

-- ---------------------------------------------------------------------
-- dish_documents: giấy tờ của món – tùy chọn (UC24.5)
-- ---------------------------------------------------------------------
CREATE TABLE dish_documents (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    dish_id         BIGINT       NOT NULL,
    file_name       VARCHAR(255) NOT NULL,
    file_url        VARCHAR(500) NOT NULL,
    content_type    VARCHAR(50)  NOT NULL,
    file_size_bytes INTEGER      NOT NULL,
    description     VARCHAR(255),
    uploaded_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_dish_documents_dish FOREIGN KEY (dish_id) REFERENCES dishes (id) ON DELETE CASCADE,
    CONSTRAINT ck_dish_documents_mime CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    CONSTRAINT ck_dish_documents_size CHECK (file_size_bytes BETWEEN 1 AND 10485760)
);
CREATE INDEX idx_dish_documents_dish ON dish_documents (dish_id);

COMMENT ON TABLE  dish_documents                 IS 'Giấy tờ tùy chọn của món (ví dụ giấy nguồn gốc nguyên liệu); thêm/xóa giấy thì món về PENDING';
COMMENT ON COLUMN dish_documents.id              IS 'Mã giấy tờ';
COMMENT ON COLUMN dish_documents.dish_id         IS 'Món ăn';
COMMENT ON COLUMN dish_documents.file_name       IS 'Tên file gốc';
COMMENT ON COLUMN dish_documents.file_url        IS 'Đường dẫn file trong Docker volume';
COMMENT ON COLUMN dish_documents.content_type    IS 'Kiểu file: PDF, JPEG, PNG';
COMMENT ON COLUMN dish_documents.file_size_bytes IS 'Dung lượng (tối đa 10 MB)';
COMMENT ON COLUMN dish_documents.description     IS 'Mô tả ngắn giấy tờ';
COMMENT ON COLUMN dish_documents.uploaded_at     IS 'Thời điểm tải lên';

-- ---------------------------------------------------------------------
-- completed_orders, completed_order_items: bản sao đơn đã hoàn tất
-- (nhận sự kiện OrderCompleted từ order-events) – điều kiện để viết đánh giá
-- ---------------------------------------------------------------------
CREATE TABLE completed_orders (
    order_id      BIGINT      PRIMARY KEY,
    restaurant_id BIGINT      NOT NULL,
    customer_id   BIGINT      NOT NULL,
    completed_at  TIMESTAMPTZ NOT NULL,
    received_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_completed_orders_restaurant FOREIGN KEY (restaurant_id) REFERENCES restaurants (id)
);
CREATE INDEX idx_completed_orders_customer ON completed_orders (customer_id, completed_at DESC);

COMMENT ON TABLE  completed_orders               IS 'Đơn đã hoàn tất, tạo khi nhận OrderCompleted; chỉ đơn có ở đây mới được đánh giá';
COMMENT ON COLUMN completed_orders.order_id      IS 'Mã đơn (tham chiếu logic order_db.orders.id)';
COMMENT ON COLUMN completed_orders.restaurant_id IS 'Nhà hàng của đơn';
COMMENT ON COLUMN completed_orders.customer_id   IS 'Khách đặt đơn (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN completed_orders.completed_at  IS 'Thời điểm đơn hoàn tất';
COMMENT ON COLUMN completed_orders.received_at   IS 'Thời điểm nhận sự kiện';

CREATE TABLE completed_order_items (
    order_id  BIGINT       NOT NULL,
    dish_id   BIGINT       NOT NULL,
    dish_name VARCHAR(150) NOT NULL,
    CONSTRAINT pk_completed_order_items PRIMARY KEY (order_id, dish_id),
    CONSTRAINT fk_completed_order_items_order FOREIGN KEY (order_id) REFERENCES completed_orders (order_id) ON DELETE CASCADE,
    CONSTRAINT fk_completed_order_items_dish  FOREIGN KEY (dish_id)  REFERENCES dishes (id)
);
CREATE INDEX idx_completed_order_items_dish ON completed_order_items (dish_id);

COMMENT ON TABLE  completed_order_items           IS 'Các món (không trùng) trong đơn đã hoàn tất; khách chấm sao đúng các món này';
COMMENT ON COLUMN completed_order_items.order_id  IS 'Đơn đã hoàn tất';
COMMENT ON COLUMN completed_order_items.dish_id   IS 'Món trong đơn';
COMMENT ON COLUMN completed_order_items.dish_name IS 'Tên món tại thời điểm đặt';

-- ---------------------------------------------------------------------
-- reviews, review_items: đánh giá (UC04, UC20, UC29, UC36)
-- ---------------------------------------------------------------------
CREATE TABLE reviews (
    id             BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    order_id       BIGINT        NOT NULL,
    restaurant_id  BIGINT        NOT NULL,
    customer_id    BIGINT        NOT NULL,
    customer_name  VARCHAR(100)  NOT NULL,
    comment        VARCHAR(1000),
    rating_avg     NUMERIC(3,2)  NOT NULL,
    merchant_reply VARCHAR(1000),
    replied_at     TIMESTAMPTZ,
    is_hidden      BOOLEAN       NOT NULL DEFAULT false,
    hidden_reason  VARCHAR(255),
    hidden_by      BIGINT,
    hidden_at      TIMESTAMPTZ,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uq_reviews_order          UNIQUE (order_id),
    CONSTRAINT fk_reviews_completed_order FOREIGN KEY (order_id)      REFERENCES completed_orders (order_id),
    CONSTRAINT fk_reviews_restaurant      FOREIGN KEY (restaurant_id) REFERENCES restaurants (id),
    CONSTRAINT ck_reviews_rating  CHECK (rating_avg BETWEEN 1 AND 5),
    CONSTRAINT ck_reviews_hidden  CHECK (NOT is_hidden OR hidden_reason IS NOT NULL),
    CONSTRAINT ck_reviews_reply   CHECK (merchant_reply IS NULL OR replied_at IS NOT NULL)
);
CREATE INDEX idx_reviews_restaurant_visible ON reviews (restaurant_id, created_at DESC) WHERE NOT is_hidden;
CREATE INDEX idx_reviews_customer ON reviews (customer_id);

COMMENT ON TABLE  reviews                IS 'Đánh giá theo đơn: mỗi đơn hoàn tất được đánh giá đúng 1 lần, gồm nhận xét chung và điểm từng món';
COMMENT ON COLUMN reviews.id             IS 'Mã đánh giá';
COMMENT ON COLUMN reviews.order_id       IS 'Đơn được đánh giá (duy nhất)';
COMMENT ON COLUMN reviews.restaurant_id  IS 'Nhà hàng được đánh giá (lặp lại từ completed_orders để truy vấn nhanh)';
COMMENT ON COLUMN reviews.customer_id    IS 'Khách viết đánh giá (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN reviews.customer_name  IS 'Tên khách hiển thị tại thời điểm đánh giá';
COMMENT ON COLUMN reviews.comment        IS 'Nhận xét chung';
COMMENT ON COLUMN reviews.rating_avg     IS 'Trung bình điểm các món trong đánh giá';
COMMENT ON COLUMN reviews.merchant_reply IS 'Phản hồi của quán (UC29.1 – Could)';
COMMENT ON COLUMN reviews.replied_at     IS 'Thời điểm phản hồi';
COMMENT ON COLUMN reviews.is_hidden      IS 'Admin ẩn đánh giá vi phạm (UC36 – Could)';
COMMENT ON COLUMN reviews.hidden_reason  IS 'Lý do ẩn';
COMMENT ON COLUMN reviews.hidden_by      IS 'Admin ẩn (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN reviews.hidden_at      IS 'Thời điểm ẩn';
COMMENT ON COLUMN reviews.created_at     IS 'Thời điểm viết';
COMMENT ON COLUMN reviews.updated_at     IS 'Thời điểm cập nhật';

CREATE TABLE review_items (
    review_id BIGINT   NOT NULL,
    dish_id   BIGINT   NOT NULL,
    rating    SMALLINT NOT NULL,
    CONSTRAINT pk_review_items PRIMARY KEY (review_id, dish_id),
    CONSTRAINT fk_review_items_review FOREIGN KEY (review_id) REFERENCES reviews (id) ON DELETE CASCADE,
    CONSTRAINT fk_review_items_dish   FOREIGN KEY (dish_id)   REFERENCES dishes (id),
    CONSTRAINT ck_review_items_rating CHECK (rating BETWEEN 1 AND 5)
);
CREATE INDEX idx_review_items_dish ON review_items (dish_id);

COMMENT ON TABLE  review_items           IS 'Điểm từng món trong một đánh giá (1–5 sao)';
COMMENT ON COLUMN review_items.review_id IS 'Đánh giá';
COMMENT ON COLUMN review_items.dish_id   IS 'Món được chấm';
COMMENT ON COLUMN review_items.rating    IS 'Số sao 1–5';

-- ---------------------------------------------------------------------
-- outbox_events (restaurant-events), processed_events (nhận order-events)
-- ---------------------------------------------------------------------
CREATE TABLE outbox_events (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   VARCHAR(50)  NOT NULL,
    event_type     VARCHAR(50)  NOT NULL,
    topic          VARCHAR(50)  NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    retry_count    SMALLINT     NOT NULL DEFAULT 0,
    last_error     VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at        TIMESTAMPTZ,
    CONSTRAINT ck_outbox_events_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX idx_outbox_events_pending ON outbox_events (created_at) WHERE status = 'PENDING';
COMMENT ON TABLE outbox_events IS 'Transactional Outbox cho topic restaurant-events (RestaurantApproved, DishApproved, DishRejected); cấu trúc giống identity_db.outbox_events';

CREATE TABLE processed_events (
    event_id     UUID        PRIMARY KEY,
    topic        VARCHAR(50) NOT NULL,
    event_type   VARCHAR(50) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE  processed_events              IS 'Idempotent Consumer: eventId đã xử lý; ghi cùng giao dịch với thay đổi nghiệp vụ, gặp lại thì bỏ qua';
COMMENT ON COLUMN processed_events.event_id     IS 'eventId của message Kafka';
COMMENT ON COLUMN processed_events.topic        IS 'Topic nguồn';
COMMENT ON COLUMN processed_events.event_type   IS 'Loại sự kiện';
COMMENT ON COLUMN processed_events.processed_at IS 'Thời điểm xử lý';
```

### 5.5 `database/restaurant-service/V2__seed_cuisine_types.sql`

`restaurant_db`: 12 loại hình quán nạp sẵn.

```sql
-- =====================================================================
-- restaurant_db  ·  V2__seed_cuisine_types.sql
-- 12 loại hình quán cố định (đã chốt trong kế hoạch, mục 4).
-- Khi chưa làm UC33 (Could), muốn đổi danh sách thì thêm migration V3.
-- =====================================================================
INSERT INTO cuisine_types (name, slug, icon, display_order) VALUES
    ('Cơm',                    'com',             '/icons/cuisine/com.svg',             1),
    ('Bún, phở, miến',         'bun-pho-mien',    '/icons/cuisine/bun-pho-mien.svg',    2),
    ('Bánh mì, xôi',           'banh-mi-xoi',     '/icons/cuisine/banh-mi-xoi.svg',     3),
    ('Đồ ăn vặt',              'do-an-vat',       '/icons/cuisine/do-an-vat.svg',       4),
    ('Trà sữa, đồ uống',       'tra-sua-do-uong', '/icons/cuisine/tra-sua-do-uong.svg', 5),
    ('Cà phê',                 'ca-phe',          '/icons/cuisine/ca-phe.svg',          6),
    ('Lẩu, nướng',             'lau-nuong',       '/icons/cuisine/lau-nuong.svg',       7),
    ('Gà rán, đồ ăn nhanh',    'ga-ran-fastfood', '/icons/cuisine/ga-ran-fastfood.svg', 8),
    ('Pizza, món Âu',          'pizza-mon-au',    '/icons/cuisine/pizza-mon-au.svg',    9),
    ('Món chay',               'mon-chay',        '/icons/cuisine/mon-chay.svg',        10),
    ('Bánh ngọt, tráng miệng', 'banh-ngot',       '/icons/cuisine/banh-ngot.svg',       11),
    ('Hải sản',                'hai-san',         '/icons/cuisine/hai-san.svg',         12);
```

### 5.6 `database/order-service/V1__init_schema.sql`

`order_db`: vouchers, orders, order_items, order_status_history, outbox, processed_events (3 khóa ngoại).

```sql
-- =====================================================================
-- order_db  ·  order-service  ·  V1__init_schema.sql
-- Đơn hàng, dòng món, lịch sử trạng thái, mã giảm giá (Could),
-- outbox order-events, processed_events (nhận payment-events, flashsale-events).
-- Giỏ hàng KHÔNG lưu ở đây mà lưu Redis (key cart:{customerId}, TTL 24 giờ).
-- =====================================================================

-- ---------------------------------------------------------------------
-- vouchers: mã giảm giá (UC21 – Could). Tạo trước vì orders tham chiếu.
-- ---------------------------------------------------------------------
CREATE TABLE vouchers (
    id                  BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    code                VARCHAR(30)  NOT NULL,
    name                VARCHAR(150) NOT NULL,
    discount_type       VARCHAR(10)  NOT NULL,
    discount_value      BIGINT       NOT NULL,
    max_discount_amount BIGINT,
    min_order_amount    BIGINT       NOT NULL DEFAULT 0,
    restaurant_id       BIGINT,
    start_at            TIMESTAMPTZ  NOT NULL,
    end_at              TIMESTAMPTZ  NOT NULL,
    usage_limit         INTEGER      NOT NULL,
    used_count          INTEGER      NOT NULL DEFAULT 0,
    is_active           BOOLEAN      NOT NULL DEFAULT true,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version             INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT uq_vouchers_code     UNIQUE (code),
    CONSTRAINT ck_vouchers_code_uc  CHECK (code = upper(code)),
    CONSTRAINT ck_vouchers_type     CHECK (discount_type IN ('PERCENT', 'FIXED')),
    CONSTRAINT ck_vouchers_value    CHECK (discount_value > 0 AND (discount_type <> 'PERCENT' OR discount_value <= 100)),
    CONSTRAINT ck_vouchers_period   CHECK (end_at > start_at),
    CONSTRAINT ck_vouchers_usage    CHECK (usage_limit > 0 AND used_count BETWEEN 0 AND usage_limit),
    CONSTRAINT ck_vouchers_amounts  CHECK (min_order_amount >= 0 AND (max_discount_amount IS NULL OR max_discount_amount > 0))
);

COMMENT ON TABLE  vouchers                     IS 'Mã giảm giá (Could); dữ liệu nạp sẵn, chưa có use case quản lý mã. Mỗi khách dùng một mã tối đa 1 lần (chỉ mục trên orders)';
COMMENT ON COLUMN vouchers.id                  IS 'Mã voucher';
COMMENT ON COLUMN vouchers.code                IS 'Mã khách nhập, viết hoa (ví dụ GIAM20K)';
COMMENT ON COLUMN vouchers.name                IS 'Mô tả ngắn';
COMMENT ON COLUMN vouchers.discount_type       IS 'PERCENT: giảm theo %; FIXED: giảm số tiền cố định';
COMMENT ON COLUMN vouchers.discount_value      IS 'Giá trị giảm (% hoặc đồng)';
COMMENT ON COLUMN vouchers.max_discount_amount IS 'Mức giảm tối đa khi giảm theo %';
COMMENT ON COLUMN vouchers.min_order_amount    IS 'Giá trị món tối thiểu để áp dụng';
COMMENT ON COLUMN vouchers.restaurant_id       IS 'Chỉ áp dụng cho quán này; NULL = toàn sàn (tham chiếu logic restaurant_db.restaurants.id)';
COMMENT ON COLUMN vouchers.start_at            IS 'Bắt đầu hiệu lực';
COMMENT ON COLUMN vouchers.end_at              IS 'Hết hiệu lực';
COMMENT ON COLUMN vouchers.usage_limit         IS 'Tổng số lượt dùng tối đa';
COMMENT ON COLUMN vouchers.used_count          IS 'Số lượt đã dùng';
COMMENT ON COLUMN vouchers.is_active           IS 'Đang bật hay không';
COMMENT ON COLUMN vouchers.created_at          IS 'Thời điểm tạo';
COMMENT ON COLUMN vouchers.version             IS 'Khóa lạc quan khi tăng used_count đồng thời';

-- ---------------------------------------------------------------------
-- orders: đơn hàng (một đơn chỉ thuộc một nhà hàng)
-- ---------------------------------------------------------------------
CREATE TABLE orders (
    id                        BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    order_code                VARCHAR(20)  NOT NULL,
    customer_id               BIGINT       NOT NULL,
    restaurant_id             BIGINT       NOT NULL,
    restaurant_name           VARCHAR(150) NOT NULL,
    merchant_id               BIGINT       NOT NULL,
    order_type                VARCHAR(12)  NOT NULL DEFAULT 'NORMAL',
    flash_sale_reservation_id UUID,
    payment_method            VARCHAR(10)  NOT NULL,
    status                    VARCHAR(25)  NOT NULL,
    payment_status            VARCHAR(10)  NOT NULL DEFAULT 'UNPAID',
    address_id                BIGINT,
    recipient_name            VARCHAR(100) NOT NULL,
    recipient_phone           VARCHAR(15)  NOT NULL,
    delivery_street           VARCHAR(255) NOT NULL,
    delivery_ward             VARCHAR(100) NOT NULL,
    delivery_province         VARCHAR(100) NOT NULL,
    delivery_note             VARCHAR(255),
    subtotal                  BIGINT       NOT NULL,
    shipping_fee              BIGINT       NOT NULL DEFAULT 0,
    discount_amount           BIGINT       NOT NULL DEFAULT 0,
    total_amount              BIGINT       NOT NULL,
    voucher_id                BIGINT,
    voucher_code              VARCHAR(30),
    payment_deadline          TIMESTAMPTZ,
    confirm_deadline          TIMESTAMPTZ,
    paid_at                   TIMESTAMPTZ,
    confirmed_at              TIMESTAMPTZ,
    preparing_at              TIMESTAMPTZ,
    delivering_at             TIMESTAMPTZ,
    completed_at              TIMESTAMPTZ,
    cancelled_at              TIMESTAMPTZ,
    cancel_reason             VARCHAR(25),
    cancel_note               VARCHAR(255),
    created_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version                   INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT uq_orders_code        UNIQUE (order_code),
    CONSTRAINT uq_orders_reservation UNIQUE (flash_sale_reservation_id),
    CONSTRAINT fk_orders_voucher     FOREIGN KEY (voucher_id) REFERENCES vouchers (id),
    CONSTRAINT ck_orders_type        CHECK (order_type IN ('NORMAL', 'FLASH_SALE')),
    CONSTRAINT ck_orders_fs_reservation CHECK ((order_type = 'FLASH_SALE') = (flash_sale_reservation_id IS NOT NULL)),
    CONSTRAINT ck_orders_fs_vnpay    CHECK (order_type <> 'FLASH_SALE' OR payment_method = 'VNPAY'),
    CONSTRAINT ck_orders_method      CHECK (payment_method IN ('COD', 'VNPAY')),
    CONSTRAINT ck_orders_status      CHECK (status IN ('PENDING_PAYMENT', 'PENDING_CONFIRMATION', 'CONFIRMED',
                                                       'PREPARING', 'DELIVERING', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT ck_orders_cod_no_prepay CHECK (payment_method = 'VNPAY' OR (status <> 'PENDING_PAYMENT' AND payment_deadline IS NULL)),
    CONSTRAINT ck_orders_pay_status  CHECK (payment_status IN ('UNPAID', 'PAID', 'REFUNDED')),
    CONSTRAINT ck_orders_amounts     CHECK (subtotal > 0 AND shipping_fee >= 0 AND discount_amount >= 0
                                            AND discount_amount <= subtotal
                                            AND total_amount = subtotal + shipping_fee - discount_amount),
    CONSTRAINT ck_orders_voucher     CHECK ((voucher_id IS NULL) = (voucher_code IS NULL)),
    CONSTRAINT ck_orders_cancel      CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL)
                                            AND (status <> 'CANCELLED' OR cancelled_at IS NOT NULL)),
    CONSTRAINT ck_orders_cancel_reason CHECK (cancel_reason IN ('CUSTOMER_CANCELLED', 'RESTAURANT_REJECTED',
                                              'PAYMENT_FAILED', 'PAYMENT_TIMEOUT', 'CONFIRMATION_TIMEOUT'))
);
-- UC19: lịch sử đơn của khách
CREATE INDEX idx_orders_customer_created   ON orders (customer_id, created_at DESC);
-- UC25, UC26: danh sách đơn của quán theo trạng thái
CREATE INDEX idx_orders_restaurant_status  ON orders (restaurant_id, status, created_at DESC);
-- UC37: Admin lọc đơn theo trạng thái
CREATE INDEX idx_orders_status_created     ON orders (status, created_at DESC);
-- UC40: Scheduler tìm đơn quá hạn (partial index chỉ chứa đơn đang chờ)
CREATE INDEX idx_orders_payment_deadline   ON orders (payment_deadline) WHERE status = 'PENDING_PAYMENT';
CREATE INDEX idx_orders_confirm_deadline   ON orders (confirm_deadline) WHERE status = 'PENDING_CONFIRMATION';
-- UC28, UC38: doanh thu theo quán và thời gian – covering index, không cần đọc bảng
CREATE INDEX idx_orders_revenue ON orders (restaurant_id, completed_at) INCLUDE (total_amount)
    WHERE status = 'COMPLETED';
-- UC21: mỗi khách dùng một mã tối đa 1 lần (đơn đã hủy không tính)
CREATE UNIQUE INDEX uq_orders_voucher_customer ON orders (voucher_id, customer_id)
    WHERE voucher_id IS NOT NULL AND status <> 'CANCELLED';

COMMENT ON TABLE  orders                           IS 'Đơn hàng; chép lại (snapshot) tên quán, địa chỉ, giá tại thời điểm đặt để không phụ thuộc service khác';
COMMENT ON COLUMN orders.id                        IS 'Mã đơn nội bộ';
COMMENT ON COLUMN orders.order_code                IS 'Mã đơn hiển thị cho người dùng (ví dụ DH2610190001)';
COMMENT ON COLUMN orders.customer_id               IS 'Khách đặt (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN orders.restaurant_id             IS 'Nhà hàng (tham chiếu logic restaurant_db.restaurants.id)';
COMMENT ON COLUMN orders.restaurant_name           IS 'Tên quán tại thời điểm đặt';
COMMENT ON COLUMN orders.merchant_id               IS 'Chủ quán; dùng kiểm tra quyền xác nhận/cập nhật đơn và gửi thông báo';
COMMENT ON COLUMN orders.order_type                IS 'NORMAL: đặt từ giỏ hàng; FLASH_SALE: tạo bất đồng bộ từ sự kiện FlashSaleReserved';
COMMENT ON COLUMN orders.flash_sale_reservation_id IS 'Lượt giữ suất (tham chiếu logic flashsale_db.flash_sale_reservations.id); duy nhất nên sự kiện lặp không tạo 2 đơn';
COMMENT ON COLUMN orders.payment_method            IS 'COD: trả khi nhận; VNPAY: trả trước. Đơn Flash Sale chỉ VNPAY';
COMMENT ON COLUMN orders.status                    IS 'PENDING_PAYMENT → PENDING_CONFIRMATION → CONFIRMED → PREPARING → DELIVERING → COMPLETED; hoặc CANCELLED';
COMMENT ON COLUMN orders.payment_status            IS 'Bản sao trạng thái tiền, cập nhật từ payment-events: UNPAID, PAID, REFUNDED';
COMMENT ON COLUMN orders.address_id                IS 'Địa chỉ đã chọn (tham chiếu logic identity_db.addresses.id), chỉ để tham khảo';
COMMENT ON COLUMN orders.recipient_name            IS 'Tên người nhận (snapshot)';
COMMENT ON COLUMN orders.recipient_phone           IS 'Số điện thoại người nhận (snapshot)';
COMMENT ON COLUMN orders.delivery_street           IS 'Số nhà, đường (snapshot)';
COMMENT ON COLUMN orders.delivery_ward             IS 'Phường/xã (snapshot)';
COMMENT ON COLUMN orders.delivery_province         IS 'Tỉnh/thành phố (snapshot)';
COMMENT ON COLUMN orders.delivery_note             IS 'Chỉ dẫn giao hàng';
COMMENT ON COLUMN orders.subtotal                  IS 'Tổng tiền món';
COMMENT ON COLUMN orders.shipping_fee              IS 'Phí giao hàng của quán';
COMMENT ON COLUMN orders.discount_amount           IS 'Số tiền giảm';
COMMENT ON COLUMN orders.total_amount              IS 'Khách phải trả = subtotal + shipping_fee − discount_amount';
COMMENT ON COLUMN orders.voucher_id                IS 'Mã giảm giá đã áp dụng (Could)';
COMMENT ON COLUMN orders.voucher_code              IS 'Mã giảm giá (snapshot)';
COMMENT ON COLUMN orders.payment_deadline          IS 'Hạn thanh toán VNPay = tạo đơn + X phút (Flash Sale: hết hạn giữ suất)';
COMMENT ON COLUMN orders.confirm_deadline          IS 'Hạn quán xác nhận = lúc vào PENDING_CONFIRMATION + Y phút';
COMMENT ON COLUMN orders.paid_at                   IS 'Thời điểm thanh toán thành công (VNPay) hoặc thu tiền (COD)';
COMMENT ON COLUMN orders.confirmed_at              IS 'Thời điểm quán xác nhận';
COMMENT ON COLUMN orders.preparing_at              IS 'Thời điểm bắt đầu chuẩn bị';
COMMENT ON COLUMN orders.delivering_at             IS 'Thời điểm bắt đầu giao';
COMMENT ON COLUMN orders.completed_at              IS 'Thời điểm giao xong';
COMMENT ON COLUMN orders.cancelled_at              IS 'Thời điểm hủy';
COMMENT ON COLUMN orders.cancel_reason             IS 'CUSTOMER_CANCELLED, RESTAURANT_REJECTED, PAYMENT_FAILED, PAYMENT_TIMEOUT, CONFIRMATION_TIMEOUT';
COMMENT ON COLUMN orders.cancel_note               IS 'Lý do chi tiết (ví dụ quán ghi lý do từ chối)';
COMMENT ON COLUMN orders.created_at                IS 'Thời điểm đặt';
COMMENT ON COLUMN orders.updated_at                IS 'Thời điểm cập nhật';
COMMENT ON COLUMN orders.version                   IS 'Khóa lạc quan: tránh Scheduler hủy đúng lúc quán đang xác nhận';

-- ---------------------------------------------------------------------
-- order_items: dòng món của đơn
-- ---------------------------------------------------------------------
CREATE TABLE order_items (
    id             BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    order_id       BIGINT       NOT NULL,
    dish_id        BIGINT       NOT NULL,
    dish_name      VARCHAR(150) NOT NULL,
    dish_image_url VARCHAR(500),
    unit_price     BIGINT       NOT NULL,
    original_price BIGINT,
    quantity       SMALLINT     NOT NULL,
    note           VARCHAR(200),
    line_total     BIGINT       NOT NULL,
    CONSTRAINT fk_order_items_order    FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT ck_order_items_price    CHECK (unit_price > 0 AND (original_price IS NULL OR original_price >= unit_price)),
    CONSTRAINT ck_order_items_quantity CHECK (quantity BETWEEN 1 AND 99),
    CONSTRAINT ck_order_items_total    CHECK (line_total = unit_price * quantity)
);
CREATE INDEX idx_order_items_order ON order_items (order_id);
-- Cùng món + cùng ghi chú thì gộp số lượng; khác ghi chú thì thành dòng riêng
CREATE UNIQUE INDEX uq_order_items_dish_note ON order_items (order_id, dish_id, coalesce(note, ''));
-- Báo cáo món bán chạy (UC28)
CREATE INDEX idx_order_items_dish ON order_items (dish_id);

COMMENT ON TABLE  order_items                IS 'Dòng món trong đơn, kèm ghi chú tự do (không đổi giá)';
COMMENT ON COLUMN order_items.id             IS 'Mã dòng';
COMMENT ON COLUMN order_items.order_id       IS 'Đơn hàng';
COMMENT ON COLUMN order_items.dish_id        IS 'Món (tham chiếu logic restaurant_db.dishes.id)';
COMMENT ON COLUMN order_items.dish_name      IS 'Tên món (snapshot)';
COMMENT ON COLUMN order_items.dish_image_url IS 'Ảnh món (snapshot)';
COMMENT ON COLUMN order_items.unit_price     IS 'Đơn giá lúc đặt (giá sale với Flash Sale)';
COMMENT ON COLUMN order_items.original_price IS 'Giá gốc, chỉ có ở đơn Flash Sale để hiển thị mức giảm';
COMMENT ON COLUMN order_items.quantity       IS 'Số lượng (đơn Flash Sale: bằng quantity của lượt giữ suất, 1–99)';
COMMENT ON COLUMN order_items.note           IS 'Ghi chú cho quán: "ít đá", "không hành"…';
COMMENT ON COLUMN order_items.line_total     IS 'Thành tiền = unit_price × quantity';

-- ---------------------------------------------------------------------
-- order_status_history: nhật ký chuyển trạng thái (UC18 timeline, kiểm tra)
-- ---------------------------------------------------------------------
CREATE TABLE order_status_history (
    id          BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    order_id    BIGINT       NOT NULL,
    from_status VARCHAR(25),
    to_status   VARCHAR(25)  NOT NULL,
    actor_type  VARCHAR(10)  NOT NULL,
    actor_id    BIGINT,
    note        VARCHAR(255),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_order_status_history_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
    CONSTRAINT ck_order_status_history_actor CHECK (actor_type IN ('CUSTOMER', 'MERCHANT', 'ADMIN', 'SYSTEM')),
    CONSTRAINT ck_order_status_history_system CHECK (actor_type = 'SYSTEM' OR actor_id IS NOT NULL)
);
CREATE INDEX idx_order_status_history_order ON order_status_history (order_id, created_at);

COMMENT ON TABLE  order_status_history             IS 'Mỗi lần đơn đổi trạng thái thêm 1 dòng; hiển thị dòng thời gian đơn (UC18)';
COMMENT ON COLUMN order_status_history.id          IS 'Mã dòng';
COMMENT ON COLUMN order_status_history.order_id    IS 'Đơn hàng';
COMMENT ON COLUMN order_status_history.from_status IS 'Trạng thái cũ (NULL khi tạo đơn)';
COMMENT ON COLUMN order_status_history.to_status   IS 'Trạng thái mới';
COMMENT ON COLUMN order_status_history.actor_type  IS 'Ai đổi: CUSTOMER, MERCHANT, ADMIN, SYSTEM (Scheduler, sự kiện thanh toán)';
COMMENT ON COLUMN order_status_history.actor_id    IS 'Mã người thao tác; NULL nếu SYSTEM';
COMMENT ON COLUMN order_status_history.note        IS 'Ghi chú (lý do hủy/từ chối…)';
COMMENT ON COLUMN order_status_history.created_at  IS 'Thời điểm đổi';

-- ---------------------------------------------------------------------
-- outbox_events (order-events), processed_events (payment-events, flashsale-events)
-- ---------------------------------------------------------------------
CREATE TABLE outbox_events (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   VARCHAR(50)  NOT NULL,
    event_type     VARCHAR(50)  NOT NULL,
    topic          VARCHAR(50)  NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    retry_count    SMALLINT     NOT NULL DEFAULT 0,
    last_error     VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at        TIMESTAMPTZ,
    CONSTRAINT ck_outbox_events_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX idx_outbox_events_pending ON outbox_events (created_at) WHERE status = 'PENDING';
COMMENT ON TABLE outbox_events IS 'Transactional Outbox cho topic order-events (OrderCreated, OrderConfirmed, OrderDelivering, OrderCompleted, OrderCancelled)';

CREATE TABLE processed_events (
    event_id     UUID        PRIMARY KEY,
    topic        VARCHAR(50) NOT NULL,
    event_type   VARCHAR(50) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE processed_events IS 'Idempotent Consumer cho payment-events và flashsale-events';
```

### 5.7 `database/payment-service/V1__init_schema.sql`

`payment_db`: payments, payment_transactions, vnpay_ipn_logs, refunds, outbox, processed_events (2 khóa ngoại).

**Chú thích (011, không có trong V1):** tính năng 011 thêm hai migration cho payment-service, **không chép nguyên văn ở đây**; đọc hai tệp trong `database/payment-service/`:

- `V2__vnpay_late_refund_reason_and_payment_deadline.sql`: bỏ rồi tạo lại `ck_refunds_reason` với bốn giá trị (`CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `CONFIRMATION_TIMEOUT`, `LATE_PAYMENT`; bản dưới đây trong V1 chỉ có ba); thêm cột `payments.payment_deadline TIMESTAMPTZ` (cho phép NULL); cập nhật `COMMENT` của `refunds.reason` và `payments.payment_deadline`.
- `V3__refunds_payment_id_index.sql`: `CREATE INDEX idx_refunds_payment ON refunds (payment_id)` kèm `COMMENT ON INDEX`.

```sql
-- =====================================================================
-- payment_db  ·  payment-service  ·  V1__init_schema.sql
-- Thanh toán (COD/VNPay), giao dịch VNPay, nhật ký IPN, hoàn tiền,
-- outbox payment-events, processed_events (nhận order-events).
-- =====================================================================

-- ---------------------------------------------------------------------
-- payments: mỗi đơn đúng 1 bản ghi thanh toán (tạo khi nhận OrderCreated)
-- ---------------------------------------------------------------------
CREATE TABLE payments (
    id          BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    order_id    BIGINT      NOT NULL,
    order_code  VARCHAR(20) NOT NULL,
    customer_id BIGINT      NOT NULL,
    method      VARCHAR(10) NOT NULL,
    amount      BIGINT      NOT NULL,
    status      VARCHAR(12) NOT NULL DEFAULT 'PENDING',
    paid_at     TIMESTAMPTZ,
    refunded_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version     INTEGER     NOT NULL DEFAULT 0,
    CONSTRAINT uq_payments_order    UNIQUE (order_id),
    CONSTRAINT ck_payments_method   CHECK (method IN ('COD', 'VNPAY')),
    CONSTRAINT ck_payments_amount   CHECK (amount > 0),
    CONSTRAINT ck_payments_status   CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'CANCELLED', 'REFUNDED')),
    CONSTRAINT ck_payments_paid     CHECK (status NOT IN ('PAID', 'REFUNDED') OR paid_at IS NOT NULL),
    CONSTRAINT ck_payments_refunded CHECK ((status = 'REFUNDED') = (refunded_at IS NOT NULL)),
    CONSTRAINT ck_payments_cod_refund CHECK (method = 'VNPAY' OR status <> 'REFUNDED')
);
CREATE INDEX idx_payments_customer ON payments (customer_id, created_at DESC);
CREATE INDEX idx_payments_status   ON payments (status, created_at DESC);

COMMENT ON TABLE  payments             IS 'Thanh toán của đơn. VNPAY: PENDING → PAID → (REFUNDED); COD: PENDING → PAID khi đơn COMPLETED; đơn hủy trước khi trả → CANCELLED';
COMMENT ON COLUMN payments.id          IS 'Mã thanh toán';
COMMENT ON COLUMN payments.order_id    IS 'Đơn hàng (tham chiếu logic order_db.orders.id), duy nhất';
COMMENT ON COLUMN payments.order_code  IS 'Mã đơn hiển thị (snapshot)';
COMMENT ON COLUMN payments.customer_id IS 'Khách thanh toán (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN payments.method      IS 'COD hoặc VNPAY';
COMMENT ON COLUMN payments.amount      IS 'Số tiền phải trả (= orders.total_amount)';
COMMENT ON COLUMN payments.status      IS 'PENDING: chờ; PAID: đã trả/đã thu; FAILED: VNPay báo thất bại; CANCELLED: đơn hủy khi chưa trả; REFUNDED: đã hoàn tiền';
COMMENT ON COLUMN payments.paid_at     IS 'Thời điểm trả thành công (VNPay) hoặc thu tiền (COD)';
COMMENT ON COLUMN payments.refunded_at IS 'Thời điểm hoàn tiền xong';
COMMENT ON COLUMN payments.created_at  IS 'Thời điểm tạo';
COMMENT ON COLUMN payments.updated_at  IS 'Thời điểm cập nhật';
COMMENT ON COLUMN payments.version     IS 'Khóa lạc quan: IPN và hủy đơn đến cùng lúc';

-- ---------------------------------------------------------------------
-- payment_transactions: mỗi lần chuyển khách sang cổng VNPay
-- ---------------------------------------------------------------------
CREATE TABLE payment_transactions (
    id                     BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    payment_id             BIGINT       NOT NULL,
    txn_ref                VARCHAR(50)  NOT NULL,
    amount                 BIGINT       NOT NULL,
    status                 VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    client_ip              VARCHAR(45)  NOT NULL,
    bank_code              VARCHAR(20),
    vnp_transaction_no     VARCHAR(20),
    vnp_response_code      VARCHAR(2),
    vnp_transaction_status VARCHAR(2),
    vnp_pay_date           TIMESTAMPTZ,
    expires_at             TIMESTAMPTZ  NOT NULL,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    completed_at           TIMESTAMPTZ,
    CONSTRAINT uq_payment_transactions_txn_ref UNIQUE (txn_ref),
    CONSTRAINT fk_payment_transactions_payment FOREIGN KEY (payment_id) REFERENCES payments (id) ON DELETE CASCADE,
    CONSTRAINT ck_payment_transactions_status  CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED')),
    CONSTRAINT ck_payment_transactions_amount  CHECK (amount > 0)
);
CREATE INDEX idx_payment_transactions_payment ON payment_transactions (payment_id, created_at DESC);
-- Một thanh toán chỉ có tối đa 1 giao dịch thành công
CREATE UNIQUE INDEX uq_payment_transactions_success ON payment_transactions (payment_id) WHERE status = 'SUCCESS';

COMMENT ON TABLE  payment_transactions                        IS 'Giao dịch VNPay: mỗi lần tạo URL thanh toán sinh 1 txn_ref mới';
COMMENT ON COLUMN payment_transactions.id                     IS 'Mã giao dịch nội bộ';
COMMENT ON COLUMN payment_transactions.payment_id             IS 'Thanh toán';
COMMENT ON COLUMN payment_transactions.txn_ref                IS 'vnp_TxnRef gửi sang VNPay, duy nhất; IPN tra cứu theo cột này';
COMMENT ON COLUMN payment_transactions.amount                 IS 'Số tiền (đồng); gửi VNPay thì nhân 100';
COMMENT ON COLUMN payment_transactions.status                 IS 'PENDING: chờ kết quả; SUCCESS: thành công; FAILED: thất bại/hủy';
COMMENT ON COLUMN payment_transactions.client_ip              IS 'vnp_IpAddr của khách';
COMMENT ON COLUMN payment_transactions.bank_code              IS 'vnp_BankCode ngân hàng khách chọn';
COMMENT ON COLUMN payment_transactions.vnp_transaction_no     IS 'vnp_TransactionNo – mã giao dịch phía VNPay, dùng khi hoàn tiền';
COMMENT ON COLUMN payment_transactions.vnp_response_code      IS 'vnp_ResponseCode (00 = thành công)';
COMMENT ON COLUMN payment_transactions.vnp_transaction_status IS 'vnp_TransactionStatus (00 = thành công)';
COMMENT ON COLUMN payment_transactions.vnp_pay_date           IS 'vnp_PayDate – thời điểm khách trả';
COMMENT ON COLUMN payment_transactions.expires_at             IS 'vnp_ExpireDate – hết hạn URL thanh toán';
COMMENT ON COLUMN payment_transactions.created_at             IS 'Thời điểm tạo URL';
COMMENT ON COLUMN payment_transactions.completed_at           IS 'Thời điểm nhận IPN';

-- ---------------------------------------------------------------------
-- vnpay_ipn_logs: mọi lần VNPay gọi IPN, kể cả gọi trùng (UC41.1, UC41.2)
-- ---------------------------------------------------------------------
CREATE TABLE vnpay_ipn_logs (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    txn_ref         VARCHAR(50),
    query_params    JSONB       NOT NULL,
    signature_valid BOOLEAN     NOT NULL,
    result          VARCHAR(20) NOT NULL,
    rsp_code        VARCHAR(2)  NOT NULL,
    received_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_vnpay_ipn_logs_result CHECK (result IN ('PROCESSED', 'DUPLICATE', 'INVALID_SIGNATURE',
                                                          'NOT_FOUND', 'INVALID_AMOUNT', 'ERROR'))
);
CREATE INDEX idx_vnpay_ipn_logs_txn_ref ON vnpay_ipn_logs (txn_ref, received_at);

COMMENT ON TABLE  vnpay_ipn_logs                 IS 'Nhật ký IPN; txn_ref không đặt khóa ngoại vì IPN giả/sai vẫn phải ghi lại';
COMMENT ON COLUMN vnpay_ipn_logs.id              IS 'Mã dòng';
COMMENT ON COLUMN vnpay_ipn_logs.txn_ref         IS 'vnp_TxnRef nhận được (tham chiếu mềm tới payment_transactions.txn_ref)';
COMMENT ON COLUMN vnpay_ipn_logs.query_params    IS 'Toàn bộ tham số vnp_* nhận được';
COMMENT ON COLUMN vnpay_ipn_logs.signature_valid IS 'Kết quả kiểm tra chữ ký vnp_SecureHash (HMAC-SHA512)';
COMMENT ON COLUMN vnpay_ipn_logs.result          IS 'PROCESSED, DUPLICATE (đã xử lý trước đó), INVALID_SIGNATURE, NOT_FOUND, INVALID_AMOUNT, ERROR';
COMMENT ON COLUMN vnpay_ipn_logs.rsp_code        IS 'RspCode trả cho VNPay (00, 01, 02, 04, 97, 99)';
COMMENT ON COLUMN vnpay_ipn_logs.received_at     IS 'Thời điểm nhận';

-- ---------------------------------------------------------------------
-- refunds: hoàn tiền VNPay (khách hủy, quán từ chối, quá hạn xác nhận)
-- ---------------------------------------------------------------------
CREATE TABLE refunds (
    id                 BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    payment_id         BIGINT       NOT NULL,
    amount             BIGINT       NOT NULL,
    reason             VARCHAR(25)  NOT NULL,
    status             VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    vnp_request_id     VARCHAR(32)  NOT NULL,
    vnp_response_code  VARCHAR(2),
    vnp_transaction_no VARCHAR(20),
    retry_count        SMALLINT     NOT NULL DEFAULT 0,
    last_error         VARCHAR(500),
    requested_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    completed_at       TIMESTAMPTZ,
    CONSTRAINT uq_refunds_request_id UNIQUE (vnp_request_id),
    CONSTRAINT fk_refunds_payment    FOREIGN KEY (payment_id) REFERENCES payments (id),
    CONSTRAINT ck_refunds_amount     CHECK (amount > 0),
    CONSTRAINT ck_refunds_reason     CHECK (reason IN ('CUSTOMER_CANCELLED', 'RESTAURANT_REJECTED', 'CONFIRMATION_TIMEOUT')),
    CONSTRAINT ck_refunds_status     CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED'))
);
-- Chỉ hoàn toàn bộ, nên mỗi thanh toán có tối đa 1 lệnh hoàn đang chạy hoặc đã thành công
CREATE UNIQUE INDEX uq_refunds_active ON refunds (payment_id) WHERE status IN ('PENDING', 'SUCCESS');
CREATE INDEX idx_refunds_retry ON refunds (requested_at) WHERE status = 'PENDING';

COMMENT ON TABLE  refunds                    IS 'Lệnh hoàn tiền (giao dịch bù trừ của Saga); FAILED quá số lần thử thì Admin xử lý tay';
COMMENT ON COLUMN refunds.id                 IS 'Mã lệnh hoàn';
COMMENT ON COLUMN refunds.payment_id         IS 'Thanh toán được hoàn';
COMMENT ON COLUMN refunds.amount             IS 'Số tiền hoàn (toàn bộ)';
COMMENT ON COLUMN refunds.reason             IS 'CUSTOMER_CANCELLED, RESTAURANT_REJECTED, CONFIRMATION_TIMEOUT';
COMMENT ON COLUMN refunds.status             IS 'PENDING: đang gửi/chờ thử lại; SUCCESS: VNPay chấp nhận; FAILED: thất bại';
COMMENT ON COLUMN refunds.vnp_request_id     IS 'vnp_RequestId gửi API hoàn tiền, duy nhất';
COMMENT ON COLUMN refunds.vnp_response_code  IS 'vnp_ResponseCode của API hoàn tiền';
COMMENT ON COLUMN refunds.vnp_transaction_no IS 'Mã giao dịch hoàn phía VNPay';
COMMENT ON COLUMN refunds.retry_count        IS 'Số lần gọi lại';
COMMENT ON COLUMN refunds.last_error         IS 'Lỗi gần nhất';
COMMENT ON COLUMN refunds.requested_at       IS 'Thời điểm tạo lệnh';
COMMENT ON COLUMN refunds.completed_at       IS 'Thời điểm hoàn xong';

-- ---------------------------------------------------------------------
-- outbox_events (payment-events), processed_events (order-events)
-- ---------------------------------------------------------------------
CREATE TABLE outbox_events (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   VARCHAR(50)  NOT NULL,
    event_type     VARCHAR(50)  NOT NULL,
    topic          VARCHAR(50)  NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    retry_count    SMALLINT     NOT NULL DEFAULT 0,
    last_error     VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at        TIMESTAMPTZ,
    CONSTRAINT ck_outbox_events_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX idx_outbox_events_pending ON outbox_events (created_at) WHERE status = 'PENDING';
COMMENT ON TABLE outbox_events IS 'Transactional Outbox cho topic payment-events (PaymentCompleted, PaymentFailed, PaymentRefunded)';

CREATE TABLE processed_events (
    event_id     UUID        PRIMARY KEY,
    topic        VARCHAR(50) NOT NULL,
    event_type   VARCHAR(50) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE processed_events IS 'Idempotent Consumer cho order-events';
```

### 5.8 `database/flashsale-service/V1__init_schema.sql`

`flashsale_db`: phiên, món đăng ký (có `max_per_customer`, trạng thái `REMOVED`), lượt giữ suất (có `quantity`), đối soát, outbox, processed_events (3 khóa ngoại). **Bản mới nhất 2026-10-28 (hướng B + 3C).**

```sql
-- =====================================================================
-- flashsale_db  ·  flashsale-service  ·  V1__init_schema.sql
-- Phiên Flash Sale, món đăng ký tham gia, lượt giữ suất, đối soát tồn kho,
-- outbox flashsale-events, processed_events (nhận order-events).
-- Tồn kho "nóng" khi phiên đang chạy nằm ở Redis (fs:stock:{itemId});
-- PostgreSQL là nguồn dữ liệu gốc và là lớp chặn oversell thứ hai.
-- Hạn mức mua (hướng B, chốt 2026-10-28): mỗi khách có tối đa 1 lượt giữ cho mỗi món;
-- một lượt giữ gồm `quantity` suất, không vượt `flash_sale_items.max_per_customer`
-- (do quán đặt khi đăng ký món, mặc định 1). Việc so quantity với max_per_customer
-- do Lua script và service kiểm tra (CHECK không so sánh được giữa hai bảng).
-- Gỡ món khỏi phiên (chốt 2026-10-28): status REMOVED chặn lượt giữ mới (Lua kiểm tra trước),
-- lượt giữ đã có vẫn hợp lệ; chỉ gỡ khi phiên SCHEDULED hoặc ACTIVE (service kiểm tra).
-- =====================================================================

-- ---------------------------------------------------------------------
-- flash_sale_sessions: phiên Flash Sale theo khung giờ (UC34, UC39)
-- ---------------------------------------------------------------------
CREATE TABLE flash_sale_sessions (
    id            BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    start_at      TIMESTAMPTZ  NOT NULL,
    end_at        TIMESTAMPTZ  NOT NULL,
    status        VARCHAR(10)  NOT NULL DEFAULT 'SCHEDULED',
    cancel_reason VARCHAR(255),
    created_by    BIGINT       NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version       INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT ck_flash_sale_sessions_period CHECK (end_at > start_at),
    CONSTRAINT ck_flash_sale_sessions_status CHECK (status IN ('SCHEDULED', 'ACTIVE', 'ENDED', 'CANCELLED')),
    CONSTRAINT ck_flash_sale_sessions_cancel CHECK (status <> 'CANCELLED' OR cancel_reason IS NOT NULL),
    -- Các khung giờ không được chồng lên nhau (trừ phiên đã hủy)
    CONSTRAINT ex_flash_sale_sessions_overlap EXCLUDE USING gist (tstzrange(start_at, end_at) WITH &&)
        WHERE (status <> 'CANCELLED')
);
CREATE INDEX idx_flash_sale_sessions_status_start ON flash_sale_sessions (status, start_at);

COMMENT ON TABLE  flash_sale_sessions               IS 'Phiên Flash Sale do Admin tạo; Scheduler mở (ACTIVE) khi tới start_at và đóng (ENDED) khi tới end_at';
COMMENT ON COLUMN flash_sale_sessions.id            IS 'Mã phiên';
COMMENT ON COLUMN flash_sale_sessions.name          IS 'Tên phiên (ví dụ "Flash Sale trưa 12h")';
COMMENT ON COLUMN flash_sale_sessions.start_at      IS 'Giờ bắt đầu';
COMMENT ON COLUMN flash_sale_sessions.end_at        IS 'Giờ kết thúc';
COMMENT ON COLUMN flash_sale_sessions.status        IS 'SCHEDULED: sắp diễn ra (sửa/hủy được); ACTIVE: đang diễn ra; ENDED: đã kết thúc; CANCELLED: đã hủy';
COMMENT ON COLUMN flash_sale_sessions.cancel_reason IS 'Lý do hủy (UC34.3)';
COMMENT ON COLUMN flash_sale_sessions.created_by    IS 'Admin tạo phiên (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN flash_sale_sessions.created_at    IS 'Thời điểm tạo';
COMMENT ON COLUMN flash_sale_sessions.updated_at    IS 'Thời điểm cập nhật';
COMMENT ON COLUMN flash_sale_sessions.version       IS 'Khóa lạc quan: Admin sửa phiên đúng lúc Scheduler mở phiên';

-- ---------------------------------------------------------------------
-- flash_sale_items: món quán đăng ký tham gia phiên (UC27, UC35)
-- ---------------------------------------------------------------------
CREATE TABLE flash_sale_items (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    session_id      BIGINT       NOT NULL,
    restaurant_id   BIGINT       NOT NULL,
    restaurant_name VARCHAR(150) NOT NULL,
    merchant_id     BIGINT       NOT NULL,
    dish_id         BIGINT       NOT NULL,
    dish_name       VARCHAR(150) NOT NULL,
    dish_image_url  VARCHAR(500),
    original_price  BIGINT       NOT NULL,
    sale_price      BIGINT       NOT NULL,
    total_quantity  INTEGER      NOT NULL,
    max_per_customer INTEGER     NOT NULL DEFAULT 1,
    sold_quantity   INTEGER      NOT NULL DEFAULT 0,
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    review_note     VARCHAR(500),
    reviewed_by     BIGINT,
    reviewed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version         INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT uq_flash_sale_items_session_dish UNIQUE (session_id, dish_id),
    CONSTRAINT fk_flash_sale_items_session FOREIGN KEY (session_id) REFERENCES flash_sale_sessions (id),
    CONSTRAINT ck_flash_sale_items_price   CHECK (sale_price > 0 AND sale_price < original_price),
    CONSTRAINT ck_flash_sale_items_qty     CHECK (total_quantity > 0),
    -- Hạn mức mỗi khách: 1..99 (khớp order_items.quantity ≤ 99) và không vượt tổng số suất
    CONSTRAINT ck_flash_sale_items_max_per_customer CHECK (max_per_customer BETWEEN 1 AND 99 AND max_per_customer <= total_quantity),
    -- Lớp chặn oversell thứ hai: số suất đã giữ không bao giờ vượt tổng số suất
    CONSTRAINT ck_flash_sale_items_no_oversell CHECK (sold_quantity BETWEEN 0 AND total_quantity),
    CONSTRAINT ck_flash_sale_items_status  CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'REMOVED')),
    -- Từ chối hoặc gỡ khỏi phiên đều phải có lý do (giống bảng dishes)
    CONSTRAINT ck_flash_sale_items_reason  CHECK (status NOT IN ('REJECTED', 'REMOVED') OR review_note IS NOT NULL)
);
CREATE INDEX idx_flash_sale_items_session_status ON flash_sale_items (session_id, status);
CREATE INDEX idx_flash_sale_items_restaurant     ON flash_sale_items (restaurant_id, session_id);

COMMENT ON TABLE  flash_sale_items                 IS 'Món tham gia Flash Sale; chỉ món đã duyệt ở restaurant-service mới đăng ký được; Admin duyệt từng đăng ký';
COMMENT ON COLUMN flash_sale_items.id              IS 'Mã đăng ký (suất bán)';
COMMENT ON COLUMN flash_sale_items.session_id      IS 'Phiên Flash Sale';
COMMENT ON COLUMN flash_sale_items.restaurant_id   IS 'Nhà hàng (tham chiếu logic restaurant_db.restaurants.id)';
COMMENT ON COLUMN flash_sale_items.restaurant_name IS 'Tên quán (snapshot)';
COMMENT ON COLUMN flash_sale_items.merchant_id     IS 'Merchant đăng ký (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN flash_sale_items.dish_id         IS 'Món (tham chiếu logic restaurant_db.dishes.id); mỗi món tối đa 1 lần mỗi phiên';
COMMENT ON COLUMN flash_sale_items.dish_name       IS 'Tên món (snapshot lấy qua Feign lúc đăng ký)';
COMMENT ON COLUMN flash_sale_items.dish_image_url  IS 'Ảnh món (snapshot)';
COMMENT ON COLUMN flash_sale_items.original_price  IS 'Giá gốc tại thời điểm đăng ký';
COMMENT ON COLUMN flash_sale_items.sale_price      IS 'Giá sale, phải nhỏ hơn giá gốc';
COMMENT ON COLUMN flash_sale_items.total_quantity  IS 'Tổng số suất';
COMMENT ON COLUMN flash_sale_items.max_per_customer IS 'Hạn mức: mỗi khách mua tối đa bấy nhiêu suất món này trong phiên (quán đặt khi đăng ký, mặc định 1, tối đa 99)';
COMMENT ON COLUMN flash_sale_items.sold_quantity   IS 'Số suất đang giữ hoặc đã bán = tổng quantity của các lượt giữ chưa hoàn kho; ≤ total_quantity';
COMMENT ON COLUMN flash_sale_items.status          IS 'PENDING: chờ Admin duyệt; APPROVED: được bán; REJECTED: bị từ chối; REMOVED: Admin gỡ khỏi phiên sau khi đã duyệt (chặn lượt giữ mới, lượt đã giữ vẫn hợp lệ)';
COMMENT ON COLUMN flash_sale_items.review_note     IS 'Lý do từ chối (UC35.2) hoặc gỡ khỏi phiên (UC35.3), bắt buộc khi REJECTED/REMOVED';
COMMENT ON COLUMN flash_sale_items.reviewed_by     IS 'Admin duyệt/từ chối/gỡ gần nhất (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN flash_sale_items.reviewed_at     IS 'Thời điểm duyệt/từ chối/gỡ gần nhất';
COMMENT ON COLUMN flash_sale_items.created_at      IS 'Thời điểm đăng ký';
COMMENT ON COLUMN flash_sale_items.updated_at      IS 'Thời điểm cập nhật';
COMMENT ON COLUMN flash_sale_items.version         IS 'Khóa lạc quan';

-- ---------------------------------------------------------------------
-- flash_sale_reservations: lượt giữ suất thành công (UC16, UC40.1)
-- Chỉ yêu cầu đã trừ kho Redis thành công mới được ghi vào đây.
-- ---------------------------------------------------------------------
CREATE TABLE flash_sale_reservations (
    id             UUID        PRIMARY KEY,
    item_id        BIGINT      NOT NULL,
    customer_id    BIGINT      NOT NULL,
    unit_price     BIGINT      NOT NULL,
    quantity       INTEGER     NOT NULL DEFAULT 1,
    status         VARCHAR(10) NOT NULL DEFAULT 'RESERVED',
    order_id       BIGINT,
    release_reason VARCHAR(25),
    expires_at     TIMESTAMPTZ NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    ordered_at     TIMESTAMPTZ,
    completed_at   TIMESTAMPTZ,
    released_at    TIMESTAMPTZ,
    version        INTEGER     NOT NULL DEFAULT 0,
    CONSTRAINT uq_flash_sale_reservations_order UNIQUE (order_id),
    CONSTRAINT fk_flash_sale_reservations_item  FOREIGN KEY (item_id) REFERENCES flash_sale_items (id),
    CONSTRAINT ck_flash_sale_reservations_status CHECK (status IN ('RESERVED', 'ORDERED', 'COMPLETED', 'RELEASED')),
    CONSTRAINT ck_flash_sale_reservations_order  CHECK (status NOT IN ('ORDERED', 'COMPLETED') OR order_id IS NOT NULL),
    CONSTRAINT ck_flash_sale_reservations_release CHECK ((status = 'RELEASED') = (release_reason IS NOT NULL)
                                                         AND (status <> 'RELEASED' OR released_at IS NOT NULL)),
    CONSTRAINT ck_flash_sale_reservations_reason CHECK (release_reason IN ('PAYMENT_TIMEOUT', 'ORDER_CANCELLED', 'ORDER_NOT_CREATED')),
    CONSTRAINT ck_flash_sale_reservations_expiry CHECK (expires_at > created_at),
    -- Số lượng 1..99 (khớp order_items.quantity); quantity ≤ max_per_customer do service/Lua kiểm tra
    CONSTRAINT ck_flash_sale_reservations_quantity CHECK (quantity BETWEEN 1 AND 99)
);
-- Lớp chặn thứ hai cho quy tắc "mỗi khách tối đa 1 lượt giữ mỗi món" (lớp thứ nhất là Redis SET);
-- một lượt giữ có thể gồm nhiều suất (quantity ≤ max_per_customer)
CREATE UNIQUE INDEX uq_flash_sale_reservations_one_per_customer
    ON flash_sale_reservations (item_id, customer_id) WHERE status <> 'RELEASED';
-- Job dự phòng: lượt giữ quá hạn mà chưa có đơn
CREATE INDEX idx_flash_sale_reservations_expiring ON flash_sale_reservations (expires_at) WHERE status = 'RESERVED';
CREATE INDEX idx_flash_sale_reservations_customer ON flash_sale_reservations (customer_id, created_at DESC);

COMMENT ON TABLE  flash_sale_reservations                IS 'Lượt giữ suất; id cũng là reservationId trong sự kiện FlashSaleReserved để order-service tạo đơn đúng 1 lần; một lượt giữ gồm quantity suất của một món';
COMMENT ON COLUMN flash_sale_reservations.id             IS 'Mã lượt giữ (UUID sinh khi trừ kho Redis thành công)';
COMMENT ON COLUMN flash_sale_reservations.item_id        IS 'Suất bán';
COMMENT ON COLUMN flash_sale_reservations.customer_id    IS 'Khách (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN flash_sale_reservations.unit_price     IS 'Giá sale tại thời điểm giữ';
COMMENT ON COLUMN flash_sale_reservations.quantity       IS 'Số suất của lượt giữ (1..99, không vượt flash_sale_items.max_per_customer); đơn Flash Sale có một dòng món với số lượng này';
COMMENT ON COLUMN flash_sale_reservations.status         IS 'RESERVED: đã giữ, chờ tạo đơn; ORDERED: đã có đơn; COMPLETED: đơn hoàn tất; RELEASED: đã hoàn kho';
COMMENT ON COLUMN flash_sale_reservations.order_id       IS 'Đơn được tạo (tham chiếu logic order_db.orders.id), nhận từ OrderCreated';
COMMENT ON COLUMN flash_sale_reservations.release_reason IS 'PAYMENT_TIMEOUT, ORDER_CANCELLED, ORDER_NOT_CREATED';
COMMENT ON COLUMN flash_sale_reservations.expires_at     IS 'Hết hạn giữ chỗ = thời điểm giữ + thời hạn thanh toán Flash Sale';
COMMENT ON COLUMN flash_sale_reservations.created_at     IS 'Thời điểm giữ suất';
COMMENT ON COLUMN flash_sale_reservations.ordered_at     IS 'Thời điểm có đơn';
COMMENT ON COLUMN flash_sale_reservations.completed_at   IS 'Thời điểm đơn hoàn tất';
COMMENT ON COLUMN flash_sale_reservations.released_at    IS 'Thời điểm hoàn kho';
COMMENT ON COLUMN flash_sale_reservations.version        IS 'Khóa lạc quan: hai đường hoàn kho (OrderCancelled và job dự phòng) không hoàn 2 lần';

-- ---------------------------------------------------------------------
-- flash_sale_reconciliations: kết quả đối soát Redis ↔ DB khi đóng phiên (UC39.2)
-- ---------------------------------------------------------------------
CREATE TABLE flash_sale_reconciliations (
    id                BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    item_id           BIGINT      NOT NULL,
    total_quantity    INTEGER     NOT NULL,
    redis_remaining   INTEGER     NOT NULL,
    db_active_count   INTEGER     NOT NULL,
    difference        INTEGER     GENERATED ALWAYS AS (total_quantity - redis_remaining - db_active_count) STORED,
    checked_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_flash_sale_reconciliations_item FOREIGN KEY (item_id) REFERENCES flash_sale_items (id)
);
CREATE INDEX idx_flash_sale_reconciliations_item ON flash_sale_reconciliations (item_id, checked_at DESC);

COMMENT ON TABLE  flash_sale_reconciliations                 IS 'Đối soát tồn kho từng suất bán khi đóng phiên (phiên lấy qua item_id); difference = 0 nghĩa là Redis và DB khớp (dùng làm minh chứng load test)';
COMMENT ON COLUMN flash_sale_reconciliations.id              IS 'Mã lần đối soát';
COMMENT ON COLUMN flash_sale_reconciliations.item_id         IS 'Suất bán';
COMMENT ON COLUMN flash_sale_reconciliations.total_quantity  IS 'Tổng số suất';
COMMENT ON COLUMN flash_sale_reconciliations.redis_remaining IS 'Số suất còn lại đọc từ Redis';
COMMENT ON COLUMN flash_sale_reconciliations.db_active_count IS 'Tổng số suất (tổng quantity) của các lượt giữ chưa hoàn kho trong DB';
COMMENT ON COLUMN flash_sale_reconciliations.difference      IS 'Chênh lệch = total − redis_remaining − db_active_count (cột tính sẵn)';
COMMENT ON COLUMN flash_sale_reconciliations.checked_at      IS 'Thời điểm đối soát';

-- ---------------------------------------------------------------------
-- outbox_events (flashsale-events), processed_events (order-events)
-- ---------------------------------------------------------------------
CREATE TABLE outbox_events (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   VARCHAR(50)  NOT NULL,
    event_type     VARCHAR(50)  NOT NULL,
    topic          VARCHAR(50)  NOT NULL,
    payload        JSONB        NOT NULL,
    status         VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    retry_count    SMALLINT     NOT NULL DEFAULT 0,
    last_error     VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at        TIMESTAMPTZ,
    CONSTRAINT ck_outbox_events_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX idx_outbox_events_pending ON outbox_events (created_at) WHERE status = 'PENDING';
COMMENT ON TABLE outbox_events IS 'Transactional Outbox cho topic flashsale-events (FlashSaleReserved, FlashSaleSessionStarted)';

CREATE TABLE processed_events (
    event_id     UUID        PRIMARY KEY,
    topic        VARCHAR(50) NOT NULL,
    event_type   VARCHAR(50) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE processed_events IS 'Idempotent Consumer cho order-events';
```

### 5.9 `database/notification-service/V1__init_schema.sql`

`notification_db`: user_contacts, notifications, email_logs, processed_events.

```sql
-- =====================================================================
-- notification_db  ·  notification-service  ·  V1__init_schema.sql
-- Thông báo trong ứng dụng (đẩy real-time qua WebSocket/STOMP), nhật ký email,
-- bản sao liên hệ người dùng (từ user-events), processed_events.
-- Service này chỉ nhận sự kiện, không phát sự kiện nên không có outbox.
-- =====================================================================

-- ---------------------------------------------------------------------
-- user_contacts: bản sao tối thiểu thông tin liên hệ (read model cục bộ)
-- ---------------------------------------------------------------------
CREATE TABLE user_contacts (
    user_id    BIGINT       PRIMARY KEY,
    email      VARCHAR(255) NOT NULL,
    full_name  VARCHAR(100) NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE  user_contacts            IS 'Bản sao email, họ tên người dùng, tạo khi nhận UserRegistered; giúp gửi email đơn hàng mà không gọi identity-service';
COMMENT ON COLUMN user_contacts.user_id    IS 'Mã người dùng (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN user_contacts.email      IS 'Email nhận thông báo';
COMMENT ON COLUMN user_contacts.full_name  IS 'Họ tên để chào trong email';
COMMENT ON COLUMN user_contacts.updated_at IS 'Thời điểm đồng bộ gần nhất';

-- ---------------------------------------------------------------------
-- notifications: thông báo trong ứng dụng (UC11, UC18)
-- ---------------------------------------------------------------------
CREATE TABLE notifications (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    recipient_id    BIGINT       NOT NULL,
    type            VARCHAR(40)  NOT NULL,
    title           VARCHAR(150) NOT NULL,
    content         VARCHAR(500) NOT NULL,
    reference_type  VARCHAR(20),
    reference_id    BIGINT,
    is_read         BOOLEAN      NOT NULL DEFAULT false,
    read_at         TIMESTAMPTZ,
    source_event_id UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_notifications_event_recipient UNIQUE (source_event_id, recipient_id),
    CONSTRAINT ck_notifications_ref_type CHECK (reference_type IN ('ORDER', 'RESTAURANT', 'DISH', 'FLASH_SALE_SESSION')),
    CONSTRAINT ck_notifications_ref      CHECK ((reference_type IS NULL) = (reference_id IS NULL)),
    CONSTRAINT ck_notifications_read     CHECK (NOT is_read OR read_at IS NOT NULL)
);
CREATE INDEX idx_notifications_recipient ON notifications (recipient_id, created_at DESC);
-- Đếm nhanh số thông báo chưa đọc (badge chuông)
CREATE INDEX idx_notifications_unread    ON notifications (recipient_id) WHERE NOT is_read;

COMMENT ON TABLE  notifications                 IS 'Thông báo cho Customer/Merchant; lưu DB rồi đẩy qua WebSocket tới /user/{id}/queue/notifications';
COMMENT ON COLUMN notifications.id              IS 'Mã thông báo';
COMMENT ON COLUMN notifications.recipient_id    IS 'Người nhận (tham chiếu logic identity_db.users.id); không đặt khóa ngoại tới user_contacts để không mất thông báo khi bản sao chưa có';
COMMENT ON COLUMN notifications.type            IS 'ORDER_CREATED, ORDER_CONFIRMED, ORDER_DELIVERING, ORDER_COMPLETED, ORDER_CANCELLED, PAYMENT_COMPLETED, PAYMENT_REFUNDED, RESTAURANT_APPROVED, DISH_APPROVED, DISH_REJECTED, FLASH_SALE_STARTED…';
COMMENT ON COLUMN notifications.title           IS 'Tiêu đề';
COMMENT ON COLUMN notifications.content         IS 'Nội dung';
COMMENT ON COLUMN notifications.reference_type  IS 'Loại đối tượng liên quan để bấm mở: ORDER, RESTAURANT, DISH, FLASH_SALE_SESSION';
COMMENT ON COLUMN notifications.reference_id    IS 'Mã đối tượng liên quan (tham chiếu logic sang DB tương ứng)';
COMMENT ON COLUMN notifications.is_read         IS 'Đã đọc';
COMMENT ON COLUMN notifications.read_at         IS 'Thời điểm đọc';
COMMENT ON COLUMN notifications.source_event_id IS 'eventId gây ra thông báo; cùng (sự kiện, người nhận) chỉ tạo 1 thông báo';
COMMENT ON COLUMN notifications.created_at      IS 'Thời điểm tạo';

-- ---------------------------------------------------------------------
-- email_logs: nhật ký gửi email qua SMTP (C01, UC09, UC42)
-- ---------------------------------------------------------------------
CREATE TABLE email_logs (
    id              BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    recipient_id    BIGINT,
    to_email        VARCHAR(255) NOT NULL,
    template        VARCHAR(30)  NOT NULL,
    subject         VARCHAR(200) NOT NULL,
    status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    retry_count     SMALLINT     NOT NULL DEFAULT 0,
    error_message   VARCHAR(500),
    source_event_id UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at         TIMESTAMPTZ,
    CONSTRAINT uq_email_logs_event_template UNIQUE (source_event_id, template),
    CONSTRAINT ck_email_logs_template CHECK (template IN ('VERIFY_EMAIL', 'RESET_PASSWORD', 'ORDER_STATUS',
                                                         'RESTAURANT_REVIEW_RESULT', 'DISH_REVIEW_RESULT')),
    CONSTRAINT ck_email_logs_status   CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT ck_email_logs_sent     CHECK ((status = 'SENT') = (sent_at IS NOT NULL))
);
CREATE INDEX idx_email_logs_retry ON email_logs (created_at) WHERE status = 'PENDING';
CREATE INDEX idx_email_logs_recipient ON email_logs (recipient_id, created_at DESC);

COMMENT ON TABLE  email_logs                 IS 'Nhật ký email; KHÔNG lưu nội dung thư vì thư xác thực/đặt lại mật khẩu chứa mã bí mật';
COMMENT ON COLUMN email_logs.id              IS 'Mã dòng';
COMMENT ON COLUMN email_logs.recipient_id    IS 'Người nhận (tham chiếu logic identity_db.users.id)';
COMMENT ON COLUMN email_logs.to_email        IS 'Địa chỉ email nhận';
COMMENT ON COLUMN email_logs.template        IS 'Mẫu thư: VERIFY_EMAIL, RESET_PASSWORD, ORDER_STATUS, RESTAURANT_REVIEW_RESULT, DISH_REVIEW_RESULT';
COMMENT ON COLUMN email_logs.subject         IS 'Tiêu đề thư';
COMMENT ON COLUMN email_logs.status          IS 'PENDING: chờ gửi/thử lại; SENT: đã gửi; FAILED: lỗi quá số lần thử';
COMMENT ON COLUMN email_logs.retry_count     IS 'Số lần gửi lỗi';
COMMENT ON COLUMN email_logs.error_message   IS 'Lỗi SMTP gần nhất';
COMMENT ON COLUMN email_logs.source_event_id IS 'eventId gây ra email; cùng (sự kiện, mẫu thư) chỉ gửi 1 lần';
COMMENT ON COLUMN email_logs.created_at      IS 'Thời điểm tạo';
COMMENT ON COLUMN email_logs.sent_at         IS 'Thời điểm gửi thành công';

-- ---------------------------------------------------------------------
-- processed_events: nhận order-, payment-, flashsale-, user-, restaurant-events
-- ---------------------------------------------------------------------
CREATE TABLE processed_events (
    event_id     UUID        PRIMARY KEY,
    topic        VARCHAR(50) NOT NULL,
    event_type   VARCHAR(50) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE processed_events IS 'Idempotent Consumer cho cả 5 topic';
```

### 5.10 `database/test/chay-thu.sh`

Script chạy lại toàn bộ: tạo 6 database, chạy V1 và V2, rồi chạy `test/kiem-thu-rang-buoc.sql` (nội dung bộ kiểm thử không chép vào đây, xem mục 4).

```bash
#!/usr/bin/env bash
# Tạo lại 6 database, chạy migration V1, V2 của từng service rồi chạy kiểm thử ràng buộc.
# Dùng với PostgreSQL 15+ (đã thử trên 16). Ví dụ:
#   PGHOST=localhost PGPORT=5432 PGPASSWORD=... ./test/chay-thu.sh
set -euo pipefail
cd "$(dirname "$0")/.."
DBS=(identity restaurant order payment flashsale notification)
for s in "${DBS[@]}"; do psql -U postgres -qc "DROP DATABASE IF EXISTS ${s}_db" >/dev/null; done
for s in "${DBS[@]}"; do psql -U postgres -qc "DROP ROLE IF EXISTS ${s}_svc" >/dev/null; done
psql -U postgres -v ON_ERROR_STOP=1 -q -f postgres-init/00-create-databases.sql
for s in "${DBS[@]}"; do
  for f in "${s}-service"/V*.sql; do
    PGPASSWORD="${s}_dev_pwd" psql -U "${s}_svc" -d "${s}_db" -v ON_ERROR_STOP=1 -q -f "$f" 2>&1 | grep -v "already exists, skipping" || true
  done
  echo "${s}_db: đã chạy migration"
done
psql -U postgres -v ON_ERROR_STOP=1 -q -f test/kiem-thu-rang-buoc.sql 2>&1 | sed -E 's/^psql:[^ ]+ NOTICE:  //'
```
