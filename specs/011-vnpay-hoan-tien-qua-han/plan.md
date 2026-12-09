# Implementation Plan: thanh toán VNPay, IPN, hoàn tiền và hủy đơn quá hạn

**Branch**: `011-vnpay-hoan-tien-qua-han` | **Date**: 2026-12-09 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/011-vnpay-hoan-tien-qua-han/spec.md` (đã clarify Q1–Q7, F1–F3, A6, ân hạn FR-303 ngày 2026-12-09)

Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6. Quyết định chi tiết, nguồn tra cứu và lý do ở [research.md](research.md) (**D145–D160**). Cấu trúc dữ liệu: [data-model.md](data-model.md). Hợp đồng: [contracts/payment-api.md](contracts/payment-api.md), [contracts/payment-events.md](contracts/payment-events.md), [contracts/contract-deltas.md](contracts/contract-deltas.md). Cách chạy và kiểm: [quickstart.md](quickstart.md).

## Summary

Đây là Saga thanh toán đầy đủ cho đơn VNPAY, **backend thuần** (payment-service, order-service, Gateway), không đổi frontend.

**P1 – trả tiền và IPN.** order-service cho đặt `VNPAY` (đơn `PENDING_PAYMENT`, hạn X). payment-service tạo `payments` từ `OrderCreated`, cấp liên kết thanh toán đã ký HMAC-SHA512 qua **Adapter** (VNPay sandbox hoặc Mock, chọn bằng cấu hình), nhận **IPN** công khai (kiểm chữ ký → tìm giao dịch → đối chiếu số tiền → áp kết quả) và phát `PaymentCompleted`/`PaymentFailed` lên topic mới `payment-events` bằng bộ phát outbox riêng. order-service nhận `payment-events` bằng `event-consumer-common` và chuyển đơn `PENDING_PAYMENT → PENDING_CONFIRMATION` (đã trả) hoặc `CANCELLED` (thất bại). Đơn COD hoàn tất nay đặt `payment_status = PAID`.

**P2 – hoàn tiền.** Lệnh hoàn toàn bộ trong `refunds`, tạo bởi bên đến sau của cặp "đơn bị hủy" và "IPN thành công" (có chốt duy nhất của `V1`), thực hiện qua Adapter ngoài luồng IPN/consumer, thử lại theo `N` (tính cả lần đầu) và `T` bằng bộ quét nhỏ; tiền về muộn đi `CANCELLED`/`FAILED → PAID → REFUNDED` với lý do hoàn mới `LATE_PAYMENT` (migration `V2` của payment-service). order-service nhận `PaymentRefunded` để đặt `payment_status = REFUNDED`.

**P3 – quá hạn.** order-service có bộ lập lịch (chọn dòng `FOR UPDATE SKIP LOCKED`, mỗi đơn một giao dịch) hủy `PAYMENT_TIMEOUT` (sau ân hạn `G`) và `CONFIRMATION_TIMEOUT`.

**Hai khoảng trống spec phát hiện ở plan:** (1) `payments` của `V1` không lưu hạn thanh toán nhưng FR-121/FR-122 cần → cột `payments.payment_deadline` trong `V2` (D152); (2) việc bật VNPAY và khách hủy từ `PENDING_PAYMENT` làm đổi một số test 008 ngoài hai chỗ SC-009 đã cho phép → liệt kê để sinh viên duyệt (mục "Lệch so với spec").

## Technical Context

**Language/Version**: Java 21, Spring Boot 4.1.2, Spring Cloud 2025.1.4 (không đổi).

**Primary Dependencies**: payment-service thêm `spring-cloud-starter-openfeign` (5.0.4, Feign 13.6.1 theo BOM; HTTP client duy nhất, cho API hoàn tiền và truy vấn của VNPay); order-service thêm module nội bộ `event-consumer-common` (nhận `payment-events`). Không có phiên bản mới ngoài BOM. Không Resilience4j ở payment-service (thử lại do bộ quét hoàn tiền, D160). Kafka client `spring-kafka` 4.1.2 / `kafka-clients` 4.2.2 đã có từ 010.

**Storage**: PostgreSQL 16: `payment_db` thêm **`V2`** (`LATE_PAYMENT`, `payments.payment_deadline`), dùng lần đầu `payment_transactions`, `vnpay_ipn_logs`, `refunds`, `outbox_events`; `order_db` **không migration** (dùng cột và chỉ mục của `V1`, lần đầu dùng `processed_events`). Kafka 4.3.1 (KRaft): topic mới `payment-events` (3 partition) và `payment-events.order-service.DLT`.

**Testing**: JUnit 6, Testcontainers 2.0.5 (`postgres:16`, `apache/kafka:4.3.1`, `redis:8` cho order-service) như 010; máy chủ HTTP giả (JDK) cho API của VNPay; `MutableClock` cho bộ lập lịch; đột biến M1–M14 (SC-011); smoke `scripts/smoke-011.ps1` (SC-012).

**Target Platform**: container Linux (profile `gateway` của Compose) và chạy từ máy host Windows (`-Duser.timezone=UTC`).

**Project Type**: hệ microservices (web-service), tính năng backend; Maven đa mô-đun.

**Performance Goals**: IPN thành công → đơn `PENDING_CONFIRMATION` ≤ 10 giây (SC-001); hủy quá hạn trong `G + nhịp quét + 10 s` (SC-006).

**Constraints**: bí mật VNPay chỉ từ biến môi trường, không vào tệp hay nhật ký (SC-010); mọi đổi trạng thái là cập nhật có điều kiện; hoàn tiền một lần dù đua; không đổi `order-events` ngoài giá trị `OrderCompleted.paymentStatus` của COD (FR-103); không sửa `V1`/`V2` đã chạy; không frontend.

**Scale/Scope**: một sinh viên, đồ án; hàng chục đơn thử, vài trăm sự kiện; không đo tải.

## Ba điểm nối bắt buộc (mục 7.3.1; yêu cầu bắt buộc 3)

| Điểm | Tên | Ghi chú |
|---|---|---|
| (a) hỏi trạng thái giao dịch theo mã | `PaymentGateway.queryTransaction(TransactionLookup)` (gói `vn.giaodoan.payment.gateway`); `MockPaymentGateway` cài từ bộ nhớ của Mock; `VnpayPaymentGateway` cài **thật** qua `VnpayApiClient` (`vnp_Command=querydr`) vì tài liệu cho phép (D145); chặn bởi U2 cho tới khi kiểm sandbox | không có job hay HTTP nào gọi (FR-113) |
| (b) áp dụng kết quả thanh toán | `PaymentResultService.apply(PaymentResult)` → `ApplyOutcome` (gói `vn.giaodoan.payment.payment`) | bảng quyết định D151; đường IPN chỉ gọi nó (FR-138) |
| (c) hoàn tiền theo mã lệnh | `RefundService.execute(long refundId)` và `RefundService.executeDue(long refundId, Instant now)` (gói `vn.giaodoan.payment.refund`) | bộ quét `RefundRetryScheduler` và `RefundTrigger` chỉ là bên gọi; không API chạy lại hoàn `FAILED` (FR-216) |

## Cấu hình mới (mặc định trong `application.yml`; không bí mật nào có giá trị trong tệp)

| Thuộc tính | Biến môi trường | Mặc định | Service |
|---|---|---|---|
| `app.payment.provider` | `PAYMENT_PROVIDER` | `mock` | payment |
| `app.payment.vnpay.tmn-code` / `hash-secret` | `VNPAY_TMN_CODE` / `VNPAY_HASH_SECRET` | **không có giá trị** | payment |
| `app.payment.vnpay.pay-url` / `api-url` / `return-url` / `server-ip` / `order-type` | `VNPAY_URL` / `VNPAY_API_URL` / `VNPAY_RETURN_URL` / `VNPAY_SERVER_IP` / — | theo D146 | payment |
| `app.payment.mock.pay-url` / `refund-mode` | — / `PAYMENT_MOCK_REFUND_MODE` | `https://mock.vnpay.invalid/paymentv2/vpcpay.html` / `accept` | payment |
| `app.payment.link.retry-after` | — | `2s` | payment |
| `app.payment.refund.max-attempts` (N) / `retry-interval` (T) / `sweep-interval` / `batch-size` / `connect-timeout` / `read-timeout` | — | `5` / `30s` / `5s` / `20` / `3s` / `10s` | payment |
| `app.outbox.publisher.*` (như order-service) | — | `enabled true`, `interval 1s`, `batch-size 50`, `max-retries 10`, `held-log-interval 60s` | payment |
| `app.order.payment-timeout` (X) / `confirm-timeout` (Y) | `ORDER_PAYMENT_TIMEOUT` / `ORDER_CONFIRM_TIMEOUT` | `10m` / `7m` (Y nay đọc biến; giá trị mặc định không đổi) | order |
| `app.order.expiry.enabled` / `interval` / `batch-size` / `payment-grace` (G) | — / — / — / `ORDER_PAYMENT_GRACE` | `true` / `10s` / `50` / `30s` | order |
| `app.consumer.retry.interval` / `max-attempts` | — | `1s` / `3` (như payment-service 010) | order |

Test đặt `app.outbox.publisher.enabled=false`, `app.order.expiry.enabled=false` và `spring.kafka.listener.auto-startup=false` ở order-service để test cũ không cần Kafka (SC-009, D155, D157).

## Constitution Check

*Cổng: phải đạt trước Phase 0, kiểm lại sau Phase 1.* Nguồn: `.specify/memory/constitution.md` (6 nguyên tắc) và `CLAUDE.md`.

| Nguyên tắc | Đánh giá trước và sau thiết kế |
|---|---|
| **I. Ranh giới service và dữ liệu riêng** | Đạt. Chín service giữ nguyên, không đọc database của nhau, không khóa ngoại giữa hai database. Hai dữ liệu liên service đi bằng sự kiện: hạn thanh toán sao vào `payments.payment_deadline` từ `OrderCreated` (không gọi order-service). Bộ phát outbox **sao mẫu** thay vì mô-đun dùng chung mã chạm bảng (D154). |
| **II. Sự kiện cho ghi, REST cho đọc** | Đạt. Mọi đổi trạng thái liên service (`PaymentCompleted/Failed/Refunded`, `OrderCancelled`) đi qua Kafka với Transactional Outbox (payment-service mới, order-service đã có) và Idempotent Consumer (`event-consumer-common` ở cả hai bên). Hai đường HTTP của khách chỉ đọc hoặc tạo giao dịch nội bộ của chính payment-service. OpenFeign là HTTP client duy nhất; **ghi chú:** `VnpayApiClient` gọi **cổng thanh toán bên ngoài** (không phải service nội bộ) bằng POST hoàn tiền; nguyên tắc II điều chỉnh thay đổi trạng thái **giữa các service**, nên đây không vi phạm; ghi vào Complexity Tracking để sinh viên thấy. Không RestTemplate, không WebClient (frontend dùng Axios theo tài liệu riêng). |
| **III. Xác thực tập trung tại API Gateway** | Đạt. Chỉ Gateway giải mã JWT; payment-service đọc `X-User-Id`, `X-User-Roles`; không mở cổng ra ngoài Docker (8090/8091 không publish). Đường IPN là **ngoại lệ công khai duy nhất** (bảo vệ bằng chữ ký). Bí mật VNPay chỉ từ biến môi trường, che trong log và nhật ký IPN (D146). |
| **IV. Schema do Flyway quản lý** | Đạt. Chỉ thêm `V2` cho payment-service (kiểm số kế tiếp thật: payment `V1` → `V2`; order `V1`,`V2` không cần `V3`); không sửa `V1`/`V2` đã chạy; `ddl-auto=validate`; tiền `BIGINT`, thời gian `TIMESTAMPTZ`, trạng thái `VARCHAR + CHECK` + `@Enumerated(STRING)`; SQL là nguồn chuẩn. |
| **V. Spec-Driven, từng bước có duyệt** | Đạt. Plan xong thì **dừng** chờ duyệt; không `tasks.md`, không mã, không commit. Không làm Should/Could/Won't (đối soát, API chạy lại hoàn `FAILED`, vân tay `Idempotency-Key` chỉ chừa ba điểm nối). |
| **VI. Hỏi, không đoán** | Đạt có điều kiện. Điểm tài liệu VNPay thiếu hoặc mâu thuẫn (U1–U9) **đã ghi, không đoán**, và danh sách cần sinh viên xác nhận ở mục dưới. Không điểm nào của `docs/quyet-dinh-con-treo.md` bị chọn thay (ĐM-02 đã chốt ở clarify; ĐM-05, ĐM-06, ĐM-12 theo clarify). |

Kiểm lại sau thiết kế: không phát sinh vi phạm mới. Điểm cần theo dõi: giữ khóa dòng `refunds` trong lúc gọi VNPay (có hạn chờ 3 s + 10 s, như bộ phát outbox giữ khóa trong lúc gửi Kafka).

## Quyết định cho các điều kiện P1–P8 của spec (tóm tắt; chi tiết ở research.md)

| Điều kiện | Quyết định | Mục |
|---|---|---|
| **P1** Tài liệu VNPay, IP khách | Đã tra ngày 2026-12-09 (bốn trang `sandbox.vnpaytest.vn/apis/docs`, API `vnp_Version 2.1.0`); nguồn, bảng tham số, mã, chuỗi ký ghi ở D145; chín điểm chưa rõ U1–U9 có hướng xử lý; IP khách = phần tử cuối `X-Forwarded-For` như identity-service, không đổi Gateway | D145, D149 |
| **P2** `payment-events`, bộ phát | Sao mẫu `OutboxRelay` vào payment-service (không mô-đun mới); topic 3 partition, khóa = mã đơn, nhóm `order-service`, `payment-events.order-service.DLT`; phong bì giống `order-events` | D154; `contracts/payment-events.md` |
| **P3** IPN qua Gateway | Giữ route và đường công khai `/api/payment-service/vnpay/ipn`, **không giới hạn tốc độ** (cân nhắc lại: từ chối nhầm làm mất đơn đã trả, sửa test không đáng); **bỏ `/vnpay/return`** | D158 |
| **P4** order-service nhận `payment-events` | `event-consumer-common` + `processed_events` có sẵn, nhóm `order-service`, test cũ tắt `auto-startup` | D155 |
| **P5** Máy trạng thái | bảng bước hợp lệ đầy đủ, `SystemAction` tách khỏi `OrderAction`, cập nhật có điều kiện, `OrderSystemTransitionService`, hủy và `PaymentCompleted` đồng thời, COD `PAID` | D156, D157 |
| **P6** Migration | payment `V2` (`LATE_PAYMENT`, `payment_deadline`); order **không** migration | D152; `data-model.md` |
| **P7** Kiểm thử | Mock, ký IPN trong script, Testcontainers, vectơ chữ ký độc lập, đột biến M1–M14, `giai-thich-kiem-thu.md` | D159 |
| **P8** Cổng, vai trò, smoke | cổng 8090/8091 không đổi; luật vai trò `CUSTOMER` cho `/payments/**`; `scripts/smoke-011.ps1`; mở rộng `clean-test-data.ps1` | D158, D159 |

**Quyết định kèm theo** (không phải điều kiện P): tên biến môi trường `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET`, `VNPAY_URL` giữ như đề xuất (D146); lý do hoàn mới `LATE_PAYMENT` (D152); `N` tính cả lần đầu (D153); điều kiện thành công IPN là **cả hai** mã `00` (D150).

## Lệch so với spec và điểm cần sinh viên duyệt

Các mục 1–5 và 7 đã **chốt ngày 2026-12-09** (ghi ở đầu `tasks.md`, mục "Quyết định của sinh viên cho plan"); mục 6 xử lý bằng một task kiểm tay của sinh viên (chưa chốt); còn lại là thông tin.

1. **[CHỐT 2026-12-09: duyệt sửa đúng danh sách ở D160, đổi kỳ vọng sang hành vi mới, không xóa test; test hay script cũ khác phải hỏi trước]** **Test và script cũ phải đổi ngoài hai chỗ SC-009 cho phép** (SC-009: "muốn sửa phải được liệt kê và hỏi trước"). Bật VNPAY (FR-101) và khách hủy từ `PENDING_PAYMENT` (FR-164) làm đỏ chắc chắn: `PlaceOrderFlowTest.CheckOrder.vnpayDoesNotReadTheCart`, `PlaceOrderRequestValidationTest.vnpayWithAValidBodyIsNotSupported`, `OrderStateMachineTest` (`exactlySixPairsOutOfFortyTwoAreValid` và kiểm chỉ `PENDING_CONFIRMATION` của `CANCEL`), bước E8 của `scripts/smoke-008.ps1`; 010: `CodPaymentRulesTest.eventsOfAVnpayOrderCreateNothingAreMarkedProcessedAndWarn`, `SchemaMigrationTest.flywayAppliedExactlyV1Successfully` (spec đã yêu cầu), `PaymentIntegrationTest.resetState`. Bảng đầy đủ ở D160. **Đề xuất: duyệt sửa đúng các mục này theo hướng "đổi kỳ vọng sang hành vi mới, thêm test cho hành vi mới", không xóa test.**
2. **[CHỐT 2026-12-09: giữ trong `ErrorCode`, không phát từ 011, ghi vào `ket-qua.md`]** **Mã lỗi `PAYMENT_METHOD_NOT_SUPPORTED`:** đề xuất **giữ trong `ErrorCode`** (không còn phát) để `ErrorEnvelopeTest.errorCodesAreExactlyThoseOfTheContract` không đổi; hợp đồng ghi "không còn phát từ 011". Phương án khác: xóa khỏi enum và sửa test đó (thêm một test nữa vào danh sách ở mục 1).
3. **[CHỐT 2026-12-09: bỏ route và đường công khai, sửa ba tệp Gateway]** **Bỏ đường công khai `/vnpay/return`** (FR-136, FR-401: backend không có xử lý cho Return URL): cần sửa `PublicVnpayRouteTest`, `MockDownstreamController` và `application-test.yml` của Gateway. Phương án khác: giữ (không sửa test, nhưng giữ một đường công khai không có hàm xử lý).
4. **[CHỐT 2026-12-09: duyệt cột `payments.payment_deadline` trong `V2`]** **Cột mới `payments.payment_deadline` trong `V2`** (spec P6 cho phép "cột phụ trợ", nhưng spec chưa nêu): không có thì không thực hiện được FR-121 và FR-122 (D152).
5. **[CHỐT 2026-12-09: thành công khi cả `vnp_ResponseCode` và `vnp_TransactionStatus` đều `00` (AND)]** **Điều kiện thành công IPN lệch mẫu PHP của VNPay** (mẫu dùng OR, FR-133 viết "cả hai"): chọn **AND** (D150, U6). Nếu sinh viên muốn theo mẫu PHP thì đổi một dòng và một test.
6. **[CHƯA CHỐT: có một task kiểm tay do sinh viên làm trên sandbox cho U1, U2, U5 (`tasks.md` T124); cài đặt hoàn tiền và truy vấn thật không tính là xong khi chưa có xác nhận của sinh viên]** **Tài liệu VNPay còn thiếu cho phần gọi API thật** (yêu cầu bắt buộc 1: "nếu không tra được thì dừng và nói rõ cần dán đoạn nào"). Phần **tạo URL, ký, IPN, mã phản hồi** đã đủ. Cần sinh viên xác nhận (bằng cách dán đoạn tài liệu hoặc thử một lần hoàn tiền trên sandbox) **trước khi coi cài đặt hoàn tiền và truy vấn thật là xong**, không chặn Mock và mọi phần còn lại:
   - **U1:** trang `querydr&refund.html`, bảng yêu cầu `refund`: `vnp_Amount` có nhân 100 không (trang chỉ nêu nhân 100 ở phần tạo URL);
   - **U2:** cùng trang: thuật toán và cách mã hóa của `hashWithSecureType` cho chuỗi `|` của `refund` và `querydr` (plan giả định HMAC-SHA512, cùng khóa, không mã hóa URL, theo trang đổi thuật toán);
   - **U5:** `vnp_RequestId` "không lặp trong ngày" so với việc dùng lại mã yêu cầu hoàn khi thử lại (spec yêu cầu dùng lại);
   - U3 (hai bảng mã `refund` mâu thuẫn), U4 (có hoàn tiền trong sandbox không), U7 (`sandbox.vnpayment.vn` hay `vnpaytest.vn`), U8 (`vnp_OrderType`) chỉ để biết.
7. **[CHỐT 2026-12-09: không thêm `paymentDeadline` vào `OrderDetail` ở 011; giao diện 012 lấy hạn từ `GET /payments/orders/{orderId}`]** **`paymentDeadline` chưa có trong `OrderDetail`** (chi tiết đơn): spec 011 không có FR nào đòi; giao diện 012 sẽ cần để đếm ngược. Đề xuất **không thêm ở 011** (thêm một trường vào phản hồi 008 có thể đổi test của 008); thêm ở 012 cùng giao diện. Nếu muốn thêm ở 011 thì cần FR mới.
8. **Số task có thể vượt 80** (yêu cầu bắt buộc 8): ước tính khoảng 95 ± 10 (mục "Phase" bên dưới). Nếu `/speckit-tasks` cho kết quả > 80, đề xuất tách tại ranh giới Phase 3/Phase 4 (P1 + P2 ở 011; P3 hủy quá hạn thành tính năng nhỏ kế tiếp) vì P3 chỉ phụ thuộc order-service; quyết định ở bước tasks.
9. **Mock chưa có trang giả lập:** liên kết Mock trỏ `https://mock.vnpay.invalid/...` (không phân giải); smoke không mở liên kết. Trang giả lập nếu cần thuộc 012. Spec nói "liên kết trỏ tới trang giả lập của Mock"; plan diễn giải là địa chỉ cấu hình được, không có trang thật ở 011.
10. **Lấy liên kết trả `201`, "đang chuẩn bị" trả `200`:** phân biệt bằng mã HTTP và trường `paymentStatus` (`contracts/payment-api.md`). Không có trong spec; nếu muốn khác thì sửa hợp đồng.
11. **Không sửa `docs/` ở bước plan** (theo yêu cầu): `docs/phien-ban-cong-nghe.md`, `docs/tien-do-thiet-ke-csdl.md`, `docs/thiet-ke-csdl.md`/`ma-sql-tao-database.md` (thêm cột và giá trị mới), UC14/UC15/UC17/UC41 cập nhật ở Phase 5 hoặc đồng bộ lớn, có duyệt.

## Project Structure

### Documentation (this feature)

```text
specs/011-vnpay-hoan-tien-qua-han/
├── spec.md                   # đã duyệt
├── plan.md                   # tệp này
├── research.md               # D145–D160
├── data-model.md             # V2, vòng đời bảng, bất biến
├── quickstart.md             # chạy, smoke, đột biến, kiểm tay
├── contracts/
│   ├── payment-api.md        # hai đường khách + IPN
│   ├── payment-events.md     # topic payment-events
│   └── contract-deltas.md    # sửa hợp đồng 008/010 và Gateway (FR-103, FR-104)
├── checklists/requirements.md
├── tasks.md                  # (chưa tạo; /speckit-tasks)
├── giai-thich-kiem-thu.md    # (Phase 5)
└── ket-qua.md                # (Phase 5)
```

### Source Code (repository root)

```text
database/payment-service/
└── V2__vnpay_late_refund_reason_and_payment_deadline.sql   # MỚI

payment-service/
├── pom.xml                                       # + spring-cloud-starter-openfeign
├── src/main/resources/application.yml            # + app.payment.*, app.outbox.publisher.*, feign
├── src/main/java/vn/giaodoan/payment/
│   ├── PaymentServiceApplication.java            # + @EnableScheduling, @EnableFeignClients
│   ├── config/    PaymentProperties, RefundProperties, OutboxProperties, KafkaProducerConfig (topic payment-events),
│   │              ClockConfig, WebConfig, RefundExecutorConfig                              # MỚI
│   ├── gateway/   PaymentGateway, MockPaymentGateway, VnpayPaymentGateway, VnpayApiClient (Feign), VnpaySigner,
│   │              PaymentUrlRequest/PaymentUrl, RefundCommand/RefundOutcome, TransactionLookup/TransactionStatusResult  # MỚI
│   ├── payment/   Payment (+paymentDeadline), PaymentRepository (mở rộng), VnpayPaymentService, PaymentResultService,
│   │              PaymentResult, ApplyOutcome, PaymentTransactionStore, PaymentLinkService, PaymentQueryService,
│   │              PaymentController, TxnRefGenerator                                         # CodPaymentService không đổi
│   ├── ipn/       VnpayIpnController, VnpayIpnService, IpnLogStore                           # MỚI
│   ├── refund/    RefundService, RefundStore, RefundTrigger, RefundRetryScheduler            # MỚI
│   ├── outbox/    OutboxRelay, OutboxRelayRepository, OutboxPublisher, SendFailureClassifier, PaymentEventWriter  # MỚI (sao mẫu 010)
│   ├── event/     OrderEventHandler (chọn lớp theo paymentMethod)                            # SỬA
│   ├── security/  CurrentUser, CurrentUserResolver, RoleInterceptor                          # MỚI (mẫu order-service)
│   └── web/       ApiError, ApiException, ErrorCode, GlobalExceptionHandler, ClientIp        # MỚI
└── src/test/java/...                                 # test mới theo từng Phase; SchemaMigrationTest, CodPaymentRulesTest, PaymentIntegrationTest SỬA

order-service/
├── pom.xml                                       # + event-consumer-common
├── src/main/resources/application.yml            # + consumer, app.order.payment-timeout, app.order.expiry.*, confirm-timeout theo biến
├── src/main/java/vn/giaodoan/order/
│   ├── config/    PaymentEventConsumerConfig, OrderProperties (+payment-timeout), ExpiryProperties   # MỚI/SỬA
│   ├── event/     PaymentEventListener, PaymentEventHandler, OrderPaymentService                     # MỚI
│   ├── order/     OrderStateMachine (+SystemAction), SystemAction, OrderSystemTransitionService, Order (+newVnpay),
│   │              OrderRepository (mở rộng transition, markPaid, markRefunded), PlaceOrderService (bỏ bước 5),
│   │              OrderTransitionService (COD PAID, hủy từ PENDING_PAYMENT)                           # SỬA/MỚI
│   ├── outbox/    OrderEventWriter (paymentStatus sau bước cho OrderCompleted)                        # SỬA
│   └── expiry/    OrderExpiryScheduler, OrderExpiryService                                           # MỚI
└── src/test/...                                  # MỚI; PlaceOrderFlowTest, PlaceOrderRequestValidationTest, OrderStateMachineTest, MerchantOrderTransitionTest SỬA (đã/để duyệt)

api-gateway/
├── src/main/resources/application.yml            # route IPN (bỏ return), role-rules payment-service, chú thích
└── src/test/...                                  # test role-rules mới; PublicVnpayRouteTest, MockDownstreamController, application-test.yml SỬA (nếu duyệt bỏ /vnpay/return)

scripts/        smoke-011.ps1 (MỚI), clean-test-data.ps1 (SỬA), smoke-008.ps1 (SỬA bước E8, E10: đã/để duyệt)
docker-compose.yml   # payment-service: truyền VNPAY_*, PAYMENT_PROVIDER; order-service: ORDER_*_TIMEOUT, ORDER_PAYMENT_GRACE
.env.example         # thêm biến VNPAY_TMN_CODE, VNPAY_HASH_SECRET, PAYMENT_PROVIDER, ORDER_* (KHÔNG giá trị; .env của sinh viên không đụng)
```

**Structure Decision:** giữ hai service hiện có (payment-service, order-service) và Gateway; không service mới, không mô-đun mới. Mỗi Phase commit riêng theo tên tệp (không `git add -A`/`.`).

## Phase (để `/speckit-tasks` chia; mỗi Phase kết thúc test-xanh độc lập, commit riêng)

Số task là ước tính; khung kiểm "Kết thúc khi" ở [quickstart.md](quickstart.md) mục 3.

| Phase | Nội dung | Ước tính |
|---|---|---|
| **1. Nền** | `V2` và sửa `SchemaMigrationTest`/`resetState`; `PaymentProperties` (kiểm khóa, N ≥ 1); `VnpaySigner` + vectơ; `PaymentGateway`, `MockPaymentGateway`, `VnpayPaymentGateway` + `VnpayApiClient` (máy chủ HTTP giả); phụ thuộc `spring-cloud-starter-openfeign`; bộ phát outbox payment-service (`PaymentEventWriter`, `OutboxRelay`… + topic + test Kafka thật); `event-consumer-common` vào order-service, `PaymentEventListener`/`PaymentEventHandler` khung (chưa nghiệp vụ), cấu hình test tắt bên nhận; `.env.example`, `docker-compose.yml`; `NoSecretLeakTest` khung | ~20 |
| **2. P1** | order-service: `Order.newVnpay`, bỏ từ chối VNPAY, `OrderProperties` X/Y, `OrderStateMachine`+`SystemAction`, `OrderSystemTransitionService`, `OrderPaymentService` (`PaymentCompleted`/`PaymentFailed`), khách hủy từ `PENDING_PAYMENT`, COD `PAID` + `OrderEventWriter` + sửa test/script đã duyệt; payment-service: `VnpayPaymentService`, `PaymentResultService` (nhánh "thành công khi `CANCELLED`/`FAILED`" ném lỗi tạm, thay ở Phase 3), `PaymentLinkService`, `PaymentController` + `RoleInterceptor` + lỗi, `ClientIp`, `VnpayIpnService`/`Controller`/`IpnLogStore`; Gateway (route, role-rules, bỏ return) + test; sửa hợp đồng 008/010 theo `contract-deltas.md`; `smoke-011.ps1` phần P1; đường đầy đủ IPN → Kafka → đơn | ~38 |
| **3. P2** | `RefundService` (`requestRefund`, `execute`, `executeDue`), `RefundStore`, `RefundTrigger`, `RefundRetryScheduler`; nhánh `OrderCancelled` của VNPAY khi `PAID`; thay nhánh tạm ở `PaymentResultService` bằng tiền về muộn (`LATE_PAYMENT`, F3, FR-212); `PaymentRefunded` ở payment-service và `OrderPaymentService`; SC-004 (mọi thứ tự, đồng thời), SC-005 (`N` tính cả lần đầu); `smoke-011.ps1` P2 | ~16 |
| **4. P3** | `ExpiryProperties`, `OrderExpiryService` (một dòng khóa mỗi giao dịch, `SKIP LOCKED`), `OrderExpiryScheduler`, ngưỡng SC-006, hai bản song song SC-007, nhật ký FR-307, `EXPLAIN` chỉ mục hạn; `smoke-011.ps1` P3 (`-Expiry`) | ~9 |
| **5. Kiểm chứng và tài liệu** | đột biến M1–M14; một lần chạy sạch liền mạch toàn dự án; smoke trọn ở hai chế độ; `EXPLAIN` truy vấn mới; `NoSecretLeakTest` đầy đủ (SC-010); `clean-test-data.ps1`; `giai-thich-kiem-thu.md`, `ket-qua.md`; kiểm `git diff` rỗng ở `frontend/` và `V1` (SC-009); `docs/phien-ban-cong-nghe.md`, `docs/tien-do-thiet-ke-csdl.md` mục tiến độ 011 (có duyệt) | ~12 |
| **6. Củng cố** | `/speckit-converge` | ~2 |

Tổng ước tính **khoảng 95 task (97 nếu tính cả Phase 6)**: vượt ngưỡng 80, nên xem mục "Lệch so với spec" điểm 8. Các nhánh tạm của Phase 2 (ném lỗi cho "thành công khi `CANCELLED`/`FAILED`" và cho `OrderCancelled` của đơn VNPAY đã `PAID`) có test riêng ở Phase 2 và bị thay ở Phase 3 (test được sửa theo, không để lại hành vi tạm trong bản cuối).

## Chiến lược kiểm thử (tóm tắt; chi tiết ở research.md D159 và quickstart.md)

- **Không cần địa chỉ công khai:** Mock + script ký IPN bằng khóa lấy từ môi trường; vectơ chữ ký cho cài đặt VNPay bằng bản cài đặt độc lập trong test với khóa ngẫu nhiên (SC-010).
- **Dữ liệu thật:** Testcontainers PostgreSQL 16 và Kafka 4.3.1; không `@EmbeddedKafka`.
- **Điểm lõi (SC-011):** M1–M14, mỗi đột biến làm ít nhất một test đỏ; `giai-thich-kiem-thu.md` một trang.
- **Định nghĩa SC-005 (yêu cầu bắt buộc 6):** `N` **tính cả lần gọi đầu**; `N = 3`, `T = 30 s`, Mock luôn lỗi → đúng 3 lần gọi Mock (tại 0, `T`, `2T`), rồi `FAILED`, `retry_count = 3`; ngưỡng kiểm tại `+29 s`/`+30 s`/`+59 s`/`+60 s` (D153).
- **Smoke:** `scripts/smoke-011.ps1` (SC-012) ở hai chế độ chạy; khóa chỉ từ `$env:VNPAY_HASH_SECRET`.

## Complexity Tracking

Không có vi phạm hiến chương cần biện minh. Ghi chú để sinh viên thấy:

| Điểm | Vì sao chấp nhận |
|---|---|
| `VnpayApiClient` dùng OpenFeign để **POST hoàn tiền** tới cổng bên ngoài | Nguyên tắc II giới hạn thay đổi trạng thái giữa các **service**; VNPay không phải service của hệ thống và OpenFeign là HTTP client duy nhất được phép. Không có thử lại tự động của Feign (`NEVER_RETRY`); thử lại do bộ quét hoàn tiền có đếm. |
| Giữ khóa dòng `refunds` trong lúc gọi VNPay (tối đa 13 giây) | Cùng mẫu với bộ phát outbox giữ khóa trong lúc gửi Kafka (D132); đổi lại không cần cột "đang xử lý" mới và chống gọi hoàn hai lần bằng khóa dòng. |
| Sao mẫu bộ phát outbox (5 lớp) thay vì mô-đun dùng chung | Tránh sửa mã order-service đã có 19 test và đột biến (SC-009); tách khi `flashsale-service` (015) thành người dùng thứ ba (D154). |
| Không giới hạn tốc độ cho đường IPN | Từ chối nhầm IPN làm mất đơn đã trả (D158); rủi ro làm đầy `vnpay_ipn_logs` được ghi vào hạn chế đã biết. |
