# Implementation Plan: Nhà hàng đối tác (hồ sơ và kiểm duyệt)

**Branch**: `004-nha-hang` | **Date**: 2026-11-22 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/004-nha-hang/spec.md` (đã làm rõ hai lượt ngày 2026-11-22).

## Summary

Tạo module `restaurant-service` (service nghiệp vụ thứ hai, module Maven thứ tư của dự án cha) cung cấp mười sáu thao tác: danh sách 12 loại hình (công khai); chủ quán nộp hồ sơ một lần (thông tin, 1–2 loại hình, hai tệp giấy tờ), xem hồ sơ, sửa thông tin và loại hình, gửi lại hồ sơ bị từ chối, nộp giấy tờ (thay giấy hoặc giấy mới của quán đã duyệt), tải tệp giấy tờ của mình, bật hoặc tạm ngưng nhận đơn; Admin xem hàng chờ, xem quán đã duyệt có giấy mới chờ, xem chi tiết, tải tệp, duyệt hoặc từ chối từng giấy, duyệt hoặc từ chối cả hồ sơ. Dữ liệu dùng đúng bảng của `database/restaurant-service/V1` và `V2` (**không migration mới**): `cuisine_types`, `restaurants`, `restaurant_cuisines`, `restaurant_documents`, `outbox_events`. Duyệt và từ chối hồ sơ ghi `RestaurantApproved` / `RestaurantRejected` vào `outbox_events` cùng giao dịch; chưa có job phát Kafka.

Điểm kỹ thuật chính (chi tiết ở [research.md](research.md)):

1. **Tệp giấy tờ**: kiểm loại theo dấu hiệu đầu tệp (tự viết, không thêm thư viện, D1); kiểm hợp lệ (chữ → kích thước → loại → đã có nhà hàng) trước khi ghi gì, rồi ghi tệp bằng `.part` và đổi tên nguyên tử, sau đó giao dịch DB (ràng buộc duy nhất `uq_restaurants_owner` là lưới chốt khi đồng thời), và bù trừ (xóa tệp) khi hỏng, nên không còn tệp mồ côi với mọi lỗi ứng dụng bắt được (D2, SC-003); tên lưu `<UUID>.<đuôi>` do hệ thống sinh, trong đó **đuôi lấy từ loại nội dung đã xác định bằng nội dung thật** (`application/pdf` → `pdf`, `image/jpeg` → `jpg`, `image/png` → `png`), không bao giờ từ tên hay đuôi tệp người dùng đặt (FR-011); `file_url` chỉ chứa khóa tương đối; tải về với `attachment`, `nosniff`, CSP `sandbox`, `no-store` (D11); tệp mất khỏi kho trả `500 DOCUMENT_FILE_MISSING` (D12); từng tệp tối đa 10 MiB do mã kiểm, vòng ngoài multipart 21 MiB (D8).
2. **Đồng thời**: khóa dòng `restaurants` (`FOR UPDATE`) cho mọi thao tác chạm hồ sơ hoặc giấy tờ, cộng `@Version` và số `version` do client gửi; không `V3` (D9). Giấy tờ không có cột `version` nên bất biến "một giấy chờ, một giấy hợp lệ mỗi loại" do mã giữ dưới khóa.
3. **Phân quyền hai lớp**: Gateway (luật vai trò, đường công khai chính xác) và service tự kiểm lại `X-User-Id`, `X-User-Roles`, không dùng `spring-boot-starter-security` (D13).
4. **Gateway** (chỉ cấu hình, không đổi mã Java): một đường công khai, một route tải tệp 21 MiB đứng trước route `restaurant-service` hiện có, ba mục `role-rules`, hai vai trò (`MERCHANT`, `ADMIN`), test mới ([contracts/gateway-delta.md](contracts/gateway-delta.md)).
5. **Sự kiện**: payload và khóa message ở [contracts/restaurant-events.md](contracts/restaurant-events.md).

## Technical Context

**Language/Version**: Java 21; Spring Boot 4.1.2; Spring Cloud 2025.1.4 (đã có ở POM cha, ghi ở `docs/phien-ban-cong-nghe.md`). Phiên bản thư viện còn lại do BOM quản lý, ghi lại sau khi chạy `dependency:tree` (task bắt buộc, mục 6 của `docs/phien-ban-cong-nghe.md`).

**Primary Dependencies** (cùng tên artifact với identity-service đã chạy ở 002, bỏ các phần Redis và bảo mật; xem research.md D15): `spring-boot-starter-webmvc`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-starter-flyway` + `flyway-database-postgresql`, `postgresql` (runtime), `spring-boot-starter-actuator`, `spring-cloud-starter-netflix-eureka-client`. **Không thư viện mới**: kiểm loại tệp tự viết (D1, đã duyệt: tự kiểm dấu hiệu đầu tệp; Apache Tika 4.2.0 là phương án đã loại); không Redis, Kafka, OpenFeign, `spring-boot-starter-security`.

**Storage**: PostgreSQL 16, database `restaurant_db`, tài khoản `restaurant_svc` (đã có ở `database/postgres-init`); Flyway chạy `V1`, `V2` từ `database/restaurant-service/` (Maven chép vào `db/migration` lúc build, không nhân đôi tệp trong Git); Hibernate `ddl-auto=validate`. Kho tệp giấy tờ: thư mục `RESTAURANT_DOCUMENTS_DIR` (Docker volume `restaurant_documents` khi chạy trong container).

**Testing**: JUnit Jupiter 6, Mockito, AssertJ, `spring-boot-starter-*-test`, Testcontainers (`postgres:16`), MockMvc; test `api-gateway` giữ cách làm hiện có (Testcontainers Redis, service giả). Kịch bản đầu-cuối qua Gateway thật: `scripts/smoke-004.ps1`.

**Target Platform**: Chạy từ IDE/`mvnw` trên Windows (VM option `-Duser.timezone=UTC`), hoặc trong Docker Compose (profile `gateway`, không publish cổng).

**Project Type**: Web service (microservice), module Maven con của dự án cha; không có frontend ở tính năng này.

**Performance Goals**: Nộp hồ sơ với hai tệp 5 MiB dưới 5 giây (SC-001); danh sách loại hình dưới 1 giây (SC-010); các thao tác còn lại dưới 1 giây ở điều kiện bình thường trên máy dev.

**Constraints**: Không sửa `V1`, `V2`; không `V3` (nếu cần phải hỏi bạn trước, xem D9 phương án B). Không đọc database service khác; không gọi identity-service. Service không giải mã JWT. Không RestTemplate/WebClient (không dùng HTTP client nào). Không mở cổng ra ngoài mạng Docker. Không ghi nội dung tệp, đường dẫn nội bộ hay thân yêu cầu vào log. Tên tệp lưu không chứa tên người dùng đặt.

**Scale/Scope**: Đồ án một người; vài chục nhà hàng demo. Mười sáu endpoint; năm bảng được dùng (`cuisine_types` đọc; `restaurants`, `restaurant_cuisines`, `restaurant_documents` đọc và ghi; `outbox_events` chỉ ghi).

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Nguyên tắc | Đánh giá | Ghi chú |
|---|-----------|----------|---------|
| I | Ranh giới service và dữ liệu riêng | Đạt | Module đúng tên `restaurant-service`; chỉ kết nối `restaurant_db` bằng `restaurant_svc`; `owner_id`, `reviewed_by` chỉ là `Long` (tham chiếu logic), không khóa ngoại và không gọi identity-service. |
| II | Sự kiện cho ghi, REST cho đọc | Đạt | `RestaurantApproved`/`RestaurantRejected` ghi vào `outbox_events` cùng giao dịch (Transactional Outbox). Chưa phát Kafka và chưa có consumer nên Idempotent Consumer chưa áp dụng (như 002). Không có HTTP client nào. |
| III | Xác thực tập trung tại API Gateway | Đạt | Service không giải mã JWT, chỉ đọc `X-User-Id` và `X-User-Roles`; cổng 8084 và 8085 không publish ra ngoài Docker. Không có bí mật mới (không khóa, không mật khẩu ngoài mật khẩu dev theo mẫu `<service>_dev_pwd` qua biến môi trường). Thay đổi Gateway chỉ là cấu hình (đường công khai, luật vai trò, route tải tệp). |
| IV | Schema do Flyway quản lý | Đạt | Dùng nguyên `V1`, `V2`; không `V3`; `ddl-auto=validate`. Tiền `BIGINT` (`deliveryFee` là `long`), thời gian `TIMESTAMPTZ` (`Instant`), trạng thái `VARCHAR + CHECK` map `@Enumerated(EnumType.STRING)`. Đối chiếu từng yêu cầu với SQL ở `data-model.md` mục 2: không có mâu thuẫn. |
| V | Spec-Driven, từng bước có duyệt | Đạt | Plan dừng để duyệt; không viết mã và không chạy `tasks` trước khi bạn duyệt. Không làm Should/Could: loại trừ ảnh quán, mô tả, giờ mở cửa, thực đơn, job outbox, thông báo, giao diện. |
| VI | Hỏi, không đoán | Đạt, mọi điểm đã được duyệt | Mọi quyết định lớn (thư viện kiểm tệp, thứ tự ghi tệp, cách chỉnh Gateway, cổng, nhân bản mã lỗi, sửa Dockerfile cũ, khóa) được nêu phương án và hệ quả ở research.md mục 1 và **đã được sinh viên duyệt ngày 2026-11-22** (không tự chọn thay). Phiên bản: chỉ dùng phiên bản đã có ở `docs/phien-ban-cong-nghe.md`; Apache Tika 4.2.0 chỉ nêu ở D1 (nguồn: trang tải chính thức), chưa dùng. Không đụng quyết định treo nào (đã chốt hết ngày 2026-10-28). |

Kết quả sau Phase 1: không có vi phạm; các quyết định đã được sinh viên duyệt ngày 2026-11-22, liệt kê ở mục "Quyết định đã duyệt" dưới đây.

## Quyết định đã duyệt (2026-11-22)

Chi tiết phương án và hệ quả ở [research.md](research.md) mục 1. Sinh viên chốt theo đề xuất D1, D2, D3, D5, D7, D9, D10, D11, D12 và đồng ý D6, D18.

| Mã | Quyết định đã chốt | Phương án đã loại |
|----|--------------------|-------------------|
| D1 | Kiểm loại tệp bằng nội dung: tự kiểm dấu hiệu đầu tệp (PDF `%PDF-`, JPEG `FF D8 FF`, PNG 8 byte `89 50 4E 47 0D 0A 1A 0A`), không thêm thư viện | Apache Tika `tika-core` 4.2.0; API JDK |
| D2 | Ghi tệp trước (`.part` rồi đổi tên nguyên tử), giao dịch DB, bù trừ xóa tệp khi hỏng | Thư mục tạm + đổi tên sau commit; job quét |
| D3 | Một route riêng 21 MiB cho hai đường `POST` tải tệp, đứng trước route chung 1 MiB | Hai route; nới route chung lên 21 MiB |
| D5 | Chép `ApiError`, `ApiException`, `ErrorCode`, `FieldError`, `GlobalExceptionHandler` sang gói `web` của restaurant-service | Tách module `common` |
| D6 | Thêm đúng một dòng `COPY restaurant-service/pom.xml restaurant-service/` vào `Dockerfile` của `api-gateway`, `discovery-server`, `identity-service`; không đổi gì khác trong identity-service (chi tiết ở mục "Thay đổi build ở ba Dockerfile hiện có" dưới đây) | Không đưa module vào POM cha |
| D7 | Cổng 8084 (API) và 8085 (quản trị), không publish | |
| D9 | Khóa dòng `restaurants` + `@Version` + `version` do client gửi; không `V3` | `V3` với chỉ mục duy nhất một phần |
| D10 | Nộp hồ sơ bằng `multipart` với trường phẳng | Một phần JSON + hai tệp |
| D11 | Tải tệp về: `attachment`, `nosniff`, CSP `sandbox`, `no-store` | `inline` |
| D12 | Tệp mất khỏi kho: `500 DOCUMENT_FILE_MISSING`, không lộ đường dẫn | `404` |
| D18 | Năm điểm diễn giải spec; đã đưa vào spec: FR-007, FR-014a (định nghĩa giấy hiện hành), FR-014b (bất biến), FR-019, FR-022, FR-027, FR-042 | |

Hai điều chỉnh so với mô tả đầu vào, đã ghi ở [research.md](research.md) mục 0: (1) giới hạn hiện tại của Gateway là **1 MiB** (2 MiB là thân thử trong test), và route `restaurant-service` **đã có** nên chỉ thêm route tải tệp; (2) ghi chú "việc còn mở của tính năng 003" về tự sửa `roles` không có trong tài liệu hiện có, nhưng plan vẫn có cách kiểm (D13, quickstart mục "Bảo mật").

### Tên tệp lưu và đuôi tên tệp (FR-011)

Tên tệp lưu trong kho là `<UUID>.<đuôi>`. `<UUID>` do hệ thống sinh. `<đuôi>` được suy ra **chỉ** từ loại nội dung mà `FileTypeDetector` xác định bằng dấu hiệu đầu tệp, qua bảng cố định:

| Loại nội dung đã xác định | Đuôi |
|---------------------------|------|
| `application/pdf` | `pdf` |
| `image/jpeg` | `jpg` |
| `image/png` | `png` |

Tên tệp và đuôi tệp người dùng đặt không bao giờ được dùng để chọn đuôi hay bất kỳ phần nào của tên lưu; chúng chỉ còn trong cột `file_name` (đã làm sạch, ≤ 255 ký tự) để hiển thị. Ví dụ: tệp `anh.exe` có nội dung PNG hợp lệ được lưu `<UUID>.png`; tệp `a.pdf` có nội dung là chữ bị từ chối (FR-010). Test: `FileTypeDetectorTest` kiểm bảng ánh xạ; `DocumentStorageTest` kiểm tên lưu không chứa bất kỳ ký tự nào của tên gốc và đuôi đúng theo loại nội dung.

### Thay đổi build ở ba Dockerfile hiện có (D6, đã duyệt)

Thêm `restaurant-service` vào `<modules>` của POM cha buộc ba Dockerfile cũ phải chép POM của module mới (xem chú thích sẵn trong từng tệp). Thay đổi là **đúng một dòng**, không đổi gì khác:

| Tệp | Dòng thêm | Vị trí |
|-----|-----------|--------|
| `api-gateway/Dockerfile` | `COPY restaurant-service/pom.xml restaurant-service/` | ngay sau `COPY identity-service/pom.xml identity-service/` |
| `discovery-server/Dockerfile` | `COPY restaurant-service/pom.xml restaurant-service/` | ngay sau `COPY identity-service/pom.xml identity-service/` |
| `identity-service/Dockerfile` | `COPY restaurant-service/pom.xml restaurant-service/` | ngay sau `COPY identity-service/pom.xml identity-service/` |

Đây là sửa hạ tầng build, không đổi mã, cấu hình, hành vi hay tầng chạy của identity-service. Đây là ngoại lệ duy nhất đối với ràng buộc "mọi thay đổi ở identity-service là ngoài phạm vi", đã được sinh viên duyệt. Dockerfile của `restaurant-service` (tệp mới) chép POM của cả bốn module khác.

## Project Structure

### Documentation (this feature)

```text
specs/004-nha-hang/
├── plan.md              # File này
├── research.md          # Phase 0: đối chiếu mã thật, quyết định đã duyệt, quyết định kỹ thuật
├── data-model.md        # Phase 1: đối chiếu yêu cầu với SQL, entity, giấy hiện hành, vòng đời, khóa
├── quickstart.md        # Phase 1: chạy và kiểm từng user story, smoke
├── contracts/
│   ├── restaurant-api.md      # 16 thao tác HTTP, hình dạng dữ liệu, bảng mã lỗi
│   ├── gateway-delta.md       # đường công khai, route tải tệp, luật vai trò, test của api-gateway
│   └── restaurant-events.md   # RestaurantApproved, RestaurantRejected (outbox)
├── checklists/requirements.md
└── tasks.md             # Phase 2 (/speckit-tasks, KHÔNG tạo ở bước này)
```

### Source Code (repository root)

```text
pom.xml                                   # thêm <module>restaurant-service</module>
restaurant-service/                       # MODULE MỚI
├── Dockerfile                            # theo identity-service; tạo /data/restaurant-documents thuộc user app
├── pom.xml                               # <resources> chép database/restaurant-service/V*.sql vào db/migration; surefire -Duser.timezone=UTC
└── src/
    ├── main/
    │   ├── java/vn/giaodoan/restaurant/
    │   │   ├── RestaurantServiceApplication.java
    │   │   ├── config/        # DocumentProperties (@ConfigurationProperties "app.documents"), cấu hình bean dùng chung
    │   │   ├── cuisine/       # CuisineType, CuisineTypeRepository, CuisineTypeController, CuisineTypeResponse
    │   │   ├── restaurant/    # Restaurant, ApprovalStatus, OperatingStatus, RestaurantCuisine(+id), repositories,
    │   │   │                  # MerchantRestaurantController/Service, RestaurantView, InputNormalizer (điện thoại, tên),
    │   │   │                  # yêu cầu nhập (SubmitForm, UpdateRequest, ResubmitRequest, OperatingStatusRequest)
    │   │   ├── document/      # RestaurantDocument, DocumentType, DocumentStatus, repository,
    │   │   │                  # DocumentRules (giấy hiện hành, bất biến), DocumentUploadService, DocumentUploadWriter, DocumentDownloadService, DocumentView
    │   │   ├── storage/       # FileTypeDetector (dấu hiệu đầu tệp), DocumentStorage (.part → đổi tên nguyên tử,
    │   │   │                  # xóa bù trừ, mở đọc an toàn), StoredFile
    │   │   ├── admin/         # AdminRestaurantController, AdminReviewService, ReviewRequest, PendingRestaurantItem, ...
    │   │   ├── outbox/        # OutboxEvent (Persistable<UUID>), OutboxEventRepository, OutboxStatus, payload records
    │   │   ├── security/      # CurrentUser, CurrentUserResolver, RoleInterceptor (MERCHANT cho /restaurants/me/**, ADMIN cho /admin/**)
    │   │   └── web/           # ApiError, ApiException, ErrorCode, FieldError, GlobalExceptionHandler (chép từ identity-service)
    │   └── resources/application.yml           # cổng 8084/8085, datasource, multipart 21MB, app.documents.*, Eureka prefer-ip-address
    └── test/
        ├── java/vn/giaodoan/restaurant/        # xem "Chiến lược kiểm thử" dưới đây
        └── resources/application-test.yml      # Eureka tắt; các giá trị động do lớp cơ sở đặt

api-gateway/
├── src/main/resources/application.yml          # +1 đường công khai, +1 route tải tệp, role-rules (3 luật)
├── src/test/resources/application-test.yml     # +1 đường công khai (danh sách bị thay thế)
└── src/test/java/vn/giaodoan/gateway/
    ├── security/RestaurantRoutesTest.java      # MỚI: công khai, luật vai trò, header giả
    ├── ratelimit/RestaurantUploadRouteTest.java# MỚI: 20 MiB qua, đúng 21 MiB qua, 21 MiB + 1 byte và 22 MiB 413, đường khác vẫn 1 MiB
    ├── security/JwtAuthenticationTest.java     # +1 ca: sửa payload JWT → 401
    └── mockservice/MockDownstreamController.java # +các đường /cuisine-types, /restaurants/**, /admin/**, nhận POST đếm byte

api-gateway/Dockerfile, discovery-server/Dockerfile, identity-service/Dockerfile   # +1 dòng COPY restaurant-service/pom.xml mỗi tệp (D6, đã duyệt; không đổi gì khác)
docker-compose.yml        # service restaurant-service (profile gateway, không publish cổng, volume restaurant_documents, healthcheck 8085)
.env.example              # RESTAURANT_DB_URL, RESTAURANT_DB_PASSWORD, RESTAURANT_DOCUMENTS_DIR
.gitignore                # data/ (kho tệp khi chạy từ IDE)
README.md                 # cổng 8084, 8085 (nội bộ)
docs/phien-ban-cong-nghe.md   # mục 6 cho 004 sau khi chạy dependency:tree
scripts/smoke-004.ps1     # kịch bản đầu-cuối qua Gateway thật, mẫu smoke-002.ps1
docs/tien-do-thiet-ke-csdl.md # cập nhật khi xong (đã xong gì, quyết định mới, hệ quả ảnh quán/mô tả/giờ mở cửa)
```

**Structure Decision**: Một module Maven mới `restaurant-service` nhân bản cấu trúc gói theo nghiệp vụ của `identity-service` (`config`, `web`, `outbox`, mỗi miền một gói). Không tạo module dùng chung (D5). Các thay đổi ngoài module chỉ gồm cấu hình Gateway, build Docker, tài liệu và script; không sửa mã Java của Gateway hay identity-service.

### Chiến lược kiểm thử (khung, chi tiết ở `tasks.md`)

- **Đơn vị**: `FileTypeDetectorTest` (ba dấu hiệu hợp lệ và bảng loại nội dung → đuôi, tệp chữ đổi đuôi, tệp rỗng, tệp ngắn hơn dấu hiệu), `DocumentRulesTest` (giấy hiện hành và chuyển trạng thái theo bảng ở data-model mục 4), `InputNormalizerTest` (điện thoại, khoảng trắng), `DocumentStorageTest` (`.part` rồi đổi tên, xóa bù trừ, không thoát khỏi thư mục gốc, tên lưu không chứa tên gốc và đuôi theo loại nội dung, ví dụ tệp `anh.exe` nội dung PNG lưu `.png`), `RoleInterceptorTest`, `SecretMaskingToStringTest` (yêu cầu mang tệp không in nội dung), `GlobalExceptionHandlerTest`.
- **Tích hợp (PostgreSQL 16 thật, Flyway `V1`, `V2` thật)**: `FlywayMigrationTest` (12 loại hình, các CHECK dùng ở 004), một lớp cho mỗi user story (`SubmitRestaurantTest`, `ReviewRestaurantTest`, `ResubmitTest`, `ApprovedRestaurantEditTest`, `NewDocumentTest`, `CuisineTypesTest`), `DocumentDownloadTest` (header an toàn, quán khác 404, tệp mất), `SubmitAtomicityTest` (lỗi giữa chừng: không nhà hàng, giấy tờ, sự kiện, tệp; SC-003), `OutboxEventTest` (đúng một sự kiện, cùng giao dịch, rollback khi ghi sự kiện lỗi; SC-004), `ConcurrentReviewTest` và `ConcurrentUploadTest` (SC-005, bất biến giấy), `StaleVersionTest`, `ManagementEndpointTest` (cổng 8085).
- **Gateway**: `RestaurantRoutesTest`, `RestaurantUploadRouteTest` (mục `contracts/gateway-delta.md` 4).
- **Đầu-cuối qua Gateway thật**: `scripts/smoke-004.ps1` chạy mọi bảng kịch bản của `quickstart.md` mục 3 (kể cả mục "Bảo mật: tự sửa vai trò"); mục tiêu thoát mã 0.

## Complexity Tracking

Không có vi phạm Constitution cần biện minh. Hai điểm cần lưu ý nhưng không phải vi phạm: (1) sửa một dòng build trong `identity-service/Dockerfile` (D6, đã được sinh viên duyệt); (2) nhân bản khoảng sáu tệp nhỏ xử lý lỗi từ identity-service (D5, đổi lấy việc không đụng identity-service).
