# Research: Nền tảng hệ thống

Ngày tra cứu: 2026-10-29. Mọi tên artifact và phiên bản dưới đây lấy từ nguồn chính thức ghi ở cột "Nguồn". Mục nào chưa kiểm chứng được nằm ở "Việc phải kiểm chứng khi làm".

## 1. Phiên bản và dependency (FR-013)

| Thành phần | Chọn | Nguồn |
|------------|------|-------|
| Java | 21 | `java -version` = 21.0.12 trên máy dev; constitution |
| Spring Boot | `4.1.2` (bản GA mới nhất; 4.0.9 vẫn còn hỗ trợ) | `https://start.spring.io/metadata/client`; https://spring.io/projects/spring-boot |
| Spring Cloud | `2025.1.4` (hỗ trợ Boot 4.0.x và 4.1.x) | https://spring.io/projects/spring-cloud ; POM do start.spring.io sinh |
| Gateway | `spring-cloud-starter-gateway-server-webflux` | POM do start.spring.io sinh (`dependencies=cloud-gateway-reactive`) |
| Eureka client | `spring-cloud-starter-netflix-eureka-client` | như trên (`cloud-eureka`) |
| Eureka server | `spring-cloud-starter-netflix-eureka-server` | như trên (`cloud-eureka-server`) |
| Redis | `spring-boot-starter-data-redis-reactive` | như trên (`data-redis-reactive`) |
| JWT / OAuth2 resource server | `spring-boot-starter-security-oauth2-resource-server` (kéo theo `nimbus-jose-jwt`) | như trên (`oauth2-resource-server`) |
| Actuator | `spring-boot-starter-actuator` | như trên |
| Test | `spring-boot-starter-actuator-test`, `...-data-redis-reactive-test`, `...-security-oauth2-resource-server-test`, `reactor-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter` | POM do start.spring.io sinh |
| PostgreSQL image | `postgres:16` | CLAUDE.md; kiểm tra `docker manifest inspect` |
| Redis image | `redis:8` | kiểm tra `docker manifest inspect` (bộ thí nghiệm cũ dùng cùng tag) |
| Kafka image | `apache/kafka:4.3.1` (KRaft) | kiểm tra `docker manifest inspect` |
| Kafka UI | `ghcr.io/kafbat/kafka-ui` | tồn tại; **tag phải ghim ở bước làm** (không dùng `latest`) |
| Runtime image | `eclipse-temurin:21-jre`; build image `maven:3-eclipse-temurin-21` | kiểm tra `docker manifest inspect` |

Phiên bản các thư viện còn lại (Netty, Lettuce, Nimbus, Testcontainers) do Spring Boot BOM quản lý, ghi lại sau khi build bằng `./mvnw dependency:tree`, không khai báo tay.

## 2. Quyết định

### D1. Gateway dùng bản WebFlux (sinh viên chọn A)

- **Lý do:** bản WebFlux có `RequestRateLimiter` dùng Redis cấu hình bằng thuộc tính (token bucket) và chuyển tiếp WebSocket qua `ws://` / `lb:ws://` có trong tài liệu chính thức. Bản WebMVC dùng Bucket4j, tài liệu chỉ có ví dụ bộ nhớ trong một JVM và cấu hình key chỉ qua Java DSL. WebSocket cho bản WebMVC mới thấy trong PR #4324 (chưa xác nhận đã phát hành).
- **Phương án khác:** `spring-cloud-starter-gateway-server-webmvc` (đồng nhất MVC) bị loại vì thiếu hai yêu cầu FR-030 và FR-034.
- **Nguồn:** https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/gatewayfilter-factories/requestratelimiter-factory.html ; https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webmvc/filters/ratelimiter.html ; https://github.com/spring-cloud/spring-cloud-gateway/pull/4324

### D2. Ký JWT bất đối xứng RS256 (spec đã chốt)

- Cổng tạo `NimbusReactiveJwtDecoder` từ khóa công khai. Spring Security mặc định chỉ chấp nhận `RS256` với bộ giải mã này.
- **Truyền khóa công khai cho cổng:** thuộc tính chuẩn `spring.security.oauth2.resourceserver.jwt.public-key-location`, đọc từ biến môi trường `JWT_PUBLIC_KEY_LOCATION` (ví dụ `file:/run/secrets/jwt-public.pem`). Trong Compose, tệp `secrets/jwt-public.pem` mount chỉ đọc vào container. Chạy từ IDE đặt cùng biến trỏ `file:./secrets/jwt-public.pem`.
- **Sinh khóa dev:** `scripts/gen-dev-keys.ps1` tạo cặp khóa vào `secrets/` (bị `.gitignore`). Cặp này dùng chung với identity-service ở tính năng 002 (khóa bí mật chỉ identity đọc).
- **Test:** `KeyPairGenerator` sinh cặp RSA 2048 trong bộ nhớ lúc chạy test, ghi đè bean `ReactiveJwtDecoder` bằng khóa công khai tạm, và ký token mẫu bằng `nimbus-jose-jwt`. Không có tệp khóa nào trong Git.
- **Nguồn:** https://docs.spring.io/spring-security/reference/reactive/oauth2/resource-server/jwt.html

### D3. Claim token (sinh viên chọn A) — xem [contracts/auth-token.md](contracts/auth-token.md)

`sub` = mã người dùng, `roles` = mảng mã vai trò, `jti`, `iat`, `exp`. Cổng ánh xạ `roles` thành quyền `ROLE_<mã>` cho Spring Security và ghép thành `CUSTOMER,MERCHANT` cho header.

### D4. Kiểm tra thu hồi bằng một lệnh MGET

Một `WebFilter` đặt ngay sau bước xác thực trong chuỗi bảo mật gọi `ReactiveStringRedisTemplate.opsForValue().multiGet([auth:blacklist:{jti}, auth:user-revoked:{sub}])`.
- Có giá trị ở khóa thứ nhất: 401.
- Giá trị khóa thứ hai (epoch giây) lớn hơn hoặc bằng `iat` của token: 401 (token cấp trước hoặc đúng lúc khóa). `iat` được so ở độ chính xác giây.
- Lỗi Redis: 503 `SERVICE_UNAVAILABLE` cho route cần đăng nhập (sinh viên chọn A), kèm log cảnh báo. Route công khai không chạm Redis nên không bị ảnh hưởng.
- Định dạng khóa lấy từ `docs/thiet-ke-csdl.md` mục 5.

### D5. Tiền tố đường dẫn (sinh viên chọn B)

URL ngoài là `/api/<tên-service>/...`; cổng cắt hai đoạn đầu (`StripPrefix=2`), service chỉ thấy đường dẫn sạch (ví dụ `/restaurants`). Tiền tố route dùng đúng tên service như kế hoạch quy định. Chi tiết ở [contracts/gateway-http.md](contracts/gateway-http.md).

### D6. Giới hạn tần suất

- `RequestRateLimiter` với Redis, `replenishRate=10`, `burstCapacity=20`, `requestedTokens=1` (sinh viên chọn 10/20). Ngưỡng nằm trong cấu hình mỗi route, đổi không cần sửa mã (FR-029).
- **Khóa đếm:** `KeyResolver` lấy người dùng từ **principal của ngữ cảnh bảo mật** (hoặc thuộc tính của exchange do cổng đặt sau khi xác thực), trả `user:<sub>`; chưa xác thực thì `ip:<địa chỉ nguồn>`. `KeyResolver` **không bao giờ đọc header `X-User-Id`**, vì header này có thể do người gọi giả. Chuỗi bảo mật chạy trước filter của Gateway nên principal đã có khi tới bước giới hạn. Test: gửi `X-User-Id` giả luân phiên không làm đổi khóa đếm, và không né được giới hạn. Bộ đếm nằm trong Redis nên dùng chung giữa các bản sao cổng (FR-030).
- **Sau này khi có Nginx:** cổng chỉ tin `X-Forwarded-For` do Nginx đặt; MUST NOT tin giá trị do bên ngoài gửi. Khi đó cấu hình để cổng chỉ chấp nhận header chuyển tiếp từ địa chỉ của Nginx và Nginx ghi đè (không nối thêm) header này.
- **Không dùng `default-filters`** cho rate limit để route VNPay có thể không áp (D8). Mỗi route khai báo filter của nó.
- **Hạn chế đã biết:** qua Docker Desktop (Windows), địa chỉ nguồn của yêu cầu thường là địa chỉ cổng ảo của Docker, nên mọi yêu cầu chưa đăng nhập từ máy dev chung một bộ đếm `ip:`. Không ảnh hưởng demo một người dùng; ghi lại để load test (tuần 9) dùng người dùng đã đăng nhập hoặc header chuyển tiếp.
- Tài liệu không nói hành vi khi Redis lỗi: phải kiểm thử thực tế (xem mục 3).

### D7. Giới hạn kích thước

Filter `RequestSize` với tham số `maxSize` (kiểu `DataSize`, trả 413). Mặc định của filter là 5 MB nên **mọi route đều khai báo `maxSize` rõ ràng**: `1MB` cho route thường, `10MB` cho route upload giấy tờ. Đường dẫn route upload cụ thể do tính năng nhà hàng chốt; 001 chỉ cung cấp cơ chế và một route mẫu trong test.

### D8. Route công khai và VNPay

Danh sách công khai nằm ở `app.gateway.public-paths` (danh sách mẫu Ant). Plan đặt tạm hai đường VNPay (xem plan.md). Hai route này **không có RequestRateLimiter** nên không bao giờ bị 429 theo địa chỉ. Tính hợp lệ của callback do payment-service kiểm sau này.

**Route công khai bỏ qua `Authorization` hoàn toàn.** Mặc định, khi có bộ xác thực bearer trong chuỗi, một token sai hoặc hết hạn vẫn gây 401 dù đường dẫn đã `permitAll`. Vì vậy đường công khai nằm ở chuỗi bảo mật riêng không có bộ xác thực bearer (xem D17): có token hết hạn, sai chữ ký hay rác vẫn trả như không có token. Cổng cũng không chuyển `Authorization` xuống service (D10).

### D9. Đường quản trị nội bộ

- Cổng đặt `management.server.port` riêng (`8081`, không publish ra ngoài Docker), nên `/actuator/**` của chính cổng không có ở cổng 8080. Docker healthcheck gọi cổng 8081 trong mạng nội bộ.
- Cho service phía sau: luật bảo mật từ chối (403) mọi đường dẫn khớp `/api/*/actuator/**` và `/api/*/actuator`.
- Không có đường công khai nào khác ngoài các đường nêu trong `app.gateway.public-paths`.
- **Kiểm trước xác thực:** `denied-paths` nằm ở chuỗi bảo mật đứng đầu (D17), không có bộ xác thực. Yêu cầu tới đường này luôn 403, có hay không có token, token đúng hay sai.

### D10. WebSocket (STOMP)

- Route dùng URI `lb:ws://<tên-service>` cho đường `/api/notification-service/ws/**` (kèm điều kiện `Header=Upgrade, websocket`).
- **Xác thực lúc bắt tay (sinh viên chọn A):** chỉ trên đường dẫn WebSocket, cổng đọc token từ tham số `access_token` của URL; mọi route khác chỉ nhận header `Authorization: Bearer`. Cùng bộ kiểm tra chữ ký, hạn, thu hồi như yêu cầu thường.
- **Không chuyển token xuống service:** route WebSocket có filter `RemoveRequestParameter=access_token`. **Đã duyệt:** cổng xóa luôn header `Authorization` trước khi chuyển, làm **một chỗ** trong `IdentityHeaderGlobalFilter` (không khai báo tay trên từng route), vì service phía sau không giải mã JWT (constitution III) và không cần token. Test: service giả đọc lại yêu cầu, không thấy `Authorization` lẫn `access_token`.
- **Che token trong log:** cổng chỉ ghi đường dẫn, không ghi chuỗi truy vấn; không bật wiretap. Kiểm chứng bằng test (mục 3, việc 10).
- **Client:** frontend dùng WebSocket thuần với `@stomp/stompjs` (tùy chọn `brokerURL`), **không dùng SockJS**. SockJS mở nhiều đường dẫn phụ (`/info`, `/{server}/{session}/xhr`...) không nằm trong route và chuỗi bảo mật WebSocket. notification-service về sau không bật SockJS.
- Phạm vi: chuyển tiếp và xác thực lúc bắt tay. Kết nối đang mở sau khi token hết hạn không bị ngắt (để tính năng thông báo quyết định).

### D11. Lỗi chung — xem [contracts/gateway-http.md](contracts/gateway-http.md)

Thân JSON: `code`, `message`, `timestamp` (ISO-8601 UTC), `traceId`. Một `ErrorWebExceptionHandler` cho lỗi định tuyến (404/502/503/504), cộng `ServerAuthenticationEntryPoint` (401) và `ServerAccessDeniedHandler` (403) cho lỗi bảo mật.

### D12. Tìm service và sức khỏe

Cổng và mỗi service đăng ký với Eureka bằng `spring.application.name` đúng tên cố định. Route dùng `lb://<tên-service>` (đã có LoadBalancer nhờ Eureka client). Mỗi thành phần có healthcheck trong Compose; `depends_on` dùng `condition: service_healthy`.

### D13. Hạ tầng Docker

- Chỉ publish các cổng: Gateway `127.0.0.1:8080`, Eureka `127.0.0.1:8761`, PostgreSQL `127.0.0.1:5434`, Redis `127.0.0.1:6380`, Kafka `127.0.0.1:9094`, Kafka UI `127.0.0.1:8089`. Các cổng này tránh PostgreSQL cài sẵn (5432), `pg-csdl` (15432) và bộ thí nghiệm cũ (5433, 6379, 9092, 8088).
- Kafka có hai listener: `INTERNAL` (`kafka:19092`) cho container, `HOST` (`localhost:9094`) cho IDE.
- PostgreSQL mount `./database/postgres-init` vào `/docker-entrypoint-initdb.d`; script chỉ chạy lần đầu nên đổi script phải `docker compose down -v`. Volume riêng cho PostgreSQL, Redis, Kafka (FR-005).
- Biến môi trường có giá trị dev mặc định trong `.env.example`; không giá trị thật trong Git (FR-008).

### D14. Dockerfile

Build nhiều giai đoạn: `maven:3-eclipse-temurin-21` build với `mvn -pl <module> -am package -DskipTests`, rồi chép jar sang `eclipse-temurin:21-jre`. Ngữ cảnh build là gốc kho mã vì cần POM cha. Tệp `.dockerignore` ở gốc loại `secrets/`, `.env`, `**/target/` (và `.git`) để khóa và biến môi trường không lọt vào ngữ cảnh build hay lớp image.

**Healthcheck của Eureka và Gateway:** `eclipse-temurin:21-jre` có sẵn cả `curl` và `wget` (đã chạy thử `command -v` ngày 2026-10-29, image digest `sha256:f379560...`). Healthcheck dùng `curl -fsS http://localhost:<cổng quản trị>/actuator/health`. Phải kiểm lại khi ghim tag cụ thể (mục 3, việc 11).

### D15. Mã truy vết

Header `X-Correlation-Id`. Cổng sinh UUID khi yêu cầu thiếu hoặc không phải UUID, chuyển cho service phía sau và đặt lại trong phản hồi. Vì MDC trong luồng reactive dễ mất giá trị, log truy cập của cổng ghi `correlationId` tường minh trong thông điệp. Tracing phân tán (Zipkin) thuộc mức Should, ngoài phạm vi.

### D16. Service giả để kiểm thử (yêu cầu của sinh viên)

Controller giả (đọc lại header, trả cố định, chậm có chủ ý, trả mã lỗi tùy ý) nằm trong `api-gateway/src/test`. Nó khởi động cùng ngữ cảnh test trên cổng ngẫu nhiên. Route test trỏ tới nó bằng `http://localhost:{port}`, còn `lb://` được kiểm bằng discovery tĩnh trong profile test. Không có module Maven hay hình ảnh Docker cho service giả.

### D17. Các chuỗi bảo mật và CORS

Cổng dùng nhiều `SecurityWebFilterChain`, mỗi chuỗi có `securityMatcher` riêng, xếp theo thứ tự ưu tiên:

| Thứ tự | Phạm vi | Bộ xác thực bearer | Kết quả |
|--------|---------|--------------------|---------|
| 1 | `app.gateway.denied-paths` | không | luôn 403 (trước mọi xác thực) |
| 2 | `app.gateway.public-paths` | không | `permitAll`, bỏ qua `Authorization` |
| 3 | `app.gateway.ws-token-paths` | có; nhận `access_token` trên URL, hoặc header | cần đăng nhập |
| 4 | còn lại | có; chỉ header `Authorization` | cần đăng nhập, theo `role-rules` |

Chuỗi 3 và 4 dùng chung bộ giải mã JWT và `WebFilter` kiểm tra thu hồi (D4).

**Thứ tự filter:** `CorrelationIdWebFilter` (`HIGHEST_PRECEDENCE`) → `CorsWebFilter` (`HIGHEST_PRECEDENCE + 1`) → các chuỗi bảo mật. Mã truy vết đứng đầu nên phản hồi preflight và lỗi CORS cũng có `X-Correlation-Id`. CORS đứng trước bảo mật nên preflight `OPTIONS` không bao giờ nhận 401/403 từ xác thực.

**Đường không tồn tại:** chuỗi cuối yêu cầu xác thực cho mọi đường không công khai, nên yêu cầu chưa xác thực tới đường không tồn tại nhận 401; 404 chỉ cho yêu cầu đã xác thực. Hệ quả: bên ngoài không dò được đường nào có thật. Header lộ cho trình duyệt (`exposed-headers`): `X-Correlation-Id`, `X-RateLimit-Remaining`, `X-RateLimit-Replenish-Rate`, `X-RateLimit-Burst-Capacity`, `X-RateLimit-Requested-Tokens`.

## 3. Việc phải kiểm chứng khi làm (không được đoán)


1. Tên thuộc tính cấu hình timeout kết nối/phản hồi của HTTP client trong Gateway WebFlux bản 2025.1.x (tiền tố `spring.cloud.gateway.server.webflux...`). **Đã kiểm chứng 2026-10-29** từ `META-INF/spring-configuration-metadata.json` trong `spring-cloud-gateway-server-webflux-5.0.4.jar` (Spring Cloud 2025.1.4) và bằng test: `spring.cloud.gateway.server.webflux.httpclient.connect-timeout` (kiểu `Integer`, mili giây) và `...httpclient.response-timeout` (kiểu `Duration`), không có giá trị mặc định. Giá trị đã chọn: kết nối 2000 ms, phản hồi 10 s (số cụ thể chưa được chốt trong spec; đổi ở `application.yml`). Vượt hạn phản hồi cho 504 `GATEWAY_TIMEOUT` (`DownstreamFailureTest`, hạn rút xuống 1 s bằng `@TestPropertySource`).
2. `RequestSize` đo `Content-Length` hay đo thân; hành vi với yêu cầu chunked. Viết test cho cả hai trường hợp, nếu chunked lọt thì ghi lại giới hạn đã biết. **Đã kiểm chứng 2026-10-31** bằng `RequestSizeTest` (Gateway 5.0.4): `RequestSize` chỉ đọc header `Content-Length`. Thân có `Content-Length` vượt giới hạn → 413 (2MB tới route 1MB; 11MB tới route 10MB); 10MB tới route upload 10MB → 200. **Thân chunked (không có `Content-Length`) KHÔNG bị giới hạn**: 2MB chunked tới route 1MB vẫn tới service (service giả nhận `Transfer-Encoding: chunked`). Đây là hạn chế đã biết (mục 4); test khẳng định đúng hành vi đó.
3. Hành vi `RequestRateLimiter` khi Redis lỗi (chặn hay cho qua). Viết test và ghi kết quả vào tài liệu. **Đã kiểm chứng 2026-10-31** bằng `RedisFailureRateLimitTest` (Gateway 5.0.4): khi Redis không trả lời, `RequestRateLimiter` **cho qua** (fail-open), không trả lỗi: phản hồi 200 từ service, header `X-RateLimit-Remaining: -1`, chậm thêm khoảng 500–600 ms (timeout Redis) cho mỗi yêu cầu. Trên route cần đăng nhập, kiểm tra thu hồi (cần Redis) chạy trước nên kết quả là 503 chứ không phải cho qua. Tức là khi Redis chết, giới hạn tần suất tạm thời không có tác dụng ở route công khai có giới hạn; route VNPay vốn không giới hạn.
4. Tên thuộc tính khai báo discovery tĩnh (`SimpleDiscoveryClient`) cho profile test. **Đã kiểm chứng 2026-10-29** từ `spring-cloud-commons-5.0.4.jar` và bằng test: `spring.cloud.discovery.client.simple.instances.<tên-service>[0].uri` (kiểu `Map<String, List<InstanceProperties>>`; trường `uri`, `host`, `port`, `secure`, `metadata`). Khi `eureka.client.enabled=false`, `lb://<tên>` tìm được instance này; tên không có instance cho 503 `SERVICE_UNAVAILABLE`. Cổng service giả chọn lúc chạy nên các thuộc tính này đặt bằng `@DynamicPropertySource` trong `GatewayIntegrationTest`, không đặt trong `application-test.yml`. **Lưu ý:** danh sách `routes` ở tệp profile hoặc `@TestPropertySource` thay thế cả danh sách của `application.yml`, nên profile test không khai báo route.
5. Cách cho `ServerBearerTokenAuthenticationConverter` đọc tham số `access_token` chỉ cho một đường dẫn (tra Javadoc Spring Security 7.1.x; không dựa vào trí nhớ). **Đã tra 2026-10-31** bằng `javap` trên `spring-security-oauth2-resource-server-7.1.2.jar`: lớp `org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter` (implements `ServerAuthenticationConverter`) có `setAllowUriQueryParameter(boolean)`, `setBearerTokenHeaderName(String)`, `setAllowFormEncodedBodyParameter(boolean)`; mặc định không đọc `access_token` trên URL. Cách giới hạn theo đường dẫn: chỉ chuỗi `SecurityWebFilterChain` của `ws-token-paths` dùng một bộ chuyển đổi đã `setAllowUriQueryParameter(true)`; các chuỗi khác dùng bộ mặc định chỉ nhận header. **Hành vi thật, kiểm bằng `WebSocketHandshakeTest` 2026-10-31:** (a) `GET /api/notification-service/ws?access_token=<JWT hợp lệ>` bắt tay thành công; thiếu token, token sai/hết hạn hoặc đã thu hồi → 401 lỗi chuẩn. (b) Chỉ header `Authorization: Bearer` ở đường WebSocket cũng được nhận. (c) **Gửi cả header lẫn tham số → 401** (bộ chuyển đổi coi là hai token). (d) Tham số bị bỏ qua với phương thức khác GET (POST có `?access_token=` vẫn 401). (e) Ở đường không thuộc `ws-token-paths` tham số bị bỏ qua hoàn toàn: `GET /api/order-service/ping?access_token=<JWT hợp lệ>` không có header → 401. (f) **Rò token qua log DEBUG đã tìm thấy và sửa:** `RoutePredicateHandlerMapping` (DEBUG) ghi nguyên URL của yêu cầu, gồm `?access_token=`. Cách sửa: `AccessTokenQueryStripWebFilter` (order -90, ngay sau `WebFilterChainProxy` -100) gỡ tham số khỏi URL của mọi route (bản đầu chỉ đường WebSocket; mở rộng theo yêu cầu của sinh viên 2026-10-31, có test) trước khi định tuyến; `RemoveRequestParameter=access_token` ở route WebSocket giữ làm lớp thứ hai. `TokenLogLeakTest` (DEBUG cho gateway, reactor.netty, Spring Security) xác nhận không còn dòng log của gateway chứa token; log của chính client HTTP/WebSocket trong JVM test bị loại khỏi phép kiểm vì nó phải ghi URL mà test gọi. (g) Reactor Netty server đóng kết nối sau khi từ chối yêu cầu có `Upgrade: websocket`; client dùng lại kết nối đó nhận `Connection prematurely closed`. Trình duyệt không bị ảnh hưởng (mỗi lần bắt tay là một kết nối); test dùng kết nối mới cho mỗi yêu cầu.
6. Điều kiện route `Header=Upgrade, websocket` cùng URI `lb:ws://` hoạt động với STOMP thật (thử bằng một endpoint WebSocket giả trong test). **Đã kiểm chứng 2026-10-31** (`WebSocketHandshakeTest`, `CredentialForwardingTest`): route `Path=/api/notification-service/ws/**` + `Header=Upgrade, websocket` + `lb:ws://notification-service` + `StripPrefix=2` bắt tay được tới `MockWebSocketHandler` ở `/ws`; khung `CONNECT` nhận lại `CONNECTED`; service giả nhận `X-User-Id`, `X-User-Roles`, không có `Authorization` và không có `access_token`. Route WebSocket phải đứng trước route thường của `notification-service`.
7. Có `openssl` trong Git for Windows để `gen-dev-keys.ps1` dùng; nếu không, dùng giải pháp khác. **Đã kiểm chứng 2026-10-29:** `openssl` có sẵn (trong PATH: `D:\Anaconda\Library\bin\openssl.exe`; Git for Windows cũng có ở `C:\Program Files\Git\usr\bin`); `gen-dev-keys.ps1` chạy được, khóa công khai dạng `BEGIN PUBLIC KEY`, khóa bí mật PKCS#8 `BEGIN PRIVATE KEY`.
8. Tag cố định của `ghcr.io/kafbat/kafka-ui`. **Đã chọn 2026-10-29:** `v1.5.0` (bản ổn định mới nhất, phát hành 2026-04-20, nguồn: GitHub Releases của kafbat/kafka-ui; tag tồn tại trên ghcr.io). Image có `wget`, không có `curl`; healthcheck dùng `wget` gọi `/actuator/health`.
9. Tải Maven Wrapper (`mvnw`, `.mvn/`) từ gói do start.spring.io sinh vì máy chưa cài `mvn`.
10. **Test che token:** gửi yêu cầu có token trong `Authorization` và trong `?access_token=`, thu toàn bộ log của cổng (log truy cập Netty, log DEBUG của `org.springframework.cloud.gateway`, log lỗi và thông điệp trong thân phản hồi lỗi); khẳng định không dòng nào chứa chuỗi token. Chạy cả khi tăng log lên DEBUG cho `org.springframework.cloud.gateway` và `reactor.netty`. **Đã kiểm chứng 2026-10-31** bằng `TokenLogLeakTest` (xem việc 5, mục f): tìm thấy và sửa một chỗ rò ở log DEBUG của `RoutePredicateHandlerMapping`.
11. Ghim tag cụ thể cho image runtime rồi kiểm lại `curl`/`wget` có trong tag đó (hiện mới kiểm `eclipse-temurin:21-jre`).
12. Tên chính xác của filter `RemoveRequestParameter` trong Gateway WebFlux 2025.1.x và cách khai báo (tra tài liệu WebFlux). Việc xóa `Authorization` không cần filter của route. **Đã tra 2026-10-31** bằng `javap` trên `spring-cloud-gateway-server-webflux-5.0.4.jar`: có `RemoveRequestParameterGatewayFilterFactory` và `RemoveRequestHeaderGatewayFilterFactory`, cùng dùng `AbstractGatewayFilterFactory.NameConfig` (một trường `name`), nên khai báo dạng rút gọn `RemoveRequestParameter=access_token` và `RemoveRequestHeader=Authorization`. Dự án chỉ dùng `RemoveRequestParameter=access_token` ở route WebSocket (T060); `Authorization` và `X-User-*` xóa trong `IdentityHeaderGlobalFilter` (T058) để áp cho mọi route, kể cả route công khai. Predicate `Header=Upgrade, websocket` là `HeaderRoutePredicateFactory` (hai trường `header`, `regexp`).
13. Test thứ tự chuỗi bảo mật: (a) token hết hạn gửi tới route công khai ⇒ không 401; (b) `denied-paths` không có token ⇒ 403 (không phải 401); (c) preflight `OPTIONS` tới route cần đăng nhập ⇒ không 401/403, có `Access-Control-Allow-*` và có `X-Correlation-Id`; (d) header `X-Correlation-Id`, `X-RateLimit-*` có trong `Access-Control-Expose-Headers`. **Đã kiểm chứng 2026-10-31** bằng `SecurityChainOrderTest`: (a) đến (d) đều đạt. Thêm: chuỗi `/actuator/health` chỉ áp trên cổng quản trị nhận biết bằng `WebServerApplicationContext.hasServerNamespace(context, "management")`; ở cổng 8080 đường này vẫn 401 (không token) hoặc 404 (có token).
14. Tên thuộc tính `spring.data.redis.timeout` và `spring.data.redis.connect-timeout` (đặt khoảng 500ms để Redis dừng thì cổng trả 503 nhanh) trong Spring Boot 4.1.x. **Đã kiểm chứng 2026-10-29** từ `spring-configuration-metadata.json` trong `spring-boot-data-redis-4.1.2.jar`: `spring.data.redis.timeout` và `spring.data.redis.connect-timeout` (kiểu `Duration`, không có mặc định); `management.server.port` (kiểu `Integer`) trong `spring-boot-actuator-autoconfigure-4.1.2.jar`.
15. Test `KeyResolver`: gửi `X-User-Id` giả khác nhau từ cùng một người dùng đã xác thực thì dùng chung một bộ đếm; gửi từ người chưa đăng nhập thì khóa vẫn là `ip:`. **Đã kiểm chứng 2026-10-31** bằng `KeyResolverTest`: 60 yêu cầu có `X-User-Id` giả khác nhau từ cùng một người dùng dùng chung một bộ đếm (có 429; Redis chỉ có hai khóa của người dùng đó); người chưa đăng nhập vào route công khai có giới hạn → khóa `ip:<địa chỉ>`, giá trị `X-User-Id` giả không xuất hiện trong khóa. **Phát hiện:** Gateway 5.0.4 ghép mã route vào khóa Redis: `request_rate_limiter.{<mã-route>.user:<sub>}.tokens` và `.timestamp`, nên mỗi route có bộ đếm riêng cho mỗi người dùng (xem mục 4).

## 4. Hạn chế đã biết

- **Lệch đồng hồ khi kiểm `exp`:** cổng chấp nhận độ lệch mặc định của Spring Security khi kiểm hạn token. Lệch lớn hơn có thể gây 401 sai hoặc cho qua token vừa hết hạn. **Giá trị thật (đo 2026-11-07 trên gateway chạy trong Compose):** 60 giây; token hết hạn 55 giây trước vẫn qua, 65 giây trước bị 401. Không xử lý thêm ở tính năng này.
- **Địa chỉ nguồn qua Docker Desktop:** xem D6; bộ đếm theo `ip:` có thể chung cho mọi yêu cầu chưa đăng nhập từ máy dev.
- **WebSocket đang mở:** chỉ kiểm tra lúc bắt tay (D10).
- **Giới hạn tần suất theo từng route:** khóa Redis của `RequestRateLimiter` có kèm mã route (`{order-service.user:<sub>}`), nên 10 yêu cầu/giây, dồn tối đa 20, tính riêng cho mỗi cặp (người dùng, route), không phải tổng trên mọi route. Phù hợp FR-029 (ngưỡng theo nhóm route) nhưng một người dùng gọi rải nhiều route có thể vượt 10 yêu cầu/giây tổng cộng. Muốn một bộ đếm chung cần thay `RedisRateLimiter`; chưa làm. **Sinh viên chấp nhận (2026-11-06):** spec đã sửa thành "mỗi người dùng trên mỗi nhóm route" (US4, FR-028, FR-029).
- **Thân chunked không bị `RequestSize` giới hạn:** xem mục 3 việc 2. Yêu cầu chunked vượt giới hạn route vẫn tới service. **Sinh viên chấp nhận (2026-11-06):** FR-031 đo bằng `Content-Length`; Nginx giới hạn thân chunked ở lớp ngoài ở tuần 11 (`client_max_body_size 1m` cho `/api`, `10m` cho đường tải giấy tờ); mỗi service về sau đặt giới hạn riêng của framework (ví dụ giới hạn bộ giải mã Spring).
- **Bộ đếm hồi token theo giây nguyên:** script `request_rate_limiter.lua` của Gateway 5.0.4 nhận thời điểm tính bằng epoch **giây**, nên token hồi theo bước nguyên 10 (`replenishRate × số giây`) mỗi lần qua ranh giới giây, không hồi liên tục. Một đợt dồn ngắn có thể qua tối đa `20 + 10 × (số ranh giới giây đi qua)` yêu cầu, tức tới 30 trong một đợt dưới 1 giây. Phát hiện 2026-11-06 khi `RateLimitTest` chập chờn ở `mvnw verify` (30 yêu cầu qua, chặn trên cũ 24); đã sửa chặn trên trong test. Không đổi hành vi cổng.
- **Khi Redis dừng:** giới hạn tần suất cho qua (fail-open) ở route công khai có giới hạn; route cần đăng nhập trả 503 (mục 3 việc 3). Route công khai có giới hạn chậm thêm khoảng 0,5 giây mỗi yêu cầu (chờ hết thời hạn 500 ms) và không có giới hạn tần suất trong lúc đó.
- **Đường dẫn VNPay ở hai nơi:** route `payment-service-vnpay` và `app.gateway.public-paths`; sửa cả hai khi tính năng thanh toán chốt đường dẫn (contracts/gateway-http.md mục 5).
