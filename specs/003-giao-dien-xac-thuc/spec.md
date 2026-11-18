# Feature Specification: Giao diện xác thực

**Feature Branch**: `003-giao-dien-xac-thuc`

**Created**: 2026-11-18

**Status**: Draft

**Input**: User description: "Giao diện xác thực (tính năng 003-giao-dien-xac-thuc) – frontend đầu tiên của hệ thống: đăng ký khách hàng, tạo tài khoản đối tác nhà hàng (chỉ bước tài khoản), đăng nhập, chuyển đúng khu vực theo vai trò, giữ phiên khi tải lại và quá 15 phút, đăng xuất; chặn trang theo đăng nhập và vai trò; nền móng giao diện (giai đoạn A) và trang dev." Phạm vi: giao diện cho UC06, UC07 (bước tài khoản), UC08 trên nền API của tính năng 002.

## Clarifications

### Session 2026-11-18

- Đã chốt sẵn (sinh viên, không hỏi lại): đăng nhập sai thì xóa ô mật khẩu và đưa con trỏ vào đó; đăng ký lỗi thì giữ mọi ô trừ mật khẩu.
- Đã chốt sẵn: sinh viên đồng ý thêm React Router, react-hook-form và zod; chưa thêm thư viện STOMP (thuộc tính năng thông báo).
- Q: Sau đăng ký thành công, giao diện thể hiện thế nào để người dùng đăng nhập? → A: chuyển sang `/dang-nhap` kèm thông báo thành công, điền sẵn email (qua trạng thái điều hướng nội bộ, không qua đường dẫn), con trỏ vào ô mật khẩu; không tự đăng nhập; áp dụng cho cả khách hàng và đối tác.
- Q: Chủ nhà hàng đăng nhập xong được đưa tới trang giữ chỗ nào? → A: luôn `/nha-hang/ho-so` (một trang giữ chỗ "Hồ sơ quán", ghi rõ hồ sơ khai ở bước sau); `/nha-hang/tong-quan` do tính năng hồ sơ quán thêm khi quán đã duyệt.
- Q: Khi chưa đăng nhập (kể cả sau đăng xuất), trang `/` hiện gì? → A: trang giữ chỗ công khai, khung khách hàng tối giản (thanh trên + nội dung, chưa tab dưới); thanh trên có "Đăng nhập", "Đăng ký"; nội dung có liên kết "Đăng ký đối tác"; đã đăng nhập thì thanh trên hiện tên và "Đăng xuất" (FR-017a).
- Q: Frontend có kiểm thử tự động không? → A: có, mức đơn vị và thành phần cho logic rủi ro cao (FR-031); giao diện và luồng đầu-cuối kiểm bằng kịch bản tay và ảnh chụp; công cụ do bước plan đề xuất.
- Q: Dữ liệu mẫu của trang dev ở quy mô nào? → A: bộ nhỏ có kiểu (khoảng 4–6 quán, vài món mỗi quán) phủ đủ trường hợp biên của mục 11.1; ảnh dùng khung ảnh trung tính thống nhất; bộ đủ 12 quán làm cùng trang chủ ở tính năng sau.
- Chỉnh sau `/speckit-analyze` (2026-11-18, sinh viên duyệt): tài khoản bị khóa khi khôi phục hoặc làm mới phiên → "Tài khoản đã bị khóa"; phiên hết hạn hoặc bị thu hồi → "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại" (US5 kịch bản 5, FR-020). Đăng xuất giữ nguyên spec: về `/`, hoặc `/dang-nhap` nếu đang ở khu cần đăng nhập (US7 kịch bản 1). Người dùng không có vai trò nào biết có khu mặc định `/` và xem `/` như người đã đăng nhập (tên và "Đăng xuất"); ở `/nha-hang` và `/quan-tri` vẫn là "không có quyền". Quyết định này đã được ghi vào FR-016 và mục Edge Cases (chỉnh sau analyze lần hai, 2026-11-18).
- Giữ nguyên mặc định US5 kịch bản 5 (phiên hết hạn → về `/dang-nhap` kèm thông báo và quay lại trang dở), US7 kịch bản 4 (đăng xuất đồng bộ giữa các tab) và kịch bản 5 (xóa phiên ở máy dù máy chủ lỗi, báo rõ), vì sinh viên không phản đối.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Nền móng giao diện được sinh viên duyệt bằng ảnh chụp (Priority: P1)

Là sinh viên (người duyệt), tôi cần thấy bộ màu, font, bo góc, khoảng cách và các thành phần cốt lõi (nút, thẻ món, thẻ quán, giá, huy hiệu trạng thái, ô nhập, hộp thoại xác nhận, đếm ngược) hiển thị ở mọi trạng thái trên một trang chỉ dành cho nhà phát triển, bằng dữ liệu mẫu giống thật, ở hai kích thước màn hình, **trước khi** các trang đăng nhập và đăng ký được dựng.

**Why this priority**: Đây là cổng duyệt bắt buộc của giai đoạn A (mục 11.3 file quy luật giao diện). Mọi trang của tính năng này và các tính năng giao diện sau đều dùng lại nền móng; sai ở đây thì sai ở mọi trang.

**Independent Test**: Mở trang `/dev/thanh-phan` ở bản phát triển, đối chiếu từng thành phần ở từng trạng thái; chụp ở 390px và 1280px rộng; xác nhận trang này không tồn tại ở bản demo.

**Acceptance Scenarios**:

1. **Given** ứng dụng chạy ở chế độ phát triển, **When** mở `/dev/thanh-phan`, **Then** thấy đủ 6–8 thành phần cốt lõi, mỗi thành phần ở mọi trạng thái của nó (bình thường, đang tải, bị khóa, lỗi, tên dài, hết món, đang giảm giá… tùy thành phần), dùng dữ liệu mẫu có nghĩa (tên món và quán tiếng Việt thật, giá tiền thật, không "Món 1", không "Lorem ipsum").
2. **Given** ứng dụng chạy ở chế độ demo (bản build phát hành), **When** mở `/dev/thanh-phan`, **Then** trang không tồn tại (hiện trang không tìm thấy), không lộ gì của trang dev.
3. **Given** giai đoạn A đã dựng xong, **When** Claude hoàn tất, **Then** Claude dừng, đưa ảnh chụp thật của trang dev ở 390px và 1280px cho sinh viên duyệt và **không** dựng các trang xác thực cho đến khi sinh viên duyệt.
4. **Given** không chụp được ảnh trình duyệt, **When** báo cáo giai đoạn A, **Then** Claude nói rõ không chụp được và nhờ sinh viên gửi ảnh; không tuyên bố giao diện "đã đẹp" hay "đúng thiết kế".
5. **Given** mọi màu, font, bo góc dùng trong thành phần, **When** kiểm tra, **Then** tất cả đến từ một bộ biến theme duy nhất theo đúng mục 5 của file quy luật; không có mã màu tùy ý và không có thư viện giao diện ngoài danh sách cho phép.

---

### User Story 2 - Người dùng đăng nhập và vào đúng khu vực theo vai trò (Priority: P1)

Là người dùng đã có tài khoản (khách hàng, chủ nhà hàng hoặc quản trị viên), tôi mở `/dang-nhap`, nhập email và mật khẩu, bấm "Đăng nhập" và được đưa tới khu vực phù hợp với vai trò của mình: khách hàng tới trang chủ `/`, chủ nhà hàng tới khu `/nha-hang/...`, quản trị viên tới `/quan-tri/tong-quan`. Ở các khu này, tính năng chỉ có trang giữ chỗ hiển thị tên tôi và vai trò, kèm nút đăng xuất.

**Why this priority**: Đăng nhập là cổng vào của mọi tính năng cần danh tính; có nó (cùng tài khoản quản trị viên có sẵn) là đã có một lát cắt demo được.

**Independent Test**: Dùng tài khoản quản trị viên có sẵn (và hai tài khoản khách hàng, chủ nhà hàng tạo trước) đăng nhập trên trang `/dang-nhap`; xác nhận mỗi vai trò đến đúng trang và trang hiển thị đúng tên, vai trò.

**Acceptance Scenarios**:

1. **Given** khách vãng lai ở `/dang-nhap`, **When** nhập email và mật khẩu của tài khoản khách hàng rồi bấm "Đăng nhập", **Then** được chuyển tới `/` (trang giữ chỗ khách hàng) và thấy tên mình.
2. **Given** tài khoản chủ nhà hàng, **When** đăng nhập thành công, **Then** được chuyển tới `/nha-hang/ho-so` và thấy trang giữ chỗ chủ nhà hàng.
3. **Given** tài khoản quản trị viên, **When** đăng nhập thành công, **Then** được chuyển tới `/quan-tri/tong-quan`.
4. **Given** email đúng nhưng mật khẩu sai, hoặc email không tồn tại, **When** bấm "Đăng nhập", **Then** hiện đúng một thông báo chung "Email hoặc mật khẩu không đúng" (không phân biệt hai trường hợp, không lộ email có tồn tại), người dùng ở lại trang, ô mật khẩu được xóa trắng và con trỏ được đưa vào đó để nhập lại; ô email giữ nguyên.
5. **Given** tài khoản bị khóa, **When** nhập đúng thông tin, **Then** hiện thông báo "Tài khoản đã bị khóa" và không đăng nhập.
6. **Given** người dùng bị chặn ở một trang cần đăng nhập rồi được đưa tới `/dang-nhap`, **When** đăng nhập thành công, **Then** quay lại đúng trang đã định vào nếu vai trò được phép vào trang đó; nếu không thì vào khu mặc định của vai trò.
7. **Given** đang bấm "Đăng nhập" và yêu cầu chưa xong, **When** người dùng bấm lại hoặc nhấn Enter, **Then** nút bị khóa, không gửi yêu cầu thứ hai, có dấu hiệu đang xử lý.
8. **Given** email trống hoặc sai định dạng, hoặc mật khẩu trống, **When** bấm "Đăng nhập", **Then** lỗi hiện ngay dưới đúng ô, không gửi yêu cầu.
9. **Given** người dùng đã đăng nhập, **When** mở `/dang-nhap`, `/dang-ky` hoặc `/dang-ky-doi-tac`, **Then** được chuyển tới khu mặc định của vai trò mình.

---

### User Story 3 - Khách vãng lai đăng ký tài khoản khách hàng (Priority: P1)

Là khách vãng lai, tôi mở `/dang-ky`, nhập họ tên, email, số điện thoại, mật khẩu để tạo tài khoản khách hàng. Đăng ký xong tôi được báo thành công và đưa tới bước đăng nhập (đăng ký không tự đăng nhập cho tôi).

**Why this priority**: Không có tài khoản thì khách không dùng được hệ thống; đây là điểm vào đầu tiên của người dùng thật.

**Independent Test**: Điền form hợp lệ, xác nhận tài khoản được tạo và người dùng đăng nhập được bằng chính tài khoản đó; thử từng lỗi để xác nhận mỗi lỗi hiện đúng ô.

**Acceptance Scenarios**:

1. **Given** khách vãng lai ở `/dang-ky`, **When** nhập họ tên, email, số điện thoại, mật khẩu hợp lệ và bấm "Đăng ký", **Then** được chuyển sang `/dang-nhap`, thấy thông báo thành công ở đầu form ("Tạo tài khoản thành công, mời bạn đăng nhập"), ô email điền sẵn email vừa đăng ký và con trỏ ở ô mật khẩu; email không xuất hiện trên đường dẫn; tải lại trang thì thông báo và email điền sẵn mất, form đăng nhập trống như bình thường.
2. **Given** dữ liệu sai (họ tên trống hoặc quá 100 ký tự, email sai định dạng, số điện thoại không đúng 10 chữ số bắt đầu bằng 0, mật khẩu không đạt quy tắc), **When** bấm "Đăng ký", **Then** lỗi hiện ngay dưới đúng ô; thông báo mật khẩu nêu rõ quy tắc (8–64 ký tự, chỉ chữ không dấu, chữ số và ký hiệu, không dấu cách, có ít nhất một chữ cái và một chữ số).
3. **Given** email đã được dùng, **When** gửi đăng ký, **Then** "Email đã được dùng" hiện dưới ô email; nếu số điện thoại đã được dùng thì "Số điện thoại đã được dùng" hiện dưới ô số điện thoại; cả hai trùng thì hiện cả hai; mọi ô đã nhập được giữ lại trừ ô mật khẩu bị xóa trắng (người dùng chỉ phải nhập lại mật khẩu).
4. **Given** số điện thoại nhập dạng `0901 234 567` hoặc `0901.234.567`, **When** gửi đăng ký, **Then** được chấp nhận như `0901234567`.
5. **Given** ô mật khẩu, **When** người dùng muốn kiểm tra điều mình gõ, **Then** có nút hiện/ẩn mật khẩu thao tác được bằng bàn phím và có nhãn.
6. **Given** đang gửi đăng ký, **When** bấm lại, **Then** nút gửi bị khóa, không tạo hai tài khoản.

---

### User Story 4 - Khách vãng lai tạo tài khoản đối tác nhà hàng (Priority: P2)

Là người muốn bán hàng trên hệ thống, tôi mở `/dang-ky-doi-tac`, nhập họ tên chủ quán, email, số điện thoại, mật khẩu để tạo tài khoản chủ nhà hàng. Trang chỉ làm bước tài khoản; việc khai hồ sơ quán và giấy tờ thuộc tính năng khác và được nói rõ cho người dùng.

**Why this priority**: Cần cho phía đối tác nhưng chỉ dùng được cùng luồng đăng nhập; không chặn lát cắt khách hàng.

**Independent Test**: Tạo tài khoản đối tác, đăng nhập bằng tài khoản đó, xác nhận được đưa vào khu chủ nhà hàng.

**Acceptance Scenarios**:

1. **Given** khách vãng lai ở `/dang-ky-doi-tac`, **When** nhập thông tin hợp lệ và bấm gửi, **Then** tài khoản chủ nhà hàng được tạo và người dùng được chuyển sang `/dang-nhap` theo đúng cách của đăng ký khách hàng (thông báo thành công, email điền sẵn, con trỏ ở ô mật khẩu).
2. **Given** trang đăng ký đối tác, **When** người dùng đọc trang, **Then** thấy rõ đây là bước tạo tài khoản và hồ sơ quán sẽ khai sau khi đăng nhập (không có ô hay bước hồ sơ quán giả).
3. **Given** email hoặc số điện thoại trùng, hoặc dữ liệu sai, **When** gửi, **Then** lỗi hiển thị theo từng ô giống đăng ký khách hàng.
4. **Given** trang `/dang-ky` và `/dang-ky-doi-tac`, **When** người dùng cần chuyển giữa các trang, **Then** có liên kết chuyển qua lại với `/dang-nhap` và giữa khách hàng với đối tác.

---

### User Story 5 - Phiên đăng nhập được giữ khi tải lại và tự gia hạn (Priority: P2)

Là người đã đăng nhập, tôi tải lại trang, mở thêm tab mới, hoặc để ứng dụng quá 15 phút rồi thao tác tiếp mà không phải nhập lại mật khẩu. Khi phiên thật sự hết (quá 7 ngày, bị thu hồi, tài khoản bị khóa) tôi được đưa về đăng nhập kèm thông báo rõ ràng.

**Why this priority**: Không có tính năng này, người dùng phải đăng nhập lại mỗi 15 phút hoặc mỗi lần tải trang, làm hỏng mọi tính năng sau.

**Independent Test**: Đăng nhập, tải lại trang, mở tab mới, đợi quá hạn truy cập (hoặc làm hạn truy cập hết trong môi trường thử), thao tác tiếp và xác nhận vẫn đăng nhập; sau đó thu hồi phiên và xác nhận bị đưa về đăng nhập.

**Acceptance Scenarios**:

1. **Given** đã đăng nhập, **When** tải lại trang bất kỳ, **Then** người dùng vẫn đăng nhập và ở lại đúng trang, không thấy form đăng nhập nháy lên giữa chừng (có trạng thái đang khôi phục phiên).
2. **Given** đã đăng nhập ở một tab, **When** mở tab mới vào hệ thống, **Then** tab mới cũng đang đăng nhập.
3. **Given** quyền truy cập đã hết hạn (quá 15 phút), **When** người dùng thao tác cần máy chủ, **Then** hệ thống tự gia hạn một lần bằng phiên đang lưu rồi thực hiện lại thao tác, người dùng không thấy lỗi và không phải nhập lại mật khẩu.
4. **Given** nhiều thao tác cùng lúc gặp hết hạn, **When** tự gia hạn, **Then** chỉ có một lần gia hạn, các thao tác còn lại chờ rồi dùng kết quả đó.
5. **Given** phiên không còn hợp lệ (quá 7 ngày, đã đăng xuất ở thiết bị này, bị thu hồi) hoặc tài khoản bị khóa, **When** gia hạn thất bại, **Then** dữ liệu phiên ở máy bị xóa, người dùng được đưa tới `/dang-nhap` kèm thông báo đúng nguyên nhân: tài khoản bị khóa → "Tài khoản đã bị khóa"; phiên hết hạn hoặc bị thu hồi → "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"; và sau khi đăng nhập lại (tài khoản không bị khóa) thì quay về trang đang dở nếu được phép.
6. **Given** lỗi tạm thời (mất mạng, máy chủ không phản hồi) khi gia hạn hoặc khôi phục phiên, **When** xảy ra, **Then** người dùng **không** bị đăng xuất; thấy thông báo lỗi mạng kèm nút thử lại, phiên chỉ bị xóa khi máy chủ khẳng định phiên không hợp lệ.
7. **Given** phản hồi "sai email hoặc mật khẩu" khi đăng nhập, **When** nhận được, **Then** hệ thống không coi đó là hết phiên và không thử gia hạn (hai loại "từ chối" khác nhau phải phân biệt được).
8. **Given** giờ trên máy người dùng sai lệch, **When** hệ thống quyết định có cần gia hạn không, **Then** quyết định dựa vào phản hồi của máy chủ chứ không dựa vào đồng hồ máy khách.

---

### User Story 6 - Chặn trang theo đăng nhập và vai trò (Priority: P2)

Là người dùng, khi tôi vào một trang không dành cho mình, tôi được dẫn hợp lý: chưa đăng nhập thì được đưa tới đăng nhập (rồi quay lại), sai vai trò thì thấy trang "không có quyền" có lối quay về khu của mình.

**Why this priority**: Là trải nghiệm đúng đắn cho mọi tính năng sau; bảo mật thật vẫn ở Gateway và service.

**Independent Test**: Mở thẳng các đường dẫn `/nha-hang/...` và `/quan-tri/tong-quan` khi chưa đăng nhập, khi là khách hàng, khi là chủ nhà hàng, khi là quản trị viên; đối chiếu bảng dưới.

**Acceptance Scenarios**:

1. **Given** chưa đăng nhập, **When** mở `/nha-hang/...` hoặc `/quan-tri/tong-quan`, **Then** được chuyển tới `/dang-nhap` và sau khi đăng nhập quay lại đúng trang nếu vai trò được phép.
2. **Given** đăng nhập là khách hàng, **When** mở `/nha-hang/...` hoặc `/quan-tri/...`, **Then** thấy trang "không có quyền" (không bị đẩy ngầm đi nơi khác) có nút về khu của mình.
3. **Given** đăng nhập là chủ nhà hàng, **When** mở `/quan-tri/...`, **Then** thấy trang "không có quyền".
4. **Given** đăng nhập là quản trị viên, **When** mở `/nha-hang/...`, **Then** thấy trang "không có quyền".
5. **Given** đường dẫn không tồn tại, **When** mở, **Then** thấy trang "không tìm thấy" bằng tiếng Việt có lối về trang chủ.
6. **Given** người dùng sửa dữ liệu phiên trong trình duyệt để tự nhận vai trò khác, **When** thao tác cần máy chủ, **Then** máy chủ vẫn từ chối; việc chặn ở giao diện chỉ để trải nghiệm tốt, không phải biện pháp bảo mật.

---

### User Story 7 - Đăng xuất thiết bị hiện tại (Priority: P2)

Là người đã đăng nhập, tôi bấm "Đăng xuất" để kết thúc phiên của thiết bị này; phiên ở thiết bị khác không bị ảnh hưởng.

**Why this priority**: Yêu cầu bảo mật cơ bản, đặc biệt khi dùng máy chung.

**Independent Test**: Đăng nhập ở hai trình duyệt, đăng xuất ở một; xác nhận trình duyệt kia vẫn đăng nhập, trình duyệt vừa đăng xuất không dùng lại được phiên cũ kể cả khi mở tab mới hay nhấn nút quay lại.

**Acceptance Scenarios**:

1. **Given** đã đăng nhập, **When** bấm "Đăng xuất", **Then** phiên của thiết bị này bị thu hồi ở máy chủ, dữ liệu phiên ở máy bị xóa, người dùng về trang chủ ở chế độ khách vãng lai (hoặc `/dang-nhap` nếu đang ở khu cần đăng nhập).
2. **Given** vừa đăng xuất, **When** mở tab mới, tải lại hoặc nhấn quay lại, **Then** không còn đăng nhập và không xem lại được nội dung cần đăng nhập.
3. **Given** đăng xuất ở thiết bị A, **When** thiết bị B đang đăng nhập thao tác tiếp, **Then** phiên của thiết bị B không đổi.
4. **Given** đã đăng nhập ở nhiều tab của cùng trình duyệt, **When** đăng xuất ở một tab, **Then** các tab còn lại cũng trở về trạng thái chưa đăng nhập (ngay hoặc ở lần thao tác kế tiếp).
5. **Given** máy chủ không ghi nhận được việc đăng xuất (mất mạng, lỗi tạm thời), **When** bấm "Đăng xuất", **Then** phiên ở máy vẫn bị xóa ngay để người dùng không còn ở trạng thái đăng nhập, và người dùng được báo rõ nếu việc thu hồi ở máy chủ chưa chắc thành công (nên đăng nhập lại và đăng xuất lại khi có mạng).
6. **Given** đang gửi yêu cầu đăng xuất, **When** bấm lại, **Then** nút khóa, không gửi trùng.

---

### Edge Cases

- Gateway giới hạn tần suất (quá nhiều yêu cầu từ một địa chỉ): người dùng thấy thông báo "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút", nút gửi mở lại sau đó; không hiện lỗi chung chung.
- Máy chủ lỗi 5xx hoặc không trả lời khi đăng nhập/đăng ký: hiện thông báo nói rõ chuyện gì xảy ra và làm gì tiếp ("Hệ thống đang bận, thử lại sau"), giữ dữ liệu đã nhập, không mất hết form.
- Mất mạng khi gửi form: thông báo lỗi mạng kèm lối thử lại; không hiển thị "thành công" giả.
- Lỗi theo trường từ máy chủ (kể cả lỗi bất ngờ ở trường không có ô tương ứng): luôn hiển thị; lỗi không gắn được vào ô nào thì hiện thành thông báo chung ở đầu form.
- Dữ liệu phiên trong lưu trữ của trình duyệt bị xóa tay, hỏng hoặc bị sửa: coi như chưa đăng nhập, không làm trắng trang, không báo lỗi khó hiểu.
- Nhiều vai trò cùng một tài khoản (nếu có): lấy một khu mặc định theo thứ tự ưu tiên quản trị viên, rồi chủ nhà hàng, rồi khách hàng.
- Người dùng đăng nhập nhưng không có vai trò nào giao diện biết (danh sách vai trò rỗng hoặc vai trò lạ): khu mặc định là `/`, xem `/` như người đã đăng nhập; ở `/nha-hang` và `/quan-tri` vẫn hiện trang "không có quyền" (không chuyển hướng, không trắng trang).
- Địa chỉ quay lại sau đăng nhập chỉ chấp nhận đường dẫn nội bộ của ứng dụng; đường dẫn ngoài (tên miền khác) bị bỏ qua và người dùng vào khu mặc định.
- Người dùng vào `/dang-nhap` khi đang khôi phục phiên: không nháy form; chờ có kết quả rồi mới quyết định hiển thị form hay chuyển đi.
- Khi tài khoản bị khóa lúc đang dùng: lần gia hạn kế tiếp bị từ chối và người dùng về `/dang-nhap` với thông báo rõ; tài khoản bị khóa không vào lại được.
- Trình duyệt tự điền email/mật khẩu hoặc trình quản lý mật khẩu: form phải hoạt động đúng (nhãn và kiểu ô đúng chuẩn).
- Mật khẩu có ký tự ngoài tập cho phép (chữ có dấu, dấu cách, emoji): báo lỗi ngay ở giao diện, kèm quy tắc, trước khi gửi.
- Tên rất dài ở lời chào hoặc tên người dùng hiển thị: cắt gọn không vỡ bố cục ở 390px.
- Màn hình hẹp 390px: mọi trang dùng được bằng một tay, vùng bấm tối thiểu 44×44px, bàn phím ảo không che nút gửi.
- Màn hình 1280px: một cột ở giữa, không kéo giãn form quá rộng.

## Requirements *(mandatory)*

### Functional Requirements

**Nền móng giao diện (giai đoạn A)**

- **FR-001**: Hệ thống MUST có bộ theme duy nhất (màu, font hỗ trợ đủ dấu tiếng Việt, bo góc, khoảng cách) theo đúng mục 5 của `docs/frontend-quy-luat-giao-dien.md`; MUST NOT dùng mã màu tùy ý trong thành phần, gradient nhiều màu, hay thư viện giao diện ngoài danh sách cho phép.
- **FR-002**: Hệ thống MUST có 6–8 thành phần cốt lõi (nút, ô nhập, thẻ món, thẻ quán, giá, huy hiệu trạng thái, hộp thoại xác nhận, đếm ngược) dùng chung cho mọi trang; không trang nào tự chế thành phần riêng cùng loại.
- **FR-003**: Hệ thống MUST có trang dev `/dev/thanh-phan` hiển thị mọi thành phần ở mọi trạng thái bằng dữ liệu mẫu giống thật (bộ nhỏ khoảng 4–6 quán, vài món mỗi quán, phủ các trường hợp biên: tên dài, quán tạm ngưng, món hết, món đang giảm giá, quán chưa có đánh giá, quán 1 và 2 loại hình; ảnh là khung ảnh trung tính thống nhất); trang này MUST NOT tồn tại trong bản demo.
- **FR-004**: Sau giai đoạn A, quy trình MUST dừng để sinh viên duyệt ảnh chụp ở 390px và 1280px; các trang xác thực MUST NOT được dựng trước khi sinh viên duyệt; báo cáo MUST NOT tuyên bố giao diện đạt khi chưa có ảnh chụp thật.

**Đăng nhập và đăng ký**

- **FR-005**: Trang `/dang-nhap` MUST cho nhập email và mật khẩu, kiểm tra nhanh ở giao diện (không rỗng, email đúng định dạng) và gửi lên máy chủ.
- **FR-006**: Trang `/dang-ky` MUST cho khách vãng lai nhập họ tên, email, số điện thoại, mật khẩu để tạo tài khoản khách hàng; trang `/dang-ky-doi-tac` MUST cho tạo tài khoản chủ nhà hàng bằng cùng các trường; không có trường chọn vai trò ở giao diện.
- **FR-007**: Giao diện MUST kiểm tra trước khi gửi theo cùng quy tắc máy chủ: họ tên không rỗng và ≤ 100 ký tự; email đúng định dạng và ≤ 255 ký tự; số điện thoại chấp nhận khoảng trắng hoặc dấu chấm rồi quy về `0` + 9 chữ số; mật khẩu 8–64 ký tự ASCII in được, không dấu cách, có ít nhất một chữ cái a–z/A–Z và một chữ số. Máy chủ vẫn là nguồn quyết định cuối cùng.
- **FR-008**: Mật khẩu MUST được nhập ở ô che ký tự, có nút hiện/ẩn, và MUST NOT bị ghi vào đường dẫn, nhật ký giao diện hay lưu ở máy.
- **FR-009**: Lỗi từ máy chủ MUST luôn được hiển thị cho người dùng; lỗi theo trường (kể cả email/số điện thoại đã dùng) MUST hiện ngay dưới đúng ô; lỗi không gắn được ô MUST hiện thành thông báo ở đầu form; thông báo MUST nói rõ chuyện gì xảy ra và làm gì tiếp, không dùng câu chung chung.
- **FR-010**: Đăng nhập sai MUST chỉ hiện một thông báo chung, không phân biệt email không tồn tại với mật khẩu sai; giao diện MUST phân biệt "sai thông tin đăng nhập" với "phiên hết hạn" bằng mã lỗi chứ không bằng nội dung chữ.
- **FR-011**: Nút gửi của mọi form MUST bị khóa và có dấu hiệu đang xử lý trong lúc chờ phản hồi; không được gửi trùng.
- **FR-012**: Đăng ký (khách hàng và đối tác) MUST không dẫn tới trạng thái đã đăng nhập; sau đăng ký thành công người dùng MUST được chuyển sang `/dang-nhap` với thông báo thành công, email điền sẵn và con trỏ ở ô mật khẩu; email MUST NOT đi qua đường dẫn; trang đăng ký đối tác dùng đúng cách này. Hệ thống MUST NOT tự đăng nhập thay người dùng.
- **FR-013**: Trang đăng ký đối tác MUST nói rõ đây chỉ là bước tạo tài khoản, hồ sơ quán khai sau; MUST NOT có ô hoặc bước giả cho hồ sơ quán và giấy tờ.
- **FR-014**: Các trang `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` MUST dùng bố cục xác thực một cột ở giữa (logo, form, liên kết chuyển giữa các trang) và có đủ 4 trạng thái: đang tải/đang gửi, rỗng/ban đầu, lỗi, thành công. Mỗi màn hình có đúng một hành động chính nổi bật.
- **FR-015**: Mọi chữ trên giao diện MUST bằng tiếng Việt, ngắn, đời thường, đúng giọng ứng dụng giao đồ ăn, không văn phong quảng cáo; nhãn, ô nhập và nút MUST thao tác được bằng bàn phím và có nhãn cho công cụ đọc màn hình.

**Phiên và điều hướng theo vai trò**

- **FR-016**: Sau đăng nhập thành công, hệ thống MUST đưa người dùng tới khu mặc định theo vai trò: khách hàng → `/`; chủ nhà hàng → `/nha-hang/ho-so` (luôn, vì tính năng này chưa có dữ liệu hồ sơ quán và chưa chủ nhà hàng nào có quán đã duyệt; nhánh `/nha-hang/tong-quan` do tính năng hồ sơ quán thêm sau); quản trị viên → `/quan-tri/tong-quan`. Người dùng không có vai trò nào biết có khu mặc định `/` và xem `/` như người đã đăng nhập (tên, "Đăng xuất"); ở `/nha-hang` và `/quan-tri` vẫn hiện trang "không có quyền".
- **FR-017**: Hệ thống MUST có trang giữ chỗ cho từng khu (khách hàng ở `/`, chủ nhà hàng ở `/nha-hang/ho-so`, quản trị viên ở `/quan-tri/tong-quan`) hiển thị tên người dùng, vai trò và nút "Đăng xuất"; các trang này MUST NOT chứa nghiệp vụ của tính năng khác.
- **FR-017a**: Trang `/` MUST công khai (không cần đăng nhập), dùng khung khách hàng tối giản gồm thanh trên và nội dung, chưa có thanh tab dưới. Khi chưa đăng nhập: thanh trên có "Đăng nhập" và "Đăng ký"; nội dung có một dòng ngắn nói trang chủ sẽ có ở bước sau và liên kết "Đăng ký đối tác". Khi đã đăng nhập: thanh trên thay bằng tên người dùng và "Đăng xuất". MUST NOT chứa thành phần của tính năng sau (tìm kiếm, danh sách quán, Flash Sale, giỏ hàng, tab dưới).
- **FR-018**: Hệ thống MUST giữ phiên khi tải lại trang và khi mở tab mới của cùng trình duyệt; quyền truy cập ngắn hạn MUST chỉ nằm trong bộ nhớ của trang, còn khóa làm mới phiên được lưu ở máy để khôi phục sau khi tải lại.
- **FR-019**: Khi máy chủ từ chối vì quyền truy cập hết hạn, hệ thống MUST tự gia hạn đúng một lần rồi thực hiện lại yêu cầu ban đầu; nhiều yêu cầu cùng gặp hết hạn MUST dùng chung một lần gia hạn.
- **FR-020**: Khi gia hạn bị máy chủ khẳng định không hợp lệ hoặc tài khoản bị khóa, hệ thống MUST xóa dữ liệu phiên ở máy, đưa người dùng tới `/dang-nhap` kèm thông báo đúng nguyên nhân (tài khoản bị khóa → "Tài khoản đã bị khóa"; phiên hết hạn hoặc bị thu hồi → "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại") và nhớ trang đang dở để quay lại sau khi đăng nhập; khi chỉ là lỗi mạng hoặc máy chủ tạm lỗi, MUST NOT xóa phiên và MUST cho thử lại.
- **FR-021**: Hệ thống MUST NOT tin đồng hồ máy khách để quyết định phiên còn hạn hay không; quyết định dựa vào phản hồi của máy chủ.
- **FR-022**: Hệ thống MUST chặn trang ở giao diện: trang cần đăng nhập mà chưa đăng nhập → `/dang-nhap` rồi quay lại; sai vai trò → trang "không có quyền" có lối về khu của mình; đường dẫn không có → trang "không tìm thấy". Việc chặn này chỉ để trải nghiệm; bảo mật thật do Gateway và service, và giao diện MUST NOT được coi là lớp bảo vệ.
- **FR-023**: Người đã đăng nhập mở `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` MUST được chuyển tới khu mặc định của vai trò; trong lúc khôi phục phiên MUST có trạng thái chờ, không nháy form.
- **FR-024**: Địa chỉ quay lại sau đăng nhập MUST chỉ chấp nhận đường dẫn nội bộ của ứng dụng.
- **FR-025**: Hành động "Đăng xuất" MUST thu hồi phiên của thiết bị hiện tại ở máy chủ, xóa dữ liệu phiên ở máy dù máy chủ có phản hồi hay không, đồng bộ trạng thái sang các tab khác của cùng trình duyệt, không ảnh hưởng phiên ở thiết bị khác, và báo rõ nếu việc thu hồi ở máy chủ chưa chắc thành công.
- **FR-026**: Giao diện MUST NOT tính tiền, tồn kho hay hạn mức; (tính năng này không có dữ liệu tiền, ràng buộc ghi để các tính năng sau kế thừa).

**Ràng buộc phạm vi**

- **FR-027**: Tính năng MUST NOT thay đổi identity-service, API Gateway hay bất kỳ phần backend nào; nếu thấy cần thay đổi backend thì MUST dừng và hỏi sinh viên.
- **FR-028**: Tính năng MUST NOT bao gồm: quên mật khẩu (UC09), hồ sơ và đổi mật khẩu (UC10), trang quán, giỏ hàng, đơn hàng, Flash Sale, thông báo real-time, hồ sơ quán của đối tác, đăng nhập Google, đóng gói và máy chủ web cho giao diện, và mọi trang không có trong mục 2 của file quy luật giao diện.
- **FR-029**: Giao diện MUST ưu tiên điện thoại (khoảng 390px, làm trước) rồi phóng lên máy tính (khoảng 1280px); chỉ là website, không là ứng dụng cài đặt, không chạy ngoại tuyến.
- **FR-030**: Mỗi trang xong MUST được xem bằng ảnh chụp thật ở 390px và 1280px trước khi được coi là hoàn tất; nếu không chụp được MUST nhờ sinh viên gửi ảnh thay vì tuyên bố đạt.
- **FR-031**: Logic có rủi ro cao MUST có kiểm thử tự động: giữ và khôi phục phiên, làm mới dùng chung một lần khi nhiều yêu cầu cùng hết hạn, phân biệt "sai thông tin đăng nhập" với "phiên hết hạn", chặn trang theo đăng nhập và vai trò, kiểm tra và chuẩn hóa form (số điện thoại, mật khẩu), chỉ nhận địa chỉ quay lại nội bộ, khóa gửi trùng. Giao diện và luồng đầu-cuối được kiểm bằng kịch bản tay (quickstart) và ảnh chụp; không bắt buộc kiểm thử đầu-cuối tự động trên trình duyệt. Công cụ kiểm thử do bước plan đề xuất để sinh viên duyệt.

### Key Entities *(include if feature involves data)*

- **Phiên đăng nhập**: trạng thái "đang đăng nhập" của một thiết bị/trình duyệt, gồm quyền truy cập ngắn hạn (sống 15 phút, chỉ trong bộ nhớ), khóa làm mới phiên (sống 7 ngày, lưu ở máy) và thông tin người dùng; mỗi thiết bị một phiên độc lập.
- **Người dùng hiện tại**: mã, email, họ tên, danh sách vai trò, nhận từ máy chủ khi đăng nhập.
- **Vai trò**: khách hàng, chủ nhà hàng, quản trị viên; quyết định khu mặc định và trang được vào.
- **Khu vực**: khu khách hàng (`/`), khu chủ nhà hàng (`/nha-hang/...`), khu quản trị (`/quan-tri/...`); mỗi khu có trang giữ chỗ ở tính năng này.
- **Thành phần giao diện cốt lõi**: nút, ô nhập, thẻ món, thẻ quán, giá, huy hiệu trạng thái, hộp thoại xác nhận, đếm ngược, mỗi thành phần có nhiều trạng thái hiển thị.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Khách mới hoàn tất đăng ký và đăng nhập lần đầu trong dưới 2 phút, không cần hướng dẫn.
- **SC-002**: Người dùng có tài khoản đăng nhập xong và thấy trang đúng vai trò trong dưới 3 giây ở điều kiện mạng bình thường (không tính thời gian nhập).
- **SC-003**: 100% lỗi máy chủ của đăng nhập và đăng ký (sai thông tin, trùng email/số điện thoại, dữ liệu sai, tài khoản khóa, quá nhiều yêu cầu, lỗi hệ thống, mất mạng) đều hiện ra thông báo tiếng Việt cụ thể; lỗi theo trường hiện dưới đúng ô; không có lỗi nào bị nuốt im lặng.
- **SC-004**: Tải lại trang hoặc mở tab mới khi đang đăng nhập giữ nguyên trạng thái đăng nhập trong 100% lần thử trong thời hạn phiên (7 ngày), không phải nhập lại mật khẩu.
- **SC-005**: Người dùng dùng liên tục quá 15 phút không bao giờ phải nhập lại mật khẩu trong thời hạn phiên; thao tác gặp hết hạn được thực hiện lại thành công mà người dùng không thấy lỗi.
- **SC-006**: Sau đăng xuất, 100% lần thử dùng lại phiên cũ (tab mới, tải lại, nút quay lại) đều không vào được nội dung cần đăng nhập; phiên ở thiết bị khác không bị ảnh hưởng.
- **SC-007**: Với 4 loại truy cập (chưa đăng nhập, khách hàng, chủ nhà hàng, quản trị viên) vào 3 khu, 100% kết quả đúng bảng điều hướng: vào được, hoặc chuyển đăng nhập, hoặc trang không có quyền.
- **SC-008**: Hai lần bấm gửi liên tiếp trên mọi form chỉ tạo đúng một yêu cầu; không tạo trùng tài khoản.
- **SC-009**: Mọi trang xác thực dùng được trọn vẹn ở 390px và 1280px, không cuộn ngang, vùng bấm tối thiểu 44×44px, chữ nội dung tối thiểu 14px, chữ phụ tối thiểu 12px, và đạt checklist mục 11.4 của file quy luật giao diện.
- **SC-010**: Sinh viên duyệt được nền móng giao diện chỉ bằng ảnh chụp thật ở 390px và 1280px của trang dev, trước khi trang xác thực nào được dựng.

## Assumptions

- Người dùng chủ yếu dùng trình duyệt điện thoại; máy tính là kích thước phụ ở các trang xác thực.
- Tính năng 002 (identity-service) và Gateway đã chạy đúng theo hợp đồng `specs/002-tai-khoan/contracts/identity-api.md` và `gateway-delta.md`: đăng ký không trả token; đăng nhập trả quyền truy cập 15 phút, khóa làm mới 7 ngày và thông tin người dùng; làm mới không xoay vòng khóa; đăng xuất cần quyền truy cập hợp lệ kèm khóa làm mới.
- Tài khoản quản trị viên có sẵn từ dữ liệu khởi tạo của 002; tính năng này không có luồng tạo hay đổi mật khẩu quản trị viên.
- Nơi lưu phiên ở trình duyệt đã được sinh viên chốt (phần còn lại của ĐM-08, 2026-11-18): quyền truy cập chỉ trong bộ nhớ, khóa làm mới ở lưu trữ cục bộ của trình duyệt; cần cập nhật `docs/dac-ta-use-case-chi-tiet.md` và mục 9 của file quy luật giao diện cho khớp khi làm tới bước ghi tài liệu. Rủi ro đã biết: khóa làm mới ở lưu trữ cục bộ có thể bị đánh cắp nếu trang có lỗ hổng chèn mã; chấp nhận cho đồ án, bù bằng việc không hiển thị nội dung người dùng tự nhập dưới dạng mã HTML.
- Một ứng dụng web duy nhất ở thư mục `frontend/` ở gốc kho mã; sinh viên đã đồng ý (2026-11-18) thêm React Router, react-hook-form và zod; thư viện icon theo mục 1 file quy luật; chưa thêm thư viện STOMP. Phiên bản các thư viện tra tài liệu chính thức và ghi lại, không đoán.
- Khi chưa có restaurant-service, giao diện không biết trạng thái hồ sơ quán; do đó khu chủ nhà hàng chỉ có một trang giữ chỗ tại `/nha-hang/ho-so` (FR-016); mọi đường dẫn khác dưới `/nha-hang/` thuộc các tính năng sau.
- Dữ liệu mẫu cho trang dev là dữ liệu có kiểu đặt cục bộ ở giao diện (không đụng cơ sở dữ liệu), tên quán và món là tên tự đặt, không dùng thương hiệu thật; ảnh dùng khung ảnh trung tính thống nhất cho tới khi sinh viên cung cấp ảnh thật.
- Gateway giới hạn tần suất theo địa chỉ cho cả bốn đường công khai; giao diện chỉ hiển thị thông báo khi bị giới hạn, không tự thử lại liên tục.
- Logo và tên thương hiệu chưa có; dùng tên tạm do sinh viên duyệt (điểm 4 mục 9 file quy luật).
- Chưa có ảnh trong `docs/tham-chieu/`; nếu sinh viên bổ sung trước giai đoạn A thì Claude xem và ghi chú vào `ghi-chu.md` trước khi dựng, nếu không thì dựa vào mô tả chữ ở file quy luật.
- Backend không đổi: nếu gặp lỗi hợp đồng cần sửa ở identity-service hoặc Gateway thì dừng và hỏi sinh viên.
