# Feature Specification: Tài khoản và đăng nhập

**Feature Branch**: `002-tai-khoan`

**Created**: 2026-11-17

**Status**: Draft

**Input**: User description: "Tài khoản và đăng nhập (tính năng 002-tai-khoan): đăng ký tài khoản khách hàng, tạo tài khoản đối tác nhà hàng (chỉ bước tài khoản), đăng nhập, làm mới phiên, đăng xuất; ba vai trò khách hàng, chủ nhà hàng, quản trị viên; tài khoản quản trị viên có sẵn từ dữ liệu khởi tạo." Phạm vi: UC06 giai đoạn 1, UC07 bước tài khoản, UC08.

## Clarifications

### Session 2026-11-17

- Q: Quy tắc mật khẩu? → A: 8–64 ký tự, chỉ gồm ký tự ASCII in được (chữ không dấu, chữ số, ký hiệu; không dấu cách, không chữ có dấu), có ít nhất một chữ cái (a–z, A–Z) và một chữ số. Ký tự ngoài tập này bị từ chối, thông báo lỗi nói rõ quy tắc.
- Q: Số điện thoại có bắt buộc và định dạng nào? → A: Bắt buộc khi đăng ký cả khách hàng và đối tác; 10 chữ số bắt đầu bằng 0; cho phép nhập khoảng trắng hoặc dấu chấm rồi chuẩn hóa.
- Q: Một hay hai đường đăng ký? → A: Hai đường riêng (khách hàng, đối tác), không có trường vai trò do người gọi gửi. Gateway cần thêm bốn đường công khai: đăng ký khách hàng, đăng ký đối tác, đăng nhập, làm mới.
- Q: Có báo rõ khi email đã được dùng? → A: Có, báo "email đã được dùng" tại trường email.
- Q: `UserRegistered` làm tới đâu ở 002? → A: Chỉ ghi vào bảng outbox cùng giao dịch với tài khoản; job phát lên Kafka dời sang tính năng sau (khi có notification-service).
- Q: Cách truyền token làm mới trong yêu cầu làm mới và đăng xuất? → A: Để bước plan quyết định.

### User Story 1 - Khách vãng lai đăng ký tài khoản khách hàng (Priority: P1)

Là khách vãng lai, tôi nhập họ tên, email, số điện thoại và mật khẩu để tạo tài khoản khách hàng. Tài khoản dùng được ngay, không phải xác thực email. Đăng ký xong, hệ thống báo thành công và đưa tôi tới bước đăng nhập; đăng ký **không** tự đăng nhập cho tôi.

**Why this priority**: Không có tài khoản thì không có đăng nhập, đặt món hay bất kỳ tính năng nào cần danh tính. Đây là điểm vào đầu tiên của khách hàng.

**Independent Test**: Gửi yêu cầu đăng ký với dữ liệu hợp lệ, kiểm tra tài khoản được tạo với vai trò khách hàng, ở trạng thái dùng được, mật khẩu không lưu dạng đọc được, và phản hồi không chứa token. Giá trị mang lại: khách có tài khoản để đăng nhập.

**Acceptance Scenarios**:

1. **Given** khách vãng lai chưa có tài khoản, **When** gửi đăng ký với họ tên, email, số điện thoại, mật khẩu hợp lệ, **Then** tài khoản vai trò khách hàng được tạo ở trạng thái hoạt động, phản hồi báo thành công và không chứa token.
2. **Given** email đã thuộc một tài khoản khác (kể cả khác chữ hoa/thường), **When** gửi đăng ký, **Then** hệ thống báo lỗi "email đã được dùng" tại trường email và không tạo tài khoản.
3. **Given** số điện thoại đã thuộc một tài khoản khác, **When** gửi đăng ký, **Then** hệ thống báo lỗi tại trường số điện thoại và không tạo tài khoản.
4. **Given** dữ liệu thiếu hoặc sai (email sai định dạng, mật khẩu không đạt quy tắc, số điện thoại sai định dạng hoặc thiếu, họ tên trống), **When** gửi đăng ký, **Then** hệ thống báo lỗi theo từng trường và không tạo tài khoản.
5. **Given** mật khẩu có ký tự ngoài tập ASCII in được (chữ có dấu, dấu cách, emoji) hoặc ngắn hơn 8 hoặc dài hơn 64 ký tự hoặc thiếu chữ cái hoặc thiếu chữ số, **When** gửi đăng ký, **Then** hệ thống báo lỗi tại trường mật khẩu, thông báo nêu rõ quy tắc (8–64 ký tự, chỉ chữ không dấu, chữ số và ký hiệu, không dấu cách, có ít nhất một chữ cái và một chữ số).
6. **Given** số điện thoại nhập dạng `0901 234 567` hoặc `0901.234.567`, **When** gửi đăng ký, **Then** hệ thống chuẩn hóa thành `0901234567` rồi lưu và kiểm tra trùng trên dạng chuẩn hóa.
7. **Given** người gọi gửi kèm trường vai trò bất kỳ (kể cả quản trị viên), **When** gửi đăng ký khách hàng, **Then** trường đó bị bỏ qua và tài khoản vẫn chỉ có vai trò khách hàng.
8. **Given** đăng ký thành công, **When** kiểm tra bảng sự kiện chờ phát (outbox), **Then** có đúng một sự kiện `UserRegistered` của tài khoản đó ở trạng thái chờ phát, được ghi cùng giao dịch với tài khoản; nếu giao dịch hủy thì cả tài khoản lẫn sự kiện đều không tồn tại. Ở 002 chưa có tiến trình phát sự kiện đi nên sự kiện giữ nguyên trạng thái chờ phát.

---

### User Story 2 - Người dùng đăng nhập và nhận phiên đăng nhập (Priority: P1)

Là người dùng đã đăng ký (khách hàng, chủ nhà hàng hoặc quản trị viên), tôi nhập email và mật khẩu để đăng nhập. Hệ thống cấp cho tôi một token truy cập (sống 15 phút) và một token làm mới (sống 7 ngày) cho thiết bị này, kèm vai trò của tôi để giao diện biết dẫn tôi tới đâu. Tài khoản quản trị viên có sẵn từ dữ liệu khởi tạo đăng nhập được như mọi tài khoản khác.

**Why this priority**: Đăng nhập là điều kiện để dùng mọi đường cần xác thực qua Gateway; cùng đăng ký, đây là lát cắt tối thiểu cho giá trị của tính năng.

**Independent Test**: Đăng nhập bằng tài khoản vừa đăng ký, rồi bằng tài khoản quản trị viên có sẵn; dùng token truy cập gọi một đường cần đăng nhập qua Gateway và thấy danh tính, vai trò đúng được chuyển xuống service.

**Acceptance Scenarios**:

1. **Given** tài khoản đang hoạt động, **When** đăng nhập đúng email và mật khẩu (email không phân biệt hoa/thường), **Then** nhận token truy cập hạn 15 phút, token làm mới hạn 7 ngày và danh sách vai trò; một phiên đăng nhập mới được ghi nhận cho thiết bị này.
2. **Given** tài khoản quản trị viên có sẵn từ dữ liệu khởi tạo, **When** đăng nhập đúng thông tin, **Then** đăng nhập thành công với vai trò quản trị viên.
3. **Given** email không tồn tại, **When** đăng nhập, **Then** nhận lỗi chung "Email hoặc mật khẩu không đúng".
4. **Given** email tồn tại nhưng sai mật khẩu, **When** đăng nhập, **Then** nhận đúng cùng lỗi chung ở trên, người gọi không phân biệt được hai trường hợp (cùng mã lỗi, cùng nội dung).
5. **Given** tài khoản đang bị khóa, **When** đăng nhập đúng thông tin, **Then** bị từ chối với thông báo tài khoản đã bị khóa và không có phiên nào được tạo.
6. **Given** người dùng đã đăng nhập thành công, **When** gọi một đường cần đăng nhập qua Gateway bằng token truy cập, **Then** Gateway cho qua và service phía sau nhận đúng mã người dùng và vai trò.
7. **Given** cùng một người dùng đăng nhập trên hai thiết bị, **When** cả hai cùng đăng nhập thành công, **Then** mỗi thiết bị có token làm mới riêng, độc lập nhau.

---

### User Story 3 - Giữ phiên bằng cách làm mới token truy cập (Priority: P2)

Là người dùng đang đăng nhập, khi token truy cập hết hạn (15 phút), tôi (qua giao diện) dùng token làm mới để lấy token truy cập mới mà không phải nhập lại mật khẩu, cho tới khi token làm mới hết hạn (7 ngày) hoặc bị thu hồi.

**Why this priority**: Không làm mới thì người dùng bị đăng xuất sau 15 phút, trải nghiệm không dùng được; nhưng vẫn phụ thuộc vào đăng nhập (P1) nên xếp sau.

**Independent Test**: Đăng nhập, lấy token làm mới, gọi làm mới (không cần token truy cập, kể cả khi token truy cập đã hết hạn), nhận token truy cập mới dùng được; token làm mới cũ vẫn dùng được cho lần làm mới sau.

**Acceptance Scenarios**:

1. **Given** token làm mới còn hạn, chưa bị thu hồi và tài khoản đang hoạt động, **When** gọi làm mới, **Then** nhận token truy cập mới (mã định danh mới, thời điểm cấp mới, hạn 15 phút) mang vai trò hiện tại của tài khoản; token làm mới giữ nguyên, không đổi.
2. **Given** token truy cập đã hết hạn, **When** gọi làm mới với token làm mới hợp lệ, **Then** vẫn thành công (đường làm mới không đòi token truy cập).
3. **Given** token làm mới hết hạn, không tồn tại hoặc đã bị thu hồi, **When** gọi làm mới, **Then** bị từ chối là chưa xác thực và người dùng phải đăng nhập lại.
4. **Given** tài khoản đang bị khóa, **When** gọi làm mới bằng token làm mới còn hạn, **Then** bị từ chối và không cấp token truy cập.
5. **Given** token làm mới đã dùng nhiều lần, **When** gọi làm mới lần nữa trong hạn, **Then** vẫn thành công (không xoay vòng, không giới hạn số lần ngoài giới hạn tần suất của Gateway).

---

### User Story 4 - Người dùng đăng xuất khỏi thiết bị hiện tại (Priority: P2)

Là người dùng đang đăng nhập, tôi bấm đăng xuất để phiên của **thiết bị này** mất hiệu lực ngay: token truy cập đang dùng bị Gateway từ chối từ lúc đó, và token làm mới của thiết bị này không còn đổi được token mới. Các thiết bị khác của tôi không bị ảnh hưởng.

**Why this priority**: Là yêu cầu an toàn cơ bản (dùng máy chung, mất thiết bị), nhưng ứng dụng vẫn chạy được mà không có nó nên xếp sau đăng nhập và làm mới.

**Independent Test**: Đăng nhập hai thiết bị A và B, đăng xuất ở A; kiểm tra token truy cập của A bị Gateway từ chối 401, token làm mới của A không làm mới được, còn thiết bị B vẫn gọi và làm mới bình thường.

**Acceptance Scenarios**:

1. **Given** người dùng đang đăng nhập với token truy cập hợp lệ, **When** gọi đăng xuất kèm token làm mới của phiên này, **Then** nhận phản hồi thành công; token truy cập đó bị đưa vào danh sách thu hồi tới hết hạn gốc cộng độ lệch đồng hồ 60 giây của Gateway, và token làm mới của phiên được đánh dấu thu hồi.
2. **Given** đã đăng xuất, **When** dùng lại token truy cập cũ gọi bất kỳ đường cần đăng nhập nào, **Then** Gateway trả 401 ngay.
3. **Given** đã đăng xuất, **When** dùng token làm mới của phiên đó để làm mới, **Then** bị từ chối.
4. **Given** cùng người dùng có phiên thứ hai ở thiết bị khác, **When** đăng xuất ở thiết bị đầu, **Then** token truy cập và token làm mới của thiết bị thứ hai vẫn dùng được.
5. **Given** chưa đăng nhập (không có token truy cập hợp lệ), **When** gọi đăng xuất, **Then** Gateway từ chối 401.
6. **Given** bộ nhớ đệm thu hồi token không truy cập được, **When** gọi đăng xuất, **Then** nhận lỗi 503 và người dùng có thể thử lại; không báo thành công giả.
7. **Given** yêu cầu đăng xuất mang token làm mới không thuộc người dùng đang đăng nhập (hoặc không tồn tại), **When** gọi đăng xuất, **Then** hệ thống không thu hồi phiên của ai khác và báo yêu cầu không hợp lệ.

---

### User Story 5 - Khách vãng lai tạo tài khoản đối tác nhà hàng (Priority: P2)

Là khách vãng lai muốn bán hàng, tôi nhập họ tên chủ quán, email, số điện thoại và mật khẩu để tạo tài khoản chủ nhà hàng. Tài khoản dùng được ngay; hồ sơ quán và giấy tờ là việc của tính năng khác. Giống khách hàng, đăng ký không trả token; tôi đăng nhập sau đó.

**Why this priority**: Cần cho luồng đối tác (bước 1 của UC07) nhưng chỉ khác vai trò gán so với User Story 1, nên xếp P2 sau luồng khách hàng.

**Independent Test**: Gửi đăng ký đối tác hợp lệ, kiểm tra tài khoản có vai trò chủ nhà hàng (không phải khách hàng), đăng nhập được, và token mang vai trò chủ nhà hàng.

**Acceptance Scenarios**:

1. **Given** khách vãng lai chưa có tài khoản, **When** gửi đăng ký đối tác với dữ liệu hợp lệ, **Then** tài khoản vai trò chủ nhà hàng được tạo ở trạng thái hoạt động, phản hồi không chứa token.
2. **Given** tài khoản đối tác vừa tạo, **When** đăng nhập, **Then** đăng nhập thành công và vai trò trả về là chủ nhà hàng.
3. **Given** email hoặc số điện thoại đã được dùng, **When** gửi đăng ký đối tác, **Then** báo lỗi tại trường tương ứng ("email đã được dùng" tại trường email), không tạo tài khoản.
4. **Given** người gọi gửi kèm trường vai trò quản trị viên, **When** gửi đăng ký đối tác, **Then** trường đó bị bỏ qua và tài khoản chỉ có vai trò chủ nhà hàng.
5. **Given** đăng ký đối tác thành công, **When** kiểm tra bảng sự kiện chờ phát (outbox), **Then** có sự kiện `UserRegistered` của tài khoản ở trạng thái chờ phát, ghi cùng giao dịch với tài khoản.
6. **Given** tài khoản đối tác chưa có hồ sơ quán (chưa có tính năng hồ sơ), **When** đăng nhập, **Then** vẫn đăng nhập được; việc hiển thị "hồ sơ chưa hoàn tất" thuộc giao diện và tính năng sau.

---

### Edge Cases

- Hai yêu cầu đăng ký cùng email (hoặc cùng số điện thoại) gần như đồng thời: đúng một yêu cầu thành công, yêu cầu còn lại nhận lỗi trùng, không có hai tài khoản và không có hai sự kiện.
- Email nhập có chữ hoa hoặc khoảng trắng đầu/cuối: được chuẩn hóa (bỏ khoảng trắng, chuyển chữ thường) khi đăng ký và khi đăng nhập, nên `A@x.com` và `a@x.com` là một tài khoản.
- Mật khẩu chứa ký tự ngoài tập ASCII in được (chữ có dấu, dấu cách, emoji, ký tự Unicode khác) hoặc dài quá 64 ký tự: bị từ chối với thông báo nêu rõ quy tắc, không bị cắt ngầm và không bị chuẩn hóa.
- Số điện thoại có ký tự lạ (chữ, dấu `+`, dấu gạch ngang) hoặc không đủ 10 chữ số sau khi bỏ khoảng trắng và dấu chấm: báo lỗi tại trường số điện thoại.
- Mật khẩu không bao giờ xuất hiện trong phản hồi, log hay sự kiện `UserRegistered`.
- Tài khoản bị khóa nhưng token truy cập đã cấp còn hạn: việc từ chối token đó thuộc UC30 (khóa tài khoản), không thuộc 002; ở 002 chỉ đăng nhập và làm mới từ chối tài khoản bị khóa (kiểm thử bằng dữ liệu đặt tay vì chưa có chức năng khóa).
- Token làm mới đúng định dạng nhưng sai, bị cắt hoặc là chuỗi rỗng: bị từ chối như không tồn tại, không lộ thông tin gì thêm.
- Đăng xuất hai lần liên tiếp với cùng token: lần đầu thành công; lần hai bị Gateway từ chối 401 vì token truy cập đã thu hồi.
- Đăng xuất khi token làm mới của phiên đó đã hết hạn: vẫn thu hồi được token truy cập và coi như thành công.
- Gateway giới hạn tần suất ở đường công khai theo địa chỉ: gọi đăng ký, đăng nhập, làm mới quá ngưỡng nhận 429; ngoài phạm vi tính năng này không làm khóa tài khoản sau nhiều lần đăng nhập sai.
- Chưa có tiến trình phát sự kiện hay người nhận (notification-service chưa tồn tại): đăng ký vẫn thành công; sự kiện `UserRegistered` nằm ở trạng thái chờ phát trong bảng outbox cho tới khi tính năng sau xử lý.
- Nhiều đăng nhập liên tiếp trên cùng thiết bị: mỗi lần tạo một phiên mới, các phiên cũ vẫn hợp lệ tới khi hết hạn hoặc bị đăng xuất riêng.

## Requirements *(mandatory)*

### Functional Requirements

**Đăng ký (UC06 giai đoạn 1, UC07 bước tài khoản)**

- **FR-001**: Hệ thống MUST cho phép khách vãng lai đăng ký tài khoản vai trò khách hàng bằng họ tên, email, số điện thoại và mật khẩu.
- **FR-002**: Hệ thống MUST cho phép khách vãng lai đăng ký tài khoản vai trò chủ nhà hàng bằng cùng bộ thông tin; việc này chỉ tạo tài khoản, không tạo hay nộp hồ sơ quán.
- **FR-003**: Vai trò MUST do đường đăng ký quyết định (khách hàng hoặc chủ nhà hàng), MUST NOT lấy từ dữ liệu người gọi gửi; hệ thống MUST NOT có cách nào để đăng ký ra tài khoản quản trị viên qua giao diện đăng ký.
- **FR-004**: Mỗi tài khoản đăng ký mới MUST có đúng một vai trò và trạng thái hoạt động ngay (chưa cần xác thực email).
- **FR-005**: Hệ thống MUST chuẩn hóa email (bỏ khoảng trắng hai đầu, chữ thường) trước khi kiểm tra trùng và lưu; email MUST là duy nhất toàn hệ thống.
- **FR-006**: Số điện thoại MUST là duy nhất toàn hệ thống (so trên dạng đã chuẩn hóa); hệ thống MUST báo lỗi tại đúng trường khi email hoặc số điện thoại đã được dùng, với email dùng thông báo rõ "email đã được dùng".
- **FR-007**: Hệ thống MUST kiểm tra dữ liệu đăng ký và báo lỗi theo từng trường:
  - Họ tên bắt buộc, tối đa 100 ký tự.
  - Email đúng định dạng, tối đa 255 ký tự.
  - Số điện thoại bắt buộc, gồm đúng 10 chữ số bắt đầu bằng 0; cho phép nhập kèm khoảng trắng hoặc dấu chấm, hệ thống bỏ chúng và lưu dạng 10 chữ số liền.
  - Mật khẩu dài 8–64 ký tự, chỉ gồm ký tự ASCII in được (chữ không dấu, chữ số, ký hiệu; không dấu cách, không chữ có dấu), có ít nhất một chữ cái (a–z, A–Z) và một chữ số; vi phạm thì thông báo lỗi nêu rõ quy tắc này.
- **FR-008**: Hệ thống MUST lưu mật khẩu dưới dạng băm một chiều có muối; MUST NOT lưu, ghi log hay trả về mật khẩu gốc.
- **FR-009**: Phản hồi đăng ký thành công MUST NOT chứa token; người dùng đăng nhập ở bước riêng sau đó.
- **FR-010**: Khi đăng ký thành công, hệ thống MUST ghi sự kiện `UserRegistered` (mã người dùng, email, họ tên, vai trò) vào bảng sự kiện chờ phát (outbox) ở trạng thái chờ phát **cùng giao dịch** với việc tạo tài khoản và gán vai trò, sao cho hoặc cả ba cùng tồn tại hoặc không cái nào tồn tại. Việc phát sự kiện lên hàng đợi tin nhắn (Kafka) **không** thuộc 002 và làm ở tính năng sau, khi có notification-service.
- **FR-010a**: Hai đường đăng ký (khách hàng, đối tác) MUST là hai điểm vào riêng; vai trò MUST do điểm vào quyết định, MUST NOT có trường vai trò trong dữ liệu đăng ký, và mọi trường vai trò gửi thừa MUST bị bỏ qua.

**Đăng nhập (UC08)**

- **FR-011**: Hệ thống MUST cho phép đăng nhập bằng email và mật khẩu cho cả ba vai trò, kể cả tài khoản quản trị viên có sẵn từ dữ liệu khởi tạo.
- **FR-012**: Khi sai email hoặc sai mật khẩu, hệ thống MUST trả cùng một lỗi chung không phân biệt hai trường hợp; mỗi nhánh (email không tồn tại, mật khẩu quá dài, email tồn tại) đều thực hiện đúng một lần so sánh BCrypt cùng cost.
- **FR-013**: Hệ thống MUST từ chối đăng nhập với tài khoản bị khóa, báo rõ tài khoản đã bị khóa, và MUST NOT tạo phiên.
- **FR-014**: Khi đăng nhập thành công, hệ thống MUST cấp token truy cập (hạn 15 phút) và token làm mới (hạn 7 ngày), theo hợp đồng token JWT đã chốt ở tính năng 001 (các claim `sub`, `roles`, `jti`, `iat`, `exp`).
- **FR-015**: Mỗi lần đăng nhập thành công MUST tạo một phiên riêng cho thiết bị đó, ghi lại dấu vết thiết bị (trình duyệt, địa chỉ IP), và cập nhật thời điểm đăng nhập gần nhất của tài khoản.
- **FR-016**: Hệ thống MUST chỉ lưu dấu băm của token làm mới, MUST NOT lưu token làm mới gốc.
- **FR-017**: Phản hồi đăng nhập MUST cho biết vai trò của người dùng để giao diện điều hướng; việc điều hướng cụ thể thuộc tính năng 003.

**Làm mới phiên (UC08, luồng thay thế 8a)**

- **FR-018**: Hệ thống MUST cho phép cấp token truy cập mới từ một token làm mới còn hạn, chưa thu hồi, của tài khoản không bị khóa, mà không đòi mật khẩu và không đòi token truy cập.
- **FR-019**: Làm mới MUST chỉ cấp token truy cập mới (mã định danh `jti` và `iat` mới, hạn 15 phút, vai trò hiện tại của tài khoản); token làm mới MUST giữ nguyên tới khi hết hạn 7 ngày hoặc bị thu hồi (không xoay vòng).
- **FR-020**: Hệ thống MUST từ chối làm mới khi token làm mới không tồn tại, hết hạn, đã thu hồi, hoặc tài khoản bị khóa; lý do từ chối không được lộ thêm chi tiết nội bộ.

**Đăng xuất (UC08)**

- **FR-021**: Hệ thống MUST cho phép người dùng đã đăng nhập đăng xuất thiết bị hiện tại bằng yêu cầu mang cả token truy cập đang dùng và token làm mới của phiên đó.
- **FR-022**: Khi đăng xuất, hệ thống MUST thu hồi token truy cập đang dùng (không còn dùng được tới hết hạn gốc cộng độ lệch đồng hồ 60 giây của Gateway) và đánh dấu thu hồi đúng phiên của token làm mới đó; MUST NOT ảnh hưởng token hay phiên của thiết bị khác.
- **FR-023**: Sau khi đăng xuất, Gateway MUST từ chối ngay token truy cập đã thu hồi với 401.
- **FR-024**: Hệ thống MUST NOT thu hồi phiên của người khác: token làm mới trong yêu cầu đăng xuất phải thuộc đúng người dùng đang đăng nhập, nếu không yêu cầu bị từ chối và không có gì bị thu hồi.
- **FR-025**: Khi không ghi được việc thu hồi token truy cập (bộ nhớ đệm thu hồi lỗi), hệ thống MUST báo lỗi để người dùng thử lại, MUST NOT báo đăng xuất thành công.

**Đường vào ở Gateway**

- **FR-026**: Bốn đường đăng ký khách hàng, đăng ký đối tác, đăng nhập và làm mới phiên MUST là đường công khai ở Gateway (không đòi token, vẫn chịu giới hạn tần suất theo địa chỉ và gắn mã truy vết); đăng xuất MUST là đường cần đăng nhập.
- **FR-027**: Service phía sau MUST lấy danh tính người gọi từ header `X-User-Id` và `X-User-Roles` do Gateway gắn, MUST NOT tự giải mã token; riêng với các đường công khai ở trên, không có danh tính.

**Dữ liệu và hợp đồng**

- **FR-028**: Dữ liệu tài khoản MUST nằm trong cơ sở dữ liệu riêng của identity-service theo cấu trúc đã có (vai trò, người dùng, gán vai trò, token làm mới, bảng sự kiện chờ phát); MUST NOT đọc hay ghi cơ sở dữ liệu của service khác.
- **FR-029**: Lỗi do identity-service sinh ra MUST theo cùng định dạng bốn trường (`code`, `message`, `timestamp`, `traceId`) như hợp đồng HTTP của Gateway, thêm danh sách lỗi theo trường cho lỗi kiểm tra dữ liệu.
- **FR-030**: Dữ liệu khởi tạo MUST có sẵn ba vai trò và một tài khoản quản trị viên (đã có ở migration V2); hệ thống MUST NOT thay đổi mật khẩu mặc định đó ở tính năng này và MUST ghi chú rõ cần đổi khi triển khai thật.

### Key Entities

- **Người dùng (tài khoản)**: Họ tên, email (duy nhất, chữ thường), số điện thoại (duy nhất), mật khẩu băm, trạng thái (chưa xác thực / hoạt động / bị khóa), thời điểm đăng nhập gần nhất. Ở 002 tài khoản mới luôn ở trạng thái hoạt động.
- **Vai trò**: Ba vai trò cố định: khách hàng, chủ nhà hàng, quản trị viên. Mỗi tài khoản đăng ký mới có đúng một vai trò; quan hệ nhiều–nhiều giữa người dùng và vai trò đã có sẵn trong cấu trúc dữ liệu nhưng ở 002 chưa dùng để gán nhiều vai trò.
- **Phiên đăng nhập (token làm mới)**: Thuộc một người dùng; có dấu băm của token làm mới, thông tin thiết bị (trình duyệt, IP), hạn dùng, thời điểm thu hồi. Mỗi thiết bị một phiên.
- **Token truy cập**: Không lưu trong cơ sở dữ liệu; có mã định danh, thời điểm cấp, hạn 15 phút, vai trò; bị thu hồi qua danh sách thu hồi theo mã định danh.
- **Sự kiện `UserRegistered`**: Bản ghi trong bảng outbox, trạng thái chờ phát, gồm mã người dùng, email, họ tên, vai trò; ghi cùng giao dịch với tài khoản để notification-service dùng sau. Ở 002 chưa được phát đi.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Khách mới có thể đăng ký rồi đăng nhập thành công trong dưới 1 phút (hai bước, không phải xác thực thêm).
- **SC-002**: Trong kiểm thử, 100% yêu cầu đăng nhập sai (sai email hoặc sai mật khẩu) nhận cùng nội dung lỗi, người kiểm thử không phân biệt được hai trường hợp.
- **SC-003**: Sau khi đăng xuất, 100% yêu cầu dùng token truy cập cũ bị Gateway từ chối ngay từ yêu cầu kế tiếp (không chờ hết hạn 15 phút).
- **SC-004**: Đăng xuất ở một thiết bị không làm mất hiệu lực thiết bị khác của cùng người dùng trong 100% kiểm thử hai thiết bị.
- **SC-005**: Người dùng đã đăng nhập duy trì phiên liên tục tối đa 7 ngày mà không phải nhập lại mật khẩu, bằng cách làm mới mỗi khi token truy cập hết hạn.
- **SC-006**: 100% yêu cầu đăng ký cố gắng tự chọn vai trò quản trị viên (qua bất kỳ trường nào) cho kết quả tài khoản không có vai trò quản trị viên.
- **SC-007**: Không có tài khoản nào được tạo mà thiếu vai trò hoặc thiếu sự kiện `UserRegistered`, kể cả khi gặp lỗi giữa chừng hoặc đăng ký trùng đồng thời (kiểm tra bằng kịch bản lỗi và kịch bản song song).
- **SC-008**: Đăng nhập, làm mới và đăng ký trả kết quả trong dưới 1 giây ở điều kiện bình thường trên máy phát triển.
- **SC-009**: Không có mật khẩu hay token làm mới gốc nào xuất hiện trong cơ sở dữ liệu, log hay sự kiện (kiểm tra bằng rà soát và tìm chuỗi thử).

## Assumptions

- **Quy tắc mật khẩu (đã chốt)**: 8–64 ký tự ASCII in được, có ít nhất một chữ cái a–z/A–Z và một chữ số; không dấu cách, không chữ có dấu. Giới hạn trên 64 ký tự và tập ASCII (mỗi ký tự đúng 1 byte) bảo đảm mật khẩu không bao giờ vượt giới hạn 72 byte của thuật toán băm, nên không có trường hợp bị cắt ngầm.
- **Số điện thoại (đã chốt)**: bắt buộc khi đăng ký cả khách hàng và đối tác; 10 chữ số bắt đầu bằng 0, cho phép nhập khoảng trắng hoặc dấu chấm rồi chuẩn hóa thành 10 chữ số liền. Cột dữ liệu cho phép trống nhưng use case yêu cầu nhập.
- **Hai đường đăng ký riêng (đã chốt)**: một đường cho khách hàng, một đường cho đối tác, nhận cùng bộ trường dữ liệu; điểm vào quyết định vai trò, không có trường vai trò.
- **Báo trùng email (đã chốt)**: báo rõ "email đã được dùng" tại trường email khi đăng ký (use case 2a), chấp nhận việc người gọi có thể dò email qua đường đăng ký; đăng nhập thì không lộ (đã chốt).
- **Họ tên**: bắt buộc, tối đa 100 ký tự; email tối đa 255 ký tự (theo cấu trúc dữ liệu hiện có).
- **Token làm mới truyền thế nào, nơi giao diện lưu token**: không thuộc đặc tả này. Cách truyền token làm mới trong yêu cầu làm mới và đăng xuất: đã chốt ở plan: thân JSON; nơi lưu token ở trình duyệt chốt ở tính năng 003 (ĐM-08 phần 2).
- **Sự kiện `UserRegistered` (đã chốt)**: 002 chỉ ghi vào bảng outbox cùng giao dịch (FR-010). Job phát lên Kafka dời sang tính năng sau, khi có notification-service; ở 002 sự kiện nằm ở trạng thái chờ phát.
- **Phạm vi bị loại**: xác thực email (C01), quên mật khẩu (UC09), hồ sơ cá nhân và đổi mật khẩu (UC10), địa chỉ giao hàng (UC12), khóa/mở khóa tài khoản (UC30), đăng nhập Google, nộp hồ sơ nhà hàng và giấy tờ (tính năng khác), giao diện (tính năng 003), khóa tài khoản do đăng nhập sai nhiều lần, thu hồi mọi phiên khi đổi mật khẩu (ĐM-11).
- **Tài khoản bị khóa ở 002**: chưa có chức năng khóa; trạng thái bị khóa chỉ để kiểm thử đăng nhập và làm mới bằng dữ liệu đặt tay. Chưa ghi khóa thu hồi theo người dùng (ĐM-07 chưa cần chốt).
- **Phụ thuộc đã có (tính năng 001)**: API Gateway xác thực token theo hợp đồng `contracts/auth-token.md` và `contracts/gateway-http.md`, bộ nhớ đệm thu hồi token, cặp khóa ký token và hạ tầng cơ sở dữ liệu; cấu trúc dữ liệu identity-service đã có ở migration V1 và V2 (không sửa V1, V2).
- **Phụ thuộc cần cập nhật**: cấu hình đường công khai của Gateway phải thêm **bốn** đường: đăng ký khách hàng, đăng ký đối tác, đăng nhập, làm mới; hiện chỉ có hai đường VNPay tạm. Đăng xuất không thêm vì cần đăng nhập.
- **Tài khoản quản trị viên mặc định**: mật khẩu mặc định ở migration V2 chỉ dùng cho phát triển; đổi mật khẩu thuộc UC10 (ngoài phạm vi), nên chỉ ghi chú cảnh báo.
- **Người dùng và thiết bị**: người dùng có mạng ổn định; "thiết bị" được hiểu là một phiên đăng nhập (một token làm mới), không nhận diện thiết bị vật lý.
- **Ngôn ngữ thông báo lỗi**: tiếng Việt cho người dùng cuối.
