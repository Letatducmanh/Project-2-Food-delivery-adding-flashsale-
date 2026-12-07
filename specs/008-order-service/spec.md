# Feature Specification: order-service – giỏ hàng, đặt hàng COD và vòng đời đơn

**Feature Branch**: `008-order-service`

**Created**: 2026-12-07

**Status**: Draft (đã làm rõ A6, A8, A4 ở `/speckit-clarify` 2026-12-07; sẵn sàng `/speckit-plan`)

**Input**: User description: "Tính năng 008: order-service, nền dịch vụ, giỏ hàng, đặt hàng COD và vòng đời đơn (UC13, UC14 phần COD, UC19, UC25, UC26, UC17 phần chưa thanh toán). P1: giỏ hàng, đặt hàng COD, khách xem đơn. P2: quán xem và xử lý đơn của quán mình. P3: khách hủy đơn khi quán chưa xác nhận."

Nguồn: `docs/cat-giam-pham-vi.md` mục 6 và 6A (spec 008), `docs/dac-ta-use-case-chi-tiet-p4.md` (UC13, UC14, UC17, UC19, UC25, UC26), `database/order-service/V1__init_schema.sql` (nguồn chuẩn cấu trúc bảng). Đây là spec gộp nặng nhất của backend order; implement theo Phase P1 → P2 → P3, mỗi Phase commit riêng để hết token giữa chừng vẫn còn phần P1 chạy được.

## Clarifications

### Session 2026-12-07 (mô tả đầu vào, đã chốt, không hỏi lại)

- Q: Giỏ hàng lưu gì? → A: Giỏ chỉ lưu mã món, ghi chú và số lượng (cùng quán của giỏ); **không lưu giá**. Mỗi lần khách xem giỏ, hệ thống lấy giá và tình trạng bán mới nhất của từng món.
- Q: Quy tắc giỏ? → A: Một quán mỗi giỏ; thêm món của quán khác thì hỏi xóa giỏ cũ; ghi chú tự do; số lượng 1–99; cùng món cùng ghi chú gộp dòng; tối đa 30 dòng; giỏ hết hạn sau 24 giờ.
- Q: Phương thức thanh toán ở 008? → A: Chỉ COD. Chọn VNPAY thì bị từ chối `400` kèm thông báo "chưa hỗ trợ"; VNPay làm ở spec 011.
- Q: Địa chỉ giao hàng? → A: Không có sổ địa chỉ. Khách nhập thông tin người nhận và địa chỉ ngay khi đặt; đơn lưu bản chụp các thông tin đó.
- Q: Trạng thái thanh toán của đơn COD? → A: Giữ `UNPAID` suốt 008, kể cả khi đơn hoàn tất (đồng bộ thuộc spec sau, ĐM-12).
- Q: Hạn xác nhận của quán? → A: Đơn mới lưu hạn xác nhận (Y = 7 phút, QĐ7). 008 **chỉ lưu**, không chặn quán xác nhận sau hạn và không tự hủy đơn quá hạn (bộ lập lịch thuộc spec 011).
- Q: Sự kiện? → A: Mỗi thao tác đổi trạng thái ghi một bản ghi outbox trong cùng giao dịch, nhưng **chưa phát** lên Kafka (spec 010).
- Q: Chống đặt trùng? → A: Bằng header `Idempotency-Key` trên yêu cầu đặt hàng.
- Q: Không gồm? → A: VNPay, hoàn tiền, tự hủy quá hạn, phát Kafka, sổ địa chỉ, mã giảm giá, giao diện.

### Session 2026-12-07 (`/speckit-clarify`)

- Q: Khi đặt hàng, yêu cầu có phải gửi kèm tổng tiền khách đã thấy để hệ thống phát hiện giá đổi không (A6)? → A: Có (phương án A). FR-020 thêm trường bắt buộc "tổng tiền khách đã thấy" (đồng, số nguyên). Hệ thống tính lại theo giá vừa kiểm lại; lệch thì trả `409`, không tạo đơn, kèm giá từng dòng, phí giao và tổng mới. Giao diện (009) phải gửi con số này.
- Q: Trong 008 có làm cơ chế xử lý khách đặt COD rồi không nhận hàng không (A8, ĐM-01)? → A: Không làm (phương án A), ghi vào hạn chế (Chương 6). Đơn "đang giao" chỉ có một lối ra là "hoàn tất"; không có lý do hủy, bước chuyển, bộ đếm hay quy tắc chặn khách cho trường hợp khách bùng hàng; không thêm migration cho việc này.
- Q: Chủ quán có xem được chi tiết đơn đã hoàn tất hoặc đã hủy của quán mình không (FR-040, A4)? → A: Có (phương án A). Chủ quán tra chi tiết theo mã đơn ở mọi trạng thái khi `merchant_id` của đơn = `X-User-Id`; đơn quán khác `403`. Danh sách vẫn chỉ hai nhóm: chờ xác nhận và đang xử lý; không có danh sách lịch sử của quán.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Khách chọn món vào giỏ, đặt hàng COD và xem đơn của mình (Priority: P1)

Là khách hàng đã đăng nhập, tôi thêm món của một quán vào giỏ (kèm ghi chú như "ít đá"), chỉnh số lượng hoặc ghi chú, xóa món; xem giỏ với giá hiện tại; rồi đặt hàng trả tiền khi nhận, nhập tên người nhận, số điện thoại và địa chỉ giao. Sau khi đặt, tôi xem danh sách đơn của mình và chi tiết từng đơn kèm dòng thời gian trạng thái.

Phần này cũng dựng nền của order-service (dịch vụ chạy được, đăng ký với Discovery, có route và luật vai trò ở Gateway, database tạo bằng migration từ SQL đã thiết kế).

**Why this priority**: Không có giỏ và đơn thì không có gì để quán xử lý, không có luồng nghiệp vụ khép kín (mục tiêu 1 của đồ án). Đây là phần tối thiểu còn chạy được nếu P2, P3 chưa xong.

**Independent Test**: Với một khách và một quán mẫu đang mở: thêm hai món (một món hai lần cùng ghi chú), xem giỏ thấy gộp dòng và tạm tính đúng theo giá hiện tại; đặt hàng COD kèm địa chỉ; nhận đơn ở trạng thái "chờ quán xác nhận" với tổng tiền đúng; giỏ trống; đơn xuất hiện ở đầu danh sách "Đơn của tôi"; chi tiết đơn có món, ghi chú, bản chụp địa chỉ và một mốc trên dòng thời gian.

**Acceptance Scenarios**:

*Giỏ hàng (UC13)*

1. **Given** giỏ trống, **When** khách thêm một món đang bán của quán đã duyệt đang mở, số lượng 2, ghi chú "ít đá", **Then** giỏ gắn với quán đó và có một dòng (món, "ít đá", 2); hạn giỏ đặt lại 24 giờ.
2. **Given** giỏ có dòng (món A, "ít đá", 2), **When** khách thêm món A với ghi chú "  ít đá " số lượng 1, **Then** ghi chú được chuẩn hóa và trùng nên hai dòng gộp thành (món A, "ít đá", 3); thêm món A với ghi chú "không đá" thì thành dòng riêng.
3. **Given** giỏ có dòng số lượng 98, **When** thêm cùng món cùng ghi chú số lượng 2 (tổng 100), **Then** bị từ chối, giỏ không đổi.
4. **Given** giỏ đã có 30 dòng, **When** thêm một món tạo dòng mới, **Then** bị từ chối "giỏ đã đủ 30 dòng", giỏ không đổi; thêm vào dòng đã có (gộp) vẫn được.
5. **Given** giỏ đang có món của quán X, **When** khách thêm món của quán Y mà không xác nhận thay giỏ, **Then** bị từ chối kèm thông tin quán đang có trong giỏ để giao diện hỏi khách; giỏ không đổi. **When** khách thêm lại kèm xác nhận thay giỏ, **Then** giỏ cũ bị xóa và giỏ mới chỉ có món của quán Y.
6. **Given** giỏ có một dòng, **When** khách đổi số lượng (1–99) hoặc đổi ghi chú, **Then** dòng được cập nhật; nếu ghi chú mới trùng ghi chú của một dòng khác cùng món thì hai dòng gộp lại (tổng không quá 99, quá thì từ chối và không đổi).
7. **Given** giỏ có một dòng duy nhất, **When** khách xóa dòng đó, **Then** giỏ rỗng và không còn gắn với quán nào. Khách cũng xóa được cả giỏ một lần.
8. **Given** giỏ có món, **When** khách xem giỏ, **Then** mỗi dòng có tên món, đơn giá hiện tại, thành tiền và tình trạng còn bán; giỏ có tên quán, tình trạng nhận đơn của quán, phí giao hiện tại và tạm tính chỉ tính các dòng còn bán.
9. **Given** khách không thao tác ghi lên giỏ trong 24 giờ, **When** khách mở giỏ, **Then** giỏ trống.
10. **Given** món không tồn tại, chưa duyệt, đã xóa, hết món, hoặc quán chưa duyệt hay đang tạm ngưng, **When** khách thêm món đó vào giỏ, **Then** bị từ chối với lý do tương ứng, giỏ không đổi.

*Đặt hàng COD (UC14 phần COD)*

11. **Given** giỏ hợp lệ của quán đang mở, **When** khách đặt hàng COD kèm tên người nhận, số điện thoại, địa chỉ (số nhà và đường, phường/xã, tỉnh/thành) và chỉ dẫn giao (tùy chọn), tổng tiền khách đã thấy khi xem giỏ, cùng một khóa chống trùng mới, **Then** hệ thống kiểm lại quán và món, tính tiền theo **giá vừa kiểm lại**: tạm tính = Σ(đơn giá × số lượng), phí giao = phí hiện tại của quán, giảm giá = 0, tổng = tạm tính + phí giao; tạo đơn trong một giao dịch ở trạng thái "chờ quán xác nhận" với hạn xác nhận = lúc đặt + 7 phút, trạng thái thanh toán "chưa trả"; đơn có mã hiển thị dạng `DH` + ngày + 4 số; mỗi dòng giỏ thành một dòng món kèm bản chụp tên, ảnh, đơn giá, ghi chú; dòng thời gian có mốc đầu tiên do khách tạo; ghi một sự kiện "đơn đã tạo" vào outbox (chưa phát); giỏ bị xóa; phản hồi trả chi tiết đơn.
12. **Given** khách đã đặt thành công với khóa K, **When** khách gửi lại yêu cầu đặt hàng với cùng khóa K (bấm hai lần, mạng gửi lại), **Then** không tạo đơn thứ hai; khách nhận lại đúng đơn đã tạo. Hai yêu cầu cùng khóa đến gần như cùng lúc cũng chỉ tạo **một** đơn.
13. **Given** yêu cầu đặt hàng thiếu khóa chống trùng, **When** gửi, **Then** bị từ chối `400`, không tạo đơn.
14. **Given** khách chọn VNPAY, **When** đặt hàng, **Then** bị từ chối `400` kèm thông báo "chưa hỗ trợ thanh toán VNPay", không tạo đơn, giỏ giữ nguyên.
15. **Given** giỏ trống hoặc đã hết hạn, **When** đặt hàng, **Then** bị từ chối, không tạo đơn.
16. **Given** quán đã tạm ngưng nhận đơn hoặc không còn được duyệt, **When** đặt hàng, **Then** bị từ chối "quán tạm ngưng nhận đơn", không tạo đơn, giỏ giữ nguyên.
17. **Given** một hoặc nhiều món trong giỏ đã ngừng bán, bị gỡ hoặc bị xóa, **When** đặt hàng, **Then** không tạo đơn; phản hồi nêu các dòng có vấn đề; các dòng đó bị loại khỏi giỏ (UC14 5b), các dòng còn lại giữ nguyên.
18. **Given** khách đã xem giỏ với tổng T, sau đó giá một món (hoặc phí giao) đổi, **When** khách đặt hàng gửi kèm tổng T, **Then** tổng tính lại khác T nên không tạo đơn, trả `409` kèm giá từng dòng, phí giao và tổng mới; giỏ giữ nguyên; khách xem lại rồi đặt lại với tổng mới (UC14 bước 6). Thiếu tổng tiền khách đã thấy hoặc giá trị không phải số nguyên không âm thì bị từ chối `400`.
19. **Given** dịch vụ quán không phản hồi hoặc mạch ngắt đang mở, **When** đặt hàng, **Then** nhận "chưa kiểm tra được, vui lòng thử lại", không tạo đơn, giỏ giữ nguyên.
20. **Given** thông tin người nhận sai (thiếu trường bắt buộc, quá dài, số điện thoại sai định dạng), **When** đặt hàng, **Then** bị từ chối `400` liệt kê lỗi theo từng trường, không tạo đơn.
21. **Given** ghi đơn hoặc outbox lỗi giữa chừng, **When** giao dịch hủy, **Then** không có đơn nửa chừng (không có đơn thiếu dòng món, thiếu mốc lịch sử hay thiếu bản ghi outbox) và giỏ giữ nguyên.

*Khách xem đơn (UC19, UC19.1)*

22. **Given** khách có nhiều đơn, **When** mở "Đơn của tôi", **Then** chỉ thấy đơn của chính mình, mới nhất trước, có phân trang; mỗi đơn có mã đơn, tên quán, trạng thái, tổng tiền, thời điểm đặt.
23. **Given** khách lọc theo một trạng thái, **When** xem danh sách, **Then** chỉ thấy đơn ở trạng thái đó; giá trị trạng thái không hợp lệ bị từ chối `400`.
24. **Given** một đơn của khách, **When** xem chi tiết, **Then** thấy món, số lượng, ghi chú từng món, bản chụp người nhận và địa chỉ, phương thức và trạng thái thanh toán, tạm tính, phí giao, tổng tiền, hạn xác nhận, lý do và ghi chú hủy (nếu có), và dòng thời gian trạng thái theo thứ tự thời gian.
25. **Given** đơn của khách khác, **When** khách xem chi tiết, **Then** nhận "không tìm thấy đơn", không lộ thông tin đơn.

---

### User Story 2 - Quán xem và xử lý đơn của quán mình (Priority: P2)

Là chủ quán đã đăng nhập, tôi xem danh sách đơn đang chờ tôi xác nhận (kèm thời gian còn lại trước hạn) và đơn đang xử lý của quán mình; xem chi tiết đơn (món, ghi chú từng món, địa chỉ giao, phương thức thanh toán, tổng tiền); xác nhận hoặc từ chối kèm lý do; rồi lần lượt bấm "Bắt đầu chuẩn bị", "Bắt đầu giao", "Đã giao".

**Why this priority**: Khép lại vòng đời đơn COD (đặt → quán xác nhận → chuẩn bị → giao → hoàn tất), là điều kiện demo luồng chính. Cần P1 có đơn trước.

**Independent Test**: Với một đơn COD vừa tạo ở P1: chủ quán của quán đó thấy đơn trong danh sách chờ, xác nhận, chuẩn bị, giao, đã giao; mỗi bước đơn sang đúng trạng thái kế tiếp, có thời điểm tương ứng, dòng thời gian thêm một mốc, outbox có đúng sự kiện. Chủ quán khác thao tác trên đơn đó nhận `403`.

**Acceptance Scenarios**:

1. **Given** quán có đơn ở nhiều trạng thái, **When** chủ quán mở danh sách đơn chờ xác nhận, **Then** chỉ thấy đơn "chờ quán xác nhận" của quán mình, kèm hạn xác nhận và thời gian còn lại (bằng 0 nếu đã quá hạn, vì 008 chưa tự hủy).
2. **When** chủ quán mở danh sách đơn đang xử lý, **Then** chỉ thấy đơn của quán mình ở "đã xác nhận", "đang chuẩn bị", "đang giao".
3. **Given** đơn chờ xác nhận của quán mình, **When** chủ quán xác nhận, **Then** đơn sang "đã xác nhận", ghi thời điểm xác nhận, thêm mốc lịch sử (người làm là chủ quán), ghi sự kiện "đơn đã xác nhận" vào outbox. Xác nhận sau hạn vẫn được trong 008.
4. **Given** đơn chờ xác nhận của quán mình, **When** chủ quán từ chối kèm lý do, **Then** đơn sang "đã hủy" với lý do hủy "quán từ chối", ghi chú hủy là lý do đã nhập, ghi thời điểm hủy, thêm mốc lịch sử, ghi sự kiện "đơn đã hủy" vào outbox. Từ chối không kèm lý do (trống sau khi bỏ khoảng trắng) bị từ chối `400`.
5. **Given** đơn "đã xác nhận", **When** chủ quán bấm "Bắt đầu chuẩn bị", **Then** đơn sang "đang chuẩn bị", ghi thời điểm, thêm mốc lịch sử; **không** ghi sự kiện (ĐM-03).
6. **Given** đơn "đang chuẩn bị", **When** bấm "Bắt đầu giao", **Then** đơn sang "đang giao", ghi thời điểm, thêm mốc, ghi sự kiện "đơn đang giao".
7. **Given** đơn "đang giao", **When** bấm "Đã giao", **Then** đơn sang "hoàn tất", ghi thời điểm hoàn tất, thêm mốc, ghi sự kiện "đơn đã hoàn tất"; trạng thái thanh toán vẫn "chưa trả".
8. **Given** một bước chuyển không hợp lệ (bỏ bước, lùi bước, thao tác trên đơn đã hủy hoặc đã hoàn tất, xác nhận đơn đã xác nhận), **When** chủ quán gửi, **Then** bị từ chối `409` kèm trạng thái hiện tại, đơn không đổi, không thêm mốc, không ghi outbox.
9. **Given** đơn của quán khác (ở bất kỳ trạng thái nào), **When** chủ quán xem chi tiết hoặc đổi trạng thái, **Then** nhận `403`, đơn không đổi.
10. **Given** hai thao tác gần như cùng lúc trên cùng một đơn (hai tab của quán cùng xác nhận; hoặc quán xác nhận đúng lúc khách hủy), **When** cả hai gửi, **Then** đúng một thao tác thành công, thao tác còn lại nhận `409`; đơn có đúng một mốc lịch sử và một bản ghi outbox cho bước đó.
11. **Given** đơn của quán mình đã hoàn tất hoặc đã hủy (quán từ chối, khách hủy), **When** chủ quán tra chi tiết theo mã đơn, **Then** xem được đầy đủ chi tiết kèm lý do, ghi chú hủy (nếu có) và dòng thời gian; đơn đó không xuất hiện trong hai danh sách chờ xác nhận và đang xử lý.

---

### User Story 3 - Khách hủy đơn khi quán chưa xác nhận (Priority: P3)

Là khách hàng, tôi hủy đơn của mình khi quán chưa xác nhận, có thể kèm lý do.

**Why this priority**: Hoàn thiện vòng đời đơn ở phía khách (UC17 phần chưa thanh toán). Đơn COD chưa có tiền nên hủy không cần hoàn tiền; phần hoàn tiền thuộc spec 011.

**Independent Test**: Với một đơn COD "chờ quán xác nhận": khách hủy, đơn sang "đã hủy" lý do "khách hủy", có mốc lịch sử và sự kiện trong outbox; hủy lại lần nữa hoặc hủy đơn đã xác nhận bị từ chối.

**Acceptance Scenarios**:

1. **Given** đơn của khách đang "chờ quán xác nhận", **When** khách hủy (kèm hoặc không kèm lý do), **Then** đơn sang "đã hủy" với lý do hủy "khách hủy", ghi chú hủy là lý do khách nhập (nếu có), ghi thời điểm hủy, thêm mốc lịch sử (người làm là khách), ghi sự kiện "đơn đã hủy" vào outbox.
2. **Given** quán đã xác nhận đơn (hoặc đơn ở trạng thái sau đó, hoặc đã hủy), **When** khách hủy, **Then** bị từ chối `409` "không thể hủy, quán đã xác nhận" (hoặc trạng thái hiện tại), đơn không đổi.
3. **Given** đơn của khách khác, **When** khách hủy, **Then** nhận "không tìm thấy đơn", đơn không đổi.
4. **Given** khách hủy đúng lúc quán xác nhận, **When** cả hai gửi, **Then** chỉ một bên thành công (xem US2 kịch bản 10).

---

### Edge Cases

- Ghi chú chỉ gồm khoảng trắng được coi là không có ghi chú; "ít đá" và "  ít đá  " là cùng ghi chú. Ghi chú dài quá 200 ký tự bị từ chối (theo độ dài cột ghi chú của dòng món).
- Số lượng 0, âm, 100 hoặc không phải số nguyên bị từ chối.
- Món bị ngừng bán sau khi đã vào giỏ: xem giỏ vẫn thấy dòng đó với tình trạng "không còn bán", không tính vào tạm tính; khách tự xóa, hoặc dòng bị loại khi đặt hàng thất bại vì món đó.
- Quán của giỏ tạm ngưng sau khi khách thêm món: xem giỏ vẫn được (kèm tình trạng quán), đặt hàng bị từ chối.
- Đổi ghi chú của một dòng thành trùng với dòng khác cùng món: gộp; tổng vượt 99 thì từ chối, giỏ không đổi.
- Kho giỏ hàng tạm lỗi: thao tác giỏ và đặt hàng báo lỗi tạm thời; dữ liệu giỏ đã có không bị mất hay bị ghi dở.
- Xóa giỏ lỗi sau khi đơn đã tạo: đơn vẫn hợp lệ và phản hồi vẫn thành công; giỏ cũ có thể còn đến khi khách xóa hoặc hết hạn (UC14 E4).
- Gửi lại yêu cầu đặt hàng cùng khóa chống trùng sau khi giỏ đã bị xóa: vẫn nhận lại đơn đã tạo, không báo "giỏ trống".
- Hai yêu cầu đặt hàng với **hai khóa khác nhau** đến cùng lúc từ một giỏ: là hai lần đặt riêng (xem giả định A7).
- Tổng tiền: tạm tính luôn > 0 (mỗi món giá > 0, số lượng ≥ 1); phí giao có thể bằng 0.
- Danh sách đơn khi khách chưa có đơn nào: trang rỗng, không lỗi. Số trang hoặc kích thước trang ngoài khoảng: `400`.
- Mã đơn không tồn tại: "không tìm thấy đơn".
- Người dùng không có vai trò phù hợp (chủ quán gọi đường giỏ hàng, khách gọi đường của quán, chưa đăng nhập): Gateway chặn trước khi tới order-service.
- Chủ quán có tài khoản nhưng chưa có quán, hoặc quán chưa có đơn: danh sách rỗng.
- Đường đọc nội bộ của restaurant-service bị gọi từ ngoài qua Gateway: bị chặn (xem điều kiện cho plan P1).

## Requirements *(mandatory)*

### Functional Requirements

**Nền dịch vụ (P1)**

- **FR-001**: Hệ thống MUST có dịch vụ `order-service` chạy được độc lập, đăng ký với Discovery, có database riêng `order_db` do migration tạo từ `database/order-service/V1__init_schema.sql` đúng như đã thiết kế (không thiết kế lại; thay đổi cấu trúc, nếu plan chứng minh cần, là migration mới).
- **FR-002**: Gateway MUST định tuyến các đường của order-service và áp luật vai trò: đường giỏ hàng, đặt hàng, xem và hủy đơn của khách chỉ cho vai trò khách hàng; đường xử lý đơn của quán chỉ cho vai trò chủ quán. order-service MUST lấy danh tính từ `X-User-Id`, `X-User-Roles`, không tự giải mã JWT.
- **FR-003**: order-service MUST đọc thông tin quán và món của restaurant-service qua một lời gọi đọc đồng bộ có ngắt mạch (Circuit Breaker) và giới hạn đồng thời (Bulkhead); khi restaurant-service lỗi, chậm quá ngưỡng hoặc mạch đang mở, thao tác cần thông tin đó MUST trả lỗi tạm thời và không đổi dữ liệu.

**Giỏ hàng (P1, UC13)**

- **FR-010**: Mỗi khách có tối đa một giỏ, gắn với tối đa một quán. Giỏ MUST chỉ lưu quán, và mỗi dòng gồm mã món, ghi chú đã chuẩn hóa, số lượng; MUST NOT lưu giá.
- **FR-011**: Ghi chú là văn bản tự do, chuẩn hóa bằng cách bỏ khoảng trắng hai đầu; rỗng sau chuẩn hóa nghĩa là không có ghi chú; tối đa 200 ký tự. Ghi chú không đổi giá.
- **FR-012**: Số lượng mỗi dòng MUST trong 1–99. Thêm cùng món cùng ghi chú (sau chuẩn hóa) MUST gộp vào dòng sẵn có; tổng vượt 99 thì từ chối và giỏ không đổi.
- **FR-013**: Giỏ MUST có tối đa 30 dòng; thao tác tạo dòng thứ 31 bị từ chối, giỏ không đổi.
- **FR-014**: Khi thêm món của quán khác quán đang có trong giỏ, hệ thống MUST từ chối và trả thông tin quán hiện tại, trừ khi yêu cầu kèm xác nhận thay giỏ; có xác nhận thì xóa giỏ cũ rồi thêm món mới trong cùng một thao tác.
- **FR-015**: Khi thêm món, hệ thống MUST kiểm món tồn tại, đã duyệt, chưa xóa, còn bán, và quán của món đã duyệt và đang nhận đơn; không đạt thì từ chối với lý do tương ứng.
- **FR-016**: Khách MUST cập nhật được số lượng hoặc ghi chú của một dòng (đổi ghi chú trùng dòng khác cùng món thì gộp, theo FR-012), xóa một dòng, và xóa cả giỏ. Xóa dòng cuối thì giỏ không còn gắn với quán nào.
- **FR-017**: Xem giỏ MUST trả giá và tình trạng **mới nhất** của từng món (tên, đơn giá, thành tiền, còn bán hay không) cùng tên quán, tình trạng nhận đơn và phí giao hiện tại của quán, và tạm tính chỉ gồm các dòng còn bán.
- **FR-018**: Mọi thao tác ghi lên giỏ MUST đặt lại hạn giỏ về 24 giờ; giỏ không có thao tác ghi trong 24 giờ thì hết hạn và được coi là trống.

**Đặt hàng COD (P1, UC14)**

- **FR-020**: Yêu cầu đặt hàng MUST gồm phương thức thanh toán, tổng tiền khách đã thấy (bắt buộc, đồng, số nguyên không âm; dùng ở FR-024), tên người nhận (bắt buộc, tối đa 100 ký tự), số điện thoại người nhận (bắt buộc, dạng `0` + 9 chữ số sau chuẩn hóa, cùng quy tắc với số điện thoại quán ở 004), số nhà và đường (bắt buộc, tối đa 255), phường/xã (bắt buộc, tối đa 100), tỉnh/thành (bắt buộc, tối đa 100), chỉ dẫn giao (tùy chọn, tối đa 255). Lỗi dữ liệu MUST trả `400` liệt kê theo trường.
- **FR-021**: Chỉ chấp nhận COD. VNPAY MUST bị từ chối `400` kèm thông báo chưa hỗ trợ; giá trị khác bị từ chối `400`.
- **FR-022**: Yêu cầu đặt hàng MUST mang header `Idempotency-Key`; thiếu hoặc rỗng thì từ chối `400`. Với cùng một khách, cùng khóa, hệ thống MUST tạo nhiều nhất một đơn, kể cả khi hai yêu cầu đến đồng thời; yêu cầu lặp lại MUST nhận lại đơn đã tạo bởi khóa đó.
- **FR-023**: Khi đặt hàng, hệ thống MUST đọc giỏ và kiểm lại qua restaurant-service: quán đã duyệt và đang nhận đơn; từng món đã duyệt, chưa xóa, còn bán; giá hiện tại của từng món; phí giao hiện tại của quán; chủ quán của quán. Giỏ trống thì từ chối.
- **FR-024**: Quán không nhận đơn MUST từ chối đặt hàng, giỏ giữ nguyên. Món không còn bán MUST làm đặt hàng thất bại, phản hồi nêu các dòng đó và các dòng đó bị loại khỏi giỏ. Tổng tính lại theo FR-025 khác tổng tiền khách đã thấy (FR-020) MUST làm đặt hàng thất bại `409`, không tạo đơn, giỏ giữ nguyên, phản hồi kèm giá từng dòng, phí giao và tổng mới. Thứ tự kiểm (quán, món, rồi tổng) do plan chốt.
- **FR-025**: Tiền MUST tính bằng đồng (số nguyên) theo giá vừa kiểm lại: thành tiền dòng = đơn giá × số lượng; tạm tính = tổng thành tiền; phí giao = phí của quán; giảm giá = 0; tổng = tạm tính + phí giao.
- **FR-026**: Hệ thống MUST tạo trong **một giao dịch**: đơn (loại thường, COD, trạng thái "chờ quán xác nhận", trạng thái thanh toán "chưa trả", hạn xác nhận = lúc tạo + Y với Y lấy từ cấu hình, mặc định 7 phút, không có hạn thanh toán; bản chụp tên quán, mã quán, mã chủ quán, người nhận và địa chỉ), các dòng món (bản chụp tên món, ảnh món, đơn giá, số lượng, ghi chú, thành tiền; mỗi dòng giỏ thành một dòng đơn), mốc lịch sử đầu tiên (từ trống sang "chờ quán xác nhận", người làm là khách) và bản ghi outbox sự kiện tạo đơn (trạng thái chờ phát). Bất kỳ phần nào lỗi thì không có gì được ghi.
- **FR-027**: Mỗi đơn MUST có mã hiển thị duy nhất dạng `DH` + `yyMMdd` + 4 chữ số đánh theo ngày (ví dụ `DH2612070001`); cách sinh do plan quyết (xem điều kiện P3).
- **FR-028**: Sau khi giao dịch tạo đơn xác nhận, hệ thống MUST xóa giỏ; xóa giỏ lỗi không làm đặt hàng thất bại.
- **FR-029**: Sự kiện trong outbox MUST mang đủ thông tin cho các spec sau (mã đơn, mã hiển thị, khách, quán, chủ quán, phương thức thanh toán, tổng tiền, trạng thái, hạn xác nhận khi có, thời điểm) và ở trạng thái chờ phát; 008 MUST NOT phát lên Kafka.

**Khách xem đơn (P1, UC19)**

- **FR-030**: Khách MUST xem được danh sách đơn của chính mình (`customer_id` = `X-User-Id`), mới nhất trước, phân trang theo quy ước của 006 (trang từ 0, kích thước 1–100, mặc định 20), lọc tùy chọn theo một trạng thái hợp lệ.
- **FR-031**: Khách MUST xem được chi tiết đơn của chính mình gồm các thông tin ở US1 kịch bản 24 và dòng thời gian trạng thái theo thứ tự thời gian. Đơn không thuộc khách MUST được trả như không tồn tại.

**Quán xử lý đơn (P2, UC25, UC26)**

- **FR-040**: Chủ quán MUST xem được danh sách đơn chờ xác nhận (kèm hạn xác nhận và thời gian còn lại, tối thiểu 0) và danh sách đơn đang xử lý ("đã xác nhận", "đang chuẩn bị", "đang giao") của các đơn có `merchant_id` = `X-User-Id`. Chủ quán MUST xem được chi tiết một đơn theo mã đơn ở **mọi trạng thái** (kể cả hoàn tất, đã hủy) khi `merchant_id` của đơn = `X-User-Id`: món, ghi chú từng món, người nhận, địa chỉ, phương thức thanh toán, tổng tiền, lý do và ghi chú hủy (nếu có), dòng thời gian.
- **FR-041**: Thao tác của chủ quán trên đơn không có `merchant_id` = `X-User-Id` MUST bị từ chối `403`, đơn không đổi.
- **FR-042**: Trạng thái đơn MUST đi theo máy trạng thái: "chờ quán xác nhận" → "đã xác nhận" → "đang chuẩn bị" → "đang giao" → "hoàn tất"; và "chờ quán xác nhận" → "đã hủy" (quán từ chối hoặc khách hủy). Không có bước hủy từ "đã xác nhận" trở đi, kể cả khi khách không nhận hàng COD (ĐM-01 không làm). Mọi bước khác (bỏ bước, lùi, từ trạng thái cuối) MUST bị từ chối `409` kèm trạng thái hiện tại.
- **FR-043**: Mọi lần đổi trạng thái MUST là cập nhật có điều kiện theo trạng thái cũ kèm khóa lạc quan `version`; khi hai thao tác tranh nhau, đúng một thao tác thành công, thao tác còn lại nhận `409` và không để lại mốc lịch sử hay outbox.
- **FR-044**: Mọi lần đổi trạng thái MUST, trong cùng giao dịch: ghi thời điểm tương ứng của đơn (xác nhận, chuẩn bị, giao, hoàn tất, hủy), thêm một mốc lịch sử (trạng thái cũ, mới, loại người làm, mã người làm, ghi chú), và ghi outbox theo bảng: xác nhận → "đơn đã xác nhận"; bắt đầu giao → "đơn đang giao"; đã giao → "đơn đã hoàn tất"; từ chối hoặc khách hủy → "đơn đã hủy"; bắt đầu chuẩn bị → không có sự kiện.
- **FR-045**: Từ chối MUST kèm lý do không rỗng (tối đa 255 ký tự); đơn sang "đã hủy" với lý do hủy `RESTAURANT_REJECTED` và ghi chú hủy là lý do đó.
- **FR-046**: Hạn xác nhận chỉ được lưu và hiển thị; 008 MUST NOT chặn xác nhận sau hạn và MUST NOT tự hủy đơn quá hạn.
- **FR-047**: Trạng thái thanh toán của đơn COD MUST giữ "chưa trả" trong mọi bước của 008.

**Khách hủy đơn (P3, UC17 phần chưa thanh toán)**

- **FR-050**: Khách MUST hủy được đơn của chính mình khi đơn đang "chờ quán xác nhận", kèm lý do tùy chọn (tối đa 255 ký tự); đơn sang "đã hủy" với lý do hủy `CUSTOMER_CANCELLED`, theo FR-043 và FR-044.
- **FR-051**: Hủy đơn ở trạng thái khác MUST bị từ chối `409` kèm trạng thái hiện tại; hủy đơn của khách khác MUST được trả như không tồn tại.

### Key Entities *(include if feature involves data)*

- **Giỏ hàng**: thuộc một khách; gắn tối đa một quán; tối đa 30 dòng; hết hạn 24 giờ sau lần ghi cuối. Không nằm trong database (kho tạm theo thiết kế).
- **Dòng giỏ**: mã món, ghi chú đã chuẩn hóa (có thể trống), số lượng 1–99; khóa nhận diện là cặp (món, ghi chú).
- **Đơn hàng** (`orders`): mã nội bộ, mã hiển thị, khách, quán (kèm tên chụp lại), chủ quán, loại (thường), phương thức (COD), trạng thái, trạng thái thanh toán, bản chụp người nhận và địa chỉ, các khoản tiền, hạn xác nhận, các thời điểm theo trạng thái, lý do và ghi chú hủy, số phiên bản.
- **Dòng món của đơn** (`order_items`): bản chụp tên, ảnh, đơn giá, số lượng, ghi chú, thành tiền; cùng món cùng ghi chú là một dòng.
- **Mốc lịch sử trạng thái** (`order_status_history`): trạng thái cũ, mới, loại người làm (khách, chủ quán; quản trị và hệ thống chưa dùng ở 008), mã người làm, ghi chú, thời điểm.
- **Sự kiện chờ phát** (`outbox_events`): loại sự kiện, đơn liên quan, nội dung, trạng thái chờ phát.
- **Thông tin quán và món đọc từ restaurant-service** (không lưu ở order-service ngoài bản chụp trong đơn): trạng thái duyệt và nhận đơn của quán, phí giao, chủ quán, tên quán; tên, ảnh, giá, trạng thái duyệt, xóa, còn bán của món.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Một đơn COD đi hết vòng đời qua API (thêm món, đặt hàng, quán xác nhận, chuẩn bị, giao, hoàn tất) và một đơn khác bị khách hủy, một đơn bị quán từ chối, đều chạy được trong một kịch bản smoke với dữ liệu mẫu.
- **SC-002**: 100% đơn tạo ra có tổng tiền = tạm tính + phí giao, tạm tính = tổng thành tiền các dòng, và giá từng dòng bằng giá của món tại lúc đặt.
- **SC-003**: Gửi cùng một yêu cầu đặt hàng với cùng khóa chống trùng 10 lần, kể cả đồng thời, tạo đúng 1 đơn.
- **SC-004**: Với mỗi cặp (trạng thái, thao tác) trong máy trạng thái, bước hợp lệ thành công và mọi bước không hợp lệ bị từ chối; có test cho từng cặp.
- **SC-005**: Hai thao tác đổi trạng thái đồng thời trên cùng một đơn luôn cho đúng một thành công; đơn không bao giờ có hai mốc lịch sử cho cùng một bước.
- **SC-006**: Không khách nào xem hay hủy được đơn của khách khác; không chủ quán nào xem hay xử lý được đơn của quán khác (test cho từng đường).
- **SC-007**: Khi restaurant-service không chạy, đặt hàng trả lỗi tạm thời trong vòng vài giây, không tạo đơn và giỏ giữ nguyên.
- **SC-008**: Mỗi lần tạo đơn và mỗi lần đổi trạng thái có sự kiện (trừ "bắt đầu chuẩn bị") để lại đúng một bản ghi outbox chờ phát; không có bản ghi nào được phát ở 008.
- **SC-009**: Các quy tắc lõi được kiểm đột biến theo `docs/cat-giam-pham-vi.md` mục 6A: gộp dòng, luật một quán, hạn giỏ, tính tiền, chống đặt trùng, giá đổi thì không tạo đơn, khách chỉ xem đơn của mình, mọi cặp chuyển trạng thái, hai thao tác đồng thời, quán khác xử lý đơn (403), hủy sau khi quán xác nhận.

## Assumptions

**Giả định đã dùng để viết spec (sinh viên duyệt; sai thì sửa ở clarify)**

- **A1**: Chỉ thao tác **ghi** lên giỏ mới đặt lại hạn 24 giờ; chỉ xem giỏ thì không gia hạn.
- **A2**: Khi thêm món, hệ thống kiểm món và quán ngay (FR-015), nên giỏ không chứa món không tồn tại hay của quán chưa duyệt tại thời điểm thêm; tình trạng có thể đổi sau đó và được phản ánh khi xem giỏ.
- **A3**: Khách xem đơn của khách khác nhận "không tìm thấy" (không lộ sự tồn tại); chủ quán thao tác trên đơn của quán khác nhận `403` như UC25 ghi. Hai cách khác nhau là cố ý.
- **A4** (đã chốt ở clarify): danh sách của quán chỉ gồm đơn chờ xác nhận và đơn đang xử lý; danh sách lịch sử đơn đã xong hoặc đã hủy của quán không thuộc 008 (gần UC28, UC37, đều đã hoãn). Chi tiết đơn thì xem được ở mọi trạng thái (FR-040).
- **A5**: Lý do khách hủy là tùy chọn; lý do quán từ chối là bắt buộc.
- **A6** (đã chốt ở clarify): yêu cầu đặt hàng mang **tổng tiền khách đã thấy** (không phải giá từng dòng); hệ thống tính lại, lệch thì từ chối `409` kèm giá mới (FR-020, FR-024).
- **A7**: Chống đặt trùng chỉ dựa vào khóa; hai lần đặt với hai khóa khác nhau là hai lần đặt riêng. Giao diện (spec 009) giữ một khóa cho một lần bấm "Xác nhận đặt hàng" và chỉ đổi khóa khi khách sửa giỏ hoặc thông tin.
- **A8** (đã chốt ở clarify): ĐM-01 (COD bùng hàng) **không làm** ở 008, ghi vào hạn chế. Đơn "đang giao" chỉ chuyển được sang "hoàn tất" (FR-042).
- **A9**: Đơn COD không bao giờ ở "chờ thanh toán" (ràng buộc `ck_orders_cod_no_prepay`); `paid_at` để trống trong 008.

**Điều kiện cho plan (không tự quyết ở spec; plan phải kiểm và chốt, cần thì hỏi sinh viên)**

- **P1. Đường đọc nội bộ ở restaurant-service.** Đường công khai của 006 không đủ cho việc kiểm tra khi đặt hàng: không có mã chủ quán (`ownerId`), không có ảnh món, và chi tiết quán đang được đệm Redis (dữ liệu có thể cũ trong khi đặt hàng cần dữ liệu mới). Cần một **đường đọc nội bộ mới** ở restaurant-service cho order-service, **đọc thẳng database**, trả đủ thông tin quán (duyệt, nhận đơn, phí giao, chủ quán, tên) và món (tên, ảnh, giá, duyệt, xóa, còn bán) cho một danh sách món. Đường này MUST bị chặn từ bên ngoài ở Gateway; hiện Gateway có route bắt-tất-cả `/api/restaurant-service/**` nên plan phải chỉ rõ cách chặn và có test định tuyến. Đây là thay đổi ở restaurant-service, nằm trong phạm vi 008. Plan cũng chốt dạng của ảnh món lưu trong bản chụp (khóa tệp hay đường ảnh công khai).
- **P2. OpenFeign và Circuit Breaker lần đầu.** order-service là service đầu tiên dùng OpenFeign, Circuit Breaker và Bulkhead. Plan MUST tra start.spring.io hoặc tài liệu chính thức để lấy tên dependency và phiên bản tương thích Spring Boot 4.x, Spring Cloud 2025.1.x, không đoán, và ghi vào `docs/phien-ban-cong-nghe.md`. Plan chốt các ngưỡng (thời gian chờ, ngưỡng mở mạch, số lời gọi đồng thời).
- **P3. Sinh mã đơn.** Dạng `DH` + `yyMMdd` + 4 số theo ngày. Plan quyết: nguồn bộ đếm (database hay Redis), ngày tính theo múi giờ nào (giờ Việt Nam hay UTC), xử lý khi vượt 9999 đơn một ngày, và bảo đảm duy nhất khi đồng thời (ràng buộc `uq_orders_code` đã có).
- **P4. Tên vai trò của khách ở Gateway.** Plan kiểm tên vai trò khách hàng mà identity-service cấp và Gateway dùng trong luật vai trò (`GatewayProperties` ghi `CUSTOMER`, `MERCHANT`, `ADMIN`; cần đối chiếu với token thật) trước khi viết luật cho đường của order-service.
- **P5. Nơi lưu khóa chống trùng.** `V1__init_schema.sql` không có cột cho `Idempotency-Key`. Plan chọn nơi lưu (ví dụ kho tạm có hạn, hoặc migration mới thêm cột hay bảng), thời gian giữ khóa, và phản hồi khi yêu cầu thứ hai đến lúc yêu cầu đầu còn đang xử lý.
- **P6. Phân trang và định dạng lỗi** theo quy ước đã có ở 004–006 (phong bì lỗi, `VALIDATION_ERROR`, mã lỗi nghiệp vụ); plan liệt kê mã lỗi mới của order-service trong hợp đồng.
- **P7. Kích thước spec.** Nếu `tasks.md` vượt khoảng 80 task, tách tại ranh P1/P2 bằng suất dự phòng (`docs/cat-giam-pham-vi.md` mục 6A nguyên tắc 4). Hết token giữa chừng thì cắt "lọc trạng thái" của danh sách đơn trước, không cắt kiểm thử.

**Phụ thuộc**

- restaurant-service (004–007) đã chạy, có dữ liệu mẫu 12 quán (10 quán đã duyệt đang mở).
- identity-service và Gateway (001–002) cấp token và header danh tính.
- Redis và PostgreSQL trong Docker Compose; thêm database `order_db`.
- Kafka **không** cần ở 008.
