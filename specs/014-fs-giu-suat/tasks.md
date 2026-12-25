# Tasks: flashsale-service, giữ suất Flash Sale nguyên tử và phát sự kiện outbox lên Kafka

**Input**: tài liệu thiết kế trong `specs/014-fs-giu-suat/`: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md) (D205–D222), [data-model.md](data-model.md), [quickstart.md](quickstart.md), [contracts/purchase-api.md](contracts/purchase-api.md), [contracts/redis-scripts.md](contracts/redis-scripts.md), [contracts/flashsale-reserved-event.md](contracts/flashsale-reserved-event.md), [contracts/gateway-delta.md](contracts/gateway-delta.md), [contracts/config-delta.md](contracts/config-delta.md).

**Tests**: Có (TDD). Viết test **trước**, chạy thấy **đỏ** (hoặc không biên dịch vì chưa có lớp), rồi viết mã cho xanh.

**Organization**: ba Phase P1, P2, P3 ứng với US1, US2, US3. Mỗi Phase kết thúc ở trạng thái mọi test xanh và có điểm commit riêng.

## Format: `[ID] [P?] [Story?] Description`

- **[P]**: làm song song được (khác tệp, không phụ thuộc task chưa xong).
- **[US1]**, **[US2]**, **[US3]**: user story trong spec.md. Task nền, đo và tài liệu không gắn nhãn.
- **ĐỘT BIẾN** (không có `[SV]`): **Claude chạy** theo đúng quy trình sáu bước dưới đây, ghi đủ ba mã băm và tên test đỏ, rồi mới đánh dấu `[X]`.
- **ĐỘT BIẾN [SV]** (chỉ bốn mã **L6, R1, S2, S5**): sinh viên tự chạy; Claude chuẩn bị lệnh và đọc kết quả khi được hỏi, **không** chạy thay và **không** tự đánh dấu `[X]`.

## Quy ước

| Viết tắt | Đường dẫn |
|---|---|
| `<fmain>` | `flashsale-service/src/main/java/vn/giaodoan/flashsale` |
| `<ftest>` | `flashsale-service/src/test/java/vn/giaodoan/flashsale` |
| `<fres>`, `<ftres>` | `flashsale-service/src/main/resources`, `flashsale-service/src/test/resources` |
| `<gtest>` | `api-gateway/src/test/java/vn/giaodoan/gateway` |
| `<omain>`, `<otest>` | `order-service/src/main/java/vn/giaodoan/order`, `order-service/src/test/java/vn/giaodoan/order` (chỉ sao mẫu, không sửa) |

- **Chạy test**: `.\mvnw.cmd -pl flashsale-service test` (thêm `"-Dtest=..."` hoặc `"-Dgroups=concurrency"`); Gateway `.\mvnw.cmd -pl api-gateway test`. Cần Docker cho Testcontainers.
- **Test cũ**: chỉ sửa đúng các chỗ đã duyệt (plan.md, "Test cũ phải đổi"): T004, T068, T070 (T052 chỉ thêm cỡ pool vào `application-test.yml`, không đổi khẳng định nào). Test cũ khác đỏ thì **dừng và hỏi**.
- **Hỏi trước khi chạy**: `docker compose` (up, build, down), seed, smoke. Không migration: cần `V2` thì **dừng và hỏi**.
- **Git**: không commit, không `git add` khi sinh viên chưa yêu cầu; khi được yêu cầu thì thêm **theo tên tệp**, không `git add -A`, không `git add .`. Không dòng đồng tác giả, không dòng "Generated with".
- **Quy trình ĐỘT BIẾN** (sáu bước, như 013):
  1. Lấy mã băm tệp sẽ sửa: `tr -d '\r' < <tệp> | git hash-object --stdin`. Đột biến chạm hai tệp (L8) thì lấy mã băm của từng tệp.
  2. Sửa tạm **đúng một chỗ**, lấy mã băm lúc đột biến.
  3. Chạy test nêu trong task: **phải đỏ**.
  4. Hoàn nguyên **bằng sửa ngược**. Không dùng `git checkout`, `git restore`, `git stash`: mã chưa commit sẽ mất.
  5. Mã băm phải bằng mã ở bước 1; chạy lại test phải xanh.
  6. Ghi dòng "Kết quả" dưới task: **tên** từng test đỏ, số test và số trượt, **đủ ba mã băm** 40 ký tự (trước, lúc đột biến, sau hoàn nguyên). Test vẫn xanh lúc đột biến thì bổ sung test rồi làm lại; **riêng T062 thì dừng và báo sinh viên**.
  - Task nhiều biến thể: mỗi biến thể một vòng sáu bước, một dòng "Kết quả" riêng. Không chạy hai đột biến cùng lúc.

---

## Phase P1: Giữ suất chạy được, chưa cần Kafka (US1)

**Mục tiêu**: khách mua qua Gateway, nhận mã giữ chỗ; mọi từ chối để nguyên kho; sự kiện nằm trong outbox.

**Kiểm độc lập**: kịch bản US1-1 đến US1-10 và US1-13 đến US1-18, US2-1 đến US2-3. **Không đòi US1-11 và US1-12** (cần `ReservationReader`, thuộc P2).

### Nền

- [X] T001 Ghi trạng thái nền: chạy test `flashsale-service` và `api-gateway`, ghi số test xanh vào dòng "Kết quả" dưới task này trong `specs/014-fs-giu-suat/tasks.md`; lưu `git status --porcelain` vào thư mục scratch (ngoài repo) để so sánh ở T093.
  - Kết quả (2026-12-23): `flashsale-service` 432 test, 0 trượt, 0 lỗi (tổng thời gian lớp 216 s); `api-gateway` 642 test, 0 trượt, 0 lỗi, 1 bỏ qua (185 s; cả lệnh 229 s). `git status --porcelain` lưu ở thư mục scratch (61 dòng).
- [X] T002 [P] Thêm test vào `<ftest>/config/FlashSalePropertiesTest.java` cho nhóm `purchase`: mặc định `hold` 5 phút, `max-concurrent` 20, `readback.lock-timeout` 1 giây, `readback.attempts` 2, `readback.backoff` 100 ms; đổi được bằng biến môi trường; `hold` ≤ 0, `max-concurrent` < 1, `lock-timeout` ≤ 0, `attempts` < 1, `backoff` < 0 thì không khởi động. FR-108, FR-401.
- [X] T003 Thêm record `Purchase` vào `<fmain>/config/FlashSaleProperties.java` và khối `app.flashsale.purchase` vào `<fres>/application.yml` theo contracts/config-delta.md mục 1. T002 xanh.
- [X] T004 Sửa khẳng định đã duyệt trong `<ftest>/web/ErrorEnvelopeTest.java` (`errorCodesAreExactlyThoseOfTheContract`): tập 15 mã cũ cộng `SESSION_NOT_STARTED`, `SESSION_ENDED`, `ITEM_WITHDRAWN`, `LIMIT_EXCEEDED`, `ALREADY_RESERVED`, `SOLD_OUT`, `PURCHASE_BUSY`, `RESERVATION_UNAVAILABLE` = 23 mã, vẫn `isEqualTo`; cập nhật chú thích trỏ hợp đồng 014. Thấy đỏ. FR-405.
- [X] T005 Thêm 8 mã vào `<fmain>/web/ErrorCode.java`; dùng lại `details` đã có từ 013 ở `ApiException` và `<fmain>/web/GlobalExceptionHandler.java`, không sửa hai lớp này. T004 xanh.
- [X] T006 [P] Thêm ca vào `<ftest>/security/RoleInterceptorTest.java`: `/reservations` và `/reservations/1` với `CUSTOMER` thì qua; `MERCHANT`, `ADMIN` thì 403; thiếu hoặc sai `X-User-Id` thì 401 (401 trước 403). Không đổi ca cũ. FR-102.
- [X] T007 Thêm hai luật `/reservations`, `/reservations/**` đòi `CUSTOMER` vào `<fmain>/security/RoleInterceptor.java`. T006 xanh.
- [X] T008 [P] Thêm hỗ trợ test vào `<ftest>/support/FlashSaleFixtures.java` và `<ftest>/support/FlashSaleIntegrationTest.java`: `asCustomer(userId, request)`; tạo phiên `ACTIVE` với món (tổng suất, hạn mức tùy chọn) và nạp khóa Redis bằng script nạp thật của 013; ảnh chụp trạng thái (`fs:stock`, `fs:buyers`, hạn khóa, `sold_quantity`, số lượt giữ, số dòng outbox) để so trước và sau.

### Script Lua

- [X] T009 [P] [US1] Viết `<ftest>/redis/ReserveScriptTest.java` (Redis 8 thật) theo contracts/redis-scripts.md mục 2: mỗi mã 0–7 ít nhất một ca; thiếu từng khóa (`fs:item`, `fs:stock`, `fs:session`) → 1; `now == startAt` mua được, `now == endAt` → 3; `q == maxPerCustomer` qua, `+1` → 5; `stock == q` qua và về `"0"`, sau đó → 7; nhiều điều kiện cùng sai thì theo đúng thứ tự; mọi từ chối không đổi khóa nào kể cả hạn sống, không tạo khóa; `PEXPIRETIME` của `fs:buyers` bằng của `fs:stock`, và bằng `endAt` + `ARGV[4]` khi `fs:stock` không có hạn (`ARGV[4]` là khoảng `key-ttl-after-end` tính bằng mili giây, script tự cộng); chạy lặp cùng khách không trừ thêm. FR-104, FR-105, FR-106.
- [X] T010 [P] [US1] Viết `<ftest>/redis/RollbackScriptTest.java`: khách còn trong tập → 1, cộng đúng `q`; khách không còn → 0, không cộng; chạy hai lần chỉ cộng một lần; `fs:stock` đã mất → 2, không tạo lại, khách được bỏ khỏi tập. US1-18, FR-116.
- [X] T011 [US1] Dùng lại `FlashSaleKeys.buyers(itemId)` đã có từ 013; thêm `RESERVE`, `ROLLBACK` vào `<fmain>/redis/FlashSaleScripts.java` đúng từng bước của hợp đồng. T009, T010 xanh.

### Kiểm dữ liệu, giao dịch, sự kiện

- [X] T012 [P] [US1] Viết `<ftest>/reservation/PurchaseValidatorTest.java` theo bảng contracts/purchase-api.md mục 2 (mẫu `<otest>/order/PlaceOrderRequestValidationTest.java`): `itemId` nguyên dương; `quantity` bắt buộc 1–99; tên 1–100; điện thoại bỏ khoảng trắng và dấu chấm rồi khớp `0[0-9]{9}`; đường 1–255; phường/xã, tỉnh/thành 1–100; chỉ dẫn ≤ 255, rỗng thành `null`; gom mọi lỗi vào một `400`; thông báo không lặp lại giá trị đã gửi. US1-9, FR-103.
- [X] T013 [US1] Tạo `<fmain>/reservation/PurchaseRequest.java` và `<fmain>/reservation/PurchaseValidator.java` (sao mẫu `<omain>/order/PlaceOrderValidator.java`). T012 xanh.
- [X] T014 [P] [US1] Viết `<ftest>/reservation/ReservationWriterTest.java` (PostgreSQL thật): ghi đủ lượt giữ (`RESERVED`, đơn giá = giá sale trong cơ sở dữ liệu, `expires_at` = `created_at` + H), `sold_quantity` tăng đúng `q` và `version` không đổi, đúng một dòng outbox; phiên `SCHEDULED`, `ENDED`, `CANCELLED` hoặc món không `APPROVED` thì báo đúng lý do và không ghi gì; **ghi outbox lỗi (trigger do test tạo và xóa) thì không có lượt giữ, `sold_quantity` không đổi**; đổi H thì lượt mới theo H mới, lượt cũ giữ nguyên; **`now` có phần lẻ dưới mili giây** thì `expiresAt` trong kết quả, trong payload outbox và trong dòng đọc lại từ cơ sở dữ liệu bằng nhau; **phiên vừa mở giữa `UPDATE` 0 dòng và câu đọc trạng thái** (`JdbcTemplate` bọc trong test đổi phiên bằng kết nối khác ngay trước câu đọc) → `UPDATE` chạy lại đúng một lần và giữ suất thành công; chạy lại vẫn 0 dòng → `RESERVATION_UNAVAILABLE`, không ghi gì. US1-14, US1-15, US1-17, FR-107, FR-108.
- [X] T015 [P] [US1] Viết `<ftest>/reservation/FlashSaleReservedPayloadTest.java`: tập khóa JSON đúng **bằng** bảng contracts/flashsale-reserved-event.md mục 2 (không thừa, không thiếu, không có phí giao); `dishImageUrl` đúng `flash_sale_items.dish_image_url`, và là `null` (khóa vẫn có mặt) khi món không có ảnh; `eventId` bằng mã dòng outbox; `aggregate_type` `FlashSaleReservation`, `aggregate_id` = mã giữ chỗ, topic `flashsale-events`; `deliveryNote` `null` khi không có. FR-130.
- [X] T016 [US1] Tạo `<fmain>/reservation/ReservationReservedEvent.java` (dựng payload), thêm hằng `public` `RESERVATION_AGGREGATE` vào `<fmain>/outbox/OutboxEvent.java` và đổi hằng topic `SESSION_EVENTS_TOPIC` thành `public` (gói `reservation` cần dùng), tạo `<fmain>/reservation/ReservationWriter.java` (D209: `UPDATE … FROM flash_sale_sessions … RETURNING` là câu **đầu tiên**, trả cả `dish_image_url`; 0 dòng mà đọc lại thấy `ACTIVE` và `APPROVED` thì chạy lại `UPDATE` đúng một lần; rồi `INSERT` lượt giữ, rồi `INSERT` outbox; `TransactionTemplate` và JDBC). T014, T015 xanh.

### Dịch vụ và API

- [X] T017 [P] [US1] Viết `<ftest>/reservation/ReserveServiceTest.java` (PostgreSQL, Redis thật, đồng hồ giả): luồng của "Independent Test" US1; từng lý do từ chối ở Lua (US1-2 đến US1-8) để nguyên Redis và cơ sở dữ liệu; `ALREADY_RESERVED` kèm `reservationId` và `expiresAt` của **chính khách**, không bao giờ của khách khác; không tra được thì không kèm và có `WARN`; **phép tra bị lỗi cơ sở dữ liệu** → vẫn `409`, không `details`, có `WARN`, Redis không đổi; hai món độc lập (US1-13); món chưa nạp → `ITEM_NOT_FOUND`; khóa mất khi phiên `ACTIVE` → `ITEM_NOT_FOUND` và có `WARN`; không gọi restaurant-service. FR-110, FR-111, FR-112, FR-114, FR-115.
- [X] T018 [P] [US1] Viết `<ftest>/reservation/ReserveServiceRollbackTest.java`: phiên không `ACTIVE` trong cơ sở dữ liệu → đúng mã (A11) và Redis về như trước (US1-17); **không mở được giao dịch** (`PlatformTransactionManager` giả ném `CannotCreateTransactionException`) → Redis về như trước, `503 RESERVATION_UNAVAILABLE`; **pool cạn thật**: `HikariDataSource` cỡ 1, `connection-timeout` 250 ms, test giữ hết kết nối → đúng `CannotCreateTransactionException`, cùng kết quả như trên; `UPDATE` chạy lại vẫn 0 dòng (T014) → Redis về như trước, `503`. FR-109 (ngoại lệ).
- [X] T019 [US1] Tạo `<fmain>/reservation/ReservationLookup.java` (lượt giữ chưa `RELEASED` theo món và khách) và `<fmain>/reservation/ReserveService.java` với `purchase(long customerId, String body)`: kiểm dữ liệu → `RESERVE` → `ReservationWriter` → kết quả; `now` lấy một lần từ `Clock` và **cắt về mili giây ngay** (`truncatedTo(ChronoUnit.MILLIS)`). `ReservationLookup` lỗi thì vẫn `409` không `details`, có `WARN`. Hoàn tác ngay khi `ReservationWriter` từ chối ở bước 1 (D209) hoặc không mở được giao dịch (cờ "hàm trong giao dịch đã bắt đầu", D210). Lỗi cơ sở dữ liệu khác tạm trả `503`, **không** hoàn tác, có `WARN`. T017, T018 xanh.
- [X] T020 [P] [US1] Viết hai lớp. (1) `<ftest>/reservation/ReservationControllerTest.java` (MockMvc): `201` đúng hình dạng, không `Location`; `400`, `401`, `403`, `404`, sáu mã `409`, `405`, `415` (`text/plain` và thiếu `Content-Type`, mã `VALIDATION_ERROR`) đúng phong bì; khách luôn lấy từ `X-User-Id` dù thân có trường khách. (2) `<ftest>/reservation/ReservationPathVariantsTest.java`: **socket thô tới cổng thật** của service (`RANDOM_PORT`, qua Tomcat, không MockMvc), gửi cả 9 biến dạng của contracts/gateway-delta.md mục 5 (dạng sau `StripPrefix`) và `/x/reservations`, in mã trả từng ca; `/reservations/`, `/Reservations`, `/x/reservations` → `404` và không đổi kho. Mọi đường mà T025 thấy được chuyển tiếp phải có trong lớp này (đối chiếu ở T027). FR-101, FR-102, SC-003, US1-10.
- [X] T021 [US1] Tạo `<fmain>/reservation/ReservationController.java` (`POST /reservations`, `consumes = application/json`, `@RequestBody String`). T020 xanh.
- [X] T022 [P] [US1] Viết `<ftest>/reservation/PurchaseLogLeakTest.java`: gửi tên, điện thoại, địa chỉ, chỉ dẫn đánh dấu qua các đường thành công, sai dữ liệu, từ chối, lỗi cơ sở dữ liệu; quét nhật ký và thân lỗi không thấy giá trị nào. US1-16, FR-113, SC-009.

### Gateway

- [X] T023 [P] [US1] Thêm ca vào `<gtest>/security/FlashSaleRoutesTest.java`: `CUSTOMER` `POST /reservations` tới máy chủ giả với `path = /reservations`; `MERCHANT`, `ADMIN` → 403; không token → 401 với mọi phương thức. Không đổi ca cũ. FR-102.
- [X] T024 [P] [US2] Viết `<gtest>/ratelimit/PurchaseRateLimitTest.java` (mẫu `<gtest>/ratelimit/RateLimitTest.java`): gửi dồn vượt ngưỡng → `429` đúng phong bì và máy chủ giả không nhận yêu cầu bị chặn; khách B không bị ảnh hưởng; đường khác của flashsale-service vẫn mức 10/20; khóa Redis có mã route `flashsale-service-purchase`; thân trên 16KB → `413`. Ngưỡng tính theo số ranh giới giây (D217) để không chập chờn. US2-1 đến US2-3, FR-201, SC-006.
- [X] T025 [P] [US2] Viết `<gtest>/ratelimit/PurchasePathVariantsTest.java` (socket thô, mẫu `<gtest>/security/InternalPathVariantsTest.java`), `POST` bằng token `CUSTOMER` cho mọi biến dạng ở contracts/gateway-delta.md mục 5. Mỗi ca phải thuộc một trong ba: không được chuyển tiếp; đi qua route `flashsale-service-purchase`; hoặc được chuyển tiếp bằng một đường mà `PathPattern` `/reservations` **không** khớp. In kết quả đo từng ca.
- [X] T026 [US2] Thêm route `flashsale-service-purchase` **trước** route `flashsale-service` và hai luật vai trò vào `api-gateway/src/main/resources/application.yml`; thêm `FLASHSALE_PURCHASE_RATE`, `FLASHSALE_PURCHASE_BURST` vào khối `api-gateway` của `docker-compose.yml`. Không đổi `public-paths`. T023, T024, T025 xanh.
- [X] T027 [US2] **⛔ Cổng biến dạng đường**: đối chiếu kết quả T025 với `ReservationPathVariantsTest` của T020: **mọi** đường T025 thấy được chuyển tiếp ngoài route chặt phải được gửi tới cổng thật của service và nhận `404` (hoặc bị Tomcat chặn `400`) mà không đổi kho; đường nào chưa có trong lớp đó thì thêm vào rồi chạy lại. Ghi bảng kết quả dưới task này trong `specs/014-fs-giu-suat/tasks.md`. **Có biến dạng nào tới được đường mua mà không qua mức giới hạn chặt thì DỪNG và hỏi sinh viên**; không tự sửa, không chỉ ghi nhận, không làm tiếp.

  **Kết quả (2026-12-23): QUA CỔNG.** Không biến dạng nào tới được đường mua ngoài route chặt. `POST`, token `CUSTOMER`, socket thô ở cả hai phía.

  | Biến dạng (sau `/api/flashsale-service`) | Gateway | Route chặt | Đường chuyển tiếp | Cổng thật của service (gửi thẳng) |
  |---|---|---|---|---|
  | `/reservations` (đối chứng) | 200 | có | `/reservations` | 201, mua được |
  | `//reservations` | 400 | — | không | 404 |
  | `/./reservations` | 400 | — | không | 404 |
  | `/sessions/../reservations` | 400 | — | không | 404 |
  | `/sessions/%2e%2e/reservations` | 400 | — | không | 404 |
  | `/%72eservations` | 200 | **có** | `/%72eservations` | **201, mua được** (nên bắt buộc đi route chặt) |
  | `/reservations/` | 200 | không | `/reservations/` | 404, kho không đổi |
  | `/reservations;a=b` | 400 | — | không | **201, mua được** (Gateway chặn; chỉ tới được trong mạng nội bộ) |
  | `/reservations%2F` | 400 | — | không | 400 |
  | `/Reservations` | 404 (máy chủ giả) | không | `/Reservations` | 404, kho không đổi |
  | `/x/reservations` | không thử (không thuộc danh sách Gateway) | — | — | 404 |

### Đột biến P1

- [X] T028 [US1] **ĐỘT BIẾN L1**: `RESERVE` trong `<fmain>/redis/FlashSaleScripts.java`, ba biến thể, mỗi biến thể một vòng: bỏ kiểm thiếu `fs:item`; bỏ kiểm thiếu `fs:stock`; bỏ kiểm thiếu `fs:session` → `ReserveScriptTest` ca thiếu đúng khóa đó đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - L1a (bỏ kiểm thiếu `fs:item`): đỏ 4/34, 0 lỗi: `ReserveScriptTest.aMissingKeyIsNoItemAndNothingIsCreated`; `ReserveScriptTest.anItemHashWithoutARequiredFieldIsNoItem` (3 ca).
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `577206865ab4970362ca4b2ae223ad76f0f3ffe6`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.
  - L1b (bỏ kiểm thiếu `fs:stock`): đỏ 8/34, 0 lỗi: `ReserveScriptTest.aMissingKeyIsNoItemAndNothingIsCreated`; `ReserveScriptTest.aMissingKeyWinsOverEveryOtherReason`; `ReserveScriptTest.aStockThatIsNotADecimalIntegerIsNoItem` (6 ca).
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `3d1fb8b2e4ead69ce41210aa9419419fbcff4c3d`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.
  - L1c (bỏ kiểm thiếu `fs:session`): đỏ 3/34, 0 lỗi: `ReserveScriptTest.aMissingKeyIsNoItemAndNothingIsCreated`; `ReserveScriptTest.aSessionHashWithoutItsWindowIsNoItem` (2 ca).
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `6e0066f0527f70c4b27879cc7047171bfcff8254`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.

- [X] T029 [US1] **ĐỘT BIẾN L2**: `<fmain>/redis/FlashSaleScripts.java`, hai biến thể, mỗi biến thể một vòng: `now < startAt` thành `<=`; `now >= endAt` thành `>` → `ReserveScriptTest` ca biên giờ đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - L2a (`now < startAt` thành `<=`): đỏ 1/34, 0 lỗi: `ReserveScriptTest.theStartInstantItselfIsAlreadyOpen`.
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `9fd4e0847ca6a68f46ed3f7c21a2ade5222b3ecc`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.
  - L2b (`now >= endAt` thành `>`): đỏ 2/34, 0 lỗi: `ReserveScriptTest.theTimeWindowWinsOverWithdrawnLimitAlreadyAndSoldOut`; `ReserveScriptTest.theEndInstantItselfIsEnded`.
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `c0084c2c683f0c33a56c2ef71c841dfb1a2a49f1`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.

- [X] T030 [US1] **ĐỘT BIẾN L3**: `<fmain>/redis/FlashSaleScripts.java` bỏ kiểm `status` → `ReserveScriptTest` ca `WITHDRAWN` đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - L3 (bỏ kiểm `status`): đỏ 4/34, 0 lỗi: `ReserveScriptTest.anItemThatIsNotApprovedIsWithdrawn` (3 ca); `ReserveScriptTest.withdrawnWinsOverLimitAlreadyAndSoldOut`.
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `7d774408cff78d39056c50dc28cb90ff1b21bfb4`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.

- [X] T031 [US1] **ĐỘT BIẾN L4**: `<fmain>/redis/FlashSaleScripts.java`, hạn mức `>` thành `>=` → `ReserveScriptTest` ca `q == maxPerCustomer` đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - L4 (`>` thành `>=`): đỏ 1/34, 0 lỗi: `ReserveScriptTest.exactlyTheMaximumPerCustomerIsAllowed`.
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `0dfb648bdd1e940235bc6260b8dd6e2554e2d4d3`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.

- [X] T032 [US1] **ĐỘT BIẾN L5**: `<fmain>/redis/FlashSaleScripts.java` bỏ `SISMEMBER` → `ReserveScriptTest` ca `ALREADY` đỏ (vòng với C3 làm ở T062).

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - L5 (bỏ `SISMEMBER`): đỏ 2/34, 0 lỗi: `ReserveScriptTest.alreadyWinsOverSoldOut`; `ReserveScriptTest.theSameCustomerAgainIsRefusedAndNothingIsTakenTwice`.
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `bbe2f469d3bbfb583f3bd3ad18c6f4a4092b69fa`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.

- [X] T033 [US1] **ĐỘT BIẾN L6 [SV]**: `<fmain>/redis/FlashSaleScripts.java`, hai biến thể: kiểm kho `<` thành `<=`; bỏ hẳn kiểm kho → `ReserveScriptTest` ca `stock == q` và ca hết suất đỏ. Sau T061 sinh viên chạy thêm một vòng "bỏ hẳn kiểm kho" với C1; đóng task khi xong cả vòng này.
  Kết quả (sinh viên chạy 24/12): biến thể bỏ kiểm kho đỏ 2/34, `askingForMoreThanTheRemainingStockIsSoldOut` và `takingExactlyTheRemainingStockLeavesZeroAndTheNextCustomerIsSoldOut` (mong 7, nhận 0), hoàn nguyên xanh 34/34; mã lúc đột biến không được ghi lại. Biến thể `<=` (mã lúc đột biến `5b2e9bbf0637c956012d3dc8736225ec9e51c50e`; lần đầu lỗi biên dịch, chạy lại lúc 13:22) đỏ 1/34, `takingExactlyTheRemainingStockLeavesZeroAndTheNextCustomerIsSoldOut` (mong 0, nhận 7), hoàn nguyên xanh 34/34, mã về `a8be1a9aba4b2c12db3801149b01f2512e57c0df`.
  Kết quả vòng C1 (sinh viên chạy 24/12): thay dòng kiểm kho bằng chú thích Lua `-- L6` (tương đương xóa dòng). Đỏ 1/1, `PurchaseOneSlotRaceTest.aHundredCustomersForOneSlotGiveExactlyOneReservation` (số lần `ROLLBACK` mong 0, nhận 99); hoàn nguyên xanh 1/1. Mã băm `FlashSaleScripts.java`: `a8be1a9aba4b2c12db3801149b01f2512e57c0df` → `4b20188241823f4c1306815f9171c7519341d5da` → `a8be1a9aba4b2c12db3801149b01f2512e57c0df`.

  **Các bước chuẩn bị cho sinh viên (đã chạy, xem Kết quả).** Chạy trong Git Bash ở gốc repo, mỗi biến thể một vòng đủ sáu bước:

  1. Băm: `tr -d '\r' < flashsale-service/src/main/java/vn/giaodoan/flashsale/redis/FlashSaleScripts.java | git hash-object --stdin` → phải là `a8be1a9aba4b2c12db3801149b01f2512e57c0df`.
  2. Sửa `flashsale-service/src/main/java/vn/giaodoan/flashsale/redis/FlashSaleScripts.java`, dòng `if tonumber(raw) < quantity then return 7 end`:
     - L6a: đổi `<` thành `<=`.
     - L6b: xóa cả dòng.
  3. Băm lại (lệnh ở bước 1) → phải khác; ghi mã.
  4. `./mvnw -pl flashsale-service test -Dtest=ReserveScriptTest` → phải đỏ **bằng khẳng định**. Dự đoán (chưa chạy): L6a đỏ `takingExactlyTheRemainingStockLeavesZeroAndTheNextCustomerIsSoldOut`; L6b đỏ ca đó và `askingForMoreThanTheRemainingStockIsSoldOut`. Lỗi `RedisConnectionFailureException` ở `resetState` là lỗi hạ tầng: chạy lại. Không đỏ thì hoàn nguyên và báo.
  5. Hoàn nguyên bằng cách sửa ngược (không `git checkout`, `restore`, `stash`).
  6. Băm lại → đúng mã bước 1; chạy lại lệnh bước 4 → 34/34 xanh.

  Vòng "bỏ hẳn kiểm kho" với C1 làm sau T061 (Phase P2); task này để mở đến lúc đó.

  **Vòng C1 (đã chạy, xem Kết quả vòng C1).** Cùng sáu bước trên tệp `FlashSaleScripts.java`, mã gốc `a8be1a9aba4b2c12db3801149b01f2512e57c0df`:

  1. Xóa cả dòng `if tonumber(raw) < quantity then return 7 end`; băm lại, ghi mã.
  2. `./mvnw -pl flashsale-service test -Dtest=PurchaseOneSlotRaceTest` → dự đoán (chưa chạy) đỏ bằng khẳng định ở `aHundredCustomersForOneSlotGiveExactlyOneReservation`: số lần `ROLLBACK` khác 0.
  3. Thêm lại dòng đó; băm lại → đúng mã gốc; chạy lại lệnh bước 2 → 1/1 xanh.

- [X] T034 [US1] **ĐỘT BIẾN L7**: `<fmain>/redis/FlashSaleScripts.java` bỏ `PEXPIREAT` → `ReserveScriptTest` ca hạn của `fs:buyers` đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - L7 (bỏ `PEXPIREAT`): đỏ 2/34, 0 lỗi: `ReserveScriptTest.aStockWithoutAnExpiryGivesTheBuyersSetTheSessionEndPlusTheGivenPeriod`; `ReserveScriptTest.theBuyersSetExpiresExactlyWhenTheStockDoes`.
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `f6d8296d97471713bd2f2cd1b5e2a28f4ec535de`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 34/34 xanh.

- [X] T035 [US1] **ĐỘT BIẾN R1 [SV]**: `ROLLBACK` trong `<fmain>/redis/FlashSaleScripts.java` bỏ điều kiện khách còn trong tập → `RollbackScriptTest` ca khách không còn và ca chạy hai lần đỏ.
  Kết quả (sinh viên chạy 24/12): đỏ 2/4, `aCustomerWhoIsNotABuyerGetsNothingBack` và `runningItTwiceGivesTheQuantityBackOnlyOnce` (mong 0, nhận 1); hoàn nguyên xanh 4/4, chạy gộp hai lớp script 38/38. Mã băm `FlashSaleScripts.java` sau hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df` (bằng mã trước đột biến); mã lúc đột biến không được ghi lại.

  **Các bước chuẩn bị cho sinh viên (đã chạy, xem Kết quả).** Chạy trong Git Bash ở gốc repo, đủ sáu bước:

  1. Băm: `tr -d '\r' < flashsale-service/src/main/java/vn/giaodoan/flashsale/redis/FlashSaleScripts.java | git hash-object --stdin` → phải là `a8be1a9aba4b2c12db3801149b01f2512e57c0df`.
  2. Sửa cùng tệp, dòng `if redis.call('SREM', KEYS[2], ARGV[2]) == 0 then return 0 end` thành `redis.call('SREM', KEYS[2], ARGV[2])`.
  3. Băm lại → phải khác; ghi mã.
  4. `./mvnw -pl flashsale-service test -Dtest=RollbackScriptTest` → phải đỏ **bằng khẳng định**. Dự đoán (chưa chạy): `aCustomerWhoIsNotABuyerGetsNothingBack` và `runningItTwiceGivesTheQuantityBackOnlyOnce`.
  5. Hoàn nguyên bằng cách sửa ngược.
  6. Băm lại → đúng mã bước 1; chạy lại lệnh bước 4 → 4/4 xanh.

- [X] T036 [US1] **ĐỘT BIẾN R2**: `ROLLBACK` trong `<fmain>/redis/FlashSaleScripts.java` tạo lại `fs:stock` đã mất → `RollbackScriptTest` ca `fs:stock` mất đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - R2 (bỏ kiểm `EXISTS fs:stock`): đỏ 1/4, 0 lỗi: `RollbackScriptTest.aLostStockKeyIsNotRecreatedButTheCustomerIsRemoved`.
    Trước `a8be1a9aba4b2c12db3801149b01f2512e57c0df`, đột biến `676c17c2419a3ab33f170cf3b7429534979d2aa4`, hoàn nguyên `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; chạy lại: 4/4 xanh.

- [X] T037 [US1] **ĐỘT BIẾN S4**: `<fmain>/reservation/ReservationWriter.java` bỏ `s.status = 'ACTIVE'` → `ReservationWriterTest` và `ReserveServiceRollbackTest` ca phiên không `ACTIVE` đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - S4 (bỏ `AND s.status = 'ACTIVE'`): đỏ 9/21, 0 lỗi: `ReservationWriterTest.aSessionOpenedBetweenTheUpdateAndTheStatusReadIsRetriedExactlyOnce`; `ReservationWriterTest.aSessionThatIsNotActiveIsRefusedAndNothingIsWritten` (3 ca); `ReservationWriterTest.stillNoRowAfterTheRetryIsUnavailableAndNothingIsWritten`; `ReserveServiceRollbackTest.aSessionThatIsNotActiveInTheDatabaseGivesRedisBack` (3 ca); `ReserveServiceRollbackTest.anUpdateThatStillFindsNoRowOnTheRetryGivesRedisBack`.
    Trước `4ec7365c3425a70307e5105b063b179017ba3fb6`, đột biến `ee8c76d87132c6d43f0d0761e356c4133dfca215`, hoàn nguyên `4ec7365c3425a70307e5105b063b179017ba3fb6`; chạy lại: 21/21 xanh.

- [X] T038 [US1] **ĐỘT BIẾN S6**: `<fmain>/reservation/ReservationWriter.java` tăng `sold_quantity` thêm 1 thay vì `q` → `ReservationWriterTest` ca số lượng > 1 đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - S6 (`+ ?` thành `+ LEAST(?, 1)`): đỏ 1/13, 0 lỗi: `ReservationWriterTest.aSuccessWritesTheReservationTheSoldQuantityAndExactlyOneOutboxRow`.
    Trước `4ec7365c3425a70307e5105b063b179017ba3fb6`, đột biến `763b0599dcd37793dadce734ee220eac81df7d91`, hoàn nguyên `4ec7365c3425a70307e5105b063b179017ba3fb6`; chạy lại: 13/13 xanh.

- [X] T039 [US1] **ĐỘT BIẾN S7**: `<fmain>/reservation/ReservationWriter.java` ghi outbox ngoài giao dịch → `ReservationWriterTest` ca ghi outbox lỗi đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - S7 (ghi outbox sau khi commit (giao dịch riêng)): đỏ 1/13, 0 lỗi: `ReservationWriterTest.aFailingOutboxInsertLeavesNoReservationAndNoSoldQuantity`.
    Trước `4ec7365c3425a70307e5105b063b179017ba3fb6`, đột biến `ab03e387d0f6be27316d9ba530e4fb5087740d61`, hoàn nguyên `4ec7365c3425a70307e5105b063b179017ba3fb6`; chạy lại: lượt chạy lại đầu có 1 lỗi hạ tầng (`resetState`: hết 500 ms khi nối Redis, không phải khẳng định); chạy lại lần nữa 13/13 xanh.

- [X] T040 [US1] **ĐỘT BIẾN S8**: `<fmain>/reservation/ReservationWriter.java` tính `expires_at` bằng 5 phút cố định → `ReservationWriterTest` ca đổi H đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - S8 (`now.plus(H)` thành 5 phút cố định): đỏ 1/13, 0 lỗi: `ReservationWriterTest.aNewHoldPeriodAppliesToNewReservationsOnly`.
    Trước `4ec7365c3425a70307e5105b063b179017ba3fb6`, đột biến `bc49bde08c564d3c599b07e5416e7092a72cfda6`, hoàn nguyên `4ec7365c3425a70307e5105b063b179017ba3fb6`; chạy lại: 13/13 xanh.

- [X] T041 [US1] **ĐỘT BIẾN S9**: `<fmain>/reservation/ReservationLookup.java` bỏ lọc theo khách → `ReserveServiceTest` ca lượt giữ của khách khác đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - S9 (bỏ lọc `customer_id`): đỏ 1/13, 0 lỗi: `ReserveServiceTest.alreadyReservedNeverCarriesAnotherCustomersReservation`.
    Trước `792a57ac9714ad7de92b4f26480fca48f4881d64`, đột biến `40c73681ab3abab0b5f9337763d3e143a1410c29`, hoàn nguyên `792a57ac9714ad7de92b4f26480fca48f4881d64`; chạy lại: 13/13 xanh.

- [X] T042 [US1] **ĐỘT BIẾN S10**: `<fmain>/reservation/ReserveService.java` không hoàn tác khi không mở được giao dịch → `ReserveServiceRollbackTest` đỏ.

  **Kết quả (2026-12-23)**, hash = `tr -d '\r' < tệp | git hash-object --stdin`:

  - S10 (bỏ `giveBackToRedis` khi không mở được giao dịch): đỏ 2/8, 0 lỗi: `ReserveServiceRollbackTest.anExhaustedConnectionPoolGivesRedisBack`; `ReserveServiceRollbackTest.aTransactionThatCannotBeOpenedGivesRedisBack`.
    Trước `789eddb4f1afc8d76399255674f2754b15f74f64`, đột biến `bdef7e0490f1a4f0d11e58a3005659b39d0222b0`, hoàn nguyên `789eddb4f1afc8d76399255674f2754b15f74f64`; chạy lại: 8/8 xanh.

- [X] T043 **⏸ ĐIỂM DỪNG P1**: chạy toàn bộ test `flashsale-service` và `api-gateway` một lần liền mạch, ghi số test và thời gian vào `specs/014-fs-giu-suat/tasks.md`; xác nhận `database/flashsale-service` chỉ có `V1__init_schema.sql` không đổi (FR-402); liệt kê tệp của P1 theo tên. Báo sinh viên và **dừng**. Commit gợi ý (khi được yêu cầu): `feat(014): giữ suất Flash Sale nguyên tử (UC16), route mua của Gateway (P1)`.

  **Kết quả (2026-12-23)**: `./mvnw -fae -pl flashsale-service,api-gateway clean test`, một lượt, BUILD SUCCESS, Maven 08:35 (cả lệnh 528 s).

  | Module | Test | Trượt | Lỗi | Bỏ qua | Thời gian Maven | Nền T001 |
  |---|---|---|---|---|---|---|
  | `flashsale-service` | 617 | 0 | 0 | 0 | 03:46 | 432 (+185) |
  | `api-gateway` | 669 | 0 | 0 | 1 | 04:45 | 642 (+27) |

  `database/flashsale-service` chỉ có `V1__init_schema.sql`, không đổi (FR-402). T033 (L6) và T035 (R1) còn để mở cho sinh viên.

  **Tệp của P1** (35):

  - `api-gateway`: sửa `src/main/resources/application.yml`, `src/test/java/vn/giaodoan/gateway/mockservice/MockDownstreamController.java`, `src/test/java/vn/giaodoan/gateway/security/FlashSaleRoutesTest.java`; mới `src/test/java/vn/giaodoan/gateway/ratelimit/PurchaseRateLimitTest.java`, `PurchasePathVariantsTest.java`.
  - Gốc: sửa `docker-compose.yml`.
  - `flashsale-service` main, sửa: `config/FlashSaleProperties.java`, `outbox/OutboxEvent.java`, `redis/FlashSaleScripts.java`, `security/RoleInterceptor.java`, `web/ErrorCode.java`, `src/main/resources/application.yml`.
  - `flashsale-service` main, mới (`reservation/`): `PurchaseRequest.java`, `PurchaseValidator.java`, `ReservationController.java`, `ReservationLookup.java`, `ReservationReservedEvent.java`, `ReservationWriter.java`, `ReserveService.java`.
  - `flashsale-service` test, sửa: `config/FlashSalePropertiesTest.java`, `security/RoleInterceptorTest.java`, `support/FlashSaleFixtures.java`, `support/FlashSaleIntegrationTest.java`, `web/ErrorEnvelopeTest.java`.
  - `flashsale-service` test, mới: `redis/ReserveScriptTest.java`, `redis/RollbackScriptTest.java`; trong `reservation/`: `FlashSaleReservedPayloadTest.java`, `PurchaseLogLeakTest.java`, `PurchaseValidatorTest.java`, `ReservationControllerTest.java`, `ReservationPathVariantsTest.java`, `ReservationWriterTest.java`, `ReserveServiceRollbackTest.java`, `ReserveServiceTest.java`.
  - Tài liệu: sửa `specs/014-fs-giu-suat/tasks.md`.

---

## Phase P2: Đúng khi lỗi và khi đông (US2, cùng US1-11 và US1-12)

**Mục tiêu**: lỗi cơ sở dữ liệu và Redis được xử lý đúng ba nhánh; quá tải bị từ chối ngay; bất biến được chứng minh bằng test đồng thời.

**Kiểm độc lập**: US1-11, US1-12, US2-4 đến US2-11. Phụ thuộc P1.

### Đọc lại và hoàn tác

- [X] T044 [P] [US1] Viết `<ftest>/reservation/ReadBackFenceTest.java` (hai kết nối PostgreSQL thật; **lớp duy nhất dùng `lock-timeout` ngắn**, 200 ms): kết nối B đã `UPDATE` món và `INSERT` lượt giữ, chưa commit → `UNKNOWN`, không phải `ABSENT`; B commit → `PRESENT` đủ dữ liệu; B rollback → `ABSENT`; đọc bắt đầu khi B đang giữ và B commit trong thời gian chờ → `PRESENT`; không nối được cơ sở dữ liệu → `UNKNOWN`. D211.
  Kết quả (24/12): với khung rỗng luôn trả `ABSENT`, đỏ 5/7 bằng khẳng định. Hai ca xanh ngay từ đầu: `afterTheWritingTransactionRollsBackTheReservationIsAbsent`, `theLockTimeoutDoesNotStayOnThePooledConnection`.
- [X] T045 [US1] Tạo `<fmain>/reservation/ReservationReader.java`: giao dịch mới, `SELECT set_config('lock_timeout', ?, true)`, `SELECT … FROM flash_sale_items … FOR SHARE`, rồi đọc lượt giữ theo mã; trả `PRESENT`, `ABSENT` hoặc `UNKNOWN`; thử lại theo `readback.attempts` và `readback.backoff`. T044 xanh.
  Kết quả (24/12): `ReadBackFenceTest` 7/7 xanh.
- [X] T046 [P] [US1] Viết `<ftest>/reservation/ReserveFaultInjectionTest.java`: **US1-11** ba nhánh: ghi lỗi thật bằng trigger → Redis về như trước, không lượt giữ, không outbox, `503`; commit thành công mà ứng dụng thấy lỗi → `201` với dữ liệu đã lưu, Redis giữ nguyên trạng thái đã trừ; không đọc lại được → không hoàn tác, `503`, có `WARN`. **US1-12**: vi phạm một lượt mỗi khách → hoàn tác, `409 ALREADY_RESERVED` kèm lượt đang có; vi phạm `no_oversell` → hoàn tác, `409 SOLD_OUT`. Hoàn tác Redis cũng lỗi → `503`, nhật ký mức `ERROR`. Phân biệt với ca không mở được giao dịch: `ReservationReader` **không** được gọi. FR-109, SC-004.
  Kết quả (24/12): đỏ 15/16 bằng khẳng định; `whenNoTransactionWasOpenedThereIsNoReadBack` xanh ngay từ đầu. Ca `201` lúc đầu lỗi vì MockMvc thiếu `GlobalExceptionHandler`; thêm vào rồi chạy đỏ lại (`503` thay vì `201`).
- [X] T047 [US1] Hoàn thiện `<fmain>/reservation/ReserveService.java` theo trình tự D210 (thay nhánh tạm của P1): đọc lại rồi trả thành công, hoàn tác hoặc giữ nguyên; nhận ràng buộc bằng **tên** trong `PSQLException`, không ghi thông báo gốc của PostgreSQL. T046 xanh, test P1 vẫn xanh.
  Kết quả (24/12): mọi ngoại lệ khác `NotStartedException` đều đi nhánh đọc lại. Ràng buộc nhận bằng SQLState (`23505`, `23514`) kèm tên trong thông báo của `SQLException`. Test đích và test P1 xanh. Sửa một test cũ, sinh viên đã duyệt: `ReserveServiceRollbackTest.serviceWith` thêm hai tham số constructor (`reader`, `purchaseBulkhead`), không đổi khẳng định.
- [X] T048 [P] [US2] Viết `<ftest>/reservation/PurchaseRedisDownTest.java` (`pauseRedis()`): mọi yêu cầu `503 RESERVATION_UNAVAILABLE`, không lượt giữ, không ghi cơ sở dữ liệu; `unpauseRedis()` thì mua được, không khởi động lại; hết giờ chờ phản hồi có `WARN` gồm mã món, mã khách, số lượng, mã giữ chỗ, loại sự cố và không có dữ liệu cá nhân; lệnh bị từ chối ngay vì chưa nối thì không ghi cảnh báo này. US2-5, FR-117, FR-203.
  Kết quả (24/12): đỏ 5/5.
- [X] T049 [US2] Thêm xử lý ngoại lệ Redis và cảnh báo FR-117 vào `<fmain>/reservation/ReserveService.java`. T048 xanh.
  Kết quả (24/12): 5/5 xanh.

### Bulkhead và pool

- [X] T050 [P] [US2] Viết `<ftest>/reservation/PurchaseBulkheadTest.java` (**C6**): `max-concurrent` 5, 20 yêu cầu, 5 lần lặp: đúng 5 chạy (bị giữ bằng `CountDownLatch`), 15 nhận `503 PURCHASE_BUSY` ngay, không chạm Redis, kho không đổi; `GET /sessions` vẫn phục vụ; có chỗ trống thì yêu cầu kế tiếp chạy. US2-4, FR-202.
  Kết quả (24/12): đỏ (mong 15 yêu cầu bị từ chối, nhận 0).
- [X] T051 [US2] Tạo `<fmain>/config/PurchaseBulkheadConfig.java` (`maxWaitDuration` 0) và bao toàn bộ `purchase` trong `<fmain>/reservation/ReserveService.java`. T050 xanh.
  Kết quả (24/12): xanh.
- [X] T052 [US2] Đặt Hikari trong `<fres>/application.yml`: `maximum-pool-size` `${FLASHSALE_DB_POOL_SIZE:30}`, `minimum-idle` 5, `connection-timeout` 3000; trong `<ftres>/application-test.yml` đặt `maximum-pool-size` 10 để các ngữ cảnh test không vượt `max_connections` 300. Toàn bộ test cũ vẫn xanh. D218.
  Kết quả (24/12): đã đặt đúng các giá trị; toàn module xanh (xem T067).

### Kiểm đồng thời (FR-204, SC-001, SC-002)

- [X] T053 [US2] Tạo `<ftest>/reservation/PurchaseConcurrencyTestBase.java`, `@Tag("concurrency")`: `max-concurrent` 500, **`readback.lock-timeout` 30 giây**, Hikari `connection-timeout` 30 giây, thời gian chờ Redis 5 giây; chạy N luồng cùng xuất phát bằng `CountDownLatch`; hàm kiểm sáu bất biến của FR-204 và khách của mỗi lượt giữ có trong `fs:buyers`. **Đếm số lần gọi `ROLLBACK` bằng lớp bọc trong mã test** (lớp con của `StringRedisTemplate`, đếm khi script được gọi là `FlashSaleScripts.ROLLBACK` rồi chuyển tiếp nguyên vẹn; đặt lại về 0 trước mỗi lần lặp; **không thêm bộ đếm vào mã chính**), và hàm khẳng định `ROLLBACK` không chạy lần nào. Chỉ C1, C2, C3, C4 gọi hàm này; C5 và C7 **không** gọi (D221). C1–C7 đều dùng `lock-timeout` này; T050 cũng đặt giá trị đó.
  Kết quả (24/12): đã tạo. C1–C5 và C7 viết sau mã chính nên chưa từng đỏ ngoài các vòng đột biến (C1–C4: L8, L5; C5: S1; C7: B2).
- [X] T054 [P] [US2] Viết `<ftest>/reservation/PurchaseOneSlotRaceTest.java` (**C1**): 100 khách tranh 1 suất, 20 lần: đúng 1 thành công, 99 `SOLD_OUT`; `ROLLBACK` không chạy lần nào. US2-6.
  Kết quả (24/12): xanh (xem T061).
- [X] T055 [P] [US2] Viết `<ftest>/reservation/PurchaseManySlotsRaceTest.java` (**C2**): 100 khách tranh 30 suất, 20 lần mỗi biến thể: số lượng 1–3 (hạn mức 3); toàn số lượng 1 (đúng 30 thành công). Mọi thất bại đều là `SOLD_OUT`; `ROLLBACK` không chạy lần nào. US2-7.
  Kết quả (24/12): xanh (xem T061).
- [X] T056 [P] [US2] Viết `<ftest>/reservation/PurchaseSameCustomerRaceTest.java` (**C3**): 2 khách, mỗi khách 50 yêu cầu song song, 20 lần: mỗi khách đúng 1 lượt giữ, 49 `ALREADY_RESERVED`; `ROLLBACK` không chạy lần nào. US2-8.
  Kết quả (24/12): xanh (xem T061).
- [X] T057 [P] [US2] Viết `<ftest>/reservation/PurchaseTwoInstancesTest.java` (**C4**): hai `ReserveService` với `LettuceConnectionFactory` và `HikariDataSource` riêng, chia yêu cầu của C1, C2, C3; 20 lần; cùng bất biến; mỗi bản dùng một lớp bọc đếm riêng, tổng số lần `ROLLBACK` của **cả hai bản** bằng 0. US2-9.
  Kết quả (24/12): xanh (xem T061).
- [X] T058 [P] [US2] Viết `<ftest>/reservation/PurchaseDatabaseFailureRaceTest.java` (**C5**): như C2 với trigger làm hỏng khoảng 20% giao dịch, 20 lần; bất biến vẫn đúng, không có nhánh `UNKNOWN` nào. US2-10.
  Kết quả (24/12): xanh (xem T061).
- [X] T059 [P] [US2] Viết `<ftest>/reservation/PurchaseRedisOutageRaceTest.java` (**C7**, thời gian chờ Redis 500 ms): `pause` Redis giữa lúc 20 luồng đang mua, 3 lần: không bán vượt, mỗi khách tối đa một lượt, kho không âm, `sold_quantity` và số dòng outbox khớp lượt giữ, `fs:stock` + tổng số lượng **≤** tổng suất (lệnh đang bay có thể chạy sau khi Redis trở lại, A10); không yêu cầu nào thành công mà thiếu lượt giữ.
  Kết quả (24/12): xanh (xem T061). Thêm khẳng định số lượt giữ ≤ số lần `RESERVE` trả "đã giữ".
- [X] T060 [US2] Viết `<ftest>/redis/LettuceReplayCharacterizationTest.java` với relay TCP bằng JDK (D212): đứt kết nối sau khi Redis đã chạy lệnh, trước khi phản hồi về. In số lần script chạy; khẳng định `RESERVE` trừ tối đa một lần, `ROLLBACK` lặp liên tiếp cộng tối đa một lần, kho không âm. Thêm ca **ghi nhận hạn chế**: `ROLLBACK` chạy lại sau khi khách đã mua lại thì lượt mới bị bỏ khỏi Redis, còn cơ sở dữ liệu vẫn từ chối bán vượt và lượt thứ hai.
  Kết quả (24/12): xanh. Cấu hình của service (`REJECT_COMMANDS`): script chạy **1** lần, client nhận `RedisSystemException`, cả `RESERVE` và `ROLLBACK` không được gửi lại. Cấu hình mặc định của Lettuce: script chạy **2** lần (`RESERVE`: client nhận mã 6; `ROLLBACK`: nhận 0). Ca hạn chế dùng món tổng 2 suất.
- [X] T061 [US2] Chạy `"-Dgroups=concurrency"` **ba lần liên tiếp**, đều xanh; ghi thời gian từng lớp vào `specs/014-fs-giu-suat/tasks.md` (ước lượng cả bộ khoảng 55 giây). Có lần đỏ thì tìm nguyên nhân, không chạy lại cho qua. Nhắc sinh viên vòng L6 với C1 (T033).
  Kết quả (24/12): ba lượt liên tiếp đều 9/9 xanh, tổng theo lớp 158,6 / 74,7 / 72,1 giây (cả lệnh Maven 185 / 98 / 92 giây).
  Thời gian từng lớp (lượt 1 / 2 / 3, giây): `PurchaseOneSlotRaceTest` 3,9 / 1,8 / 1,9; `PurchaseManySlotsRaceTest` 12,9 / 8,0 / 8,7; `PurchaseSameCustomerRaceTest` 2,4 / 3,1 / 2,9; `PurchaseTwoInstancesTest` 7,2 / 6,9 / 7,1; `PurchaseDatabaseFailureRaceTest` 114,5 / 38,4 / 34,7; `PurchaseRedisOutageRaceTest` 17,8 / 16,5 / 16,9.

### Đột biến P2

- [X] T062 [US2] **ĐỘT BIẾN L8, và L5 với C3**, mỗi mã một vòng. L8: tách kiểm kho và trừ kho thành hai lần gọi Redis (`<fmain>/redis/FlashSaleScripts.java`, `<fmain>/reservation/ReserveService.java`) → **C1, C2 và C4 đều phải đỏ** (`PurchaseOneSlotRaceTest`, `PurchaseManySlotsRaceTest`, `PurchaseTwoInstancesTest`). L5: bỏ `SISMEMBER` → C3 (`PurchaseSameCustomerRaceTest`) đỏ. **Có test nào trong bốn test này không đỏ thì hoàn nguyên, DỪNG và báo sinh viên**; không hạ yêu cầu, không tự đổi test.
  Kết quả (24/12): cả bốn lớp C1–C4 đỏ bằng khẳng định; hoàn nguyên đúng mã, chạy lại xanh.
  - L8 (xóa dòng kiểm kho trong Lua, thay bằng `opsForValue().get` rồi so ở Java): `FlashSaleScripts.java` `a8be1a9aba4b2c12db3801149b01f2512e57c0df` → `3076f88aba839787c38c6797f498c5e42da95fe3` → `a8be1a9aba4b2c12db3801149b01f2512e57c0df`; `ReserveService.java` `16132e608d9c8d8dc719bf7d4a34b6886b4cf400` → `cb58f969584324ee471c54bb3c75295614449126` → `16132e608d9c8d8dc719bf7d4a34b6886b4cf400`. Đỏ 5/6: `aHundredCustomersForOneSlotGiveExactlyOneReservation` (`ROLLBACK` 55 lần), `singleSlotOrdersSellExactlyThirty` (70), `mixedQuantitiesNeverSellMoreThanThirtySlots` (87), `oneSlotSharedByTwoInstancesIsSoldOnce`, `thirtySlotsSharedByTwoInstancesAreNotOversold`. Chạy lại 6/6.
  - Lưu ý C4: hai ca đỏ ở khẳng định đấu dây "mỗi bản nhận một nửa" (đếm lần gọi `RESERVE`), đứng trước khẳng định `ROLLBACK`. Chẩn đoán thêm một vòng, tạm dời khẳng định đó xuống cuối (rồi trả tệp test về mã cũ): hai ca đỏ ở `ROLLBACK` 11 và 84 lần.
  - L5 (xóa dòng `SISMEMBER`): `FlashSaleScripts.java` `a8be1a9aba4b2c12db3801149b01f2512e57c0df` → `bbe2f469d3bbfb583f3bd3ad18c6f4a4092b69fa` → `a8be1a9aba4b2c12db3801149b01f2512e57c0df`. Đỏ 1/1: `fiftyParallelRequestsOfOneCustomerGiveOneReservation` (49 `ALREADY_RESERVED` mong đợi, nhận 4). Chạy lại 1/1.
- [X] T063 [US1] **ĐỘT BIẾN S1 và S3**: `<fmain>/reservation/ReserveService.java`, hai biến thể, mỗi biến thể một vòng: S1 không hoàn tác khi `ABSENT` → `ReserveFaultInjectionTest` và C5 đỏ; S3 hoàn tác cả khi `PRESENT` → `ReserveFaultInjectionTest` ca đọc lại thấy lượt giữ đỏ.
  Kết quả (24/12): `ReserveService.java`, mã gốc `16132e608d9c8d8dc719bf7d4a34b6886b4cf400`, hoàn nguyên đúng mã.
  - S1: đột biến `dfb41f8f6e128e1da2c10ae50b5ba50b4759124c`. Đỏ 9/17: 8 ca của `ReserveFaultInjectionTest` (trong đó `aRealWriteFailureLeavesRedisAsBeforeAndNothingInTheDatabase`) và `failedTransactionsGiveTheirSlotsBackAndTheInvariantsHold` (C5). Chạy lại 17/17.
  - S3: đột biến `fc293152ebff06afc164a3936eb8b9de061f54e5`. Đỏ 3/16: `aCommitThatOnlyLooksFailedSucceedsWithTheStoredData` [1], [2], [3] (kho mong 8, nhận 10). Chạy lại 16/16.
- [X] T064 [US1] **ĐỘT BIẾN S2 [SV]**: `<fmain>/reservation/ReserveService.java` hoàn tác cả khi `UNKNOWN` → `ReserveFaultInjectionTest` ca không đọc lại được đỏ.
  Kết quả (sinh viên chạy 24/12): đỏ 2/16, `whenTheReadBackIsImpossibleRedisIsKeptAndTheWarningCanBeReconciled` và `aStepOneRefusalThatCannotBeReadBackAlsoKeepsRedis` (kho mong 8, nhận 10); hoàn nguyên xanh 16/16. Mã băm `ReserveService.java`: `16132e608d9c8d8dc719bf7d4a34b6886b4cf400` → `3b4eeb30ab65aafdd45b44a13ac46d9c9dc0e013` → `16132e608d9c8d8dc719bf7d4a34b6886b4cf400`.
  **Các bước chuẩn bị cho sinh viên (đã chạy, xem Kết quả).** Git Bash ở gốc repo:

  1. Băm: `tr -d '\r' < flashsale-service/src/main/java/vn/giaodoan/flashsale/reservation/ReserveService.java | git hash-object --stdin` → phải là `16132e608d9c8d8dc719bf7d4a34b6886b4cf400`.
  2. Trong `settleFailedWrite`, ngay dưới dòng `case UNKNOWN -> {`, thêm: `giveBackToRedis(customerId, request, reservationId);`
  3. Băm lại → phải khác; ghi mã.
  4. `./mvnw -pl flashsale-service test -Dtest=ReserveFaultInjectionTest` → dự đoán (chưa chạy) đỏ bằng khẳng định: `whenTheReadBackIsImpossibleRedisIsKeptAndTheWarningCanBeReconciled`, `aStepOneRefusalThatCannotBeReadBackAlsoKeepsRedis`.
  5. Hoàn nguyên bằng cách xóa đúng dòng vừa thêm (không `git checkout`, `restore`, `stash`).
  6. Băm lại → đúng mã bước 1; chạy lại lệnh bước 4 → 16/16 xanh.
- [X] T065 [US1] **ĐỘT BIẾN S5 [SV]**: `<fmain>/reservation/ReservationReader.java` bỏ `FOR SHARE` → `ReadBackFenceTest` ca B đang giữ đỏ.
  Kết quả (sinh viên chạy đêm 24/12): đỏ 2/7, `whileTheWritingTransactionIsStillOpenTheAnswerIsUnknownNotAbsent` (mong `UNKNOWN`, nhận `ABSENT`) và `aReadThatStartsDuringTheCommitWaitsForItAndSeesTheReservation` (mong `PRESENT`, nhận `ABSENT`); hoàn nguyên xanh 7/7. Mã băm `ReservationReader.java`: `631ff36b7c9652a1eb49603c467e37972772add0` → `21aaf1b56b0c04315465d8d767207a302953a781` → `631ff36b7c9652a1eb49603c467e37972772add0`.
  **Các bước chuẩn bị cho sinh viên (đã chạy, xem Kết quả).** Git Bash ở gốc repo:

  1. Băm: `tr -d '\r' < flashsale-service/src/main/java/vn/giaodoan/flashsale/reservation/ReservationReader.java | git hash-object --stdin` → phải là `631ff36b7c9652a1eb49603c467e37972772add0`.
  2. Ở hằng `LOCK_ITEM` (dòng 35), bỏ ` FOR SHARE` ở cuối chuỗi SQL.
  3. Băm lại → phải khác; ghi mã.
  4. `./mvnw -pl flashsale-service test -Dtest=ReadBackFenceTest` → dự đoán (chưa chạy) đỏ bằng khẳng định: `whileTheWritingTransactionIsStillOpenTheAnswerIsUnknownNotAbsent`, `aReadThatStartsDuringTheCommitWaitsForItAndSeesTheReservation`.
  5. Hoàn nguyên bằng cách thêm lại ` FOR SHARE` (không `git checkout`, `restore`, `stash`).
  6. Băm lại → đúng mã bước 1; chạy lại lệnh bước 4 → 7/7 xanh.
- [X] T066 [US2] **ĐỘT BIẾN B1 và B2**: hai biến thể, mỗi biến thể một vòng: B1 bỏ Bulkhead ở `<fmain>/reservation/ReserveService.java` → `PurchaseBulkheadTest` đỏ; B2 Redis lỗi mà vẫn ghi cơ sở dữ liệu → `PurchaseRedisDownTest` và C7 đỏ.
  Kết quả (24/12): `ReserveService.java`, mã gốc `16132e608d9c8d8dc719bf7d4a34b6886b4cf400`, hoàn nguyên đúng mã.
  - B1: đột biến `698ee9ec83cd8150cb2f4c6b016ea7a459e540c5`. Đỏ 1/1: `onlyTheConfiguredNumberRunAndTheRestAreRefusedAtOnce` (mong 15, nhận 0). Chạy lại 1/1.
  - B2: đột biến `c8b0fb4e90fc357bdd69b92ade52a8212db9cf27`. Đỏ 6/6: cả 5 ca của `PurchaseRedisDownTest` và `anOutageInTheMiddleOfTheRaceNeverCreatesAReservationRedisDidNotConfirm` (C7, khách có lượt giữ không nằm trong `fs:buyers`). Chạy lại 6/6.

- [X] T067 **⏸ ĐIỂM DỪNG P2**: chạy toàn bộ test `flashsale-service`, ghi số test và thời gian vào `specs/014-fs-giu-suat/tasks.md`; liệt kê tệp của P2 theo tên và task [SV] còn mở. Báo sinh viên và **dừng, chờ sinh viên commit P2 xong mới làm T068** (P3 sửa tiếp `application.yml` và `application-test.yml` mà T052 vừa sửa). Commit gợi ý: `feat(014): đọc lại có hàng rào, hoàn tác nguyên tử, Bulkhead và kiểm đồng thời (P2)`.
  Kết quả (24/12): `./mvnw -pl flashsale-service clean test` xanh, 660 test, 0 trượt, 0 lỗi, 0 bỏ qua, 65 lớp; Maven 5 phút 19 giây.
  Tệp của P2:
  - Mã chính, mới: `flashsale-service/src/main/java/vn/giaodoan/flashsale/reservation/ReservationReader.java`, `flashsale-service/src/main/java/vn/giaodoan/flashsale/config/PurchaseBulkheadConfig.java`.
  - Mã chính, sửa: `flashsale-service/src/main/java/vn/giaodoan/flashsale/reservation/ReserveService.java`, `flashsale-service/src/main/java/vn/giaodoan/flashsale/reservation/ReservationWriter.java`, `flashsale-service/src/main/resources/application.yml`.
  - Test, sửa: `flashsale-service/src/test/resources/application-test.yml`, `flashsale-service/src/test/java/vn/giaodoan/flashsale/reservation/ReserveServiceRollbackTest.java`.
  - Test, mới trong `flashsale-service/src/test/java/vn/giaodoan/flashsale/reservation/`: `ReadBackFenceTest`, `ReserveFaultInjectionTest`, `PurchaseRedisDownTest`, `PurchaseBulkheadTest`, `PurchaseConcurrencyTestBase`, `PurchaseOneSlotRaceTest`, `PurchaseManySlotsRaceTest`, `PurchaseSameCustomerRaceTest`, `PurchaseTwoInstancesTest`, `PurchaseDatabaseFailureRaceTest`, `PurchaseRedisOutageRaceTest`.
  - Test, mới, chỗ khác: `flashsale-service/src/test/java/vn/giaodoan/flashsale/redis/LettuceReplayCharacterizationTest.java`, `flashsale-service/src/test/java/vn/giaodoan/flashsale/support/ScriptSpyRedisTemplate.java`, `ScriptSpyConfig.java`, `TcpRelay.java` (cùng thư mục).
  - Tài liệu: `specs/014-fs-giu-suat/tasks.md`.
  Task [SV]: T033 (vòng C1), T064 (S2), T065 (S5) còn mở lúc dừng; sinh viên đã chạy xong sau đó, trước khi commit P2.
  Sửa thêm sau điểm dừng (24/12, sinh viên duyệt, chỉ mã test):
  - `PurchaseTwoInstancesTest.raceBoth`: hai khẳng định "nhận một nửa" chuyển xuống sau `assertNoRollback` và `assertInvariants`, nội dung giữ nguyên. Đây đúng là thứ tự đã dùng ở vòng chẩn đoán L8 của T062.
  - `flashsale-service/src/test/java/vn/giaodoan/flashsale/support/FlashSaleIntegrationTest.java`: mở một kết nối Redis làm nóng riêng, giới hạn chờ 30 giây, ngay sau khi container chạy. `spring.data.redis.timeout` của service vẫn 500 ms.
  - Chạy lại `./mvnw -pl flashsale-service clean test`: 660 test, 0 trượt, 0 lỗi, 0 bỏ qua; Maven 7 phút 31 giây.
  **Hạn chế**: khi service khởi động lại giữa lúc một phiên đang `ACTIVE`, lượt mua đầu tiên có thể nhận `503 RESERVATION_UNAVAILABLE`, vì kết nối Redis đầu tiên của JVM test mất 784 đến 1276 ms, vượt giới hạn 500 ms. Luồng thường không gặp: bộ lập lịch đã nối Redis khi nạp suất, trước khi phiên mở. Chưa đo trên service thật, và smoke của T089 không đo được; ghi vào mục hạn chế của T090.

---

## Phase P3: Phát sự kiện lên Kafka và hoàn thiện (US3)

**Mục tiêu**: mọi dòng `PENDING` lên `flashsale-events`, không mất khi Kafka ngừng, không cản đường mua.

**Kiểm độc lập**: US3-1 đến US3-9 với Kafka thật. Phụ thuộc P1.

### Nối Kafka

- [X] T068 [US3] Sửa ba khẳng định đã duyệt trong `<ftest>/build/BuildWiringTest.java` đúng như plan.md: khối Compose có `kafka:` và `KAFKA_BOOTSTRAP_SERVERS: kafka:19092`; pom có `spring-boot-starter-kafka` và `testcontainers-kafka`, không ghim `kafka-clients`; `KafkaTemplate` có trên classpath; cập nhật Javadoc. Thấy đỏ. FR-405.
  Kết quả (25/12): đỏ 3/4 bằng khẳng định: `composeServiceFollowsD188`, `modulePomDeclaresKafkaStarterAndTestcontainers`, `kafkaTemplateIsOnTheClasspath`.
- [X] T069 [US3] Thêm `spring-boot-starter-kafka` và `testcontainers-kafka` (test) vào `flashsale-service/pom.xml`, **không ghi phiên bản** (BOM); sửa chú thích cũ nói không có Kafka. Chạy `dependency:tree`, đối chiếu `spring-kafka` 4.1.2, `kafka-clients` 4.2.2, `testcontainers-kafka` 2.0.5; lệch thì **dừng và hỏi**. FR-403.
  Kết quả (25/12): `spring-boot-starter-kafka` 4.1.2, `spring-kafka` 4.1.2, `kafka-clients` 4.2.2, `testcontainers-kafka` 2.0.5: khớp dự kiến.
- [X] T070 [US3] Thêm `spring.kafka` và `app.outbox.publisher` vào `<fres>/application.yml` (sao từ order-service, bỏ `consumer` và `listener`); thêm `spring.kafka.admin.auto-create: false` và `app.outbox.publisher.enabled: false` vào `<ftres>/application-test.yml` (đã duyệt). Mọi test cũ vẫn xanh khi không có Kafka.
  Kết quả (25/12): đã thêm. Test cũ xanh khi không có Kafka (xem T088).
- [X] T071 [US3] Sửa khối `flashsale-service` của `docker-compose.yml` theo contracts/config-delta.md mục 2: `depends_on` `kafka` `service_healthy`, `KAFKA_BOOTSTRAP_SERVERS`, `FLASHSALE_RESERVATION_HOLD`, `FLASHSALE_PURCHASE_MAX_CONCURRENT`, `FLASHSALE_READBACK_LOCK_TIMEOUT`, `FLASHSALE_DB_POOL_SIZE`; vẫn không `ports:`; sửa chú thích đầu khối. T068 xanh. FR-404.
  Kết quả (25/12): `BuildWiringTest` 4/4 xanh; `docker compose --profile gateway config -q` không lỗi. Chưa dựng lại container.

### Bộ phát

- [X] T072 [US3] Tạo `<ftest>/support/KafkaTestSupport.java` và `<ftest>/support/OutboxKafkaIntegrationTest.java` (sao mẫu cùng tên ở `<otest>/support`), image `apache/kafka:4.3.1`; container riêng cho lớp cần `pause`.
  Kết quả (25/12): đã tạo. Thêm hai lớp hỗ trợ ngoài danh sách: `support/OutboxFixtures.java` (chèn dòng outbox với dữ liệu đánh dấu) và `support/LogCapture.java` (quét nhật ký). `OutboxPublisherKafkaDownTest` và `PurchaseToKafkaTest` dùng chung một container Kafka được tạm dừng, tách khỏi container của các lớp còn lại.
- [X] T073 [P] [US3] Viết `<ftest>/outbox/SendFailureClassifierTest.java` và `<ftest>/outbox/OutboxPropertiesTest.java` (sao mẫu từ order-service và payment-service). FR-302, FR-401.
  Kết quả (25/12): với khung rỗng, T073 đến T078 đỏ 35/38 ca, đều bằng khẳng định. Ba ca xanh ngay từ đầu: `theDefaultsAreTheAgreedValues`, `thePublisherCanBeSwitchedOff`, `theServiceStartsSellsAndKeepsTheEventPending`.
- [X] T074 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherTest.java`: khóa = `aggregate_id`, giá trị tương đương `payload`; `SENT` và `sent_at` chỉ sau khi Kafka xác nhận; đánh dấu `SENT` lỗi thì gửi lại; dòng sau cùng khóa không vượt dòng trước chưa `SENT`; dòng `FlashSaleSessionStarted` `PENDING` cũ được phát như mọi dòng. US3-1, US3-4, US3-5, US3-8, FR-307.
  Kết quả (25/12): đỏ trước (xem T073), xanh sau T080: 5/5.
- [X] T075 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherMessageErrorTest.java`: lỗi thông điệp tăng `retry_count`, `last_error` ≤ 500 ký tự, tới 10 lần thì `FAILED`; dòng khác vẫn phát; nhật ký có mã dòng, loại, mã tổng hợp, lỗi. **Quét toàn bộ nhật ký, gồm cả logger của Spring Kafka**, với payload có tên, điện thoại, địa chỉ, chỉ dẫn đánh dấu: không có giá trị đánh dấu nào, và không có chuỗi `payload=` hay `"dishId"` (Spring Kafka chỉ in 100 ký tự đầu nên chỉ tìm giá trị đánh dấu là chưa đủ). Thêm ca lượt phát hỏng vì cơ sở dữ liệu từ chối `UPDATE` với thông báo chứa cả dòng: nhật ký chỉ có tên lớp lỗi. US3-3, US3-9, FR-113, FR-308, SC-009.
  Kết quả (25/12): đỏ trước, xanh 3/3. Sau khi sao nguyên nhật ký của order-service, hai ca quét nhật ký vẫn đỏ vì Spring Kafka in `payload=`; xanh sau khi áp D215.
- [X] T076 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherKafkaDownTest.java`: Kafka `pause` thì dòng giữ `PENDING`, `retry_count` không tăng; `unpause` thì phát hết, 0 mất, trong 10 giây. Quét nhật ký **trong lúc Kafka ngừng** như T075: không giá trị đánh dấu, không `payload=`, không `"dishId"`. US3-2, FR-303, FR-308, SC-007, SC-009.
  Kết quả (25/12): đỏ trước, xanh 1/1. Với nhật ký sao nguyên, ca này cũng đỏ vì `payload=`. Test đặt `max-retries` bằng 2 và chạy 3 lượt khi Kafka ngừng, nên coi nhầm lỗi mạng là lỗi thông điệp sẽ thành `FAILED`. Mọi dòng `SENT` sau 175 ms kể từ khi Kafka chạy tiếp.
- [X] T077 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherConcurrencyTest.java`: hai bộ phát cùng chạy, mỗi dòng được một bản nhận trong một lượt, không chờ nhau. US3-6, FR-304.
  Kết quả (25/12): đỏ trước, xanh 2/2.
- [X] T078 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherStartupTest.java`: service khởi động khi không có Kafka; job chạy theo lịch và tắt được bằng cấu hình; topic `flashsale-events` có 3 partition khi Kafka chạy. FR-305, FR-306.
  Kết quả (25/12): ca khởi động không có Kafka xanh ngay từ đầu (xem T073); các ca còn lại đỏ trước, xanh sau T080.
- [X] T079 [US3] Tạo `<fmain>/config/OutboxProperties.java`, `<fmain>/config/KafkaTopicConfig.java`, `<fmain>/outbox/SendFailureClassifier.java` (sao mẫu order-service) và `<fmain>/config/KafkaProducerConfig.java` (**mới**: bean `ProducerListener` là `LoggingProducerListener` với `setIncludeContents(false)`, D215). T073 xanh.
  Kết quả (25/12): đã tạo; T073 xanh.
- [X] T080 [US3] Tạo `<fmain>/outbox/OutboxRelayRepository.java`, `<fmain>/outbox/OutboxRelay.java`, `<fmain>/outbox/OutboxPublisher.java` (sao mẫu, giữ nguyên thuật toán và SQL). **Nhật ký không sao nguyên** (D215): `OutboxPublisher` chỉ ghi tên lớp ngoại lệ, không truyền đối tượng ngoại lệ; dùng "mã tổng hợp" thay cho "đơn"; trỏ `specs/014-fs-giu-suat/quickstart.md` mục 7. T074 đến T078 xanh. FR-301, FR-308.
  Kết quả (25/12): đã tạo; T074 đến T078 xanh. Sửa thêm chú thích cũ (nói 013 chưa có bộ phát) ở năm tệp: `FlashSaleServiceApplication`, `OutboxEvent`, `OutboxEventRepository`, `OutboxStatus`, `FlashSaleEventWriter`; không đổi mã.
- [X] T081 [US3] Viết `<ftest>/reservation/PurchaseToKafkaTest.java`: mua qua API rồi nhận **đúng một** thông điệp `FlashSaleReserved` khóa = mã giữ chỗ, khớp hợp đồng; Kafka `pause` thì mua vẫn `201` và không bước nào của yêu cầu gọi Kafka; `unpause` thì sự kiện tới và dòng `SENT`. US3-2, SC-007, SC-008.
  Kết quả (25/12): xanh. Viết sau mã chính nên chưa từng đỏ vì hành vi. Lần chạy đầu đỏ do lỗi của test: `verifyNoInteractions` đếm cả lời gọi lúc Spring khởi động; đã thêm `clearInvocations` trước lượt mua.

### Đột biến P3

- [X] T082 [US3] **ĐỘT BIẾN P1**: `<fmain>/outbox/OutboxRelay.java` đánh `SENT` trước khi Kafka xác nhận → `OutboxPublisherTest` hoặc `OutboxPublisherKafkaDownTest` đỏ.
  Kết quả (25/12): đỏ 1/6, 0 lỗi: `OutboxPublisherKafkaDownTest.rowsStayPendingWithoutRetriesAndAreAllPublishedWithinTenSecondsAfterKafkaReturns` (mong `PENDING`, nhận `SENT`); hoàn nguyên, chạy lại xanh 6/6. `OutboxPublisherTest` vẫn xanh lúc đột biến.
  - `OutboxRelay.java`: `c480430fcb9900ab2c79fa936e6f779c520976a1` → `67619a83cfe01491e14526723435a861b58ec94f` → `c480430fcb9900ab2c79fa936e6f779c520976a1`
- [X] T083 [US3] **ĐỘT BIẾN P2**: `<fmain>/outbox/SendFailureClassifier.java` coi mất kết nối là lỗi thông điệp → `OutboxPublisherKafkaDownTest` đỏ.
  Kết quả (25/12): đỏ 7/16, 0 lỗi: `OutboxPublisherKafkaDownTest.rowsStayPendingWithoutRetriesAndAreAllPublishedWithinTenSecondsAfterKafkaReturns` (`retry_count` mong 0, nhận 1); `SendFailureClassifierTest.retriableKafkaErrorsAreTemporaryEvenWhenWrapped` (6 ca); hoàn nguyên, chạy lại xanh 16/16.
  - `SendFailureClassifier.java`: `94d14a7c1b84006b66645326b6af77ec281d10c0` → `331f166dfded8795439841fae123ee53c484d597` → `94d14a7c1b84006b66645326b6af77ec281d10c0`

### Đo, smoke, tài liệu

- [X] T084 Đo câu chọn lô của `<fmain>/outbox/OutboxRelayRepository.java` như D144 (200.000 dòng, 2.500 `PENDING`, `LIMIT 50`) trên PostgreSQL của Testcontainers; ghi kết quả vào `specs/014-fs-giu-suat/tasks.md`. **Trên 150 ms thì dừng và hỏi**, không tự thêm `V2`. D216.
  Kết quả (25/12): **dưới ngưỡng 150 ms, không cần `V2`.** Container `postgres:16` tạm như D144 (không phải Testcontainers, đã xóa), bảng tạo từ `V1`, 200.000 dòng, 2.500 `PENDING`, `LIMIT 50`, `EXPLAIN (ANALYZE, BUFFERS)`, mỗi trường hợp 12 lần (nửa kế hoạch riêng, nửa kế hoạch chung).
  - Mỗi dòng một khóa (như dữ liệu thật của 014, bảng 165 MB): 61,0 đến 90,3 ms. Mỗi khóa 2 đến 3 dòng `PENDING` (gần D144, bảng 151 MB): 56,6 đến 72,6 ms. Không còn dòng `PENDING`: dưới 0,5 ms.
  - Kế hoạch: Nested Loop Anti Join, một lần `Seq Scan` toàn bảng lọc `status <> 'SENT'`, phía ngoài đọc `idx_outbox_events_pending`. Thời gian tăng theo số dòng `SENT` vì chúng không bị xóa.
- [X] T085 [P] Viết `scripts/smoke-014.ps1` theo quickstart.md mục 3 (mẫu `scripts/smoke-013.ps1`), hai món A và B với đúng số liệu ở đó: không mật khẩu hay token cứng, không in dữ liệu cá nhân, dùng phiên riêng và tự dọn. **Chỉ viết, chưa chạy.**
  Kết quả (25/12): đã viết, PowerShell phân tích cú pháp 0 lỗi. **Chưa chạy.** Bước dừng Kafka chỉ chạy khi có tham số `-StopKafka` (quickstart mục 3 đã ghi theo).
- [X] T086 [P] Thêm mục 14 "Tính năng 014" vào `docs/phien-ban-cong-nghe.md`: phiên bản thực từ `dependency:tree`. FR-403.
  Kết quả (25/12): đã thêm mục 14.
- [X] T087 [P] Viết `specs/014-fs-giu-suat/giai-thich-kiem-thu.md` (một trang): bảng truy vết yêu cầu → test → đột biến.
  Kết quả (25/12): đã viết.
- [X] T088 Chạy toàn bộ test của repo (`.\mvnw.cmd test`), ghi số test và thời gian từng module vào `specs/014-fs-giu-suat/tasks.md`; test cũ chỉ đổi ở T004, T068, T070. SC-010.
  Kết quả (25/12): `./mvnw -B -fae -T 2 clean test` (hai module cùng lúc), BUILD SUCCESS, 16 phút 27 giây. **5231 test, 0 trượt, 0 lỗi, 4 bỏ qua.** Thời gian dưới đây là thời gian module theo Maven, có tranh máy với module chạy cùng.

  | Module | Test | Bỏ qua | Thời gian |
  |---|---|---|---|
  | `discovery-server` | 2 | 0 | 1:01 |
  | `api-gateway` | 669 | 1 | 3:55 |
  | `identity-service` | 174 | 0 | 1:16 |
  | `restaurant-service` | 2424 | 0 | 8:07 |
  | `order-service` | 621 | 0 | 6:00 |
  | `event-consumer-common` | 18 | 0 | 0:35 |
  | `payment-service` | 623 | 3 | 4:41 |
  | `flashsale-service` | 700 | 0 | 6:19 |

  `flashsale-service` từ 660 (T067) lên 700 test. Ở P3 chỉ hai tệp test cũ đổi: `BuildWiringTest.java` (T068) và `application-test.yml` (T070).

- [X] T089 **Hỏi sinh viên** trước, rồi chạy `scripts/smoke-014.ps1` một lần ở chế độ Docker; xem topic `flashsale-events` trên Kafka UI (US3-7); đếm dòng `FlashSaleSessionStarted` `PENDING` trước và sau (US3-8). Ghi kết quả vào `specs/014-fs-giu-suat/tasks.md`. Sinh viên chưa đồng ý thì để trống.
  Lượt mua đầu trong smoke **không** đo được hạn chế `503` ở T067: bộ lập lịch đã nối Redis khi nạp suất, trước khi phiên mở.
  Kết quả phần US3-8 (25/12, smoke chưa chạy): dòng `FlashSaleSessionStarted` trước khi bản 014 chạy là 1 `PENDING`, 0 `SENT`; sau khi chạy là 0 `PENDING`, 1 `SENT`, `retry_count` 0. Topic `flashsale-events` có 3 partition và 1 thông điệp.
  Kết quả smoke (25/12, **sinh viên chạy tay**, chế độ Docker, `-StopKafka`): 31 bước kiểm, 31 đạt, 0 trượt, 108 giây. Lần chạy trước đó dừng ở V1 vì nhập sai mật khẩu Admin (`401`), chưa tạo dữ liệu.
  - Mua A 2 suất rồi 1 suất đều `201`; `fs:stock` của A = 0; `sold_quantity` của A, B = 3, 0 (trước bước dừng Kafka).
  - Từ chối đúng mã: `ALREADY_RESERVED`, `LIMIT_EXCEEDED`, `SOLD_OUT`, `401`, `403`. 8 yêu cầu cùng lúc: 3 lần `429`, 5 lần `409`.
  - Topic có 2 `FlashSaleReserved` và 1 `FlashSaleSessionStarted` của phiên thử (đếm trước bước dừng Kafka).
  - Kafka dừng: mua B `201` (620 ms), dòng outbox `PENDING`, `retry_count` 0; bật lại: `SENT`, `retry_count` 0, sau 8,9 giây kể từ lệnh start.
  - Nhật ký: 0 dấu hiệu lộ thông tin nhận hàng. Phiên thử đã dọn.
  - Lượt mua đầu 521 ms: chỉ ghi nhận, không dùng để kết luận về hạn chế `503`.
  - US3-7: sinh viên xem Kafka UI, thấy 5 thông điệp trên `flashsale-events`.
- [X] T090 Viết `specs/014-fs-giu-suat/tinh-nang-014-ket-qua.md`: kết quả test, số đo, kết quả đột biến, bảng biến dạng đường (T027), và hạn chế: A10; D211 (quá `lock_timeout`); D212 (suất kẹt, và `ROLLBACK` gửi lại sau khi khách mua lại xóa nhầm lượt mới trên Redis); tối đa khoảng 5 giây đầu phiên khách có thể nhận "phiên chưa mở" vì bộ lập lịch quét mỗi 5 giây, và người khác có thể thấy hết suất tạm thời (D209; khi demo đặt `FLASHSALE_LIFECYCLE_INTERVAL=1s`); lượt giữ chưa được hoàn kho cho tới 015.
  Thêm vào hạn chế: lượt mua đầu có thể nhận `503` khi service khởi động lại giữa phiên đang `ACTIVE` (T067); chưa đo trên service thật.
  Kết quả (25/12): đã viết. Thêm hạn chế: thời gian câu chọn lô outbox tăng theo số dòng `SENT` (số đo ở T084).
- [X] T091 Cập nhật `docs/tien-do-thiet-ke-csdl.md`: 014 đã xong gì, quyết định mới D205–D222, việc chuyển sang 015 (điều kiện bên nhận ở contracts/flashsale-reserved-event.md mục 4, FR-131).
  Kết quả (25/12): thêm một dòng "Cập nhật 2026-12-25" ở đầu tệp và mục 24; các phần khác không đổi.
- [X] T092 Rà yêu cầu: mỗi FR, SC, kịch bản của `specs/014-fs-giu-suat/spec.md` có test hoặc bằng chứng trong bảng của T087; thiếu thì bổ sung.
  Kết quả rà lần đầu (25/12), khi đó còn mở, chờ sinh viên quyết: mọi FR, SC và kịch bản đều có test hoặc bằng chứng trong bảng của T087, trừ bốn chỗ thiếu một phần dưới đây. Chưa thêm test, chưa sửa mã chính.
  - G1 (SC-003): các ca `400`, `401`, `403`, `404` không khẳng định cơ sở dữ liệu không đổi; `401`, `403` chỉ kiểm `fs:stock`.
  - G2 (US3-9, FR-308): không test nào khẳng định dòng nhật ký tổng kết của lượt phát (số dòng đã phát, số dòng lỗi). Chỉ có bằng chứng là nhật ký khi chạy Docker.
  - G3 (FR-401): không test nào kiểm Gateway từ chối khởi động khi `FLASHSALE_PURCHASE_RATE` hoặc `FLASHSALE_PURCHASE_BURST` sai, hay hai biến này đổi được ngưỡng.
  - G4 (Edge Cases, giá lệch): không test nào đặt giá trong Redis khác giá trong cơ sở dữ liệu. Mã lấy đơn giá từ `RETURNING i.sale_price`, không đọc giá ở Redis.
  Kết quả sau khi bổ sung (25/12), sinh viên duyệt thêm test cho cả bốn và phương án A cho G3 (D223): **đủ G1 đến G4**.
  - G1: `ReservationControllerTest`, năm test của `400`, `401`, `403`, `404` khẳng định thêm `fs:stock`, `fs:buyers`, `sold_quantity`, số lượt giữ và số dòng outbox không đổi. Xanh ngay từ đầu, **chưa từng đỏ**.
  - G2: `OutboxPublisherTest` và `OutboxPublisherMessageErrorTest` mỗi lớp thêm 1 ca, `OutboxPublisherKafkaDownTest` thêm khẳng định: dòng tổng kết đúng số dòng đã phát và số dòng lỗi, không có nội dung sự kiện. Xanh ngay từ đầu, **chưa từng đỏ**.
  - G4: `ReserveServiceTest` thêm 1 ca: giá trong `fs:item` lệch thì phản hồi, lượt giữ và sự kiện outbox vẫn lấy giá trong cơ sở dữ liệu. Xanh ngay từ đầu, **chưa từng đỏ**.
  - G3: `PurchaseRateLimitConfigTest` (mới, 10 ca). **Đỏ trước khi sửa mã:** `2,0`, `5,4`, `5,2` vì Gateway vẫn khởi động (0/40, 8/40 và 40/40 lượt mua qua; `5,2` mất hẳn giới hạn). Năm ca `0,5`, `-1,5`, `2,-1`, `abc,5`, `2,abc` không khởi động sẵn, nhưng đỏ khi test đòi lỗi nêu đúng cấu hình này. **Sau khi sửa** `GatewayProperties.java` và `application.yml`: 10/10 xanh. Hai ca giá trị hợp lệ và giá trị mặc định chưa từng đỏ vì mã chính.
  - Chạy lại toàn bộ (25/12, số của Maven): `flashsale-service` 703, 0 lỗi. `api-gateway` 679, 1 bỏ qua: lượt đầu 2 lỗi `SocketException` ở `PurchasePathVariantsTest` (test của P1, chạy trước lớp mới), lượt thứ hai 0 lỗi, lặp riêng lớp đó 6 lần đều xanh. Coi là chập chờn, chưa sửa test; xem mục 3 của `giai-thich-kiem-thu.md`.
- [X] T093 **⏸ ĐIỂM DỪNG CUỐI**: so `git status` với T001 để bảo đảm không đụng tệp ngoài phạm vi; liệt kê tệp của P3 theo tên; báo sinh viên những task [SV] còn mở trong `specs/014-fs-giu-suat/tasks.md`. Commit gợi ý (khi được yêu cầu): `feat(014): bộ phát outbox Kafka cho flashsale-service, Compose, tài liệu (P3)`. Sau đó mới `/speckit-converge`.
  Kết quả (25/12): so với T001, ngoài các tệp dưới đây không có tệp nào khác đổi. Không còn task [SV] mở. Danh sách cập nhật sau T092 và D223: thêm 8 tệp (36 lên 44).
  Tệp của P3 (44):
  - Mã chính, sửa: `flashsale-service/pom.xml`, `flashsale-service/src/main/resources/application.yml`; chỉ chú thích, trong `flashsale-service/src/main/java/vn/giaodoan/flashsale/`: `FlashSaleServiceApplication.java`, `outbox/FlashSaleEventWriter.java`, `outbox/OutboxEvent.java`, `outbox/OutboxEventRepository.java`, `outbox/OutboxStatus.java`.
  - Mã chính, mới, trong `flashsale-service/src/main/java/vn/giaodoan/flashsale/`: `config/KafkaProducerConfig.java`, `config/KafkaTopicConfig.java`, `config/OutboxProperties.java`, `outbox/OutboxPublisher.java`, `outbox/OutboxRelay.java`, `outbox/OutboxRelayRepository.java`, `outbox/SendFailureClassifier.java`.
  - Gateway (D223), sửa: `api-gateway/src/main/java/vn/giaodoan/gateway/config/GatewayProperties.java`, `api-gateway/src/main/resources/application.yml`; test, mới: `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/PurchaseRateLimitConfigTest.java`.
  - Test, sửa: `flashsale-service/src/test/java/vn/giaodoan/flashsale/build/BuildWiringTest.java`, `flashsale-service/src/test/resources/application-test.yml`; sửa ở T092: `flashsale-service/src/test/java/vn/giaodoan/flashsale/reservation/ReservationControllerTest.java`, `flashsale-service/src/test/java/vn/giaodoan/flashsale/reservation/ReserveServiceTest.java`.
  - Test, mới, trong `flashsale-service/src/test/java/vn/giaodoan/flashsale/`: `outbox/OutboxPropertiesTest.java`, `outbox/OutboxPublisherConcurrencyTest.java`, `outbox/OutboxPublisherKafkaDownTest.java`, `outbox/OutboxPublisherMessageErrorTest.java`, `outbox/OutboxPublisherStartupTest.java`, `outbox/OutboxPublisherTest.java`, `outbox/SendFailureClassifierTest.java`, `reservation/PurchaseToKafkaTest.java`, `support/KafkaTestSupport.java`, `support/LogCapture.java`, `support/OutboxFixtures.java`, `support/OutboxKafkaIntegrationTest.java`.
  - Gốc: sửa `docker-compose.yml`; mới `scripts/smoke-014.ps1`.
  - Tài liệu, sửa: `docs/phien-ban-cong-nghe.md`, `docs/tien-do-thiet-ke-csdl.md`, `specs/014-fs-giu-suat/quickstart.md`, `specs/014-fs-giu-suat/tasks.md`, `specs/014-fs-giu-suat/research.md`, `specs/014-fs-giu-suat/contracts/gateway-delta.md`, `specs/014-fs-giu-suat/contracts/config-delta.md`; mới: `specs/014-fs-giu-suat/giai-thich-kiem-thu.md`, `specs/014-fs-giu-suat/tinh-nang-014-ket-qua.md`.
- [X] T094 Sau khi commit P3, sinh viên yêu cầu: gộp tiêu đề và thân vào một lần `write` ở hàm `send` của `api-gateway/src/test/java/vn/giaodoan/gateway/ratelimit/PurchasePathVariantsTest.java` và của `flashsale-service/src/test/java/vn/giaodoan/flashsale/reservation/ReservationPathVariantsTest.java` (cùng cách gửi); sửa "D205–D222" thành "D205–D223" ở `specs/014-fs-giu-suat/plan.md`.
  Kết quả (25/12): không đổi khẳng định, không thêm retry, không nuốt ngoại lệ, không đổi mã chính. Chạy lặp, mỗi lần một JVM mới, hai lớp chạy cùng lúc: `PurchasePathVariantsTest` (10 ca) **10/10 lần xanh**, `ReservationPathVariantsTest` (14 ca) 5/5 lần xanh. Không chạy lại toàn bộ hai module.
  **Chưa chứng minh đã hết chập chờn:** trước khi sửa, lớp này cũng xanh 6/6 lần khi lặp riêng, lỗi chỉ thấy ở một lượt chạy toàn bộ hai module cùng lúc. Nguyên nhân (Gateway đóng kết nối trước khi nhận phần thân) vẫn là suy đoán. Cách sửa bỏ khoảng hở giữa hai lần ghi; nếu còn `SocketException` thì phải tìm nguyên nhân khác.

---

## Phụ thuộc và thứ tự

- **P1 → P2 → P3**. P3 chỉ cần mã của P1, nhưng làm sau P2 để lõi đúng trước khi phát sự kiện.
- **Trong P1**: T001 → nền (T002–T008) → Lua (T009–T011) → dữ liệu và giao dịch (T012–T016) → dịch vụ, API (T017–T022). Gateway (T023–T026) độc lập với mã service; T027 cần T020 và T025. Đột biến sau khi test liên quan xanh; T043 cuối.
- **Trong P2**: T044–T047 → T048, T049 → T050–T052 → T053 → T054–T060 → T061 → đột biến → T067 (**dừng, chờ sinh viên commit P2**).
- **Trong P3**: T068–T071 → T072 → T073–T078 → T079, T080 → T081 → đột biến, đo, tài liệu → T088 → T089 → T090–T093.
- Implement **dừng** ở T043, T067 và T093, và ở mọi chỗ ghi "dừng và hỏi" (T027, T062, T069, T084, T089).
- Bốn mã [SV] (L6 ở T033, R1 ở T035, S2 ở T064, S5 ở T065) còn mở không chặn Claude làm Phase sau, nhưng phải xong trước khi coi SC-005 là đạt.

## Làm song song được

- Nền: T002, T006, T008. Lua: T009 với T010. Dữ liệu: T012, T014, T015.
- Dịch vụ: T017, T018, T020, T022. Gateway: T023, T024, T025, song song với toàn bộ phần service.
- P2: T044, T046, T048, T050; sau T053 thì T054–T059.
- P3: T073–T078; T085, T086, T087.
- **Không** chạy song song hai đột biến, không chạy test khác khi đang có đột biến, và không chạy test khác khi đang đo T061 hoặc T084.

## Chiến lược

1. **MVP là P1**: khách mua được, không bán vượt, sự kiện đã nằm trong outbox. Dừng để sinh viên duyệt.
2. **P2** thêm phần chứng minh của đề tài: xử lý lỗi và kiểm đồng thời. Dừng để sinh viên commit P2.
3. **P3** nối sang 015 qua Kafka.

---

## Phase P4: Convergence

- [X] T095 Tìm nguyên nhân rồi sửa ca chập chờn `twentyOneSlowConcurrentCallsFillTheBulkheadAndSomeGet503Immediately` của `flashsale-service/src/test/java/vn/giaodoan/flashsale/restaurant/RestaurantLookupClientTest.java` (test của 013, sinh viên cho phép sửa đúng ca này, không sửa mã chính): phân biệt lời gọi bị Bulkhead từ chối với lời gọi hết giờ; kiểm lại bằng đột biến bỏ hiệu lực Bulkhead; chạy toàn bộ `flashsale-service` và `api-gateway` cùng lúc một lần. per SC-010 (partial)
  Kết quả (25/12): test đã sửa và kiểm lại. Lượt chạy toàn bộ đầu tiên sau khi sửa **còn đỏ ở hai test khác**, khi đó dừng và hỏi sinh viên. Lượt kế tiếp, chạy lần lượt trên máy đã giảm tải, **cả hai module xanh**.
  - **Lượt đỏ dẫn tới task này** (`/speckit-converge`, hai module cùng lúc, 10 phút 02 giây): `api-gateway` 679, 0 lỗi, 1 bỏ qua; `flashsale-service` 703, **1 trượt**. Một lời gọi bị Bulkhead từ chối đúng; bảy lời gọi khác qua được Bulkhead rồi hết giờ của TimeLimiter (3 giây), dù máy chủ giả chỉ trễ 1,5 giây. Test cũ gộp cả hai loại rồi đòi dưới 1 giây (đo được 3,09 giây).
  - **Nguyên nhân bảy lời gọi chậm: chưa rõ.** Đặt phần đo tạm (lúc máy chủ giả nhận và trả từng yêu cầu, thời gian từng lời gọi) rồi chạy lại: lặp riêng lớp này 10/10 lần xanh; chạy cùng lúc với toàn bộ `api-gateway` 1 lần xanh (`api-gateway` 679, 0 lỗi, 1 bỏ qua). Cả 11 lần: 20 lời gọi xong trong 1,5 đến 1,7 giây, 1 lời gọi bị Bulkhead từ chối sau 116 đến 157 ms, không lời gọi nào hết giờ. Không có bằng chứng lỗi ở mã chính. Đã gỡ phần đo tạm; mã băm của hai tệp test trở lại như trước.
  - **Sửa một test cũ của 013** (sinh viên duyệt), chỉ ca này của `RestaurantLookupClientTest.java`. Loại lỗi của từng lời gọi lấy từ nhật ký theo tên luồng. Bị Bulkhead từ chối: ít nhất một lời gọi, mỗi lời gọi dưới 1 giây. Hết giờ: dưới 3,5 giây. Loại lỗi khác thì đỏ. Giữ `requestCount` ≤ 20. Không thêm retry, không sửa mã chính. Mã băm của tệp: `f18c85c61927fe5bdb46b7dc162395c8c8419aad` thành `d2c450518df705c6622c6f3d12e30f2a9565eaef`.
  - Kiểm nhánh hết giờ: đặt TimeLimiter 1 giây bằng biến môi trường, 20 lời gọi hết giờ và 1 bị Bulkhead từ chối, test xanh.
  - **Đột biến** `maxConcurrentCalls: 20` thành `1000` ở `flashsale-service/src/main/resources/application.yml`: lớp này 10 test, 2 trượt, là `twentyOneSlowConcurrentCallsFillTheBulkheadAndSomeGet503Immediately` (không lời gọi nào bị Bulkhead từ chối) và `theLiveConfigurationIsThatOfD81` (kiểm cấu hình). Mã băm trước `cdf0685468d8d27cd334fc9217348dd4c18eaf3c`, lúc đột biến `59e94fe8dc1e31e21d2e4ae10cb7257bf5b6ce6f`, sau hoàn nguyên `cdf0685468d8d27cd334fc9217348dd4c18eaf3c`; chạy lại 10/10 xanh.
  - **Lượt toàn bộ sau khi sửa** (hai module cùng lúc, một lần, 15 phút 04 giây): `api-gateway` 679, **1 trượt**, 1 bỏ qua; `flashsale-service` 703, **1 trượt**; `SocketException` 0 lần; `RestaurantLookupClientTest` 10/10 xanh. Không chạy lại. Hai test trượt không thuộc phần đã sửa:
    - `CorrelationIdWebFilterTest.generatesUuidWhenHeaderMissing` (test có từ tính năng api-gateway): nhận `503` thay vì `200`. Nhật ký: Gateway không kiểm được trạng thái thu hồi token vì `RedisConnectionFailureException`, sau 5,2 giây.
    - `LoadSkipsLoadedItemsTest.ifTheSecondBatchFailsNothingIsWrittenToRedisNotEvenTheFirstBatch` (test của 013): bộ nạp báo `LoadFailedException` khi chưa gọi restaurant-service lần nào (đợi 2 lần, thấy 0). Trong mã, bước trước lời gọi đó là đọc Redis; test không ghi lại nguyên nhân của ngoại lệ, nên lỗi Redis là suy luận, chưa chứng minh.
  - **Lượt xanh** (25/12, 15:58, một lần, sinh viên yêu cầu): `./mvnw -B -fae -pl flashsale-service,api-gateway clean test`, hai module **lần lượt**, sinh viên đã đóng bớt ứng dụng và dừng Compose, RAM trống trước khi chạy 3865 / 16108 MB. `api-gateway` 679, 0 lỗi, 1 bỏ qua; `flashsale-service` 703, 0 lỗi; `SocketException` 0 lần; 11 phút 31 giây. Không sửa gì giữa lượt đỏ và lượt này.
  - **SC-010:** đạt ở lượt chạy cả repo của T088, và đạt lại cho hai module này ở lượt xanh trên, với điều kiện chạy lần lượt trên máy đã giảm tải. Sau T094 chưa có lượt nào chạy hai module **cùng lúc** mà cả hai cùng xanh.
  - `order-service/src/test/java/vn/giaodoan/order/restaurant/RestaurantLookupClientTest.java` có ca cùng tên với cùng điểm yếu (gộp lời gọi hết giờ vào nhóm bị Bulkhead từ chối). Không sửa ở 014.
