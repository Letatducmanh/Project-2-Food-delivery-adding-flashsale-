# Feature Specification: flashsale-service, giữ suất Flash Sale nguyên tử và phát sự kiện outbox lên Kafka

**Feature Branch**: `014-fs-giu-suat`

**Created**: 2026-12-23

**Status**: Draft (đã làm rõ ở `/speckit-clarify` 2026-12-23: sinh viên chốt sẵn sáu câu (a)–(f) và sửa hai chỗ; không còn câu hỏi mở; sinh viên đã duyệt A11–A13 và plan; FR-109 thêm một ngoại lệ khi duyệt plan)

**Input**: User description: "Tính năng 014: flashsale-service, giữ suất Flash Sale nguyên tử (UC16, phần flashsale-service) và phát sự kiện outbox lên Kafka. P1: khách giữ suất (UC16 bước 3 đến 6). P2: bảo vệ đường mua khi tải tăng đột biến (giới hạn tốc độ ở Gateway, Bulkhead, Redis lỗi thì không giữ suất, test đồng thời). P3: bộ phát outbox của flashsale-service lên topic `flashsale-events`, theo cách của order-service ở 010."

Nguồn: `docs/cat-giam-pham-vi.md` mục 5, 6 và 6A (spec 014, 015); `docs/dac-ta-use-case-chi-tiet-p5.md` (UC16, UC39, UC40); `docs/thiet-ke-csdl.md` mục 5 (khóa Redis, Lua giữ suất); `docs/quyet-dinh-con-treo.md` (hướng B, QĐ7, 3B, 3C); `database/flashsale-service/V1__init_schema.sql`; `database/order-service/V1__init_schema.sql` (bảng `orders`); `specs/013-fs-phien/` (`spec.md`, `research.md`, `tinh-nang-013-ket-qua.md` mục 9 và 10, `contracts/redis-keys.md` mục 4, `contracts/flashsale-events.md`, `contracts/gateway-delta.md`, `contracts/common.md`); `specs/008-order-service/contracts/order-api.md` (kiểm thông tin giao hàng); `specs/010-kafka-thanh-toan-nen/` (bộ phát outbox) và mã `order-service/.../outbox/`; `api-gateway/src/main/resources/application.yml`; `docker-compose.yml`; `docs/phien-ban-cong-nghe.md`; `.specify/memory/constitution.md`.

Đây là tính năng **backend** (flashsale-service, api-gateway, Docker Compose), **không đổi frontend**. Đây là **trọng tâm của đồ án**: không rút ngắn phần kiểm thử (`docs/cat-giam-pham-vi.md` mục 6A nguyên tắc 5). Implement theo Phase P1 → P2 → P3, mỗi Phase commit riêng. Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6.

## Clarifications

### Session 2026-12-23 (`/speckit-clarify`)

Sinh viên chốt sẵn câu trả lời, không hỏi lại.

- Q: Ghi cơ sở dữ liệu báo lỗi nhưng không biết giao dịch đã commit hay chưa (a): có hoàn tác Redis không? → A: Đọc lại lượt giữ theo mã giữ chỗ. Có thì trả thành công. Đọc được và chắc chắn không có thì hoàn tác Redis. Không đọc được thì **không** hoàn tác, trả lỗi tạm thời và ghi cảnh báo đủ để đối soát (FR-109, FR-117, kịch bản US1-11, US1-12).
- Q: Service chết giữa lúc Lua trừ suất và lúc ghi cơ sở dữ liệu, hoặc mất phản hồi của Lua (b): xử lý ở 014 không? → A: Không. 014 không làm cơ chế dọn; ghi vào hạn chế đã biết, đối soát của 015 phát hiện (FR-203, A10, Edge Cases).
- Q: "Phiên đang mở" chỉ xét theo giờ trong `fs:session` hay còn đòi cơ sở dữ liệu (c)? → A: Lua hoặc bước trước Lua xét khung giờ theo `fs:session`; **giao dịch cơ sở dữ liệu còn đòi phiên đang `ACTIVE`**; không `ACTIVE` thì hoàn tác Redis và trả mã "phiên chưa mở" hoặc "phiên đã kết thúc" (FR-104, FR-107, kịch bản US1-17, A11).
- Q: Khách đã có lượt giữ mà mua lại (bấm đúp, mất phản hồi) nhận gì (d)? → A: `409` "đã mua" kèm mã giữ chỗ và giờ hết hạn của lượt đang có **của chính khách đó**. Không thêm khóa chống trùng `Idempotency-Key` (FR-115, kịch bản US1-2, A12).
- Q: Ngưỡng giới hạn tốc độ, Bulkhead và mã trả khi Bulkhead đầy (e)? → A: Đường mua **2 yêu cầu/giây, dồn tối đa 5, mỗi người dùng**. Bulkhead **20 yêu cầu đồng thời, không chờ**, đầy thì `503`. Tất cả lấy từ cấu hình (FR-201, FR-202).
- Q: Các dòng `FlashSaleSessionStarted` `PENDING` tích lại từ 013 (f)? → A: Phát hết như mọi dòng `PENDING` khác; không thêm trạng thái hay mã xử lý riêng (FR-307, kịch bản US3-8).
- Q: Hoàn tác Redis làm thế nào cho an toàn? → A: Một script Lua nguyên tử: chỉ cộng lại suất khi khách **còn** trong `fs:buyers` (nên chạy hai lần không cộng hai lần), và **không bao giờ tạo lại** `fs:stock` đã mất; có test và đột biến cho cả hai điều kiện (FR-109, SC-004, SC-005, kịch bản US1-18).
- Q: SC-007 đo "thời gian phản hồi không đổi" khi Kafka ngừng có hợp lý không? → A: Bỏ. Thay bằng: khi Kafka ngừng, đường mua vẫn thành công và không chờ Kafka (SC-007).
- Q: Món của phiên chưa được nạp (còn xa giờ mở) trả mã gì? → A: "Không có món", không phải "phiên chưa mở" (Edge Cases, kịch bản US1-6, US1-8).
- Q: Test đồng thời có bị Bulkhead 20 cản không? → A: Plan đặt Bulkhead đủ lớn trong các test đồng thời, trừ test của chính Bulkhead (điều kiện cho plan số 5).

- Q: *(duyệt plan)* Lỗi không mở được giao dịch (pool kết nối cạn, chưa gửi câu SQL nào) có phải đọc lại không? → A: Không. Coi là chắc chắn không ghi, hoàn tác Redis ngay (FR-109).
- Q: *(duyệt analyze)* Sự kiện `FlashSaleReserved` có mang ảnh món không? → A: Có, `dishImageUrl`, có thể `null` (FR-130).
- Q: *(duyệt analyze)* Có so giá trong Redis với cơ sở dữ liệu và cảnh báo khi lệch không? → A: Không. Đơn giá lấy từ cơ sở dữ liệu (Edge Cases).

Tất cả đã ghi vào spec; không còn câu hỏi mở. Ba chỗ diễn giải thêm (A11–A13) đã được sinh viên duyệt.

## User Scenarios & Testing *(mandatory)*

Tác nhân: **khách (CUSTOMER)** giữ suất món Flash Sale trong phiên đang diễn ra; **hệ thống** (bộ phát outbox của flashsale-service) đưa sự kiện lên Kafka; **người vận hành** xem sự kiện trên Kafka UI và theo dõi nhật ký. Tính năng này **chưa tạo đơn**: order-service nhận `FlashSaleReserved`, tạo đơn Flash Sale, hoàn kho và đối soát thuộc spec 015.

### User Story 1 - Khách giữ suất món Flash Sale (Priority: P1)

Trong phiên đang diễn ra, khách đã đăng nhập chọn một món, chọn số lượng (từ 1 đến hạn mức mỗi khách của món), nhập thông tin nhận hàng (tên người nhận, số điện thoại, số nhà và đường, phường/xã, tỉnh/thành, chỉ dẫn giao nếu có) rồi bấm mua. Hệ thống trừ suất **nguyên tử** trên Redis, ghi lượt giữ cùng sự kiện `FlashSaleReserved` vào cơ sở dữ liệu trong một giao dịch, và trả ngay "đã giữ suất" kèm mã giữ chỗ và giờ hết hạn, **không chờ tạo đơn**. Yêu cầu bị từ chối thì kho không đổi và khách nhận lý do phân biệt được: hết suất, đã mua, vượt hạn mức, món đã ngừng bán, phiên chưa mở hoặc đã kết thúc.

**Why this priority**: đây là lõi của Flash Sale và của đề tài (chống bán vượt, mỗi khách một lượt). Không có lượt giữ thì không có gì để phát (P3) hay để 015 tạo đơn. Nếu hết token sau Phase này vẫn có đường mua đúng nghiệp vụ, kiểm chứng được bằng dữ liệu trong Redis và cơ sở dữ liệu.

**Independent Test**: với Redis và PostgreSQL thật, đồng hồ giả, dữ liệu một phiên đã nạp (theo `specs/013-fs-phien/contracts/redis-keys.md`) có món A (3 suất, hạn mức 2) và món B: khách 1 giữ 2 suất A thành công (nhận mã giữ chỗ, hạn = bây giờ + H; Redis còn 1 suất, có khách 1 trong tập người mua; cơ sở dữ liệu có lượt giữ `RESERVED` với đơn giá = giá sale, `sold_quantity` tăng 2, có đúng một dòng outbox `FlashSaleReserved` `PENDING`); khách 1 mua A lần nữa bị từ chối `409` "đã mua" kèm đúng mã giữ chỗ và giờ hết hạn của lượt đang có; khách 2 mua 3 suất bị từ chối "vượt hạn mức"; khách 2 mua 2 suất bị từ chối "hết suất"; khách 2 mua 1 suất thành công; tiến đồng hồ qua giờ kết thúc thì mọi yêu cầu bị từ chối "phiên đã kết thúc"; giả lập lỗi khi ghi cơ sở dữ liệu thì Redis trở về đúng như trước yêu cầu; để phiên trong cơ sở dữ liệu ở trạng thái khác `ACTIVE` (trong khi `fs:session` còn khung giờ hợp lệ) thì yêu cầu bị từ chối và Redis trở về như trước. Sau mỗi lần từ chối, Redis và cơ sở dữ liệu không đổi.

**Acceptance Scenarios**:

1. **Given** khách (vai trò `CUSTOMER`) đã đăng nhập, phiên của món đang trong khung giờ, món `APPROVED` trong Redis, còn đủ suất và khách chưa có lượt giữ cho món, **When** khách gửi yêu cầu mua hợp lệ (món, số lượng từ 1 đến hạn mức, thông tin nhận hàng hợp lệ), **Then** hệ thống trừ đúng số lượng suất, thêm khách vào tập người mua của món, ghi lượt giữ `RESERVED` (mã giữ chỗ UUID, đơn giá = giá sale, số lượng, hạn = thời điểm giữ + H), tăng số suất đã giữ của món đúng số lượng, ghi một dòng outbox `FlashSaleReserved`, và trả ngay kết quả "đã giữ suất" kèm mã giữ chỗ, số lượng, đơn giá và giờ hết hạn.
2. **Given** khách đã có lượt giữ cho món (trong tập người mua), **When** khách gửi yêu cầu mua món đó lần nữa (bất kể số lượng; kể cả bấm đúp hay thử lại vì mất phản hồi), **Then** bị từ chối `409` với mã "đã mua", kèm mã giữ chỗ và giờ hết hạn của lượt giữ đang có **của chính khách đó** (FR-115); kho Redis và cơ sở dữ liệu không đổi; không cần khóa chống trùng nào gửi kèm.
3. **Given** số lượng yêu cầu lớn hơn hạn mức mỗi khách của món, **When** khách mua, **Then** bị từ chối với mã "vượt hạn mức", kho không đổi.
4. **Given** số suất còn lại nhỏ hơn số lượng yêu cầu (kể cả còn 0), **When** khách mua, **Then** bị từ chối với mã "hết suất", kho không đổi; số suất còn lại **không bao giờ âm**.
5. **Given** món trong Redis có trạng thái khác `APPROVED` (ví dụ `REMOVED` do UC35.3 sau này), **When** khách mua, **Then** bị từ chối với mã "món đã ngừng bán", kho không đổi.
6. **Given** món **đã được nạp** vào Redis (trong cửa sổ nạp) và bây giờ trước giờ bắt đầu của phiên chứa món, **When** khách mua, **Then** bị từ chối với mã "phiên chưa mở", kho không đổi; **Given** bây giờ ở hoặc sau giờ kết thúc (khóa còn trong Redis), **Then** bị từ chối với mã "phiên đã kết thúc". Món của phiên **chưa được nạp** (còn xa giờ mở) thì không thuộc kịch bản này mà thuộc kịch bản 8 ("không có món").
7. **Given** nhiều điều kiện cùng không đạt, **When** khách mua, **Then** mã trả về theo đúng thứ tự kiểm cố định (FR-110), để kết quả tất định và kiểm được.
8. **Given** món không có trong Redis (không tồn tại, chưa duyệt, bị bỏ qua lúc nạp, **phiên chưa được nạp vì còn xa giờ mở**, hoặc khóa bị mất), hoặc có khóa món mà thiếu khóa suất hay khóa phiên, **When** khách mua, **Then** bị từ chối với mã "không có món" (không phải "phiên chưa mở"), **không tạo lại khóa nào**, kho không đổi; trường hợp khóa bị mất khi phiên đang chạy được ghi cảnh báo vận hành trong nhật ký.
9. **Given** trường nhận hàng sai (tên rỗng hoặc quá 100 ký tự; số điện thoại sau khi bỏ khoảng trắng và dấu chấm không có dạng `0` + 9 chữ số; số nhà và đường rỗng hoặc quá 255; phường/xã hoặc tỉnh/thành rỗng hoặc quá 100; chỉ dẫn quá 255), hoặc số lượng không phải số nguyên từ 1 đến 99, hoặc thiếu món, **When** khách mua, **Then** bị từ chối với lỗi chỉ rõ từng trường, **không chạm Redis**, kho không đổi; phản hồi lỗi không lặp lại số điện thoại hay địa chỉ đã gửi.
10. **Given** người gọi chưa đăng nhập, **When** gọi đường mua, **Then** bị từ chối `401`; **Given** người gọi là `MERCHANT` hoặc `ADMIN` (không có `CUSTOMER`), **Then** bị từ chối `403`; kể cả khi gọi thẳng service không qua Gateway, mã khách luôn lấy từ `X-User-Id`, không từ thân yêu cầu.
11. **Given** Redis đã trừ suất thành công nhưng giao dịch cơ sở dữ liệu báo lỗi (lỗi kết nối, vi phạm ràng buộc, lỗi ghi outbox), **When** service đọc lại lượt giữ theo mã giữ chỗ, **Then** theo kết quả đọc lại (FR-109):
    - **có lượt giữ** (giao dịch thật ra đã commit): trả thành công như kịch bản 1, **không** hoàn tác Redis;
    - **chắc chắn không có** (đọc được và không thấy): hoàn tác Redis (cộng lại đúng số suất, bỏ khách khỏi tập người mua), không có lượt giữ, không tăng số suất đã giữ, không có dòng outbox, khách nhận lỗi cho biết có thể thử lại;
    - **không đọc được** (cơ sở dữ liệu vẫn không phản hồi): **không** hoàn tác Redis, khách nhận lỗi tạm thời, nhật ký có cảnh báo đủ để đối soát (mã món, mã khách dạng số, số lượng, mã giữ chỗ; không dữ liệu cá nhân).
12. **Given** cơ sở dữ liệu từ chối vì khách đã có lượt giữ chưa hoàn kho cho món (chỉ mục `uq_flash_sale_reservations_one_per_customer`) dù Redis cho qua, **When** yêu cầu được xử lý, **Then** hoàn tác Redis (theo kịch bản 11, nhánh "chắc chắn không có lượt giữ của yêu cầu này") và trả `409` "đã mua" như kịch bản 2; **Given** cơ sở dữ liệu từ chối vì số suất đã giữ sẽ vượt tổng số suất (`ck_flash_sale_items_no_oversell`), **Then** hoàn tác Redis và trả mã "hết suất".
13. **Given** khách đã giữ suất món A, **When** khách mua món B khác trong cùng phiên, **Then** được xử lý độc lập như mọi yêu cầu (quy tắc một lượt giữ áp theo từng món).
14. **Given** một lượt giữ thành công, **When** kiểm dòng outbox, **Then** dòng có loại `FlashSaleReserved`, topic `flashsale-events`, mã tổng hợp là mã giữ chỗ, nội dung đúng hợp đồng (FR-130) gồm cả thông tin nhận hàng, và được ghi trong **cùng giao dịch** với lượt giữ (cùng có hoặc cùng không).
15. **Given** H đổi trong cấu hình, **When** có lượt giữ mới, **Then** hạn của lượt giữ mới theo H mới; lượt giữ cũ giữ nguyên hạn đã lưu.
16. **Given** khách mua thành công hoặc bị từ chối, **When** kiểm nhật ký của service, **Then** không có số điện thoại, tên người nhận, địa chỉ, chỉ dẫn giao hay nội dung sự kiện trong nhật ký.
17. **Given** `fs:session` của món còn trong khung giờ (Lua cho qua và đã trừ suất) nhưng phiên trong cơ sở dữ liệu không `ACTIVE` (ví dụ `SCHEDULED` vì bộ lập lịch chưa kịp mở, hoặc `ENDED`, hoặc `CANCELLED` còn khóa mồ côi), **When** giao dịch cơ sở dữ liệu kiểm trạng thái phiên, **Then** giao dịch không ghi lượt giữ, không tăng số suất đã giữ, không ghi outbox; Redis được hoàn tác (như kịch bản 11, nhánh "chắc chắn không có"); khách nhận "phiên chưa mở" (phiên `SCHEDULED`) hoặc "phiên đã kết thúc" (phiên `ENDED` hoặc `CANCELLED`).
18. **Given** script hoàn tác Redis, **When** chạy với khách **không còn** trong `fs:buyers` (hoàn tác chạy lần hai, hoặc khách đã được xóa bởi đường khác), **Then** không cộng lại suất (kho không đổi); **When** chạy mà `fs:stock` của món **đã mất** (khóa bị xóa hay hết hạn), **Then** không tạo lại `fs:stock`, không ghi gì ngoài việc bỏ khách khỏi tập (nếu có); **When** khách còn trong `fs:buyers` và `fs:stock` còn, **Then** cộng lại đúng số lượng và bỏ khách khỏi tập, đúng một lần cho dù script được gọi lặp.

---

### User Story 2 - Bảo vệ đường mua khi tải tăng đột biến (Priority: P2)

Lúc phiên mở, rất nhiều khách bấm mua cùng lúc và có người bấm liên tục. Gateway giới hạn tốc độ theo từng người dùng riêng cho đường mua, chặt hơn mức chung, trả `429` mà không chuyển yêu cầu tới service. flashsale-service giới hạn số yêu cầu mua được xử lý đồng thời (Bulkhead) để quá tải không lan sang các đường khác. Redis lỗi thì không giữ suất nào. Các bất biến (không bán vượt, mỗi khách một lượt giữ mỗi món, kho không âm, Redis khớp cơ sở dữ liệu) được chứng minh bằng test đồng thời ở tầng service, kể cả khi hai bản service cùng chạy.

**Why this priority**: không có lớp bảo vệ này thì P1 đúng ở tải thấp nhưng không chứng minh được ở tải cao, là điều đề tài phải trình bày (Rate Limiting, Bulkhead) và là tiền đề cho load test k6 sau này. Phụ thuộc P1.

**Independent Test**: (1) Gateway với Redis thật và máy chủ giả: một khách gửi dồn vượt ngưỡng của đường mua thì các yêu cầu vượt nhận `429` và máy chủ giả không nhận; khách khác cùng lúc vẫn qua; các đường khác của flashsale-service vẫn theo mức chung. (2) Service với Redis và PostgreSQL thật: nhiều luồng tranh một suất → đúng một thành công; nhiều luồng (khách khác nhau) tranh nhiều suất → đúng bằng số suất thành công; một khách gửi song song nhiều yêu cầu → đúng một lượt giữ; hai bản service dùng chung Redis và cơ sở dữ liệu → cùng các bất biến; giữ chậm các yêu cầu để lấp đầy Bulkhead → yêu cầu vượt bị từ chối ngay, kho không đổi; dừng Redis → mọi yêu cầu mua bị từ chối, không có lượt giữ nào.

**Acceptance Scenarios**:

1. **Given** một khách gửi số yêu cầu mua vượt ngưỡng của đường mua (mặc định 2 yêu cầu/giây, dồn tối đa 5, tính riêng cho từng người dùng, lấy từ cấu hình), **When** các yêu cầu tới Gateway, **Then** các yêu cầu vượt nhận `429` với phong bì lỗi chung của Gateway và **không tới** flashsale-service; yêu cầu trong ngưỡng vẫn qua.
2. **Given** khách A đang bị giới hạn ở đường mua, **When** khách B gửi yêu cầu mua, **Then** khách B không bị ảnh hưởng (giới hạn đếm theo mã người dùng).
3. **Given** ngưỡng của đường mua chặt hơn ngưỡng chung, **When** khách gọi các đường khác của flashsale-service (xem phiên công khai) hay của service khác, **Then** vẫn theo ngưỡng chung như trước 014 (không hồi quy).
4. **Given** số yêu cầu mua đang xử lý đồng thời trong một bản service đã đạt giới hạn Bulkhead (mặc định 20, lấy từ cấu hình), **When** có thêm yêu cầu mua, **Then** yêu cầu đó **không chờ** và bị từ chối ngay với `503` (mã lỗi riêng cho biết hệ thống đang bận, có thể thử lại; tên mã do plan chốt); không chạm Redis, kho không đổi; các đường không phải đường mua của service vẫn phục vụ bình thường; khi có chỗ trống thì yêu cầu kế tiếp được xử lý.
5. **Given** Redis không kết nối được hoặc hết thời gian chờ, **When** khách mua, **Then** không có lượt giữ nào được tạo, không ghi cơ sở dữ liệu, khách nhận lỗi dịch vụ tạm thời; khi Redis hồi phục, mua được như bình thường mà không cần khởi động lại service. (Trường hợp Lua đã chạy nhưng service mất phản hồi: xem Edge Cases và A10.)
6. **Given** một món còn đúng 1 suất (hạn mức 1) và N luồng của N khách khác nhau gửi yêu cầu đồng thời, **When** tất cả xử lý xong, **Then** đúng 1 thành công, N − 1 nhận "hết suất"; Redis còn 0; cơ sở dữ liệu có đúng 1 lượt giữ và số suất đã giữ = 1.
7. **Given** một món có S suất và N > S khách khác nhau mua đồng thời (gồm cả yêu cầu nhiều suất trong hạn mức), **When** tất cả xử lý xong, **Then** tổng số suất của các lượt giữ thành công ≤ S và mọi yêu cầu thất bại đều do "hết suất"; với yêu cầu 1 suất thì đúng S thành công; Redis còn lại + tổng số suất các lượt giữ = S; số suất đã giữ trong cơ sở dữ liệu = tổng số suất các lượt giữ; không có khách nào có hai lượt giữ.
8. **Given** một khách gửi K yêu cầu mua cùng món song song, **When** tất cả xử lý xong, **Then** đúng 1 lượt giữ, K − 1 yêu cầu nhận `409` "đã mua" (yêu cầu đến sau khi lượt giữ đã nằm trong cơ sở dữ liệu thì kèm mã giữ chỗ và giờ hết hạn, theo FR-115); kho chỉ bị trừ một lần.
9. **Given** hai bản flashsale-service dùng chung Redis và cơ sở dữ liệu, **When** chạy lại kịch bản 6, 7, 8 với yêu cầu chia cho cả hai bản, **Then** cùng các bất biến đó.
10. **Given** giao dịch cơ sở dữ liệu lỗi ngẫu nhiên cho một phần yêu cầu trong lúc tranh đồng thời (đọc lại sau lỗi xác định được chắc chắn không có lượt giữ), **When** tất cả xử lý xong, **Then** các bất biến của kịch bản 7 vẫn đúng (suất của yêu cầu lỗi được hoàn về và có thể bán cho người khác).
11. **Given** các test đồng thời của kịch bản 6–10, **When** chạy, **Then** Bulkhead được đặt đủ lớn để không từ chối yêu cầu nào (chỉ test riêng của Bulkhead, kịch bản 4, dùng giới hạn thật hoặc nhỏ).

---

### User Story 3 - Bộ phát outbox của flashsale-service (Priority: P3)

Mỗi sự kiện flashsale-service đã ghi vào outbox (`FlashSaleReserved` của 014, `FlashSaleSessionStarted` của 013) được phát lên topic `flashsale-events` với khóa là mã tổng hợp, chỉ đánh dấu đã gửi sau khi Kafka xác nhận, không mất khi Kafka tạm ngừng, và không làm chậm hay hỏng đường mua. Cách làm theo đúng bộ phát của order-service ở 010.

**Why this priority**: sự kiện là cầu nối sang 015 (tạo đơn, Queue-Based Load Leveling). Phụ thuộc P1 (có sự kiện để phát). Đứng sau P2 vì 015 chưa có bên nhận, và các dòng chờ không mất trong lúc chưa phát.

**Independent Test**: với Kafka thật: giữ một suất thì topic `flashsale-events` có thông điệp `FlashSaleReserved` khóa là mã giữ chỗ, nội dung tương đương `payload` của dòng; dòng chuyển `SENT` có thời điểm gửi. Có sẵn dòng `FlashSaleSessionStarted` `PENDING` (từ 013) thì cũng được phát. Dừng Kafka rồi giữ thêm suất: mua vẫn thành công (không chờ Kafka), dòng còn `PENDING`, không chuyển `FAILED`; bật lại Kafka: thông điệp xuất hiện, dòng `SENT`. Giả lập lỗi của chính thông điệp: số lần thử tăng, tới ngưỡng thì `FAILED`. Hai bản bộ phát cùng chạy: mỗi dòng được một bản nhận phát trong một lượt.

**Acceptance Scenarios**:

1. **Given** outbox có dòng `PENDING`, Kafka đang chạy, **When** bộ phát chạy, **Then** topic ghi ở cột `topic` (`flashsale-events`) có thông điệp với khóa = `aggregate_id` và giá trị là JSON tương đương `payload` (có `eventId` = mã dòng; thứ tự khóa và khoảng trắng có thể khác); dòng chuyển `SENT` kèm thời điểm gửi **chỉ sau khi** Kafka xác nhận.
2. **Given** Kafka không chạy, **When** khách giữ suất, **Then** giữ suất vẫn thành công và **không chờ Kafka** (không bước nào của đường mua đợi xác nhận hay kết nối Kafka); dòng outbox còn `PENDING`, không chuyển `FAILED` vì mất kết nối; khi Kafka trở lại, dòng được phát mà không cần thao tác tay.
3. **Given** gửi lỗi do chính thông điệp, **When** bộ phát chạy nhiều lượt, **Then** mỗi lần lỗi tăng số lần thử một đơn vị và ghi lỗi gần nhất (tối đa 500 ký tự); tới số lần tối đa (từ cấu hình) thì dòng `FAILED` và không được thử tự động nữa; dòng khác vẫn được phát.
4. **Given** Kafka đã nhận thông điệp nhưng đánh dấu `SENT` lỗi, **When** lượt sau chạy, **Then** thông điệp được gửi lại (giao ít nhất một lần; bên nhận chống trùng theo `eventId`).
5. **Given** cùng `aggregate_id` có dòng tạo trước chưa `SENT`, **When** bộ phát chạy, **Then** dòng sau không được phát trước dòng trước (giữ thứ tự theo mã tổng hợp như 010).
6. **Given** hai bản flashsale-service cùng chạy bộ phát, **When** tới lượt quét, **Then** mỗi dòng được nhiều nhất một bản nhận phát trong một lượt; bản này không chờ dòng đang do bản kia xử lý.
7. **Given** người vận hành mở Kafka UI, **When** xem topic `flashsale-events`, **Then** thấy thông điệp, khóa và nội dung.
8. **Given** các dòng `FlashSaleSessionStarted` `PENDING` tích lại từ 013, **When** bộ phát chạy lần đầu, **Then** chúng được phát lên `flashsale-events` như mọi dòng `PENDING` khác (khóa là mã phiên, `SENT` sau khi Kafka xác nhận); không có trạng thái, mã xử lý hay bước đánh dấu bỏ riêng cho chúng.
9. **Given** bộ phát chạy, **When** kiểm nhật ký, **Then** có số dòng đã phát, số dòng lỗi, dòng chuyển `FAILED` (mã dòng, loại sự kiện, mã tổng hợp, lỗi), và **không** có nội dung sự kiện (không số điện thoại, không địa chỉ).

---

### Edge Cases

- **Yêu cầu đúng ranh giới thời gian:** bây giờ = giờ bắt đầu thì được mua; bây giờ = giờ kết thúc thì "phiên đã kết thúc" (nửa khoảng `[startAt, endAt)`, theo đồng hồ của service, thay được trong test).
- **Món của phiên chưa được nạp** (còn xa giờ mở, ngoài cửa sổ nạp của 013): không có khóa Redis nào của món, nên trả "không có món", **không** phải "phiên chưa mở". "Phiên chưa mở" chỉ trả khi món đã được nạp mà giờ hiện tại còn trước `startAt`.
- **Phiên `SCHEDULED` đã có khóa Redis và đã qua giờ bắt đầu nhưng bộ lập lịch chưa chuyển `ACTIVE`** (mở muộn của 013), **hoặc phiên đã hủy còn khóa mồ côi tối đa một nhịp quét** (D197): `fs:session` cho qua theo giờ, Lua trừ suất, nhưng giao dịch cơ sở dữ liệu đòi phiên `ACTIVE` nên từ chối: hoàn tác Redis và trả "phiên chưa mở" (`SCHEDULED`) hoặc "phiên đã kết thúc" (`ENDED`, `CANCELLED`). Không bao giờ có lượt giữ trong phiên không `ACTIVE`.
- **Lua đã chạy trên Redis nhưng service không nhận được phản hồi** (hết thời gian chờ đọc): suất có thể đã bị trừ mà không có lượt giữ. 014 **không** có cơ chế dọn (A10); trả lỗi tạm thời và ghi cảnh báo đủ để đối soát của 015 phát hiện (mã món, mã khách dạng số, số lượng; không có dữ liệu cá nhân).
- **Service chết giữa lúc Lua trừ suất và lúc ghi cơ sở dữ liệu:** suất bị trừ và khách nằm trong tập người mua mà không có lượt giữ. 014 không có cơ chế dọn; ghi vào hạn chế đã biết; đối soát của 015 phát hiện (A10). Khách ở trạng thái này nhận `409` "đã mua" **không kèm** mã giữ chỗ khi mua lại (FR-115) cho tới khi lệch được sửa.
- **Hoàn tác Redis cũng lỗi** (Redis vừa chết sau khi Lua chạy): không có lượt giữ; ghi nhật ký mức lỗi đủ để đối soát (như trên); khách nhận lỗi thử lại. Khách có thể bị chặn "đã mua" ở lần thử sau cho tới khi lệch được sửa.
- **Cơ sở dữ liệu báo lỗi nhưng giao dịch thật ra đã commit** (mất kết nối đúng lúc commit): đọc lại theo mã giữ chỗ thấy lượt giữ thì trả thành công, không hoàn tác Redis; hoàn tác trong tình huống này sẽ làm bán vượt. **Đọc lại cũng không được**: không hoàn tác (chấp nhận mất suất tạm thời hơn là rủi ro bán vượt), trả lỗi tạm thời, ghi cảnh báo.
- **Khách thử lại sau khi lần đầu đã giữ thành công nhưng mất phản hồi** (hoặc bấm đúp): nhận `409` "đã mua" kèm mã giữ chỗ và giờ hết hạn của lượt đang có của chính khách, đủ để giao diện tiếp tục; không có khóa chống trùng riêng. Yêu cầu thứ hai đến **trước khi** lượt giữ của yêu cầu thứ nhất nằm trong cơ sở dữ liệu thì nhận `409` không kèm mã giữ chỗ, và thử lại sau sẽ nhận đủ.
- **Số lượng nằm giữa hạn mức của món và 99:** hợp lệ về dạng nhưng bị Lua từ chối "vượt hạn mức" (A3).
- **Món có hạn mức 1 và yêu cầu không gửi số lượng:** theo A4.
- **Khóa `fs:buyers` chưa tồn tại** (chưa ai mua): Lua coi như tập rỗng; lần thêm đầu tiên tạo khóa với cùng hạn tuyệt đối như các khóa `fs:` của phiên, không phải khóa không hạn.
- **Khóa `fs:stock` = `"0"`:** món đã nạp và hết suất, trả "hết suất" (không phải "không có món").
- **Giá trong Redis lệch cơ sở dữ liệu:** đơn giá của lượt giữ và của sự kiện luôn lấy từ cơ sở dữ liệu (`flash_sale_items.sale_price`), không so với giá trong Redis.
- **Lượt giữ của 014 không bao giờ được hoàn kho trong phạm vi 014:** từ khi 014 xong tới khi 015 xong, lượt giữ `RESERVED` quá hạn vẫn chiếm suất (job dự phòng và hoàn kho thuộc 015). Ghi vào hạn chế đã biết; dữ liệu thử của smoke phải dùng phiên riêng.
- **Thông tin nhận hàng có khoảng trắng thừa, chữ có dấu, ký tự đặc biệt:** được chuẩn hóa như 008 (bỏ khoảng trắng hai đầu; chỉ dẫn rỗng thành không có), lưu nguyên chữ có dấu trong sự kiện.
- **Gateway: biến dạng đường** (`//`, `/./`, `/../`) tới đường mua không được vượt luật vai trò hay giới hạn tốc độ (cùng cách kiểm F11 của 013).

## Requirements *(mandatory)*

### Functional Requirements

**Giữ suất (P1)**

- **FR-101**: flashsale-service MUST có một đường mua cho khách, **không** nằm dưới `/sessions`, `/admin`, `/merchant` và không trùng mẫu công khai nào của Gateway (`specs/013-fs-phien/contracts/redis-keys.md` mục 4.4). Đường dẫn, phương thức, hình dạng yêu cầu và phản hồi, mã HTTP do plan chốt (điều kiện cho plan số 1).
- **FR-102**: Đường mua MUST chỉ cho người có vai trò `CUSTOMER`; mã khách MUST lấy từ `X-User-Id` (số nguyên dương). Thiếu hoặc sai `X-User-Id` → `401 UNAUTHENTICATED`; sai vai trò → `403 FORBIDDEN` (401 trước 403), kiểm ở Gateway **và** ở service (luật cụ thể: điều kiện cho plan số 1).
- **FR-103**: Yêu cầu MUST gồm món (mã suất bán của phiên), số lượng, và thông tin nhận hàng; kiểm theo đúng quy tắc của 008 (`specs/008-order-service/contracts/order-api.md`): tên người nhận bắt buộc, bỏ khoảng trắng hai đầu, 1–100; số điện thoại bắt buộc, bỏ khoảng trắng và `.` rồi phải là `0` + 9 chữ số; số nhà và đường bắt buộc 1–255; phường/xã, tỉnh/thành bắt buộc 1–100; chỉ dẫn giao tùy chọn ≤ 255, rỗng thành không có. Số lượng MUST là số nguyên 1–99. Sai thì `400 VALIDATION_ERROR` với lỗi theo từng trường, **trước** mọi thao tác Redis.
- **FR-104**: Khung giờ MUST được xét **trong script Lua hoặc ở bước ngay trước script** (nơi đặt: điều kiện cho plan số 7) theo `fs:session`: service xác định phiên của món từ `fs:item.sessionId` rồi kiểm bây giờ trong `[startAt, endAt)`. **Không tin `fs:item` đứng một mình**: thiếu `fs:session` của phiên thì từ chối. Trước giờ (món đã nạp) → "phiên chưa mở"; từ giờ kết thúc → "phiên đã kết thúc". Việc kiểm theo giờ của Redis **không đủ**: giao dịch cơ sở dữ liệu còn đòi phiên `ACTIVE` (FR-107).
- **FR-105**: Việc kiểm và trừ suất MUST là **một** lần chạy script Lua nguyên tử trên Redis, gồm theo thứ tự: món có khóa `fs:item` và `fs:stock`; `status` của món là `APPROVED`; số lượng ≤ `maxPerCustomer`; khách chưa có trong `fs:buyers`; `fs:stock` ≥ số lượng. Đạt hết thì `DECRBY fs:stock` đúng số lượng và `SADD fs:buyers` mã khách, rồi đặt cho `fs:buyers` **cùng hạn tuyệt đối** (`PEXPIREAT`) như các khóa `fs:` khác của phiên (`end_at` + `app.flashsale.lifecycle.key-ttl-after-end`). Không đạt thì không ghi gì vào Redis và trả lý do.
- **FR-106**: `fs:stock` MUST NOT bao giờ âm; script MUST NOT tạo lại `fs:item`, `fs:stock` hay `fs:session` khi chúng không tồn tại (khóa mất giữa phiên là sự cố vận hành, từ chối mua và ghi cảnh báo).
- **FR-107**: Khi Lua đạt, service MUST trong **một giao dịch** cơ sở dữ liệu: ghi `flash_sale_reservations` (mã UUID sinh ở ứng dụng, món, khách, đơn giá = giá sale, số lượng, `RESERVED`, `expires_at` = thời điểm giữ + H, thời điểm giữ theo đồng hồ của service); tăng `flash_sale_items.sold_quantity` đúng số lượng; ghi một dòng `outbox_events` `FlashSaleReserved` (`PENDING`, topic `flashsale-events`, mã tổng hợp = mã giữ chỗ). Giao dịch này MUST đòi phiên của món đang **`ACTIVE`** trong cơ sở dữ liệu (kiểm trong chính giao dịch); không `ACTIVE` thì không ghi gì, hoàn tác Redis (FR-109) và trả "phiên chưa mở" (phiên `SCHEDULED`) hoặc "phiên đã kết thúc" (phiên `ENDED` hoặc `CANCELLED`). Cách đọc trạng thái phiên mà không tranh với bộ lập lịch đóng phiên: điều kiện cho plan số 7.
- **FR-108**: H MUST lấy từ cấu hình (mặc định **5 phút**, phải dương, sai thì service không khởi động) và lưu thành `expires_at` trên lượt giữ lúc tạo; đổi cấu hình không đổi lượt giữ đã có.
- **FR-109**: Giao dịch ở FR-107 báo lỗi (kể cả vi phạm ràng buộc, phiên không `ACTIVE`, mất kết nối lúc commit) MUST được xử lý theo thứ tự: **đọc lại lượt giữ theo mã giữ chỗ**. (1) **Có** lượt giữ: trả thành công như thường, **không** hoàn tác Redis. (2) **Đọc được và chắc chắn không có**: **hoàn tác Redis** rồi trả lỗi theo nguyên nhân: vi phạm `uq_flash_sale_reservations_one_per_customer` trả `409` "đã mua" (FR-115); vi phạm `ck_flash_sale_items_no_oversell` trả "hết suất"; phiên không `ACTIVE` trả "phiên chưa mở" hoặc "phiên đã kết thúc"; lỗi khác trả lỗi tạm thời có thể thử lại. (3) **Không đọc được**: **không** hoàn tác, trả lỗi tạm thời và ghi cảnh báo đủ để đối soát (FR-117). Vi phạm ràng buộc được coi là đã biết chắc giao dịch **không** commit nên đi thẳng vào nhánh (2) sau khi đọc lại. **Ngoại lệ:** không mở được giao dịch (chưa gửi câu SQL nào) thì coi là chắc chắn không ghi: hoàn tác Redis ngay, **không** đọc lại, trả lỗi tạm thời có thể thử lại. Cách chạy lại phép đọc và thời gian chờ: plan.
- **FR-110**: Từ chối MUST trả mã lỗi phân biệt được, kiểm theo thứ tự cố định: dạng dữ liệu → món có trong Redis ("không có món", gồm cả phiên chưa được nạp) → phiên chưa mở / đã kết thúc → món đã ngừng bán → vượt hạn mức → đã mua → hết suất. Mỗi lần từ chối ở Lua hay trước Lua MUST NOT đổi Redis hay cơ sở dữ liệu; từ chối sau khi Lua đã trừ suất (FR-109) MUST để Redis về đúng như trước yêu cầu. "Đã mua" là `409` (FR-115). Tên mã và mã HTTP còn lại do plan chốt (điều kiện cho plan số 1).
- **FR-111**: Thành công MUST trả ngay (không chờ phát sự kiện hay tạo đơn) kết quả "đã giữ suất" kèm ít nhất: mã giữ chỗ, mã món, số lượng, đơn giá, giờ hết hạn (ISO-8601 UTC).
- **FR-112**: Đường mua MUST NOT gọi restaurant-service hay identity-service; mọi dữ liệu cần cho lượt giữ và sự kiện lấy từ Redis và `flashsale_db`.
- **FR-113**: Nhật ký MUST NOT chứa số điện thoại, tên người nhận, địa chỉ, chỉ dẫn giao hay nội dung sự kiện; phản hồi lỗi MUST NOT lặp lại giá trị các trường đó. Được ghi: mã món, mã khách dạng số, số lượng, mã giữ chỗ, mã lỗi.
- **FR-114**: Mỗi khách MUST có tối đa một lượt giữ chưa hoàn kho cho mỗi món ở cả Redis (`fs:buyers`) và cơ sở dữ liệu (`uq_flash_sale_reservations_one_per_customer`); tổng số suất đã giữ MUST NOT vượt tổng số suất ở cả Redis (FR-105) và cơ sở dữ liệu (`ck_flash_sale_items_no_oversell`).
- **FR-115**: Khi từ chối vì "đã mua" (Lua thấy khách trong `fs:buyers`, hoặc cơ sở dữ liệu vi phạm chỉ mục một lượt giữ), phản hồi MUST là `409` và, **nếu tìm thấy** lượt giữ chưa hoàn kho của **chính khách đó** cho món đó trong cơ sở dữ liệu, MUST kèm mã giữ chỗ và giờ hết hạn của lượt đó. Không tìm thấy (yêu cầu trước chưa ghi xong, hoặc lệch do sự cố ở FR-117) thì vẫn `409` "đã mua", **không** kèm hai trường này. Việc tra chỉ theo mã khách lấy từ `X-User-Id` (không bao giờ lộ lượt giữ của khách khác) và **không** thêm khóa chống trùng `Idempotency-Key`. Đường tra này không đổi Redis hay cơ sở dữ liệu.
- **FR-116**: Hoàn tác Redis MUST là **một script Lua nguyên tử** riêng: chỉ cộng lại số lượng vào `fs:stock` khi khách **còn** trong `fs:buyers` (bỏ khách khỏi tập và cộng suất là một nhát; chạy hai lần không cộng hai lần), và **không bao giờ tạo lại** `fs:stock` (hoặc `fs:item`, `fs:session`) khi khóa đó đã mất. Phải có test và đột biến thủ công cho **từng** điều kiện (khách không còn trong tập; `fs:stock` đã mất).
- **FR-117**: Khi cần ghi cảnh báo để đối soát (hoàn tác bị bỏ vì không đọc được lượt giữ; Lua có thể đã chạy mà mất phản hồi; hoàn tác lỗi), nhật ký MUST có mã món, mã khách dạng số, số lượng, mã giữ chỗ (nếu đã sinh) và loại sự cố, và MUST NOT có dữ liệu cá nhân (FR-113). 014 MUST NOT làm cơ chế tự dọn cho các lệch này (A10).

**Sự kiện `FlashSaleReserved` (P1 ghi, P3 phát)**

- **FR-130**: Nội dung `FlashSaleReserved` MUST đủ để 015 tạo đơn Flash Sale **mà không phải đổi hợp đồng**: `eventId` (= mã dòng outbox), `eventType`, `occurredAt`, mã giữ chỗ, mã khách, mã món (suất bán), mã phiên, mã món ăn, tên món, ảnh món (`dishImageUrl`, `null` khi món không có ảnh), mã quán, tên quán, mã chủ quán, giá gốc, giá sale, số lượng, giờ hết hạn, và thông tin giao (tên người nhận, số điện thoại đã chuẩn hóa, số nhà và đường, phường/xã, tỉnh/thành, chỉ dẫn). Phí giao lấy ở đâu (trong sự kiện hay 015 tra) do plan chốt (điều kiện cho plan số 2). Hợp đồng ghi vào `contracts/` của 014.
- **FR-131**: Sự kiện được phát **trước khi có bên nhận** (015). Hợp đồng MUST ghi rõ: bên nhận ở 015 MUST bỏ qua (không tạo đơn) lượt giữ đã quá `expiresAt` lúc nhận, và chống trùng theo `eventId` và mã giữ chỗ (điều kiện cho plan số 3).

**Bảo vệ khi tải cao (P2)**

- **FR-201**: Gateway MUST giới hạn tốc độ theo mã người dùng cho đường mua, **riêng và chặt hơn** mức chung của route (hiện 10 yêu cầu/giây, dồn 20): mặc định **2 yêu cầu/giây, dồn tối đa 5, cho mỗi người dùng**, lấy từ cấu hình; vượt thì `429` và yêu cầu không tới flashsale-service. Các đường khác giữ nguyên mức chung. Hành vi của bộ giới hạn khi Redis của Gateway lỗi giữ như hiện có (không đổi ở 014); đường mua vẫn an toàn vì service không giữ suất khi Redis lỗi (FR-203).
- **FR-202**: flashsale-service MUST giới hạn số yêu cầu mua xử lý đồng thời trong mỗi bản (Bulkhead): mặc định **20 yêu cầu đồng thời, không chờ** (thời gian chờ lấy chỗ bằng 0), lấy từ cấu hình; đầy thì từ chối ngay với `503` và mã lỗi riêng "đang bận, thử lại" (tên mã: plan), không chạm Redis. Bulkhead chỉ áp cho đường mua.
- **FR-203**: Redis lỗi (không kết nối, hết thời gian chờ) MUST làm yêu cầu mua bị từ chối với lỗi dịch vụ tạm thời và **không có lượt giữ nào**; service tự hồi phục khi Redis trở lại. Khi Lua **có thể đã chạy** nhưng service mất phản hồi (hết thời gian chờ đọc, kết nối đứt), hoặc service chết giữa Lua và cơ sở dữ liệu: 014 trả lỗi tạm thời (nếu còn sống), ghi cảnh báo theo FR-117 và **không** có cơ chế dọn; đối soát của 015 phát hiện (A10).
- **FR-204**: MUST có test đồng thời ở tầng service với Redis và PostgreSQL thật cho: nhiều luồng tranh một suất; nhiều luồng tranh nhiều suất (cả yêu cầu nhiều suất); cùng một khách gửi song song; hai bản service dùng chung Redis và cơ sở dữ liệu; lỗi cơ sở dữ liệu xen giữa lúc tranh. Trong các test này Bulkhead MUST được đặt đủ lớn để không từ chối yêu cầu nào; chỉ test riêng của Bulkhead dùng giới hạn nhỏ. Mỗi test kiểm sau cùng: không bán vượt, mỗi khách tối đa một lượt giữ mỗi món, `fs:stock` ≥ 0, `fs:stock` + tổng số lượng lượt giữ = tổng số suất, `sold_quantity` = tổng số lượng lượt giữ, số dòng `FlashSaleReserved` = số lượt giữ.

**Bộ phát outbox (P3)**

- **FR-301**: flashsale-service MUST có một job định kỳ đọc dòng `outbox_events` `PENDING` theo thứ tự tạo, phát lên topic ghi ở cột `topic` với khóa = `aggregate_id` và giá trị = JSON tương đương `payload`; chỉ đánh dấu `SENT` (kèm `sent_at`) **sau khi** Kafka xác nhận.
- **FR-302**: Lỗi do chính thông điệp MUST tăng `retry_count` và ghi `last_error` (≤ 500 ký tự); đạt số lần tối đa (từ cấu hình, mặc định 10 như 010) thì `FAILED`, không thử tự động nữa; không có đường hay script phát lại tự động dòng `FAILED` (sửa tay bằng SQL như quickstart của 010).
- **FR-303**: Mất kết nối Kafka MUST NOT làm dòng `FAILED` và MUST NOT làm mất sự kiện; dòng giữ `PENDING` tới khi Kafka trở lại.
- **FR-304**: Với cùng `aggregate_id`, MUST NOT phát dòng sau khi còn dòng tạo trước chưa `SENT`; dòng bị giữ không tăng `retry_count`. Nhiều bản cùng chạy: mỗi dòng được nhiều nhất một bản nhận trong một lượt, không chờ nhau (như FR-006, FR-007 của 010).
- **FR-305**: Job MUST chạy tách khỏi luồng yêu cầu: Kafka chậm hay ngừng không làm đường mua chậm đi hay thất bại, và khởi động service không phụ thuộc Kafka đang chạy.
- **FR-306**: Topic `flashsale-events` MUST tồn tại trước khi có bên nhận; số partition, cách tạo, cấu hình bộ phát, và việc dùng chung mã bộ phát hay sao mẫu của order-service do plan chốt (điều kiện cho plan số 4). Người vận hành MUST xem được topic trên Kafka UI đã có.
- **FR-307**: Các dòng `FlashSaleSessionStarted` `PENDING` tích lại từ 013 MUST được **phát hết** như mọi dòng `PENDING` khác; MUST NOT thêm trạng thái, mã xử lý hay bước đánh dấu bỏ riêng. Hợp đồng sự kiện của 013 (`specs/013-fs-phien/contracts/flashsale-events.md`) không đổi.
- **FR-308**: Job MUST ghi nhật ký số dòng đã phát, lỗi, dòng `FAILED` (mã dòng, loại sự kiện, mã tổng hợp, lỗi), không ghi `payload`.

**Chung**

- **FR-401**: Mọi khoảng thời gian, kích thước, ngưỡng (H, hạn khóa, nhịp và lô của bộ phát, số lần thử, Bulkhead, giới hạn tốc độ, thời gian chờ Redis và Kafka) MUST lấy từ cấu hình; giá trị sai làm service không khởi động.
- **FR-402**: Không sửa `V1` hay migration đã chạy. 014 dự kiến **không cần migration** (`flash_sale_reservations`, `outbox_events` đã đủ cột; thông tin giao chỉ đi trong sự kiện). Nếu plan thấy cần thì dùng `V2__...` của flashsale-service và nêu lý do. Tiền `BIGINT`, thời gian `TIMESTAMPTZ` UTC.
- **FR-403**: Dependency mới (Kafka, Bulkhead nếu chưa có) MUST tra tài liệu chính thức hoặc BOM đang dùng, không đoán; ghi phiên bản vào `docs/phien-ban-cong-nghe.md`.
- **FR-404**: Docker Compose MUST cho flashsale-service kết nối Kafka trong mạng nội bộ như order-service; flashsale-service vẫn không publish cổng ra máy host.
- **FR-405**: Test cũ của 013 khẳng định flashsale-service không có Kafka (`BuildWiringTest`: khối Compose không nhắc Kafka, `pom.xml` của module không nhắc Kafka, lớp Kafka không có trên classpath) và khẳng định đúng tập mã lỗi (`ErrorEnvelopeTest.errorCodesAreExactlyThoseOfTheContract`). Plan MUST liệt kê **từng khẳng định** cần đổi (tên test, dòng cũ, dòng mới) để sinh viên duyệt trước khi sửa; MUST NOT sửa test cũ nào khác. Mọi test cũ khác MUST xanh không đổi.

### Key Entities *(include if feature involves data)*

- **Suất bán trong phiên** (`flash_sale_items`, đã có từ 013): món, quán, chủ quán, giá gốc, giá sale, tổng số suất, hạn mức mỗi khách, **số suất đã giữ** (014 tăng), trạng thái. Ràng buộc chặn bán vượt lớp hai.
- **Lượt giữ suất** (`flash_sale_reservations`, đã có bảng, 014 ghi lần đầu): mã giữ chỗ (UUID, cũng là mã trong sự kiện), suất bán, khách, đơn giá, số lượng, trạng thái (`RESERVED` ở 014; `ORDERED`, `COMPLETED`, `RELEASED` ở 015), hạn giữ, thời điểm giữ, số phiên bản. Mỗi khách tối đa một lượt chưa hoàn kho mỗi món. Không lưu thông tin giao.
- **Sự kiện chờ phát** (`outbox_events`): `FlashSaleReserved` (014 ghi), `FlashSaleSessionStarted` (013 ghi); 014 đọc và cập nhật trạng thái, số lần thử, lỗi, thời điểm gửi.
- **Thông tin nhận hàng**: tên người nhận, số điện thoại, số nhà và đường, phường/xã, tỉnh/thành, chỉ dẫn; chỉ có trong yêu cầu mua và trong nội dung `FlashSaleReserved`.
- **Khóa Redis của phiên** (`fs:session`, `fs:item`, `fs:stock` do 013 nạp; `fs:buyers` do 014 tạo): bản sao nóng, cơ sở dữ liệu là nguồn gốc.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Trong mọi test đồng thời của FR-204 (mỗi kịch bản lặp ít nhất 20 lần, mỗi lần ít nhất 100 luồng), số suất đã giữ **không bao giờ** vượt tổng số suất, không khách nào có hai lượt giữ cho một món, và `fs:stock` + tổng số lượng lượt giữ = tổng số suất ở 100% lần chạy.
- **SC-002**: 100 khách tranh 1 suất cho đúng 1 lượt giữ; một khách gửi 50 yêu cầu song song cho đúng 1 lượt giữ; kết quả giống nhau khi yêu cầu chia cho hai bản service.
- **SC-003**: Mỗi lý do từ chối (hết suất, đã mua kèm và không kèm mã giữ chỗ, vượt hạn mức, món đã ngừng bán, phiên chưa mở, phiên đã kết thúc, món không có gồm phiên chưa nạp, dữ liệu sai, chưa đăng nhập, sai vai trò, đang bận, Redis lỗi) có ít nhất một test kiểm đúng mã trả và kiểm Redis lẫn cơ sở dữ liệu **không đổi** (với các từ chối sau khi Lua đã trừ suất thì Redis **trở về** như trước yêu cầu).
- **SC-004**: Khi giao dịch cơ sở dữ liệu lỗi sau khi Lua đạt và đọc lại xác định chắc chắn không có lượt giữ, 100% trường hợp trong test có Redis trở về đúng giá trị trước yêu cầu (số suất và tập người mua); khi đọc lại thấy lượt giữ thì trả thành công và Redis giữ nguyên trạng thái đã trừ; khi không đọc được thì Redis không bị hoàn tác. Script hoàn tác có test cho: khách còn trong tập; khách không còn (không cộng); chạy hai lần (cộng một lần); `fs:stock` đã mất (không tạo lại).
- **SC-005**: Mỗi nhánh của script Lua giữ suất, **hai điều kiện của script hoàn tác (khách còn trong tập; không tạo lại `fs:stock`)**, nhánh "đọc lại thấy lượt giữ thì không hoàn tác", kiểm `ACTIVE` trong giao dịch, và mỗi test đồng thời đều có một đột biến thủ công làm ít nhất một test đỏ; kết quả ghi trong tài liệu kết quả của 014.
- **SC-006**: Một khách gửi dồn vượt ngưỡng đường mua: 100% yêu cầu vượt nhận `429` và máy chủ phía sau nhận 0 yêu cầu vượt; khách khác không bị ảnh hưởng.
- **SC-007**: Khi Kafka ngừng, đường mua vẫn giữ suất thành công và không chờ Kafka (không bước nào của yêu cầu đợi kết nối hay xác nhận Kafka); sau khi Kafka trở lại, 100% sự kiện chờ xuất hiện trên topic và dòng tương ứng `SENT` trong vòng 10 giây; 0 sự kiện bị mất.
- **SC-008**: Khách nhận kết quả giữ suất mà không chờ tạo đơn: phản hồi không phụ thuộc bộ phát hay bên nhận nào.
- **SC-009**: Không có số điện thoại, tên người nhận hay địa chỉ trong nhật ký của toàn bộ bộ test (có test quét nhật ký với dữ liệu đánh dấu).
- **SC-010**: Toàn bộ test cũ của repo xanh; test cũ chỉ đổi đúng các khẳng định đã được sinh viên duyệt theo FR-405.

## Assumptions

- **A1**: Tính năng là backend thuần; khách thử bằng API và script. Giao diện mua Flash Sale là spec 016.
- **A2**: Phiên, món và khóa Redis do 013 tạo, theo đúng `specs/013-fs-phien/contracts/redis-keys.md`. 014 không đổi script nạp của 013 và không nạp thêm; chỉ thêm `fs:buyers` và các lệnh trừ, cộng suất.
- **A3**: Số lượng ngoài 1–99 là lỗi dữ liệu (khớp `ck_flash_sale_reservations_quantity`); số lượng trong 1–99 nhưng lớn hơn hạn mức của món là "vượt hạn mức", do Lua quyết vì hạn mức nằm trong `fs:item`.
- **A4**: Số lượng là trường bắt buộc trong yêu cầu (giao diện 016 đặt mặc định 1 như UC16 bước 1); plan có thể chọn cho phép bỏ trống thì hiểu là 1 nếu thấy hợp với hợp đồng.
- **A5**: Địa chỉ giao đi kèm yêu cầu mua và đi theo sự kiện `FlashSaleReserved` (theo `docs/cat-giam-pham-vi.md` mục 5), **thay** câu "có địa chỉ giao hàng mặc định (UC12)" trong tiền điều kiện và bước 8 của UC16; không gọi identity-service.
- **A6**: Đơn Flash Sale tính phí giao như đơn thường (3B đã chốt 2026-10-28); 014 chỉ quyết **nơi** lấy phí giao cùng với hợp đồng sự kiện (điều kiện cho plan số 2), không tính tiền đơn.
- **A7**: Gỡ món khỏi phiên (UC35.3) không làm; script Lua vẫn kiểm `status` để sẵn sàng cho việc đó.
- **A8**: Không gồm: order-service tạo đơn Flash Sale và mọi bên nhận `flashsale-events`; hoàn kho, job lượt giữ quá hạn, chuyển `ORDERED`, đối soát, xóa khóa khi đóng phiên (015); giao diện (016); load test k6; notification-service.
- **A9**: Giữ suất trả về thành công nghĩa là lượt giữ đã nằm trong cơ sở dữ liệu cùng dòng outbox; việc phát và tạo đơn xảy ra sau (Queue-Based Load Leveling).
- **A10** *(hạn chế đã chấp nhận, quyết ở clarify (b))*: 014 **không** có cơ chế dọn suất bị trừ ở Redis mà không có lượt giữ (service chết giữa Lua và cơ sở dữ liệu, mất phản hồi của Lua, hoàn tác Redis lỗi, quyết định không hoàn tác khi không đọc được lượt giữ). Hệ quả: suất kẹt trong Redis và khách bị chặn "đã mua" cho tới khi sửa; đối soát khi đóng phiên của 015 (UC39.2: `total_quantity − redis_remaining − db_active_count`) phát hiện lệch. Chiều ngược lại, Redis **thừa** suất, chỉ xảy ra khi script hoàn tác bị gửi lại sau khi khách đã mua lại (rất hiếm, research D212); khi đó ràng buộc cơ sở dữ liệu vẫn chặn bán vượt và lượt giữ thứ hai. Ghi vào `tinh-nang-014-ket-qua.md` mục hạn chế.
- **A11** *(diễn giải, sinh viên đã duyệt)*: Khi giao dịch cơ sở dữ liệu thấy phiên không `ACTIVE`, mã trả được ánh xạ: `SCHEDULED` → "phiên chưa mở"; `ENDED` và `CANCELLED` → "phiên đã kết thúc" (phiên đã hủy không còn bán, cùng thông điệp với phiên đã đóng).
- **A12** *(diễn giải, sinh viên đã duyệt)*: Câu trả lời (d) áp cho **mọi** đường trả "đã mua" (Lua và vi phạm chỉ mục cơ sở dữ liệu). Khi không tra được lượt giữ của khách (yêu cầu đầu chưa ghi xong, hoặc lệch do A10) thì vẫn `409` "đã mua" nhưng không kèm mã giữ chỗ và giờ hết hạn; không thêm mã lỗi riêng.
- **A13** *(diễn giải, sinh viên đã duyệt)*: "Đọc lại lượt giữ" ở (a) là một phép đọc cơ sở dữ liệu theo mã giữ chỗ sau lỗi (chạy trong giao dịch mới, ngoài giao dịch đã lỗi); số lần thử lại và thời gian chờ của phép đọc này lấy từ cấu hình và do plan chốt. Vi phạm ràng buộc (chỉ mục duy nhất, `no_oversell`) được coi là đã biết chắc giao dịch không commit nhưng vẫn đọc lại trước khi hoàn tác để giữ một đường xử lý duy nhất.

### Điều kiện cho plan (ghi lại, không tự quyết ở spec)

1. **Hợp đồng API mua:** đường dẫn (không dưới `/sessions`, không trùng mẫu công khai), phương thức, hình dạng yêu cầu và phản hồi, mã HTTP thành công, tên và mã HTTP của từng mã lỗi mới (hết suất, **đã mua `409` kèm `reservationId` và `expiresAt` khi tra được (FR-115)**, vượt hạn mức, món đã ngừng bán, phiên chưa mở, phiên đã kết thúc, món không có, **đang bận `503` (Bulkhead)**, Redis lỗi, lỗi ghi có thể thử lại), và nơi trường `details` mang hai trường của "đã mua"; luật vai trò ở Gateway (`CUSTOMER` cho đường mua) và kiểm vai trò ở service (mở rộng `RoleInterceptor` của 013); test định tuyến Gateway theo mẫu `FlashSaleRoutesTest`.
2. **Hợp đồng `FlashSaleReserved`:** đủ trường cho 015 tạo đơn không phải đổi hợp đồng (mã giữ chỗ, khách, món và ảnh món, quán, chủ quán, giá gốc, giá sale, số lượng, hạn, thông tin giao); nguồn của từng trường (Redis hay `flash_sale_items`); **phí giao lấy ở đâu** (015 tra qua `order-lookup` lúc tạo đơn, hay chụp vào sự kiện từ nguồn nào mà không gọi restaurant-service trên đường mua).
3. **Phát trước khi có bên nhận:** hợp đồng ghi rõ 015 bỏ qua lượt giữ đã quá hạn lúc nhận, chống trùng theo `eventId` và mã giữ chỗ; hệ quả với các sự kiện tích trên topic trước khi 015 chạy.
4. **Topic và bộ phát:** topic `flashsale-events`, số partition, cách tạo; nhịp quét, cỡ lô, số lần thử tối đa, cách phân biệt lỗi tạm thời và lỗi thông điệp; dùng chung mã bộ phát với order-service (module dùng chung) hay sao mẫu `OutboxRelay`; cấu hình producer.
5. **Kiểm thử:** đồng hồ giả, Testcontainers (PostgreSQL, Redis, **Kafka**), cách chạy hai bản service trong test, cách chèn lỗi cơ sở dữ liệu và lỗi Redis; `scripts/smoke-014.ps1`; danh sách đột biến thủ công cho **từng nhánh của Lua**, cho **hai điều kiện của script hoàn tác** (khách còn trong tập; không tạo lại `fs:stock`), cho nhánh đọc lại sau lỗi, cho kiểm `ACTIVE` trong giao dịch, và cho từng test đồng thời; **các test đồng thời đặt Bulkhead đủ lớn để không từ chối yêu cầu nào, trừ test của chính Bulkhead**; `giai-thich-kiem-thu.md` (bảng truy vết).
6. **Test cũ phải đổi:** liệt kê từng khẳng định của `BuildWiringTest` và `ErrorEnvelopeTest` cần đổi (FR-405).
7. **Nơi kiểm khung giờ phiên:** trong script Lua (nguyên tử cùng lúc trừ) hay trước script; cách đặt hạn tuyệt đối cho `fs:buyers` (đọc hạn của khóa khác hay tính từ `endAt`); **cách đọc trạng thái phiên `ACTIVE` trong giao dịch** (khóa dòng phiên hay đọc có điều kiện) để không tranh với bộ lập lịch đóng phiên; cách đọc lại lượt giữ sau lỗi (A13).
