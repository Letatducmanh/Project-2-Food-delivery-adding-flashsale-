# Feature Specification: Nhà hàng đối tác (hồ sơ và kiểm duyệt)

**Feature Branch**: `004-nha-hang`

**Created**: 2026-11-22

**Status**: Draft

**Input**: User description: "Nhà hàng đối tác (tính năng 004-nha-hang) – phần hồ sơ và kiểm duyệt nhà hàng của restaurant-service: chủ nhà hàng nộp hồ sơ (thông tin quán, 1–2 loại hình, hai giấy tờ cơ sở), xem trạng thái, sửa và nộp lại khi bị từ chối, sửa thông tin và nộp giấy tờ mới sau khi được duyệt, bật hoặc tạm ngưng nhận đơn; quản trị viên xem hàng chờ, xem giấy tờ, duyệt hoặc từ chối từng giấy tờ và cả hồ sơ; ai cũng lấy được danh sách 12 loại hình quán." Phạm vi: UC07 bước 2, UC22, UC22.1, UC23.1, UC31, UC31.1, UC31.2.

## Clarifications

### Session 2026-11-22

Các điểm sinh viên đã chốt trong mô tả đầu vào (không hỏi lại):

- Q: Mỗi chủ nhà hàng có mấy nhà hàng, trạng thái ban đầu thế nào? → A: Đúng một nhà hàng. Hồ sơ mới ở trạng thái chờ duyệt và tạm ngưng nhận đơn; chỉ quán đã duyệt mới được bật nhận đơn.
- Q: Nộp hồ sơ lần đầu chia bước hay một lần? → A: MỘT yêu cầu duy nhất gồm thông tin quán, loại hình và hai tệp, xử lý trọn vẹn hoặc không gì cả. Backend không có trạng thái nháp; chia bước nhập là việc của giao diện (tính năng sau). Chủ quán đã có tài khoản nhưng chưa nộp hồ sơ thì "hồ sơ của tôi" trả không tìm thấy.
- Q: Hồ sơ bị từ chối thì sao? → A: Chủ quán thấy trạng thái bị từ chối kèm lý do khi mở hồ sơ, sửa thông tin, tải lại giấy tờ không đạt rồi gửi lại; hồ sơ về chờ duyệt và lý do cũ bị xóa; không giới hạn số lần nộp lại; chưa có thông báo chủ động.
- Q: Quán đã duyệt sửa thông tin có phải duyệt lại không? → A: Không. Sửa tên, địa chỉ, số điện thoại, phí giao, loại hình có hiệu lực ngay. Chỉ giấy tờ cơ sở mới cần Admin xem lại, và quán vẫn hoạt động trong lúc chờ.
- Q: Quy tắc tệp giấy tờ? → A: Chỉ PDF, JPEG, PNG; tối đa 10 MiB mỗi tệp; kiểm tra loại tệp thật chứ không chỉ tin khai báo của người gửi; tên lưu do hệ thống sinh; giấy tờ không công khai, chỉ Admin và chủ quán sở hữu tải về được.
- Q: Xác thực và phân quyền? → A: Chỉ Gateway giải mã token; restaurant-service tự kiểm vai trò và quyền sở hữu ở từng thao tác. Không đổi identity-service.
- Q: Tranh chấp khi xử lý đồng thời? → A: Hai người sửa cùng lúc thì người đến sau bị từ chối vì dữ liệu đã đổi; hai Admin xử lý cùng một hồ sơ hoặc giấy tờ thì người đến sau được báo "đã được xử lý".
- Q: Sự kiện? → A: Chỉ ghi vào bảng outbox cùng giao dịch: `RestaurantApproved` khi duyệt hồ sơ, `RestaurantRejected` khi từ chối hồ sơ; chưa có tiến trình phát lên Kafka, chưa có notification-service.
- Q: Cách xử lý giấy tờ mới và quy tắc duyệt hồ sơ? → A: Để bước `/speckit-clarify` chốt; đã chốt ở các câu trả lời bên dưới.

Kết quả bước `/speckit-clarify` (sinh viên trả lời):

- Q: Admin có được duyệt hồ sơ nhà hàng khi chưa duyệt xong hai giấy tờ bắt buộc không? → A: Không (phương án A). Chỉ duyệt được hồ sơ khi cả hai loại giấy bắt buộc đều có giấy hiện hành đã được duyệt; từ chối hồ sơ không đòi điều kiện về giấy. Duyệt hồ sơ không tự động đổi trạng thái giấy nào.
- Q: Khi quán đã duyệt nộp giấy tờ mới mà giấy cùng loại trước đó còn chờ xem thì xử lý thế nào, và Admin tìm giấy mới ở đâu? → A: Phương án A. Mỗi loại có tối đa một giấy chờ xem; nộp thêm thì giấy chờ cũ thành "đã được thay" và giấy mới là giấy chờ duyệt duy nhất. Admin có danh sách riêng "quán đã duyệt có giấy mới chờ xem", tách khỏi hàng chờ hồ sơ.
- Q: Khi hồ sơ bị từ chối, chủ quán được tải lại giấy nào, và giấy thay thế làm giấy bị từ chối cũ thành gì? → A: Phương án A. Chỉ tải lại được loại giấy mà giấy hiện hành đang không hợp lệ; giấy đã hợp lệ bị khóa cho tới khi hồ sơ được duyệt (muốn đổi thì dùng luồng giấy mới sau khi quán đã duyệt). Giấy thay thế vào thì giấy không hợp lệ cũ thành "đã được thay" ngay. Gửi lại bị chặn nếu còn loại giấy bắt buộc nào có giấy hiện hành không hợp lệ.
- Q: Khi hồ sơ đang chờ duyệt, chủ quán có được sửa thông tin quán hoặc tải lại giấy tờ không? → A: Phương án A, khóa hoàn toàn. Hồ sơ chờ duyệt chỉ được xem (khớp UC07 bước 9). Hệ quả đã chấp nhận: giấy bị Admin từ chối khi hồ sơ còn chờ duyệt chỉ được thay sau khi Admin từ chối cả hồ sơ; Admin phải từ chối cả hồ sơ (kèm lý do) để chủ quán sửa và nộp lại, mỗi vòng ghi một sự kiện `RestaurantRejected`.
- Q: Hàng chờ duyệt của Admin xếp theo thời điểm nào khi hồ sơ bị từ chối rồi nộp lại? → A: Phương án A. Xếp theo thời điểm gửi hồ sơ lần đầu (thời điểm tạo nhà hàng); hồ sơ nộp lại giữ nguyên vị trí theo lần gửi đầu. Không thêm cột và không cần migration `V3` cho việc này.

Lượt làm rõ thứ hai (2026-11-22):

- Q: Khi hồ sơ bị từ chối mà giấy hiện hành của một loại giấy bắt buộc đang chờ xem, chủ quán có được tải giấy khác thay vào không? → A: Phương án B. Thay được giấy không hợp lệ và giấy chờ xem; chỉ giấy hợp lệ bị khóa. Giấy chờ cũ thành "đã được thay", giấy mới là giấy chờ duy nhất của loại đó (cùng quy tắc FR-027).
- Q: Việc tải và đổi ảnh quán (logo, ảnh bìa) có nằm trong 004 không, và nếu có thì khi nào chủ quán được tải? → A: Phương án A, ngoài 004. 004 không nhập, không sửa, không tải, không phục vụ ảnh quán; hai cột ảnh trong cấu trúc dữ liệu giữ trống. Hệ quả đã chấp nhận: UC22 gốc (có "ảnh" trong các trường sửa) chưa trọn ở 004; cần một tính năng sau cho đường tải và xem ảnh công khai (đường công khai mới ở Gateway, kiểm tra loại tệp thật, kho tệp riêng) trước hoặc cùng lúc với trang khách xem quán ở tính năng 006, và ghi vào `docs/tien-do-thiet-ke-csdl.md` khi xong 004.
- Q: Mô tả quán và giờ mở/đóng cửa có nằm trong 004 không? → A: Phương án A, cả ba ngoài 004 (khớp danh sách trường của UC07.1 và UC22). Ba cột `description`, `open_time`, `close_time` giữ trống; trang khách ở 006 chưa có mô tả và giờ mở cửa cho tới khi có tính năng thêm chúng.
- Q: Địa chỉ nhà hàng nhập bằng chữ tự do ba ô hay chọn tỉnh/thành và phường/xã từ danh sách? → A: Phương án A, chữ tự do ba ô (số nhà đường, phường/xã, tỉnh/thành), đều bắt buộc, bỏ khoảng trắng hai đầu, không đối chiếu danh mục địa giới, không có bảng địa giới và không cần migration cho việc này. Hệ quả đã chấp nhận: cùng một nơi có thể viết nhiều kiểu; lọc theo khu vực sau này cần chuẩn hóa dữ liệu.
- Q: Chấp nhận hay đổi hai giá trị mặc định: phí giao tối đa 1 000 000 đồng, và hàng chờ phân trang mặc định 20, tối đa 100? → A: Phương án A, chấp nhận cả hai (phí giao tối đa 1 000 000 đồng; hàng chờ mặc định 20 hồ sơ mỗi trang, tối đa 100).

Duyệt kế hoạch kỹ thuật (2026-11-22): sinh viên chốt theo đề xuất các quyết định D1, D2, D3, D5, D7, D9, D10, D11, D12 và đồng ý D6, D18 của `research.md`. Hai điều ảnh hưởng spec:

- Q: Có đồng ý năm điểm diễn giải spec ở D18 không (phí giao tùy chọn lúc nộp và sửa; định nghĩa giấy hiện hành; giấy không hợp lệ cũ cũng thành "đã được thay" khi quán đã duyệt nộp giấy mới; giấy chờ xem của hồ sơ bị từ chối giữ nguyên; số phiên bản chỉ ở sửa và gửi lại)? → A: Đồng ý cả năm. Định nghĩa "giấy hiện hành" thành yêu cầu chức năng FR-014a; bốn điểm còn lại ghi ở FR-007, FR-014b, FR-019, FR-022, FR-027, FR-042.
- Q: Tên tệp lưu và đuôi tên tệp lấy từ đâu? → A: Tên do hệ thống sinh; đuôi lấy từ loại nội dung đã xác định bằng nội dung thật, không lấy từ tên tệp người dùng đặt (FR-011).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Chủ nhà hàng nộp hồ sơ và xem trạng thái (Priority: P1)

Là chủ nhà hàng đã có tài khoản và đã đăng nhập, tôi gửi một lần: tên quán, số điện thoại quán, địa chỉ (số nhà đường, phường/xã, tỉnh/thành), 1–2 loại hình quán (loại thứ nhất là chính) và hai tệp giấy tờ (giấy phép kinh doanh, giấy chứng nhận cơ sở đủ điều kiện an toàn thực phẩm). Hệ thống tạo nhà hàng ở trạng thái chờ duyệt, tạm ngưng nhận đơn. Sau đó tôi mở "hồ sơ của tôi" để xem thông tin đã nộp, loại hình, từng giấy tờ và trạng thái hồ sơ.

**Why this priority**: Không có hồ sơ thì không có nhà hàng; mọi tính năng sau (duyệt, thực đơn, đặt món) đều bắt đầu từ đây. Đây là lát cắt tối thiểu mang giá trị: có một nhà hàng đang chờ Admin xem xét.

**Independent Test**: Đăng nhập tài khoản chủ nhà hàng mới (chưa có quán), gọi "hồ sơ của tôi" thấy không tìm thấy; gửi hồ sơ hợp lệ rồi gọi lại, thấy hồ sơ chờ duyệt, tạm ngưng nhận đơn, hai loại giấy tờ ở trạng thái chờ xem.

**Acceptance Scenarios**:

1. **Given** chủ nhà hàng đã đăng nhập và chưa có nhà hàng, **When** gửi thông tin quán hợp lệ, 1 hoặc 2 loại hình hợp lệ và hai tệp đúng loại (PDF/JPEG/PNG, ≤ 10 MiB), **Then** hệ thống tạo đúng một nhà hàng thuộc về người gửi ở trạng thái chờ duyệt và tạm ngưng nhận đơn, lưu loại hình theo thứ tự (loại 1 là chính), lưu hai giấy tờ ở trạng thái chờ xem, và báo thành công.
2. **Given** chủ nhà hàng chưa nộp hồ sơ, **When** mở "hồ sơ của tôi", **Then** nhận phản hồi không tìm thấy (không phải lỗi hệ thống).
3. **Given** chủ nhà hàng đã nộp hồ sơ, **When** mở "hồ sơ của tôi", **Then** thấy thông tin quán, loại hình (kèm thứ tự), trạng thái hồ sơ, trạng thái nhận đơn và danh sách giấy tờ (loại, tên tệp gốc, dung lượng, trạng thái, ghi chú nếu có) và tải lại được từng giấy tờ của chính mình.
4. **Given** chủ nhà hàng đã có một nhà hàng (ở bất kỳ trạng thái nào), **When** gửi hồ sơ lần nữa, **Then** bị từ chối với báo "tài khoản đã có nhà hàng", không tạo gì thêm.
5. **Given** dữ liệu sai (thiếu tên, địa chỉ hoặc số điện thoại; số điện thoại sai định dạng; 0 hoặc 3 loại hình; hai loại hình trùng nhau; loại hình không có trong danh sách; thiếu một trong hai giấy tờ), **When** gửi hồ sơ, **Then** hệ thống báo lỗi theo từng trường và không tạo nhà hàng.
6. **Given** một tệp có định dạng không phải PDF/JPEG/PNG, hoặc lớn hơn 10 MiB, hoặc đuôi tệp và khai báo loại nói PDF nhưng nội dung thực không phải PDF, hoặc tệp rỗng, **When** gửi hồ sơ, **Then** hệ thống từ chối kèm lỗi tại đúng tệp đó và không tạo nhà hàng, không để lại tệp mồ côi trong kho.
7. **Given** lỗi xảy ra giữa chừng khi lưu (ghi tệp hoặc ghi dữ liệu thất bại), **When** hồ sơ đang được xử lý, **Then** không có nhà hàng, loại hình, giấy tờ hay sự kiện nào tồn tại nửa chừng và chủ quán nộp lại được.
8. **Given** người gọi không có vai trò chủ nhà hàng (khách hàng, quản trị viên) hoặc chưa đăng nhập, **When** gửi hồ sơ hay mở "hồ sơ của tôi", **Then** bị từ chối (chưa đăng nhập: không xác thực; sai vai trò: không đủ quyền).

---

### User Story 2 - Quản trị viên xem hàng chờ, duyệt giấy tờ và duyệt hoặc từ chối hồ sơ (Priority: P1)

Là quản trị viên, tôi mở danh sách hồ sơ nhà hàng chờ duyệt (hồ sơ gửi sớm nhất đứng trước), mở một hồ sơ để xem thông tin quán, loại hình và tải xem hai giấy tờ, duyệt hoặc từ chối từng giấy tờ (từ chối bắt buộc có lý do), rồi duyệt hoặc từ chối cả hồ sơ (từ chối bắt buộc có lý do).

**Why this priority**: Cùng Story 1 tạo thành vòng kiểm duyệt trọn vẹn; thiếu nó quán không bao giờ được duyệt và không thể mở nhận đơn.

**Independent Test**: Với một hồ sơ chờ duyệt có sẵn, đăng nhập Admin, xem hàng chờ thấy hồ sơ, tải hai giấy tờ, duyệt cả hai, duyệt hồ sơ; kiểm tra quán chuyển sang đã duyệt, ghi người duyệt và thời điểm, và có đúng một sự kiện `RestaurantApproved` chờ phát.

**Acceptance Scenarios**:

1. **Given** có nhiều hồ sơ chờ duyệt, **When** Admin mở hàng chờ, **Then** chỉ thấy hồ sơ chờ duyệt, hồ sơ gửi sớm nhất đứng trước, có phân trang.
2. **Given** một hồ sơ chờ duyệt, **When** Admin mở chi tiết, **Then** thấy thông tin quán, loại hình, danh sách giấy tờ với trạng thái, và tải được từng tệp giấy tờ.
3. **Given** một giấy tờ đang chờ xem, **When** Admin duyệt, **Then** giấy tờ chuyển sang hợp lệ, ghi người duyệt và thời điểm.
4. **Given** một giấy tờ đang chờ xem, **When** Admin từ chối kèm lý do, **Then** giấy tờ chuyển sang không hợp lệ và lưu lý do; **When** Admin từ chối mà không có lý do (trống hoặc chỉ khoảng trắng), **Then** bị từ chối thao tác kèm lỗi tại trường lý do và giấy tờ không đổi.
5. **Given** hồ sơ chờ duyệt mà cả hai giấy tờ bắt buộc đã được duyệt, **When** Admin duyệt hồ sơ, **Then** nhà hàng chuyển sang đã duyệt, ghi người duyệt và thời điểm, và có đúng một sự kiện `RestaurantApproved` (mã nhà hàng, mã chủ quán, tên quán) ở trạng thái chờ phát, ghi cùng giao dịch.
6. **Given** hồ sơ chờ duyệt mà còn một giấy bắt buộc đang chờ xem hoặc đã bị từ chối, **When** Admin duyệt hồ sơ, **Then** bị từ chối thao tác, báo rõ loại giấy chưa đạt, hồ sơ và giấy tờ không đổi, không có sự kiện nào.
7. **Given** hồ sơ chờ duyệt (giấy tờ ở trạng thái bất kỳ), **When** Admin từ chối hồ sơ kèm lý do, **Then** nhà hàng chuyển sang bị từ chối, lưu lý do, người từ chối và thời điểm, và có đúng một sự kiện `RestaurantRejected` (kèm lý do) chờ phát cùng giao dịch; **When** không có lý do, **Then** bị từ chối thao tác và không có gì thay đổi, không có sự kiện nào.
8. **Given** hai Admin cùng mở một hồ sơ chờ duyệt, **When** cả hai gửi quyết định gần như cùng lúc, **Then** đúng một quyết định thành công, người đến sau nhận thông báo "đã được xử lý", và chỉ có một sự kiện được ghi. Tương tự cho một giấy tờ.
9. **Given** hồ sơ không còn ở trạng thái chờ duyệt (đã duyệt hoặc đã từ chối), **When** Admin duyệt hoặc từ chối lần nữa, **Then** bị báo "đã được xử lý", không đổi gì và không ghi sự kiện.
10. **Given** người gọi không phải quản trị viên (chủ nhà hàng, khách hàng, chưa đăng nhập), **When** gọi bất kỳ thao tác nào của Admin, **Then** bị từ chối.

---

### User Story 3 - Chủ nhà hàng sửa và nộp lại hồ sơ bị từ chối (Priority: P2)

Là chủ nhà hàng có hồ sơ bị từ chối, tôi mở hồ sơ của mình, thấy trạng thái "bị từ chối" kèm lý do và giấy tờ nào không đạt, sửa thông tin quán và loại hình, tải lại các giấy tờ không đạt, rồi bấm gửi lại. Hồ sơ trở về chờ duyệt, lý do cũ biến mất.

**Why this priority**: Không có luồng này, hồ sơ bị từ chối là ngõ cụt và chủ quán phải bỏ tài khoản. Phụ thuộc Story 1 và 2 nên xếp sau.

**Independent Test**: Từ một hồ sơ đã bị từ chối (một giấy tờ bị từ chối), đăng nhập chủ quán: thấy lý do; sửa tên, tải lại giấy tờ không đạt, gửi lại; kiểm tra hồ sơ về chờ duyệt, lý do cũ xóa, xuất hiện lại trong hàng chờ của Admin.

**Acceptance Scenarios**:

1. **Given** hồ sơ bị từ chối, **When** chủ quán mở hồ sơ của mình, **Then** thấy trạng thái bị từ chối, lý do từ chối hồ sơ, và trạng thái cùng ghi chú của từng giấy tờ.
2. **Given** hồ sơ bị từ chối, **When** chủ quán sửa thông tin quán và/hoặc loại hình hợp lệ, **Then** thay đổi được lưu, hồ sơ vẫn ở trạng thái bị từ chối cho tới khi bấm gửi lại.
3. **Given** hồ sơ bị từ chối có giấy hiện hành không hợp lệ, **When** chủ quán tải lên giấy thay thế đúng loại đó (PDF/JPEG/PNG, ≤ 10 MiB), **Then** giấy mới ở trạng thái chờ xem và giấy không hợp lệ cũ chuyển sang "đã được thay" ngay.
4. **Given** hồ sơ bị từ chối mà giấy hiện hành của một loại đang chờ xem (Admin từ chối hồ sơ trước khi xem giấy, hoặc giấy thay thế đang chờ), **When** chủ quán tải giấy khác cho loại đó, **Then** giấy chờ cũ chuyển sang "đã được thay" và giấy mới là giấy chờ xem duy nhất của loại đó; hai lần tải liên tiếp cũng chỉ còn một giấy chờ.
5. **Given** hồ sơ bị từ chối mà giấy hiện hành của một loại đã hợp lệ, **When** chủ quán tải giấy thay cho loại đó, **Then** bị từ chối thao tác (giấy đã hợp lệ bị khóa tới khi hồ sơ được duyệt), giấy hiện hành không đổi.
6. **Given** hồ sơ bị từ chối mà còn một giấy bắt buộc chưa được thay (đang hiện hành là không hợp lệ), **When** chủ quán bấm gửi lại, **Then** bị từ chối thao tác, báo rõ giấy nào cần tải lại.
7. **Given** hồ sơ bị từ chối đã sửa xong, **When** chủ quán bấm gửi lại, **Then** hồ sơ chuyển về chờ duyệt, lý do và thông tin người từ chối cũ được xóa, hồ sơ xuất hiện trong hàng chờ của Admin; số lần nộp lại không bị giới hạn.
8. **Given** hồ sơ đang chờ duyệt hoặc đã được duyệt, **When** chủ quán bấm "gửi lại", **Then** bị từ chối thao tác (không có gì để nộp lại).
9. **Given** hồ sơ đang chờ duyệt (kể cả khi một giấy đã bị Admin từ chối nhưng hồ sơ chưa bị từ chối), **When** chủ quán sửa thông tin, sửa loại hình hoặc tải giấy tờ, **Then** bị từ chối vì hồ sơ đang chờ duyệt và không có gì thay đổi.
10. **Given** chủ quán tải một tệp sai định dạng hoặc quá lớn khi thay giấy, **When** gửi, **Then** bị từ chối kèm lỗi tại tệp và giấy cũ không bị đổi.
11. **Given** chủ quán đang sửa trên hai tab, **When** cả hai gửi thay đổi cùng lúc, **Then** người đến sau bị từ chối vì dữ liệu đã đổi và được yêu cầu mở lại hồ sơ.

---

### User Story 4 - Chủ nhà hàng đã được duyệt quản lý quán và bật/tạm ngưng nhận đơn (Priority: P2)

Là chủ nhà hàng có quán đã duyệt, tôi sửa tên, địa chỉ, số điện thoại, phí giao hàng và loại hình (có hiệu lực ngay, không cần duyệt lại), và bật hoặc tạm ngưng nhận đơn. Chỉ quán đã duyệt mới bật được nhận đơn.

**Why this priority**: Mở khóa giá trị của việc được duyệt: quán điều chỉnh được và quyết định có nhận đơn hay không (các tính năng thực đơn, đặt món sau này dựa vào cờ này). Phụ thuộc Story 2.

**Independent Test**: Với quán đã duyệt (đang tạm ngưng), đăng nhập chủ quán: đổi phí giao và loại hình, kiểm tra hiệu lực ngay và trạng thái vẫn đã duyệt; bật nhận đơn thấy thành công; tạm ngưng thấy thành công; với quán chờ duyệt hoặc bị từ chối thì bật nhận đơn bị từ chối.

**Acceptance Scenarios**:

1. **Given** quán đã duyệt, **When** chủ quán sửa tên, địa chỉ, số điện thoại, phí giao (số nguyên đồng, không âm) và 1–2 loại hình hợp lệ, **Then** thay đổi có hiệu lực ngay, trạng thái duyệt không đổi, không có sự kiện nào được ghi, không có hàng chờ duyệt nào được tạo.
2. **Given** quán đã duyệt đang tạm ngưng, **When** chủ quán bật nhận đơn, **Then** trạng thái nhận đơn thành đang nhận; **When** tạm ngưng, **Then** trở lại tạm ngưng; thao tác lặp lại (bật khi đang bật) không gây lỗi và giữ nguyên trạng thái.
3. **Given** quán đang chờ duyệt hoặc bị từ chối, **When** chủ quán cố bật nhận đơn, **Then** bị từ chối kèm lý do ("chỉ quán đã duyệt mới được nhận đơn"); tạm ngưng thì vẫn hợp lệ nhưng không đổi gì.
4. **Given** dữ liệu sai (phí giao âm hoặc không phải số nguyên, tên rỗng, số điện thoại sai định dạng, loại hình sai), **When** chủ quán sửa, **Then** báo lỗi theo từng trường và không đổi gì.
5. **Given** chủ quán A, **When** thử đọc hay sửa quán của chủ quán B (bằng cách đoán mã nhà hàng ở bất kỳ đường nào có mã), **Then** nhận phản hồi như quán không tồn tại và không có dữ liệu nào lộ ra.
6. **Given** hai thay đổi đồng thời lên cùng một quán đã duyệt (hai tab của chủ quán), **When** gửi, **Then** người đến sau bị từ chối vì dữ liệu đã đổi, không ghi đè mù quáng.

---

### User Story 5 - Quán đã duyệt nộp giấy tờ mới và Admin xử lý (Priority: P3)

Là chủ nhà hàng đã được duyệt, khi giấy tờ cơ sở đổi (gia hạn, cấp lại), tôi tải lên giấy mới thay cho loại giấy cũ. Trong lúc chờ Admin xem, quán vẫn hoạt động bình thường và giấy cũ vẫn là giấy hiện hành. Admin thấy các giấy tờ mới chờ xem, duyệt (giấy cũ cùng loại chuyển sang "đã được thay") hoặc từ chối kèm lý do (giấy cũ vẫn hiện hành).

**Why this priority**: Là hành vi bảo trì sau duyệt; hệ thống vận hành được mà không cần nó nên xếp cuối.

**Independent Test**: Với quán đã duyệt đang nhận đơn, nộp giấy phép kinh doanh mới; kiểm tra quán vẫn đã duyệt và đang nhận đơn; Admin thấy giấy mới trong danh sách chờ; duyệt thì giấy cũ chuyển "đã được thay"; nộp giấy mới nữa và từ chối thì giấy cũ giữ nguyên hợp lệ.

**Acceptance Scenarios**:

1. **Given** quán đã duyệt, **When** chủ quán tải giấy mới hợp lệ cho một loại giấy, **Then** giấy mới ở trạng thái chờ xem, giấy hiện hành cũ giữ nguyên, trạng thái duyệt và nhận đơn của quán không đổi.
2. **Given** có giấy mới của quán đã duyệt đang chờ, **When** Admin mở danh sách riêng "quán đã duyệt có giấy mới chờ xem" (tách khỏi hàng chờ hồ sơ), **Then** thấy quán đó kèm giấy mới, mở và tải xem được.
3. **Given** giấy mới đang chờ, **When** Admin duyệt, **Then** giấy mới thành hợp lệ và giấy cũ cùng loại chuyển sang "đã được thay"; không có sự kiện nào được ghi.
4. **Given** giấy mới đang chờ, **When** Admin từ chối kèm lý do, **Then** giấy mới thành không hợp lệ kèm lý do, giấy cũ vẫn hợp lệ, quán không đổi; chủ quán thấy lý do khi mở hồ sơ.
5. **Given** quán đã duyệt đã có một giấy mới chờ xem hoặc đã bị Admin từ chối cho cùng loại, **When** chủ quán tải thêm giấy mới nữa cho loại đó, **Then** giấy chờ hoặc giấy bị từ chối cũ chuyển sang "đã được thay", giấy vừa tải thành giấy chờ xem duy nhất của loại đó, và giấy hợp lệ hiện hành giữ nguyên.
6. **Given** tệp sai định dạng hoặc quá lớn, **When** nộp giấy mới, **Then** bị từ chối kèm lỗi tại tệp, giấy hiện hành không đổi.

---

### User Story 6 - Ai cũng lấy được danh sách 12 loại hình quán (Priority: P3)

Là bất kỳ ai, kể cả chưa đăng nhập, tôi lấy được danh sách loại hình quán (tên, mã định danh dạng chữ, biểu tượng, thứ tự hiển thị) để hiển thị biểu mẫu chọn loại hình và, ở tính năng sau, ô danh mục trang chủ.

**Why this priority**: Nhỏ, độc lập, chỉ đọc; nhưng giao diện biểu mẫu hồ sơ cần nó. Ưu tiên thấp hơn vì chủ quán gửi hồ sơ được ngay khi biết mã loại hình.

**Independent Test**: Không đăng nhập, gọi danh sách thấy đúng 12 loại theo thứ tự hiển thị 1–12 và không cần token.

**Acceptance Scenarios**:

1. **Given** người gọi chưa đăng nhập, **When** lấy danh sách loại hình, **Then** nhận đủ 12 loại đang hoạt động, sắp theo thứ tự hiển thị, mỗi loại có mã, tên, mã chữ, biểu tượng.
2. **Given** loại hình đã bị đặt không hoạt động trong dữ liệu, **When** lấy danh sách hoặc chọn loại hình khi gửi hồ sơ, **Then** loại đó không xuất hiện và không chọn được.

---

### Edge Cases

- Hai yêu cầu nộp hồ sơ đồng thời của cùng một chủ quán: đúng một yêu cầu thành công, yêu cầu còn lại nhận lỗi "đã có nhà hàng"; không có hai nhà hàng, không có tệp mồ côi.
- Tệp có đuôi `.pdf` nhưng nội dung là chương trình thực thi, hoặc `Content-Type` khai báo là ảnh nhưng nội dung không phải ảnh: bị từ chối dựa trên nội dung thật, không dựa vào khai báo hay đuôi tệp.
- Tên tệp người dùng đặt chứa ký tự đường dẫn (`../`), ký tự điều khiển, tên rất dài hoặc tiếng Việt có dấu: tên gốc chỉ dùng để hiển thị (đã làm sạch, cắt độ dài); đường lưu trên đĩa do hệ thống sinh, không bao giờ chứa tên người dùng đặt.
- Tệp tên `anh.exe` nhưng nội dung là PNG hợp lệ: được chấp nhận theo nội dung và lưu với đuôi `png`; tên và đuôi do người dùng đặt không ảnh hưởng tên lưu (FR-011).
- Một tệp quá 10 MiB: bị từ chối trước khi lưu hoàn chỉnh; ở tầng cổng cũng có giới hạn tổng kích thước thân yêu cầu cho đường tải tệp, tính tới hai tệp mỗi lần nộp hồ sơ.
- Mã nhà hàng hoặc mã giấy tờ không tồn tại, hoặc thuộc quán khác: cùng một phản hồi "không tìm thấy" như nhau, không lộ việc tồn tại.
- Tải tệp giấy tờ của quán khác bằng cách đoán mã: không tải được; không đăng nhập: không tải được; tệp thật mất khỏi kho nhưng bản ghi còn: báo lỗi rõ, không lộ đường dẫn nội bộ.
- Chủ quán nộp giấy mới cho cùng một loại hai lần liên tiếp rất nhanh: cuối cùng chỉ có một giấy chờ xem của loại đó.
- Chủ quán gửi yêu cầu sửa thông tin hoặc giấy tờ đúng lúc Admin duyệt hoặc từ chối hồ sơ, hoặc từ một trang còn hiển thị trạng thái cũ: trạng thái được kiểm tại thời điểm xử lý (FR-025). Nếu hồ sơ đang chờ duyệt thì yêu cầu sửa bị từ chối vì khóa; nếu Admin vừa xử lý xong và yêu cầu mang số phiên bản cũ thì bị từ chối vì dữ liệu đã đổi. Quyết định của Admin không bao giờ bị yêu cầu sửa ghi đè, và không bên nào mất dữ liệu.
- Admin duyệt hoặc từ chối giấy tờ: chỉ khi hồ sơ đang chờ duyệt (xử lý cùng hồ sơ) hoặc đã duyệt (giấy mới, Story 5). Hồ sơ bị từ chối thì chưa xử lý giấy tờ; giấy chờ xem của hồ sơ đó được xử lý sau khi chủ quán gửi lại. Giấy đã xử lý thì báo "đã được xử lý".
- Hồ sơ bị từ chối nhưng mọi giấy tờ đều đang hợp lệ (Admin từ chối vì thông tin quán): chủ quán chỉ cần sửa thông tin rồi gửi lại, không phải tải lại giấy tờ.
- Lý do từ chối dài hơn 500 ký tự hoặc toàn khoảng trắng: bị từ chối kèm lỗi tại trường lý do; lý do được cắt khoảng trắng hai đầu.
- Phí giao hàng rất lớn (vượt khả năng của số nguyên 64 bit) hoặc có phần thập phân: báo lỗi định dạng, không làm tròn ngầm.
- Chưa có tiến trình phát sự kiện: duyệt và từ chối hồ sơ vẫn thành công, sự kiện nằm ở trạng thái chờ phát trong bảng outbox.
- Thư mục lưu tệp được tạo nếu chưa có; không tạo được hoặc không ghi được thì nộp hồ sơ thất bại và không báo thành công giả (không tạo nhà hàng, báo lỗi hệ thống).

## Requirements *(mandatory)*

### Functional Requirements

**Danh sách loại hình (UC07.1, UC02 dùng sau)**

- **FR-001**: Hệ thống MUST trả danh sách các loại hình quán đang hoạt động (12 loại nạp sẵn) cho bất kỳ ai, kể cả chưa đăng nhập, sắp theo thứ tự hiển thị; mỗi loại gồm mã, tên, mã chữ, biểu tượng.
- **FR-002**: Loại hình không hoạt động MUST NOT xuất hiện trong danh sách và MUST NOT chọn được khi gửi hoặc sửa hồ sơ.

**Nộp hồ sơ lần đầu (UC07 bước 2)**

- **FR-003**: Hệ thống MUST cho phép người dùng có vai trò chủ nhà hàng nộp hồ sơ bằng MỘT yêu cầu duy nhất gồm: tên quán, số điện thoại quán, địa chỉ (số nhà đường, phường/xã, tỉnh/thành), 1–2 loại hình khác nhau (loại thứ nhất là chính) và hai tệp giấy tờ (giấy phép kinh doanh, giấy chứng nhận cơ sở đủ điều kiện an toàn thực phẩm).
- **FR-004**: Hệ thống MUST xử lý nộp hồ sơ trọn vẹn hoặc không gì cả: nhà hàng, loại hình, giấy tờ và tệp đã lưu cùng tồn tại hoặc không cái nào tồn tại. Hệ thống MUST NOT có trạng thái nháp.
- **FR-005**: Nhà hàng mới MUST ở trạng thái chờ duyệt và tạm ngưng nhận đơn; chủ sở hữu MUST là người gọi (lấy từ danh tính do Gateway gắn), MUST NOT lấy từ dữ liệu người gọi gửi.
- **FR-006**: Mỗi chủ nhà hàng MUST có tối đa một nhà hàng; nộp hồ sơ khi đã có nhà hàng (ở bất kỳ trạng thái nào) MUST bị từ chối với báo "tài khoản đã có nhà hàng", kể cả khi hai yêu cầu đồng thời.
- **FR-007**: Hệ thống MUST kiểm tra dữ liệu và báo lỗi theo từng trường:
  - Tên quán bắt buộc, tối đa 150 ký tự (sau khi bỏ khoảng trắng hai đầu).
  - Số điện thoại quán bắt buộc, 10 chữ số bắt đầu bằng 0, cho phép nhập kèm khoảng trắng hoặc dấu chấm rồi chuẩn hóa thành 10 chữ số liền (cùng quy tắc với tài khoản).
  - Số nhà đường bắt buộc tối đa 255 ký tự; phường/xã và tỉnh/thành bắt buộc, mỗi trường tối đa 100 ký tự.
  - Phí giao hàng là trường tùy chọn khi nộp hồ sơ: bỏ trống thì bằng 0; có giá trị thì phải theo FR-023.
  - Loại hình: 1 hoặc 2 mã, không trùng nhau, đều tồn tại và đang hoạt động.
  - Cả hai tệp giấy tờ bắt buộc; thiếu một tệp MUST bị báo tại đúng loại giấy đó.
- **FR-008**: Với tên quán, hệ thống MUST bỏ khoảng trắng hai đầu trước khi kiểm tra và lưu; tên quán MUST NOT cần duy nhất toàn hệ thống.

**Tệp giấy tờ (UC07.2, UC22.1, UC31.1)**

- **FR-009**: Hệ thống MUST chỉ chấp nhận tệp giấy tờ PDF, JPEG, PNG, dung lượng từ 1 byte đến 10 MiB (10 485 760 byte = 10 * 1 048 576) mỗi tệp; tệp rỗng, quá lớn hoặc loại khác MUST bị từ chối kèm lỗi tại đúng tệp.
- **FR-010**: Hệ thống MUST xác định loại tệp bằng nội dung thật (dấu hiệu đầu tệp), MUST NOT chỉ tin `Content-Type` hay đuôi tệp người gửi khai báo; khi khai báo và nội dung mâu thuẫn MUST từ chối.
- **FR-011**: Hệ thống MUST lưu tệp ở thư mục cấu hình được với tên do hệ thống sinh (không chứa tên người dùng đặt), trong đó đuôi tên tệp lấy từ loại nội dung đã xác định bằng nội dung thật của tệp (PDF → `pdf`, JPEG → `jpg`, PNG → `png`), không bao giờ từ tên tệp hay đuôi tệp người dùng đặt; tên tệp gốc (đã làm sạch, cắt độ dài) chỉ lưu để hiển thị. Đường dẫn nội bộ MUST NOT xuất hiện trong phản hồi cho người dùng.
- **FR-012**: Giấy tờ MUST NOT công khai: chỉ quản trị viên và chủ quán sở hữu giấy tờ đó mới tải được; người khác (kể cả chủ quán khác, người chưa đăng nhập) MUST nhận cùng phản hồi "không tìm thấy" hoặc bị từ chối xác thực, không phân biệt được tồn tại hay không.
- **FR-013**: Khi tải về, hệ thống MUST trả đúng loại nội dung đã xác định lúc lưu và tên tệp gốc đã làm sạch, và MUST NOT cho trình duyệt hiểu nhầm tệp thành trang web (không thực thi nội dung tệp).
- **FR-014**: Hệ thống MUST ghi nhận cho mỗi giấy tờ: loại, tên tệp gốc, loại nội dung, dung lượng, thời điểm tải lên, trạng thái (chờ xem, hợp lệ, không hợp lệ, đã được thay), người xem và thời điểm xem, ghi chú (lý do khi không hợp lệ).
- **FR-014a**: **Giấy hiện hành** của một loại giấy bắt buộc là giấy ở trạng thái hợp lệ nếu có; nếu không thì là giấy duy nhất còn lại ở trạng thái chờ xem hoặc không hợp lệ; nếu không có giấy nào như vậy thì loại đó đang thiếu giấy. Các yêu cầu FR-017, FR-019, FR-033 và việc hiển thị "giấy của quán" dùng định nghĩa này; giấy ở trạng thái "đã được thay" không bao giờ là giấy hiện hành và không hiển thị cho chủ quán hay Admin.
- **FR-014b**: Hệ thống MUST luôn giữ, với mỗi loại giấy của một nhà hàng, tối đa một giấy hợp lệ và tối đa một giấy thuộc trạng thái chờ xem hoặc không hợp lệ; mọi giấy khác MUST ở trạng thái "đã được thay". Điều này MUST đúng cả khi hai yêu cầu đến cùng lúc.

**Xem hồ sơ của chủ quán (UC07, UC22)**

- **FR-015**: Chủ nhà hàng MUST xem được hồ sơ của chính mình gồm thông tin quán, loại hình (kèm thứ tự), trạng thái duyệt, lý do từ chối (nếu bị từ chối), trạng thái nhận đơn, phí giao và danh sách giấy tờ kèm trạng thái và ghi chú; chủ quán chưa nộp hồ sơ MUST nhận phản hồi "không tìm thấy".
- **FR-016**: Chủ quán MUST chỉ truy cập được nhà hàng và giấy tờ của chính mình; hệ thống MUST kiểm quyền sở hữu ở từng thao tác bằng danh tính do Gateway gắn, và quán/giấy của người khác MUST cho cùng phản hồi như không tồn tại.

**Hồ sơ bị từ chối: sửa và nộp lại (ĐM-09)**

- **FR-017**: Khi hồ sơ bị từ chối, chủ quán MUST sửa được thông tin quán và loại hình (cùng quy tắc FR-007), và tải được giấy thay thế cho loại giấy bắt buộc mà giấy hiện hành (FR-014a) đang không hợp lệ hoặc đang chờ xem; chỉ giấy hiện hành đã hợp lệ MUST bị khóa (không thay được) cho tới khi hồ sơ được duyệt, sau đó muốn đổi thì dùng luồng giấy mới (FR-026). Khi giấy thay thế được tải lên, giấy không hợp lệ hoặc giấy chờ xem cũ MUST chuyển sang "đã được thay" ngay, và giấy mới MUST là giấy chờ xem duy nhất của loại đó.
- **FR-018**: Chủ quán MUST gửi lại được hồ sơ bị từ chối bằng một thao tác riêng; khi thành công hồ sơ MUST về chờ duyệt và lý do, người và thời điểm từ chối cũ MUST được xóa. Số lần nộp lại MUST NOT bị giới hạn.
- **FR-019**: Gửi lại MUST bị từ chối nếu giấy hiện hành (FR-014a) của một trong hai loại giấy bắt buộc đang không hợp lệ (chưa được thay); thông báo lỗi nêu rõ loại giấy cần tải lại. Giấy hiện hành đang chờ xem hoặc đã hợp lệ MUST NOT chặn việc gửi lại: giấy chờ xem của hồ sơ bị từ chối được giữ nguyên và Admin xử lý sau khi chủ quán gửi lại (FR-030).
- **FR-020**: Thao tác gửi lại MUST bị từ chối nếu hồ sơ không ở trạng thái bị từ chối.
- **FR-021**: Hệ thống MUST NOT gửi thông báo chủ động (email, đẩy) cho chủ quán ở tính năng này; chủ quán biết kết quả bằng cách mở hồ sơ của mình.

**Quán đã duyệt: sửa thông tin, phí giao, nhận đơn (UC22, UC23.1)**

- **FR-022**: Khi quán đã duyệt, chủ quán MUST sửa được tên, địa chỉ, số điện thoại, phí giao hàng và loại hình (phí giao là trường tùy chọn: bỏ trống thì giữ nguyên giá trị đang có; được gửi cả khi hồ sơ bị từ chối, FR-017); thay đổi MUST có hiệu lực ngay, MUST NOT đổi trạng thái duyệt, MUST NOT đòi Admin duyệt lại, và MUST NOT ghi sự kiện.
- **FR-023**: Phí giao hàng MUST là số nguyên đồng không âm; giá trị sai định dạng, âm hoặc lớn hơn 1 000 000 đồng MUST bị báo lỗi tại trường phí giao.
- **FR-024**: Chủ quán MUST bật được nhận đơn khi và chỉ khi quán đã duyệt; tạm ngưng MUST luôn hợp lệ; bật khi đã bật hoặc tạm ngưng khi đã tạm ngưng MUST thành công và giữ nguyên trạng thái.
- **FR-025**: Khi hồ sơ đang chờ duyệt, chủ quán MUST chỉ xem được: MUST NOT sửa thông tin quán, loại hình, và MUST NOT tải hay thay giấy tờ (kể cả giấy đã bị từ chối) cho tới khi Admin duyệt hoặc từ chối cả hồ sơ. Hệ quả: giấy bị Admin từ chối trong lúc hồ sơ còn chờ duyệt chỉ thay được sau khi Admin từ chối cả hồ sơ. Trạng thái hồ sơ MUST được kiểm tại thời điểm xử lý yêu cầu, không dựa vào trạng thái người gọi thấy lúc mở trang.

**Giấy tờ mới của quán đã duyệt (UC22.1)**

- **FR-026**: Chủ quán đã duyệt MUST nộp được giấy tờ mới cho một loại giấy cơ sở; giấy mới MUST ở trạng thái chờ xem, giấy hiện hành cũ MUST giữ nguyên hiệu lực, và quán MUST tiếp tục hoạt động (trạng thái duyệt, nhận đơn không đổi) trong lúc chờ.
- **FR-027**: Mỗi loại giấy MUST có tối đa một giấy chờ xem; nộp giấy mới cho quán đã duyệt MUST chuyển mọi giấy chờ xem hoặc không hợp lệ cũ của loại đó sang "đã được thay" (giấy không hợp lệ cũ là giấy bị Admin từ chối khi nó còn là giấy mới), còn giấy hợp lệ hiện hành giữ nguyên.

**Kiểm duyệt của quản trị viên (UC31, UC31.1, UC31.2)**

- **FR-028**: Quản trị viên MUST xem được danh sách hồ sơ chờ duyệt, hồ sơ gửi sớm nhất đứng trước, tính theo thời điểm gửi hồ sơ lần đầu (hồ sơ nộp lại sau khi bị từ chối giữ nguyên vị trí theo lần gửi đầu), có phân trang (mặc định 20 hồ sơ mỗi trang, tối đa 100); danh sách MUST chỉ gồm hồ sơ chờ duyệt.
- **FR-029**: Quản trị viên MUST xem được chi tiết một hồ sơ (thông tin quán, loại hình, danh sách giấy tờ kèm trạng thái) và tải từng tệp giấy tờ.
- **FR-030**: Quản trị viên MUST duyệt hoặc từ chối được từng giấy tờ đang chờ xem; từ chối MUST có lý do (không trống sau khi bỏ khoảng trắng, tối đa 500 ký tự); duyệt hoặc từ chối MUST ghi người xem và thời điểm xem. Chỉ xử lý được giấy của hồ sơ đang chờ duyệt hoặc đã duyệt; giấy của hồ sơ bị từ chối MUST NOT xử lý được cho tới khi chủ quán gửi lại.
- **FR-031**: Khi duyệt một giấy tờ mới thay cho giấy hợp lệ cùng loại, hệ thống MUST chuyển giấy cũ sang "đã được thay"; khi từ chối giấy mới, giấy cũ MUST giữ nguyên hợp lệ.
- **FR-032**: Quản trị viên MUST xem được danh sách các quán đã duyệt đang có giấy tờ mới chờ xem để xử lý giấy mới (UC22.1).
- **FR-033**: Hệ thống MUST chỉ cho duyệt hồ sơ chờ duyệt khi cả hai loại giấy bắt buộc đều có giấy hiện hành (FR-014a) ở trạng thái hợp lệ; nếu không MUST từ chối, nêu rõ loại giấy chưa đạt.
- **FR-034**: Quản trị viên MUST từ chối được hồ sơ chờ duyệt kèm lý do (không trống sau khi bỏ khoảng trắng, tối đa 500 ký tự), không phụ thuộc trạng thái các giấy tờ.
- **FR-035**: Khi duyệt hoặc từ chối hồ sơ, hệ thống MUST ghi người xử lý và thời điểm; duyệt MUST xóa lý do cũ nếu có.
- **FR-036**: Duyệt hoặc từ chối hồ sơ không ở trạng thái chờ duyệt, hoặc giấy tờ không ở trạng thái chờ xem, MUST bị từ chối với báo "đã được xử lý" và MUST NOT đổi dữ liệu hay ghi sự kiện. Hai Admin xử lý đồng thời cùng một đối tượng MUST cho đúng một kết quả thành công.

**Sự kiện (Transactional Outbox)**

- **FR-037**: Khi duyệt hồ sơ, hệ thống MUST ghi một sự kiện `RestaurantApproved` (mã nhà hàng, mã chủ quán, tên quán, thời điểm duyệt) vào bảng outbox ở trạng thái chờ phát, **cùng giao dịch** với việc đổi trạng thái; hoặc cả hai cùng tồn tại hoặc không cái nào.
- **FR-038**: Khi từ chối hồ sơ, hệ thống MUST ghi một sự kiện `RestaurantRejected` (mã nhà hàng, mã chủ quán, tên quán, lý do, thời điểm) tương tự FR-037. Mọi thao tác khác (nộp, sửa, gửi lại, xử lý giấy tờ, bật/tạm ngưng nhận đơn) MUST NOT ghi sự kiện.
- **FR-039**: Hệ thống MUST NOT phát sự kiện lên Kafka ở tính năng này; sự kiện giữ trạng thái chờ phát.

**Phân quyền, lỗi, đồng thời**

- **FR-040**: Hệ thống MUST lấy danh tính từ `X-User-Id` và `X-User-Roles` do Gateway gắn, MUST NOT tự giải mã token; mọi thao tác MUST tự kiểm vai trò: nộp hồ sơ, xem/sửa hồ sơ, gửi lại, nộp giấy mới, bật/tạm ngưng chỉ cho chủ nhà hàng; hàng chờ, xem chi tiết hồ sơ, duyệt, từ chối chỉ cho quản trị viên; danh sách loại hình cho mọi người.
- **FR-041**: Lỗi MUST theo định dạng chuẩn đã dùng ở identity-service: các trường `code`, `message`, `timestamp`, `traceId` và danh sách lỗi theo trường cho lỗi kiểm tra dữ liệu; thông báo viết bằng tiếng Việt.
- **FR-042**: Thay đổi đồng thời lên cùng một nhà hàng (giữa hai thao tác của chủ quán, hoặc giữa yêu cầu của chủ quán và quyết định duyệt hoặc từ chối của Admin) MUST được phát hiện bằng khóa lạc quan; người đến sau MUST bị từ chối và không ghi đè. Số phiên bản mà yêu cầu mang theo là bắt buộc ở thao tác sửa thông tin quán và gửi lại hồ sơ; thao tác bật hoặc tạm ngưng nhận đơn (phải lặp lại được, FR-024) và thao tác của Admin (kiểm theo trạng thái tại thời điểm xử lý, FR-036) không cần số phiên bản. Bật hoặc tạm ngưng nhận đơn làm tăng `version` khi trạng thái thật sự đổi (đặt đúng trạng thái đang có thì `version` không đổi).

**Gateway và dữ liệu**

- **FR-043**: Gateway MUST bổ sung cấu hình tối thiểu cho các đường mới: đường danh sách loại hình MUST công khai (chính xác, không ký tự đại diện); các đường còn lại MUST cần đăng nhập; MUST có quy tắc vai trò (chủ nhà hàng, quản trị viên) cho các nhóm đường tương ứng; đường tải tệp MUST có giới hạn kích thước thân yêu cầu đủ cho hai tệp 10 MiB mỗi lần nộp hồ sơ (21 MiB = 22 020 096 byte, gồm cả phần biểu mẫu), trong khi các đường khác giữ giới hạn hiện tại.
- **FR-044**: Dữ liệu MUST nằm trong cơ sở dữ liệu riêng của restaurant-service theo cấu trúc đã có ở `V1`, `V2` (không sửa `V1`, `V2`); nếu cần thay đổi cấu trúc MUST là migration mới; MUST NOT đọc hay ghi cơ sở dữ liệu của service khác và MUST NOT gọi identity-service để lấy thông tin chủ quán.
- **FR-045**: restaurant-service MUST đăng ký với Eureka và đi qua Gateway với tiền tố `/api/restaurant-service`; cổng nội bộ MUST NOT mở ra ngoài mạng Docker.

### Key Entities

- **Nhà hàng**: Thuộc đúng một chủ (tham chiếu logic tới tài khoản, không khóa ngoại); tên, số điện thoại, địa chỉ (số nhà đường, phường/xã, tỉnh/thành), phí giao hàng (đồng); trạng thái duyệt (chờ duyệt, đã duyệt, bị từ chối) kèm lý do, người và thời điểm xử lý; trạng thái nhận đơn (đang nhận, tạm ngưng; chỉ quán đã duyệt mới đang nhận); thời điểm gửi hồ sơ; số phiên bản cho khóa lạc quan. Giờ mở cửa, ảnh, điểm đánh giá có trong dữ liệu nhưng ngoài phạm vi tính năng này.
- **Loại hình quán**: Danh sách cố định 12 loại (mã, tên, mã chữ, biểu tượng, thứ tự hiển thị, đang hoạt động hay không). Chỉ đọc ở tính năng này.
- **Loại hình của nhà hàng**: Liên kết nhà hàng với 1–2 loại hình, có vị trí 1 (chính) hoặc 2 (phụ).
- **Giấy tờ cơ sở**: Thuộc một nhà hàng; loại (giấy phép kinh doanh, giấy chứng nhận ATTP), tệp (tên gốc, loại nội dung, dung lượng, vị trí lưu), trạng thái (chờ xem, hợp lệ, không hợp lệ, đã được thay), ghi chú, người xem, thời điểm xem, thời điểm tải lên. Một nhà hàng có thể có nhiều dòng cùng loại theo thời gian nhưng mỗi loại chỉ có một giấy hiện hành.
- **Sự kiện chờ phát (outbox)**: `RestaurantApproved`, `RestaurantRejected` cho chủ đề `restaurant-events`; ghi cùng giao dịch với thay đổi trạng thái; ở tính năng này chỉ được ghi, chưa phát.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Chủ nhà hàng mới nộp được trọn bộ hồ sơ (thông tin, loại hình, hai tệp) và thấy trạng thái chờ duyệt trong một lần gửi, dưới 5 giây ở điều kiện bình thường trên máy phát triển với hai tệp mỗi tệp 5 MiB (5 242 880 byte).
- **SC-002**: Quản trị viên đi từ hàng chờ tới quyết định cuối trong đúng 7 lời gọi: mở hàng chờ, mở chi tiết hồ sơ, tải 2 giấy tờ, duyệt 2 giấy tờ, duyệt hồ sơ.
- **SC-003**: 100% hồ sơ nộp lỗi giữa chừng (lỗi lưu tệp, lỗi ghi dữ liệu, tệp sai) không để lại nhà hàng, giấy tờ, sự kiện hay tệp mồ côi (kiểm bằng kịch bản lỗi).
- **SC-004**: 100% thao tác duyệt hoặc từ chối hồ sơ thành công có đúng một sự kiện tương ứng chờ phát, và 100% thao tác thất bại hoặc bị chặn không có sự kiện nào (kiểm bằng kịch bản lỗi và đồng thời).
- **SC-005**: Khi hai Admin cùng xử lý một hồ sơ hoặc một giấy tờ, 100% lượt thử cho đúng một kết quả thành công và một thông báo "đã được xử lý", không có sự kiện trùng.
- **SC-006**: 100% yêu cầu tải giấy tờ của người không phải Admin và không phải chủ quán sở hữu bị chặn, và người thử không phân biệt được "không có" với "của người khác" (cùng nội dung phản hồi).
- **SC-007**: 100% tệp không phải PDF/JPEG/PNG theo nội dung thật (kể cả tệp đổi đuôi hoặc khai báo giả) và 100% tệp lớn hơn 10 MiB bị từ chối; không tệp nào ngoài ba loại được lưu vào kho.
- **SC-008**: Chủ quán từ chối rồi nộp lại được ít nhất 3 vòng liên tiếp mà hồ sơ luôn đưa về đúng trạng thái chờ duyệt, lý do cũ biến mất và hồ sơ xuất hiện lại trong hàng chờ.
- **SC-009**: Quán đã duyệt nộp giấy tờ mới rồi chờ xem vẫn ở trạng thái đã duyệt và nhận đơn bình thường trong 100% kiểm thử, kể cả khi giấy mới bị từ chối.
- **SC-010**: Danh sách loại hình trả đủ 12 loại cho người chưa đăng nhập trong dưới 1 giây.
- **SC-011**: Kịch bản kiểm thử tự động qua cơ sở dữ liệu thật và kịch bản đầu-cuối qua Gateway thật bao phủ mọi đường thành công và mọi lỗi chính nêu trong các Acceptance Scenarios, tất cả đều đạt.

## Assumptions

- **Chủ quán đã có tài khoản và đăng nhập (đã chốt)**: tài khoản vai trò chủ nhà hàng do tính năng 002 tạo; restaurant-service không gọi identity-service, chỉ dùng mã người dùng từ danh tính Gateway gắn.
- **Phụ thuộc đã có**: Gateway của tính năng 001 và 002 (xác thực token, giới hạn tần suất, header `X-User-Id`, `X-User-Roles`, route `restaurant-service` với tiền tố `/api/restaurant-service`, cấu hình quy tắc vai trò hiện để trống); cấu trúc dữ liệu `V1`, `V2` của `restaurant_db` (12 loại hình nạp sẵn, ràng buộc chỉ quán đã duyệt mới được nhận đơn, bảng outbox); hạ tầng Docker, Eureka.
- **Phạm vi trường nhà hàng**: chỉ tên, số điện thoại, địa chỉ ba phần, phí giao, loại hình. Ảnh đại diện và ảnh bìa ngoài phạm vi (đã chốt: UC22 gốc có ảnh nhưng 004 không làm, xem Clarifications). Mô tả quán và giờ mở/đóng cửa có trong cấu trúc dữ liệu nhưng ngoài phạm vi (đã chốt, xem Clarifications).
- **Số điện thoại quán**: dùng cùng quy tắc chuẩn hóa với tài khoản (10 chữ số bắt đầu bằng 0, chấp nhận khoảng trắng và dấu chấm); không cần duy nhất (một số điện thoại có thể dùng cho nhiều nơi).
- **Phí giao hàng (đã chốt)**: số nguyên đồng, tối đa 1 000 000 đồng; tùy chọn khi nộp hồ sơ (bỏ trống thì 0) và khi sửa (bỏ trống thì giữ nguyên); chủ quán thường đặt sau khi được duyệt nhưng hệ thống không bắt buộc thứ tự đó.
- **Loại giấy tờ**: chỉ hai loại bắt buộc (giấy phép kinh doanh, giấy chứng nhận ATTP); loại "khác" có trong dữ liệu nhưng ngoài phạm vi. Ngày hết hạn ghi trên giấy không nhập và không kiểm tra ở tính năng này.
- **Nội dung giấy tờ**: chỉ lưu, hiển thị cho Admin xem và tải; hệ thống không đọc hay xác minh nội dung giấy.
- **Đơn vị dung lượng (đã chốt)**: MiB = 1 048 576 byte, khớp `DataSize` của Spring và `ck_restaurant_documents_size`. Mọi "MiB" trong tài liệu này theo đơn vị đó.
- **Kho tệp**: thư mục cấu hình được, trong container là Docker volume; chưa có cơ chế dọn tệp của giấy đã được thay (giữ lại làm lịch sử).
- **Phân trang hàng chờ (đã chốt)**: mặc định 20 hồ sơ mỗi trang, tối đa 100; trang bắt đầu từ 0.
- **Sắp xếp hàng chờ (đã chốt)**: theo thời điểm gửi hồ sơ lần đầu (thời điểm tạo nhà hàng); hồ sơ nộp lại giữ nguyên vị trí theo lần gửi đầu nên có thể xếp trước hồ sơ mới hơn. Không cần cột mới.
- **Chuỗi lỗi**: tiếng Việt cho người dùng cuối; mã lỗi tiếng Anh dạng chữ hoa.
- **Sự kiện (đã chốt)**: chỉ ghi vào bảng outbox, chủ đề `restaurant-events`; tiến trình phát lên Kafka và notification-service làm ở tính năng sau; `RestaurantRejected` chưa nằm trong danh sách sự kiện ở comment của cấu trúc dữ liệu nhưng bảng outbox không giới hạn loại sự kiện.
- **Kiểm thử (đã chốt)**: kiểm thử tự động dùng PostgreSQL thật qua Testcontainers; kịch bản kiểm đầu-cuối qua Gateway thật như tính năng 002 (có script và quickstart).
- **Ngoài phạm vi (đã chốt)**: ảnh quán (logo, ảnh bìa), mô tả quán, giờ mở/đóng cửa (đã chốt ở clarify); thực đơn, danh mục món, món ăn và kiểm duyệt món (UC24, UC23.2, UC32); khách xem, tìm kiếm, lọc quán và thực đơn (UC01–UC03) và bộ nhớ đệm; đánh giá (UC04, UC20, UC29, UC36); quản lý loại hình qua giao diện (UC33); đăng ký món Flash Sale (UC27); tiến trình phát outbox; thông báo; giao diện frontend; khóa tài khoản chủ nhà hàng (UC30); trạng thái nháp; mọi thay đổi ở identity-service.

### Điểm đã chốt ở clarify

Toàn bộ điểm tạm và giả định của bước specify đã được sinh viên chốt ngày 2026-11-22 qua hai lượt làm rõ (xem mục Clarifications), gồm: ảnh quán, mô tả và giờ mở cửa, địa chỉ chữ tự do, trần phí giao, phân trang hàng chờ và khoảng trống giấy chờ xem. Năm điểm tạm ban đầu là: quy tắc duyệt hồ sơ (FR-033, FR-034), xử lý giấy tờ mới của quán đã duyệt (FR-027, FR-031, FR-032), tải lại giấy khi hồ sơ bị từ chối (FR-017, FR-019), khóa sửa khi chờ duyệt (FR-025), thứ tự hàng chờ (FR-028).
