# Đồ án 2 – Hệ thống giao đồ ăn trực tuyến tích hợp Flash Sale

Microservices (Spring Boot 4.1.2, Spring Cloud 2025.1.4, Java 21). Tính năng đã làm: `001-nen-tang-he-thong` (Maven nhiều module, `discovery-server`, `api-gateway`, hạ tầng Docker Compose), `002-tai-khoan` (`identity-service`: đăng ký khách hàng và đối tác, đăng nhập, làm mới, đăng xuất), `003-giao-dien-xac-thuc` (frontend: đăng ký, đăng nhập, đăng xuất, giữ phiên, chặn trang), `004-nha-hang` (`restaurant-service`: hồ sơ và kiểm duyệt nhà hàng), `005-thuc-don` (`restaurant-service`: thực đơn và kiểm duyệt món) và `006-khach-xem-quan` (`restaurant-service`: khách xem danh sách quán, lọc loại hình và khoảng giá, tìm quán và món, chi tiết quán và thực đơn qua đệm Redis). Phiên bản chi tiết: [docs/phien-ban-cong-nghe.md](docs/phien-ban-cong-nghe.md).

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
| `specs/002-tai-khoan/` | Spec, plan, tasks, hợp đồng HTTP của identity-service, quickstart |
| `specs/003-giao-dien-xac-thuc/` | Spec, plan, tasks, hợp đồng và quickstart của giao diện xác thực |
| `specs/004-nha-hang/` | Spec, plan, tasks, hợp đồng HTTP và sự kiện của hồ sơ nhà hàng, quickstart, kết quả smoke |
| `specs/005-thuc-don/` | Spec, plan, tasks, hợp đồng HTTP, ảnh món và sự kiện của thực đơn, quickstart, kết quả smoke |
| `specs/006-khach-xem-quan/` | Spec, plan, tasks, hợp đồng HTTP công khai và thay đổi Gateway, quickstart, kết quả smoke |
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
| Mặc định (phát triển) | `docker compose up -d --build` | PostgreSQL, Redis, Kafka, Kafka UI, `discovery-server`. **Không gồm `api-gateway`, `identity-service` và `restaurant-service`**: chạy ba service này từ máy host bằng `mvnw` hoặc IDE |
| Demo / kiểm thử tích hợp | `docker compose --profile gateway up -d --build` | Như trên, thêm `api-gateway`, `identity-service` và `restaurant-service` trong container |

Chạy gateway từ terminal (chế độ mặc định). `JWT_PUBLIC_KEY_LOCATION` phải là đường dẫn tuyệt đối, vì thư mục làm việc của `mvnw -pl` là thư mục module:

```powershell
$key = (Resolve-Path .\secrets\jwt-public.pem).Path.Replace('\', '/')
$env:REDIS_HOST = 'localhost'; $env:REDIS_PORT = '6380'
$env:EUREKA_URL = 'http://localhost:8761/eureka'
$env:JWT_PUBLIC_KEY_LOCATION = "file:$key"
.\mvnw -pl api-gateway spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC"
```

Chạy identity-service từ terminal (cổng 8082, quản trị 8083; chạy cùng gateway từ máy host). `JWT_PRIVATE_KEY_LOCATION` cũng phải là đường dẫn tuyệt đối. Thứ tự: hạ tầng → `discovery-server` → identity-service → gateway. Kiểm tra `http://localhost:8761` thấy `IDENTITY-SERVICE` và `API-GATEWAY`:

```powershell
$priv = (Resolve-Path .\secrets\jwt-private.pem).Path.Replace('\', '/')
$env:JWT_PRIVATE_KEY_LOCATION = "file:$priv"
$env:IDENTITY_DB_URL = 'jdbc:postgresql://localhost:5434/identity_db'
$env:IDENTITY_DB_PASSWORD = 'identity_dev_pwd'     # mật khẩu dev; đổi trước khi demo
$env:REDIS_HOST = 'localhost'; $env:REDIS_PORT = '6380'
$env:EUREKA_URL = 'http://localhost:8761/eureka'
.\mvnw -pl identity-service spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC"
```

Gateway trong container (profile `gateway`) không tới được `identity-service` hay `restaurant-service` chạy ở máy host (IP đăng ký Eureka không đi được từ container): chạy gateway và các service cùng ở máy host, hoặc cùng trong Compose. Biến mẫu cho các service nằm ở `.env.example`; cách chạy `restaurant-service` từ terminal ở [specs/004-nha-hang/quickstart.md](specs/004-nha-hang/quickstart.md) mục 2.

Kịch bản kiểm chứng đầu-cuối qua Gateway thật (gateway và identity-service đang chạy): `.\scripts\smoke-002.ps1` (in bảng kết quả từng kịch bản, thoát mã 1 nếu có kịch bản không đạt; tạo tài khoản thử `smoke<hậu tố>...`). Hướng dẫn từng bước: [specs/002-tai-khoan/quickstart.md](specs/002-tai-khoan/quickstart.md). Với `restaurant-service` (cần chạy thêm restaurant-service): `.\scripts\smoke-004.ps1` (299/299 kịch bản trên máy host, 2026-11-25). Hướng dẫn từng bước: [specs/004-nha-hang/quickstart.md](specs/004-nha-hang/quickstart.md). Thực đơn và kiểm duyệt món (005): `.\scripts\smoke-005.ps1` (356/356 kịch bản khi chạy từ máy host; 353 kịch bản ở chế độ Docker: 343 đạt, 0 không đạt, 10 không kiểm được; 2026-11-30 và 2026-12-01). Hai chế độ chạy và hướng dẫn từng bước: [specs/005-thuc-don/quickstart.md](specs/005-thuc-don/quickstart.md). Khách xem quán (006): `restaurant-service` dùng Redis làm đệm cho đường đọc công khai, nên khi chạy từ máy host cần thêm `$env:REDIS_HOST = 'localhost'; $env:REDIS_PORT = '6380'`; kịch bản `.\scripts\smoke-006.ps1` (thêm `-IncludeRedisDown` để kiểm cả lúc Redis dừng, việc này dừng Redis dev một lúc). Kết quả ngày 2026-12-04: 188 kịch bản, 187 đạt, 0 không đạt, 1 không kiểm được, ở cả máy host và Docker. Hướng dẫn: [specs/006-khach-xem-quan/quickstart.md](specs/006-khach-xem-quan/quickstart.md). `.\scripts\clean-test-data.ps1 -Apply` nay xóa thêm các khóa đệm `restaurant:detail::*`, `restaurant:menu::*`, `cuisine-types::all` (không xóa `restaurant:gen::*`, `auth:*`, `request_rate_limiter.*`; `-RedisContainer` đổi tên container Redis).

**Chạy từ IDE trên Windows:** luôn thêm VM option `-Duser.timezone=UTC` (tránh lỗi múi giờ `Asia/Saigon` với PostgreSQL 16).

Kiểm tra hạ tầng: `.\scripts\verify-infra.ps1` (kỳ vọng 5 cổng) hoặc `.\scripts\verify-infra.ps1 -WithGateway` (6 cổng). Build và test: `.\mvnw verify` hoặc `.\mvnw test` (cả bốn module, cần Docker cho Testcontainers; 2516 test ngày 2026-12-04: 2 + 358 + 174 + 1982) hoặc `.\mvnw -pl identity-service test` (một module). Kịch bản kiểm chứng đầy đủ: [specs/001-nen-tang-he-thong/quickstart.md](specs/001-nen-tang-he-thong/quickstart.md).

## Cổng ngoài (chỉ bind 127.0.0.1)

| Cổng host | Thành phần | Biến trong `.env` | Ghi chú |
|-----------|-----------|-------------------|---------|
| 8080 | API Gateway | `GATEWAY_PORT` | Mặc định do gateway chạy trên máy host mở; chế độ `gateway` do Compose mở |
| 8761 | Eureka (`discovery-server`) | `EUREKA_PORT` | |
| 5434 | PostgreSQL | `POSTGRES_PORT` | |
| 6380 | Redis | `REDIS_HOST_PORT` | |
| 9094 | Kafka | `KAFKA_PORT` | |
| 8089 | Kafka UI | `KAFKA_UI_PORT` | |
| 8084 | restaurant-service (API) | | Không publish ra máy host; chỉ Gateway nối tới. Chạy từ máy host thì nghe trên máy dev |
| 8085 | restaurant-service (quản trị) | | Cổng actuator cho healthcheck, không publish ra máy host |

Cổng quản trị `8081` của gateway, `8083` của identity-service và `8085` của restaurant-service (kiểm tra sức khỏe cho Docker), cùng cổng API `8082` của identity-service và `8084` của restaurant-service, không bao giờ được publish ra máy host trong Compose: identity-service và restaurant-service chỉ nhận yêu cầu qua Gateway. Chạy từ máy host thì 8082, 8083, 8084 và 8085 nghe trên máy dev.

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

Tệp của restaurant-service nằm ở hai volume `restaurant_documents` (giấy tờ cơ sở) và `restaurant_images` (ảnh món), nên `down -v` cũng xóa cả hai. Chạy service từ máy host thì tệp nằm ở thư mục `RESTAURANT_DOCUMENTS_DIR` và `RESTAURANT_IMAGES_DIR` (mặc định dưới `./data/`, bị `.gitignore`), không bị `down -v` đụng tới.

`down -v` là **bắt buộc sau khi sửa script khởi tạo database** (`database/postgres-init/`), vì script chỉ chạy ở lần khởi tạo đầu tiên của volume PostgreSQL. Lệnh chỉ tác động tới dự án Compose `food-delivery` ở thư mục này; không chạy `docker system prune` hay `down -v` ở dự án khác.
