# Feature Specification: flashsale-service, quản lý phiên Flash Sale, đăng ký và duyệt món, tự mở và đóng phiên

**Feature Branch**: `013-fs-phien`

**Created**: 2026-12-17

**Status**: Draft (đã làm rõ ở `/speckit-clarify` 2026-12-18: sinh viên chốt sẵn bảy câu hỏi (a)–(g) và sửa A7, FR-308; không còn câu hỏi mở; chờ sinh viên duyệt trước `/speckit-plan`)

**Input**: User description: "Tính năng 013: flashsale-service, quản lý phiên Flash Sale, đăng ký và duyệt món, tự mở và đóng phiên. P1: nền flashsale-service và quản lý phiên (UC34). P2: đăng ký và duyệt món (UC27, UC35.1, UC35.2). P3: nạp suất vào Redis, mở và đóng phiên, khách xem phiên (UC39, UC39.1, UC05)."

Nguồn: `docs/cat-giam-pham-vi.md` mục 6 và 6A (spec 013, 014, 015); `docs/dac-ta-use-case-chi-tiet-p5.md` (UC05, UC27, UC34, UC35, UC39); `docs/thiet-ke-csdl.md` mục 5 (khóa Redis); `database/flashsale-service/V1__init_schema.sql`; `database/postgres-init/00-create-databases.sql`; `specs/008-order-service/contracts/` (`restaurant-internal-api.md`, `gateway-delta.md`, `common.md`); `specs/010-kafka-thanh-toan-nen/` (outbox); `specs/011-vnpay-hoan-tien-qua-han/` (bộ lập lịch hủy quá hạn); `docs/phien-ban-cong-nghe.md`; `docker-compose.yml`; `api-gateway/src/main/resources/application.yml`; `.specify/memory/constitution.md`. Đây là tính năng **backend** (module mới `flashsale-service`, Gateway, Docker Compose), **không đổi frontend**: Admin và chủ quán thao tác bằng API và script. Implement theo Phase P1 → P2 → P3, mỗi Phase commit riêng. Quy trình gọn theo `docs/cat-giam-pham-vi.md` mục 6.

## Clarifications

### Session 2026-12-18 (`/speckit-clarify`)

Sinh viên chốt sẵn câu trả lời, không hỏi lại.

- Q: Đăng ký bị từ chối có được đăng ký lại cùng món trong cùng phiên không (a, ĐM-09)? → A: Không. `REJECTED` là trạng thái cuối; muốn thì đăng ký món khác hoặc phiên khác (FR-205, FR-212, A9).
- Q: Lúc nạp Redis có kiểm lại món và quán không, và xử lý thế nào khi không đạt hoặc restaurant-service lỗi (b)? → A: Có, kiểm lại qua `order-lookup`. Món không còn `APPROVED` hoặc đã xóa, hay quán không còn `APPROVED`: bỏ qua món đó (không nạp, khách không thấy ở phiên `ACTIVE`, **không đổi** trạng thái đăng ký trong database), phiên vẫn mở với các món còn lại. restaurant-service không phản hồi: chưa nạp, thử lại lượt sau như khi Redis lỗi (FR-304, FR-312).
- Q: Lỡ giờ bắt đầu hoặc giờ kết thúc vì Redis lỗi hoặc service tắt thì xử lý thế nào (c)? → A: Lỡ giờ bắt đầu nhưng chưa tới giờ kết thúc: nạp và mở muộn. Đã qua giờ kết thúc mà chưa từng mở: chuyển thẳng `SCHEDULED` sang `ENDED`, không nạp. Phiên `ACTIVE` đã quá giờ kết thúc: đóng ở lượt quét đầu tiên (FR-305, FR-313).
- Q: Spec này có ghi và phát `FlashSaleSessionStarted` không (d)? → A: Ghi vào `outbox_events` trong **cùng giao dịch** chuyển `ACTIVE`, kèm `contracts/flashsale-events.md`; **chưa phát lên Kafka** ở 013 (bộ phát làm ở spec 014) (FR-315, FR-403).
- Q: Phiên không có đăng ký `APPROVED` có được mở không (e)? → A: Có, mở và đóng bình thường (FR-314).
- Q: Món báo hết (`available = false`) hoặc quán `PAUSED` có đăng ký được không, và có là lý do bỏ qua khi nạp không (f)? → A: Đăng ký được, và không phải lý do bỏ qua khi nạp (FR-213, FR-312).
- Q: Đăng ký còn `PENDING` khi phiên mở, kết thúc hoặc bị hủy thì hiển thị thế nào (g)? → A: Giữ nguyên `PENDING`, không đổi dữ liệu; danh sách của Admin và Merchant trả kèm trạng thái phiên (FR-208, FR-209, FR-214).
- Q: A7 nói Merchant có thể có nhiều quán, đúng không? → A: Sai. Mỗi Merchant sở hữu đúng một quán (QĐ4, `uq_restaurants_owner`); A7 đã sửa.
- Q: Đường công khai trả những mã nào? → A: `sessionId`, `itemId`, `restaurantId`, `dishId` (spec 014 và 016 cần để mua); FR-308 đã sửa.

Tất cả đã ghi vào spec; không còn câu hỏi mở. Ba chỗ diễn giải thêm khi áp các câu trả lời trên (A10–A12) cần sinh viên xem lại khi duyệt.

## User Scenarios & Testing *(mandatory)*

Tác nhân: **Quản trị viên (Admin)** tạo, sửa, hủy phiên và duyệt đăng ký; **chủ quán (Merchant)** đăng ký món của quán mình vào phiên; **khách (kể cả chưa đăng nhập)** xem phiên và món đang hoặc sắp giảm giá; **hệ thống** (bộ lập lịch của flashsale-service) nạp suất bán, mở và đóng phiên đúng giờ. Tính năng này **chưa cho mua**: giữ suất, tạo đơn và hoàn kho thuộc spec 014 và 015.

### User Story 1 - Admin quản lý phiên Flash Sale (Priority: P1)

Admin xem danh sách phiên theo trạng thái (sắp diễn ra, đang diễn ra, đã kết thúc, đã hủy), tạo phiên mới với tên, giờ bắt đầu, giờ kết thúc, sửa hoặc hủy phiên chưa diễn ra. Khung giờ của hai phiên chưa hủy không bao giờ chồng nhau. Phần này gồm cả nền của service mới: module chạy được, đăng ký với Eureka, có cơ sở dữ liệu riêng do migration có sẵn tạo, đi qua Gateway.

**Why this priority**: không có phiên thì không có gì để đăng ký, duyệt, mở hay xem; đây cũng là phần dựng nền service nên mọi Phase sau dựa vào. Nếu hết token sau Phase này vẫn có service chạy được và Admin quản lý được lịch phiên.

**Independent Test**: dựng service (cơ sở dữ liệu thật), dùng token Admin gọi qua Gateway: tạo phiên A (ngày mai 12:00–13:00), tạo phiên B chồng giờ với A và nhận lỗi nêu đúng phiên A, sửa A, hủy A kèm lý do rồi tạo B vào đúng khung giờ đó thành công, xem danh sách theo từng trạng thái.

**Acceptance Scenarios**:

1. **Given** Admin đã đăng nhập, **When** tạo phiên với tên, giờ bắt đầu ở tương lai và giờ kết thúc sau giờ bắt đầu, **Then** phiên được lưu ở trạng thái "sắp diễn ra" (`SCHEDULED`), ghi người tạo, và trả về phiên vừa tạo kèm số phiên bản.
2. **Given** giờ bắt đầu không ở tương lai, hoặc giờ kết thúc không sau giờ bắt đầu, hoặc tên rỗng hay quá 100 ký tự, **When** tạo hoặc sửa phiên, **Then** bị từ chối với lỗi chỉ rõ từng trường sai và không lưu gì.
3. **Given** đã có phiên chưa hủy (bất kể `SCHEDULED`, `ACTIVE` hay `ENDED`) có khung giờ giao với khung giờ mới, **When** tạo hoặc sửa phiên, **Then** bị từ chối, lỗi nêu được phiên bị chồng (mã và tên, giờ); hai phiên chỉ chạm đầu mút (giờ kết thúc của phiên này đúng bằng giờ bắt đầu của phiên kia) không bị coi là chồng.
4. **Given** hai yêu cầu tạo phiên có khung giờ chồng nhau đến cùng lúc, **When** cả hai được xử lý đồng thời, **Then** đúng một phiên được tạo, yêu cầu còn lại nhận lỗi chồng khung giờ (không phải lỗi hệ thống).
5. **Given** phiên `SCHEDULED`, **When** Admin sửa tên hoặc khung giờ kèm đúng số phiên bản hiện tại, **Then** phiên được cập nhật và số phiên bản tăng; kèm số phiên bản cũ thì bị từ chối với lỗi xung đột để Admin tải lại.
6. **Given** phiên `SCHEDULED`, **When** Admin hủy kèm lý do (bắt buộc, tối đa 255 ký tự), **Then** phiên chuyển `CANCELLED`, lưu lý do, và khung giờ của nó được dùng lại cho phiên khác; thiếu lý do thì bị từ chối.
7. **Given** phiên `ACTIVE`, `ENDED` hoặc `CANCELLED`, **When** Admin sửa hoặc hủy, **Then** bị từ chối với lỗi nêu trạng thái hiện tại.
8. **Given** Admin mở danh sách, **When** lọc theo một trạng thái (hoặc không lọc), **Then** trả danh sách phân trang đúng trạng thái đó, sắp theo giờ bắt đầu.
9. **Given** người không phải Admin (khách, Merchant, chưa đăng nhập), **When** gọi bất kỳ đường quản lý phiên, **Then** bị từ chối (chưa đăng nhập: `401`; sai vai trò: `403`), kể cả khi gọi thẳng service không qua Gateway mà không có vai trò Admin.

---

### User Story 2 - Chủ quán đăng ký món, Admin duyệt hoặc từ chối (Priority: P2)

Chủ quán xem các phiên sắp diễn ra, đăng ký một món đã được duyệt của quán mình với giá sale, số suất và hạn mức mỗi khách, rồi theo dõi kết quả. Admin xem đăng ký của một phiên, duyệt hoặc từ chối (kèm lý do) khi phiên còn sắp diễn ra.

**Why this priority**: chỉ đăng ký đã duyệt mới được nạp và bán ở P3; đây là đầu vào của toàn bộ Flash Sale. Phụ thuộc P1 (cần phiên).

**Independent Test**: có sẵn phiên `SCHEDULED` và dữ liệu mẫu quán, món: Merchant đăng ký món hợp lệ thành công; thử các ca vi phạm (giá sale ≥ giá gốc, hạn mức > số suất, món quán khác, món chưa duyệt, đăng ký trùng, tắt restaurant-service) đều bị từ chối và không lưu; Admin duyệt một, từ chối một kèm lý do; hai Admin cùng xử lý một đăng ký thì một người thắng.

**Acceptance Scenarios**:

1. **Given** Merchant đã đăng nhập và phiên `SCHEDULED`, **When** xem danh sách phiên mở đăng ký, **Then** chỉ thấy phiên `SCHEDULED` (không thấy `ACTIVE`, `ENDED`, `CANCELLED`) kèm tên và khung giờ.
2. **Given** quán `APPROVED` có `ownerId` bằng người gọi và món `APPROVED`, chưa xóa, thuộc quán đó, **When** Merchant đăng ký với giá sale lớn hơn 0 và nhỏ hơn giá gốc, số suất ≥ 1, hạn mức từ 1 đến 99 không vượt số suất (bỏ trống thì mặc định 1), **Then** lưu đăng ký `PENDING` với bản chụp tên quán, tên món, ảnh, giá gốc tại thời điểm đăng ký, ghi mã Merchant, và trả về đăng ký vừa tạo.
3. **Given** một trong các vi phạm: giá sale ≤ 0 hoặc ≥ giá gốc; số suất < 1; hạn mức < 1, > 99 hoặc > số suất; thiếu trường bắt buộc, **When** đăng ký, **Then** bị từ chối, lỗi chỉ rõ từng trường, không lưu gì.
4. **Given** món không tồn tại, món thuộc quán của người khác, món chưa `APPROVED` hoặc đã xóa mềm, hoặc quán chưa `APPROVED`, **When** đăng ký, **Then** bị từ chối, không lưu; phản hồi không cho biết món của quán khác có tồn tại hay không.
5. **Given** món đã có đăng ký trong phiên này (ở bất kỳ trạng thái nào, **kể cả đã bị từ chối**), **When** đăng ký lần nữa, **Then** bị từ chối vì trùng, đăng ký cũ giữ nguyên; hai yêu cầu đồng thời cho cùng món và phiên thì đúng một cái được lưu.
6. **Given** phiên không còn `SCHEDULED` (đã mở, đã kết thúc, đã hủy) hoặc không tồn tại, **When** đăng ký, **Then** bị từ chối.
7. **Given** restaurant-service không phản hồi hoặc mạch ngắt đang mở, **When** đăng ký, **Then** trả lỗi dịch vụ tạm thời rõ ràng và **không lưu** bản ghi nào.
8. **Given** Merchant đã có đăng ký, **When** xem danh sách đăng ký của mình, **Then** chỉ thấy đăng ký của chính mình (không thấy của Merchant khác), kèm trạng thái chờ duyệt, được bán, bị từ chối (kèm lý do), phiên **và trạng thái của phiên đó**, giá, số suất, hạn mức.
9. **Given** Admin chọn một phiên (ở bất kỳ trạng thái nào), **When** xem đăng ký của phiên (có thể lọc theo trạng thái đăng ký), **Then** thấy món, quán, giá gốc, giá sale, mức giảm, số suất, hạn mức mỗi khách của từng đăng ký, kể cả đăng ký chưa xử lý, kèm **trạng thái của phiên**.
10. **Given** đăng ký `PENDING` và phiên `SCHEDULED`, **When** Admin duyệt, **Then** đăng ký sang `APPROVED`, ghi người duyệt và thời điểm duyệt.
11. **Given** đăng ký `PENDING` và phiên `SCHEDULED`, **When** Admin từ chối kèm lý do (bắt buộc, tối đa 500 ký tự), **Then** đăng ký sang `REJECTED` kèm lý do, người xử lý, thời điểm; thiếu lý do thì bị từ chối.
12. **Given** hai Admin cùng duyệt hoặc từ chối một đăng ký, **When** hai yêu cầu đến đồng thời, **Then** đúng một thành công; người còn lại nhận lỗi "đã được xử lý", kết quả cuối không bị ghi đè.
13. **Given** đăng ký không còn `PENDING`, hoặc phiên không còn `SCHEDULED`, **When** Admin duyệt hoặc từ chối, **Then** bị từ chối với lỗi nêu trạng thái hiện tại.
14. **Given** người gọi không đúng vai trò (Admin gọi đường Merchant, Merchant gọi đường Admin, khách), **When** gọi, **Then** bị từ chối `403`.
15. **Given** món có `available = false` (báo hết) hoặc quán đang `PAUSED` (tạm nghỉ) nhưng quán và món vẫn `APPROVED`, **When** Merchant đăng ký, **Then** đăng ký được chấp nhận như bình thường.
16. **Given** đăng ký `REJECTED`, **When** Merchant thử đăng ký lại đúng món đó trong đúng phiên đó, **Then** bị từ chối (xem kịch bản 5); Merchant vẫn đăng ký được món khác của quán trong phiên đó, hoặc món đó ở phiên `SCHEDULED` khác.
17. **Given** đăng ký còn `PENDING` và phiên đã sang `ACTIVE`, `ENDED` hoặc `CANCELLED`, **When** Merchant hoặc Admin xem danh sách, **Then** đăng ký vẫn là `PENDING` (không bị đổi trạng thái hay bị ẩn) và đi kèm trạng thái phiên; Admin không duyệt hay từ chối được nữa (kịch bản 13).

---

### User Story 3 - Nạp suất, tự mở và đóng phiên, khách xem phiên (Priority: P3)

Bộ lập lịch nạp các món đã duyệt của phiên vào Redis trước giờ bắt đầu, đúng giờ chuyển phiên sang đang diễn ra, hết giờ chuyển sang đã kết thúc. Khách (không cần đăng nhập) xem các phiên đang diễn ra và sắp diễn ra kèm món, giá, hạn mức và số suất còn lại.

**Why this priority**: đây là điều kiện để spec 014 (giữ suất bằng Lua) có dữ liệu để chạy và là phần có rủi ro kỹ thuật cao nhất của tính năng (không ghi đè tồn kho, đúng giờ, nhiều bản chạy). Phụ thuộc P1 và P2.

**Independent Test**: với đồng hồ giả, Redis thật và restaurant-service giả: tạo phiên có ba đăng ký `APPROVED` (một món sau đó bị gỡ khỏi restaurant-service), một `PENDING`, một `REJECTED`; tiến đồng hồ vào cửa sổ nạp thì Redis có đúng hai món và đăng ký của món bị gỡ vẫn `APPROVED` trong database; trừ tay một số suất rồi chạy bộ lập lịch nhiều lần và "khởi động lại" thì tồn kho không đổi; tiến đồng hồ qua giờ bắt đầu thì phiên `ACTIVE` và có đúng một dòng `FlashSaleSessionStarted` trong outbox; qua giờ kết thúc thì `ENDED`; chạy hai bản bộ lập lịch song song thì mỗi lần chuyển trạng thái xảy ra đúng một lần; dừng Redis hoặc restaurant-service thì phiên không mở; bỏ lỡ giờ bắt đầu thì mở muộn, bỏ lỡ cả giờ kết thúc thì `ENDED` thẳng; khách gọi đường công khai thấy phiên và món, không thấy trường nội bộ.

**Acceptance Scenarios**:

1. **Given** phiên `SCHEDULED` còn trong cửa sổ nạp (từ cấu hình) trước giờ bắt đầu, **When** bộ lập lịch chạy, **Then** nạp vào Redis thông tin phiên và, với từng đăng ký `APPROVED` còn đủ điều kiện (kịch bản 2), thông tin món cùng số suất còn lại ban đầu; đăng ký `PENDING`, `REJECTED` không được nạp; mọi khóa có thời hạn sống đến giờ kết thúc cộng một ngày.
2. **Given** đăng ký `APPROVED` mà qua `order-lookup` món không còn `APPROVED`, món đã xóa mềm, hoặc quán không còn `APPROVED`, **When** bộ lập lịch nạp phiên, **Then** món đó **không được nạp**, đăng ký vẫn `APPROVED` trong database (không đổi trạng thái, không ghi lý do), phiên vẫn mở với các món còn lại, và khách xem phiên `ACTIVE` không thấy món đó.
3. **Given** món có `available = false` hoặc quán `PAUSED` nhưng món và quán vẫn `APPROVED`, **When** nạp, **Then** món vẫn được nạp bình thường.
4. **Given** món và hạn mức đã được nạp và đã có người trừ bớt tồn kho, **When** bộ lập lịch chạy lại nhiều lần hoặc service khởi động lại, **Then** tồn kho đang có **không bị ghi đè hay đặt lại**.
5. **Given** Redis lỗi, hoặc restaurant-service không phản hồi (hết hạn chờ, mạch ngắt mở) khi nạp, **When** bộ lập lịch chạy, **Then** phiên **không** được mở và **không** nạp (phần chưa nạp được làm lại sau), có cảnh báo trong nhật ký, phiên vẫn `SCHEDULED` và được thử lại ở lượt quét kế tiếp; khi phụ thuộc hồi phục thì nạp và mở được như bình thường.
6. **Given** phiên `SCHEDULED` đã nạp thành công và đã đến giờ bắt đầu, **When** bộ lập lịch chạy, **Then** phiên chuyển `ACTIVE` bằng cập nhật có điều kiện theo trạng thái và số phiên bản, và **trong cùng giao dịch** ghi một dòng sự kiện `FlashSaleSessionStarted` vào outbox của service (trạng thái chờ phát; 013 không phát lên Kafka); giao dịch lỗi thì phiên vẫn `SCHEDULED` và không có dòng sự kiện nào.
7. **Given** phiên `ACTIVE` đã đến giờ kết thúc, **When** bộ lập lịch chạy, **Then** phiên chuyển `ENDED` bằng cập nhật có điều kiện; đóng phiên không ghi sự kiện và không xóa khóa Redis.
8. **Given** phiên `SCHEDULED` đã qua giờ bắt đầu nhưng chưa tới giờ kết thúc (service tắt hoặc Redis lỗi làm lỡ giờ), **When** bộ lập lịch chạy lại được, **Then** nạp và **mở muộn** (chuyển `ACTIVE`, ghi sự kiện); giờ kết thúc vẫn là giờ đã lưu.
9. **Given** phiên `SCHEDULED` đã qua cả giờ kết thúc mà chưa từng mở, **When** bộ lập lịch chạy, **Then** phiên chuyển thẳng `SCHEDULED` sang `ENDED`, **không nạp** Redis và **không ghi** sự kiện `FlashSaleSessionStarted`; phiên `ACTIVE` đã quá giờ kết thúc thì đóng ở lượt quét đầu tiên.
10. **Given** phiên `SCHEDULED` không có đăng ký `APPROVED` nào (hoặc mọi đăng ký bị bỏ qua lúc nạp), **When** đến giờ, **Then** phiên vẫn mở rồi đóng bình thường (kể cả ghi sự kiện mở), và khách xem thấy phiên với danh sách món rỗng.
11. **Given** hai bản flashsale-service cùng chạy bộ lập lịch, **When** đến giờ mở hoặc đóng, **Then** mỗi phiên chuyển trạng thái đúng một lần, không lỗi, không mở hay đóng hai lần, và có đúng một dòng sự kiện `FlashSaleSessionStarted` cho mỗi lần mở.
12. **Given** Admin sửa hoặc hủy phiên đúng lúc bộ lập lịch mở nó, **When** hai thao tác đua nhau, **Then** đúng một thắng nhờ số phiên bản; Admin thua nhận lỗi xung đột để thử lại, bộ lập lịch thua bỏ qua phiên này và không lỗi (không có dòng sự kiện nếu phiên không mở được).
13. **Given** khách (không đăng nhập), **When** xem phiên, **Then** thấy các phiên `ACTIVE` và `SCHEDULED` (không thấy `ENDED`, `CANCELLED`) kèm `sessionId`, tên, giờ bắt đầu và kết thúc, trạng thái; với mỗi phiên các món `APPROVED` kèm `itemId`, `restaurantId`, `dishId`, tên quán, tên món, ảnh, giá gốc, giá sale, mức giảm, hạn mức mỗi khách; phiên `ACTIVE` chỉ liệt kê món đã nạp vào Redis (món bị bỏ qua lúc nạp bị ẩn) và kèm số suất còn lại đọc từ Redis.
14. **Given** phản hồi công khai, **When** kiểm từng trường, **Then** không có mã Merchant (`merchantId`), người tạo, người duyệt, lý do duyệt hay hủy, số phiên bản hay trường nội bộ nào khác.
15. **Given** đăng ký `PENDING`, `REJECTED` hoặc phiên `CANCELLED`, **When** khách xem, **Then** không thấy.

---

### Edge Cases

- Admin sửa giờ phiên thành khung giờ trùng chính phiên đó (đổi mỗi tên): không bị tính là chồng với chính nó.
- Tạo hoặc sửa phiên với giờ không có múi giờ hoặc định dạng sai: bị từ chối với lỗi trường; mọi giờ so sánh theo đồng hồ của service (đồng hồ có thể thay trong test).
- Phiên được tạo sát giờ bắt đầu, đã nằm trong cửa sổ nạp ngay lúc tạo: vẫn qua đúng quy trình nạp và mở như mọi phiên.
- Phiên `SCHEDULED` không có đăng ký `APPROVED` nào (hoặc mọi đăng ký bị bỏ qua lúc nạp): vẫn mở và đóng bình thường (US3 kịch bản 10).
- Món bị gỡ khỏi restaurant-service, hoặc quán không còn `APPROVED`, giữa lúc đăng ký và lúc nạp: món bị bỏ qua khi nạp, đăng ký giữ nguyên `APPROVED` trong database (US3 kịch bản 2). Món chỉ báo hết hoặc quán chỉ tạm nghỉ thì không bị bỏ qua (kịch bản 3).
- Service tắt, hoặc Redis hay restaurant-service lỗi kéo dài qua giờ bắt đầu: mở muộn nếu chưa tới giờ kết thúc; qua cả giờ kết thúc chưa từng mở thì `ENDED` thẳng, không nạp, không sự kiện (US3 kịch bản 8, 9).
- Đăng ký còn `PENDING` khi phiên mở, kết thúc hoặc bị hủy: giữ nguyên `PENDING`, danh sách trả kèm trạng thái phiên (US2 kịch bản 17).
- Phiên `SCHEDULED` đã qua giờ bắt đầu nhưng chưa mở được (Redis lỗi): Admin vẫn hủy được; sửa khung giờ chỉ được nếu giờ bắt đầu mới ở tương lai (cùng kiểm tra như tạo).
- Dòng sự kiện `FlashSaleSessionStarted` ở trạng thái chờ phát tồn tại mãi tới khi spec 014 làm bộ phát; không ai đọc hay xóa chúng ở 013.
- Hai Admin hủy cùng một phiên, hoặc hủy trong lúc bộ lập lịch đang nạp: đúng một thắng, bên còn lại nhận lỗi trạng thái hoặc xung đột, không để phiên `CANCELLED` mà vẫn bị mở.
- Số suất hoặc giá vượt kiểu số nguyên: bị từ chối ở bước kiểm dữ liệu, không lỗi hệ thống.
- Phương thức HTTP không hỗ trợ trên đường công khai (POST, PUT, DELETE...): phải trả `405` hoặc bị Gateway từ chối vì chưa đăng nhập, **không bao giờ** thành công ghi dữ liệu mà không cần token.

## Requirements *(mandatory)*

### Functional Requirements

**Nền service và Gateway**

- **FR-001**: Hệ thống MUST có service `flashsale-service` (đúng tên trong 9 service) đăng ký với Eureka, có cơ sở dữ liệu `flashsale_db` riêng do Flyway tạo từ `V1__init_schema.sql` **đã có, không sửa**; Hibernate chỉ kiểm tra cấu trúc (`validate`). Mọi thay đổi cấu trúc nếu cần là migration mới (`V2`).
- **FR-002**: Service MUST có Dockerfile theo mẫu các service hiện có, được thêm vào `docker-compose.yml` (nhóm service ứng dụng) với biến môi trường cho Redis, PostgreSQL, Eureka, Feign; không publish cổng nào ra máy host; không đưa mật khẩu vào Git.
- **FR-003**: Gateway MUST có luật vai trò cho flashsale-service: đường quản lý của Admin chỉ `ADMIN`, đường của chủ quán chỉ `MERCHANT`, đường khách xem công khai không cần token. Route `/api/flashsale-service/**` đã có từ tính năng 001 và dùng lại; không thêm đường ngoài danh sách trong mục này.
- **FR-004**: Đường công khai khớp **mọi phương thức** HTTP ở Gateway, nên MUST là đường chính xác, không trùng đường dẫn với bất kỳ đường ghi nào (Admin hay Merchant); service MUST trả `405` cho phương thức khác `GET` (và `HEAD`) ở đường công khai. Đường `/internal` của mọi service tiếp tục bị Gateway chặn.
- **FR-005**: Mỗi service MUST tự kiểm lại vai trò từ `X-User-Roles` (và danh tính từ `X-User-Id`) ở đường Admin và Merchant, không phụ thuộc Gateway đã chặn; thiếu hoặc sai vai trò trả `403`. Service MUST NOT giải mã JWT.
- **FR-006**: Mọi lỗi MUST dùng cùng phong bì lỗi và mã lỗi ổn định như các service hiện có (`specs/008-order-service/contracts/common.md`), với lỗi theo trường cho dữ liệu sai, lỗi xung đột cho tranh chấp phiên bản hoặc trạng thái, lỗi dịch vụ tạm thời khi phụ thuộc ngoài không sẵn sàng.

**P1 – Quản lý phiên (UC34)**

- **FR-101**: Admin MUST xem được danh sách phiên, lọc theo trạng thái (`SCHEDULED`, `ACTIVE`, `ENDED`, `CANCELLED`), phân trang (kích thước mặc định và tối đa từ cấu hình), sắp theo giờ bắt đầu.
- **FR-102**: Admin MUST tạo được phiên với tên (1–100 ký tự), giờ bắt đầu, giờ kết thúc; giờ bắt đầu MUST sau thời điểm hiện tại, giờ kết thúc MUST sau giờ bắt đầu. Phiên mới MUST ở `SCHEDULED`, ghi mã Admin tạo.
- **FR-103**: Khung giờ của hai phiên chưa hủy MUST NOT chồng nhau (nửa khoảng: chạm đầu mút không phải chồng). Ràng buộc cuối cùng nằm ở cơ sở dữ liệu để chặn cả ca đồng thời; khi vi phạm, lỗi trả về MUST nêu phiên bị chồng (mã, tên, khung giờ) và MUST là lỗi nghiệp vụ, không phải lỗi hệ thống kể cả khi do tranh chấp đồng thời.
- **FR-104**: Admin MUST sửa được tên và khung giờ của phiên **chỉ khi `SCHEDULED`**, với cùng các kiểm tra như tạo (phiên không tự chồng với chính nó). Yêu cầu sửa MUST mang số phiên bản hiện tại; số phiên bản lệch MUST bị từ chối với lỗi xung đột.
- **FR-105**: Admin MUST hủy được phiên **chỉ khi `SCHEDULED`**, lý do bắt buộc (1–255 ký tự, không toàn khoảng trắng); phiên chuyển `CANCELLED`, lưu lý do, khung giờ được giải phóng. Hủy MUST dùng cập nhật có điều kiện theo trạng thái và số phiên bản.
- **FR-106**: Phiên `ACTIVE`, `ENDED`, `CANCELLED` MUST NOT sửa hay hủy được; lỗi nêu trạng thái hiện tại.

**P2 – Đăng ký và duyệt món (UC27, UC35.1, UC35.2)**

- **FR-201**: Merchant MUST xem được danh sách phiên đang mở đăng ký (chỉ `SCHEDULED`).
- **FR-202**: Khi Merchant đăng ký, flashsale-service MUST kiểm tra qua OpenFeign tới `GET /internal/order-lookup` của restaurant-service rằng: quán `APPROVED`; `ownerId` của quán bằng `X-User-Id` (mỗi Merchant sở hữu đúng một quán); món `APPROVED`, chưa xóa mềm và thuộc quán đó. Lời gọi MUST có Circuit Breaker và hạn chờ như cách order-service đang gọi cùng đường này. Chỉ OpenFeign làm HTTP client; không đọc cơ sở dữ liệu của restaurant-service.
- **FR-203**: restaurant-service không phản hồi, quá hạn chờ hoặc mạch ngắt mở MUST dẫn tới lỗi dịch vụ tạm thời và **không lưu** bản ghi nào. Món không tồn tại hoặc không thuộc Merchant MUST cho cùng một kiểu phản hồi "không đăng ký được" (không làm lộ món của quán khác).
- **FR-204**: Kiểm dữ liệu đăng ký: giá sale > 0 và < giá gốc (giá gốc lấy từ restaurant-service tại lúc đăng ký, không lấy từ yêu cầu của Merchant); số suất ≥ 1; hạn mức mỗi khách từ 1 đến 99, không vượt số suất, mặc định 1 khi bỏ trống; phiên MUST ở `SCHEDULED`. Vi phạm MUST bị từ chối với lỗi theo trường.
- **FR-205**: Mỗi món MUST chỉ đăng ký **một lần mỗi phiên**, kể cả khi đăng ký trước đó đã bị từ chối (không có đăng ký lại); ràng buộc cuối cùng ở cơ sở dữ liệu để chặn ca đồng thời, vi phạm trả lỗi trùng, đăng ký cũ giữ nguyên.
- **FR-206**: Đăng ký hợp lệ MUST lưu `PENDING` kèm bản chụp tên quán, tên món, ảnh món, giá gốc, và mã Merchant, mã quán lấy từ phía restaurant-service (không tin yêu cầu). Ảnh món lưu theo cách order-service đang làm (đường ảnh công khai của món khi món có ảnh, trống khi không có).
- **FR-207**: Sau khi lưu, giá sale, số suất, hạn mức MUST NOT có đường sửa trong tính năng này.
- **FR-208**: Merchant MUST xem được danh sách đăng ký **của chính mình** (lọc được theo phiên), kèm trạng thái, lý do từ chối nếu có, giá, số suất, hạn mức, phiên **và trạng thái của phiên**; MUST NOT thấy đăng ký của Merchant khác.
- **FR-209**: Admin MUST xem được đăng ký của một phiên ở bất kỳ trạng thái nào (lọc được theo trạng thái đăng ký) với món, quán, giá gốc, giá sale, mức giảm, số suất, hạn mức mỗi khách, người duyệt và lý do nếu có, **kèm trạng thái của phiên**.
- **FR-210**: Admin MUST duyệt hoặc từ chối được đăng ký **chỉ khi** đăng ký đang `PENDING` **và** phiên đang `SCHEDULED`. Từ chối MUST kèm lý do (1–500 ký tự); duyệt và từ chối MUST ghi người xử lý và thời điểm.
- **FR-211**: Duyệt và từ chối MUST dùng cập nhật có điều kiện (theo trạng thái và số phiên bản): hai Admin xử lý cùng đăng ký thì đúng một thắng, người còn lại nhận lỗi "đã được xử lý", không ghi đè kết quả.
- **FR-212**: Tính năng này MUST NOT có luồng gỡ món đã duyệt khỏi phiên (UC35.3) hay luồng đăng ký lại sau khi bị từ chối: `REJECTED` là trạng thái cuối, không có đường sang trạng thái khác.
- **FR-213**: Việc kiểm tra khi đăng ký (FR-202) MUST NOT xét `available` của món hay `operatingStatus` của quán: món báo hết hoặc quán `PAUSED` vẫn đăng ký được.
- **FR-214**: Đăng ký còn `PENDING` khi phiên mở, kết thúc hoặc bị hủy MUST giữ nguyên `PENDING` (không tự đổi trạng thái, không xóa, không ẩn khỏi danh sách của Admin và Merchant); chỉ không còn duyệt hay từ chối được (FR-210).

**P3 – Nạp suất, mở và đóng phiên, khách xem (UC39, UC39.1, UC05)**

- **FR-301**: flashsale-service MUST có bộ lập lịch chạy định kỳ (nhịp từ cấu hình), tách khỏi luồng xử lý yêu cầu, bật tắt được bằng cấu hình (test tắt và gọi phương thức "chạy một lượt" trực tiếp). Mọi khoảng thời gian (cửa sổ nạp trước giờ bắt đầu, nhịp quét, thời hạn sống thêm sau giờ kết thúc) và kích thước lô MUST lấy từ cấu hình, không viết cứng trong mã.
- **FR-302**: Bộ lập lịch MUST nạp vào Redis, cho phiên `SCHEDULED` còn trong cửa sổ nạp, các khóa theo thiết kế (`docs/thiet-ke-csdl.md` mục 5): `fs:session:{sessionId}`, `fs:item:{itemId}` (mã phiên, mã món, tên món, mã quán, giá sale, giá gốc, tổng số suất, hạn mức mỗi khách, trạng thái `APPROVED`), `fs:stock:{itemId}` (số suất còn lại). Chỉ đăng ký `APPROVED` còn đủ điều kiện lúc nạp (FR-312) được nạp. Mọi khóa MUST có thời hạn sống bằng giờ kết thúc cộng một ngày. Khóa `fs:buyers:{itemId}` không cần tạo (một tập rỗng chính là chưa có khóa).
- **FR-303**: Việc nạp MUST NOT ghi đè tồn kho (`fs:stock`) đã tồn tại: nạp lặp, bộ lập lịch chạy lại hoặc service khởi động lại giữa lúc phiên đang bán MUST để nguyên số suất còn lại. Số suất ban đầu = tổng số suất trừ số suất đã giữ ghi trong cơ sở dữ liệu.
- **FR-304**: Redis lỗi, hoặc restaurant-service không phản hồi (hết hạn chờ, mạch ngắt mở) trong lúc nạp, MUST khiến phiên **không** được mở và phần chưa nạp MUST được làm lại ở lượt sau: ghi cảnh báo vào nhật ký, giữ `SCHEDULED`; MUST NOT để lại trạng thái "đã mở nhưng thiếu dữ liệu Redis" cho phiên có đăng ký `APPROVED` đủ điều kiện. Phiên chỉ được mở khi lượt nạp của chính lần quét đó hoàn tất không lỗi (A10).
- **FR-305**: Đúng giờ bắt đầu, phiên `SCHEDULED` đã nạp thành công MUST chuyển `ACTIVE`; hết giờ kết thúc, phiên `ACTIVE` MUST chuyển `ENDED`. Việc mở và đóng muộn xử lý theo FR-313. Cả hai MUST dùng cập nhật có điều kiện theo trạng thái và số phiên bản; mỗi phiên chuyển đúng một lần dù có hai bản service chạy, và an toàn khi Admin sửa hoặc hủy cùng lúc (bên thua bỏ qua hoặc nhận lỗi xung đột, không lỗi hệ thống).
- **FR-306**: Mỗi phiên MUST được xử lý trong giao dịch riêng, một phiên lỗi không làm hỏng cả lượt; mỗi lượt xử lý tối đa một lô (từ cấu hình), phần còn lại để lượt sau; nhật ký mỗi lượt MUST nêu số phiên đã nạp, đã mở, đã đóng và các lỗi (mã phiên, lý do).
- **FR-307**: Thời điểm hiện tại MUST lấy từ một đồng hồ có thể thay thế trong test (không dùng `now()` của cơ sở dữ liệu cho quyết định mở, đóng, nạp), để kiểm được ngưỡng giờ chính xác (đúng ngưỡng và lệch một mili giây hai phía).
- **FR-308**: Service MUST có một đường đọc công khai, chỉ đọc, cho khách không đăng nhập: các phiên `ACTIVE` và `SCHEDULED` (sắp theo giờ bắt đầu), mỗi phiên kèm `sessionId`, tên, giờ bắt đầu, kết thúc, trạng thái, và các món `APPROVED` với `itemId`, `restaurantId`, `dishId`, tên quán, tên món, ảnh, giá gốc, giá sale, mức giảm, hạn mức mỗi khách (bốn mã để spec 014 và 016 dùng khi mua). Phiên `SCHEDULED` liệt kê các đăng ký `APPROVED` trong database; phiên `ACTIVE` chỉ liệt kê món **đã nạp vào Redis** (món bị bỏ qua lúc nạp bị ẩn) kèm số suất còn lại đọc từ Redis. Bốn mã là mã công khai, không thuộc "trường nội bộ" của FR-309.
- **FR-309**: Đường công khai MUST NOT lộ `merchantId`, người tạo, người duyệt, lý do duyệt hay hủy, số phiên bản, số suất đã giữ hay bất kỳ trường nội bộ nào; MUST NOT hiển thị đăng ký không `APPROVED` hay phiên `CANCELLED`, `ENDED`.
- **FR-310**: Số suất còn lại của phiên `ACTIVE` chỉ để tham khảo (kết quả mua chính thức thuộc spec 014); đọc MUST NOT làm thay đổi Redis.
- **FR-311**: Flashsale-service MUST NOT xóa khóa Redis khi đóng phiên và MUST NOT đối soát tồn kho (thuộc spec 015); thời hạn sống của khóa tự dọn.
- **FR-312**: Lúc nạp, với mỗi đăng ký `APPROVED`, bộ lập lịch MUST kiểm lại qua cùng lời gọi `order-lookup` (FR-202): món vẫn `APPROVED` và chưa xóa mềm, quán vẫn `APPROVED`. Không đạt thì **bỏ qua món đó**: không nạp, **không đổi** trạng thái đăng ký trong database (không ghi lý do, không đổi `version`), phiên vẫn mở với các món còn lại. Chỉ các điều kiện này được xét: `available = false` và quán `PAUSED` MUST NOT là lý do bỏ qua (FR-213). Một phiên có thể có nhiều món hơn số mã tối đa của mỗi lời gọi `order-lookup` nên việc nạp MUST chia lô theo giới hạn của đường đó.
- **FR-313**: Xử lý lỡ giờ: phiên `SCHEDULED` đã qua giờ bắt đầu nhưng chưa tới giờ kết thúc MUST được nạp và mở muộn; phiên `SCHEDULED` đã qua giờ kết thúc mà chưa từng mở MUST chuyển thẳng sang `ENDED` bằng cập nhật có điều kiện, **không nạp** Redis và **không ghi** sự kiện mở; phiên `ACTIVE` đã quá giờ kết thúc MUST đóng ở lượt quét đầu tiên bộ lập lịch chạy được. Giờ bắt đầu và kết thúc đã lưu không bị đổi.
- **FR-314**: Phiên không có đăng ký `APPROVED` nào (hoặc mọi đăng ký bị bỏ qua) MUST vẫn mở và đóng bình thường, kể cả ghi sự kiện mở; không có điều kiện "tối thiểu một món".
- **FR-315**: Khi chuyển phiên sang `ACTIVE` (kể cả mở muộn), hệ thống MUST ghi đúng một dòng `FlashSaleSessionStarted` vào bảng outbox (`outbox_events`, đã có ở `V1`) **trong cùng giao dịch** với cập nhật trạng thái: cả hai cùng thành công hoặc cùng không xảy ra. Tính năng này MUST NOT phát dòng đó lên Kafka (bộ phát thuộc spec 014); dòng giữ trạng thái chờ phát. Nội dung sự kiện được mô tả ở `contracts/flashsale-events.md` (FR-403).
- **FR-316**: Nạp bổ sung: bộ lập lịch được nạp lặp phiên `SCHEDULED` ở các lượt quét trong cửa sổ nạp cho tới khi phiên mở, và việc nạp lặp MUST theo FR-303 (không đặt lại tồn kho đã có). Sau khi phiên `ACTIVE`, bộ lập lịch MUST NOT nạp thêm món nào (A11).

**Chung**

- **FR-401**: Mọi thao tác ghi trạng thái trong phạm vi tính năng này nằm trong cùng một service và cơ sở dữ liệu của nó; tính năng MUST NOT ghi hay đọc cơ sở dữ liệu của service khác, MUST NOT có khóa ngoại giữa hai cơ sở dữ liệu, và MUST NOT phát sự kiện lên Kafka (chỉ ghi vào bảng outbox theo FR-315). Tiền là số nguyên đồng, thời gian lưu theo UTC.
- **FR-402**: Ghi thêm flashsale-service là bên gọi `GET /internal/order-lookup` vào hợp đồng `specs/008-order-service/contracts/restaurant-internal-api.md`; **không đổi** bất kỳ điều gì khác của hợp đồng cũ.
- **FR-403**: Tính năng MUST có hợp đồng API của riêng nó trong `specs/013-fs-phien/contracts/` (đường dẫn, lỗi, ví dụ), kèm `contracts/flashsale-events.md` mô tả phong bì và các trường của `FlashSaleSessionStarted` theo cách `specs/010-kafka-thanh-toan-nen/contracts/order-events.md` mô tả sự kiện của order-service, và MUST NOT làm hỏng test hiện có của các service khác.
- **FR-404**: Mọi dependency mới MUST có phiên bản tra từ nguồn chính thức (start.spring.io hoặc tài liệu chính thức) và ghi vào `docs/phien-ban-cong-nghe.md`; MUST NOT đoán.

### Key Entities

- **Phiên Flash Sale**: một khung giờ bán giảm giá do Admin tạo; có tên, giờ bắt đầu, giờ kết thúc, trạng thái (sắp diễn ra, đang diễn ra, đã kết thúc, đã hủy), lý do hủy, người tạo, số phiên bản. Hai phiên chưa hủy không chồng khung giờ.
- **Đăng ký món (suất bán)**: một món của một quán đăng ký vào một phiên; có bản chụp tên quán, tên món, ảnh, giá gốc, giá sale, tổng số suất, hạn mức mỗi khách, số suất đã giữ (luôn 0 ở tính năng này), trạng thái (chờ duyệt, được bán, bị từ chối, đã gỡ), lý do, người duyệt, thời điểm duyệt, số phiên bản. Mỗi món một lần mỗi phiên. Trạng thái "đã gỡ" có sẵn trong cấu trúc nhưng chưa có luồng tạo ra nó.
- **Dữ liệu phiên trong Redis**: thông tin phiên, thông tin từng món bán, số suất còn lại của từng món; là bản sao "nóng" nạp từ cơ sở dữ liệu trước giờ bán, có thời hạn sống đến sau giờ kết thúc một ngày. Cơ sở dữ liệu là nguồn gốc.
- **Sự kiện phiên đã mở (`FlashSaleSessionStarted`)**: một dòng trong bảng outbox của flashsale-service, ghi cùng giao dịch mở phiên, trạng thái chờ phát; ở 013 chưa có bên phát và chưa có bên nhận.
- **Món và quán (thuộc restaurant-service)**: không lưu lại ngoài bản chụp; trạng thái duyệt, chủ quán (mỗi Merchant đúng một quán), giá gốc hiện tại lấy qua lời gọi kiểm tra.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Mọi tổ hợp tạo hoặc sửa phiên cho ra khung giờ chồng một phiên chưa hủy đều bị từ chối (100%) và lỗi nêu đúng phiên bị chồng; khi hai yêu cầu chồng nhau đến cùng lúc, đúng một phiên được tạo trong mọi lần chạy lặp (kiểm 50 lần liên tiếp).
- **SC-002**: Mọi đăng ký vi phạm quy tắc (giá, số suất, hạn mức, món không hợp lệ, quán khác, trùng, phiên không còn `SCHEDULED`, restaurant-service không phản hồi) đều bị từ chối và **không để lại bản ghi nào** (đếm bản ghi trước và sau).
- **SC-003**: Khi hai Admin xử lý cùng một đăng ký đồng thời, đúng một người thành công trong mọi lần chạy lặp (kiểm 50 lần); không có đăng ký nào bị duyệt rồi bị ghi đè thành từ chối hoặc ngược lại.
- **SC-004**: Chạy bộ lập lịch nạp 20 lần liên tiếp, và mô phỏng khởi động lại giữa chừng, trên phiên mà tồn kho đã bị trừ bớt: số suất còn lại sau cùng bằng đúng số trước khi chạy (không lệch dù chỉ một suất).
- **SC-005**: Phiên chuyển sang đang diễn ra và đã kết thúc trong không quá một nhịp quét cộng 10 giây kể từ giờ quy định; đúng ngưỡng và lệch một mili giây hai phía cho kết quả đúng theo thiết kế; với hai bản service chạy song song, mỗi phiên chuyển trạng thái đúng một lần (kiểm với 20 phiên).
- **SC-006**: Khi kho tồn kho tạm thời (Redis) ngừng hoạt động qua giờ bắt đầu, phiên có đăng ký đã duyệt **không** chuyển sang đang diễn ra; khi kho đó hoạt động lại, phiên được nạp và mở ở lượt quét kế tiếp mà không cần can thiệp.
- **SC-007**: Khách không đăng nhập xem được danh sách phiên và món trong một lần gọi; quét toàn bộ phản hồi không tìm thấy mã Merchant hay trường nội bộ nào; mọi phương thức khác `GET` ở đường công khai không ghi được dữ liệu.
- **SC-008**: Bốn điểm lõi (nạp lặp không đặt lại tồn kho, mở và đóng đúng giờ, hai bản service, không chồng khung giờ) mỗi điểm có ít nhất một đột biến thủ công làm test đỏ, và có bằng chứng ghi lại.
- **SC-009**: Luồng đầy đủ chạy được từ đầu đến cuối bằng một script: Admin tạo phiên, Merchant đăng ký hai món, Admin duyệt một và từ chối một, phiên tự nạp, tự mở, khách thấy món đã duyệt với số suất còn lại, phiên tự đóng, khách không còn thấy phiên.
- **SC-010**: Với phiên có ba đăng ký `APPROVED` mà một món bị gỡ ở restaurant-service: đúng hai món được nạp, đăng ký của món thứ ba vẫn `APPROVED` trong database (so sánh trạng thái và `version` trước và sau), phiên vẫn mở, khách xem phiên `ACTIVE` thấy đúng hai món. Món báo hết hoặc quán tạm nghỉ vẫn được nạp.
- **SC-011**: Sau khi bộ lập lịch bị dừng qua giờ bắt đầu rồi chạy lại: phiên còn trong khung giờ thì mở ngay ở lượt quét đầu tiên; phiên đã qua giờ kết thúc thì thành `ENDED` ở lượt quét đầu tiên với 0 khóa Redis được nạp và 0 dòng sự kiện mở; phiên `ACTIVE` quá giờ kết thúc được đóng ở lượt quét đầu tiên.
- **SC-012**: Mỗi lần phiên chuyển sang đang diễn ra có đúng một dòng `FlashSaleSessionStarted` trong outbox (kể cả khi hai bản service chạy, kể cả mở muộn, kể cả phiên không có món); không có dòng nào cho phiên chưa mở, phiên bị hủy hoặc phiên chuyển thẳng sang `ENDED`; 0 thông điệp được gửi lên Kafka.
- **SC-013**: Sau khi phiên mở, kết thúc hoặc bị hủy, 100% đăng ký `PENDING` vẫn là `PENDING` và hiện trong danh sách của Admin và Merchant kèm trạng thái phiên.

## Assumptions

**Giả định đã dùng để viết spec (sinh viên duyệt)**

- **A1**: Tính năng là backend thuần; Admin và Merchant dùng API (Postman, script). Không có giao diện, không có thông báo, không có WebSocket (notification-service đã bỏ khỏi phạm vi).
- **A2**: Số suất ban đầu nạp vào Redis bằng tổng số suất trừ số suất đã giữ trong cơ sở dữ liệu (ở 013 số đã giữ luôn là 0); spec 014 sẽ làm số này thay đổi.
- **A3**: Hai phiên "chạm đầu mút" (kết thúc phiên này đúng giờ bắt đầu phiên kia) được phép, theo ràng buộc cơ sở dữ liệu (nửa khoảng). Phiên đã `ENDED` vẫn giữ khung giờ của nó nên không tạo được phiên mới chồng vào quá khứ của nó (giờ bắt đầu phải ở tương lai nên không xảy ra trong thực tế).
- **A4**: Ảnh món lưu theo cách order-service (008) đã làm: đường ảnh công khai tương đối của món khi `hasImage = true`, trống khi không có; vì vậy không phải bản chụp ảnh thật (món bị gỡ thì ảnh trả 404 và giao diện hiện ảnh giữ chỗ). Đường `order-lookup` hiện chỉ trả `hasImage`, không trả khóa tệp ảnh.
- **A5**: Danh sách của Admin và Merchant phân trang; kích thước trang mặc định và tối đa từ cấu hình. Không có tìm kiếm văn bản.
- **A6**: Đơn vị thời gian: mọi giờ nhận và trả theo chuẩn có múi giờ (UTC), lưu `TIMESTAMPTZ`.
- **A7**: Mỗi Merchant sở hữu đúng một quán (QĐ4, ràng buộc `uq_restaurants_owner`). Quán của đăng ký vẫn suy ra từ món (lấy qua `order-lookup`), không do Merchant gửi lên; kiểm `ownerId` của quán đó bằng `X-User-Id` (FR-202).
- **A8**: Admin duyệt không cần ghi chú; từ chối bắt buộc lý do. Không có luồng "hủy duyệt" (từ `APPROVED` quay lại `PENDING`) ở 013; việc gỡ món đã duyệt là UC35.3, thuộc Tầng 2.
- **A9**: Không có luồng đăng ký lại sau khi bị từ chối (chốt ở `docs/cat-giam-pham-vi.md` mục 5 và xác nhận ở clarify 2026-12-18, câu a); khớp với `uq_flash_sale_items_session_dish` của `V1` nên không cần migration. Chốt luôn ĐM-09 phần Flash Sale.
- **A10** *(diễn giải, cần sinh viên xem lại)*: Bộ lập lịch nạp theo từng lượt quét trong cửa sổ nạp; **lượt quét mở phiên** tự chạy lại bước nạp (an toàn vì nạp lặp không ghi đè) và chỉ chuyển `ACTIVE` khi bước nạp đó hoàn tất không lỗi Redis hay restaurant-service. Nhờ vậy "phiên chưa từng nạp" không cần cờ riêng trong database.
- **A11** *(diễn giải, cần sinh viên xem lại)*: Kiểm lại lúc nạp (FR-312) chỉ quyết định món **có được nạp hay không**; món đã nạp không bị rút khỏi Redis nếu sau đó món bị gỡ (việc gỡ giữa phiên là UC35.3, ngoài phạm vi). Món bị bỏ qua ở một lượt có thể được nạp ở lượt sau trong cửa sổ nạp nếu điều kiện đã hồi phục. Sau khi phiên `ACTIVE` không nạp thêm món nào.
- **A12** *(diễn giải, cần sinh viên xem lại)*: Sự kiện `FlashSaleSessionStarted` ghi cả khi mở muộn và khi phiên không có món; không ghi cho phiên chuyển thẳng `SCHEDULED` sang `ENDED`. Các dòng chờ phát tích lại tới khi spec 014 làm bộ phát; spec 014 quyết định cách xử lý dòng cũ (phát hay bỏ).

**Điều kiện cho plan (không tự quyết ở spec; plan phải chốt, cần thì hỏi sinh viên)**

1. **Duyệt sau khi đã nạp Redis.** Đăng ký được duyệt sau khi phiên đã nạp thì: chặn duyệt trong khoảng đó, hay nạp bổ sung riêng món vừa duyệt. Plan chọn và giải thích, kèm cách xử lý khi nạp bổ sung lỗi.
2. **Sửa hoặc hủy phiên đã nạp.** Làm mới hay xóa khóa Redis của phiên; thứ tự ghi cơ sở dữ liệu so với Redis; cách xử lý khi một trong hai bước lỗi (không để phiên `CANCELLED` còn dữ liệu Redis mà vẫn bán được ở spec 014, không để lại khóa mồ côi).
3. **Cửa sổ nạp và nhịp bộ lập lịch.** Nạp trước giờ bắt đầu bao lâu, nhịp quét bao nhiêu, kích thước lô (tất cả từ cấu hình); mối liên hệ với SC-005 (độ trễ mở phiên) và với cửa sổ cho Admin sửa phiên.
4. **Nạp không ghi đè một cách nguyên tử.** Cách bảo đảm "chỉ ghi khi chưa tồn tại" không có khoảng hở giữa kiểm và ghi (một lệnh nguyên tử hoặc script một lần gọi), kể cả khi hai bản service nạp cùng lúc, và cách phát hiện nạp dở dang (có khóa này, thiếu khóa kia).
5. **Đường công khai khi Redis lỗi.** Trả gì cho phần số suất còn lại: bỏ trường, trả `null`, hay lỗi dịch vụ tạm thời; phần còn lại của phản hồi (phiên, món, giá) vẫn đọc được từ cơ sở dữ liệu hay không. Cũng chốt cách phân biệt "món bị bỏ qua lúc nạp" (ẩn, FR-308) với "Redis đang lỗi" (không được ẩn nhầm cả phiên).
6. **Cổng, route, luật vai trò, biến môi trường.** Cổng ứng dụng và cổng quản trị của flashsale-service (**tránh 8088, 8089** và các cổng đã dùng: 8080–8087, 8090, 8091, 8761, 5434, 6380, 9094); đường dẫn cụ thể của ba nhóm đường (Admin, Merchant, công khai) bảo đảm FR-004; luật vai trò và cấu hình test Gateway tương ứng (kiểm cả tệp `application-test.yml` của Gateway có ghi đè danh sách không); tên biến môi trường; mục `flashsale-service` trong `docker-compose.yml`; dùng lại tài khoản `flashsale_svc` và `flashsale_db` đã có trong `00-create-databases.sql`.
7. **Cách kiểm thử.** Đồng hồ giả (`Clock` thay được, như `MutableClock` của 011); Testcontainers với PostgreSQL 16 và Redis 8 (phiên bản theo `docs/phien-ban-cong-nghe.md`); script `scripts/smoke-013.ps1` cho luồng chính; đột biến thủ công cho bốn điểm lõi: (i) nạp lặp không đặt lại tồn kho, (ii) mở và đóng đúng giờ, (iii) hai bản service chạy cùng lúc, (iv) không chồng khung giờ. Không làm đột biến cho CRUD thuần, cấu hình hay Gateway.
8. **Dependency mới.** OpenFeign, Resilience4j (Circuit Breaker), Spring Data Redis, Flyway, Testcontainers: lấy phiên bản và cách khai báo từ cây phụ thuộc của order-service và `docs/phien-ban-cong-nghe.md`; không thêm thư viện ngoài danh sách đó (không ShedLock, không Redisson, không Redlock).
9. **Cấu hình Circuit Breaker, hạn chờ Feign** cho lời gọi `order-lookup`: lấy cùng giá trị với order-service hay chỉnh lại, ghi lý do.
10. **Chống chạy hai bản.** Bộ lập lịch chọn phiên bằng cách an toàn khi nhiều bản (khóa dòng bỏ qua dòng đang bị khóa như bộ phát outbox của 010 và bộ hủy quá hạn của 011, hoặc cập nhật có điều kiện), không thêm thư viện khóa phân tán.

11. **Hợp đồng sự kiện `FlashSaleSessionStarted`.** Phong bì, các trường (tối thiểu mã phiên, tên, giờ bắt đầu, giờ kết thúc, thời điểm mở thật), khóa thông điệp, tên topic `flashsale-events`, `aggregate_type` và `aggregate_id` ở bảng outbox; viết ở `contracts/flashsale-events.md`. Kiểm `V1` có đủ cột cho dòng này không (ràng buộc `ck_outbox_events_status`: `PENDING`, `SENT`, `FAILED`); cần thì `V2`. Ghi rõ ở hợp đồng rằng bộ phát và bên nhận chưa có ở 013.
12. **Lô gọi `order-lookup` khi nạp.** Số mã tối đa mỗi lời gọi (31 theo hợp đồng của 008), cách chia lô cho phiên nhiều món, hạn chờ và Circuit Breaker riêng cho lời gọi của bộ lập lịch so với lời gọi khi đăng ký; bảo đảm lỗi ở một lô không để phiên mở với dữ liệu nạp dở (FR-304).

**Câu hỏi mở**: không còn. Bảy câu (a)–(g) đã chốt ở mục Clarifications. Còn lại ba cách diễn giải A10–A12 để sinh viên xem lại khi duyệt spec.
