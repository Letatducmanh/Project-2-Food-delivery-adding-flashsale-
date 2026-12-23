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

- [ ] T001 Ghi trạng thái nền: chạy test `flashsale-service` và `api-gateway`, ghi số test xanh vào dòng "Kết quả" dưới task này trong `specs/014-fs-giu-suat/tasks.md`; lưu `git status --porcelain` vào thư mục scratch (ngoài repo) để so sánh ở T093.
- [ ] T002 [P] Thêm test vào `<ftest>/config/FlashSalePropertiesTest.java` cho nhóm `purchase`: mặc định `hold` 5 phút, `max-concurrent` 20, `readback.lock-timeout` 1 giây, `readback.attempts` 2, `readback.backoff` 100 ms; đổi được bằng biến môi trường; `hold` ≤ 0, `max-concurrent` < 1, `lock-timeout` ≤ 0, `attempts` < 1, `backoff` < 0 thì không khởi động. FR-108, FR-401.
- [ ] T003 Thêm record `Purchase` vào `<fmain>/config/FlashSaleProperties.java` và khối `app.flashsale.purchase` vào `<fres>/application.yml` theo contracts/config-delta.md mục 1. T002 xanh.
- [ ] T004 Sửa khẳng định đã duyệt trong `<ftest>/web/ErrorEnvelopeTest.java` (`errorCodesAreExactlyThoseOfTheContract`): tập 15 mã cũ cộng `SESSION_NOT_STARTED`, `SESSION_ENDED`, `ITEM_WITHDRAWN`, `LIMIT_EXCEEDED`, `ALREADY_RESERVED`, `SOLD_OUT`, `PURCHASE_BUSY`, `RESERVATION_UNAVAILABLE` = 23 mã, vẫn `isEqualTo`; cập nhật chú thích trỏ hợp đồng 014. Thấy đỏ. FR-405.
- [ ] T005 Thêm 8 mã vào `<fmain>/web/ErrorCode.java`; dùng lại `details` đã có từ 013 ở `ApiException` và `<fmain>/web/GlobalExceptionHandler.java`, không sửa hai lớp này. T004 xanh.
- [ ] T006 [P] Thêm ca vào `<ftest>/security/RoleInterceptorTest.java`: `/reservations` và `/reservations/1` với `CUSTOMER` thì qua; `MERCHANT`, `ADMIN` thì 403; thiếu hoặc sai `X-User-Id` thì 401 (401 trước 403). Không đổi ca cũ. FR-102.
- [ ] T007 Thêm hai luật `/reservations`, `/reservations/**` đòi `CUSTOMER` vào `<fmain>/security/RoleInterceptor.java`. T006 xanh.
- [ ] T008 [P] Thêm hỗ trợ test vào `<ftest>/support/FlashSaleFixtures.java` và `<ftest>/support/FlashSaleIntegrationTest.java`: `asCustomer(userId, request)`; tạo phiên `ACTIVE` với món (tổng suất, hạn mức tùy chọn) và nạp khóa Redis bằng script nạp thật của 013; ảnh chụp trạng thái (`fs:stock`, `fs:buyers`, hạn khóa, `sold_quantity`, số lượt giữ, số dòng outbox) để so trước và sau.

### Script Lua

- [ ] T009 [P] [US1] Viết `<ftest>/redis/ReserveScriptTest.java` (Redis 8 thật) theo contracts/redis-scripts.md mục 2: mỗi mã 0–7 ít nhất một ca; thiếu từng khóa (`fs:item`, `fs:stock`, `fs:session`) → 1; `now == startAt` mua được, `now == endAt` → 3; `q == maxPerCustomer` qua, `+1` → 5; `stock == q` qua và về `"0"`, sau đó → 7; nhiều điều kiện cùng sai thì theo đúng thứ tự; mọi từ chối không đổi khóa nào kể cả hạn sống, không tạo khóa; `PEXPIRETIME` của `fs:buyers` bằng của `fs:stock`, và bằng `endAt` + `ARGV[4]` khi `fs:stock` không có hạn (`ARGV[4]` là khoảng `key-ttl-after-end` tính bằng mili giây, script tự cộng); chạy lặp cùng khách không trừ thêm. FR-104, FR-105, FR-106.
- [ ] T010 [P] [US1] Viết `<ftest>/redis/RollbackScriptTest.java`: khách còn trong tập → 1, cộng đúng `q`; khách không còn → 0, không cộng; chạy hai lần chỉ cộng một lần; `fs:stock` đã mất → 2, không tạo lại, khách được bỏ khỏi tập. US1-18, FR-116.
- [ ] T011 [US1] Dùng lại `FlashSaleKeys.buyers(itemId)` đã có từ 013; thêm `RESERVE`, `ROLLBACK` vào `<fmain>/redis/FlashSaleScripts.java` đúng từng bước của hợp đồng. T009, T010 xanh.

### Kiểm dữ liệu, giao dịch, sự kiện

- [ ] T012 [P] [US1] Viết `<ftest>/reservation/PurchaseValidatorTest.java` theo bảng contracts/purchase-api.md mục 2 (mẫu `<otest>/order/PlaceOrderRequestValidationTest.java`): `itemId` nguyên dương; `quantity` bắt buộc 1–99; tên 1–100; điện thoại bỏ khoảng trắng và dấu chấm rồi khớp `0[0-9]{9}`; đường 1–255; phường/xã, tỉnh/thành 1–100; chỉ dẫn ≤ 255, rỗng thành `null`; gom mọi lỗi vào một `400`; thông báo không lặp lại giá trị đã gửi. US1-9, FR-103.
- [ ] T013 [US1] Tạo `<fmain>/reservation/PurchaseRequest.java` và `<fmain>/reservation/PurchaseValidator.java` (sao mẫu `<omain>/order/PlaceOrderValidator.java`). T012 xanh.
- [ ] T014 [P] [US1] Viết `<ftest>/reservation/ReservationWriterTest.java` (PostgreSQL thật): ghi đủ lượt giữ (`RESERVED`, đơn giá = giá sale trong cơ sở dữ liệu, `expires_at` = `created_at` + H), `sold_quantity` tăng đúng `q` và `version` không đổi, đúng một dòng outbox; phiên `SCHEDULED`, `ENDED`, `CANCELLED` hoặc món không `APPROVED` thì báo đúng lý do và không ghi gì; **ghi outbox lỗi (trigger do test tạo và xóa) thì không có lượt giữ, `sold_quantity` không đổi**; đổi H thì lượt mới theo H mới, lượt cũ giữ nguyên; **`now` có phần lẻ dưới mili giây** thì `expiresAt` trong kết quả, trong payload outbox và trong dòng đọc lại từ cơ sở dữ liệu bằng nhau; **phiên vừa mở giữa `UPDATE` 0 dòng và câu đọc trạng thái** (`JdbcTemplate` bọc trong test đổi phiên bằng kết nối khác ngay trước câu đọc) → `UPDATE` chạy lại đúng một lần và giữ suất thành công; chạy lại vẫn 0 dòng → `RESERVATION_UNAVAILABLE`, không ghi gì. US1-14, US1-15, US1-17, FR-107, FR-108.
- [ ] T015 [P] [US1] Viết `<ftest>/reservation/FlashSaleReservedPayloadTest.java`: tập khóa JSON đúng **bằng** bảng contracts/flashsale-reserved-event.md mục 2 (không thừa, không thiếu, không có phí giao); `dishImageUrl` đúng `flash_sale_items.dish_image_url`, và là `null` (khóa vẫn có mặt) khi món không có ảnh; `eventId` bằng mã dòng outbox; `aggregate_type` `FlashSaleReservation`, `aggregate_id` = mã giữ chỗ, topic `flashsale-events`; `deliveryNote` `null` khi không có. FR-130.
- [ ] T016 [US1] Tạo `<fmain>/reservation/ReservationReservedEvent.java` (dựng payload), thêm hằng `public` `RESERVATION_AGGREGATE` vào `<fmain>/outbox/OutboxEvent.java` và đổi hằng topic `SESSION_EVENTS_TOPIC` thành `public` (gói `reservation` cần dùng), tạo `<fmain>/reservation/ReservationWriter.java` (D209: `UPDATE … FROM flash_sale_sessions … RETURNING` là câu **đầu tiên**, trả cả `dish_image_url`; 0 dòng mà đọc lại thấy `ACTIVE` và `APPROVED` thì chạy lại `UPDATE` đúng một lần; rồi `INSERT` lượt giữ, rồi `INSERT` outbox; `TransactionTemplate` và JDBC). T014, T015 xanh.

### Dịch vụ và API

- [ ] T017 [P] [US1] Viết `<ftest>/reservation/ReserveServiceTest.java` (PostgreSQL, Redis thật, đồng hồ giả): luồng của "Independent Test" US1; từng lý do từ chối ở Lua (US1-2 đến US1-8) để nguyên Redis và cơ sở dữ liệu; `ALREADY_RESERVED` kèm `reservationId` và `expiresAt` của **chính khách**, không bao giờ của khách khác; không tra được thì không kèm và có `WARN`; **phép tra bị lỗi cơ sở dữ liệu** → vẫn `409`, không `details`, có `WARN`, Redis không đổi; hai món độc lập (US1-13); món chưa nạp → `ITEM_NOT_FOUND`; khóa mất khi phiên `ACTIVE` → `ITEM_NOT_FOUND` và có `WARN`; không gọi restaurant-service. FR-110, FR-111, FR-112, FR-114, FR-115.
- [ ] T018 [P] [US1] Viết `<ftest>/reservation/ReserveServiceRollbackTest.java`: phiên không `ACTIVE` trong cơ sở dữ liệu → đúng mã (A11) và Redis về như trước (US1-17); **không mở được giao dịch** (`PlatformTransactionManager` giả ném `CannotCreateTransactionException`) → Redis về như trước, `503 RESERVATION_UNAVAILABLE`; **pool cạn thật**: `HikariDataSource` cỡ 1, `connection-timeout` 250 ms, test giữ hết kết nối → đúng `CannotCreateTransactionException`, cùng kết quả như trên; `UPDATE` chạy lại vẫn 0 dòng (T014) → Redis về như trước, `503`. FR-109 (ngoại lệ).
- [ ] T019 [US1] Tạo `<fmain>/reservation/ReservationLookup.java` (lượt giữ chưa `RELEASED` theo món và khách) và `<fmain>/reservation/ReserveService.java` với `purchase(long customerId, String body)`: kiểm dữ liệu → `RESERVE` → `ReservationWriter` → kết quả; `now` lấy một lần từ `Clock` và **cắt về mili giây ngay** (`truncatedTo(ChronoUnit.MILLIS)`). `ReservationLookup` lỗi thì vẫn `409` không `details`, có `WARN`. Hoàn tác ngay khi `ReservationWriter` từ chối ở bước 1 (D209) hoặc không mở được giao dịch (cờ "hàm trong giao dịch đã bắt đầu", D210). Lỗi cơ sở dữ liệu khác tạm trả `503`, **không** hoàn tác, có `WARN`. T017, T018 xanh.
- [ ] T020 [P] [US1] Viết hai lớp. (1) `<ftest>/reservation/ReservationControllerTest.java` (MockMvc): `201` đúng hình dạng, không `Location`; `400`, `401`, `403`, `404`, sáu mã `409`, `405`, `415` (`text/plain` và thiếu `Content-Type`, mã `VALIDATION_ERROR`) đúng phong bì; khách luôn lấy từ `X-User-Id` dù thân có trường khách. (2) `<ftest>/reservation/ReservationPathVariantsTest.java`: **socket thô tới cổng thật** của service (`RANDOM_PORT`, qua Tomcat, không MockMvc), gửi cả 9 biến dạng của contracts/gateway-delta.md mục 5 (dạng sau `StripPrefix`) và `/x/reservations`, in mã trả từng ca; `/reservations/`, `/Reservations`, `/x/reservations` → `404` và không đổi kho. Mọi đường mà T025 thấy được chuyển tiếp phải có trong lớp này (đối chiếu ở T027). FR-101, FR-102, SC-003, US1-10.
- [ ] T021 [US1] Tạo `<fmain>/reservation/ReservationController.java` (`POST /reservations`, `consumes = application/json`, `@RequestBody String`). T020 xanh.
- [ ] T022 [P] [US1] Viết `<ftest>/reservation/PurchaseLogLeakTest.java`: gửi tên, điện thoại, địa chỉ, chỉ dẫn đánh dấu qua các đường thành công, sai dữ liệu, từ chối, lỗi cơ sở dữ liệu; quét nhật ký và thân lỗi không thấy giá trị nào. US1-16, FR-113, SC-009.

### Gateway

- [ ] T023 [P] [US1] Thêm ca vào `<gtest>/security/FlashSaleRoutesTest.java`: `CUSTOMER` `POST /reservations` tới máy chủ giả với `path = /reservations`; `MERCHANT`, `ADMIN` → 403; không token → 401 với mọi phương thức. Không đổi ca cũ. FR-102.
- [ ] T024 [P] [US2] Viết `<gtest>/ratelimit/PurchaseRateLimitTest.java` (mẫu `<gtest>/ratelimit/RateLimitTest.java`): gửi dồn vượt ngưỡng → `429` đúng phong bì và máy chủ giả không nhận yêu cầu bị chặn; khách B không bị ảnh hưởng; đường khác của flashsale-service vẫn mức 10/20; khóa Redis có mã route `flashsale-service-purchase`; thân trên 16KB → `413`. Ngưỡng tính theo số ranh giới giây (D217) để không chập chờn. US2-1 đến US2-3, FR-201, SC-006.
- [ ] T025 [P] [US2] Viết `<gtest>/ratelimit/PurchasePathVariantsTest.java` (socket thô, mẫu `<gtest>/security/InternalPathVariantsTest.java`), `POST` bằng token `CUSTOMER` cho mọi biến dạng ở contracts/gateway-delta.md mục 5. Mỗi ca phải thuộc một trong ba: không được chuyển tiếp; đi qua route `flashsale-service-purchase`; hoặc được chuyển tiếp bằng một đường mà `PathPattern` `/reservations` **không** khớp. In kết quả đo từng ca.
- [ ] T026 [US2] Thêm route `flashsale-service-purchase` **trước** route `flashsale-service` và hai luật vai trò vào `api-gateway/src/main/resources/application.yml`; thêm `FLASHSALE_PURCHASE_RATE`, `FLASHSALE_PURCHASE_BURST` vào khối `api-gateway` của `docker-compose.yml`. Không đổi `public-paths`. T023, T024, T025 xanh.
- [ ] T027 [US2] **⛔ Cổng biến dạng đường**: đối chiếu kết quả T025 với `ReservationPathVariantsTest` của T020: **mọi** đường T025 thấy được chuyển tiếp ngoài route chặt phải được gửi tới cổng thật của service và nhận `404` (hoặc bị Tomcat chặn `400`) mà không đổi kho; đường nào chưa có trong lớp đó thì thêm vào rồi chạy lại. Ghi bảng kết quả dưới task này trong `specs/014-fs-giu-suat/tasks.md`. **Có biến dạng nào tới được đường mua mà không qua mức giới hạn chặt thì DỪNG và hỏi sinh viên**; không tự sửa, không chỉ ghi nhận, không làm tiếp.

### Đột biến P1

- [ ] T028 [US1] **ĐỘT BIẾN L1**: `RESERVE` trong `<fmain>/redis/FlashSaleScripts.java`, ba biến thể, mỗi biến thể một vòng: bỏ kiểm thiếu `fs:item`; bỏ kiểm thiếu `fs:stock`; bỏ kiểm thiếu `fs:session` → `ReserveScriptTest` ca thiếu đúng khóa đó đỏ.
- [ ] T029 [US1] **ĐỘT BIẾN L2**: `<fmain>/redis/FlashSaleScripts.java`, hai biến thể, mỗi biến thể một vòng: `now < startAt` thành `<=`; `now >= endAt` thành `>` → `ReserveScriptTest` ca biên giờ đỏ.
- [ ] T030 [US1] **ĐỘT BIẾN L3**: `<fmain>/redis/FlashSaleScripts.java` bỏ kiểm `status` → `ReserveScriptTest` ca `WITHDRAWN` đỏ.
- [ ] T031 [US1] **ĐỘT BIẾN L4**: `<fmain>/redis/FlashSaleScripts.java`, hạn mức `>` thành `>=` → `ReserveScriptTest` ca `q == maxPerCustomer` đỏ.
- [ ] T032 [US1] **ĐỘT BIẾN L5**: `<fmain>/redis/FlashSaleScripts.java` bỏ `SISMEMBER` → `ReserveScriptTest` ca `ALREADY` đỏ (vòng với C3 làm ở T062).
- [ ] T033 [US1] **ĐỘT BIẾN L6 [SV]**: `<fmain>/redis/FlashSaleScripts.java`, hai biến thể: kiểm kho `<` thành `<=`; bỏ hẳn kiểm kho → `ReserveScriptTest` ca `stock == q` và ca hết suất đỏ. Sau T061 sinh viên chạy thêm một vòng "bỏ hẳn kiểm kho" với C1; đóng task khi xong cả vòng này.
- [ ] T034 [US1] **ĐỘT BIẾN L7**: `<fmain>/redis/FlashSaleScripts.java` bỏ `PEXPIREAT` → `ReserveScriptTest` ca hạn của `fs:buyers` đỏ.
- [ ] T035 [US1] **ĐỘT BIẾN R1 [SV]**: `ROLLBACK` trong `<fmain>/redis/FlashSaleScripts.java` bỏ điều kiện khách còn trong tập → `RollbackScriptTest` ca khách không còn và ca chạy hai lần đỏ.
- [ ] T036 [US1] **ĐỘT BIẾN R2**: `ROLLBACK` trong `<fmain>/redis/FlashSaleScripts.java` tạo lại `fs:stock` đã mất → `RollbackScriptTest` ca `fs:stock` mất đỏ.
- [ ] T037 [US1] **ĐỘT BIẾN S4**: `<fmain>/reservation/ReservationWriter.java` bỏ `s.status = 'ACTIVE'` → `ReservationWriterTest` và `ReserveServiceRollbackTest` ca phiên không `ACTIVE` đỏ.
- [ ] T038 [US1] **ĐỘT BIẾN S6**: `<fmain>/reservation/ReservationWriter.java` tăng `sold_quantity` thêm 1 thay vì `q` → `ReservationWriterTest` ca số lượng > 1 đỏ.
- [ ] T039 [US1] **ĐỘT BIẾN S7**: `<fmain>/reservation/ReservationWriter.java` ghi outbox ngoài giao dịch → `ReservationWriterTest` ca ghi outbox lỗi đỏ.
- [ ] T040 [US1] **ĐỘT BIẾN S8**: `<fmain>/reservation/ReservationWriter.java` tính `expires_at` bằng 5 phút cố định → `ReservationWriterTest` ca đổi H đỏ.
- [ ] T041 [US1] **ĐỘT BIẾN S9**: `<fmain>/reservation/ReservationLookup.java` bỏ lọc theo khách → `ReserveServiceTest` ca lượt giữ của khách khác đỏ.
- [ ] T042 [US1] **ĐỘT BIẾN S10**: `<fmain>/reservation/ReserveService.java` không hoàn tác khi không mở được giao dịch → `ReserveServiceRollbackTest` đỏ.

- [ ] T043 **⏸ ĐIỂM DỪNG P1**: chạy toàn bộ test `flashsale-service` và `api-gateway` một lần liền mạch, ghi số test và thời gian vào `specs/014-fs-giu-suat/tasks.md`; xác nhận `database/flashsale-service` chỉ có `V1__init_schema.sql` không đổi (FR-402); liệt kê tệp của P1 theo tên. Báo sinh viên và **dừng**. Commit gợi ý (khi được yêu cầu): `feat(014): giữ suất Flash Sale nguyên tử (UC16), route mua của Gateway (P1)`.

---

## Phase P2: Đúng khi lỗi và khi đông (US2, cùng US1-11 và US1-12)

**Mục tiêu**: lỗi cơ sở dữ liệu và Redis được xử lý đúng ba nhánh; quá tải bị từ chối ngay; bất biến được chứng minh bằng test đồng thời.

**Kiểm độc lập**: US1-11, US1-12, US2-4 đến US2-11. Phụ thuộc P1.

### Đọc lại và hoàn tác

- [ ] T044 [P] [US1] Viết `<ftest>/reservation/ReadBackFenceTest.java` (hai kết nối PostgreSQL thật; **lớp duy nhất dùng `lock-timeout` ngắn**, 200 ms): kết nối B đã `UPDATE` món và `INSERT` lượt giữ, chưa commit → `UNKNOWN`, không phải `ABSENT`; B commit → `PRESENT` đủ dữ liệu; B rollback → `ABSENT`; đọc bắt đầu khi B đang giữ và B commit trong thời gian chờ → `PRESENT`; không nối được cơ sở dữ liệu → `UNKNOWN`. D211.
- [ ] T045 [US1] Tạo `<fmain>/reservation/ReservationReader.java`: giao dịch mới, `SELECT set_config('lock_timeout', ?, true)`, `SELECT … FROM flash_sale_items … FOR SHARE`, rồi đọc lượt giữ theo mã; trả `PRESENT`, `ABSENT` hoặc `UNKNOWN`; thử lại theo `readback.attempts` và `readback.backoff`. T044 xanh.
- [ ] T046 [P] [US1] Viết `<ftest>/reservation/ReserveFaultInjectionTest.java`: **US1-11** ba nhánh: ghi lỗi thật bằng trigger → Redis về như trước, không lượt giữ, không outbox, `503`; commit thành công mà ứng dụng thấy lỗi → `201` với dữ liệu đã lưu, Redis giữ nguyên trạng thái đã trừ; không đọc lại được → không hoàn tác, `503`, có `WARN`. **US1-12**: vi phạm một lượt mỗi khách → hoàn tác, `409 ALREADY_RESERVED` kèm lượt đang có; vi phạm `no_oversell` → hoàn tác, `409 SOLD_OUT`. Hoàn tác Redis cũng lỗi → `503`, nhật ký mức `ERROR`. Phân biệt với ca không mở được giao dịch: `ReservationReader` **không** được gọi. FR-109, SC-004.
- [ ] T047 [US1] Hoàn thiện `<fmain>/reservation/ReserveService.java` theo trình tự D210 (thay nhánh tạm của P1): đọc lại rồi trả thành công, hoàn tác hoặc giữ nguyên; nhận ràng buộc bằng **tên** trong `PSQLException`, không ghi thông báo gốc của PostgreSQL. T046 xanh, test P1 vẫn xanh.
- [ ] T048 [P] [US2] Viết `<ftest>/reservation/PurchaseRedisDownTest.java` (`pauseRedis()`): mọi yêu cầu `503 RESERVATION_UNAVAILABLE`, không lượt giữ, không ghi cơ sở dữ liệu; `unpauseRedis()` thì mua được, không khởi động lại; hết giờ chờ phản hồi có `WARN` gồm mã món, mã khách, số lượng, mã giữ chỗ, loại sự cố và không có dữ liệu cá nhân; lệnh bị từ chối ngay vì chưa nối thì không ghi cảnh báo này. US2-5, FR-117, FR-203.
- [ ] T049 [US2] Thêm xử lý ngoại lệ Redis và cảnh báo FR-117 vào `<fmain>/reservation/ReserveService.java`. T048 xanh.

### Bulkhead và pool

- [ ] T050 [P] [US2] Viết `<ftest>/reservation/PurchaseBulkheadTest.java` (**C6**): `max-concurrent` 5, 20 yêu cầu, 5 lần lặp: đúng 5 chạy (bị giữ bằng `CountDownLatch`), 15 nhận `503 PURCHASE_BUSY` ngay, không chạm Redis, kho không đổi; `GET /sessions` vẫn phục vụ; có chỗ trống thì yêu cầu kế tiếp chạy. US2-4, FR-202.
- [ ] T051 [US2] Tạo `<fmain>/config/PurchaseBulkheadConfig.java` (`maxWaitDuration` 0) và bao toàn bộ `purchase` trong `<fmain>/reservation/ReserveService.java`. T050 xanh.
- [ ] T052 [US2] Đặt Hikari trong `<fres>/application.yml`: `maximum-pool-size` `${FLASHSALE_DB_POOL_SIZE:30}`, `minimum-idle` 5, `connection-timeout` 3000; trong `<ftres>/application-test.yml` đặt `maximum-pool-size` 10 để các ngữ cảnh test không vượt `max_connections` 300. Toàn bộ test cũ vẫn xanh. D218.

### Kiểm đồng thời (FR-204, SC-001, SC-002)

- [ ] T053 [US2] Tạo `<ftest>/reservation/PurchaseConcurrencyTestBase.java`, `@Tag("concurrency")`: `max-concurrent` 500, **`readback.lock-timeout` 30 giây**, Hikari `connection-timeout` 30 giây, thời gian chờ Redis 5 giây; chạy N luồng cùng xuất phát bằng `CountDownLatch`; hàm kiểm sáu bất biến của FR-204 và khách của mỗi lượt giữ có trong `fs:buyers`. **Đếm số lần gọi `ROLLBACK` bằng lớp bọc trong mã test** (lớp con của `StringRedisTemplate`, đếm khi script được gọi là `FlashSaleScripts.ROLLBACK` rồi chuyển tiếp nguyên vẹn; đặt lại về 0 trước mỗi lần lặp; **không thêm bộ đếm vào mã chính**), và hàm khẳng định `ROLLBACK` không chạy lần nào. Chỉ C1, C2, C3, C4 gọi hàm này; C5 và C7 **không** gọi (D221). C1–C7 đều dùng `lock-timeout` này; T050 cũng đặt giá trị đó.
- [ ] T054 [P] [US2] Viết `<ftest>/reservation/PurchaseOneSlotRaceTest.java` (**C1**): 100 khách tranh 1 suất, 20 lần: đúng 1 thành công, 99 `SOLD_OUT`; `ROLLBACK` không chạy lần nào. US2-6.
- [ ] T055 [P] [US2] Viết `<ftest>/reservation/PurchaseManySlotsRaceTest.java` (**C2**): 100 khách tranh 30 suất, 20 lần mỗi biến thể: số lượng 1–3 (hạn mức 3); toàn số lượng 1 (đúng 30 thành công). Mọi thất bại đều là `SOLD_OUT`; `ROLLBACK` không chạy lần nào. US2-7.
- [ ] T056 [P] [US2] Viết `<ftest>/reservation/PurchaseSameCustomerRaceTest.java` (**C3**): 2 khách, mỗi khách 50 yêu cầu song song, 20 lần: mỗi khách đúng 1 lượt giữ, 49 `ALREADY_RESERVED`; `ROLLBACK` không chạy lần nào. US2-8.
- [ ] T057 [P] [US2] Viết `<ftest>/reservation/PurchaseTwoInstancesTest.java` (**C4**): hai `ReserveService` với `LettuceConnectionFactory` và `HikariDataSource` riêng, chia yêu cầu của C1, C2, C3; 20 lần; cùng bất biến; mỗi bản dùng một lớp bọc đếm riêng, tổng số lần `ROLLBACK` của **cả hai bản** bằng 0. US2-9.
- [ ] T058 [P] [US2] Viết `<ftest>/reservation/PurchaseDatabaseFailureRaceTest.java` (**C5**): như C2 với trigger làm hỏng khoảng 20% giao dịch, 20 lần; bất biến vẫn đúng, không có nhánh `UNKNOWN` nào. US2-10.
- [ ] T059 [P] [US2] Viết `<ftest>/reservation/PurchaseRedisOutageRaceTest.java` (**C7**, thời gian chờ Redis 500 ms): `pause` Redis giữa lúc 20 luồng đang mua, 3 lần: không bán vượt, mỗi khách tối đa một lượt, kho không âm, `sold_quantity` và số dòng outbox khớp lượt giữ, `fs:stock` + tổng số lượng **≤** tổng suất (lệnh đang bay có thể chạy sau khi Redis trở lại, A10); không yêu cầu nào thành công mà thiếu lượt giữ.
- [ ] T060 [US2] Viết `<ftest>/redis/LettuceReplayCharacterizationTest.java` với relay TCP bằng JDK (D212): đứt kết nối sau khi Redis đã chạy lệnh, trước khi phản hồi về. In số lần script chạy; khẳng định `RESERVE` trừ tối đa một lần, `ROLLBACK` lặp liên tiếp cộng tối đa một lần, kho không âm. Thêm ca **ghi nhận hạn chế**: `ROLLBACK` chạy lại sau khi khách đã mua lại thì lượt mới bị bỏ khỏi Redis, còn cơ sở dữ liệu vẫn từ chối bán vượt và lượt thứ hai.
- [ ] T061 [US2] Chạy `"-Dgroups=concurrency"` **ba lần liên tiếp**, đều xanh; ghi thời gian từng lớp vào `specs/014-fs-giu-suat/tasks.md` (ước lượng cả bộ khoảng 55 giây). Có lần đỏ thì tìm nguyên nhân, không chạy lại cho qua. Nhắc sinh viên vòng L6 với C1 (T033).

### Đột biến P2

- [ ] T062 [US2] **ĐỘT BIẾN L8, và L5 với C3**, mỗi mã một vòng. L8: tách kiểm kho và trừ kho thành hai lần gọi Redis (`<fmain>/redis/FlashSaleScripts.java`, `<fmain>/reservation/ReserveService.java`) → **C1, C2 và C4 đều phải đỏ** (`PurchaseOneSlotRaceTest`, `PurchaseManySlotsRaceTest`, `PurchaseTwoInstancesTest`). L5: bỏ `SISMEMBER` → C3 (`PurchaseSameCustomerRaceTest`) đỏ. **Có test nào trong bốn test này không đỏ thì hoàn nguyên, DỪNG và báo sinh viên**; không hạ yêu cầu, không tự đổi test.
- [ ] T063 [US1] **ĐỘT BIẾN S1 và S3**: `<fmain>/reservation/ReserveService.java`, hai biến thể, mỗi biến thể một vòng: S1 không hoàn tác khi `ABSENT` → `ReserveFaultInjectionTest` và C5 đỏ; S3 hoàn tác cả khi `PRESENT` → `ReserveFaultInjectionTest` ca đọc lại thấy lượt giữ đỏ.
- [ ] T064 [US1] **ĐỘT BIẾN S2 [SV]**: `<fmain>/reservation/ReserveService.java` hoàn tác cả khi `UNKNOWN` → `ReserveFaultInjectionTest` ca không đọc lại được đỏ.
- [ ] T065 [US1] **ĐỘT BIẾN S5 [SV]**: `<fmain>/reservation/ReservationReader.java` bỏ `FOR SHARE` → `ReadBackFenceTest` ca B đang giữ đỏ.
- [ ] T066 [US2] **ĐỘT BIẾN B1 và B2**: hai biến thể, mỗi biến thể một vòng: B1 bỏ Bulkhead ở `<fmain>/reservation/ReserveService.java` → `PurchaseBulkheadTest` đỏ; B2 Redis lỗi mà vẫn ghi cơ sở dữ liệu → `PurchaseRedisDownTest` và C7 đỏ.

- [ ] T067 **⏸ ĐIỂM DỪNG P2**: chạy toàn bộ test `flashsale-service`, ghi số test và thời gian vào `specs/014-fs-giu-suat/tasks.md`; liệt kê tệp của P2 theo tên và task [SV] còn mở. Báo sinh viên và **dừng, chờ sinh viên commit P2 xong mới làm T068** (P3 sửa tiếp `application.yml` và `application-test.yml` mà T052 vừa sửa). Commit gợi ý: `feat(014): đọc lại có hàng rào, hoàn tác nguyên tử, Bulkhead và kiểm đồng thời (P2)`.

---

## Phase P3: Phát sự kiện lên Kafka và hoàn thiện (US3)

**Mục tiêu**: mọi dòng `PENDING` lên `flashsale-events`, không mất khi Kafka ngừng, không cản đường mua.

**Kiểm độc lập**: US3-1 đến US3-9 với Kafka thật. Phụ thuộc P1.

### Nối Kafka

- [ ] T068 [US3] Sửa ba khẳng định đã duyệt trong `<ftest>/build/BuildWiringTest.java` đúng như plan.md: khối Compose có `kafka:` và `KAFKA_BOOTSTRAP_SERVERS: kafka:19092`; pom có `spring-boot-starter-kafka` và `testcontainers-kafka`, không ghim `kafka-clients`; `KafkaTemplate` có trên classpath; cập nhật Javadoc. Thấy đỏ. FR-405.
- [ ] T069 [US3] Thêm `spring-boot-starter-kafka` và `testcontainers-kafka` (test) vào `flashsale-service/pom.xml`, **không ghi phiên bản** (BOM); sửa chú thích cũ nói không có Kafka. Chạy `dependency:tree`, đối chiếu `spring-kafka` 4.1.2, `kafka-clients` 4.2.2, `testcontainers-kafka` 2.0.5; lệch thì **dừng và hỏi**. FR-403.
- [ ] T070 [US3] Thêm `spring.kafka` và `app.outbox.publisher` vào `<fres>/application.yml` (sao từ order-service, bỏ `consumer` và `listener`); thêm `spring.kafka.admin.auto-create: false` và `app.outbox.publisher.enabled: false` vào `<ftres>/application-test.yml` (đã duyệt). Mọi test cũ vẫn xanh khi không có Kafka.
- [ ] T071 [US3] Sửa khối `flashsale-service` của `docker-compose.yml` theo contracts/config-delta.md mục 2: `depends_on` `kafka` `service_healthy`, `KAFKA_BOOTSTRAP_SERVERS`, `FLASHSALE_RESERVATION_HOLD`, `FLASHSALE_PURCHASE_MAX_CONCURRENT`, `FLASHSALE_READBACK_LOCK_TIMEOUT`, `FLASHSALE_DB_POOL_SIZE`; vẫn không `ports:`; sửa chú thích đầu khối. T068 xanh. FR-404.

### Bộ phát

- [ ] T072 [US3] Tạo `<ftest>/support/KafkaTestSupport.java` và `<ftest>/support/OutboxKafkaIntegrationTest.java` (sao mẫu cùng tên ở `<otest>/support`), image `apache/kafka:4.3.1`; container riêng cho lớp cần `pause`.
- [ ] T073 [P] [US3] Viết `<ftest>/outbox/SendFailureClassifierTest.java` và `<ftest>/outbox/OutboxPropertiesTest.java` (sao mẫu từ order-service và payment-service). FR-302, FR-401.
- [ ] T074 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherTest.java`: khóa = `aggregate_id`, giá trị tương đương `payload`; `SENT` và `sent_at` chỉ sau khi Kafka xác nhận; đánh dấu `SENT` lỗi thì gửi lại; dòng sau cùng khóa không vượt dòng trước chưa `SENT`; dòng `FlashSaleSessionStarted` `PENDING` cũ được phát như mọi dòng. US3-1, US3-4, US3-5, US3-8, FR-307.
- [ ] T075 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherMessageErrorTest.java`: lỗi thông điệp tăng `retry_count`, `last_error` ≤ 500 ký tự, tới 10 lần thì `FAILED`; dòng khác vẫn phát; nhật ký có mã dòng, loại, mã tổng hợp, lỗi. **Quét toàn bộ nhật ký, gồm cả logger của Spring Kafka**, với payload có tên, điện thoại, địa chỉ, chỉ dẫn đánh dấu: không có giá trị đánh dấu nào, và không có chuỗi `payload=` hay `"dishId"` (Spring Kafka chỉ in 100 ký tự đầu nên chỉ tìm giá trị đánh dấu là chưa đủ). Thêm ca lượt phát hỏng vì cơ sở dữ liệu từ chối `UPDATE` với thông báo chứa cả dòng: nhật ký chỉ có tên lớp lỗi. US3-3, US3-9, FR-113, FR-308, SC-009.
- [ ] T076 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherKafkaDownTest.java`: Kafka `pause` thì dòng giữ `PENDING`, `retry_count` không tăng; `unpause` thì phát hết, 0 mất, trong 10 giây. Quét nhật ký **trong lúc Kafka ngừng** như T075: không giá trị đánh dấu, không `payload=`, không `"dishId"`. US3-2, FR-303, FR-308, SC-007, SC-009.
- [ ] T077 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherConcurrencyTest.java`: hai bộ phát cùng chạy, mỗi dòng được một bản nhận trong một lượt, không chờ nhau. US3-6, FR-304.
- [ ] T078 [P] [US3] Viết `<ftest>/outbox/OutboxPublisherStartupTest.java`: service khởi động khi không có Kafka; job chạy theo lịch và tắt được bằng cấu hình; topic `flashsale-events` có 3 partition khi Kafka chạy. FR-305, FR-306.
- [ ] T079 [US3] Tạo `<fmain>/config/OutboxProperties.java`, `<fmain>/config/KafkaTopicConfig.java`, `<fmain>/outbox/SendFailureClassifier.java` (sao mẫu order-service) và `<fmain>/config/KafkaProducerConfig.java` (**mới**: bean `ProducerListener` là `LoggingProducerListener` với `setIncludeContents(false)`, D215). T073 xanh.
- [ ] T080 [US3] Tạo `<fmain>/outbox/OutboxRelayRepository.java`, `<fmain>/outbox/OutboxRelay.java`, `<fmain>/outbox/OutboxPublisher.java` (sao mẫu, giữ nguyên thuật toán và SQL). **Nhật ký không sao nguyên** (D215): `OutboxPublisher` chỉ ghi tên lớp ngoại lệ, không truyền đối tượng ngoại lệ; dùng "mã tổng hợp" thay cho "đơn"; trỏ `specs/014-fs-giu-suat/quickstart.md` mục 7. T074 đến T078 xanh. FR-301, FR-308.
- [ ] T081 [US3] Viết `<ftest>/reservation/PurchaseToKafkaTest.java`: mua qua API rồi nhận **đúng một** thông điệp `FlashSaleReserved` khóa = mã giữ chỗ, khớp hợp đồng; Kafka `pause` thì mua vẫn `201` và không bước nào của yêu cầu gọi Kafka; `unpause` thì sự kiện tới và dòng `SENT`. US3-2, SC-007, SC-008.

### Đột biến P3

- [ ] T082 [US3] **ĐỘT BIẾN P1**: `<fmain>/outbox/OutboxRelay.java` đánh `SENT` trước khi Kafka xác nhận → `OutboxPublisherTest` hoặc `OutboxPublisherKafkaDownTest` đỏ.
- [ ] T083 [US3] **ĐỘT BIẾN P2**: `<fmain>/outbox/SendFailureClassifier.java` coi mất kết nối là lỗi thông điệp → `OutboxPublisherKafkaDownTest` đỏ.

### Đo, smoke, tài liệu

- [ ] T084 Đo câu chọn lô của `<fmain>/outbox/OutboxRelayRepository.java` như D144 (200.000 dòng, 2.500 `PENDING`, `LIMIT 50`) trên PostgreSQL của Testcontainers; ghi kết quả vào `specs/014-fs-giu-suat/tasks.md`. **Trên 150 ms thì dừng và hỏi**, không tự thêm `V2`. D216.
- [ ] T085 [P] Viết `scripts/smoke-014.ps1` theo quickstart.md mục 3 (mẫu `scripts/smoke-013.ps1`), hai món A và B với đúng số liệu ở đó: không mật khẩu hay token cứng, không in dữ liệu cá nhân, dùng phiên riêng và tự dọn. **Chỉ viết, chưa chạy.**
- [ ] T086 [P] Thêm mục 14 "Tính năng 014" vào `docs/phien-ban-cong-nghe.md`: phiên bản thực từ `dependency:tree`. FR-403.
- [ ] T087 [P] Viết `specs/014-fs-giu-suat/giai-thich-kiem-thu.md` (một trang): bảng truy vết yêu cầu → test → đột biến.
- [ ] T088 Chạy toàn bộ test của repo (`.\mvnw.cmd test`), ghi số test và thời gian từng module vào `specs/014-fs-giu-suat/tasks.md`; test cũ chỉ đổi ở T004, T068, T070. SC-010.
- [ ] T089 **Hỏi sinh viên** trước, rồi chạy `scripts/smoke-014.ps1` một lần ở chế độ Docker; xem topic `flashsale-events` trên Kafka UI (US3-7); đếm dòng `FlashSaleSessionStarted` `PENDING` trước và sau (US3-8). Ghi kết quả vào `specs/014-fs-giu-suat/tasks.md`. Sinh viên chưa đồng ý thì để trống.
- [ ] T090 Viết `specs/014-fs-giu-suat/tinh-nang-014-ket-qua.md`: kết quả test, số đo, kết quả đột biến, bảng biến dạng đường (T027), và hạn chế: A10; D211 (quá `lock_timeout`); D212 (suất kẹt, và `ROLLBACK` gửi lại sau khi khách mua lại xóa nhầm lượt mới trên Redis); tối đa khoảng 5 giây đầu phiên khách có thể nhận "phiên chưa mở" vì bộ lập lịch quét mỗi 5 giây, và người khác có thể thấy hết suất tạm thời (D209; khi demo đặt `FLASHSALE_LIFECYCLE_INTERVAL=1s`); lượt giữ chưa được hoàn kho cho tới 015.
- [ ] T091 Cập nhật `docs/tien-do-thiet-ke-csdl.md`: 014 đã xong gì, quyết định mới D205–D222, việc chuyển sang 015 (điều kiện bên nhận ở contracts/flashsale-reserved-event.md mục 4, FR-131).
- [ ] T092 Rà yêu cầu: mỗi FR, SC, kịch bản của `specs/014-fs-giu-suat/spec.md` có test hoặc bằng chứng trong bảng của T087; thiếu thì bổ sung.
- [ ] T093 **⏸ ĐIỂM DỪNG CUỐI**: so `git status` với T001 để bảo đảm không đụng tệp ngoài phạm vi; liệt kê tệp của P3 theo tên; báo sinh viên những task [SV] còn mở trong `specs/014-fs-giu-suat/tasks.md`. Commit gợi ý (khi được yêu cầu): `feat(014): bộ phát outbox Kafka cho flashsale-service, Compose, tài liệu (P3)`. Sau đó mới `/speckit-converge`.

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
