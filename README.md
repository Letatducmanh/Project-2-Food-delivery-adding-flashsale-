# Gói tài liệu cho Claude Code – Đồ án 2

Giải nén vào **gốc repo mã nguồn**, giữ nguyên cấu trúc:

```text
<repo>/
├── CLAUDE.md                  ← Claude Code tự đọc mỗi phiên
└── docs/
    ├── ke-hoach-do-an-2.md              phạm vi, use case, kiến trúc, lịch 12 tuần, nhật ký quyết định
    ├── tien-do-thiet-ke-csdl.md         tiến độ, quyết định đã chốt, quy ước code (đọc trước khi code)
    ├── quyet-dinh-con-treo.md           lý do các quyết định đã chốt
    ├── use-case-tong-hop.md             use case và use case con
    ├── thiet-ke-csdl.md                 thiết kế CSDL, từ điển dữ liệu
    ├── ma-sql-tao-database.md           bản sao các file SQL
    └── huong-dan-spec-kit-claude-code.md
```

File SQL thật (`database/...`) và các file `.drawio` không nằm trong gói này; đặt `database/` vào repo (hoặc chép vào `db/migration/` của từng service khi tạo service).
Nguồn chuẩn của cấu trúc bảng là file SQL; nếu tài liệu lệch SQL thì theo SQL.

## Chạy hạ tầng dev

Chuẩn bị một lần: `Copy-Item .env.example .env` rồi `.\scripts\gen-dev-keys.ps1`.

Hai chế độ:

| Chế độ | Lệnh | Dựng gì |
|--------|------|---------|
| Mặc định (phát triển) | `docker compose up -d --build` | PostgreSQL, Redis, Kafka, Kafka UI, `discovery-server`. **Không gồm `api-gateway`**: chạy gateway từ máy host bằng `mvnw` hoặc IDE |
| Demo / kiểm thử tích hợp | `docker compose --profile gateway up -d --build` | Như trên, thêm `api-gateway` trong container |

Chạy gateway từ terminal (chế độ mặc định). `JWT_PUBLIC_KEY_LOCATION` phải là đường dẫn tuyệt đối, vì thư mục làm việc của `mvnw -pl` là thư mục module:

```powershell
$key = (Resolve-Path .\secrets\jwt-public.pem).Path.Replace('\', '/')
$env:REDIS_HOST = 'localhost'; $env:REDIS_PORT = '6380'
$env:EUREKA_URL = 'http://localhost:8761/eureka'
$env:JWT_PUBLIC_KEY_LOCATION = "file:$key"
.\mvnw -pl api-gateway spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC"
```

Kiểm tra hạ tầng: `.\scriptserify-infra.ps1` (5 cổng) hoặc `.\scriptserify-infra.ps1 -WithGateway` (6 cổng). Chi tiết: `specs/001-nen-tang-he-thong/quickstart.md`.
