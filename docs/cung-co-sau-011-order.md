# Củng cố sau 011, số 1: cùng Idempotency-Key, thân yêu cầu khác thì 409 (order-service)

Nhánh `cung-co-sau-011-order`, tách từ `main` tại `a147b2f` (main đã có `V4__payment_transactions_reconcile.sql` của payment-service). Việc làm trực tiếp, không qua Spec Kit. Chưa commit.

## Vấn đề

Trước đây `POST /orders` gửi lại cùng `Idempotency-Key` luôn trả `200` đơn cũ, kể cả khi thân yêu cầu khác (008 plan.md mục "Lệch so với spec" 1, research.md D88). Khách sửa địa chỉ hoặc tổng tiền mà giao diện vô tình dùng lại khóa sẽ nhận đơn cũ với địa chỉ cũ mà không biết.

## Đã làm

- **Flyway V3** `database/order-service/V3__order_request_fingerprint.sql`: thêm cột `orders.request_fingerprint VARCHAR(64)`, cho phép `NULL`. V1, V2 không đổi.
- **`OrderFingerprint`** (`order-service/.../order/OrderFingerprint.java`): SHA-256, hex chữ thường 64 ký tự, không khóa bí mật. Tính từ `PlaceOrderRequest` đã được `PlaceOrderValidator` chuẩn hóa, nên cùng cách chuẩn hóa với giá trị lưu vào đơn.
- **`Order`**: thêm trường `requestFingerprint` (ánh xạ cột mới) và tham số cuối cho `newCod`, `newVnpay`.
- **`PlaceOrderService`**: lưu vân tay khi tạo đơn; mọi nơi trả lại đơn cũ đều so vân tay qua `sameBodyOrConflict`; khác thì `ApiException 409 IDEMPOTENCY_KEY_REUSED`. `ErrorCode.IDEMPOTENCY_KEY_REUSED` là mã mới.
- **Frontend**: `lib/commerceErrors.ts` thêm mã vào `KNOWN_CODES` và nhãn "Đơn này khác với lần gửi trước. Kiểm tra lại thông tin rồi bấm Đặt hàng." cho `placeOrder`. `isRetryableOrderError` không đổi, nên mã mới không thuộc nhóm thử lại và `afterResult` trả `null`: lần đặt kế tiếp sinh khóa mới (có test).
- **Tài liệu hợp đồng**: `specs/008-order-service/contracts/order-api.md` (bảng phản hồi và đoạn mô tả vân tay), `common.md` (dòng mã lỗi mới), `specs/009-giao-dien-dat-hang-cod/contracts/error-messages.md` (dòng nhãn mới). Ba chỗ cũ của 008 nói "thân khác thì trả đơn cũ" (plan.md dòng 245, research.md dòng 127, tasks.md dòng 289) được thêm ghi chú "Đã thay".

## Trường nào vào vân tay

Tám trường của thân yêu cầu, theo đúng thứ tự: `paymentMethod`, `expectedTotal`, `recipientName`, `recipientPhone`, `deliveryStreet`, `deliveryWard`, `deliveryProvince`, `deliveryNote`. Đó là toàn bộ trường của `PlaceOrderRequest`, không bỏ trường nào.

Chuẩn hóa (do validator làm trước khi băm): cắt khoảng trắng hai đầu mọi chuỗi; số điện thoại bỏ khoảng trắng và dấu chấm; ghi chú giao rỗng hoặc toàn khoảng trắng thành `null`. Mỗi trường được ghi vào chuỗi băm dạng `<số byte UTF-8>:<giá trị>` (`-1:` cho `null`), nên chuyển chữ giữa hai trường kề nhau cho vân tay khác.

## Hành vi

| Tình huống | Kết quả |
|---|---|
| Cùng khóa, cùng vân tay | `200` đơn cũ |
| Cùng khóa, khác vân tay | `409 IDEMPOTENCY_KEY_REUSED`; không tạo đơn, đơn cũ không đổi |
| Đơn cũ có vân tay `NULL` (tạo trước V3) | coi như khớp: `200` với mọi thân, như trước |
| Hai khách cùng chuỗi khóa | hai đơn, không ảnh hưởng nhau |
| Lock quá 3 s | `409 ORDER_REQUEST_IN_PROGRESS`, không đổi |
| Hai yêu cầu đồng thời cùng khóa | một yêu cầu tạo đơn; yêu cầu thua bắt `DuplicateIdempotencyKeyException`, đọc đơn thắng rồi so vân tay (cùng thân `200`, khác thân `409`) |

Đường chạy đua giữ nguyên cấu trúc cũ (chỉ mục duy nhất `uq_orders_customer_idempotency` quyết định bên thắng, bên thua đọc lại); chỉ thêm bước so vân tay sau khi đọc lại.

## Thay đổi hành vi cần biết

1. Test cũ `theSameKeyReturnsTheSameOrderWith200EvenWithAnEmptyCartOrAnotherBody` khẳng định `200` cho thân khác và cho thân `{}`. Hành vi đó cố ý đổi nên test được thay bằng các test mới (giống cách xử lý test cũ ở D160 của 011).
2. Đơn **có** vân tay mà gửi lại với thân không hợp lệ giờ trả `400 VALIDATION_ERROR` (trước đây trả `200` vì không kiểm thân). Đây là lựa chọn của tôi: không thể so vân tay một thân không chuẩn hóa được. Đơn cũ có vân tay `NULL` vẫn trả `200`.
3. Mỗi lần gửi lại với đơn có vân tay giờ có thêm một lần phân tích và băm thân (rất nhẹ).

## Kiểm thử

Viết test trước, chạy pha đỏ với bản khung (vân tay trả chuỗi rỗng, chưa so sánh), rồi cài đặt.

- **Pha đỏ (Maven, bốn lớp):** 59 test, 24 đỏ: `IdempotencyTest` 13/23 đỏ (7 dòng của `changingAnyFieldOfTheFingerprintGives409`, cộng `theSameKeyWithAnotherExpectedTotalIs409AndMakesNoSecondOrder`, `theSameKeyWithAnotherAddressIs409`, `removingTheDeliveryNoteIsAnotherBody`, `theFingerprintIsStoredAsSha256HexOfTheNormalizedBody`, `anInvalidBodyWithTheKeyOfAFingerprintedOrderIs400NotTheOldOrder`, `concurrentRequestsWithTheSameKeyAndTwoDifferentBodies...`); `OrderFingerprintTest` 11/12 đỏ.
- **Sau cài đặt:** `.\mvnw.cmd -pl order-service -am test`: `event-consumer-common` 18, `order-service` 621, 0 lỗi, BUILD SUCCESS. Trong đó `IdempotencyTest` 23, `OrderFingerprintTest` 12 (mới), `SchemaMigrationTest` 7 (thêm kiểm V3 và cột), `ErrorEnvelopeTest` 17 (thêm mã mới vào tập mã của hợp đồng).
- **Frontend:** `npm test` 34 tệp, 542 test xanh; `npm run lint` không cảnh báo; `npm run build` xong (chỉ có cảnh báo cỡ chunk có sẵn).

### Test chưa từng thấy đỏ (không phải do cài đặt nên đỏ)

- Java: `theSameKeyAndTheSameBodyReturnTheSameOrderWith200EvenWithAnEmptyCart`, `extraWhitespaceAndPhoneSeparatorsDoNotChangeTheFingerprint`, `aBlankNoteAndNoNoteAreTheSameBody`, `twoCustomersWithTheSameKeyAndDifferentBodiesNeverConflict`, `anOrderWithoutAFingerprintMatchesAnyBodyEvenAnInvalidOne` và `OrderFingerprintTest.theSameRequestGivesTheSameFingerprint`: đều xanh ngay với bản khung vì hành vi cũ đã thỏa. Chúng là test bảo vệ chống lùi, không chứng minh được phần mới. Riêng test khoảng trắng và ghi chú rỗng chỉ đáng tin khi đi cùng các test "đổi trường thì 409" (đã đỏ).
- `SchemaMigrationTest` (V3, cột) và `ErrorEnvelopeTest` (mã mới): bản khung đã có sẵn V3 và mã nên chưa chạy ở trạng thái thiếu; coi như chưa thấy đỏ.
- Frontend: chỉ dòng nhãn trong `commerceErrors.test.ts` đã thấy đỏ (1/78). Các test mới còn lại (dòng `409 IDEMPOTENCY_KEY_REUSED` trong `orderAttempt.test.ts`, danh sách "không rỗng" và danh sách "không thử lại" trong `commerceErrors.test.ts`, test hook `usePlaceOrder.test.tsx` "đặt lại gửi khóa KHÁC") xanh ngay vì hành vi mặc định đã đúng (mã lạ không thuộc nhóm thử lại).

## Đột biến thủ công (một cái)

Tệp `PlaceOrderService.java`, một chỗ trong `sameBodyOrConflict`: `if (stored != null && !stored.equals(fingerprint))` đổi thành `if (false)` (bỏ so sánh vân tay).

| Mốc | `tr -d '\r' < tệp \| git hash-object --stdin` |
|---|---|
| trước | `fa042d09340833beae1d333664d6e9c5f336b91e` |
| đột biến | `9e67bd637579daf841ec965e2ca51ef848ca61f9` |
| sau (hoàn nguyên bằng sửa ngược) | `fa042d09340833beae1d333664d6e9c5f336b91e` |

Kết quả: `IdempotencyTest` 11/23 đỏ, gồm test nêu tên `theSameKeyWithAnotherExpectedTotalIs409AndMakesNoSecondOrder`, `theSameKeyWithAnotherAddressIs409`, `removingTheDeliveryNoteIsAnotherBody`, bảy dòng của `changingAnyFieldOfTheFingerprintGives409` và test đồng thời hai thân. Hash sau bằng hash trước. Không dùng `git checkout`, `restore`, `stash`, `reset`; không sửa mã khi Maven đang chạy.

## Hạn chế còn lại

- Chỉ một đột biến, ở hàm dùng chung cho cả ba đường trả đơn cũ (bước 3, kiểm lại khi giỏ trống, đường thua cuộc đua). Test đồng thời bao đường thua cuộc đua nhưng không đảm bảo luôn đi vào nhánh `DuplicateIdempotencyKeyException` (phụ thuộc thời điểm); đường "kiểm lại khi giỏ trống" không có test riêng.
- Đơn tạo trước V3 không được bảo vệ: vẫn trả `200` với mọi thân. Không có cách điền ngược vân tay vì thân gốc không được lưu nguyên văn.
- Vân tay gắn với danh sách trường và cách chuẩn hóa hiện tại. Thêm trường vào `PlaceOrderRequest` hay đổi cách chuẩn hóa sau này sẽ làm vân tay của đơn đã tạo không còn khớp; khi đó phải cân nhắc phiên bản hóa vân tay.
- Chưa chạy `docker compose`, smoke hay thử với Kafka ngừng (chờ sinh viên cho phép); chưa kiểm bằng giao diện thật.
- Giao diện: `409 IDEMPOTENCY_KEY_REUSED` hiện hiện bằng thông báo chung của `placeOrder` như các `409` không thử lại khác; chưa chụp màn hình riêng.

## Smoke 008 sau việc này (nhánh `sua-smoke-008-outbox`)

`scripts/smoke-008.ps1 -CheckDb` chạy trên hệ thống đang chạy (không `docker compose up`, `down`, `build`, không làm Kafka hay Redis ngừng).

- **Trước khi sửa:** 33/34. Ca trượt duy nhất là "Outbox của đơn 89": mong đợi `OrderCompleted,OrderConfirmed,OrderCreated,OrderDelivering`, thực tế rỗng.
- **Nguyên nhân:** truy vấn kiểm outbox lọc `status = 'PENDING'` (viết từ 008), nhưng từ 010 `OutboxRelay` đánh `SENT` ngay sau khi Kafka xác nhận. Đã xác minh chỉ đọc bằng `psql`: đơn 89 có đúng bốn dòng `OrderCreated`, `OrderConfirmed`, `OrderDelivering`, `OrderCompleted`, cả bốn `SENT`. Lỗi nằm ở script, không ở service.
- **Cách sửa:** bỏ điều kiện `status` khỏi truy vấn; script đối chiếu theo loại sự kiện của đơn, không phụ thuộc đã `SENT` hay chưa. Mô tả đầu script cập nhật theo.
- **Ca mới E5b** (ngay sau E5): gửi lại đúng `Idempotency-Key` của E4 nhưng `expectedTotal` cộng 1000, các trường khác giữ nguyên; mong đợi `409 IDEMPOTENCY_KEY_REUSED`. Có `-CheckDb` thì thêm một bước chỉ đọc: số đơn của khách thử trong `order_db` không tăng so với trước E5b.
- **Sau khi sửa:** 36/36 đạt, 0 trượt, 20 giây (34 cũ, cộng hai dòng E5b; dòng outbox của đơn 98 đạt).
