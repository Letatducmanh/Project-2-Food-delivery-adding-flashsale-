# Research: Nhà hàng đối tác (hồ sơ và kiểm duyệt)

Ngày tra cứu: **2026-11-22**. Mọi phiên bản Spring lấy từ `docs/phien-ban-cong-nghe.md` (Boot 4.1.2, Cloud 2025.1.4); thư viện mới chỉ được nêu khi đã tra nguồn chính thức, nguồn ghi ở cuối mỗi mục.

Mục 1 liệt kê **các quyết định đã được sinh viên duyệt ngày 2026-11-22** (mã D giữ cố định theo nội dung; không có D4 vì cổng nằm ở D7), kèm các phương án đã cân nhắc và hệ quả. Phần "Đề xuất" trong từng mục nay là **quyết định đã chốt**. Mục 2 là các quyết định kỹ thuật còn lại, theo cấu trúc đã dùng ở `identity-service`. Mục 0 (đứng đầu tệp, trước mục 1) ghi những gì đã đối chiếu với mã thật trong repo và chỗ **lệch so với mô tả đầu vào**.

## 0. Đối chiếu với mã thật (kết quả trước khi chọn phương án)

| Điểm kiểm | Kết quả trong repo | Hệ quả cho plan |
|-----------|--------------------|-----------------|
| Giới hạn kích thước ở Gateway | `api-gateway/src/main/resources/application.yml`: mỗi route khai `RequestSize` **`maxSize: 1MB`** (không phải 2 MiB). Con số 2 MiB là thân thử trong `RequestSizeTest` (2 MiB gửi tới route 1 MiB → 413). | Route `restaurant-service` **đã có** (`Path=/api/restaurant-service/**`, `StripPrefix=2`, `RequestSize` 1 MiB, `RequestRateLimiter`). Việc cần làm là **thêm** một route tải tệp đứng trước nó, không thêm route chung. |
| `RequestSize` với thân chunked | `RequestSizeTest.chunkedBodyIsNotLimitedByRequestSize` khẳng định: `RequestSize` chỉ đọc `Content-Length`; thân chunked không bị giới hạn (hạn chế đã biết, `specs/001-nen-tang-he-thong/doi-chieu.md` FR-031). | Gateway **không đủ** để bảo đảm 10 MiB mỗi tệp. restaurant-service phải tự chặn (giới hạn multipart và kiểm từng tệp). |
| Luật vai trò | `app.gateway.role-rules: []` hiện trống. Cơ chế có sẵn: `RoleRule(pattern, methods, roles)` khớp Ant, `hasAnyRole`; `RoleRuleTest` đã kiểm cơ chế bằng `@TestPropertySource`. | Chỉ điền cấu hình, không sửa mã Gateway. |
| Đường công khai | `app.gateway.public-paths` là danh sách khớp chính xác; `application-test.yml` **thay cả danh sách** nên phải chép đủ. | Thêm một đường chính xác vào cả hai tệp. |
| Header danh tính | `IdentityHeaderGlobalFilter` luôn xóa `X-User-Id`, `X-User-Roles`, `X-Token-Id`, `X-Token-Expires-At`, `Authorization` do người gọi gửi, rồi đặt lại từ JWT đã xác thực. | Cơ sở để kiểm "tự sửa roles ở client thì bị từ chối" (mục D13). |
| Cấu trúc `identity-service` | Gói `vn.giaodoan.identity.{auth,config,outbox,session,user,web,...}`; `application.yml` có `-Duser.timezone=UTC` ghi chú, `eureka.instance.prefer-ip-address: true`, cổng API/quản trị 8082/8083, Flyway lấy `V*.sql` từ `database/identity-service` qua `<resources>` của Maven; lỗi `ApiError(code, message, timestamp, traceId, errors)` + `ApiException` + `GlobalExceptionHandler`; `OutboxEvent implements Persistable<UUID>`. | Nhân bản cấu trúc này (D5, D14, D15, D16). |
| `docs/dac-ta-use-case-chi-tiet-p3.md` (UC22, UC23; xuất hiện trong repo sau lượt clarify, chưa commit) | Đã đọc UC22 và UC23. Khớp spec: `version` báo "dữ liệu đã thay đổi", 1–2 loại hình, giấy mới `PENDING` + quán vẫn hoạt động + giấy cũ `SUPERSEDED` khi duyệt, `OPEN` chỉ khi `APPROVED`. **Hai chỗ lệch có chủ ý**: (1) UC22 ghi "ảnh" ở bước 2 và "xóa cache" ở bước 3: ảnh đã chốt ngoài 004 (clarify câu 2), cache ngoài phạm vi; (2) UC22 ghi tiền điều kiện "quán `APPROVED`", Merchant quán chưa duyệt "chỉ xem trạng thái", còn spec cho sửa và nộp lại khi hồ sơ `REJECTED` theo ĐM-09 (`dac-ta-use-case-chi-tiet.md`: "Hồ sơ: cho sửa và gửi lại") và chốt của bạn; hồ sơ `PENDING` vẫn chỉ xem, khớp UC22. | Không đổi plan. Nên cập nhật UC22 trong p3 cho khớp ĐM-09 khi xong 004. |
| Cổng đang dùng | 8080, 8081 (Gateway), 8082, 8083 (identity), 8761, 5173, 5434, 6380, 9094, 8089. `grep` toàn repo không thấy 8084, 8085. | Đề xuất 8084 (API), 8085 (quản trị) khớp gợi ý của bạn (D7). |
| Dockerfile của ba module hiện có | `api-gateway`, `discovery-server`, `identity-service` mỗi cái có dòng `COPY <module>/pom.xml` cho **mọi** module trong POM cha, kèm chú thích "khi POM cha thêm module mới PHẢI thêm dòng COPY ở mọi Dockerfile". | Thêm `restaurant-service` vào POM cha thì cả ba Dockerfile cũ phải thêm một dòng `COPY`. **Một dòng nằm trong thư mục identity-service** nên cần bạn duyệt (D6). |
| Cấu trúc dữ liệu `V1`/`V2` | Xem `data-model.md`. Không thấy mâu thuẫn với spec; có hai điều DB không tự bảo đảm (một giấy chờ mỗi loại; trigger `updated_at`) và được xử lý trong ứng dụng, **không cần `V3`**. | D9. |

## 1. Quyết định cần sinh viên duyệt

### D1. Kiểm loại tệp bằng nội dung thật — ĐÃ DUYỆT 2026-11-22

Yêu cầu: FR-010, SC-007. Chỉ chấp nhận PDF, JPEG, PNG theo nội dung, không tin `Content-Type` hay đuôi tệp.

| Phương án | Cách làm | Hệ quả |
|-----------|----------|--------|
| **A. Tự kiểm dấu hiệu đầu tệp (đã chốt)** | Đọc tối đa 8 byte đầu: PDF bắt đầu bằng `%PDF-` (5 byte, đúng ở offset 0); JPEG bắt đầu bằng `FF D8 FF`; PNG bắt đầu bằng 8 byte `89 50 4E 47 0D 0A 1A 0A`. Khớp một trong ba thì loại nội dung là `application/pdf`, `image/jpeg`, `image/png`; không khớp thì từ chối. Khai báo của người gửi bị bỏ qua (chỉ so để từ chối khi mâu thuẫn, FR-010). | **Không thêm dependency, không thêm phiên bản cần tra.** Hành vi xác định, test bằng vài chục byte. Hạn chế: chỉ kiểm đầu tệp, nên tệp có đầu hợp lệ nhưng thân hỏng (hoặc đa dạng, polyglot) vẫn qua; PDF có rác trước `%PDF-` (một số trình đọc chấp nhận) bị từ chối vì nghiêm ngặt. Chấp nhận được vì tệp chỉ được lưu và trả về dạng tải xuống, không bao giờ được thực thi (D11). |
| B. Thêm Apache Tika (`org.apache.tika:tika-core`) | Dùng bộ phát hiện loại theo nội dung của Tika rồi chỉ cho phép ba loại. | Phát hiện rộng hơn. Theo trang tải chính thức, bản mới nhất là **4.2.0** (cần Java 17+; nhánh 3.x vẫn bảo trì, mới nhất 3.3.3). Spring Boot BOM không quản lý Tika nên phải khai báo phiên bản tay, ghi vào `docs/phien-ban-cong-nghe.md`. API cụ thể của 4.2.0 **chưa tra được trong phiên này** (chỉ tra được số phiên bản), phải tra trước khi viết mã. Thêm một thư viện chỉ để kiểm ba loại, kết quả với ba loại này gần như giống A. |
| C. API có sẵn của JDK (`Files.probeContentType`, `URLConnection.guessContentTypeFromStream`) | Không thêm dependency. | **Loại**: `probeContentType` phụ thuộc hệ điều hành và thường đoán theo đuôi tệp; `guessContentTypeFromStream` không nhận PDF. |

Nguồn: [Apache Tika – Download](https://tika.apache.org/download.html), [tika-core trên Maven Central](https://central.sonatype.com/artifact/org.apache.tika/tika-core). Chữ ký tệp PNG theo RFC 2083, PDF theo tiêu đề của ISO 32000, JPEG theo marker SOI của ISO/IEC 10918; ba dấu hiệu này cố định, không phụ thuộc phiên bản thư viện.

**Đã chốt: A** (không thêm thư viện, không thêm phiên bản). Phương án B không dùng nên không cần tra API Tika.

**Quy tắc đuôi tên tệp lưu (bổ sung theo yêu cầu của sinh viên):** sau khi nhận diện loại nội dung bằng dấu hiệu đầu tệp, đuôi tên tệp lưu suy ra **chỉ** từ loại đó qua bảng cố định `application/pdf` → `pdf`, `image/jpeg` → `jpg`, `image/png` → `png`. Tên tệp hay đuôi tệp người dùng đặt không bao giờ được dùng cho tên lưu (kể cả đuôi) và chỉ còn ở cột `file_name` (đã làm sạch) để hiển thị. Ví dụ: tệp tên `anh.exe` có nội dung PNG hợp lệ được lưu `<UUID>.png`; tệp tên `a.pdf` mà nội dung là chữ bị từ chối. Test: `FileTypeDetectorTest` kiểm bảng ánh xạ, `DocumentStorageTest` kiểm tên lưu không chứa phần nào của tên gốc.

### D2. Thứ tự ghi tệp và ghi giao dịch (không để tệp mồ côi, SC-003) — ĐÃ DUYỆT 2026-11-22

Ràng buộc: tệp nằm trên đĩa, không tham gia giao dịch PostgreSQL. `restaurant_documents.file_url` phải trỏ tới tệp tồn tại; không được có bản ghi trỏ tới tệp chưa ghi (FR-004, edge case "báo thành công giả").

| Phương án | Trình tự | Hệ quả |
|-----------|----------|--------|
| **A. Ghi tệp trước, bù trừ khi hỏng (đã chốt)** | (1) kiểm hợp lệ trước khi ghi gì, theo thứ tự: trường chữ và loại hình (400) → kích thước **mọi** tệp (413) → loại **mọi** tệp (400) → chủ quán đã có nhà hàng (409, đọc `findByOwnerId`; tránh ghi tệp vô ích); (2) mỗi tệp: ghi vào `<tên>.part` cùng thư mục rồi đổi tên nguyên tử sang tên cuối `<UUID>.<đuôi>`; (3) mở giao dịch DB, ghi `restaurants`, `restaurant_cuisines`, `restaurant_documents` (và outbox nếu có); (4) nếu bất cứ bước nào ném lỗi hoặc giao dịch rollback (kể cả vi phạm `uq_restaurants_owner` do hai yêu cầu đồng thời: kiểm 409 ở bước (1) chỉ là đường nhanh, ràng buộc duy nhất mới là lưới chốt khi đồng thời): xóa mọi tệp đã ghi ở bước 2 (đăng ký `TransactionSynchronization.afterCompletion` với trạng thái rollback, cộng khối `catch` cho lỗi trước khi vào giao dịch). | Đáp ứng SC-003 cho mọi lỗi mà ứng dụng còn chạy (tệp sai, lỗi DB, trùng quán, hết dung lượng đĩa). Chưa có cách nào đạt 100% khi tiến trình bị `kill -9` đúng giữa bước 2 và 4: còn tệp mồ côi nhưng **không có bản ghi trỏ vào**; không sai dữ liệu, chỉ tốn đĩa. `.part` còn sót là dấu hiệu rõ để dọn tay. Quickstart ghi lệnh liệt kê tệp không có bản ghi. |
| B. Ghi vào thư mục tạm, giao dịch DB, đổi tên sau commit | Ghi tệp vào `tmp/`; giao dịch DB; `afterCommit` đổi tên sang thư mục chính. | Không có tệp mồ côi trong thư mục chính, nhưng nếu đổi tên **sau commit** hỏng thì DB đã có bản ghi trỏ tới tệp không tồn tại (đúng điều FR-004 cấm), và phải xử lý lỗi sau commit. Phức tạp hơn A mà không tốt hơn. |
| C. Job quét mồ côi định kỳ | Thêm `@Scheduled` quét thư mục. | Ngoài phạm vi 004 (không thêm job) và không cần nếu chọn A. |

**Đã chốt: A.** Tên tệp cuối `<UUID>.<đuôi>` với đuôi lấy từ loại nội dung đã xác định bằng nội dung thật (quy tắc ở D1). Tệp của giấy đã bị thay (`SUPERSEDED`) **không bị xóa** (giữ làm lịch sử, đã ghi ở Assumptions của spec); chỉ tệp của lần ghi vừa thất bại bị xóa.

### D3. Chỉnh Gateway cho đường tải tệp — ĐÃ DUYỆT 2026-11-22

Hiện cả route `restaurant-service` chỉ cho 1 MiB (`Content-Length`). Nhu cầu: nộp hồ sơ lần đầu gửi hai tệp, mỗi tệp tối đa 10 MiB (`10 485 760` byte, khớp `ck_restaurant_documents_size`), cộng phần biểu mẫu.

| Phương án | Thay đổi | Hệ quả |
|-----------|----------|--------|
| **A. Một route riêng đứng trước route chung (đã chốt)** | Thêm route `restaurant-service-upload` **trước** `restaurant-service`: `Path=/api/restaurant-service/restaurants/me,/api/restaurant-service/restaurants/me/documents/*` và `Method=POST`; `StripPrefix=2`; `RequestSize` **21MB** (2 × 10 MiB + dư 1 MiB cho phần biểu mẫu); giữ `RequestRateLimiter` như các route khác. | Chỉ hai đường tải tệp được nới; mọi đường khác của restaurant-service giữ 1 MiB. Một giới hạn chung 21 MiB cho cả đường một tệp (thực tế service từ chối tệp > 10 MiB, D8) nên Gateway chỉ là vòng ngoài. Thêm một route cần test. Không đổi mã Java của Gateway. |
| B. Hai route (nộp hồ sơ 21 MiB, nộp giấy một tệp 11 MiB) | Hai khối route. | Chặt hơn A ở đường một tệp nhưng nhân đôi cấu hình; lợi ích nhỏ vì service đã chặn. |
| C. Nới `RequestSize` của chính route `restaurant-service` lên 21 MiB | Sửa một con số. | Đơn giản nhất nhưng mọi đường JSON của restaurant-service (kể cả duyệt, từ chối) chấp nhận thân 21 MiB ở vòng ngoài: lùi một lớp phòng thủ. |

**Đã chốt: A.** Lưu ý chung cho mọi phương án: vì `RequestSize` không đo thân chunked (mục 0), service **bắt buộc** tự giới hạn (D8).

### D5. Mã xử lý lỗi dùng chung: nhân bản hay tách module chung — ĐÃ DUYỆT 2026-11-22

`identity-service` đã có `ApiError`, `ApiException`, `ErrorCode`, `FieldError`, `GlobalExceptionHandler`.

| Phương án | Hệ quả |
|-----------|--------|
| **A. Chép sang `vn.giaodoan.restaurant.web` và chỉnh (đã chốt)** | Không đụng identity-service (mô tả đầu vào cấm). Trùng khoảng sáu tệp nhỏ giữa hai service; mỗi service tự có `ErrorCode` riêng (mã khác nhau theo nghiệp vụ). Giữ cùng định dạng bốn trường + `errors[]`. |
| B. Tách module `common` | Phải sửa `identity-service` để dùng module này: trái ràng buộc "mọi thay đổi ở identity-service" ở phạm vi 004; thêm module thứ năm vào POM cha và Dockerfile. |

**Đã chốt: A.** Khi có thêm service nghiệp vụ thứ ba thì cân nhắc B ở tính năng riêng.

### D6. Thay đổi build ở các Dockerfile hiện có — ĐÃ DUYỆT 2026-11-22

Thêm `restaurant-service` vào `<modules>` của POM cha bắt buộc thêm dòng sao chép POM của module mới vào Dockerfile của **ba module hiện có**, nếu không `docker compose build` các module đó báo thiếu module (chú thích sẵn trong từng Dockerfile: "khi POM cha thêm module mới PHẢI thêm dòng COPY"). Trong đó `identity-service/Dockerfile` nằm trong thư mục identity-service mà mô tả đầu vào cấm sửa; sinh viên đã duyệt ngoại lệ này.

**Đã chốt:** thêm **đúng một dòng** vào mỗi Dockerfile, ngay sau dòng `COPY` POM của module liền trước, **không đổi gì khác** (không đổi mã, cấu hình, hành vi hay tầng chạy của identity-service):

| Tệp | Dòng thêm | Vị trí (số dòng hiện tại) |
|-----|-----------|---------------------------|
| `api-gateway/Dockerfile` | `COPY restaurant-service/pom.xml restaurant-service/` | sau `COPY identity-service/pom.xml identity-service/` (dòng 10) |
| `discovery-server/Dockerfile` | `COPY restaurant-service/pom.xml restaurant-service/` | sau `COPY identity-service/pom.xml identity-service/` (dòng 10) |
| `identity-service/Dockerfile` | `COPY restaurant-service/pom.xml restaurant-service/` | sau `COPY identity-service/pom.xml identity-service/` (dòng 10) |

Dockerfile của `restaurant-service` (tệp mới) có đủ các dòng `COPY` POM của cả bốn module khác. Phương án đã loại: không đưa `restaurant-service` vào `<modules>` (khi đó `.\mvnw -pl restaurant-service test` từ gốc không chạy được, trái lệnh thường dùng trong `CLAUDE.md`).

### D7. Cổng — ĐÃ DUYỆT 2026-11-22

Đã chốt: API **8084**, quản trị (actuator) **8085**, không publish ra máy host (như identity-service). Đã `grep` toàn repo: hai cổng này chưa dùng. Biến `RESTAURANT_DB_URL`, `RESTAURANT_DB_PASSWORD`, `RESTAURANT_DOCUMENTS_DIR` (mục D14).

### D8. Giới hạn tệp ở service (vòng trong)

- `spring.servlet.multipart.max-request-size` và `max-file-size` đều đặt **21MB** (vòng ngoài của Tomcat/Spring; mặc định Boot là 1 MB mỗi tệp và 10 MB mỗi yêu cầu, nên **bắt buộc** nâng lên). Tên thuộc tính `spring.servlet.multipart.*`, lớp `org.springframework.boot.servlet.autoconfigure.MultipartProperties` (Boot 4.0.5; chưa thấy trang riêng 4.1, mặc định không đổi: Boot 3.5 và 4.0 cùng mặc định). Nguồn: [MultipartProperties (Spring Boot 4.0.5 API)](https://docs.spring.io/spring-boot/api/java/org/springframework/boot/servlet/autoconfigure/MultipartProperties.html), [Common Application Properties](https://docs.spring.io/spring-boot/appendix/application-properties/index.html).
- Giới hạn 10 MiB **mỗi tệp** do mã kiểm (hằng cấu hình `app.documents.max-file-bytes: 10485760`) để trả lỗi **theo đúng trường tệp** (spec FR-009: "kèm lỗi tại đúng tệp"). Nếu chỉ dùng `max-file-size=10MB`, lỗi vượt cỡ lại thành một ngoại lệ chung của khung, không chỉ ra tệp nào.
- Tệp quá 10 MiB: **413** `PAYLOAD_TOO_LARGE` kèm `errors[{field, message}]`. Cả yêu cầu quá 21 MB (chunked tới được service): **413** không có `errors`.
- Mã đọc tệp theo luồng (`MultipartFile.getInputStream()`), đếm byte khi chép; không nạp 10 MiB vào bộ nhớ.

### D9. Đồng thời và bất biến mà DB không tự bảo đảm (không cần `V3`) — ĐÃ DUYỆT 2026-11-22

`V1` không có ràng buộc "mỗi loại giấy tối đa một giấy chờ xem và một giấy hợp lệ" (chỉ có CHECK kiểu và trạng thái), và `restaurant_documents` **không có cột `version`**. Spec yêu cầu các bất biến này (FR-027, FR-031) và "người đến sau được báo đã được xử lý" (FR-036).

| Phương án | Hệ quả |
|-----------|--------|
| **A. Khóa dòng `restaurants` bằng `SELECT … FOR UPDATE` trong mọi thao tác chạm giấy tờ hoặc trạng thái hồ sơ, cộng `@Version` và số phiên bản do client gửi (đã chốt)** | Không đổi cấu trúc dữ liệu (không `V3`). Thao tác trên một nhà hàng tuần tự hóa nên: hai lần nộp giấy cùng loại chỉ còn một giấy chờ; hai Admin xử lý cùng đối tượng thì người sau đọc trạng thái mới và nhận "đã được xử lý". Đồng thời `@Version` + `version` trong thân yêu cầu bắt trường hợp hai tab đọc phiên bản cũ (spec: "dữ liệu đã đổi"). Chi phí: khóa dòng ngắn, đúng quy mô đồ án. |
| B. Migration `V3` thêm chỉ mục duy nhất một phần (ví dụ `UNIQUE (restaurant_id, doc_type) WHERE status = 'PENDING'`) | Bất biến nằm ở DB (an toàn hơn). Cần `V3` mà spec đã chốt không cần; nếu chọn thì plan thêm tệp `V3` và bạn phải duyệt trước. Vẫn cần xử lý vi phạm chỉ mục thành lỗi nghiệp vụ. |

**Đã chốt: A, không `V3`.** B có thể làm sau như một lớp bảo vệ thêm nếu bạn muốn.

### D10. Định dạng nộp hồ sơ lần đầu — ĐÃ DUYỆT 2026-11-22

`POST /restaurants/me`, `multipart/form-data`, các trường phẳng: `name`, `phone`, `street`, `ward`, `province`, `deliveryFee` (tùy chọn), `cuisineIds` (lặp lại, thứ tự xuất hiện là thứ tự ưu tiên: mã đầu là loại chính), `businessLicense` (tệp), `foodSafetyCertificate` (tệp).

| Phương án | Hệ quả |
|-----------|--------|
| **A. Trường phẳng (đã chốt)** | Hợp `FormData` của trình duyệt và `curl.exe -F` trong smoke; lỗi theo trường dùng đúng tên trường. Nhược: mã loại hình gửi dạng lặp trường. |
| B. Một phần JSON (`data`) + hai tệp | Gọn hơn về cấu trúc nhưng khó viết bằng `curl.exe`/PowerShell và phải khai báo `Content-Type` cho phần JSON; lỗi theo trường phải ánh xạ lại. |

### D11. Trả tệp giấy tờ về an toàn (FR-013) — ĐÃ DUYỆT 2026-11-22

`GET .../file` trả byte của tệp với:

- `Content-Type`: đúng loại đã xác định khi lưu (cột `content_type`, không lấy từ tên tệp), một trong ba loại cho phép;
- `Content-Disposition: attachment; filename*=UTF-8''<tên gốc đã làm sạch>`: **tải xuống**, không hiển thị trực tiếp (đề xuất; xem hệ quả dưới);
- `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, `Cache-Control: private, no-store`;
- đường dẫn nội bộ không xuất hiện trong phản hồi hay log.

Hệ quả của `attachment` thay vì `inline`: trình duyệt không tự mở PDF trong tab. Vì token nằm ở header `Authorization` (không phải cookie), giao diện về sau vốn phải `fetch` rồi hiển thị bằng đối tượng Blob nên không bị ảnh hưởng. Chọn `inline` chỉ có lợi khi mở thẳng URL, mà điều đó không làm được vì cần header xác thực. Tên gốc làm sạch: bỏ ký tự đường dẫn và ký tự điều khiển, cắt còn 255 ký tự.

### D12. Tệp thật mất khỏi kho — ĐÃ DUYỆT 2026-11-22

Bản ghi còn nhưng tệp không đọc được (xóa tay, mất volume): trả **500** với `code` `DOCUMENT_FILE_MISSING` và thông báo chung "Không đọc được tệp giấy tờ"; log mức ERROR kèm mã giấy tờ (không kèm đường dẫn). Không tự sửa dữ liệu, không đổi trạng thái giấy. Cách khôi phục: chủ quán tải giấy mới theo luồng bình thường (FR-017 hoặc FR-026 tùy trạng thái). Test: xóa tệp rồi gọi tải về, kiểm mã lỗi và thân lỗi không chứa đường dẫn.

## 2. Quyết định kỹ thuật còn lại

### D13. Phân quyền hai lớp và cách kiểm "tự sửa vai trò"

- **Gateway** (kiểm sớm): `role-rules` cho `/api/restaurant-service/restaurants/me/**` → `MERCHANT` và `/api/restaurant-service/admin/**` → `ADMIN` (xem `contracts/gateway-delta.md`).
- **Service** (kiểm lại, nguyên tắc III không cho phép tin Gateway tuyệt đối khi gọi trực tiếp trong mạng Docker): một `HandlerInterceptor` đọc `X-User-Id`, `X-User-Roles`; đường `/restaurants/me/**` đòi `MERCHANT`, `/admin/**` đòi `ADMIN`; thiếu header thì 401 `UNAUTHENTICATED`, sai vai trò thì 403 `FORBIDDEN`. Không dùng `spring-boot-starter-security` (cùng lý do với identity-service). Quyền sở hữu: chủ quán chỉ truy cập quán có `owner_id = X-User-Id`, mọi đường `me` suy ra quán từ danh tính, không nhận mã quán từ người gọi (nên không đoán được quán người khác); giấy tờ tra theo `(documentId, restaurantId của người gọi)`, không khớp thì 404.
- **Cách kiểm qua Gateway thật rằng tự sửa vai trò ở phía client bị từ chối** (smoke-004, mục "bảo mật"): (1) token của MERCHANT kèm header giả `X-User-Roles: ADMIN` và `X-User-Id: <id người khác>` gọi đường Admin → **403** (Gateway ghi đè header bằng giá trị từ JWT), và gọi `GET /restaurants/me` thấy đúng quán của mình, không phải quán của id giả; (2) sửa payload của JWT (đổi `roles` thành `["ADMIN"]`, giữ nguyên chữ ký) → **401** `UNAUTHENTICATED` vì chữ ký không còn khớp; (3) token CUSTOMER gọi đường Merchant và Admin → **403**; (4) không token → **401**. Test tương ứng ở `api-gateway` (`RestaurantRoutesTest`) và test service (`RoleInterceptorTest`) dùng header trực tiếp.
- Ghi chú: mô tả đầu vào nói đây là "việc còn mở của tính năng 003"; trong tài liệu hiện có tôi không tìm thấy ghi chú này, plan vẫn đưa vào để kiểm ở phía backend.

### D14. Cấu hình, Flyway, múi giờ, Eureka

- Nhân bản `application.yml` của identity-service: `spring.application.name: restaurant-service`; datasource `${RESTAURANT_DB_URL:jdbc:postgresql://localhost:5434/restaurant_db}`, user `restaurant_svc`, password `${RESTAURANT_DB_PASSWORD:restaurant_dev_pwd}` (đã có role và mật khẩu dev ở `database/postgres-init/00-create-databases.sql`); `ddl-auto: validate`, `open-in-view: false`, `hibernate.jdbc.time_zone: UTC`; `server.port: 8084`, `management.server.port: 8085`; Eureka `prefer-ip-address: true`.
- Thư mục tệp: `app.documents.dir: ${RESTAURANT_DOCUMENTS_DIR:./data/restaurant-documents}`; trong Docker đặt `/data/restaurant-documents` gắn volume `restaurant_documents`. `data/` thêm vào `.gitignore`.
- Flyway: `V*.sql` từ `database/restaurant-service` qua `<resources>` của Maven vào `db/migration` (cùng cách identity-service, nguồn duy nhất của SQL). Không `V3`.
- Chạy từ IDE/`mvnw`: VM option `-Duser.timezone=UTC` (`maven-surefire-plugin` đã đặt `argLine` cho test).
- Không phụ thuộc Redis, Kafka, OpenFeign (không dùng ở 004).

### D15. Dependency của `restaurant-service`

Giống identity-service **trừ** `spring-boot-starter-data-redis`, `spring-security-crypto`, `spring-security-oauth2-jose` và test Redis: `spring-boot-starter-webmvc`, `-data-jpa`, `-validation`, `-flyway` + `flyway-database-postgresql`, `postgresql` (runtime), `-actuator`, `spring-cloud-starter-netflix-eureka-client`; test: `-webmvc-test`, `-data-jpa-test`, `-flyway-test`, `-validation-test`, `-actuator-test`, `spring-boot-testcontainers`, `testcontainers-junit-jupiter`, `testcontainers-postgresql`. Tên artifact lấy từ POM của identity-service đã chạy được ở 002 (Boot 4.1.2). Không có thư viện mới: phiên bản do BOM quản lý; sau khi dựng module phải chạy `.\mvnw -pl restaurant-service dependency:tree` và ghi mục 6 của `docs/phien-ban-cong-nghe.md`.

### D16. Sự kiện (Transactional Outbox, chỉ ghi)

Dùng đúng `outbox_events` của `V1`: `aggregate_type = 'Restaurant'`, `aggregate_id` = mã nhà hàng dạng chuỗi (khóa message Kafka sau này), `event_type` ∈ {`RestaurantApproved`, `RestaurantRejected`}, `topic = 'restaurant-events'`, `status = 'PENDING'`, `retry_count = 0`. `outbox_events.id` là `eventId` (UUID sinh trong ứng dụng, giống `OutboxEvent` của identity). Ghi **cùng giao dịch** với đổi trạng thái (một `@Transactional`). Nội dung ở `contracts/restaurant-events.md`. Không có `@Scheduled`, không `spring-kafka`. Cột comment của `V1` chỉ liệt kê `RestaurantApproved`, `DishApproved`, `DishRejected`; bảng không có CHECK trên `event_type`, nên `RestaurantRejected` ghi được mà không đổi `V1`.

### D17. Kiểm thử

- Test tích hợp: PostgreSQL 16 thật qua Testcontainers (`postgres:16`), chạy Flyway `V1`, `V2` thật; thư mục tệp là `@TempDir` đặt qua `@DynamicPropertySource`; lớp cơ sở `RestaurantIntegrationTest` theo mẫu `IdentityIntegrationTest`.
- Kịch bản lỗi (SC-003, SC-004): ném lỗi giả ở `OutboxEventRepository`/`RestaurantDocumentRepository` (như `RegistrationAtomicityTest` của 002) và kiểm không còn nhà hàng, giấy tờ, sự kiện, tệp.
- Đồng thời (SC-005, hai Admin; hai lần nộp giấy cùng loại): `ExecutorService` bắn song song trên PostgreSQL thật.
- Test `api-gateway`: `RestaurantRoutesTest` mới dùng service giả (cần thêm vài đường vào `MockDownstreamController`); sửa `application-test.yml`.
- Đầu-cuối qua Gateway thật: `scripts/smoke-004.ps1` + `quickstart.md`, theo mẫu `scripts/smoke-002.ps1`.

### D18. Các điểm diễn giải spec — ĐÃ DUYỆT 2026-11-22

1. **`deliveryFee` khi nộp hồ sơ và khi sửa**: spec nói "mặc định 0 khi nộp hồ sơ (không bắt buộc nhập lúc nộp lần đầu); chủ quán đặt sau khi được duyệt" và FR-022 liệt kê phí giao trong các trường sửa của quán đã duyệt. Plan chọn **tùy chọn ở cả nộp và sửa** (bỏ qua = 0 khi nộp, giữ nguyên khi sửa) và cho phép sửa ở trạng thái bị từ chối và đã duyệt; hồ sơ chờ duyệt đã khóa hoàn toàn (FR-025). Nếu bạn muốn chỉ cho đặt phí khi đã duyệt, đổi thành "từ chối `deliveryFee` khi chưa duyệt" (sửa nhỏ).
2. **Giấy hiện hành của một loại** (nay là yêu cầu chức năng **FR-014a** của spec, dùng ở FR-017, FR-019, FR-033): là giấy `APPROVED` nếu có; nếu không thì giấy duy nhất còn lại ở trạng thái `PENDING` hoặc `REJECTED`; không có thì thiếu giấy. Định nghĩa đầy đủ và bất biến ở `data-model.md`. Spec chưa viết định nghĩa này, nên ghi ở đây để bạn xác nhận.
3. **Nộp giấy cho quán đã duyệt khi đã có giấy `REJECTED` cùng loại** (giấy mới trước đó bị từ chối): giấy `REJECTED` cũ chuyển `SUPERSEDED` cùng lúc giấy mới thành `PENDING` (cùng quy tắc "giấy chờ cũ thành đã được thay"; nay ghi ở FR-027 và FR-014b của spec). Spec chỉ viết trường hợp giấy chờ; đây là mở rộng tự nhiên, ghi để bạn duyệt.
4. **Hồ sơ bị từ chối còn giấy `PENDING`** (Admin từ chối hồ sơ trước khi xem giấy): giấy `PENDING` giữ nguyên, Admin xử lý sau khi chủ quán gửi lại (FR-030). Gửi lại không bị chặn bởi giấy `PENDING` (chỉ bị chặn khi giấy hiện hành là `REJECTED`, FR-019).
5. **`version` trong yêu cầu**: lấy từ `GET /restaurants/me`; bắt buộc ở sửa thông tin và gửi lại; không cần ở đặt trạng thái nhận đơn (thao tác lặp lại phải thành công, FR-024), không cần ở thao tác của Admin (kiểm theo trạng thái dưới khóa dòng).

Sinh viên đồng ý cả năm điểm; spec đã được cập nhật cho khớp: điểm 1 ở FR-007 và FR-022, điểm 2 ở FR-014a (định nghĩa) và FR-014b (bất biến), điểm 3 ở FR-027 và kịch bản 5 của Story 5, điểm 4 ở FR-019, điểm 5 ở FR-042.
