# Đối chiếu yêu cầu và kiểm chứng: tính năng 001 (T081)

Ngày: 2026-11-07. Mỗi yêu cầu liên kết tới test tự động hoặc cách kiểm tay đã chạy. Tên lớp test nằm trong `api-gateway/src/test/java/vn/giaodoan/gateway/` (viết tắt `gw/`) hoặc `discovery-server/src/test/java/vn/giaodoan/discovery/`.

Ký hiệu cột **Cách kiểm**: **T** = test tự động (chạy trong `mvnw verify`); **S** = chạy tay trên stack Compose sạch ở T078 (kết quả ở tasks.md); **V** = `scripts/verify-infra.ps1`; **Đ** = đọc cấu hình hoặc tài liệu.

## 1. Yêu cầu chức năng

| FR | Nội dung rút gọn | Cách kiểm | Bằng chứng | Kết quả |
|----|------------------|-----------|------------|---------|
| FR-001 | Một lệnh dựng, một lệnh dừng/xóa; hai chế độ | S, V | `docker compose up -d --build` (5 dịch vụ healthy sau 94 giây); `--profile gateway` (6 dịch vụ sau 59 giây); `down`, `down -v` | Đạt |
| FR-002 | PostgreSQL 6 database, Redis, Kafka, Kafka UI, Eureka, gateway | V, S | `verify-infra.ps1`: 6 database; `docker compose ps` đủ dịch vụ | Đạt |
| FR-003 | Mỗi database chỉ tài khoản riêng kết nối được | V | `verify-infra.ps1`: 6 tài khoản kết nối được database của mình, bị từ chối ở database khác | Đạt |
| FR-004 | Database và tài khoản tạo tự động từ `database/postgres-init` | S, V | Sau `down -v` rồi `up`, `verify-infra.ps1` thấy đủ 6 database và 6 tài khoản | Đạt |
| FR-005 | Dữ liệu giữ sau tắt/bật; có cách xóa sạch | V, S | `verify-infra.ps1`: PostgreSQL, Redis, Kafka còn dữ liệu sau `down`/`up`; `down -v` xóa volume `food-delivery_*` | Đạt |
| FR-006 | Health check mỗi thành phần; chờ thành phần phụ thuộc khỏe | S, T | Mọi dịch vụ `healthy` trong `docker compose ps`; `depends_on: service_healthy`; `gw/ManagementHealthTest`, `discovery/ManagementHealthTest` | Đạt |
| FR-007 | Chỉ publish các cổng liệt kê, bind `127.0.0.1`; 8081 không publish | V | `verify-infra.ps1`: đúng 5 cổng (mặc định) hoặc 6 cổng (`-WithGateway`), `127.0.0.1`, 8081 không publish, từng cổng nối được | Đạt |
| FR-008 | Bí mật từ biến môi trường; `.env` bị Git loại; ngoại lệ mật khẩu dev | Đ, V, S | T076: `git check-ignore`, quét mật khẩu và `PRIVATE KEY`; `verify-infra.ps1 -WithGateway`: `/run/secrets` của gateway chỉ có `jwt-public.pem` | Đạt |
| FR-009 | Dự án cha và đúng hai module; phiên bản ở cha | Đ | `pom.xml` gốc; T075: hai POM con không khai báo phiên bản thư viện | Đạt |
| FR-010 | Build toàn bộ và test từng module bằng một lệnh | T | `mvnw verify`; `mvnw -pl api-gateway test` chỉ build module đó | Đạt |
| FR-011 | Health mỗi service; mã truy vết trong log gateway | T | `gw/ManagementHealthTest` (3 test), `discovery/ManagementHealthTest`; `gw/filter/CorrelationIdWebFilterTest` | Đạt |
| FR-012 | Lỗi cổng theo định dạng chuẩn 4 trường | T | `assertStandardError` dùng trong `gw/security/JwtAuthenticationTest`, `RoleRuleTest`, `gw/routing/DownstreamFailureTest`, `gw/ratelimit/RequestSizeTest`, `RateLimitTest`; `DownstreamFailureTest.errorMessagesLeakNoInternalDetail` | Đạt |
| FR-013 | Ghi phiên bản công nghệ | Đ | `docs/phien-ban-cong-nghe.md` (T074) | Đạt |
| FR-014 | Service tự đăng ký, tự gỡ, có giao diện xem | T, S | `discovery/DiscoveryServerApplicationTest.registersThenCancelsInstanceAndListReflectsIt`; giao diện http://localhost:8761 trả 200. Gỡ khi mất tín hiệu sống do hết hạn lease mặc định của Eureka, **chưa có test riêng** | Đạt (một phần chỉ dựa cấu hình mặc định) |
| FR-015 | Tìm service qua Eureka theo tên, định tuyến theo tiền tố | T | `gw/routing/RoutingIntegrationTest` (sáu tên service, đường lồng), `LoadBalancedRoutingTest` | Đạt |
| FR-016 | Mã truy vết trên mọi yêu cầu và phản hồi | T | `gw/filter/CorrelationIdWebFilterTest` (sinh khi thiếu, thay khi sai, giữ khi hợp lệ, chuyển xuống service, chạy trước bảo mật và CORS) | Đạt |
| FR-017 | Thời gian chờ tối đa; lỗi chuẩn khi quá hạn hoặc không khả dụng | T | `DownstreamFailureTest` (504 chậm, 502 đóng kết nối trước phản hồi), `LoadBalancedRoutingTest.serviceWithoutInstanceIs503StandardError` | Đạt |
| FR-018 | CORS cấu hình được | T | `gw/security/SecurityChainOrderTest` (preflight hợp lệ, nguồn lạ bị từ chối, header lộ ra, lỗi cũng có header CORS) | Đạt |
| FR-019 | Chỉ gateway giải mã JWT, chỉ bằng khóa công khai | T, V | `gw/security/JwtAuthenticationTest` (sai chữ ký, `RS512`, thiếu claim, hết hạn đều 401); `JwtDecoderConfig` chỉ nhận `RS256`; container chỉ có `jwt-public.pem` | Đạt |
| FR-020 | Phân biệt route công khai và cần đăng nhập, cấu hình được | T | `SecurityChainOrderTest.expiredTokenOnPublicRouteIsNotRejected`, `gw/ratelimit/PublicVnpayRouteTest`, `gw/security/IdentityHeaderTest.publicRoute…` | Đạt |
| FR-021 | 401 khi token thiếu, sai định dạng, sai chữ ký, hết hạn | T | `JwtAuthenticationTest` (`invalidTokenIs401…`, `noTokenIs401`, `noTokenOnNonexistentPathIs401NotNotFound`) | Đạt |
| FR-022 | 401 khi `jti` trong `auth:blacklist:{jti}` | T, S | `gw/security/RevocationTest.blacklistedJtiIs401`; S: `SET auth:blacklist:<jti>` rồi gọi lại, nhận 401 | Đạt |
| FR-023 | 401 khi token cấp trước hoặc đúng thời điểm `auth:user-revoked:{userId}`; một lượt đọc | T, S, Đ | `RevocationTest.tokenIssuedBeforeOrAtLockTimeIs401`, `tokenIssuedAfterLockTimeIsAllowed`, `lockOfAnotherUserDoesNotAffect`; S như trên; một lệnh MGET trong `RevocationChecker` (đọc mã) | Đạt |
| FR-024 | `X-User-Id`, `X-User-Roles` đúng định dạng; xóa giá trị giả kể cả route công khai | T | `gw/security/IdentityHeaderTest` (5 test); `CredentialForwardingTest` | Đạt |
| FR-025 | Vai trò theo nhóm route, 403 khi thiếu | T | `gw/security/RoleRuleTest` (6 test, gồm theo phương thức, nhiều vai trò) | Đạt |
| FR-026 | Thời hạn token là ràng buộc cho identity-service; gateway chỉ kiểm `exp` | Đ | Gateway không ép hạn tối đa (`JwtDecoderConfig`); ràng buộc 15 phút/7 ngày chuyển sang tính năng 002 (`contracts/auth-token.md`) | Đạt (không có hành vi riêng cần test) |
| FR-027 | Redis lỗi: hành vi định sẵn + log cảnh báo | T, S | `RevocationTest.redisNotAnswering…`, `RevocationRedisRefusedTest` (có log cảnh báo), `WebSocketHandshakeTest.redisNotAnswering…`, `gw/ratelimit/RedisFailureRateLimitTest`; S: dừng container redis, route đăng nhập 503 sau 0,51 giây, route công khai vẫn trả | Đạt |
| FR-028 | Giới hạn theo người dùng hoặc địa chỉ, 429 khi vượt (theo từng route) | T | `gw/ratelimit/RateLimitTest`, `KeyResolverTest` (khóa `user:`/`ip:`, không tin `X-User-Id`) | Đạt |
| FR-029 | Ngưỡng cấu hình được theo route; mặc định 10/20 | Đ, T | `application.yml` (`RequestRateLimiter` từng route); `RateLimitTest.successfulResponseCarriesRateLimitHeaders` (10, 20, 1). Ngưỡng riêng cho Flash Sale để tính năng sau | Đạt |
| FR-030 | Bộ đếm dùng chung giữa các bản sao | T, S | `RateLimitTest.counterLivesInRedisUnderRouteAndUserKey`; S: `redis-cli --scan` thấy `request_rate_limiter.{identity-service.user:301}.tokens/.timestamp` | Đạt (trạng thái nằm ở Redis; chưa chạy hai bản gateway cùng lúc) |
| FR-031 | Giới hạn kích thước theo route; 413 chuẩn | T, S | `gw/ratelimit/RequestSizeTest` (2 MB → 413, 10 MB route upload → 200, 11 MB → 413); S: 2 MB → 413. **Chunked không bị giới hạn** (hạn chế đã chấp nhận; Nginx tuần 11) | Đạt theo phạm vi `Content-Length` |
| FR-032 | Route VNPay công khai, không bị giới hạn tần suất | T | `gw/ratelimit/PublicVnpayRouteTest` (100 yêu cầu từ một địa chỉ không có 401/429, không có header `X-RateLimit-*`); S: 100 yêu cầu song song không có 429 | Đạt |
| FR-033 | Không chuyển tiếp tới đường quản trị; health chỉ ở cổng nội bộ | T, V, S | `SecurityChainOrderTest` (`deniedPath…` ba test, 403 có và không token), `ManagementHealthTest`; `verify-infra.ps1` (8081 không publish); S: 403 cả hai trường hợp | Đạt |
| FR-034 | WebSocket: chuyển tiếp và xác thực lúc bắt tay như yêu cầu thường | T, S | `gw/security/WebSocketHandshakeTest` (9 test), `CredentialForwardingTest.webSocket…`, `RateLimitTest.webSocketHandshakeOverLimitIs429BeforeUpgrade`, `stompFramesAfterHandshakeAreNotCounted`, `TokenLogLeakTest`; S: không token 401, token hợp lệ qua xác thực, cả hai 401 | Đạt |

## 2. Tiêu chí thành công

| SC | Nội dung rút gọn | Cách kiểm | Bằng chứng | Kết quả |
|----|------------------|-----------|------------|---------|
| SC-001 | Dựng hạ tầng trong 5 phút ở cả hai chế độ | S | Chế độ mặc định: 5 dịch vụ healthy sau 94 giây; chế độ `gateway`: 6 dịch vụ sau 59 giây (đã có image) | Đạt |
| SC-002 | 100% token sai, hết hạn, đã đăng xuất, tài khoản bị khóa đều bị từ chối | T, S | `JwtAuthenticationTest` (tập token không hợp lệ, tham số hóa), `RevocationTest`, `WebSocketHandshakeTest`; S: sai chữ ký, hết hạn, blacklist, user-revoked đều 401 | Đạt |
| SC-003 | Danh tính đúng token; header giả không tới được service | T | `IdentityHeaderTest` (giả ở route đăng nhập và công khai), `KeyResolverTest` | Đạt |
| SC-004 | Vượt ngưỡng thì bị từ chối, người khác không bị ảnh hưởng | T, S | `RateLimitTest.userOverBurstGets429…`, `userCanCallAgainAfterBucketRefills`; S: 40 yêu cầu song song của một người dùng ra 10 lượt 429, người dùng khác vẫn qua. **Lưu ý:** burst thực tế tới khoảng 30 (hồi token theo giây nguyên, `contracts/gateway-http.md` mục 5) | Đạt, kèm hạn chế |
| SC-005 | Gateway thêm không quá 50 ms cho ít nhất 95% yêu cầu | Đo (T079) | 200 yêu cầu, mỗi lần một người dùng khác nhau, xen kẽ gọi thẳng và qua cổng, ba lần chạy: 100%, 100%, 99,5% thêm ≤ 50 ms; thêm p50 9–17 ms, p95 12,6–24,6 ms | Đạt |
| SC-006 | Service mới chỉ cần khai báo và đăng ký | T | `gw/routing/LoadBalancedRoutingTest.newRouteAddedByConfigurationOnlyIsReachable` | Đạt |
| SC-007 | Xóa sạch, dựng lại: 6 database và 6 tài khoản đúng 100% | S, V | T078: `down -v` rồi `up`, `verify-infra.ps1` đạt hai chế độ (đã làm tương tự ở Phase 3) | Đạt |
| SC-008 | Không có mật khẩu hay khóa thật trong kho mã | Đ | T076 (chỉ còn mật khẩu dev theo mẫu `<tên>_dev_pwd`); `secrets/` và `.env` bị Git loại | Đạt |
| SC-009 | 100% yêu cầu vượt giới hạn bị từ chối; tệp 10 MB lên route upload thành công | T | `RequestSizeTest`. Route upload 10 MB chỉ là **route mẫu trong test** (`TestRoutesConfig`); route upload thật tạo ở tính năng cần nó. Thân chunked không bị gateway giới hạn | Đạt theo phạm vi `Content-Length` |
| SC-010 | 100% yêu cầu tới đường quản trị bị từ chối; VNPay dồn dập không bị 429 | T, S | `SecurityChainOrderTest`, `PublicVnpayRouteTest`; S như FR-032 và FR-033 | Đạt |
| SC-011 | WebSocket token hợp lệ bắt tay được; thiếu hoặc sai token bị từ chối | T | `WebSocketHandshakeTest` (CONNECT STOMP thành công; thiếu, sai, hết hạn, thu hồi đều 401) | Đạt |

## 3. Hạn chế đã biết (tổng hợp)

Chi tiết và lý do: `research.md` mục 4, `contracts/gateway-http.md` mục 4, 5, 7.

1. Thân chunked không bị `RequestSize` giới hạn; Nginx giới hạn ở tuần 11.
2. Bộ đếm rate limit tính riêng mỗi (người dùng, route).
3. Burst thực tế tới khoảng 30 vì token hồi theo giây nguyên.
4. Redis dừng: route công khai có giới hạn chậm thêm khoảng 0,5 giây và không có giới hạn tần suất; route cần đăng nhập 503.
5. Độ lệch đồng hồ khi kiểm `exp` là 60 giây (đo thực nghiệm 2026-11-07: hết hạn 55 giây trước vẫn qua, 65 giây trước bị 401).
6. WebSocket đang mở không bị ngắt khi token hết hạn hoặc bị thu hồi.
7. Khóa `ip:` có thể chung cho mọi yêu cầu chưa đăng nhập khi qua Docker Desktop (NAT).
8. Phản hồi bị cắt giữa chừng không đổi được sang 502.
9. Đường dẫn VNPay nằm ở hai nơi trong `application.yml`.
10. Gỡ service khi mất tín hiệu sống dựa vào lease mặc định của Eureka, chưa có test riêng; chưa chạy hai bản gateway cùng lúc để kiểm trực tiếp FR-030.
