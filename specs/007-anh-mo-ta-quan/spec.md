# Feature Specification: Ảnh quán và mô tả quán

**Feature Branch**: `007-anh-mo-ta-quan`

**Created**: 2026-12-06

**Status**: Draft (đã làm rõ C1–C4, 2026-12-06; sẵn sàng `/speckit-plan`)

**Input**: User description: "Ảnh quán và mô tả quán (tính năng nhỏ sau 006-khach-xem-quan và trước giao diện khách) – phần mở rộng của restaurant-service, tiếp theo 004-nha-hang, 005-thuc-don và 006-khach-xem-quan, đều đã xong. Chủ quán đã có quán đặt được logo (ảnh vuông), ảnh bìa (ảnh ngang) và mô tả giới thiệu quán; thay hoặc xóa từng thứ được. Khách (kể cả chưa đăng nhập) thấy logo của quán đã duyệt trong danh sách quán, và logo, ảnh bìa, mô tả trong chi tiết quán; quán chưa có ảnh vẫn hiển thị bình thường và phản hồi cho biết quán có logo, có ảnh bìa hay không."

Phạm vi: phần ảnh quán, mô tả quán của QĐ9 (`docs/quyet-dinh-con-treo.md` mục 5) và FR-006a của 006. Không làm giờ mở cửa, không làm giấy tờ, số điện thoại quán vẫn không công khai, không làm giao diện.

## Clarifications

### Session 2026-12-06 (mô tả đầu vào, đã chốt, không hỏi lại)

- Q: Ảnh quán thuộc loại nào, lưu và phục vụ thế nào? → A: Hai ảnh: logo (ảnh vuông) và ảnh bìa (ảnh ngang). JPEG hoặc PNG, tối đa 5 MiB, kiểm theo nội dung thật, lưu trong kho ảnh riêng như ảnh món của 005, không lưu tên tệp gốc. Ảnh công khai chỉ của quán đã duyệt; đường ảnh công khai không bị giới hạn tần suất ở Gateway, như ảnh món.
- Q: Mô tả quán? → A: Văn bản thuần, tối đa 500 ký tự.
- Q: Có cần Admin duyệt lại khi đổi ảnh hoặc mô tả không? → A: Không. Quán đã duyệt sửa xong vẫn là đã duyệt, như sửa thông tin quán ở 004.
- Q: Chủ quán đặt ảnh và mô tả khi hồ sơ ở trạng thái nào? → A: Như 004: khóa khi hồ sơ chờ duyệt; sửa được khi bị từ chối hoặc đã duyệt. Mọi thao tác ghi khóa dòng quán và kiểm số phiên bản như 004.
- Q: Phản hồi công khai của 006 đổi thế nào? → A: Chỉ thêm trường (FR-006a của 006): danh sách thêm cờ có logo; chi tiết quán thêm cờ có logo, cờ có ảnh bìa và mô tả; thực đơn không đổi. Thêm trường vào chi tiết quán thì tăng số phiên bản `v` của phong bì đệm, bản cũ bị thay.
- Q: Đệm và sự kiện? → A: Mỗi thao tác ghi mới làm mất hiệu lực đệm chi tiết quán sau khi giao dịch xác nhận (như bảng W01–W17 của 006), có test cho từng điểm và kiểm đột biến. Không ghi sự kiện outbox.
- Q: Gateway? → A: Thêm đường ảnh quán công khai (chỉ `GET`) ở cả `application.yml` và `application-test.yml`, kèm test định tuyến; cập nhật cảnh báo ở `gateway-http.md`.
- Q: Giao diện và kiểm thử? → A: Không làm giao diện (thuộc tính năng giao diện chủ quán sau này). Kiểm bằng API, smoke và dữ liệu mẫu có ảnh giữ chỗ cho 11 quán mẫu công khai.
- Q: Lưu ở đâu trong cơ sở dữ liệu? → A: Dùng các cột sẵn có của `restaurants` (`logo_url`, `cover_image_url`, `description`) nếu đủ; chỉ thêm migration `V4` khi plan chứng minh cần.

### Session 2026-12-06 (`/speckit-clarify`)

- Q: Máy chủ có kiểm kích thước điểm ảnh (rộng, cao, tỉ lệ) của logo và ảnh bìa không (C1)? → A: Không (phương án A). Chỉ kiểm loại thật và dung lượng ≤ 5 MiB, như ảnh món; không giải mã ảnh, không đọc kích thước, không kiểm tỉ lệ. "Vuông" và "ngang" là hướng dẫn hiển thị cho giao diện (009), không ép ở máy chủ. Hệ quả đã chấp nhận: ảnh rất nhỏ hoặc rất lớn về điểm ảnh, hoặc sai tỉ lệ, vẫn được nhận; giao diện tự cắt hoặc co ảnh.
- Q: Khi chủ quán xóa một ảnh mà quán chưa có ảnh đó, hệ thống báo thành công không đổi gì hay báo lỗi (C2)? → A: Thành công không đổi gì (phương án A). Trả `200` kèm hồ sơ quán; không đổi gì, không tăng phiên bản, không xóa đệm, không dọn tệp (như `UNCHANGED` của 004); không thêm mã lỗi mới. Xóa xong thì quán về đúng trạng thái chưa từng có ảnh đó (cờ "không có", đường ảnh công khai trả "không tìm thấy"). Thứ tự kiểm số phiên bản so với ca "không đổi gì" chốt ở plan theo 004.
- Q: Lỗi ảnh sai loại, rỗng, quá lớn dùng mã và thông điệp nào, tên trường lỗi là gì (C3)? → A: Bám 005 nguyên văn, tên trường luôn là `image` (phương án B). Sai loại → `400 VALIDATION_ERROR` kèm lỗi tại `image` "Ảnh phải là JPEG hoặc PNG"; rỗng → `400 VALIDATION_ERROR` "Ảnh không được rỗng"; quá 5 MiB → `413 PAYLOAD_TOO_LARGE` "Ảnh vượt quá 5 MiB"; không thêm mã lỗi mới. Logo và ảnh bìa là hai đường riêng, mỗi đường một phần tệp tên `image`, nên tên trường không cần phân biệt; đường nào lỗi thì giao diện biết ảnh nào lỗi. Gửi sai tên phần tệp, thiếu phần tệp hoặc nhiều phần tệp: lỗi tại `image` (như ảnh món).
- Q: Mô tả quán có cho xuống dòng không, và ký tự điều khiển (NUL, tab, `\r` đứng riêng) bị từ chối hay bỏ lặng lẽ (C4)? → A: Phương án A, đúng mặc định tạm. Cho xuống dòng `\n` (đổi `\r\n` thành `\n`, bỏ khoảng trắng hai đầu; trống nghĩa là xóa mô tả); NUL và mọi ký tự điều khiển Unicode khác (kể cả tab và `\r` đứng riêng) bị từ chối `400 VALIDATION_ERROR` tại trường mô tả, không bị bỏ lặng lẽ và không thành `500`; độ dài 500 ký tự đếm theo code point, tính cả `\n`; không diễn giải HTML. Hệ quả đã chấp nhận: văn bản dán có tab bị từ chối, chủ quán phải bỏ tab.

### Tóm tắt bốn điểm làm rõ (C1–C4, đã chốt hết)

- **C1. Kích thước điểm ảnh**: **đã chốt**, xem phiên `/speckit-clarify` ở trên (không kiểm).
- **C2. Xóa ảnh**: **đã chốt**, xem phiên `/speckit-clarify` ở trên (xóa ảnh chưa có: `200`, không đổi gì).
- **C3. Mã và thông điệp lỗi ảnh**: **đã chốt**, xem phiên `/speckit-clarify` ở trên (bám 005, trường `image`).
- **C4. Mô tả: xuống dòng, ký tự điều khiển, cách đếm độ dài**: **đã chốt** theo phương án A, xem phiên `/speckit-clarify` ở trên (nội dung đầy đủ ở FR-003).

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Chủ quán đặt, thay, xóa logo và ảnh bìa (Priority: P1)

Là chủ nhà hàng đã có quán, tôi tải lên logo và ảnh bìa cho quán của mình, thay bằng ảnh khác khi muốn, hoặc xóa từng ảnh. Logo và ảnh bìa là hai việc độc lập: đổi cái này không đụng cái kia.

**Why this priority**: Không có thao tác này thì không có ảnh quán nào để khách thấy; là điều kiện của mọi story còn lại.

**Independent Test**: Với chủ quán có quán đã duyệt, tải logo hợp lệ: hồ sơ của tôi báo có logo; tải ảnh bìa: báo có ảnh bìa; thay logo: ảnh mới thay ảnh cũ; xóa logo: báo không còn logo, ảnh bìa vẫn còn.

**Acceptance Scenarios**:

1. **Given** chủ quán có quán đã duyệt hoặc bị từ chối, **When** tải lên logo là JPEG hoặc PNG hợp lệ không quá 5 MiB, **Then** hệ thống lưu ảnh, quán có logo, trạng thái duyệt của quán không đổi, và báo thành công kèm số phiên bản mới.
2. **Given** quán đã có logo, **When** chủ quán tải logo khác lên, **Then** logo mới thay logo cũ (quán không bao giờ có hai logo) và tệp ảnh cũ bị dọn sau khi giao dịch xác nhận.
3. **Given** quán có logo và ảnh bìa, **When** chủ quán xóa logo, **Then** quán không còn logo và ảnh bìa không đổi; quán về trạng thái giống quán chưa từng có logo.
4. **Given** quán có logo, **When** chủ quán xóa ảnh bìa chưa có, **Then** thành công `200` kèm hồ sơ quán, không đổi gì, không tăng phiên bản, không xóa đệm (C2 đã chốt).
5. **Given** tệp sai loại (không phải JPEG hoặc PNG theo nội dung thật, kể cả đổi đuôi hoặc khai báo `Content-Type` sai), rỗng, hoặc lớn hơn 5 MiB, **When** gửi, **Then** bị từ chối theo C3 đã chốt (`400 VALIDATION_ERROR` hoặc `413 PAYLOAD_TOO_LARGE`, lỗi tại `image`), quán và ảnh cũ không đổi, không để lại tệp nửa chừng.
6. **Given** hồ sơ quán đang chờ duyệt, **When** chủ quán đặt hoặc xóa logo hay ảnh bìa, **Then** bị từ chối `RESTAURANT_LOCKED` và không đổi gì.
7. **Given** chủ quán chưa nộp hồ sơ nhà hàng, **When** đặt hoặc xóa ảnh, **Then** nhận "không tìm thấy quán" (`RESTAURANT_NOT_FOUND`), không phải lỗi hệ thống.
8. **Given** chủ quán thao tác trên hai tab, **When** hai yêu cầu mang cùng số phiên bản cũ đến gần như cùng lúc, **Then** đúng một yêu cầu thành công, yêu cầu còn lại nhận `STALE_VERSION`; khóa dòng quán bảo đảm không có hai ảnh cùng tồn tại.
9. **Given** lỗi xảy ra giữa chừng (ghi tệp hoặc ghi cơ sở dữ liệu thất bại), **When** đang đặt ảnh, **Then** ảnh cũ vẫn dùng được, không có tệp mồ côi của lần ghi đó.
10. **Given** người gọi không có vai trò chủ nhà hàng hoặc chưa đăng nhập, **When** gọi thao tác ảnh quán, **Then** bị từ chối (chưa đăng nhập: không xác thực; sai vai trò: không đủ quyền). Chủ quán chỉ động vào ảnh của quán mình (quán được xác định bằng danh tính, không bằng mã quán gửi lên).
11. **Given** chủ quán, **When** xem lại ảnh của chính quán mình, **Then** xem được ở mọi trạng thái hồ sơ, kể cả khi đường công khai trả "không tìm thấy" (xem Assumptions).

---

### User Story 2 - Chủ quán đặt, sửa, xóa mô tả quán (Priority: P1)

Là chủ nhà hàng đã có quán, tôi viết, sửa hoặc xóa đoạn giới thiệu quán (tối đa 500 ký tự, văn bản thuần).

**Why this priority**: Cùng cấp với ảnh: khách cần biết quán là quán gì. Làm độc lập được và nhỏ.

**Independent Test**: Đặt mô tả 500 ký tự: hồ sơ của tôi trả đúng mô tả; sửa thành đoạn khác: thấy đoạn mới; gửi 501 ký tự: lỗi theo trường; xóa mô tả: quán về chưa có mô tả.

**Acceptance Scenarios**:

1. **Given** chủ quán có quán đã duyệt hoặc bị từ chối, **When** đặt mô tả hợp lệ (1–500 ký tự sau chuẩn hóa), **Then** mô tả được lưu, quán vẫn giữ trạng thái duyệt cũ, số phiên bản tăng.
2. **Given** quán đã có mô tả, **When** sửa mô tả hoặc xóa mô tả, **Then** mô tả mới thay mô tả cũ; xóa thì quán về chưa có mô tả (không phải chuỗi rỗng ở phản hồi).
3. **Given** mô tả dài hơn 500 ký tự (sau chuẩn hóa), **When** gửi, **Then** báo lỗi tại trường mô tả và không đổi gì.
4. **Given** mô tả có xuống dòng, ký tự có dấu, ký hiệu như `<` hoặc `&`, **When** lưu, **Then** xử lý theo C4 và các ký hiệu được lưu, trả nguyên văn (không bị diễn giải).
   - **Given** mô tả chứa NUL, tab, `\r` đứng riêng hoặc ký tự điều khiển khác, **When** gửi, **Then** `400 VALIDATION_ERROR` kèm lỗi tại trường mô tả, không có `500`, quán không đổi.
   - **Given** mô tả đúng 500 ký tự gồm ký tự ngoài mặt phẳng cơ bản (ví dụ emoji, mỗi ký tự là hai đơn vị UTF-16), **When** gửi, **Then** được nhận; 501 ký tự bị `400` tại trường mô tả.
5. **Given** gửi đúng mô tả đang có, **When** gửi, **Then** thành công, không đổi gì, không tăng phiên bản, không xóa đệm.
6. **Given** hồ sơ quán đang chờ duyệt, **When** đặt hoặc xóa mô tả, **Then** bị từ chối `RESTAURANT_LOCKED`.
7. **Given** số phiên bản cũ, **When** gửi, **Then** `STALE_VERSION`; mọi thao tác khóa dòng quán như ở 004.
8. **Given** chưa đăng nhập hoặc sai vai trò hoặc chưa có quán, **When** gọi, **Then** như Story 1 kịch bản 7 và 10.

---

### User Story 3 - Khách thấy ảnh và mô tả quán (Priority: P1)

Là khách (kể cả chưa đăng nhập), trong danh sách quán tôi thấy logo của mỗi quán đã duyệt có logo; vào chi tiết quán tôi thấy logo, ảnh bìa và đoạn giới thiệu. Quán chưa có ảnh vẫn hiện như thường, và phản hồi cho biết rõ quán có logo, có ảnh bìa hay không để giao diện biết có nên xin ảnh.

**Why this priority**: Đây là giá trị khách nhìn thấy và là lý do của cả tính năng; giao diện khách (008) sẽ dựa vào.

**Independent Test**: Không đăng nhập: danh sách quán trả cờ có logo đúng cho từng quán, chi tiết quán trả cờ logo, cờ ảnh bìa và mô tả đúng; xin ảnh logo và ảnh bìa của quán đã duyệt có ảnh thì nhận đúng ảnh; quán không có ảnh trả "không tìm thấy" ở đường ảnh nhưng danh sách và chi tiết vẫn bình thường.

**Acceptance Scenarios**:

1. **Given** quán đã duyệt có logo, ảnh bìa và mô tả, **When** khách mở chi tiết quán, **Then** thấy cờ có logo và cờ có ảnh bìa đều đúng, và mô tả; xin ảnh logo và ảnh bìa qua đường công khai (không cần đăng nhập) nhận đúng ảnh với đúng loại nội dung.
2. **Given** quán đã duyệt chưa có logo, chưa có ảnh bìa, chưa có mô tả, **When** khách xem danh sách và chi tiết, **Then** quán hiện bình thường với cờ báo "không có" và mô tả không có (không phải lỗi, không phải chuỗi rỗng); xin ảnh qua đường công khai nhận "không tìm thấy".
3. **Given** danh sách quán có quán có logo và quán không có, **When** khách xem danh sách (kể cả kết quả tìm quán và lọc), **Then** mỗi quán mang cờ có logo đúng; thứ tự, phân trang, tổng số và các trường cũ không đổi so với 006. Danh sách không chứa cờ ảnh bìa hay mô tả.
4. **Given** quán chờ duyệt, bị từ chối hoặc không tồn tại, **When** khách xin ảnh logo hay ảnh bìa qua đường công khai, **Then** nhận cùng một phản hồi "không tìm thấy" (không phân biệt được các trường hợp), kể cả khi chủ quán đã đặt ảnh lúc quán bị từ chối.
5. **Given** thực đơn của quán, **When** khách xem thực đơn, **Then** phản hồi thực đơn không đổi gì.
6. **Given** phản hồi công khai, **When** kiểm toàn bộ, **Then** không có số điện thoại quán, đường dẫn tệp nội bộ, tên tệp gốc, mã chủ quán hay giờ mở cửa; phản hồi chỉ có thêm trường so với 006 (mọi trường cũ giữ nguyên tên, kiểu, ý nghĩa).
7. **Given** khách xin ảnh nhiều lần liên tiếp, **When** vượt mức giới hạn tần suất chung của đường công khai, **Then** đường ảnh quán không bị chặn bởi giới hạn đó (như ảnh món), nhưng vẫn chỉ nhận `GET`.
8. **Given** ảnh vừa được thay hoặc xóa, **When** khách xin lại ảnh, **Then** nhận ảnh mới hoặc "không tìm thấy" (trình duyệt có thể còn giữ bản cũ trong thời gian bộ nhớ đệm ngắn của ảnh, như ảnh món).

---

### User Story 4 - Khách thấy dữ liệu mới ngay sau khi chủ quán đổi (Priority: P2)

Là khách, khi chủ quán đổi logo, ảnh bìa hoặc mô tả, lần xem chi tiết kế tiếp phản ánh đúng thay đổi, không bị bản đệm cũ che lấp, kể cả bản đệm đã nạp trước khi tính năng này triển khai.

**Why this priority**: Đệm sai làm khách thấy ảnh đã xóa hoặc mô tả cũ; nhưng đây là bảo đảm đúng đắn bổ sung cho Story 1–3, nên sau chúng.

**Independent Test**: Nạp đệm chi tiết quán (đọc một lần), đặt logo, đọc lại: thấy cờ có logo ngay; lặp cho từng thao tác ghi mới (đặt/thay/xóa logo, đặt/thay/xóa ảnh bìa, đặt/sửa/xóa mô tả); với bản đệm cũ (không có trường mới) đọc lại phải ra bản mới đủ trường.

**Acceptance Scenarios**:

1. **Given** chi tiết quán đang nằm trong bản đệm, **When** chủ quán thực hiện một thao tác ghi mới làm đổi dữ liệu công khai và giao dịch xác nhận, **Then** bản đệm chi tiết quán bị mất hiệu lực sau lúc xác nhận và lần đọc kế tiếp thấy dữ liệu mới.
2. **Given** thao tác ghi bị từ chối, bị rollback, hoặc không đổi gì (gửi trùng, xóa cái chưa có), **When** kết thúc, **Then** bản đệm không bị xóa.
3. **Given** bản đệm chi tiết quán do phiên bản trước tính năng này nạp, **When** khách xem chi tiết sau khi triển khai, **Then** không bao giờ nhận phản hồi thiếu trường mới: bản cũ bị thay bằng bản đọc lại từ cơ sở dữ liệu.
4. **Given** Redis không chạy, **When** chủ quán ghi hoặc khách đọc, **Then** hành vi như 006: ghi vẫn thành công ở mức service, đọc lấy từ cơ sở dữ liệu.
5. **Given** thao tác ghi và lượt đọc cùng quán chạy đồng thời, **When** cả hai xảy ra, **Then** lượt đọc không nạp bản cũ vào đệm (cơ chế số thế hệ của 006 áp dụng cho các thao tác mới).

---

### Edge Cases

- Gửi hai phần tệp, hoặc không có phần tệp, hoặc phần tệp tên khác tên quy định: lỗi theo trường như ảnh món, không đổi gì.
- Tệp có đuôi `.png` nhưng nội dung là JPEG hợp lệ: chấp nhận theo nội dung thật, lưu theo loại thật; tệp có đuôi `.jpg` nhưng nội dung là mã thực thi: từ chối. Tên tệp gốc bị bỏ qua hoàn toàn và không bao giờ lưu hay trả về.
- Ảnh dung lượng đúng 5 MiB (5 242 880 byte) hợp lệ; lớn hơn 1 byte bị từ chối.
- Ảnh chỉ kiểm dấu hiệu đầu tệp (hạn chế đã chấp nhận ở 005): tệp đúng đầu nhưng thân hỏng vẫn qua.
- Quán bị từ chối rồi chủ quán đặt ảnh: lưu được, không công khai cho tới khi quán được duyệt; gửi lại hồ sơ và được duyệt thì ảnh hiện.
- Quán đã duyệt rồi bị đưa về trạng thái khác (nếu có): ảnh ngừng công khai theo đúng trạng thái duyệt hiện tại, không cần thao tác nào thêm.
- Quán tạm ngưng nhận đơn: vẫn đặt được ảnh và mô tả; cờ nhận đơn không ảnh hưởng.
- Đặt logo của quán A bằng cách đoán mã quán B: không thể, vì quán được xác định bằng danh tính chủ quán; không có tham số mã quán ở đường của chủ quán.
- Hai thao tác khác loại cùng quán (đặt logo và sửa mô tả) cùng số phiên bản: đúng một thành công, còn lại `STALE_VERSION` (chung một số phiên bản của quán).
- Tệp ảnh trên đĩa bị mất trong khi cờ báo "có": đường ảnh trả lỗi rõ ràng như `IMAGE_FILE_MISSING` của ảnh món, không làm hỏng danh sách và chi tiết quán.
- Dọn tệp cũ thất bại sau khi giao dịch xác nhận: ghi log lỗi, không làm hỏng thao tác (như 005).
- Dữ liệu cũ: quán hiện có (kể cả 12 quán mẫu và quán thử) có `logo_url`, `cover_image_url`, `description` trống nên đều ở trạng thái chưa có ảnh, không cần di chuyển dữ liệu.

## Requirements *(mandatory)*

### Functional Requirements

**Thao tác của chủ quán**

- **FR-001**: Chủ quán MUST đặt được logo và ảnh bìa cho quán của mình, hai ảnh độc lập; mỗi quán MUST có tối đa một logo và một ảnh bìa; đặt ảnh khi đã có MUST thay ảnh cũ.
- **FR-002**: Chủ quán MUST xóa được logo và xóa được ảnh bìa riêng rẽ; sau khi xóa, quán MUST ở đúng trạng thái như chưa từng có ảnh đó (C2).
- **FR-003**: Chủ quán MUST đặt, sửa và xóa được mô tả quán; mô tả là văn bản thuần, cho xuống dòng `\n`; chuẩn hóa: đổi `\r\n` thành `\n`, bỏ khoảng trắng hai đầu; NUL hoặc ký tự điều khiển Unicode khác (kể cả tab và `\r` đứng riêng) MUST bị từ chối `400 VALIDATION_ERROR` tại trường mô tả (kiểm sau bước đổi `\r\n` thành `\n`, trước khi ghi; không bao giờ `500`); tối đa 500 ký tự đếm theo code point, tính cả `\n`, sau chuẩn hóa (C4 đã chốt); mô tả trống sau chuẩn hóa MUST được coi là xóa mô tả; trong dữ liệu và phản hồi, quán chưa có mô tả MUST là "không có", không phải chuỗi rỗng.
- **FR-004**: Ảnh MUST chỉ chấp nhận JPEG hoặc PNG xác định bằng nội dung thật (dấu hiệu đầu tệp), MUST NOT chỉ tin `Content-Type` khai báo; khai báo mâu thuẫn nội dung thật MUST bị từ chối (khai báo rỗng hoặc `application/octet-stream` coi như không khai báo); đuôi và tên tệp gốc MUST bị bỏ qua hoàn toàn. Dung lượng tối đa 5 MiB (5 242 880 byte); ảnh rỗng hoặc vượt giới hạn MUST bị từ chối kèm lỗi tại trường `image` theo C3 đã chốt (sai loại hoặc rỗng: `400 VALIDATION_ERROR`; quá 5 MiB: `413 PAYLOAD_TOO_LARGE`, thông điệp như 005); logo và ảnh bìa là hai đường riêng, mỗi đường một phần tệp tên `image`. MUST NOT kiểm kích thước điểm ảnh hay tỉ lệ (C1 đã chốt): ảnh đúng loại và dung lượng là đủ.
- **FR-005**: Tệp ảnh MUST được lưu trong kho ảnh riêng như ảnh món của 005 (cùng cơ chế và cùng cách cấu hình thư mục, quản lý bằng volume riêng của service), với tên do hệ thống sinh, không chứa tên người dùng; đường dẫn nội bộ MUST NOT xuất hiện trong phản hồi. Thứ tự MUST là ghi tệp rồi mới ghi cơ sở dữ liệu; lỗi hoặc rollback MUST dọn tệp của lần ghi đó; thay hoặc xóa ảnh MUST dọn tệp cũ sau khi giao dịch xác nhận, và dọn lỗi chỉ ghi log, không làm hỏng thao tác.
- **FR-006**: Mọi thao tác ghi mới (đặt, thay, xóa logo; đặt, thay, xóa ảnh bìa; đặt, sửa, xóa mô tả) MUST theo trạng thái hồ sơ như 004: quán chờ duyệt MUST bị khóa (`RESTAURANT_LOCKED`); quán bị từ chối hoặc đã duyệt MUST được phép; chưa có quán MUST trả `RESTAURANT_NOT_FOUND`. Quán MUST được xác định bằng danh tính của chủ quán, và MUST chỉ chủ quán sở hữu mới thao tác được.
- **FR-007**: Mọi thao tác ghi mới MUST khóa dòng quán và kiểm số phiên bản như 004 (số phiên bản lệch → `STALE_VERSION`); thao tác thành công MUST tăng số phiên bản của quán và trả hồ sơ quán mới. Thao tác không làm đổi gì (gửi đúng mô tả đang có, xóa cái chưa có) MUST thành công mà không tăng phiên bản (C2).
- **FR-008**: Đặt hoặc xóa ảnh, đặt hoặc sửa hoặc xóa mô tả MUST NOT đổi trạng thái duyệt của quán, MUST NOT đưa quán vào hàng chờ của Admin, và MUST NOT ghi sự kiện outbox.
- **FR-009**: Hồ sơ quán của chính chủ (đường xem hồ sơ của tôi) MUST thêm: cờ có logo, cờ có ảnh bìa, mô tả; chủ quán MUST xem lại được ảnh của chính quán mình ở mọi trạng thái hồ sơ qua một đường có đăng nhập (đường công khai không đủ vì không trả ảnh của quán chưa duyệt). Phản hồi này vẫn chỉ thêm trường.

**Phản hồi công khai**

- **FR-010**: Danh sách quán công khai (kể cả kết quả tìm quán và lọc) MUST thêm cờ có logo cho mỗi quán; chi tiết quán công khai MUST thêm cờ có logo, cờ có ảnh bìa và mô tả (không có mô tả thì trường "không có"). Mọi trường cũ MUST giữ nguyên tên, kiểu, ý nghĩa; thứ tự, phân trang, tổng số MUST không đổi. Phản hồi thực đơn MUST không đổi.
- **FR-011**: Phản hồi công khai MUST NOT chứa đường dẫn tệp, tên tệp gốc, số điện thoại quán, giờ mở cửa hay trường nội bộ; cờ ảnh MUST đúng với dữ liệu hiện tại.
- **FR-012**: Hệ thống MUST phục vụ logo và ảnh bìa qua đường công khai, không cần đăng nhập, chỉ `GET`, chỉ cho quán đã duyệt có ảnh đó. Quán không tồn tại, chờ duyệt, bị từ chối, hoặc chưa có ảnh đó MUST cho cùng một phản hồi "không tìm thấy". Phản hồi ảnh MUST có đúng loại nội dung của ảnh đã lưu và chính sách bộ nhớ đệm trình duyệt ngắn như ảnh món (công khai, 60 giây, kèm thẻ nhận diện phiên bản ảnh).
- **FR-013**: Đường ảnh quán công khai MUST NOT bị giới hạn tần suất ở Gateway (như ảnh món); các đường công khai khác của 006 giữ nguyên giới hạn.

**Đệm (cache) chi tiết quán**

- **FR-014**: Mỗi thao tác ghi mới làm đổi dữ liệu công khai MUST làm mất hiệu lực đệm chi tiết quán (và tăng số thế hệ của quán như cơ chế 006) **sau khi** giao dịch xác nhận, và MUST NOT làm khi thao tác bị từ chối, rollback hoặc không đổi gì. Các thao tác mới có 6 loại, nối tiếp bảng W01–W17 của 006 (dự kiến W18–W23): đặt hoặc thay logo, xóa logo, đặt hoặc thay ảnh bìa, xóa ảnh bìa, đặt hoặc sửa mô tả, xóa mô tả. Cách đánh số W chốt ở plan theo các đường API thật (nếu đặt và thay, hoặc đặt và sửa, là hai đường riêng thì số điểm tăng theo). Mỗi điểm MUST có test riêng; MUST kiểm đột biến (bỏ từng lời gọi xóa đệm thì test đỏ). Redis dừng thì thao tác ghi vẫn thành công như 006.
- **FR-015**: Giá trị đệm chi tiết quán MUST tăng số phiên bản `v` của phong bì đệm vì có thêm trường; bản đệm cũ (`v` cũ) MUST bị bỏ và nạp lại từ cơ sở dữ liệu, không bao giờ trả cho khách thiếu trường mới. Bản đệm danh sách quán không có (danh sách đọc thẳng cơ sở dữ liệu theo 006), nên không cần đổi.

**Gateway, dữ liệu và kiểm thử**

- **FR-016**: Gateway MUST có đường ảnh quán công khai (chỉ `GET`) khai ở cả `application.yml` và `application-test.yml`, đường chính xác (không ký tự đại diện rộng) và không dùng bộ giới hạn tần suất; MUST có test định tuyến (công khai không cần token, phương thức khác `GET` không được coi là công khai). Đường tải ảnh lên của chủ quán MUST có giới hạn kích thước thân yêu cầu đủ cho ảnh 5 MiB cộng phần biểu mẫu và theo quy tắc vai trò `MERCHANT` đã có. Cảnh báo ở `specs/001-nen-tang-he-thong/contracts/gateway-http.md` MUST được cập nhật (đường công khai khớp mọi phương thức nên phải chặn phương thức khác ở service hoặc định tuyến).
- **FR-017**: Dữ liệu mẫu MUST bổ sung logo, ảnh bìa (ảnh giữ chỗ) và mô tả cho **11 quán mẫu công khai** (quán `APPROVED` trong 12 quán mẫu `mau.*`), dùng cùng cách nạp dữ liệu mẫu hiện có (idempotent, dọn được bằng script dọn hiện có, không để tệp mồ côi hay tệp thiếu). Quán mẫu 155 "Hải Sản Biển Xanh" đang chờ duyệt (`PENDING`) nên bị khóa theo FR-006 và **không đặt ảnh hay mô tả bằng API được; không có ảnh và mô tả là cố ý**, không phải thiếu sót của dữ liệu mẫu.
- **FR-018**: Tính năng MUST có kiểm thử tự động với PostgreSQL và Redis thật qua Testcontainers, test Gateway, và smoke qua Gateway thật; MUST không làm hỏng các test hiện có của 004, 005, 006.
- **FR-019**: Dùng các cột sẵn có `logo_url`, `cover_image_url`, `description` của `restaurants` nếu đủ; chỉ thêm migration `V4` khi plan chứng minh là cần (không sửa `V1`, `V2`, `V3`). Chuỗi giới hạn mô tả 500 ký tự là quy tắc của service, nhỏ hơn giới hạn 1000 ký tự của cột.

### Key Entities *(include if feature involves data)*

- **Nhà hàng (đã có)**: thêm ba thuộc tính tùy chọn ở góc nhìn nghiệp vụ: logo, ảnh bìa, mô tả giới thiệu. Quán chưa đặt thì "không có". Số phiên bản của quán là số chung cho mọi thao tác ghi.
- **Ảnh quán**: một tệp ảnh JPEG hoặc PNG thuộc đúng một quán, có hai vai trò (logo, ảnh bìa); tên tệp do hệ thống sinh; không lưu tên gốc; tệp thuộc kho ảnh riêng.
- **Phản hồi công khai của quán (đã có ở 006)**: chỉ thêm trường (cờ có logo, cờ có ảnh bìa, mô tả); bản đệm chi tiết có số phiên bản định dạng riêng `v`.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Chủ quán có quán đã duyệt đặt được logo, ảnh bìa và mô tả, rồi khách chưa đăng nhập thấy đúng cả ba ở lần xem kế tiếp; với ảnh 5 MiB, thao tác đặt ảnh hoàn tất trong dưới 5 giây trên máy phát triển.
- **SC-002**: 100% ảnh sai loại (kể cả ảnh đổi đuôi, khai báo `Content-Type` sai), rỗng hoặc vượt 5 MiB bị từ chối, không có tệp nào của lần ghi lỗi còn lại trên đĩa; ảnh đúng 5 MiB được chấp nhận.
- **SC-003**: 100% quán chờ duyệt, bị từ chối hoặc không tồn tại, và 100% quán chưa có ảnh, nhận cùng một phản hồi "không tìm thấy" ở đường ảnh công khai; danh sách và chi tiết của quán chưa có ảnh vẫn hiển thị bình thường.
- **SC-004**: Không phản hồi công khai nào chứa số điện thoại quán, đường dẫn hay tên tệp; mọi trường cũ của 006 giữ nguyên (các test hồi quy của 006 vẫn xanh).
- **SC-005**: 100% thao tác ghi mới (6 loại ở FR-014; số điểm W cuối cùng theo plan) được phản ánh ở lần đọc chi tiết quán kế tiếp (đệm mất hiệu lực), và 100% đột biến "bỏ lời gọi xóa đệm" làm test đỏ; bản đệm cũ không bao giờ trả thiếu trường mới.
- **SC-006**: Khi hai yêu cầu ghi mang cùng số phiên bản chạy đồng thời, đúng một thành công và quán không bao giờ có hơn một logo hay một ảnh bìa; số tệp trong kho ảnh luôn khớp số quán có ảnh (không tệp mồ côi, không tệp thiếu) sau mọi kịch bản smoke.
- **SC-007**: Đường ảnh quán công khai trả ảnh liên tiếp vượt mức giới hạn tần suất chung mà không bị chặn, nhưng mọi phương thức khác `GET` không đi qua được như đường công khai.
- **SC-008**: Mọi Acceptance Scenario được bao phủ bằng kiểm thử tự động hoặc smoke qua Gateway thật; 11 quán mẫu công khai có ảnh giữ chỗ và mô tả, khách xem được qua API; quán mẫu 155 (chờ duyệt, bị khóa theo FR-006) cố ý không có ảnh và mô tả, và khách vẫn nhận "không tìm thấy" ở mọi đường công khai của quán này.

## Assumptions

- Tính năng làm sau 006 và trước giao diện khách; giao diện (trang chủ quán đặt ảnh, trang khách hiển thị ảnh) không thuộc tính năng này. Tên và số hiệu `007-anh-mo-ta-quan` theo quy tắc đánh số tuần tự của Spec Kit. Đánh số các tính năng giao diện: giao diện khách là 008; giao diện chủ quán và Admin là 009.
- Entity `Restaurant` hiện **không ánh xạ** ba cột `description`, `logo_url`, `cover_image_url` (xem `restaurant-service/src/main/java/vn/giaodoan/restaurant/restaurant/Restaurant.java` dòng 17–18); plan phải thêm ánh xạ (hoặc cách đọc, ghi khác) cho ba cột này. Chưa kết luận cần `V4`: các cột đã có ở `V1`, chỉ thêm migration khi plan chứng minh cần (FR-019).
- Chủ quán chưa thể đặt ảnh hoặc mô tả khi hồ sơ quán đang `PENDING` (kể cả lúc nộp hồ sơ lần đầu); đặt sau khi quán được duyệt hoặc bị từ chối. Việc nhận ảnh và mô tả ngay trong lúc nộp hồ sơ không thuộc phạm vi.
- Ảnh quán và mô tả không qua kiểm duyệt nội dung của Admin (đã chốt: không cần duyệt lại); Admin không có đường xem riêng ảnh quán. Rủi ro nội dung ảnh chấp nhận như "hồ sơ quán đã duyệt tự sửa" ở 004.
- Quán bị từ chối đặt được ảnh và mô tả để chuẩn bị gửi lại; ảnh chỉ công khai khi quán `APPROVED`. Đặt ảnh hoặc mô tả khi quán bị từ chối không tự gửi lại hồ sơ và không đổi trạng thái.
- Số phiên bản `version` của quán dùng chung cho mọi thao tác ghi (hồ sơ, tình trạng nhận đơn, ảnh, mô tả), như 004.
- Giờ mở cửa, giấy tờ, số điện thoại công khai, lọc hay xếp theo ảnh, nén hoặc cắt ảnh, nhiều kích cỡ ảnh, và tối ưu CDN đều ngoài phạm vi.
- Phụ thuộc: kho ảnh và `FileStore` của 005; cơ chế đệm, số thế hệ và bảng W01–W17 của 006; cấu hình đường công khai và giới hạn tần suất của Gateway (001); quy tắc trạng thái và khóa dòng của 004. Phiên bản thư viện giữ nguyên, không thêm thư viện mới.
- Kết thúc tính năng phải cập nhật `docs/tien-do-thiet-ke-csdl.md` và đóng QĐ9 ở `docs/quyet-dinh-con-treo.md` (phần ảnh quán và mô tả; giờ mở cửa vẫn để sau).
