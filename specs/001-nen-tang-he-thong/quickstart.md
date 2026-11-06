# Quickstart: kiểm chứng tính năng 001

Hướng dẫn chạy và kiểm tra. Lệnh dùng PowerShell trên Windows 11 với Docker Desktop. Không chứa mã nguồn.

## 1. Điều kiện

- Docker Desktop đang chạy (Engine running).
- Java 21 (`java -version`). Maven không cần cài, dùng `mvnw`.
- Container thí nghiệm `pg-csdl` có thể bật hoặc tắt; cổng của nó (15432) không đụng với tính năng này. Nếu muốn dùng container PostgreSQL của Compose với cùng dữ liệu thiết kế, xóa `pg-csdl` trước theo `docs/tien-do-thiet-ke-csdl.md` mục 6.
- Cổng cần trống trên máy: 8080, 8761, 5434, 6380, 9094, 8089 (PostgreSQL cài sẵn ở 5432 không bị ảnh hưởng).

## 2. Chuẩn bị (một lần)

```powershell
Copy-Item .env.example .env            # giá trị dev, không đưa .env vào Git
.\scripts\gen-dev-keys.ps1             # tạo secrets/jwt-private.pem và jwt-public.pem
```

## 3. Dựng hạ tầng (User Story 1)

Hai chế độ (FR-001):

```powershell
# Mặc định (phát triển): KHÔNG gồm api-gateway; gateway chạy từ máy host (mục 6)
docker compose up -d --build
docker compose ps                      # 5 dịch vụ phải "healthy"

# Demo / kiểm thử tích hợp: thêm api-gateway trong container
docker compose --profile gateway up -d --build
docker compose --profile gateway ps    # 6 dịch vụ phải "healthy"
```

Kỳ vọng:
- Chế độ mặc định: 5 dịch vụ (PostgreSQL, Redis, Kafka, Kafka UI, `discovery-server`) healthy; chế độ `gateway`: thêm `api-gateway` (6 dịch vụ). Không quá 5 phút kể từ lệnh `up` (không kể lần kéo image đầu tiên).
- `docker exec <container-postgres> psql -U postgres -c "\l"` thấy 6 database: `identity_db`, `restaurant_db`, `order_db`, `payment_db`, `flashsale_db`, `notification_db`.
- Mỗi tài khoản `<service>_svc` chỉ kết nối được database của chính nó.
- Kafka UI mở được tại http://localhost:8089, Eureka tại http://localhost:8761.
- Từ máy host chỉ truy cập được các cổng đã liệt kê ở mục 1; `docker compose ps` không hiển thị cổng nào khác được publish (chế độ mặc định không publish 8080 vì gateway chạy trên máy host).
- Kiểm tự động: `.\scripts\verify-infra.ps1` (chế độ mặc định, 5 cổng) hoặc `.\scripts\verify-infra.ps1 -WithGateway` (6 cổng).

Dừng và giữ dữ liệu: `docker compose down` (thêm `--profile gateway` nếu đã bật gateway trong container). Xóa sạch dữ liệu: `docker compose down -v` (bắt buộc khi sửa script khởi tạo database).

## 4. Chạy kiểm thử tự động

```powershell
.\mvnw -pl api-gateway test
.\mvnw -pl discovery-server test
.\mvnw verify                          # build toàn bộ dự án (US5)
```

Test của `api-gateway` dùng Redis thật qua Testcontainers, cặp khóa RSA sinh tạm trong bộ nhớ, và service giả nằm trong `src/test`.

## 5. Kịch bản kiểm tra theo User Story

| Story | Kịch bản | Kết quả mong đợi |
|-------|----------|------------------|
| US2 | Service giả đăng ký, gọi `/api/<tên>/ping` qua cổng **kèm token hợp lệ** | Phản hồi nguyên vẹn, có `X-Correlation-Id` |
| US2 | Gọi `/api/identity-service/ping` kèm token hợp lệ khi chưa có service | 503, thân lỗi chuẩn |
| US2 | Gọi `/khong-co-route` kèm token hợp lệ | 404, thân lỗi chuẩn |
| US2 | Gọi `/khong-co-route` **không** kèm token | 401, thân lỗi chuẩn |
| US2 / SC-006 | Thêm một route `lb://<tên-mới>` chỉ bằng cấu hình | Gọi được qua cổng, không sửa mã |
| US3 | Token hợp lệ | Service giả nhận `X-User-Id` và `X-User-Roles` đúng claim |
| US3 | Token sai chữ ký / hết hạn / thiếu `jti` | 401 |
| US3 | `SET auth:blacklist:<jti> 1` rồi gọi lại | 401 |
| US3 | `SET auth:user-revoked:<id> <epoch>` lớn hơn `iat` | 401; token cấp sau thời điểm đó vẫn qua |
| US3 | Gửi `X-User-Id: 999` giả ở route công khai và route đăng nhập | Service giả không nhận giá trị giả |
| US3 | Token hợp lệ, route yêu cầu `ADMIN`, vai trò `CUSTOMER` | 403 |
| US3 | Gọi `/api/identity-service/actuator/health` (có token và không có token) | 403 cả hai trường hợp |
| US3 | Token hết hạn gửi tới route công khai | Không 401 |
| US3 | Preflight `OPTIONS` có `Origin` hợp lệ tới route cần đăng nhập | Không 401/403; có `Access-Control-Allow-*` và `Access-Control-Expose-Headers` chứa `X-Correlation-Id`, `X-RateLimit-*` |
| US3 | Service giả đọc lại yêu cầu | Không có `Authorization`, không có `access_token` |
| US3 | Thu log cổng (kể cả DEBUG) khi gửi token | Không dòng nào chứa chuỗi token |
| US4 | Gửi `X-User-Id` giả khác nhau từ một người dùng | Dùng chung một bộ đếm; không né được giới hạn |
| US3 | Dừng Redis, gọi route cần đăng nhập, rồi route công khai | 503, rồi 200 |
| US3 | WebSocket có / không có `access_token` | Bắt tay thành công / bị từ chối |
| US4 | Gọi quá 20 yêu cầu trong 1 giây cho một người dùng | Có yêu cầu 429; người dùng khác vẫn 200; hết giây thì gọi lại được |
| US4 | Gọi dồn dập 100 lần tới route VNPay từ một địa chỉ | Không có 429 |
| US5 / FR-031 | Gửi thân 2 MB (có `Content-Length`) tới route thường, thân 10 MB tới route upload | 413; 200. Thân chunked không bị cổng giới hạn: **việc của Nginx ở tuần 11** (`client_max_body_size 1m` cho `/api`, `10m` cho đường tải giấy tờ) |
| US1 | `docker compose down` rồi `up -d` | Dữ liệu PostgreSQL, Redis và Kafka (topic thử) còn nguyên |
| US4 / FR-030 | Sau khi gọi qua cổng, `redis-cli keys "request_rate_limiter.*"` | Có khóa `.tokens` và `.timestamp` của người dùng |

## 6. Chạy gateway và dịch vụ từ máy host (cách phát triển mặc định)

Dựng hạ tầng ở chế độ mặc định (mục 3) rồi chạy `api-gateway` từ terminal hoặc IDE. Thêm VM option `-Duser.timezone=UTC` khi chạy từ IDE. Đặt biến: `REDIS_HOST=localhost`, `REDIS_PORT=6380` (cổng host `REDIS_HOST_PORT` mà Compose publish), `EUREKA_URL=http://localhost:8761/eureka`, `JWT_PUBLIC_KEY_LOCATION=file:<đường-dẫn-tuyệt-đối>/secrets/jwt-public.pem`.

**`JWT_PUBLIC_KEY_LOCATION` phải là đường dẫn tuyệt đối**: thư mục làm việc của `mvnw -pl api-gateway` là thư mục module `api-gateway/`, nên `file:./secrets/...` không trỏ tới khóa ở gốc kho mã.

```powershell
# Chạy từ gốc kho mã, sau khi đã chạy .\scripts\gen-dev-keys.ps1
$key = (Resolve-Path .\secrets\jwt-public.pem).Path.Replace('\', '/')
$env:REDIS_HOST = 'localhost'; $env:REDIS_PORT = '6380'
$env:EUREKA_URL = 'http://localhost:8761/eureka'
$env:JWT_PUBLIC_KEY_LOCATION = "file:$key"
.\mvnw -pl api-gateway spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC"
```

Cổng quản trị 8081 của gateway chạy trên máy host nên truy cập được ở `localhost:8081`; đây là chế độ phát triển trên máy cá nhân.

## 7. Sự cố thường gặp

| Hiện tượng | Nguyên nhân | Cách xử lý |
|------------|-------------|------------|
| Cổng đã bị chiếm | Chương trình khác dùng cùng cổng | Đổi cổng trong `.env`, hoặc tắt chương trình đó |
| Database không có sau khi sửa script khởi tạo | Script chỉ chạy lần đầu | `docker compose down -v` rồi `up -d` |
| Cổng báo 401 với token đúng | Khóa công khai không khớp khóa ký | Sinh lại khóa dev và cấp lại token |
