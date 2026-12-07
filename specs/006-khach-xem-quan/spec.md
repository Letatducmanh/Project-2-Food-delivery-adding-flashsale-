# Feature Specification: Khách xem quán

**Feature Branch**: `006-khach-xem-quan`

**Created**: 2026-12-01

**Status**: Draft (đã làm rõ C1–C21 và 5 giả định, 2026-12-01)

**Input**: User description: "Khách xem quán (tính năng 006-khach-xem-quan) – phần đọc công khai của restaurant-service, tiếp theo 004-nha-hang và 005-thuc-don: khách (kể cả chưa đăng nhập) xem danh sách quán đã duyệt có phân trang, lọc theo loại hình và khoảng giá món, tìm quán và món bằng từ khóa không dấu, xem chi tiết quán và thực đơn theo danh mục; cache chi tiết quán và thực đơn theo Cache-Aside và xóa cache ở mọi thao tác ghi đã có làm đổi dữ liệu công khai." Phạm vi: UC01, UC02 (UC02.1, UC02.2), UC03.

## Clarifications

### Session 2026-12-01

Các điểm sinh viên đã chốt trong mô tả đầu vào (không hỏi lại):

- Q: Ai xem được? → A: Mọi người, không cần đăng nhập. Chỉ quán đã duyệt (`APPROVED`) hiển thị; quán chờ duyệt, bị từ chối hoặc không tồn tại đều trả "không tìm thấy". Món chỉ hiển thị khi đã duyệt và chưa xóa mềm.
- Q: Giờ mở cửa của quán (`open_time`, `close_time`)? → A: Không làm ở tính năng này (để sau, chốt 2026-12-01). Khách chỉ thấy tình trạng nhận đơn: đang mở hay tạm ngưng nhận đơn.
- Q: Tìm kiếm thế nào? → A: Chuẩn hóa từ khóa (chữ thường, bỏ dấu), dùng cột `search_text` và chỉ mục trigram đã có; không dùng Elasticsearch. Món cụ thể tìm bằng từ khóa, không thành loại hình quán.
- Q: Lọc theo điểm đánh giá (UC02.3)? → A: Không làm, vì chưa có đánh giá.
- Q: Danh tính và đường công khai? → A: Chỉ Gateway giải mã token; các đường mới khai trong cấu hình đường công khai của Gateway; restaurant-service không tin danh tính ngoài header do Gateway gắn. Không đổi identity-service.
- Q: Cache? → A: Theo UC03, mẫu Cache-Aside: khóa `restaurant:detail::{id}` và `restaurant:menu::{restaurantId}`, thời gian sống mặc định 10 phút; trúng thì trả ngay, trượt thì đọc cơ sở dữ liệu rồi nạp lại. Xóa cache ở mọi thao tác ghi đã có của 004 và 005 làm đổi dữ liệu công khai.
- Q: Lỗi và phân trang? → A: Lỗi theo định dạng chuẩn của restaurant-service (mã lỗi, lỗi theo trường). Phân trang theo mẫu 004 và 005 nếu không làm rõ khác.
- Q: Kiểm thử? → A: Kiểm thử tự động với PostgreSQL và Redis thật qua Testcontainers, kịch bản kiểm qua Gateway thật như 005, cập nhật hợp đồng Gateway của 001 nếu cấu hình Gateway đổi. Kịch bản kiểm tay và smoke đọc công khai dùng dữ liệu mẫu `mau.*`; smoke có ghi dữ liệu tạo quán thử riêng rồi dọn bằng `scripts/clean-test-data.ps1`.

### Session 2026-12-01 (`/speckit-clarify`)

- Q: Tính năng 006 có làm thêm ảnh quán (logo, ảnh bìa) và mô tả quán không (C1, QĐ9)? → A: Không (phương án B). Ảnh quán và mô tả quán làm ở một tính năng riêng nhỏ ("tính năng ảnh quán", chưa đặt số), đặt sau 006 và trước giao diện khách, theo Spec Kit gọn. Ở 006, danh sách và chi tiết quán chưa có ảnh quán và mô tả; phản hồi công khai phải thiết kế để sau này thêm được trường logo, ảnh bìa, mô tả mà không phá phản hồi cũ. QĐ9: đã chốt hướng này, chưa chốt chi tiết.
- Q: Khách chưa đăng nhập có được thấy số điện thoại của quán không (C19)? → A: Không (phương án B). Số điện thoại quán không công khai ở 006: không có trong danh sách, chi tiết quán, kết quả tìm kiếm hay bản đệm công khai. Sau này cần thì thêm trường mới.
- Q: Quán đã được duyệt nhưng chưa có món đã duyệt có hiện cho khách trong danh sách quán không (C2)? → A: Có (phương án A). Quán hiện như quán khác trong danh sách, tìm theo tên quán và lọc loại hình; chi tiết quán trả thực đơn rỗng, không phải lỗi. Quán không bao giờ khớp tìm theo món hay lọc khoảng giá. Sau này muốn ẩn thì thêm điều kiện vào truy vấn danh sách.
- Q: Danh sách quán mặc định xếp theo thứ tự nào, quán tạm ngưng nhận đơn đứng ở đâu (C3)? → A: Phương án A: quán đang mở trước, quán tạm ngưng nhận đơn sau; trong mỗi nhóm điểm đánh giá cao trước, rồi nhiều lượt đánh giá trước, rồi mã quán nhỏ trước (để thứ tự ổn định giữa các trang). Hạn chế chấp nhận: quán đổi tình trạng giữa hai lần chuyển trang có thể làm lặp hoặc sót một dòng.
- Q: Khi khách tìm bằng từ khóa, quán và món trả về dưới dạng nào, mỗi món kèm thông tin gì (C4)? → A: Phương án A. Hai danh sách riêng (quán và món), mỗi danh sách xếp theo độ khớp và phân trang riêng. Quán có thông tin như ở danh sách quán. Món có mã, tên, giá, ảnh món, kèm mã, tên, tình trạng nhận đơn và phí giao của quán bán món đó. Món hết có hiện trong kết quả hay không hỏi riêng ở C11.
- Q: Khi khách lọc theo khoảng giá món, hệ thống trả quán hay món, và bộ lọc này kết hợp với loại hình, từ khóa thế nào (C8)? → A: Phương án B. Cho phép nhập một đầu khoảng (chỉ giá thấp nhất hoặc chỉ giá cao nhất). Quán nằm trong khoảng khi có ít nhất một món hiển thị với giá trong khoảng. Không có từ khóa: chỉ trả danh sách quán nằm trong khoảng, xếp theo thứ tự mặc định (C3). Có từ khóa: trả hai danh sách (C4); danh sách quán gồm quán có tên khớp từ khóa và nằm trong khoảng, danh sách món chỉ gồm món khớp từ khóa có giá trong khoảng. Loại hình lọc cả hai danh sách.
- Q: Trong thực đơn khách xem, món không thuộc danh mục nào được trình bày thế nào (C10)? → A: Phương án A. Món đã duyệt không thuộc danh mục nào được trả trong một nhóm không có mã và không có tên, đứng cuối thực đơn, chỉ xuất hiện khi có món như vậy; quán không có danh mục nào thì thực đơn chỉ có nhóm này. Giao diện tự đặt nhãn cho nhóm (việc của 007).
- Q: Món hết có hiện trong thực đơn khách xem, kèm nhãn hết món không (C11, phần 1)? → A: Có (phương án A). Món hết vẫn hiện ở vị trí bình thường trong danh mục của nó, kèm trạng thái hết món; quán hết sạch món vẫn thấy đủ thực đơn. Chỗ lệch đã biết: comment của bảng `dishes` ở `database/restaurant-service/V1__init_schema.sql:247` ghi món chỉ hiển thị cho khách khi `APPROVED`, `is_available` và chưa xóa; sinh viên xác nhận giữ phương án A, `V1` không sửa.
- Q: Món đang hết có được tính vào kết quả tìm kiếm và bộ lọc khoảng giá không (C11, phần 2)? → A: Có (phương án A). Món hết xuất hiện trong danh sách món của kết quả và làm quán khớp bộ lọc khoảng giá. Mỗi món trong kết quả kèm thêm trạng thái còn món hay hết món (bổ sung cho C4).
- Q: Khi tìm hoặc lọc không có kết quả, thông báo rỗng và gợi ý bỏ bớt bộ lọc do phản hồi của service cung cấp hay do giao diện hiển thị (C20)? → A: Giao diện (phương án A). Phản hồi là thành công với danh sách rỗng và tổng số bằng 0. Thông báo rỗng và gợi ý bỏ bớt bộ lọc do giao diện khách hiển thị; kịch bản "khách thấy thông báo và gợi ý" thuộc giao diện khách, ở 006 chỉ kiểm danh sách rỗng.
- Q: Từ khóa dài bao nhiêu, trống hoặc sai độ dài thì sao (C5)? → A: Phương án A. Cắt khoảng trắng hai đầu, gộp khoảng trắng giữa. Từ khóa trống coi như không có từ khóa. Độ dài hợp lệ 2–150 ký tự; ngoài khoảng báo lỗi theo trường.
- Q: Thế nào là khớp, xếp ra sao, có tìm sai chính tả không (C6)? → A: Phương án A. Tên chứa nguyên cụm từ khóa. Xếp: trùng khít, rồi bắt đầu bằng, rồi chứa. Cùng bậc: quán theo thứ tự mặc định (C3); món của quán đang mở trước, rồi mã món nhỏ trước. Không tìm sai chính tả.
- Q: Lọc mấy loại hình, nhận diện bằng gì, giá trị lạ thì sao (C7)? → A: Phương án A. Một loại hình, bằng `slug` (đúng comment của `V1`). Không tồn tại hoặc ngừng dùng thì báo lỗi theo trường.
- Q: Thứ tự danh mục, món trong thực đơn; danh mục rỗng (C9)? → A: Phương án A. Danh mục và món theo `display_order` rồi mã. Ẩn danh mục không có món hiển thị.
- Q: Thực đơn công khai có phân trang không (C12)? → A: Không (phương án A).
- Q: Phản hồi trả đường ảnh món thế nào (C13)? → A: Phương án A. Không trả đường ảnh; giao diện ghép từ mã món theo đường ảnh công khai của 005. Ghi thêm: tính năng ảnh quán sau này cần một trường báo quán có ảnh hay không; việc mỗi yêu cầu ảnh món truy vấn cơ sở dữ liệu để plan xem xét.
- Q: Cache thêm gì ngoài chi tiết quán và thực đơn (C14a)? → A: Phương án B. Thêm cache `cuisine-types::all`, thời gian sống 24 giờ, theo UC01 bước 3. Không cache danh sách quán và kết quả tìm kiếm.
- Q: Thời gian sống cấu hình được không, "không tìm thấy" có cache không (C14b)? → A: Phương án A. Cấu hình được, chi tiết quán và thực đơn mặc định 10 phút; không cache "không tìm thấy".
- Q: Redis lỗi, chậm hoặc bản đệm hỏng khi đọc (C15a)? → A: Phương án A kèm ràng buộc. Đọc cơ sở dữ liệu, thời hạn chờ Redis 500 ms, ghi log cảnh báo; bản đệm hỏng thì xóa. Nếu thao tác đọc Redis đã lỗi hoặc quá hạn thì bỏ qua bước nạp lại bản đệm, để một lượt đọc chỉ chịu một lần chờ.
- Q: Redis lỗi khi chủ quán, Admin ghi (C15b)? → A: Phương án A. Ghi vẫn thành công; xóa bản đệm sau khi commit, lỗi thì ghi log.
- Q: Đọc chạy đồng thời với ghi có được nạp lại bản cũ không (C15c)? → A: Không (phương án A). Chặn bằng số thế hệ theo quán (`restaurant:gen::{id}`).
- Q: Đường công khai tên gì (C16a)? → A: Phương án A. `GET /restaurants`, `GET /dishes` (bắt buộc từ khóa), `GET /restaurants/{id}`, `GET /restaurants/{id}/menu`; `{id}` chỉ nhận chữ số. Chấp nhận: mã không phải số và chưa đăng nhập thì Gateway trả `401`.
- Q: Giới hạn tần suất cho khách chưa đăng nhập (C16b)? → A: Phương án A. Giữ mức chung 10 yêu cầu/giây, dồn tối đa 20, theo địa chỉ; đường ảnh vẫn không giới hạn.
- Q: Phân trang (C17)? → A: Phương án A. 20 dòng mặc định, tối đa 100, trang từ 0.
- Q: Có viết `smoke-006` không, phạm vi (C18)? → A: Có (phương án A). Chạy ở máy host và Docker: đọc trên dữ liệu mẫu, mọi thao tác ghi làm đổi dữ liệu công khai trên quán thử, ca dừng Redis bật bằng tùy chọn.
- Q: Dọn dữ liệu thử thì bản đệm xử lý thế nào (C21)? → A: Phương án A có chỉnh. Sau khi xóa thành công với `-Apply`, `scripts/clean-test-data.ps1` chỉ xóa các khóa `restaurant:detail::*`, `restaurant:menu::*` và khóa loại hình `cuisine-types::all`; không xóa `restaurant:gen::*`; không dùng `FLUSHDB`; không nối được Redis thì cảnh báo.
- Q: Quán tạm ngưng nhận đơn có trong tìm kiếm, lọc không (giả định G1)? → A: Có, kèm nhãn (xác nhận).
- Q: Hiển thị điểm đánh giá thế nào (giả định G2)? → A: Điểm và số lượt của quán; không có điểm từng món (xác nhận).
- Q: Khoảng giá có gồm hai đầu không (giả định G3)? → A: Có (xác nhận).
- Q: Người đã đăng nhập thấy gì ở đường công khai (giả định G4)? → A: Giống khách chưa đăng nhập (xác nhận).
- Q: Ngưỡng thời gian đọc (giả định G5)? → A: Dưới 1 giây trên máy phát triển với dữ liệu mẫu, khi Redis hoạt động (xác nhận).

### Session 2026-12-01 (sửa tay sau `/speckit-plan`)

- Q: Khi Redis dừng, "thao tác ghi vẫn thành công" (Story 6 kịch bản 9, SC-008) được hiểu ở mức nào? → A: Ở mức restaurant-service; qua Gateway, khi Redis dừng các đường cần đăng nhập vẫn trả `503` theo hành vi của tính năng 001.
- Q: Service khởi động lúc Redis treo (chưa từng nối được) thì lượt đọc đồng thời có được chờ nối tiếp không (research D46)? → A: Chấp nhận (phương án B), ghi thành ngoại lệ đã biết của FR-022; không làm cổng lần đầu.
- Q: Yêu cầu "lượt đọc đó chỉ chờ Redis một lần" ở Story 6 kịch bản 8 có chịu ngoại lệ của FR-022 không? → A: Có; kịch bản 8 ghi thêm "(trừ ngoại lệ ở FR-022)".

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Khách xem danh sách quán (Priority: P1)

Là khách, kể cả chưa đăng nhập, tôi mở danh sách quán và thấy các quán đã được duyệt, mỗi quán kèm tên, loại hình, điểm đánh giá, phí giao và nhãn đang mở hay tạm ngưng nhận đơn, chia trang.

**Why this priority**: Đây là cửa vào của khách. Không có danh sách thì khách không biết quán nào để xem, tìm hay lọc.

**Independent Test**: Với dữ liệu mẫu, không đăng nhập, mở danh sách: thấy các quán đã duyệt với đủ thông tin; quán tạm ngưng có nhãn tạm ngưng; quán chờ duyệt không xuất hiện ở bất kỳ trang nào.

**Acceptance Scenarios**:

1. **Given** có quán đã duyệt đang mở và quán đã duyệt tạm ngưng nhận đơn, **When** khách chưa đăng nhập mở danh sách, **Then** thấy cả hai loại, mỗi quán kèm tên, loại hình (theo thứ tự ưu tiên của quán), điểm đánh giá và số lượt đánh giá, phí giao, nhãn tình trạng nhận đơn đúng.
2. **Given** có quán chờ duyệt và quán bị từ chối, **When** khách duyệt hết mọi trang, **Then** không quán nào trong số đó xuất hiện và tổng số quán không tính chúng.
3. **Given** chưa có đánh giá nào, **When** khách xem danh sách, **Then** mỗi quán có điểm 0 và số lượt đánh giá 0, đủ để phân biệt "chưa có đánh giá" với điểm thấp.
4. **Given** số quán nhiều hơn một trang, **When** khách lần lượt xem các trang trong lúc dữ liệu không đổi, **Then** mỗi quán xuất hiện đúng một lần theo thứ tự mặc định (quán đang mở trước, quán tạm ngưng nhận đơn sau; trong mỗi nhóm điểm đánh giá cao trước, rồi nhiều lượt đánh giá trước, rồi mã quán nhỏ trước); trang vượt quá dữ liệu trả danh sách rỗng, không phải lỗi.
5. **Given** tham số phân trang không hợp lệ, **When** gửi, **Then** báo lỗi theo trường.
6. **Given** người gọi đã đăng nhập (khách hàng, chủ quán hoặc Admin), **When** mở danh sách công khai, **Then** thấy đúng những gì khách chưa đăng nhập thấy.
7. **Given** quán đã duyệt chưa có món đã duyệt, **When** khách mở danh sách, tìm theo tên quán hoặc lọc theo loại hình của quán, **Then** quán xuất hiện như quán khác; **When** khách tìm theo món hoặc lọc theo khoảng giá, **Then** quán không khớp vì món.

---

### User Story 2 - Khách xem chi tiết quán và thực đơn (Priority: P1)

Là khách, tôi chọn một quán và xem thông tin quán cùng thực đơn theo từng danh mục, mỗi món kèm giá, ảnh và trạng thái còn món hay hết món.

**Why this priority**: Đây là nơi khách quyết định đặt món. Cùng Story 1 tạo thành lát cắt tối thiểu: tìm thấy quán và xem được món.

**Independent Test**: Với dữ liệu mẫu, mở chi tiết một quán đã duyệt có đủ ca biên: chỉ thấy món đã duyệt chưa xóa, đúng danh mục, đúng giá; mở quán chờ duyệt và mã quán không tồn tại nhận cùng phản hồi "không tìm thấy".

**Acceptance Scenarios**:

1. **Given** quán đã duyệt, **When** khách mở chi tiết, **Then** thấy tên, địa chỉ, loại hình, tình trạng nhận đơn, phí giao, điểm đánh giá và số lượt; không có số điện thoại quán, chưa có ảnh quán và mô tả quán.
2. **Given** quán có món đã duyệt ở nhiều danh mục, **When** khách xem thực đơn, **Then** món được nhóm theo đúng danh mục, mỗi món kèm tên, mô tả, giá, ảnh và trạng thái còn món hay hết món; món không thuộc danh mục nào nằm ở nhóm cuối không mã, không tên; món hết vẫn hiện ở vị trí bình thường trong danh mục, kèm trạng thái hết món; thực đơn trả đủ trong một lần, không phân trang.
3. **Given** quán có món chờ duyệt, bị từ chối, đã bị gỡ và đã xóa mềm, **When** khách xem thực đơn, **Then** không món nào trong số đó xuất hiện, kể cả tên, giá, số lượng hay mã.
4. **Given** quán chờ duyệt, quán bị từ chối hoặc mã quán bằng số nhưng không tồn tại (kể cả số quá lớn), **When** khách mở chi tiết hoặc thực đơn, **Then** nhận cùng một phản hồi "không tìm thấy".
5. **Given** quán đã duyệt chưa có món đã duyệt, **When** khách mở chi tiết, **Then** thấy thông tin quán và thực đơn rỗng, không phải lỗi.
6. **Given** quán tạm ngưng nhận đơn, **When** khách mở chi tiết, **Then** vẫn xem được thông tin và thực đơn, kèm nhãn tạm ngưng nhận đơn.
7. **Given** món hiển thị trong thực đơn, **When** khách tải ảnh qua đường ảnh công khai ghép từ mã món (phản hồi không chứa đường ảnh), **Then** nhận đúng ảnh mà không cần đăng nhập.
8. **Given** quán có món đã duyệt không thuộc danh mục nào, **When** khách xem thực đơn, **Then** các món đó nằm trong một nhóm không có mã và không có tên, đứng sau mọi danh mục; quán không có danh mục nào thì thực đơn chỉ có nhóm này; không có món như vậy thì không có nhóm này.
9. **Given** mọi món hiển thị của quán đều hết, **When** khách xem thực đơn, **Then** vẫn thấy đủ danh mục và món, mỗi món kèm trạng thái hết món.
10. **Given** mã quán trên đường dẫn không phải số, **When** khách chưa đăng nhập gọi qua Gateway, **Then** nhận `401` (đường đó không công khai); **When** gọi kèm token hợp lệ hoặc gọi thẳng service, **Then** nhận cùng phản hồi "không tìm thấy" như kịch bản 4.
11. **Given** quán có nhiều danh mục và món, trong đó có danh mục không còn món hiển thị, **When** khách xem thực đơn, **Then** danh mục và món xếp theo thứ tự hiển thị rồi mã, và danh mục không có món hiển thị không xuất hiện.

---

### User Story 3 - Khách lọc quán theo loại hình (Priority: P2)

Là khách, tôi chọn một trong 12 loại hình và chỉ thấy các quán thuộc loại đó.

**Why this priority**: Ô loại hình ở trang chủ là cách thu hẹp danh sách đơn giản nhất; phụ thuộc Story 1.

**Independent Test**: Với dữ liệu mẫu, lần lượt chọn từng loại hình: kết quả đúng bằng tập quán đã duyệt có loại đó (kể cả khi là loại thứ hai).

**Acceptance Scenarios**:

1. **Given** quán có loại đã chọn ở vị trí chính hoặc phụ, **When** khách lọc theo `slug` của loại đó, **Then** quán xuất hiện đúng một lần, kèm cùng thông tin như ở danh sách.
2. **Given** loại hình chỉ có quán chờ duyệt, bị từ chối hoặc không có quán nào, **When** khách lọc, **Then** phản hồi thành công với danh sách rỗng và tổng số bằng 0.
3. **Given** giá trị loại hình sai định dạng, không tồn tại hoặc thuộc loại đã ngừng dùng, **When** gửi, **Then** báo lỗi theo trường.
4. **Given** khách vừa lấy danh sách loại hình, **When** lấy lại trong 24 giờ và danh sách không đổi, **Then** nhận đúng danh sách như trước, theo thứ tự hiển thị.

---

### User Story 4 - Khách tìm quán và món bằng từ khóa (Priority: P2)

Là khách, tôi gõ tên quán hoặc tên món, không cần dấu, và thấy các quán và món khớp.

**Why this priority**: Cách nhanh nhất để tìm món cụ thể; phụ thuộc quy tắc hiển thị của Story 1 và 2.

**Independent Test**: Có quán đã duyệt với món "Bún bò Huế": tìm "bun bo", "BUN BO", "bún bò" đều ra món đó; món chờ duyệt cùng tên không xuất hiện.

**Acceptance Scenarios**:

1. **Given** món đã duyệt tên "Bún bò Huế", **When** khách tìm "bun bo", **Then** danh sách món trong kết quả có món đó, kèm mã, tên, giá, trạng thái còn món hay hết món (ảnh món lấy theo mã món, FR-018) và mã, tên, tình trạng nhận đơn, phí giao của quán bán món; món đang hết vẫn xuất hiện, kèm trạng thái hết món.
2. **Given** quán đã duyệt có tên chứa từ khóa, **When** khách tìm (không dấu, hoa thường bất kỳ), **Then** danh sách quán trong kết quả có quán đó, kèm thông tin như ở danh sách quán.
3. **Given** từ khóa chỉ khớp món hoặc quán không được hiển thị (quán chờ duyệt, bị từ chối; món chờ duyệt, bị từ chối, đã bị gỡ, đã xóa mềm), **When** tìm, **Then** kết quả rỗng, không để lộ chúng tồn tại.
4. **Given** nhiều kết quả, **When** xem, **Then** mỗi danh sách tự xếp: tên trùng khít từ khóa trước, rồi tên bắt đầu bằng từ khóa, rồi tên chứa từ khóa; cùng bậc thì quán theo thứ tự mặc định của danh sách quán, món của quán đang mở trước rồi mã món nhỏ trước; hai danh sách chia trang riêng, chuyển trang bên này không làm đổi bên kia.
5. **Given** từ khóa không khớp gì, **When** tìm, **Then** phản hồi thành công, cả danh sách quán và danh sách món đều rỗng với tổng số bằng 0, không phải lỗi.
6. **Given** từ khóa sau khi cắt và gộp khoảng trắng còn 1 ký tự hoặc dài hơn 150 ký tự, **When** gửi, **Then** báo lỗi theo trường.
7. **Given** từ khóa trống, **When** mở danh sách quán, **Then** xử lý như không có từ khóa; **When** gọi đường tìm món không có từ khóa, **Then** báo lỗi theo trường.
8. **Given** món tên "Bún bò Huế", **When** tìm "bun hue" hoặc từ khóa gõ sai chính tả, **Then** món đó không khớp.

---

### User Story 5 - Khách lọc theo khoảng giá và kết hợp bộ lọc (Priority: P2)

Là khách, tôi lọc theo khoảng giá món, dùng cùng lúc với loại hình và từ khóa.

**Why this priority**: Thu hẹp kết quả theo ngân sách; dựa trên Story 3 và 4.

**Independent Test**: Với dữ liệu mẫu, chọn một khoảng giá không kèm từ khóa: chỉ có danh sách quán, mỗi quán có ít nhất một món hiển thị trong khoảng; thêm từ khóa thì có cả danh sách món, mọi món trong khoảng; thêm loại hình thì cả hai danh sách thỏa đồng thời mọi điều kiện.

**Acceptance Scenarios**:

1. **Given** khoảng giá hợp lệ, **When** khách lọc, **Then** chỉ giá của món đã duyệt chưa xóa được xét; giá đúng bằng một đầu khoảng được tính là nằm trong khoảng; món đang hết được tính như món còn.
2. **Given** vừa chọn loại hình, vừa nhập khoảng giá, vừa nhập từ khóa, **When** tìm, **Then** danh sách quán chỉ gồm quán thuộc loại đã chọn, tên khớp từ khóa và có ít nhất một món hiển thị trong khoảng; danh sách món chỉ gồm món khớp từ khóa, giá trong khoảng, của quán thuộc loại đã chọn.
3. **Given** giá âm, không phải số nguyên, quá lớn để xử lý, hoặc giá thấp nhất lớn hơn giá cao nhất, **When** gửi, **Then** báo lỗi theo trường, không âm thầm đổi giá trị.
4. **Given** tổ hợp bộ lọc không có kết quả, **When** tìm, **Then** phản hồi thành công, mọi danh sách được trả đều rỗng với tổng số bằng 0.
5. **Given** chỉ nhập giá thấp nhất hoặc chỉ nhập giá cao nhất, **When** lọc, **Then** chỉ đầu đã nhập được áp dụng, đầu còn lại không giới hạn.
6. **Given** lọc theo khoảng giá (có hoặc không kèm loại hình) mà không có từ khóa, **When** xem, **Then** chỉ nhận danh sách quán, xếp theo thứ tự mặc định của danh sách quán, không có danh sách món (đường tìm món đòi từ khóa).

---

### User Story 6 - Khách thấy đúng dữ liệu sau khi quán hoặc Admin thay đổi (Priority: P2)

Là khách, khi chủ quán đổi giá, đánh dấu hết món, sửa thực đơn hay thông tin quán, hoặc Admin duyệt hay gỡ món, lần xem sau của tôi phản ánh thay đổi đó, dù chi tiết quán và thực đơn được lưu đệm.

**Why this priority**: Lưu đệm mà không xóa đúng lúc làm khách thấy giá sai hoặc món vi phạm đã gỡ. Phụ thuộc Story 2.

**Independent Test**: Mở chi tiết và thực đơn một quán thử (để nạp bản đệm), thực hiện từng thao tác ghi, mở lại ngay: thấy dữ liệu mới mà không phải chờ hết thời gian sống.

**Acceptance Scenarios**:

1. **Given** thực đơn đã được lưu đệm, **When** chủ quán thêm, sửa, đổi danh mục, đổi giá, đánh dấu còn hoặc hết món, hoặc xóa món, **Then** lần đọc thực đơn kế tiếp phản ánh đúng thay đổi.
2. **Given** thực đơn đã được lưu đệm, **When** Admin duyệt, từ chối hoặc gỡ món, **Then** lần đọc kế tiếp phản ánh đúng; món bị gỡ không còn xuất hiện.
3. **Given** thực đơn đã được lưu đệm, **When** chủ quán tạo, đổi tên, sắp xếp hoặc xóa danh mục, **Then** lần đọc kế tiếp phản ánh đúng.
4. **Given** chi tiết quán đã được lưu đệm, **When** chủ quán sửa thông tin, loại hình, phí giao hoặc bật, tạm ngưng nhận đơn, **Then** lần đọc kế tiếp phản ánh đúng.
5. **Given** khách vừa nhận "không tìm thấy" cho một quán chờ duyệt, **When** Admin duyệt quán, **Then** lần đọc kế tiếp thấy quán; **When** Admin từ chối một quán chờ duyệt, **Then** quán vẫn "không tìm thấy".
6. **Given** thao tác ghi bị từ chối hoặc thất bại, **When** khách đọc lại, **Then** dữ liệu công khai không đổi.
7. **Given** bản đệm còn hạn và không có thay đổi, **When** khách đọc, **Then** nhận kết quả giống hệt lần đọc từ cơ sở dữ liệu.
8. **Given** Redis dừng hoặc không trả lời kịp, **When** khách xem chi tiết quán, thực đơn hoặc danh sách loại hình, **Then** vẫn nhận đúng dữ liệu từ cơ sở dữ liệu, không lỗi; lượt đọc đó chỉ chờ Redis một lần (trừ ngoại lệ ở FR-022) và không nạp lại bản đệm.
9. **Given** Redis dừng, **When** chủ quán hoặc Admin thực hiện thao tác ghi, **Then** thao tác thành công với phản hồi như trước; lỗi xóa bản đệm được ghi log (ở mức restaurant-service; qua Gateway, khi Redis dừng các đường cần đăng nhập vẫn trả `503` theo hành vi của tính năng 001).
10. **Given** một lượt đọc đang đọc cơ sở dữ liệu để nạp bản đệm và một thao tác ghi cùng quán hoàn tất trong lúc đó, **When** lượt đọc kết thúc, **Then** nó không nạp bản cũ vào bản đệm và lần đọc sau thấy dữ liệu mới.
11. **Given** bản đệm bị hỏng, không đọc được, **When** khách đọc, **Then** bản hỏng bị xóa và khách nhận dữ liệu đúng từ cơ sở dữ liệu.
12. **Given** quán thử còn bản đệm, **When** chạy script dọn dữ liệu thử với `-Apply`, **Then** quán và món đã dọn không còn hiện ở chi tiết, thực đơn; khóa số thế hệ, khóa thu hồi token và khóa giới hạn tần suất không bị script xóa.

---

### Edge Cases

- Từ khóa chứa ký tự có nghĩa đặc biệt trong tìm kiếm (`%`, `_`, `\`, dấu nháy) được coi là chữ thường, không gây lỗi và không khớp tất cả.
- Ký tự U+0000 trong từ khóa bị bỏ khi chuẩn hóa, trước khi đếm 2–150 ký tự. Từ khóa chỉ gồm U+0000 thành rỗng, tức không có từ khóa: danh sách quán trả bình thường, `GET /dishes` báo `400` tại `q`. Giá trị loại hình chứa U+0000 được coi là `slug` không tồn tại: `400` tại `cuisine`, kiểm trước khi đọc cơ sở dữ liệu.
- Từ khóa gõ bằng bộ gõ tổ hợp và dựng sẵn cho cùng kết quả; chữ "đ" tìm được bằng "d"; khoảng trắng hai đầu bị cắt, nhiều khoảng trắng liền nhau tính là một.
- Quán hoặc món tên rất dài (gần 150 ký tự) vẫn trả đủ, không cắt.
- Quán đã duyệt chưa có món đã duyệt: vẫn có trong danh sách, tìm theo tên và lọc loại hình; chi tiết có thực đơn rỗng; không khớp tìm theo món hay lọc khoảng giá.
- Mọi món của một danh mục đều không hiển thị được: danh mục đó không xuất hiện trong thực đơn.
- Món đã duyệt bị chủ quán sửa tên, mô tả hoặc ảnh quay về chờ duyệt nên biến mất khỏi thực đơn, tìm kiếm, lọc giá và đường ảnh công khai cho tới khi được duyệt lại.
- Giấy tờ quán được nộp hoặc duyệt không làm đổi dữ liệu công khai.
- Dữ liệu đổi giữa hai lần chuyển trang: phân trang theo vị trí có thể sót hoặc lặp một dòng (hạn chế đã biết từ 005), gồm trường hợp quán đổi tình trạng nhận đơn giữa hai lần chuyển trang.
- Redis lỗi, chậm hoặc chứa bản đệm không đọc được: khách đọc từ cơ sở dữ liệu (FR-022); trong mọi trường hợp khách không được thấy dữ liệu của quán chưa duyệt. Khi Redis dừng, Gateway làm đường công khai chậm thêm khoảng 0,5 giây và không giới hạn tần suất (hành vi có từ 001).
- Thao tác ghi và lượt đọc cùng quán chạy đồng thời: khi Redis hoạt động, lượt đọc không được nạp bản cũ (FR-022a).
- Làm mất hiệu lực bản đệm thất bại sau khi ghi (Redis lỗi): bản cũ có thể còn tới hết thời gian sống sau khi Redis chạy lại, vì Redis của dự án lưu dữ liệu xuống đĩa; món vừa bị gỡ có thể còn trong thực đơn tối đa 10 phút (thời gian sống mặc định), ảnh của món mất sau tối đa 60 giây.
- Dữ liệu thử bị dọn thẳng trong cơ sở dữ liệu (không qua service): script dọn tự xóa bản đệm (FR-027); dọn bằng cách khác thì bản đệm còn tới hết thời gian sống.
- Phương thức khác đọc gửi tới đường công khai bị từ chối; đường công khai mới không được mở nhầm đường của chủ quán (`/restaurants/me`) hay của Admin.
- Request công khai kèm token sai, hết hạn hoặc header danh tính giả vẫn được phục vụ như khách chưa đăng nhập.

## Requirements *(mandatory)*

### Functional Requirements

**Quy tắc hiển thị và quyền**

- **FR-001**: Hệ thống MUST cho mọi người đọc danh sách quán, tìm kiếm, lọc, chi tiết quán và thực đơn mà không cần đăng nhập, và MUST NOT đổi dữ liệu nghiệp vụ khi đọc.
- **FR-002**: Chỉ quán đã duyệt (`APPROVED`) MUST được hiển thị. Quán chờ duyệt, bị từ chối hoặc mã bằng số nhưng không tồn tại MUST cho cùng một phản hồi "không tìm thấy" ở chi tiết và thực đơn; quán chưa duyệt MUST NOT xuất hiện hay được đếm trong danh sách, tìm kiếm, lọc. Mã không phải số xử lý theo FR-023 (chưa đăng nhập: `401` ở Gateway; còn lại: "không tìm thấy").
- **FR-003**: Chỉ món đã duyệt, chưa xóa mềm, thuộc quán đã duyệt MUST được hiển thị. Món khác MUST NOT xuất hiện, được đếm, làm quán khớp từ khóa hay khoảng giá, hoặc lộ sự tồn tại theo bất kỳ cách nào.
- **FR-004**: Phản hồi công khai MUST chỉ chứa thông tin dành cho khách; MUST NOT chứa mã chủ quán, giấy tờ, lý do từ chối hoặc gỡ, người và thời điểm kiểm duyệt, trạng thái duyệt, số phiên bản hay đường dẫn tệp nội bộ. Số điện thoại quán MUST NOT có trong danh sách, chi tiết quán, kết quả tìm kiếm, lọc hay bản đệm công khai; sau này cần thì thêm trường mới (FR-006a).
- **FR-005**: Phản hồi công khai MUST giống nhau với mọi người gọi, không phụ thuộc đăng nhập hay vai trò. restaurant-service MUST NOT giải mã token và MUST NOT tin danh tính ngoài header do Gateway gắn.

**Danh sách quán (UC01)**

- **FR-006**: Hệ thống MUST trả danh sách quán đã duyệt, gồm cả quán đang mở và quán tạm ngưng nhận đơn, mỗi quán kèm mã, tên, loại hình (theo thứ tự chính, phụ), điểm đánh giá trung bình, số lượt đánh giá, phí giao (đồng) và tình trạng nhận đơn. Ảnh quán (logo, ảnh bìa) và mô tả quán không thuộc 006: đó là việc của tính năng ảnh quán (FR-006a). Quán đã duyệt chưa có món đã duyệt MUST vẫn có trong danh sách, tìm theo tên quán và lọc loại hình như quán khác; chi tiết quán đó MUST trả thực đơn rỗng, không phải lỗi; quán đó MUST NOT khớp tìm theo món hay lọc khoảng giá.
- **FR-006a**: Ở 006, danh sách và chi tiết quán MUST NOT yêu cầu chủ quán nhập ảnh quán hay mô tả quán, và chưa trả các thông tin này. Phản hồi công khai của quán MUST được thiết kế để tính năng ảnh quán thêm được trường logo, ảnh bìa, mô tả mà không phá phản hồi cũ: chỉ thêm trường mới, không đổi tên, kiểu hay ý nghĩa của trường đã có. Tính năng ảnh quán cần thêm một trường báo quán có ảnh hay không, vì quán có thể không có ảnh.
- **FR-007**: Danh sách quán MUST xếp mặc định: quán đang mở trước, quán tạm ngưng nhận đơn sau; trong mỗi nhóm điểm đánh giá cao trước, rồi nhiều lượt đánh giá trước, rồi mã quán nhỏ trước. Khi dữ liệu không đổi, thứ tự MUST giống nhau giữa các lần đọc và các trang MUST NOT trùng hay sót quán.
- **FR-008**: Danh sách quán và danh sách món trong kết quả tìm kiếm, lọc MUST phân trang: mặc định 20 dòng mỗi trang, tối đa 100, trang bắt đầu từ 0; tham số không hợp lệ bị báo lỗi theo trường; trang vượt quá dữ liệu trả rỗng.
- **FR-009**: Khách MUST lấy được 12 loại hình để chọn lọc (danh sách loại hình công khai đã có từ 004), mỗi loại kèm `slug` dùng cho bộ lọc.

**Tìm kiếm và lọc (UC02, UC02.1, UC02.2)**

- **FR-010**: Hệ thống MUST tìm quán theo tên quán và món theo tên món; từ khóa và tên MUST được so sau khi chuẩn hóa chữ thường, bỏ dấu ("bun bo" khớp "Bún bò Huế"). Kết quả MUST gồm hai danh sách riêng: quán (thông tin như ở danh sách quán, FR-006) và món (mã, tên, giá, trạng thái còn món hay hết món, kèm mã, tên, tình trạng nhận đơn và phí giao của quán bán món đó; ảnh món theo FR-018). Món đang hết MUST vẫn xuất hiện trong kết quả. Tên khớp khi chứa nguyên cụm từ khóa; MUST NOT tìm gần đúng hay sai chính tả. Ký tự đặc biệt trong từ khóa MUST được so như chữ thường.
- **FR-010a**: Từ khóa MUST được cắt khoảng trắng hai đầu và gộp khoảng trắng giữa trước khi kiểm. Từ khóa trống coi như không có từ khóa. Độ dài hợp lệ 2–150 ký tự; ngoài khoảng MUST báo lỗi theo trường. Đường tìm món MUST đòi từ khóa.
- **FR-011**: Mỗi danh sách trong kết quả tìm kiếm MUST xếp: tên trùng khít từ khóa (sau chuẩn hóa), rồi tên bắt đầu bằng từ khóa, rồi tên chứa từ khóa. Cùng bậc: quán theo FR-007; món của quán đang mở trước, rồi mã món nhỏ trước. Món còn hay hết không đổi thứ tự. Hai danh sách phân trang riêng (FR-008).
- **FR-012**: Khách MUST lọc được theo loại hình quán; quán khớp khi loại đã chọn là loại chính hoặc phụ của quán. Bộ lọc loại hình MUST áp cho cả danh sách quán và danh sách món (món chỉ lấy từ quán khớp loại). Mỗi lần chỉ lọc một loại hình, nhận diện bằng `slug`; giá trị không tồn tại hoặc thuộc loại ngừng dùng MUST báo lỗi theo trường. Quán tạm ngưng nhận đơn MUST vẫn có trong tìm kiếm và lọc, kèm tình trạng nhận đơn.
- **FR-013**: Khách MUST lọc được theo khoảng giá món (số nguyên đồng, gồm cả hai đầu), được nhập một đầu hoặc cả hai đầu, chỉ xét món thỏa FR-003. Quán nằm trong khoảng khi có ít nhất một món như vậy với giá trong khoảng. Món đang hết MUST được tính như món còn: xuất hiện trong danh sách món và làm quán nằm trong khoảng. Giá trị sai hoặc khoảng ngược MUST bị báo lỗi theo trường.
- **FR-014**: Loại hình, khoảng giá và từ khóa MUST kết hợp được; kết quả MUST thỏa đồng thời mọi điều kiện đã chọn. Không có từ khóa: MUST chỉ có danh sách quán (kể cả khi lọc khoảng giá), xếp theo FR-007. Có từ khóa: khách MUST lấy được hai danh sách (FR-010, qua đường danh sách quán và đường tìm món ở FR-023); danh sách quán gồm quán có tên khớp từ khóa và thỏa loại hình, khoảng giá; danh sách món gồm món khớp từ khóa, giá trong khoảng, của quán thỏa loại hình.
- **FR-015**: Không có kết quả MUST là phản hồi thành công với danh sách rỗng và tổng số bằng 0. Phản hồi MUST NOT chứa câu thông báo hay gợi ý của giao diện; thông báo rỗng và gợi ý bỏ bớt bộ lọc là việc của giao diện khách.

**Chi tiết quán và thực đơn (UC03)**

- **FR-016**: Hệ thống MUST trả chi tiết một quán đã duyệt: tên, địa chỉ, loại hình, tình trạng nhận đơn, phí giao, điểm đánh giá và số lượt. MUST NOT trả số điện thoại quán (FR-004), giờ mở, giờ đóng cửa; ảnh quán và mô tả quán theo FR-006a.
- **FR-017**: Hệ thống MUST trả thực đơn của quán theo từng danh mục của quán, mỗi món kèm mã, tên, mô tả, giá và trạng thái còn món hay hết món (ảnh theo FR-018). Món hết MUST vẫn hiện ở vị trí bình thường trong danh mục của nó kèm trạng thái hết món, kể cả khi mọi món của quán đều hết. Danh mục và món MUST xếp theo thứ tự hiển thị (`display_order`) rồi mã. Danh mục không có món hiển thị MUST NOT xuất hiện. Thực đơn MUST trả đủ, không phân trang.
- **FR-017a**: Món hiển thị không thuộc danh mục nào MUST được trả trong đúng một nhóm không có mã và không có tên, đứng cuối thực đơn; nhóm này MUST chỉ xuất hiện khi có món như vậy; quán không có danh mục nào thì thực đơn chỉ có nhóm này. Service MUST NOT đặt tên cho nhóm (nhãn hiển thị là việc của giao diện khách).
- **FR-018**: Khách MUST xem được ảnh của mọi món hiển thị mà không cần đăng nhập, qua đường ảnh công khai của 005 ghép từ mã món. Phản hồi công khai MUST NOT chứa đường ảnh; hợp đồng ảnh của 005 không đổi.

**Lưu đệm**

- **FR-019**: Chi tiết quán và thực đơn MUST được đọc theo mẫu Cache-Aside với khóa `restaurant:detail::{id}` và `restaurant:menu::{restaurantId}`: trúng thì trả ngay, trượt thì đọc cơ sở dữ liệu rồi nạp lại. Thời gian sống MUST cấu hình được, mặc định 10 phút. Kết quả "không tìm thấy" MUST NOT được cache. Kết quả từ bản đệm MUST giống kết quả đọc cơ sở dữ liệu. Danh sách quán và kết quả tìm kiếm MUST NOT được cache.
- **FR-019a**: Danh sách loại hình công khai MUST được cache theo cùng mẫu với khóa `cuisine-types::all`, thời gian sống cấu hình được, mặc định 24 giờ (UC01 bước 3). Phản hồi MUST không đổi so với 004.
- **FR-020**: Mỗi thao tác ghi sau, khi thành công, MUST làm mất hiệu lực bản đệm liên quan sau khi dữ liệu đã commit và trước khi trả phản hồi, sao cho khi Redis hoạt động, lần đọc bắt đầu sau phản hồi thấy dữ liệu mới:
  - của chủ quán: thêm món, sửa món (tên, mô tả, ảnh), đổi danh mục món, đổi giá, đánh dấu còn hoặc hết món, xóa món; tạo, đổi tên, sắp xếp, xóa danh mục; sửa thông tin quán (gồm loại hình, phí giao); bật hoặc tạm ngưng nhận đơn;
  - của Admin: duyệt, từ chối, gỡ món; duyệt hoặc từ chối quán.
- **FR-021**: Bản đệm MUST chỉ bị làm mất hiệu lực theo thay đổi đã thật sự được lưu; thao tác bị từ chối hoặc rollback MUST NOT làm dữ liệu công khai đổi. Việc thêm lưu đệm MUST NOT đổi quy tắc, phản hồi hay mã lỗi của các thao tác 004 và 005. Redis lỗi hoặc chậm khi ghi MUST NOT làm thao tác ghi thất bại; lỗi khi làm mất hiệu lực bản đệm MUST được ghi log. Ngoại lệ và ranh giới theo D43: đổi tên danh mục thành tên y hệt và sắp xếp lại đúng thứ tự cũ vẫn làm mất hiệu lực bản đệm vì không so sánh trước khi lưu, còn các nhánh trả sớm "không đổi gì" (món `UNCHANGED`, đặt đúng tình trạng nhận đơn đang có) không làm mất hiệu lực bản đệm.
- **FR-022**: Khi đọc mà Redis lỗi hoặc không trả lời trong 500 ms, hệ thống MUST đọc cơ sở dữ liệu, trả kết quả bình thường và ghi log cảnh báo. Nếu thao tác đọc Redis đã lỗi hoặc quá hạn, lượt đọc đó MUST bỏ qua bước nạp lại bản đệm, để một lượt đọc chỉ chịu một lần chờ. Bản đệm không đọc được MUST bị xóa và dữ liệu được đọc lại từ cơ sở dữ liệu. **Ngoại lệ đã biết** (chấp nhận): khi service khởi động lúc Redis treo (chưa từng nối được), các lượt đọc đồng thời có thể chờ nối tiếp.
- **FR-022a**: Khi Redis hoạt động, lượt đọc chạy đồng thời với thao tác ghi MUST NOT nạp bản cũ vào bản đệm chi tiết quán hay thực đơn. Cơ chế: số thế hệ theo quán (khóa `restaurant:gen::{id}`) tăng ở mỗi thao tác ghi của FR-020; lượt đọc chỉ nạp bản đệm khi số này không đổi từ trước lúc nó đọc cơ sở dữ liệu, và việc kiểm cùng nạp là một thao tác nguyên tử.

**Gateway, lỗi và kiểm thử**

- **FR-023**: Bốn đường đọc mới, dưới tiền tố `/api/restaurant-service`, là `GET /restaurants` (danh sách và lọc quán, tìm theo tên quán), `GET /dishes` (tìm món, bắt buộc từ khóa), `GET /restaurants/{id}` (chi tiết) và `GET /restaurants/{id}/menu` (thực đơn). Gateway MUST được cấu hình tối thiểu để bốn đường này công khai, khớp chính xác, `{id}` chỉ nhận chữ số; MUST NOT mở thêm đường của chủ quán, của Admin hay đường ghi. Mã không phải số không khớp đường công khai: chưa đăng nhập nhận `401` ở Gateway; có token hợp lệ hoặc gọi thẳng service nhận "không tìm thấy". Hợp đồng Gateway của tính năng 001 MUST được cập nhật.
- **FR-023a**: Bốn đường mới MUST chịu giới hạn tần suất chung hiện có (10 yêu cầu/giây, dồn tối đa 20, theo địa chỉ ở đường công khai); đường ảnh món công khai giữ nguyên, không giới hạn.
- **FR-024**: Lỗi MUST theo định dạng chuẩn của restaurant-service (`code`, `message`, `timestamp`, `traceId`, danh sách lỗi theo trường), thông báo bằng tiếng Việt.
- **FR-025**: Tính năng MUST dùng cấu trúc dữ liệu đã có của `restaurant_db` (`V1`, `V3`; loại hình nạp ở `V2`), MUST NOT sửa migration đã có, MUST NOT đọc cơ sở dữ liệu của service khác; thay đổi cấu trúc nếu cần là migration mới.
- **FR-026**: Kiểm thử MUST gồm kiểm thử tự động với PostgreSQL và Redis thật qua Testcontainers và kịch bản `smoke-006` qua Gateway thật, chạy ở máy host và Docker: phần đọc dùng dữ liệu mẫu; mọi thao tác ghi ở FR-020 chạy trên quán thử riêng (dọn bằng `scripts/clean-test-data.ps1`); ca dừng Redis bật bằng tùy chọn.
- **FR-027**: `scripts/clean-test-data.ps1` MUST, sau khi xóa thành công với `-Apply`, xóa các khóa Redis `restaurant:detail::*`, `restaurant:menu::*` và `cuisine-types::all`; MUST NOT xóa khóa `restaurant:gen::*` hay khóa khác; MUST NOT dùng `FLUSHDB`; không nối được Redis thì MUST cảnh báo.

### Key Entities

- **Quán (nhà hàng)**: tên, địa chỉ, số điện thoại (không công khai), phí giao, trạng thái duyệt, tình trạng nhận đơn, điểm đánh giá và số lượt; 1–2 loại hình. Chỉ quán đã duyệt là công khai.
- **Loại hình quán**: danh sách cố định 12 loại, dùng để lọc.
- **Danh mục món**: thuộc một quán, có tên và thứ tự hiển thị.
- **Món ăn**: thuộc một quán, tùy chọn một danh mục; tên, mô tả, giá, ảnh, còn hoặc hết món. Công khai khi đã duyệt và chưa xóa mềm.
- **Bản đệm**: bản sao tạm của chi tiết quán, thực đơn hoặc danh sách loại hình, có thời gian sống; chi tiết quán và thực đơn bị làm mất hiệu lực khi dữ liệu công khai đổi.
- **Số thế hệ của quán**: con số lưu cạnh bản đệm, tăng mỗi khi dữ liệu công khai của quán đổi, dùng để chặn việc nạp bản đệm cũ.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Khách chưa đăng nhập đi từ danh sách quán tới thực đơn của một quán mà không gặp yêu cầu đăng nhập nào.
- **SC-002**: Với dữ liệu mẫu, trên máy phát triển và khi Redis hoạt động, mỗi lượt xem danh sách, tìm kiếm, lọc, chi tiết quán và thực đơn trả kết quả dưới 1 giây.
- **SC-003**: Không phản hồi công khai nào chứa số điện thoại quán; 100% quán chưa duyệt và 100% món chờ duyệt, bị từ chối, đã bị gỡ, đã xóa mềm trong dữ liệu mẫu không xuất hiện ở bất kỳ danh sách, trang, kết quả tìm kiếm, kết quả lọc, chi tiết hay thực đơn nào.
- **SC-004**: 100% từ khóa thử gõ không dấu, có dấu, chữ hoa hoặc chữ thường của cùng một tên cho cùng tập kết quả.
- **SC-005**: 100% kết quả khi kết hợp bộ lọc thỏa đồng thời mọi điều kiện đã chọn, và không quán hay món thỏa điều kiện nào bị thiếu.
- **SC-006**: Khi Redis hoạt động, 100% loại thao tác ghi liệt kê ở FR-020 được phản ánh ở lần đọc kế tiếp, không phải chờ hết thời gian sống, kể cả khi có lượt đọc chạy đồng thời.
- **SC-007**: Mọi Acceptance Scenario được bao phủ bằng kiểm thử tự động, kịch bản qua Gateway hoặc bước kiểm tay có ghi kết quả vào `specs/006-khach-xem-quan/ket-qua-smoke.md` (ngày, lệnh đã dùng, kết quả); tất cả đều đạt.
- **SC-008**: Khi Redis dừng, 100% lượt xem chi tiết quán, thực đơn, loại hình trả đúng dữ liệu và 100% thao tác ghi hợp lệ vẫn thành công (ở mức restaurant-service; qua Gateway, khi Redis dừng các đường cần đăng nhập vẫn trả `503` theo hành vi của tính năng 001).

## Assumptions

- **Phụ thuộc đã có**: tính năng 001 (Gateway), 004 (hồ sơ và kiểm duyệt quán, loại hình), 005 (thực đơn, kiểm duyệt món, ảnh món công khai), Redis trong hạ tầng Docker. restaurant-service hiện chưa dùng Redis; tính năng này thêm việc đó.
- **Quán đã duyệt không quay lại trạng thái chưa duyệt** ở 004, nên từ chối quán chỉ xảy ra với quán chưa từng công khai.
- **Loại hình quán** chưa có thao tác ghi (UC33 chưa làm); đổi danh sách bằng migration thì bản đệm `cuisine-types::all` có thể cũ tới 24 giờ.
- **Điểm để plan xem xét**: mỗi yêu cầu ảnh món truy vấn cơ sở dữ liệu; thực đơn không phân trang và đường ảnh không giới hạn tần suất, nên một lượt xem thực đơn N món sinh N truy vấn ảnh. Bản đệm thực đơn không giảm tải này.
- **Chỗ lệch với comment của `V1`**: comment của bảng `dishes` (`V1__init_schema.sql:247`) ghi món chỉ hiển thị cho khách khi `APPROVED`, `is_available` và chưa xóa. 006 theo quyết định đã chốt (C11), UC02, UC03: món hết vẫn hiển thị kèm trạng thái. Comment không phải ràng buộc dữ liệu; `V1` không sửa.
- **Thông báo rỗng và gợi ý bỏ bớt bộ lọc** (mô tả đầu vào, UC02): kịch bản "khách thấy thông báo và gợi ý" thuộc giao diện khách; ở 006 chỉ kiểm danh sách rỗng và tổng số bằng 0.
- **Ẩn quán chưa có món** (nếu sau này muốn) là thêm điều kiện vào truy vấn danh sách; 006 không làm.
- **Điểm đánh giá** chỉ hiển thị điểm và số lượt đang lưu của quán (hiện đều là 0 với 0 lượt); không hiển thị điểm từng món.
- **Dữ liệu mẫu**: `scripts/seed-sample-data.ps1` (mục 15 của `docs/tien-do-thiet-ke-csdl.md`): 12 quán (10 đã duyệt đang mở, 1 đã duyệt tạm ngưng, 1 chờ duyệt), 116 dòng món (100 đã duyệt) và các ca biên; ảnh món là ảnh giữ chỗ; chưa có đánh giá. Chưa có quán bị từ chối trong dữ liệu mẫu, ca này kiểm bằng quán thử.
- **Ngoại phạm vi (đã chốt)**: giỏ hàng và đặt hàng (UC13, UC14, gồm nút "Thêm vào giỏ" ở UC03); đánh giá (UC04, UC20, UC29, UC36); phiên Flash Sale (UC05); lọc theo điểm đánh giá (UC02.3); lọc theo khoảng cách, định vị; gợi ý bằng AI; quản lý loại hình qua giao diện (UC33); giấy tờ món (UC24.5); giờ mở cửa; ảnh quán (logo, ảnh bìa) và mô tả quán, gồm đường để chủ quán nhập (tính năng ảnh quán, sau 006 và trước giao diện khách); job phát outbox lên Kafka; thông báo; giao diện frontend; mọi thay đổi ở identity-service; hồ sơ nhà hàng và thực đơn phía chủ quán, Admin (đã xong ở 004, 005, chỉ thêm việc làm mất hiệu lực bản đệm).
