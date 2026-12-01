# Feature Specification: Thực đơn và kiểm duyệt món

**Feature Branch**: `005-thuc-don`

**Created**: 2026-11-25

**Status**: Đã cài đặt (cập nhật 2026-12-01 sau `/speckit-converge` vòng 1)

**Input**: User description: "Thực đơn và kiểm duyệt món (tính năng 005-thuc-don) – phần thực đơn của restaurant-service, tiếp theo 004-nha-hang: chủ nhà hàng có quán đã duyệt quản lý danh mục món, thêm món (tên, mô tả, giá, danh mục, ảnh, tùy chọn giấy tờ), gửi duyệt, xem danh sách món kèm trạng thái, sửa món bị từ chối rồi gửi lại, sửa thông tin, đổi giá, còn món/hết món, xóa món; quản trị viên xem hàng chờ món, xem món, duyệt, từ chối kèm lý do, gỡ món đã duyệt vi phạm kèm lý do." Phạm vi: UC24 (UC24.1–UC24.4; UC24.5 giấy tờ món đã hoãn, xem Clarifications), UC23.2, UC32 (UC32.1–UC32.3).

## Clarifications

### Session 2026-11-25

Các điểm sinh viên đã chốt trong mô tả đầu vào (không hỏi lại):

- Q: Khi nào khách thấy món? → A: Chỉ khi Admin đã duyệt. Món mới tạo ở trạng thái chờ duyệt và ẩn.
- Q: Giấy tờ của món có bắt buộc không? → A: Không, tùy chọn (ví dụ giấy nguồn gốc nguyên liệu); nhưng phần giấy tờ món đã hoãn ở 005, xem phiên làm rõ bên dưới.
- Q: Admin xử lý món thế nào? → A: Duyệt; hoặc từ chối kèm lý do bắt buộc; gỡ được món đã duyệt vì vi phạm kèm lý do bắt buộc. Món bị gỡ là trạng thái cuối; muốn bán lại phải tạo món mới.
- Q: Sửa món có phải duyệt lại không? → A: Sửa tên, mô tả hoặc ảnh thì món về chờ duyệt và tạm ẩn (giấy tờ món: hoãn, xem trên). Đổi giá hoặc bật, tắt còn món, hết món thì không cần duyệt lại.
- Q: Xóa món thế nào? → A: Xóa mềm, giữ bản ghi vì đơn cũ, đánh giá và Flash Sale tham chiếu sau này.
- Q: Danh mục món? → A: Do quán tự đặt, tên không trùng trong một quán, khác loại hình quán. Xóa danh mục thì món thuộc nó chỉ mất danh mục, không bị xóa. Món chỉ thuộc danh mục của chính quán đó.
- Q: Ai quản lý thực đơn? → A: Chỉ quán đã được duyệt. Mỗi chủ nhà hàng đúng một nhà hàng và chỉ động vào món của quán mình; món của quán khác trả "không tìm thấy", giống món không tồn tại.
- Q: Xác thực và phân quyền? → A: Chỉ Gateway giải mã token; restaurant-service đọc danh tính do Gateway gắn và tự kiểm vai trò, quyền sở hữu ở từng thao tác. Không đổi identity-service.
- Q: Đồng thời? → A: Hai người sửa cùng lúc thì dùng khóa lạc quan (cột `version`); hai Admin xử lý cùng một món thì người đến sau được báo "đã được xử lý". Lỗi theo định dạng chuẩn của restaurant-service (mã lỗi, lỗi theo trường).
- Q: Tệp tải lên? → A: Kiểm loại tệp thật chứ không chỉ tin khai báo; tên lưu do hệ thống sinh; ghi tệp rồi mới ghi cơ sở dữ liệu và dọn tệp nếu giao dịch lỗi (như 004). Quy tắc tệp áp dụng cho ảnh món ở 005.
- Q: Kiểm thử? → A: Kiểm thử tự động với PostgreSQL thật qua Testcontainers, kịch bản kiểm qua Gateway thật như 004, và cập nhật hợp đồng Gateway của 001 nếu cấu hình Gateway đổi.

### Session 2026-11-25 (`/speckit-clarify`)

- Q: Tính năng 005 có làm phần tải lên, xóa và tải về giấy tờ của món (UC24.5) không, hay hoãn sang tính năng sau? → A: Hoãn sang tính năng sau (phương án B). 005 không tải lên, không xóa, không tải về, không hiển thị giấy tờ món; bảng giấy tờ món của `V1` giữ trống. Khi làm sau, giấy tờ là tùy chọn, không công khai (chỉ Admin và chủ quán sở hữu tải được), và thêm hoặc xóa giấy làm món về chờ duyệt. Hệ quả đã chấp nhận: UC24.5 và phần "giấy tờ" của UC32.1 chưa trọn ở 005; Admin duyệt món chỉ dựa trên thông tin và ảnh món.
- Q: Tính năng 005 có làm thêm ảnh quán (logo, ảnh bìa), mô tả quán và giờ mở/đóng cửa không? → A: Không (phương án B). Cả ba ngoài 005, giữ nguyên quyết định của 004; các cột tương ứng của nhà hàng giữ trống. Cả ba: không làm ở 005, chưa chốt làm ở đâu. Hệ quả đã chấp nhận: ảnh món là ảnh duy nhất mà 005 tải lên và phục vụ công khai (câu làm rõ về cách phục vụ ảnh món bên dưới); mục 13.4 của `docs/tien-do-thiet-ke-csdl.md` ("dự kiến làm cùng ảnh món ở 005") phải sửa khi hoàn thành 005.
- Q: Ảnh món được phục vụ thế nào: ai xem được ảnh của món chưa duyệt, bị từ chối hoặc đã bị gỡ, và khách chưa đăng nhập xem được ảnh món nào? → A: Phương án A. Đường công khai (không cần đăng nhập) chỉ trả ảnh của món đã duyệt và chưa xóa; món khác trả "không tìm thấy". Chủ quán sở hữu và Admin xem ảnh mọi món chưa xóa qua đường riêng có đăng nhập. Ghi ở FR-037 và FR-039.
- Q: Khi Admin duyệt, từ chối hoặc gỡ món, 005 ghi sự kiện nào vào bảng outbox? → A: Phương án A. Ghi `DishApproved` khi duyệt và `DishRejected` (kèm lý do) khi từ chối; gỡ món không ghi sự kiện. Ghi cùng giao dịch, chưa phát lên Kafka. Hệ quả đã chấp nhận: flashsale-service chưa tự gỡ món bị gỡ (Admin gỡ thủ công ở UC35.3), và thông báo cho chủ quán khi món bị gỡ chưa có; cần `DishRemoved` ở tính năng sau.
- Q: Chủ quán có được sửa tên, mô tả hoặc ảnh của món đang ở trạng thái chờ duyệt không? → A: Không (phương án B). Món chờ duyệt khóa sửa tên, mô tả, ảnh như hồ sơ chờ duyệt ở 004; chủ quán chỉ sửa được sau khi Admin duyệt hoặc từ chối. Hệ quả đã chấp nhận: lỗi gõ nhầm trên món chờ duyệt phải đợi Admin từ chối rồi mới sửa được; Admin luôn duyệt đúng bản đã xem; thời điểm gửi của món chờ duyệt không đổi trong lúc chờ. Đổi giá và còn/hết món khi chờ duyệt cũng khóa; xóa món vẫn được (phiên làm rõ lượt 2, câu về trạng thái).
- Q: Khi thêm một món mới, chủ quán có bắt buộc phải tải ảnh món lên không? → A: Bắt buộc (phương án A). Tạo món thiếu ảnh bị từ chối kèm lỗi tại trường ảnh. Khi sửa món, không gửi ảnh thì giữ ảnh cũ, gửi ảnh mới thì thay (và món về chờ duyệt theo FR-018).
- Q: Đổi giá, đánh dấu còn/hết món và xóa món được áp dụng cho món ở những trạng thái nào? → A: Phương án B. Đã duyệt: đổi giá, còn/hết, xóa (giữ đã duyệt với đổi giá và còn/hết). Bị từ chối: đổi giá = gửi lại (về chờ duyệt); còn/hết đổi được, vẫn bị từ chối; xóa được. Chờ duyệt: khóa đổi giá và còn/hết, nhưng xóa được (chủ quán rút món khỏi hàng chờ). Đã bị gỡ: chỉ xóa được. Hệ quả đã chấp nhận: đổi giá của món bị từ chối là một lần gửi lại (khác quy tắc "đổi giá không cần duyệt" chỉ áp dụng cho món đã duyệt); Admin xử lý đúng lúc chủ quán xóa món chờ duyệt thì việc xóa của chủ quán luôn thành công (FR-025): nếu Admin đi trước thì cả hai cùng thành công (duyệt hoặc từ chối vẫn ghi sự kiện, sau đó món bị xóa); nếu xóa đi trước thì Admin nhận phản hồi như món không tồn tại và không có sự kiện nào.
- Q: Hàng chờ món của Admin xếp theo thời điểm nào khi một món bị từ chối rồi chủ quán sửa và gửi lại? → A: Phương án A. Theo thời điểm gửi gần nhất (mỗi lần tạo, sửa rồi gửi lại, hoặc đổi giá món bị từ chối là một lần gửi mới); món sửa lại vào cuối hàng, cùng thời điểm thì theo mã món. Khác 004 (hồ sơ giữ vị trí theo lần gửi đầu). Cần một cột thời điểm gửi riêng (`submitted_at`, migration `V3`, research D21) thay cho thời điểm cập nhật, để thứ tự hàng chờ không bị tính năng đánh giá về sau làm đổi; cột đánh dấu món sửa lại (`resubmitted`) cũng ở `V3` (D20).
- Q: Khi quán đang tạm ngưng nhận đơn, chủ quán có được thêm, sửa, đổi giá và xóa món cùng danh mục không? → A: Có (phương án A). Mọi thao tác thực đơn được phép; điều kiện duy nhất là quán đã duyệt. Cờ nhận đơn không ảnh hưởng thực đơn.
- Q: Chọn bộ giới hạn nào cho giá món, dung lượng ảnh món, số danh mục và số món mỗi quán, và cách xem hai tên danh mục là trùng nhau? → A: Phương án C, nhưng tên trùng không phân biệt hoa thường. Giá tối đa 10 000 000 đồng; ảnh tối đa 5 MiB (5 242 880 byte); không giới hạn số danh mục và số món mỗi quán; tên danh mục trùng khi giống nhau không phân biệt hoa thường sau khi bỏ khoảng trắng hai đầu (chữ có dấu và không dấu là khác nhau). Hệ quả đã chấp nhận: cần migration `V3` (chỉ mục duy nhất theo tên viết thường trong một quán); không có trần số lượng nên một quán có thể tạo rất nhiều danh mục và món.
- Q: 005 có xóa cache thực đơn khi thực đơn thay đổi không (cache đọc thực đơn chưa có)? → A: Không. 005 không làm cache; việc xóa cache thực đơn khi thêm, sửa, đổi giá, còn/hết, xóa, duyệt hoặc gỡ món chuyển sang 006, cùng lúc có cache đọc thực đơn. UC24 bước 8 và UC32 bước 5 (xóa cache) chưa trọn ở 005. Hệ quả đã chấp nhận: 006 phải bổ sung điểm xóa cache vào các thao tác của 005.
- Q: Phân trang cho các danh sách ở 005 dùng kích thước nào? → A: Mặc định 20 dòng mỗi trang, tối đa 100, trang bắt đầu từ 0, như 004. Áp dụng cho danh sách món của chủ quán và hàng chờ món của Admin. Danh sách danh mục trả đủ, không phân trang (giả định của người viết spec: việc sắp xếp danh mục cần thấy toàn bộ), xem lại nếu sinh viên muốn phân trang cả danh mục.
- Q: Admin tìm một món đã duyệt để gỡ vì vi phạm bằng cách nào: chỉ xem món theo mã, hay có thêm danh sách món của một quán? → A: Phương án A. Hai đường chỉ đọc cho Admin: chi tiết một món theo mã (mọi trạng thái, chưa xóa mềm) và danh sách món của một quán (mọi trạng thái chưa xóa, phân trang 20/100, lọc tùy chọn theo trạng thái). Ghi ở FR-027 và FR-027a; thêm hai đường vào phạm vi API Admin.
- Q: Khi chủ quán đổi danh mục của một món (hoặc bỏ danh mục), món có phải về chờ duyệt như khi sửa tên, mô tả, ảnh không? → A: Không (phương án A). Đổi danh mục có hiệu lực ngay, giữ nguyên trạng thái duyệt (món bị từ chối vẫn bị từ chối, không phải gửi lại); món chờ duyệt và món đã bị gỡ không đổi danh mục được; cần `version` như các thao tác sửa. Hệ quả đã chấp nhận: quán có thể sắp xếp lại thực đơn mà không làm món đã duyệt biến mất khỏi khách.

**Các điểm chưa chốt**: không còn. Mọi điểm C1 đến C13 (11 điểm sinh viên yêu cầu hỏi ở bước làm rõ và 2 điểm phát sinh khi viết spec) đã chốt ở các phiên làm rõ trên.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Chủ quán thêm món và xem danh sách món kèm trạng thái (Priority: P1)

Là chủ nhà hàng có quán đã được duyệt, tôi thêm một món mới gồm tên, mô tả, giá, danh mục (nếu muốn) và ảnh món (bắt buộc). Món được lưu ở trạng thái chờ duyệt, chưa hiển thị với khách và vào hàng chờ của Admin. Tôi mở danh sách món của quán và thấy từng món kèm trạng thái: chờ duyệt, đã duyệt, bị từ chối (kèm lý do), đã bị gỡ (kèm lý do).

**Why this priority**: Không có món thì không có thực đơn, không có gì để Admin duyệt và khách sau này không có gì để đặt. Đây là lát cắt tối thiểu mang giá trị: một món đang chờ Admin xem xét.

**Independent Test**: Với chủ quán đã có quán `APPROVED`, tạo một món hợp lệ; mở danh sách thấy món ở trạng thái chờ duyệt, còn món; mở chi tiết thấy đủ thông tin; tạo món sai dữ liệu thấy lỗi theo trường và không có món nào được tạo.

**Acceptance Scenarios**:

1. **Given** chủ quán có quán đã duyệt, **When** gửi tên, mô tả, giá hợp lệ (số nguyên đồng, lớn hơn 0 và tối đa 10 000 000), danh mục thuộc quán mình (hoặc không chọn danh mục) và ảnh đúng loại, **Then** hệ thống tạo đúng một món thuộc quán đó ở trạng thái chờ duyệt, còn món, và báo thành công.
2. **Given** chủ quán đã có món ở nhiều trạng thái (chờ duyệt, đã duyệt, bị từ chối, đã bị gỡ) và một món đã xóa mềm, **When** mở danh sách món của quán, **Then** thấy mọi món chưa xóa kèm danh mục, giá, trạng thái duyệt, còn/hết món; món bị từ chối và món bị gỡ kèm lý do; món đã xóa mềm không xuất hiện.
3. **Given** dữ liệu sai (tên trống hoặc quá 150 ký tự, mô tả quá 1000 ký tự, giá không phải số nguyên, bằng 0, âm hoặc lớn hơn 10 000 000, danh mục không tồn tại hoặc của quán khác, ảnh thiếu, sai loại hoặc lớn hơn 5 MiB), **When** gửi, **Then** hệ thống báo lỗi theo từng trường và không tạo món.
4. **Given** quán của chủ quán đang chờ duyệt hoặc bị từ chối, **When** chủ quán thêm món hoặc thao tác với thực đơn, **Then** bị từ chối kèm lý do "chỉ quán đã duyệt mới quản lý thực đơn" và không có gì thay đổi.
5. **Given** chủ quán chưa nộp hồ sơ nhà hàng, **When** mở thực đơn, **Then** nhận phản hồi "không tìm thấy" (không phải lỗi hệ thống).
6. **Given** lỗi xảy ra giữa chừng khi lưu (ghi ảnh hoặc ghi dữ liệu thất bại), **When** món đang được tạo, **Then** không có món, bản ghi hay tệp nào tồn tại nửa chừng và chủ quán tạo lại được.
7. **Given** chủ quán A, **When** đọc hay thao tác một món của quán B (đoán mã món), **Then** nhận phản hồi như món không tồn tại; người gọi không phân biệt được "không có" với "của người khác".
8. **Given** người gọi không có vai trò chủ nhà hàng hoặc chưa đăng nhập, **When** gọi bất kỳ thao tác thực đơn của chủ quán, **Then** bị từ chối (chưa đăng nhập: không xác thực; sai vai trò: không đủ quyền).
9. **Given** chủ quán có món ở mọi trạng thái, **When** xem ảnh món của mình qua đường có đăng nhập, **Then** nhận đúng ảnh đã tải (đúng loại nội dung); **When** chủ quán khác hoặc người chưa đăng nhập xin ảnh đó qua đường này, **Then** nhận phản hồi như món không tồn tại hoặc không xác thực.

---

### User Story 2 - Admin xem hàng chờ món, duyệt hoặc từ chối (Priority: P1)

Là quản trị viên, tôi mở danh sách món chờ duyệt (món gửi sớm nhất xếp trước, tính theo lần gửi gần nhất), mỗi dòng ghi rõ là món mới hay món sửa lại; mở một món để xem tên, mô tả, giá, ảnh, danh mục và thông tin quán; rồi duyệt món, hoặc từ chối món kèm lý do bắt buộc.

**Why this priority**: Cùng Story 1 tạo thành vòng kiểm duyệt trọn vẹn. Thiếu nó không món nào hiển thị được cho khách.

**Independent Test**: Với một món chờ duyệt có sẵn, đăng nhập Admin: hàng chờ có món, mở chi tiết, duyệt thì món thành đã duyệt kèm người duyệt, thời điểm; từ chối một món khác không lý do thì bị từ chối thao tác, có lý do thì món thành bị từ chối kèm lý do.

**Acceptance Scenarios**:

1. **Given** nhiều món chờ duyệt của nhiều quán, **When** Admin mở hàng chờ, **Then** chỉ thấy món chờ duyệt chưa xóa; mỗi dòng có tên món, tên quán, thời điểm gửi và loại yêu cầu (món mới hoặc món sửa lại); hàng chờ xếp theo thời điểm gửi gần nhất tăng dần (món sửa lại hoặc gửi lại xếp theo lần gửi lại, tức vào cuối hàng), cùng thời điểm thì theo mã món tăng dần; phân trang mặc định 20 dòng mỗi trang, tối đa 100, trang bắt đầu từ 0 (tham số vượt giới hạn hoặc không hợp lệ bị báo lỗi theo trường).
2. **Given** một món chờ duyệt, **When** Admin mở chi tiết, **Then** thấy tên, mô tả, giá, ảnh, danh mục, thông tin quán; xem được ảnh món.
3. **Given** món chờ duyệt, **When** Admin duyệt, **Then** món thành đã duyệt, ghi người duyệt và thời điểm duyệt, rời hàng chờ; có đúng một sự kiện `DishApproved` chờ phát, ghi cùng giao dịch.
4. **Given** món chờ duyệt, **When** Admin từ chối kèm lý do (không trống sau khi bỏ khoảng trắng, tối đa 500 ký tự), **Then** món thành bị từ chối, lưu lý do, người và thời điểm, rời hàng chờ; có đúng một sự kiện `DishRejected` (kèm lý do) chờ phát, ghi cùng giao dịch.
5. **Given** món chờ duyệt, **When** Admin từ chối mà không có lý do (trống hoặc chỉ khoảng trắng) hoặc lý do dài hơn 500 ký tự, **Then** bị từ chối thao tác kèm lỗi tại trường lý do và món không đổi.
6. **Given** món không còn chờ duyệt (đã duyệt, bị từ chối, bị gỡ) hoặc đã bị xóa mềm, **When** Admin duyệt hoặc từ chối, **Then** bị báo "đã được xử lý" (món đã xóa mềm: không tìm thấy), không đổi gì.
7. **Given** hai Admin cùng mở một món chờ duyệt, **When** cả hai gửi quyết định gần như cùng lúc, **Then** đúng một quyết định thành công, người đến sau nhận "đã được xử lý".
8. **Given** người gọi không phải quản trị viên (chủ quán, khách, chưa đăng nhập), **When** gọi bất kỳ thao tác kiểm duyệt món, **Then** bị từ chối.
9. **Given** món chờ duyệt, **When** người chưa đăng nhập xin ảnh qua đường công khai, **Then** nhận "không tìm thấy" (giống món không tồn tại); **When** Admin xin ảnh qua đường có đăng nhập, **Then** nhận ảnh; **When** Admin duyệt món rồi người chưa đăng nhập xin lại qua đường công khai, **Then** nhận ảnh; **When** Admin gỡ hoặc chủ quán xóa món, **Then** đường công khai lại trả "không tìm thấy".

---

### User Story 3 - Chủ quán sửa món và gửi lại món bị từ chối (Priority: P2)

Là chủ nhà hàng, tôi sửa tên, mô tả, ảnh hoặc danh mục của một món. Với món bị từ chối, tôi thấy lý do, sửa theo lý do rồi gửi lại để món về chờ duyệt. Với món đã duyệt, sửa tên, mô tả hoặc ảnh đưa món về chờ duyệt và tạm ẩn.

**Why this priority**: Không có luồng này, món bị từ chối là ngõ cụt và món đã duyệt không sửa được lỗi. Phụ thuộc Story 1 và 2.

**Independent Test**: Từ một món bị từ chối, đăng nhập chủ quán: thấy lý do; sửa mô tả; món về chờ duyệt, lý do cũ biến mất, món xuất hiện lại trong hàng chờ của Admin là "món sửa lại". Từ một món đã duyệt, sửa tên: món về chờ duyệt, không còn hiển thị với khách.

**Acceptance Scenarios**:

1. **Given** món bị từ chối, **When** chủ quán mở món, **Then** thấy trạng thái bị từ chối kèm lý do.
2. **Given** món bị từ chối, **When** chủ quán sửa tên, mô tả hoặc ảnh (cùng quy tắc kiểm tra như lúc tạo), **Then** món về chờ duyệt, lý do và thông tin người từ chối cũ bị xóa, món vào hàng chờ của Admin với loại "món sửa lại". Số lần sửa và gửi lại không giới hạn.
3. **Given** món đã duyệt, **When** chủ quán sửa tên, mô tả hoặc ảnh, **Then** món về chờ duyệt và tạm ẩn với khách cho tới khi Admin duyệt lại; loại yêu cầu là "món sửa lại".
4. **Given** món đang chờ duyệt, **When** chủ quán sửa tên, mô tả hoặc ảnh, **Then** bị từ chối kèm lý do "món đang chờ duyệt" và món không đổi; chủ quán chỉ sửa được sau khi Admin duyệt hoặc từ chối. (Đổi giá và còn/hết món cũng khóa, FR-023, FR-024; xóa món được, FR-025.)
5. **Given** món đã bị gỡ, **When** chủ quán sửa hoặc gửi lại, **Then** bị từ chối (trạng thái cuối; muốn bán lại phải tạo món mới), món không đổi.
6. **Given** dữ liệu sửa sai (tên trống, quá dài, ảnh sai loại), **When** gửi, **Then** báo lỗi theo trường; món và ảnh cũ không đổi.
7. **Given** chủ quán sửa trên hai tab, **When** cả hai gửi thay đổi cùng lúc, **Then** người đến sau bị từ chối vì dữ liệu đã đổi, được yêu cầu mở lại món; không ghi đè mù quáng.
8. **Given** Admin duyệt hoặc từ chối đúng lúc chủ quán sửa cùng món, **When** hai yêu cầu đến cùng lúc, **Then** trạng thái cuối nhất quán: không bên nào bị mất dữ liệu và quyết định của Admin không bị yêu cầu sửa ghi đè. Nếu Admin được xử lý trước, yêu cầu sửa mang `version` cũ bị từ chối với `STALE_VERSION` (chủ quán mở lại món rồi mới sửa được); nếu yêu cầu sửa được xử lý trước, món còn đang chờ duyệt nên bị từ chối với `DISH_LOCKED` và quyết định của Admin vẫn thành công.
9. **Given** chủ quán sửa món đã gắn danh mục, **When** đổi sang danh mục của chính quán hoặc bỏ danh mục, **Then** thay đổi được lưu; đổi sang danh mục của quán khác bị từ chối. Đổi danh mục không cần duyệt lại: món đã duyệt giữ đã duyệt, món bị từ chối giữ bị từ chối; món chờ duyệt hoặc đã bị gỡ không đổi danh mục được.

---

### User Story 4 - Chủ quán đổi giá, đánh dấu còn/hết món và xóa món (Priority: P2)

Là chủ nhà hàng, tôi đổi giá món, đánh dấu còn món hoặc hết món, và xóa món không bán nữa. Đổi giá và còn/hết món có hiệu lực ngay, không cần Admin duyệt lại. Xóa là xóa mềm.

**Why this priority**: Thao tác hằng ngày của quán đang bán; nhưng thực đơn vẫn chạy được khi chưa có nó, nên sau việc thêm, sửa và duyệt.

**Independent Test**: Với món đã duyệt, đổi giá thấy giá mới ngay và món vẫn đã duyệt, không vào hàng chờ; đặt hết món rồi còn món thấy cờ đổi; xóa món thấy món biến mất khỏi danh sách nhưng bản ghi vẫn còn trong cơ sở dữ liệu.

**Acceptance Scenarios**:

1. **Given** món đã duyệt, **When** chủ quán đổi giá sang số nguyên đồng lớn hơn 0 và tối đa 10 000 000, **Then** giá mới có hiệu lực ngay, món vẫn đã duyệt, không vào hàng chờ, không cần Admin duyệt lại.
2. **Given** giá mới không hợp lệ (không phải số nguyên, 0, âm, hoặc lớn hơn 10 000 000 đồng), **When** đổi giá, **Then** báo lỗi tại trường giá, giá cũ không đổi.
3. **Given** món đã duyệt, **When** chủ quán đánh dấu hết món rồi còn món, **Then** cờ còn/hết món đổi ngay, trạng thái duyệt không đổi, món không vào hàng chờ; đặt đúng giá trị đang có vẫn thành công và giữ nguyên.
4. **Given** món bị từ chối, **When** chủ quán đổi giá (hợp lệ), **Then** món về chờ duyệt và vào hàng chờ của Admin với loại "món sửa lại", lý do cũ bị xóa (đổi giá là cách gửi lại khi lý do từ chối là về giá); **When** chủ quán đánh dấu còn/hết món, **Then** cờ đổi ngay, món vẫn bị từ chối.
5. **Given** món ở trạng thái chờ duyệt, **When** chủ quán đổi giá hoặc đánh dấu còn/hết món, **Then** bị từ chối kèm lý do "món đang chờ duyệt" (khóa như sửa tên, mô tả, ảnh); món đã bị gỡ: đổi giá và còn/hết món bị từ chối, món không đổi.
6. **Given** món của quán mình chưa xóa ở bất kỳ trạng thái nào (chờ duyệt, đã duyệt, bị từ chối, đã bị gỡ), **When** chủ quán xóa món, **Then** món bị xóa mềm: biến mất khỏi danh sách của chủ quán và khỏi hàng chờ Admin (nếu đang ở đó, tức chủ quán rút món khỏi hàng chờ), không còn hiển thị với khách, nhưng bản ghi được giữ; không khôi phục được.
7. **Given** món đã xóa mềm, **When** bất kỳ ai gọi thao tác nào trên món đó (xem, sửa, đổi giá, xóa lại, Admin duyệt), **Then** nhận phản hồi như món không tồn tại.
8. **Given** đổi giá từ trang cũ (số phiên bản cũ), **When** gửi, **Then** bị từ chối vì dữ liệu đã đổi, giá không bị ghi đè mù quáng.

---

### User Story 5 - Chủ quán quản lý danh mục món (Priority: P2)

Là chủ nhà hàng, tôi tạo, đổi tên, sắp xếp thứ tự và xóa các danh mục món do tôi tự đặt (Món chính, Đồ uống…). Danh mục khác với loại hình quán. Xóa danh mục không xóa món, món chỉ mất danh mục.

**Why this priority**: Giúp thực đơn có cấu trúc nhưng món vẫn tạo được khi không có danh mục, nên không chặn Story 1.

**Independent Test**: Tạo ba danh mục, đổi tên một cái, đổi thứ tự, gán một món vào danh mục rồi xóa danh mục đó: món vẫn còn, trạng thái duyệt không đổi, không còn danh mục.

**Acceptance Scenarios**:

1. **Given** quán đã duyệt, **When** chủ quán tạo danh mục có tên hợp lệ (bắt buộc, bỏ khoảng trắng hai đầu, tối đa 100 ký tự), **Then** danh mục được tạo cho quán đó và hiện trong danh sách danh mục theo thứ tự hiển thị.
2. **Given** quán đã có danh mục "Món chính", **When** tạo hoặc đổi tên một danh mục khác thành tên trùng trong cùng quán (không phân biệt hoa thường, ví dụ "món chính"), **Then** bị từ chối kèm lỗi tại trường tên (kể cả khi hai yêu cầu đến cùng lúc); hai quán khác nhau được dùng cùng tên.
3. **Given** quán có nhiều danh mục, **When** chủ quán đặt lại thứ tự, **Then** thứ tự mới được lưu và mọi lần liệt kê sau trả đúng thứ tự đó.
4. **Given** danh mục có món, **When** chủ quán xóa danh mục, **Then** danh mục biến mất; các món thuộc nó vẫn còn, mất danh mục, trạng thái duyệt và còn/hết món không đổi, không bị đưa về chờ duyệt.
5. **Given** chủ quán A, **When** thử đọc, đổi tên, sắp xếp hoặc xóa danh mục của quán B, **Then** nhận phản hồi như danh mục không tồn tại.
6. **Given** quán chưa được duyệt, **When** thao tác danh mục, **Then** bị từ chối như Story 1 kịch bản 4.

---

### User Story 6 - Admin gỡ món đã duyệt vì vi phạm (Priority: P3)

Là quản trị viên, khi phát hiện một món đã duyệt vi phạm, tôi gỡ món kèm lý do bắt buộc. Món chuyển sang "đã bị gỡ" và ẩn khỏi khách. Chủ quán thấy trạng thái và lý do trong danh sách món của mình. Đây là trạng thái cuối.

**Why this priority**: Xử lý ngoại lệ sau khi đã vận hành; hệ thống chạy được mà không cần nó.

**Independent Test**: Với món đã duyệt, Admin gỡ kèm lý do: món thành đã bị gỡ, lý do lưu; chủ quán thấy trạng thái và lý do; sửa hoặc gửi lại bị từ chối; gỡ không lý do bị từ chối thao tác.

**Acceptance Scenarios**:

1. **Given** món đã duyệt, **When** Admin gỡ kèm lý do hợp lệ (không trống, tối đa 500 ký tự), **Then** món thành đã bị gỡ, ghi lý do, người và thời điểm; không còn hiển thị với khách; không có sự kiện nào được ghi.
2. **Given** lý do trống, chỉ khoảng trắng hoặc quá 500 ký tự, **When** gỡ, **Then** bị từ chối thao tác kèm lỗi tại trường lý do, món không đổi.
3. **Given** món không ở trạng thái đã duyệt (chờ duyệt, bị từ chối, đã bị gỡ), **When** Admin gỡ, **Then** bị báo trạng thái không hợp lệ hoặc "đã được xử lý", không đổi gì.
4. **Given** món đã bị gỡ, **When** chủ quán sửa hoặc gửi lại, **Then** bị từ chối (xem Story 3 kịch bản 5); muốn bán lại thì tạo món mới (mã mới, duyệt từ đầu).
5. **Given** hai Admin cùng gỡ một món, **When** gần như cùng lúc, **Then** đúng một thành công, người sau nhận "đã được xử lý".
6. **Given** món bị gỡ đang được đăng ký ở một phiên Flash Sale, **When** Admin gỡ, **Then** hệ thống không tự hủy đăng ký đó (Admin gỡ thủ công ở tính năng Flash Sale sau).
7. **Given** Admin cần tìm một món đã duyệt để gỡ, **When** mở danh sách món của quán đó (lọc theo trạng thái đã duyệt nếu muốn) rồi mở chi tiết món, hoặc mở thẳng chi tiết theo mã món, **Then** thấy món cùng trạng thái, giá, ảnh, lý do (nếu có) và gỡ được; quán không tồn tại hoặc món đã xóa mềm cho phản hồi như không tồn tại.

---

### Edge Cases

- Hai yêu cầu tạo danh mục trùng tên đến cùng lúc: đúng một thành công, yêu cầu còn lại báo tên trùng; không có hai danh mục trùng tên.
- Chủ quán xóa danh mục đúng lúc tạo hoặc sửa một món gắn vào danh mục đó: kết quả nhất quán, món không bao giờ trỏ tới danh mục đã xóa hoặc danh mục của quán khác.
- Ảnh có đuôi `.png` nhưng nội dung là chương trình thực thi, hoặc khai báo là ảnh nhưng nội dung không phải ảnh: bị từ chối dựa trên nội dung thật, không dựa vào khai báo hay đuôi tệp.
- Tên tệp người dùng đặt chứa ký tự đường dẫn (`../`), ký tự điều khiển, tên rất dài hoặc tiếng Việt có dấu: 005 không lưu tên tệp gốc; đường lưu do hệ thống sinh, không bao giờ chứa tên người dùng đặt.
- Thư mục lưu tệp không ghi được: thao tác thất bại, không báo thành công giả, không tạo món nửa chừng.
- Chủ quán sửa món, đổi giá, xóa món hoặc đánh dấu còn/hết món đúng lúc Admin duyệt, từ chối hoặc gỡ cùng món: trạng thái được kiểm tại thời điểm xử lý; không bên nào mất dữ liệu; Admin duyệt món vừa bị xóa mềm thì nhận "không tìm thấy" và không có sự kiện nào.
- Chủ quán sửa món đang chờ duyệt (kể cả từ một trang còn hiển thị trạng thái cũ, hoặc đúng lúc Admin vừa xử lý món): trạng thái được kiểm tại thời điểm xử lý; món chờ duyệt khóa sửa tên, mô tả, ảnh nên Admin luôn xử lý đúng bản đã thấy trong hàng chờ.
- Món được đưa về chờ duyệt vì sửa rồi bị Admin từ chối: lại thành bị từ chối kèm lý do mới; vòng lặp sửa, từ chối, sửa, duyệt không giới hạn số lần.
- Giá rất lớn (vượt khả năng số nguyên 64 bit) hoặc có phần thập phân: báo lỗi định dạng, không làm tròn ngầm.
- Lý do từ chối hoặc gỡ dài hơn 500 ký tự hoặc toàn khoảng trắng: bị từ chối kèm lỗi tại trường lý do; lý do được cắt khoảng trắng hai đầu.
- Quán đang tạm ngưng nhận đơn: mọi thao tác thực đơn vẫn được phép (FR-001); quán chưa duyệt luôn bị chặn.
- Danh sách rất dài (không có trần số món mỗi quán): danh sách món của chủ quán và hàng chờ của Admin được phân trang; trang vượt quá số dữ liệu trả danh sách rỗng, không phải lỗi.
- Sửa một món đang được đăng ký ở phiên Flash Sale: món về chờ duyệt nhưng không hủy đăng ký đã có; việc có chặn sửa hay không thuộc tính năng Flash Sale sau, ngoài phạm vi 005.
- Chưa có tiến trình phát sự kiện: mọi thao tác vẫn thành công; sự kiện `DishApproved`, `DishRejected` nằm ở trạng thái chờ phát trong bảng outbox.

## Requirements *(mandatory)*

### Functional Requirements

**Điều kiện chung và quyền sở hữu**

- **FR-001**: Hệ thống MUST chỉ cho chủ nhà hàng có quán ở trạng thái đã duyệt (`APPROVED`) quản lý danh mục và món. Quán chờ duyệt hoặc bị từ chối MUST bị từ chối thao tác kèm lý do rõ ("chỉ quán đã duyệt mới quản lý thực đơn"). Chủ quán chưa nộp hồ sơ MUST nhận phản hồi "không tìm thấy". Quán đang tạm ngưng nhận đơn MUST vẫn quản lý được thực đơn (điều kiện duy nhất là quán đã duyệt); cờ nhận đơn MUST NOT ảnh hưởng thao tác thực đơn.
- **FR-002**: Hệ thống MUST xác định quán của chủ quán từ danh tính do Gateway gắn (mỗi chủ đúng một nhà hàng), MUST NOT nhận mã quán hay mã chủ từ dữ liệu người gọi gửi; chủ quán MUST chỉ động được vào danh mục và món của quán mình.
- **FR-003**: Danh mục hoặc món không tồn tại, thuộc quán khác, hoặc món đã xóa mềm MUST cho cùng một phản hồi "không tìm thấy", không lộ việc tồn tại.
- **FR-004**: Hệ thống MUST lấy danh tính từ `X-User-Id` và `X-User-Roles` do Gateway gắn, MUST NOT tự giải mã token; mọi thao tác MUST tự kiểm vai trò: thao tác của chủ quán chỉ cho `MERCHANT`, thao tác kiểm duyệt chỉ cho `ADMIN`.
- **FR-005**: Lỗi MUST theo định dạng chuẩn của restaurant-service như 004 (`code`, `message`, `timestamp`, `traceId`, danh sách lỗi theo trường cho lỗi dữ liệu); thông báo bằng tiếng Việt.

**Danh mục món (UC24.1)**

- **FR-006**: Chủ quán MUST tạo được danh mục: tên bắt buộc, bỏ khoảng trắng hai đầu trước khi kiểm và lưu, tối đa 100 ký tự. Tên MUST NOT trùng với danh mục khác trong cùng quán (kể cả khi đồng thời); hai quán khác nhau MUST được dùng cùng tên. Hai tên MUST bị coi là trùng khi giống nhau sau khi bỏ khoảng trắng hai đầu và không phân biệt chữ hoa, chữ thường ("Món chính" và "món chính" là một); chữ có dấu và không dấu vẫn là hai tên khác nhau.
- **FR-007**: Chủ quán MUST đổi tên được danh mục của mình theo cùng quy tắc FR-006.
- **FR-008**: Chủ quán MUST đặt được thứ tự hiển thị các danh mục của quán; thứ tự MUST được lưu bền và mọi lần liệt kê danh mục MUST trả theo thứ tự đó.
- **FR-009**: Chủ quán MUST xem được danh sách danh mục của quán mình.
- **FR-010**: Chủ quán MUST xóa được danh mục của mình. Xóa danh mục MUST chỉ làm các món thuộc nó mất danh mục: món MUST NOT bị xóa và MUST NOT đổi trạng thái duyệt, giá hay còn/hết món.
- **FR-011**: Món MUST chỉ gắn với danh mục của chính quán đó; gắn với danh mục quán khác hoặc không tồn tại MUST bị từ chối kèm lỗi tại trường danh mục. Danh mục là tùy chọn.

**Thêm món và gửi duyệt (UC24.2)**

- **FR-012**: Chủ quán MUST thêm được món gồm: tên (bắt buộc, bỏ khoảng trắng hai đầu, tối đa 150 ký tự), mô tả (tùy chọn, tối đa 1000 ký tự), giá (số nguyên đồng, lớn hơn 0 và tối đa 10 000 000 đồng), danh mục (tùy chọn, FR-011) và ảnh món (bắt buộc khi tạo; khi sửa, không gửi ảnh thì giữ ảnh cũ, gửi ảnh mới thì thay).
- **FR-013**: Món mới MUST ở trạng thái chờ duyệt, còn món, thuộc quán của người gọi, MUST NOT hiển thị với khách và MUST vào hàng chờ của Admin với loại "món mới". Việc tạo món chính là việc gửi duyệt; hệ thống MUST NOT có trạng thái nháp.
- **FR-014**: Hệ thống MUST xử lý tạo món trọn vẹn hoặc không gì cả: món và tệp ảnh cùng tồn tại hoặc không cái nào tồn tại; lỗi giữa chừng MUST NOT để lại món nửa chừng hay tệp mồ côi.
- **FR-015**: Hệ thống MUST kiểm tra dữ liệu và báo lỗi theo từng trường; dữ liệu sai MUST NOT tạo món.

**Xem món của chủ quán (UC24 bước 2)**

- **FR-016**: Chủ quán MUST xem được danh sách món của quán mình kèm: mã, tên, mô tả, giá, danh mục, ảnh, trạng thái duyệt (chờ duyệt, đã duyệt, bị từ chối, đã bị gỡ), cờ còn/hết món, lý do (khi bị từ chối hoặc bị gỡ). Món đã xóa mềm MUST NOT xuất hiện. Danh sách MUST phân trang mặc định 20 dòng mỗi trang, tối đa 100, trang bắt đầu từ 0 (tham số vượt giới hạn hoặc không hợp lệ bị báo lỗi theo trường), theo một thứ tự ổn định (chốt ở plan) để các trang không trùng hay sót dòng.
- **FR-017**: Chủ quán MUST xem được chi tiết một món của quán mình.

**Sửa món và gửi lại (UC24.3)**

- **FR-018**: Chủ quán MUST sửa được tên, mô tả và ảnh của món của mình theo cùng quy tắc kiểm tra FR-012; khi sửa thành công tên, mô tả hoặc ảnh, món MUST về trạng thái chờ duyệt và tạm ẩn với khách, mọi lý do và thông tin người xử lý cũ MUST bị xóa, và món MUST vào hàng chờ của Admin với loại "món sửa lại" (với món đã từng có quyết định của Admin). Món đang chờ duyệt MUST NOT sửa được tên, mô tả hay ảnh: yêu cầu bị từ chối kèm lý do "món đang chờ duyệt", món không đổi; chủ quán chỉ sửa được sau khi Admin duyệt hoặc từ chối.
- **FR-019**: Món bị từ chối MUST sửa và gửi lại được không giới hạn số lần; món bị gỡ MUST NOT sửa, MUST NOT gửi lại, MUST NOT đổi giá hay đổi còn/hết món (chỉ xóa mềm được, FR-025).
- **FR-020**: Đổi danh mục của món (sang danh mục của chính quán hoặc bỏ danh mục, FR-011) MUST có hiệu lực ngay, MUST NOT đổi trạng thái duyệt (món đã duyệt giữ đã duyệt, món bị từ chối giữ bị từ chối), MUST NOT đưa món vào hàng chờ và MUST NOT cần Admin duyệt lại. Món chờ duyệt (khóa như FR-018) và món đã bị gỡ MUST NOT đổi danh mục được; yêu cầu bị từ chối và món không đổi. Thao tác MUST mang số phiên bản như FR-021.
- **FR-021**: Thao tác sửa món, đổi giá và đổi danh mục MUST mang số phiên bản (`version`) của món mà người gọi đã thấy; phiên bản cũ MUST bị từ chối vì dữ liệu đã đổi, không ghi đè.
- **FR-022**: Hệ thống MUST kiểm trạng thái món tại thời điểm xử lý yêu cầu, không dựa vào trạng thái người gọi thấy lúc mở trang.

**Đổi giá, còn/hết món, xóa món (UC24.3, UC23.2, UC24.4)**

- **FR-023**: Chủ quán MUST đổi được giá món (số nguyên đồng lớn hơn 0 và tối đa 10 000 000 đồng) khi món đã duyệt hoặc bị từ chối. Với món đã duyệt: đổi giá MUST có hiệu lực ngay, MUST NOT đổi trạng thái duyệt, MUST NOT đưa món vào hàng chờ, MUST NOT cần Admin duyệt lại. Với món bị từ chối: đổi giá MUST đưa món về chờ duyệt như FR-018 (gửi lại; loại "món sửa lại", lý do cũ bị xóa). Món chờ duyệt (khóa như FR-018) và món đã bị gỡ MUST NOT đổi giá được; yêu cầu bị từ chối và món không đổi.
- **FR-024**: Chủ quán MUST đánh dấu được còn món hoặc hết món khi món đã duyệt hoặc bị từ chối; thao tác MUST có hiệu lực ngay, MUST NOT đổi trạng thái duyệt (món bị từ chối vẫn bị từ chối), MUST NOT cần duyệt lại; đặt đúng giá trị đang có MUST thành công và giữ nguyên, và MUST NOT đòi số phiên bản. Món chờ duyệt và món đã bị gỡ MUST NOT đổi cờ này được; yêu cầu bị từ chối và món không đổi.
- **FR-025**: Chủ quán MUST xóa được món của mình ở mọi trạng thái (chờ duyệt, đã duyệt, bị từ chối, đã bị gỡ); xóa MUST là xóa mềm (ghi thời điểm xóa, giữ bản ghi). Món đã xóa mềm MUST biến mất khỏi danh sách của chủ quán và hàng chờ Admin, MUST NOT hiển thị với khách, MUST NOT khôi phục được. Xóa món đang chờ duyệt MUST đưa món ra khỏi hàng chờ của Admin; Admin xử lý món vừa bị xóa MUST nhận phản hồi như món không tồn tại và MUST NOT ghi sự kiện.

**Kiểm duyệt của Admin (UC32)**

- **FR-026**: Admin MUST xem được danh sách món chờ duyệt: chỉ gồm món chờ duyệt chưa xóa; mỗi dòng gồm mã món, tên món, giá, tên quán, mã quán, thời điểm gửi và loại yêu cầu: **món mới** (món chưa từng có quyết định của Admin) hoặc **món sửa lại** (món đã từng được duyệt hoặc bị từ chối rồi được chủ quán sửa và gửi lại). **Thời điểm gửi** là thời điểm gần nhất món vào trạng thái chờ duyệt (tạo món, hoặc sửa hay đổi giá rồi gửi lại); không đổi trong lúc món chờ duyệt (FR-018). Thứ tự: thời điểm gửi tăng dần (sớm nhất trước), cùng thời điểm thì theo mã món tăng dần. Hàng chờ MUST phân trang mặc định 20 dòng mỗi trang, tối đa 100, trang bắt đầu từ 0 (tham số vượt giới hạn hoặc không hợp lệ bị báo lỗi theo trường).
- **FR-027**: Admin MUST xem được chi tiết một món theo mã (UC32.1) ở mọi trạng thái (chờ duyệt, đã duyệt, bị từ chối, đã bị gỡ) miễn chưa xóa mềm: tên, mô tả, giá, ảnh, danh mục, cờ còn/hết món, trạng thái, lý do, người và thời điểm xử lý (nếu có), thông tin quán (tên, địa chỉ, số điện thoại); xem được ảnh món (FR-037b).
- **FR-027a**: Admin MUST xem được danh sách món của một quán theo mã quán: mọi món chưa xóa mềm ở mọi trạng thái, lọc tùy chọn theo một trạng thái, mỗi dòng gồm mã món, tên, giá, trạng thái, cờ còn/hết món, thời điểm cập nhật; phân trang mặc định 20, tối đa 100, trang bắt đầu từ 0; thứ tự ổn định (chốt ở plan). Mã quán không tồn tại MUST cho phản hồi "không tìm thấy". Hai đường này chỉ đọc, chỉ cho `ADMIN`.
- **FR-028**: Admin MUST duyệt được món chờ duyệt: món thành đã duyệt, hệ thống ghi người duyệt và thời điểm duyệt, xóa lý do cũ nếu có, món rời hàng chờ.
- **FR-029**: Admin MUST từ chối được món chờ duyệt kèm lý do bắt buộc (không trống sau khi bỏ khoảng trắng hai đầu, tối đa 500 ký tự): món thành bị từ chối, hệ thống ghi lý do, người và thời điểm; thiếu hoặc sai lý do MUST bị từ chối thao tác và món MUST không đổi.
- **FR-030**: Admin MUST gỡ được món đã duyệt vi phạm (UC32.3) kèm lý do bắt buộc (cùng quy tắc FR-029): món thành đã bị gỡ, ghi lý do, người và thời điểm, ẩn khỏi khách. Đã bị gỡ là trạng thái cuối: muốn bán lại phải tạo món mới (mã mới, duyệt từ đầu). Gỡ món MUST NOT tự hủy đăng ký Flash Sale của món.
- **FR-031**: Duyệt hoặc từ chối món không ở trạng thái chờ duyệt, hoặc gỡ món không ở trạng thái đã duyệt, MUST bị từ chối với báo "đã được xử lý" (hoặc trạng thái không hợp lệ) và MUST NOT đổi dữ liệu hay ghi sự kiện. Hai Admin xử lý đồng thời cùng một món MUST cho đúng một kết quả thành công. Món đã xóa mềm MUST cho phản hồi như không tồn tại.
- **FR-032**: Món chỉ được coi là hiển thị với khách khi đã duyệt, chưa xóa mềm; món chờ duyệt, bị từ chối, đã bị gỡ hoặc đã xóa mềm MUST NOT thỏa điều kiện này. Cờ còn/hết món không thay đổi điều kiện duyệt.

**Sự kiện (Transactional Outbox)**

- **FR-033**: Khi Admin duyệt món, hệ thống MUST ghi một sự kiện `DishApproved` (mã món, mã quán, mã chủ quán, tên món, thời điểm duyệt); khi từ chối món MUST ghi một sự kiện `DishRejected` (cùng trường, kèm lý do), vào bảng outbox ở trạng thái chờ phát, **cùng giao dịch** với việc đổi trạng thái: hoặc cả hai cùng tồn tại hoặc không cái nào. Mọi thao tác khác (tạo, sửa, đổi giá, còn/hết món, xóa, quản lý danh mục, gỡ món) MUST NOT ghi sự kiện; thao tác thất bại hoặc bị chặn (kể cả "đã được xử lý") MUST NOT ghi sự kiện. Tên trường chính xác chốt ở plan. Gỡ món chưa có sự kiện (`DishRemoved` là Could, ĐM-03); chủ quán thấy trạng thái và lý do khi mở danh sách món.
- **FR-034**: Hệ thống MUST NOT phát sự kiện lên Kafka và MUST NOT gửi thông báo ở tính năng này; sự kiện giữ trạng thái chờ phát.

**Tệp: ảnh món**

- **FR-035**: Ảnh món MUST chỉ chấp nhận ảnh JPEG hoặc PNG xác định bằng nội dung thật (dấu hiệu đầu tệp), MUST NOT chỉ tin `Content-Type` người gửi khai báo; `Content-Type` khai báo mâu thuẫn với nội dung thật MUST bị từ chối (khai báo rỗng hoặc `application/octet-stream` coi như không khai báo). Đuôi tệp và tên tệp người gửi MUST bị bỏ qua hoàn toàn (tên lưu do hệ thống sinh, FR-036). Dung lượng tối đa 5 MiB (5 242 880 byte) mỗi ảnh; ảnh rỗng (0 byte) hoặc vượt giới hạn MUST bị từ chối kèm lỗi tại trường ảnh.
- **FR-036**: Tệp ảnh MUST được lưu ở thư mục cấu hình được với tên do hệ thống sinh (không chứa tên người dùng đặt), đuôi lấy từ loại nội dung đã xác định bằng nội dung thật; 005 không lưu tên tệp gốc. Đường dẫn nội bộ MUST NOT xuất hiện trong phản hồi. Thứ tự MUST là ghi tệp rồi mới ghi cơ sở dữ liệu, và MUST dọn tệp của lần ghi đó nếu giao dịch lỗi hoặc rollback.
- **FR-037**: Hệ thống MUST phục vụ ảnh món qua hai đường tách biệt: (a) đường công khai, không cần đăng nhập, chỉ trả ảnh của món đã duyệt và chưa xóa mềm; ảnh của món ở trạng thái khác, món đã xóa mềm hoặc món không tồn tại MUST cho cùng một phản hồi "không tìm thấy"; (b) đường có đăng nhập cho chủ quán sở hữu món (mọi món chưa xóa của quán mình) và Admin (mọi món chưa xóa); người khác MUST nhận phản hồi như món không tồn tại. Phản hồi ảnh MUST có loại nội dung đã xác định lúc lưu, MUST NOT cho trình duyệt hiểu nhầm tệp thành trang web và MUST NOT lộ đường dẫn nội bộ. Bộ nhớ đệm của trình duyệt cho đường (a) MUST NOT làm ảnh của món vừa bị gỡ hoặc bị sửa còn hiển thị lâu hơn thời hạn ngắn (giá trị chốt ở plan).

**Đồng thời**

- **FR-038**: Thay đổi đồng thời lên cùng một món (giữa hai thao tác của chủ quán, hoặc giữa thao tác của chủ quán và quyết định của Admin) MUST được xử lý lần lượt bằng khóa dòng, cộng khóa lạc quan cho thao tác mang `version`. Người đến sau MUST bị từ chối và không ghi đè khi thao tác của họ mang `version` cũ (sửa món, đổi giá, đổi danh mục, FR-021) hoặc bị trạng thái tại thời điểm xử lý chặn (FR-018 đến FR-024, FR-031). Xóa món và đánh dấu còn/hết món không đòi `version`: chúng được xử lý theo trạng thái tại thời điểm xử lý (FR-024, FR-025) nên có thể thành công sau một thao tác khác. Quyết định của Admin MUST được xử lý theo trạng thái tại thời điểm xử lý (FR-031) và MUST NOT bị yêu cầu sửa đồng thời ghi đè.

**Gateway và dữ liệu**

- **FR-039**: Gateway MUST được cấu hình tối thiểu cho các đường mới: quy tắc vai trò hiện có của 004 (`MERCHANT` cho nhóm đường của chủ quán, `ADMIN` cho nhóm đường quản trị) MUST được tận dụng nếu đường mới nằm trong các nhóm đó; đường tải tệp MUST có giới hạn kích thước thân yêu cầu đủ cho một ảnh 5 MiB cộng phần biểu mẫu (giá trị chốt ở plan, giữ giới hạn hiện tại cho các đường khác); đường ảnh công khai mới của FR-037(a) MUST khớp chính xác theo mẫu một món, không dùng ký tự đại diện; các đường còn lại MUST cần đăng nhập. Nếu cấu hình Gateway đổi, MUST cập nhật hợp đồng Gateway của tính năng 001.
- **FR-040**: Dữ liệu MUST nằm trong cơ sở dữ liệu riêng của restaurant-service theo cấu trúc đã có ở `V1`, `V2` (các bảng danh mục món và món; bảng giấy tờ món không dùng ở 005); MUST NOT sửa `V1`, `V2`; migration mới `V3` MUST được thêm để bảo đảm ở cơ sở dữ liệu việc tên danh mục không trùng trong một quán theo FR-006 (không phân biệt hoa thường), và MUST NOT làm hỏng ràng buộc có sẵn ở `V1`; mọi thay đổi cấu trúc khác nếu cần (ví dụ để đánh dấu "món mới" và "món sửa lại") cũng MUST là migration mới; MUST NOT đọc hay ghi cơ sở dữ liệu của service khác và MUST NOT gọi identity-service.
- **FR-041**: Tiền MUST là số nguyên đồng; thời gian MUST theo UTC; trạng thái duyệt của món MUST là một trong chờ duyệt, đã duyệt, bị từ chối, đã bị gỡ. Lý do MUST bắt buộc khi bị từ chối hoặc bị gỡ.
- **FR-042**: Kiểm thử MUST gồm kiểm thử tự động với PostgreSQL thật qua Testcontainers và kịch bản kiểm đầu-cuối qua Gateway thật (có script và quickstart như 004).

### Key Entities

- **Danh mục món**: Thuộc đúng một quán; tên (không trùng trong quán), thứ tự hiển thị. Khác loại hình quán. Xóa danh mục không xóa món.
- **Món ăn**: Thuộc đúng một quán và tùy chọn một danh mục của chính quán; tên, mô tả, giá (đồng), ảnh; trạng thái duyệt (chờ duyệt, đã duyệt, bị từ chối, đã bị gỡ) kèm lý do, người và thời điểm xử lý; cờ còn/hết món; thời điểm xóa mềm; số phiên bản cho khóa lạc quan. Điểm đánh giá, số lượt đánh giá và văn bản tìm kiếm có trong dữ liệu nhưng ngoài phạm vi (do tính năng sau hoặc do hệ thống tự điền).
- **Sự kiện chờ phát (outbox)**: Bản ghi cho chủ đề `restaurant-events`, ghi cùng giao dịch với thay đổi trạng thái; ở 005 chỉ được ghi, chưa phát; ở 005 gồm `DishApproved` và `DishRejected`.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Chủ quán thêm được một món đầy đủ (thông tin và ảnh 5 MiB) và thấy món ở trạng thái chờ duyệt trong một lần gửi, dưới 5 giây ở điều kiện bình thường trên máy phát triển (5 MiB = 5 242 880 byte).
- **SC-002**: Admin đi từ hàng chờ tới quyết định cuối cho một món trong đúng 3 lời gọi: mở hàng chờ, mở chi tiết món, duyệt hoặc từ chối (không kể tải ảnh để xem).
- **SC-003**: 100% lần tạo hoặc sửa món bị lỗi giữa chừng (lỗi lưu tệp, lỗi ghi dữ liệu, tệp sai) không để lại món nửa chừng, thay đổi nửa chừng, sự kiện hay tệp mồ côi (kiểm bằng kịch bản lỗi).
- **SC-004**: 100% món sau khi bị sửa tên, mô tả hoặc ảnh, bị từ chối, bị gỡ hoặc bị xóa không còn thỏa điều kiện hiển thị với khách (đã duyệt và chưa xóa) cho tới khi (nếu có thể) được Admin duyệt lại.
- **SC-005**: 100% lần đổi giá và đánh dấu còn/hết món trên món đã duyệt giữ nguyên trạng thái đã duyệt, có hiệu lực ngay và không đưa món vào hàng chờ của Admin.
- **SC-006**: Khi hai Admin cùng xử lý một món, 100% lượt thử cho đúng một kết quả thành công và một thông báo "đã được xử lý".
- **SC-007**: 100% yêu cầu của chủ quán nhằm vào danh mục hoặc món của quán khác bị chặn, và người thử không phân biệt được "không có" với "của người khác" (cùng nội dung phản hồi).
- **SC-008**: 100% tệp không phải loại cho phép theo nội dung thật (kể cả tệp đổi đuôi hoặc khai báo giả) và 100% tệp vượt giới hạn dung lượng bị từ chối; không tệp nào ngoài loại cho phép được lưu vào kho.
- **SC-009**: 100% lần xóa danh mục giữ nguyên toàn bộ món thuộc nó, trạng thái duyệt và còn/hết món của chúng không đổi.
- **SC-010**: Một món bị từ chối rồi sửa và gửi lại được ít nhất 3 vòng liên tiếp mà món luôn về đúng trạng thái chờ duyệt, lý do cũ biến mất và món xuất hiện lại trong hàng chờ với loại "món sửa lại".
- **SC-011**: Kịch bản kiểm thử tự động qua cơ sở dữ liệu thật và kịch bản đầu-cuối qua Gateway thật bao phủ mọi đường thành công và mọi lỗi chính nêu trong các Acceptance Scenarios; tất cả đều đạt.

## Assumptions

- **Phụ thuộc đã có**: tính năng 004 (nhà hàng, trạng thái duyệt quán, tạo quán, danh tính chủ quán), Gateway của 001, 002 và 004 (xác thực token, header `X-User-Id`, `X-User-Roles`, route `restaurant-service` với tiền tố `/api/restaurant-service`, quy tắc vai trò `MERCHANT` cho nhóm đường của chủ quán và `ADMIN` cho nhóm đường quản trị), cấu trúc dữ liệu `V1`, `V2` của `restaurant_db` (các bảng danh mục món, món, giấy tờ món và bảng outbox đã có), hạ tầng Docker, Eureka, kho tệp cấu hình được của 004.
- **Chủ quán và Admin đã có tài khoản và đăng nhập**: restaurant-service không gọi identity-service; chỉ dùng mã người dùng từ danh tính Gateway gắn.
- **Phạm vi thao tác thực đơn của Admin**: hàng chờ, xem chi tiết một món theo mã, danh sách món của một quán, duyệt, từ chối, gỡ (đã chốt ở clarify).
- **Sắp xếp món**: 005 chỉ sắp xếp danh mục (UC24.1 và mô tả đầu vào); thứ tự món trong danh mục không có thao tác riêng ở 005 (món liệt kê theo một thứ tự ổn định do hệ thống chọn ở bước plan).
- **Gửi lại món bị từ chối**: là sửa món (tên, mô tả hoặc ảnh) hoặc đổi giá (FR-023) rồi món tự về chờ duyệt, theo UC24, luồng thay thế 3b (hành vi của UC24.3). Không có thao tác "gửi lại" riêng không kèm thay đổi; muốn gửi lại thì sửa ít nhất một trường (tên, mô tả, ảnh hoặc giá). Có thể hỏi lại nếu sinh viên muốn thao tác riêng.
- **Ảnh món**: chấp nhận JPEG và PNG (ảnh đúng định dạng, UC24 bước 6). Bắt buộc khi tạo món, giữ ảnh cũ khi sửa không gửi ảnh (đã chốt); cách phục vụ: FR-037; dung lượng tối đa 5 MiB (FR-035).
- **Số phiên bản**: theo mẫu 004, sửa món, đổi giá và đổi danh mục mang `version`; đánh dấu còn/hết món lặp lại được nên không đòi `version`; thao tác của Admin kiểm theo trạng thái tại thời điểm xử lý. Danh mục món không có cột phiên bản nên không có khóa lạc quan riêng; trùng tên được bắt bằng ràng buộc duy nhất của cơ sở dữ liệu.
- **Đơn vị dung lượng**: MiB = 1 048 576 byte; dùng cho giới hạn dung lượng ảnh (5 MiB).
- **Tiền**: số nguyên đồng; giá lớn hơn 0 (ràng buộc có sẵn ở `V1`).
- **Phân trang, sắp xếp, trần dữ liệu**: giá tối đa 10 000 000 đồng, ảnh tối đa 5 MiB, không giới hạn số danh mục và số món mỗi quán (đã chốt); thứ tự hàng chờ ở FR-026; phân trang mặc định 20, tối đa 100, trang bắt đầu từ 0 cho danh sách món của chủ quán và hàng chờ của Admin (đã chốt, như 004); danh sách danh mục trả đủ, không phân trang, vì việc sắp xếp thứ tự (FR-008) cần thấy toàn bộ danh mục.
- **Sự kiện và thông báo**: tiến trình phát outbox lên Kafka và notification-service làm ở tính năng sau; chủ quán biết kết quả duyệt bằng cách mở danh sách món (không có thông báo chủ động).
- **Chủ đề sự kiện**: `restaurant-events` (cùng chủ đề với sự kiện nhà hàng của 004); tên trường của `DishApproved` và `DishRejected` chốt ở plan.
- **Kiểm thử (đã chốt)**: PostgreSQL thật qua Testcontainers; kịch bản qua Gateway thật như 004; cập nhật hợp đồng Gateway 001 nếu cấu hình Gateway đổi.
- **Ngoài phạm vi (đã chốt)**: ảnh quán (logo, ảnh bìa), mô tả quán, giờ mở/đóng cửa (đã chốt ở clarify, như 004); giấy tờ của món (UC24.5, hoãn ở phiên làm rõ 2026-11-25; việc sửa giấy tờ làm món về chờ duyệt thuộc tính năng sau); khách xem, tìm kiếm, lọc quán và thực đơn (UC01, UC02, UC03); cache Redis đọc thực đơn và việc xóa cache thực đơn khi thay đổi (chuyển sang 006, cùng lúc có cache đọc); đánh giá (UC04, UC20, UC29, UC36); quản lý loại hình qua giao diện (UC33); đăng ký món Flash Sale (UC27, UC35) và việc có chặn sửa món đang đăng ký; job phát outbox lên Kafka; thông báo; giao diện frontend; mọi thay đổi ở identity-service; hồ sơ nhà hàng (đã xong ở 004).
