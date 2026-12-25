# Kết quả tính năng 013 (flashsale-service)

Tư liệu cho báo cáo. Tính năng: quản lý phiên Flash Sale (UC34), đăng ký và duyệt món (UC27, UC35.1, UC35.2), nạp suất vào Redis, tự mở và đóng phiên (UC39, UC39.1), khách xem danh sách phiên (UC05). Chỉ backend, không có giao diện, không có Kafka. Giải thích cách kiểm thử và bảng truy vết SC nằm ở `giai-thich-kiem-thu.md`.

Các việc sinh viên chạy tay đều đã chạy: đột biến M7 và M8 (2026-12-22) và script smoke T090 (2026-12-23).

## 1. Số test từng module

Lệnh: `.\mvnw.cmd -B test` từ gốc kho mã, một lần, mọi module, Docker Desktop bật cho Testcontainers (2026-12-22). **BUILD SUCCESS**, 0 lỗi, 0 lỗi chạy.

| Module | Số test | Bỏ qua | Ghi chú |
|--------|--------:|-------:|---------|
| discovery-server | 2 | 0 | không đổi |
| api-gateway | 642 | 1 | 577 trước 013 cộng 65 test mới của `FlashSaleRoutesTest`; ca bỏ qua có từ 008 (`InternalPathVariantsTest.upperCaseVariantsAreBlocked`, `@Disabled`) |
| identity-service | 174 | 0 | không đổi |
| restaurant-service | 2424 | 0 | không đổi |
| event-consumer-common | 18 | 0 | không đổi |
| order-service | 621 | 0 | không đổi |
| payment-service | 623 | 3 | bằng mốc 623 đã ghi ở 012; ba ca bỏ qua có từ trước |
| **flashsale-service** | **432** | 0 | mới hoàn toàn |
| **Tổng** | **4936** | 4 | |

Cột "Ghi chú" chỉ ghi "không đổi" khi `git diff 524b9a3 HEAD` (nền trước 013) không có thay đổi mã hay test nào ở module đó; riêng payment-service có mốc 623 viết sẵn ở tài liệu của 012 nên đối chiếu trực tiếp được. **Không test cũ nào bị sửa kỳ vọng (FR-403):** ngoài `flashsale-service`, thay đổi ở tệp test chỉ có `FlashSaleRoutesTest` (tệp mới), một dòng thêm đường `/sessions` vào danh sách đường của `MockDownstreamController` (hạ tầng giả, không đổi kỳ vọng nào) và hai dòng thêm đường công khai vào `application-test.yml` của Gateway.

Số test của `flashsale-service` theo từng mốc làm việc: Phase 1 121; Phase 2 195 (thêm 74); Phase 3 299 (thêm 104); dải 4a 350; dải 4b 405; dải 4c 432.

## 2. Đối chiếu yêu cầu

| Nhóm | Nội dung | Nơi kiểm |
|------|----------|----------|
| FR-001 đến FR-006 | module, Gateway, đường công khai, danh tính, vai trò | `BuildWiringTest`, `FlashSaleRoutesTest` (Gateway), `RoleInterceptorTest`, `ErrorEnvelopeTest` |
| FR-101 đến FR-106 | quản lý phiên của Admin | `AdminSessionApiTest`, `SessionValidationTest`, `SessionOverlapTest`, `SessionOverlapConcurrentTest`, `SessionOverlapConstraintTest`, `SessionEditConcurrentTest` |
| FR-201 đến FR-214 | đăng ký và duyệt món | `RegisterItemTest`, `ItemValidationTest`, `RegisterItemRaceTest`, `ReviewItemTest`, `ReviewItemConcurrentTest`, `MerchantListsTest`, `PendingStaysPendingTest` |
| FR-301 đến FR-316 | nạp suất, mở và đóng, cô lập lỗi, giờ, outbox | `LuaScriptsTest`, `Load*Test`, `Open*Test`, `CloseThresholdTest`, `LifecycleIsolationTest`, `LifecycleSchedulerTest`, `OutboxSameTransactionTest`, `LateApprovalTest`, `ReviewVersusOpenTest` |
| FR-308 đến FR-310 | đường công khai | `PublicSessionApiTest`, `PublicSessionRedisDownTest`, `FullFlowTest` |
| FR-401 đến FR-404 | cấu hình, hợp đồng 008, không đổi test cũ, phiên bản dependency | `FlashSalePropertiesTest`, `RestaurantInternalContractTest`, mục 1 và mục 5 của tài liệu này |
| SC-001 đến SC-007, SC-010 đến SC-013 | xem bảng truy vết ở `giai-thich-kiem-thu.md` mục 2 | test tự động, xanh |
| SC-008 | bốn điểm lõi có đột biến làm test đỏ | mục 6 của tài liệu này |
| SC-009 | luồng đầy đủ | `FullFlowTest` xanh (tự động); `scripts/smoke-013.ps1` đã chạy 2026-12-23 với Docker: 34 bước kiểm, 34 đạt, 0 trượt |

## 3. Giá trị cấu hình đã chốt (sinh viên duyệt, D186, D187, D191, D204)

Cổng ứng dụng 8092 và cổng quản trị 8093 (không publish ra ngoài Docker). Đường công khai duy nhất là `GET /sessions` (Gateway: `/api/flashsale-service/sessions`, đúng một mẫu, không ký tự đại diện). `interval` 5 giây; `preload-window` 5 phút; `batch-size` 20; `lookup-batch-size` 31 (giới hạn của `order-lookup`); `scheduled-limit` 10; `key-ttl-after-end` 1 ngày. Hai giá trị `interval` và `preload-window` đặt được bằng biến môi trường `FLASHSALE_LIFECYCLE_INTERVAL` và `FLASHSALE_PRELOAD_WINDOW` (`docker-compose.yml` truyền vào container, mặc định đúng giá trị đã chốt).

## 4. Cơ sở dữ liệu

Chỉ có `V1__init_schema.sql`, không sửa, không có `V2` (D203). `LifecycleQueryPlanTest` (9 test) xác nhận năm câu của bộ lập lịch và các câu của đường công khai dùng chỉ mục `idx_flash_sale_sessions_status_start`, câu lấy đăng ký theo phiên dùng `idx_flash_sale_items_session_status`, không quét tuần tự, trên dữ liệu thử 6000 phiên `ENDED`, 800 `CANCELLED`, 40 `SCHEDULED` và hơn chín nghìn đăng ký.

## 5. Xác nhận cuối (T088)

- (a) Cây `dependency:tree` của `flashsale-service` có **241 dòng**; tìm `kafka`, `spring-boot-starter-security`, `webflux`, `redisson`, `shedlock`, `wiremock` cho kết quả **0**.
- (b) `git diff --quiet HEAD -- database/flashsale-service` thành công; `ls database/flashsale-service` chỉ có `V1__init_schema.sql`.
- (c) `grep -rn "flashsale_dev_pwd" --include=*.java` không thấy gì trong mã nguồn; chuỗi chỉ có ở `flashsale-service/src/main/resources/application.yml` và `docker-compose.yml`, như các service khác.
- (d) `docs/`: `git status --porcelain -- docs` vẫn đúng một dòng ` M docs/tham-chieu/anh-nguon.md`, trùng trạng thái nền đã lưu ở T001 (tệp này đổi từ trước 013, không phải của 013). `docs/phien-ban-cong-nghe.md` (mục 13, T003) đã được commit nên không còn là dòng `M`; so với nền trước 013 (`git diff --numstat 524b9a3 HEAD -- docs`) chỉ có `docs/phien-ban-cong-nghe.md` với 20 dòng thêm và 0 dòng xóa. Kết quả sau khi cập nhật `docs/tien-do-thiet-ke-csdl.md` (T089) ghi ở mục 8.
- Ca biến dạng đường dẫn Gateway (`FlashSaleRoutesTest`, T017): cả sáu ca (ba biến dạng, có và không token CUSTOMER) bị tường lửa của Spring Security trả `400`; **không ca nào lọt** tới service.

## 6. Đột biến thủ công M1 đến M8 (SC-008)

Các dòng dưới đây chép nguyên từ `tasks.md` (T033, T034 và T079 đến T084 do sinh viên chạy tay; Claude ghi lại từ nhật ký terminal).

**M1** (T079): Kết quả (2026-12-22): **đỏ** (`LuaScriptsTest` 15 test, 9 trượt: `anExistingStockIsNeverOverwrittenWhenTheHashIsStillThere` ×3, `anExistingStockIsNeverOverwrittenWhenTheHashIsMissing` ×3, `bothItemKeysExpireAtTheSameAbsoluteInstantAndReloadingDoesNotChangeIt`, `loadItemReturnsOneWhenOnlyTheHashWasMissingAndTwoWhenOnlyTheStockWasMissing`, `loadItemReturnsThreeWhenItCreatesBothKeysAndZeroWhenBothAlreadyExist`; `LoadPartialTest` 5 test, 1 trượt: `aMissingHashIsPatchedAndTheDecrementedStockIsKept`; tổng 20 test, 10 trượt); đột biến: bước tạo `fs:stock` của `LOAD_ITEM_LUA` thành `SET` vô điều kiện. Hoàn nguyên rồi chạy lại: 20 test, 0 lỗi (13:28). Hai lần chạy đầu (12:53 và 13:13) báo lỗi môi trường `Could not find a valid Docker environment`, không tính là đỏ. Mã băm: trước = sau = `a977c44e1551afb139196686d0c297c221cb1116` (`FlashSaleScripts.java`, tính lại sau hoàn nguyên và trùng bản đã commit ở HEAD); mã băm lúc đột biến không được ghi lại khi chạy. Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp.

**M2** (T080): Kết quả (2026-12-22): **đỏ** (`LoadSkipsLoadedItemsTest` 5 test, 2 trượt: `aFullyLoadedSessionCostsZeroLookupCallsOnTheNextLoad`, `onlyTheDishOfTheMissingItemIsAskedFor`); đột biến: `SessionLoader` luôn đưa mọi món vào danh sách cần nạp (bỏ bước 3 của D194). Hoàn nguyên rồi chạy lại: 5 test, 0 lỗi (13:41). Mã băm: trước = sau = `c912a3aa83d5cd0c114c18f768dbc457abd10245` (`SessionLoader.java`, tính lại sau hoàn nguyên và trùng bản đã commit ở HEAD); mã băm lúc đột biến không được ghi lại khi chạy. Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp.

**M3** (T081): Kết quả (2026-12-22): **đỏ** (`OpenThresholdTest` 8 test, 3 trượt: `exactlyAtTheStartTheSessionIsOpenedWithOneOutboxRowAndTheVersionRaisedByOne`, `aSessionIsOpenedExactlyOnceEvenIfRunOnceKeepsRunning`, `theTimestampsAreTakenOnlyFromTheNowArgumentNotFromTheClockBean`); đột biến: câu `UPDATE` mở của `LifecycleService`, `start_at <= ?` thành `start_at < ?`. Hoàn nguyên rồi chạy lại: 8 test, 0 lỗi (13:49). Mã băm: trước = sau = `6cb67e67c106c902a45bda5bd711a2325ec8f2e2` (`LifecycleService.java`, tính lại sau hoàn nguyên và trùng bản đã commit ở HEAD); mã băm lúc đột biến không được ghi lại khi chạy. Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp.

**M4** (T082): Kết quả (2026-12-22): **đỏ** (`CloseThresholdTest` 4 test, 2 trượt: `exactlyAtTheEndTheSessionIsClosedWithoutTouchingRedisOrWritingAnythingElse`, `closingRunsBeforeOpeningSoAnExpiredSessionNeverBlocksTheNextOne`); đột biến: câu `UPDATE` đóng của `LifecycleService`, `end_at <= ?` thành `end_at < ?`. Hoàn nguyên rồi chạy lại: 4 test, 0 lỗi (14:15). Mã băm: trước = sau = `6cb67e67c106c902a45bda5bd711a2325ec8f2e2` (`LifecycleService.java`, tính lại sau hoàn nguyên và trùng bản đã commit ở HEAD); mã băm lúc đột biến không được ghi lại khi chạy. Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp.

**M5** (T083): Kết quả (2026-12-22): **đỏ** (biến thể (a): `OpenTwoInstancesTest` 2 test, 1 trượt: `twentySessionsAreEachOpenedAndClosedExactlyOnceByTwoServiceInstances`, thông báo "vòng 0: đúng một bản mở"); đột biến: câu `UPDATE` mở của `LifecycleService`, bỏ cả `AND status = 'SCHEDULED' AND version = ?` và đối số `version`. Hoàn nguyên rồi chạy lại: 2 test, 0 lỗi (14:36). Biến thể (b) (tùy chọn) không làm. Mã băm: trước = sau = `6cb67e67c106c902a45bda5bd711a2325ec8f2e2` (`LifecycleService.java`, tính lại sau hoàn nguyên và trùng bản đã commit ở HEAD); mã băm lúc đột biến không được ghi lại khi chạy. Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp.

**M6** (T084): Kết quả (2026-12-22): **đỏ** (`OutboxSameTransactionTest` 5 test, 2 trượt: `theWriterRefusesToRunOutsideATransaction`, `whenTheOpenRollsBackBecauseANewApprovalSlippedIn_theUpdateAndTheOutboxRowAreBothRolledBack`); đột biến: `FlashSaleEventWriter`, `Propagation.MANDATORY` thành `Propagation.REQUIRES_NEW`. Hoàn nguyên rồi chạy lại: 5 test, 0 lỗi (15:15). Mã băm: trước = sau = `8ecad1a449ce7d4e6cb8b6848ed1b7bf37eb0736` (`FlashSaleEventWriter.java`, tính lại sau hoàn nguyên và trùng bản đã commit ở HEAD); mã băm lúc đột biến không được ghi lại khi chạy. Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp.

**M7** (T033, không chồng giờ, truy vấn kiểm trước): Kết quả (2026-12-22): **đỏ** (`SessionOverlapTest` 12 test, 1 trượt: `touchingAtTheBoundaryIsAllowedOnBothSides`, mong `201` nhưng nhận `409`); đột biến: `FlashSaleSessionRepository.findOverlapping`, `s.startAt < :end` thành `s.startAt <= :end` (chạm đầu mút bị coi là chồng giờ). Hoàn nguyên rồi chạy lại: 12 test, 0 lỗi (17:59). Mã băm: trước = sau = `ad42eec23d422c530c3935ce76085e852bae0921` (`FlashSaleSessionRepository.java`, tính lại sau hoàn nguyên và trùng bản đã commit ở HEAD); mã băm lúc đột biến không được ghi lại khi chạy. Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp.

**M8** (T034, không chồng giờ, ràng buộc cuối): Kết quả (2026-12-22): **đỏ** (`SessionOverlapConstraintTest` 3 test, 2 trượt: `creatingAnOverlappingSessionIsRejectedByTheDatabaseConstraintAlone` và `editingIntoAnOverlappingFrameIsRejectedByTheDatabaseConstraintAlone`, cùng mong `409` nhưng nhận `500` do `DataIntegrityViolationException` không còn được dịch); đột biến: `SessionService.translate`, nhánh `isExclusionViolation` bị vô hiệu (`if (false && isExclusionViolation(ex))`). Hoàn nguyên rồi chạy lại: 3 test, 0 lỗi (18:05). Mã băm: trước = sau = `6336ab3c5182161f684229d23f749fa2e0f1a11f` (`SessionService.java`, tính lại sau hoàn nguyên và trùng bản đã commit ở HEAD); mã băm lúc đột biến không được ghi lại khi chạy. Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp.

## 7. Script smoke

`scripts/smoke-013.ps1` đã viết theo SC-009 và `quickstart.md` mục 4 (các bước V0 đến V7; chỉ đọc Redis và PostgreSQL qua `docker compose exec`; không chứa mật khẩu hay token cứng) và đã qua kiểm cú pháp bằng trình phân tích của PowerShell. **Đã chạy** (T090, sinh viên, 2026-12-23): 34 bước kiểm, **34 đạt, 0 trượt**, 258 giây. Chạy một lần ở chế độ Docker (`docker compose --profile gateway`), Eureka thấy `FLASHSALE-SERVICE` UP. V1 Gateway: `POST /sessions` không token `405`, `/internal/x` `403`, `/admin/sessions` không token `401`, `GET /sessions` không token `200`. V3 và V4: tạo phiên `201`, tạo lại khung giờ `409 SESSION_OVERLAP`, đăng ký hai món `201 PENDING`, món không tồn tại `404 DISH_NOT_FOUND`, duyệt một và từ chối một. V5: `fs:stock` của món đã duyệt xuất hiện sau 4,7 giây kể từ lúc duyệt, bằng 40 (số suất đăng ký), hạn khóa khớp giờ kết thúc cộng một ngày, món bị từ chối không có khóa, khách thấy phiên `SCHEDULED` không có `remaining`. V6: phiên `ACTIVE`, khách thấy món với `remaining` 40, đúng một dòng outbox `FlashSaleSessionStarted` `PENDING`. V7: phiên `ENDED` và biến khỏi danh sách công khai, khóa Redis còn, vẫn đúng một dòng outbox. Số đo: ACTIVE khoảng 0,1 giây sau giờ bắt đầu, ENDED khoảng 0,4 giây sau giờ kết thúc (hai số này phụ thuộc pha của nhịp quét 5 giây, tối đa lý thuyết khoảng 5 giây). Dữ liệu thử được giữ lại (phiên 1, đăng ký 1 và 2, chưa dọn). Sinh viên chạy tay, Claude ghi lại từ nhật ký terminal sinh viên cung cấp. `docker-compose.yml` đã thêm hai biến môi trường nhịp quét và cửa sổ nạp để script đặt được giá trị ngắn.

## 8. Cập nhật `docs/tien-do-thiet-ke-csdl.md`

Thêm một dòng "Cập nhật" ở đầu tệp và mục 23 cho tính năng 013 (T089). Sau khi cập nhật, `git status --porcelain -- docs` có đúng hai dòng: ` M docs/tham-chieu/anh-nguon.md` (nền, không phải của 013) và ` M docs/tien-do-thiet-ke-csdl.md`; `git diff --numstat HEAD -- docs/tien-do-thiet-ke-csdl.md` chỉ có dòng thêm, cột xóa bằng 0.

## 9. Hạn chế đã biết

1. **Ảnh món (A4):** ảnh là đường ảnh công khai hiện tại của món, không phải bản chụp ảnh thật lúc đăng ký. Món bị gỡ thì ảnh trả `404` và giao diện sẽ hiện ảnh giữ chỗ.
2. **Món đã nạp không bị rút khỏi Redis (A11):** việc kiểm lại lúc nạp chỉ quyết định món có được nạp hay không. Nếu sau đó món bị gỡ, khóa của món vẫn còn trong Redis cho tới khi hết hạn. Sau khi phiên `ACTIVE` thì không nạp thêm món nào, nên khóa Redis bị mất khi phiên đang chạy không được nạp lại; spec 014 phải coi đó là lỗi vận hành và từ chối mua (đường công khai chỉ ghi cảnh báo "phiên ACTIVE không có khóa Redis").
3. **Khóa mồ côi của phiên đã hủy** tồn tại tối đa một nhịp quét (bước dọn của bộ lập lịch xóa ở lượt kế).
4. **Dòng outbox tích lại (A12):** `FlashSaleSessionStarted` được ghi cùng giao dịch mở phiên (kể cả mở muộn và phiên không có món) nhưng chưa có bộ phát Kafka, nên các dòng `PENDING` tích lại cho tới khi spec 014 làm bộ phát. Spec 014 quyết định cách xử lý dòng cũ (phát hay bỏ).
5. **Mạch `order-lookup` dùng chung:** đăng ký của Merchant có thể nhận `503` khi bộ nạp làm mạch mở.
6. **`fs:session` không có `status` (D195):** spec 014 quyết trạng thái phiên bằng thời gian và/hoặc database.
7. **Nạp trước có thể bỏ đói phiên xa hơn (hạn chế dải 4b số 7):** mỗi lượt, bước nạp trước chọn các phiên sớm nhất trong cửa sổ nạp, tối đa `batch-size` phiên. Nếu có hơn `batch-size` phiên `SCHEDULED` nằm trong cửa sổ cùng lúc, các phiên xa hơn không được nạp cho tới khi phiên sớm hơn đã mở. Bước mở tự nạp phiên trước khi mở (A10) nên phiên không bị mở thiếu món vì hạn chế này; hạn chế chỉ làm phiên xa hơn được nạp muộn hơn.
8. **Đường công khai khi Redis chết và phiên `ACTIVE` không có đăng ký `APPROVED` nào:** không có gì để đọc nên không gọi Redis và trả `itemsAvailable: true`.
9. **Dữ liệu thử của smoke:** script giữ lại phiên và đăng ký thử; lệnh dọn được in ra cuối script, không tự chạy.

## 10. Việc để cho spec 014

Bộ phát outbox (đọc dòng `PENDING` của `outbox_events`, phát lên topic `flashsale-events`, khóa thông điệp là `aggregate_id`, đánh dấu `SENT` hoặc `FAILED`); quyết định xử lý các dòng `FlashSaleSessionStarted` đã tích lại; đường mua và giữ suất (Lua trừ `fs:stock`, `fs:buyers`); các quy ước ở `contracts/redis-keys.md` mục 4.

## 11. Việc cố ý không làm ở 013 (D204)

Gỡ món khỏi phiên (UC35.3); đăng ký lại sau khi bị từ chối; sửa giá hay số suất sau khi đăng ký; phát Kafka và `spring-kafka`; xóa khóa lúc đóng phiên và đối soát (015); giữ suất, Lua giữ suất, giới hạn tốc độ mua (014); giao diện; `notification-service`; đệm cho đường công khai; cờ "đã nạp"; thư viện khóa phân tán.
