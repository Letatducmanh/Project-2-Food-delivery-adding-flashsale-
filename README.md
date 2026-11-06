# Đồ án 2 – Hệ thống giao đồ ăn trực tuyến tích hợp Flash Sale

Microservices (Spring Boot 4.1.2, Spring Cloud 2025.1.4, Java 21). Tính năng đã làm: `001-nen-tang-he-thong` (Maven nhiều module, `discovery-server`, `api-gateway`, hạ tầng Docker Compose). Phiên bản chi tiết: [docs/phien-ban-cong-nghe.md](docs/phien-ban-cong-nghe.md).

## Tài liệu

| Tệp | Nội dung |
|-----|----------|
| `CLAUDE.md` | Quy tắc dự án cho Claude Code (đọc mỗi phiên) |
| `docs/ke-hoach-do-an-2.md` | Phạm vi, use case, kiến trúc, lịch 12 tuần |
| `docs/tien-do-thiet-ke-csdl.md` | Tiến độ, quyết định đã chốt, quy ước code (đọc trước khi code) |
| `docs/quyet-dinh-con-treo.md` | Các điểm đã chốt hoặc còn treo |
| `docs/use-case-tong-hop.md`, `docs/thiet-ke-csdl.md` | Use case, thiết kế CSDL |
| `docs/frontend-quy-luat-giao-dien.md` | Quy luật giao diện (đọc trước mọi việc có giao diện) |
| `docs/phien-ban-cong-nghe.md` | Phiên bản công nghệ và image Docker đã dùng |
| `specs/001-nen-tang-he-thong/` | Spec, plan, tasks, hợp đồng HTTP của gateway, quickstart |
| `database/<service>/V*.sql` | Nguồn chuẩn của cấu trúc bảng (tài liệu lệch SQL thì theo SQL) |

## Chạy nhanh

Yêu cầu: Docker Desktop, JDK 21 (Maven Wrapper `mvnw` có sẵn, không cần cài Maven), PowerShell.

Chuẩn bị một lần, từ gốc kho mã:

```powershell
Copy-Item .env.example .env          # .env bị .gitignore; chỉ chứa giá trị dev
.\scripts\gen-dev-keys.ps1           # sinh cặp khóa JWT dev vào secrets/ (bị .gitignore)
```

Hai chế độ chạy hạ tầng:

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

**Chạy từ IDE trên Windows:** luôn thêm VM option `-Duser.timezone=UTC` (tránh lỗi múi giờ `Asia/Saigon` với PostgreSQL 16).

Kiểm tra hạ tầng: `.\scripts\verify-infra.ps1` (kỳ vọng 5 cổng) hoặc `.\scripts\verify-infra.ps1 -WithGateway` (6 cổng). Build và test: `.\mvnw verify` (cả hai module, cần Docker cho Testcontainers) hoặc `.\mvnw -pl api-gateway test` (một module). Kịch bản kiểm chứng đầy đủ: [specs/001-nen-tang-he-thong/quickstart.md](specs/001-nen-tang-he-thong/quickstart.md).

## Cổng ngoài (chỉ bind 127.0.0.1)

| Cổng host | Thành phần | Biến trong `.env` | Ghi chú |
|-----------|-----------|-------------------|---------|
| 8080 | API Gateway | `GATEWAY_PORT` | Mặc định do gateway chạy trên máy host mở; chế độ `gateway` do Compose mở |
| 8761 | Eureka (`discovery-server`) | `EUREKA_PORT` | |
| 5434 | PostgreSQL | `POSTGRES_PORT` | |
| 6380 | Redis | `REDIS_HOST_PORT` | |
| 9094 | Kafka | `KAFKA_PORT` | |
| 8089 | Kafka UI | `KAFKA_UI_PORT` | |

Cổng quản trị `8081` của gateway (kiểm tra sức khỏe cho Docker) không bao giờ được publish.

## Xử lý xung đột cổng

Nếu `docker compose up` báo cổng đã bị chiếm:

1. Đổi cổng host tương ứng trong `.env` (bảng trên) rồi dựng lại; hoặc
2. Tắt chương trình đang chiếm cổng (`netstat -ano | findstr :<cổng>` để tìm tiến trình).

Các cổng mặc định được chọn để tránh PostgreSQL cài sẵn (5432), container `pg-csdl` (15432) và bộ thí nghiệm cũ `exp-*` (5433, 6379, 9092, 8088). Nếu đổi `KAFKA_PORT`, Compose tự đổi cổng Kafka quảng bá theo cùng biến đó. Nếu đổi `REDIS_HOST_PORT` hay `EUREKA_PORT`, cập nhật `REDIS_PORT` và `EUREKA_URL` khi chạy gateway từ máy host.

## Xóa sạch dữ liệu

Dữ liệu PostgreSQL, Redis và Kafka nằm trong volume Docker của dự án `food-delivery`, nên `docker compose down` rồi `up -d` vẫn giữ nguyên. Muốn làm lại từ đầu (**mất toàn bộ dữ liệu**):

```powershell
docker compose --profile gateway down -v     # profile gateway để dọn cả container api-gateway nếu đã dựng
docker compose up -d --build
```

`down -v` là **bắt buộc sau khi sửa script khởi tạo database** (`database/postgres-init/`), vì script chỉ chạy ở lần khởi tạo đầu tiên của volume PostgreSQL. Lệnh chỉ tác động tới dự án Compose `food-delivery` ở thư mục này; không chạy `docker system prune` hay `down -v` ở dự án khác.
