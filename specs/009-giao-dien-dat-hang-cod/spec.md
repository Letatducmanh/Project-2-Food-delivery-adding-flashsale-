# Feature Specification: Giao diện khách – xem quán, giỏ hàng, đặt hàng COD và đơn của tôi

**Feature Branch**: `009-giao-dien-dat-hang-cod`

**Created**: 2026-12-08

**Status**: Draft (đã làm rõ 2 điểm ở `/speckit-clarify` 2026-12-08; sẵn sàng `/speckit-plan`)

**Input**: User description: "Tính năng 009: giao diện khách xem quán, giỏ hàng, đặt hàng COD và đơn của tôi. P1: khách (kể cả chưa đăng nhập) duyệt quán: trang chủ, tìm kiếm, chi tiết quán và thực đơn. P2: giỏ hàng và đặt COD. P3: đơn của tôi, chi tiết đơn, hủy đơn, tự làm mới trạng thái mỗi 5 giây. Giao diện thuần, không đổi backend; chỉ làm cho web máy tính khoảng 1280px."

Nguồn: `docs/cat-giam-pham-vi.md` mục 6 và 6A (spec 009); `docs/frontend-quy-luat-giao-dien.md` mục 1, 2.1, 5, 6, 11; hợp đồng `specs/006-khach-xem-quan/contracts/public-api.md`, `specs/007-anh-mo-ta-quan/contracts/public-api-delta.md`, `specs/008-order-service/contracts/` (`common.md`, `cart-api.md`, `order-api.md`); tám ảnh tham chiếu ở `docs/tham-chieu/009-khach/` (đủ cả 8 tệp, đã xem từng ảnh). Đây là tính năng **giao diện thuần**: không đổi backend, không đổi hợp đồng API. Spec gộp nặng; implement theo Phase P1 → P2 → P3, mỗi Phase commit riêng để hết token giữa chừng vẫn còn phần P1 chạy được.

## Clarifications

### Session 2026-12-08 (mô tả đầu vào, đã chốt, không hỏi lại)

- Q: Giao diện làm cho kích thước nào? → A: **Chỉ web máy tính khoảng 1280px**, kể cả phần khách đặt hàng (sinh viên chốt 2026-12-07 và 2026-12-08). **Bỏ qua** các yêu cầu responsive và duyệt 390px ở `docs/frontend-quy-luat-giao-dien.md` mục 0, 3.1, 10, 11. Không làm tab dưới đáy, thanh giỏ nổi, nút dính đáy, vùng bấm 44px; không app native, không PWA. Responsive làm sau nếu còn thời gian và ghi vào hạn chế. Ảnh chụp để duyệt chỉ ở khoảng 1280px.
- Q: Tham chiếu giao diện là gì? → A: Tám ảnh mockup máy tính của sinh viên ở `docs/tham-chieu/009-khach/` là tham chiếu chính về bố cục, thành phần và cảm giác; **không phải đặc tả**. Chữ, giá, tên quán, tên món, ảnh món và ảnh quán trong ảnh chỉ để minh họa. **Không** yêu cầu thêm ảnh ShopeeFood.
- Q: Ô tìm kiếm ở thanh trên? → A: Hiện ở mọi trang của khung khách **trừ trang chủ** (trang chủ đã có ô tìm kiếm lớn ở phần đầu).
- Q: Mục trong danh sách đơn có ảnh nhỏ không? → A: Không (danh sách đơn không có mã quán nên không có ảnh quán).
- Q: Phương thức thanh toán? → A: Chỉ COD. Không có lựa chọn VNPay ở giao diện (spec 012).
- Q: Tiền? → A: Giao diện không tính tiền. Mọi con số tiền hiển thị (đơn giá, thành tiền, tạm tính, phí giao, tổng) lấy nguyên từ server. Tổng gửi kèm khi đặt hàng là đúng tổng của giỏ vừa tải.
- Q: Chống đặt trùng ở giao diện? → A: Mỗi lần đặt mang một khóa chống trùng. Khóa sinh mới cho mỗi lần đặt; **dùng lại đúng khóa chỉ khi thử lại cùng một yêu cầu** (mất mạng, hết giờ chờ, lỗi 503, "yêu cầu trước đang xử lý"); sinh khóa mới sau khi đặt thành công hoặc khi tổng mong đợi hay nội dung biểu mẫu đã đổi.
- Q: Không gồm? → A: Giao diện chủ quán và Admin (màn hình đơn của quán làm sau bằng prompt trực tiếp), VNPay và trang kết quả thanh toán (spec 012), Flash Sale kể cả banner trang chủ (spec 016), thông báo và WebSocket, sổ địa chỉ và hồ sơ khách, mã giảm giá, đánh giá quán, đổi hay quên mật khẩu, mọi thay đổi backend, app native, PWA, responsive điện thoại.

### Session 2026-12-08 (`/speckit-clarify`)

- Q: Lần đặt hàng sau, trang đặt hàng có tự điền sẵn họ tên, số điện thoại và địa chỉ giao của lần đặt trước không? → A: Không (phương án A). Biểu mẫu đặt hàng luôn trống mỗi lần; giao diện không lưu thông tin người nhận hay địa chỉ ở trình duyệt.
- Q: Các danh sách chuyển trang bằng nút số trang hay bằng nút "Tải thêm"? → A: Nút số trang kèm mũi tên trước/sau (phương án A) cho cả ba danh sách (trang chủ, tìm kiếm, đơn của tôi); số trang nằm trên địa chỉ trang.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Khách duyệt quán, tìm kiếm và xem thực đơn (Priority: P1)

Là khách (kể cả chưa đăng nhập), tôi mở trang chủ, xem danh sách quán có phân trang, lọc theo loại hình; gõ từ khóa để tìm quán hoặc món; mở trang một quán để xem ảnh bìa, logo, mô tả, trạng thái mở cửa, phí giao, địa chỉ và thực đơn chia theo danh mục.

**Why this priority**: Đây là cửa vào của mọi luồng đặt hàng và là phần duy nhất người chưa đăng nhập dùng được. Không có trang quán thì giỏ hàng và đặt hàng không có chỗ bắt đầu. P1 tự chạy được và demo được ngay cả khi P2, P3 chưa xong.

**Independent Test**: Với dữ liệu mẫu đã nạp (11 quán công khai (quán mẫu thứ 12 chờ duyệt nên khách không thấy)), không đăng nhập: trang chủ hiện danh sách quán và đủ loại hình lấy từ server; chọn một loại hình thì danh sách lọc theo; tìm "phở" ra tab Quán và tab Món kèm số lượng; mở quán mẫu số 2 thấy món hết vẫn hiện nhưng không thêm được; mở quán mẫu số 11 (tạm ngưng) thấy thông báo quán đang nghỉ và mọi nút thêm bị khóa; mở `/quan/abc` thấy trang "Không tìm thấy quán".

**Acceptance Scenarios**:

*Trang chủ `/` (ảnh 01)*

1. **Given** khách mở `/`, **When** trang tải xong, **Then** thấy phần đầu có tiêu đề ngắn, một dòng giới thiệu và ô tìm kiếm lớn kèm nút "Tìm kiếm"; khối "Loại hình" liệt kê đúng các loại hình server trả về, theo thứ tự server; khối danh sách quán có tiêu đề kèm tổng số quán và câu ngắn mô tả thứ tự ("Quán đang mở xếp trước, rồi theo điểm đánh giá").
2. **Given** danh sách quán đã hiện, **When** khách nhìn một thẻ quán, **Then** thẻ có logo (nếu quán có logo) hoặc khung ảnh trung tính, tên quán, huy hiệu "Đang mở" hoặc "Tạm nghỉ", các loại hình, điểm đánh giá dạng `4,7 (312)` hoặc "Chưa có đánh giá" khi chưa có lượt nào, và phí giao (`Giao 15.000₫`, phí 0 hiện rõ là miễn phí giao); bấm thẻ thì mở `/quan/:id`.
3. **Given** khách chọn một loại hình, **When** danh sách tải lại, **Then** chỉ còn quán thuộc loại hình đó, về trang đầu, loại hình đang chọn được đánh dấu; bấm lại loại hình đang chọn thì bỏ lọc. Loại hình và số trang đang xem nằm trên địa chỉ trang để tải lại hay quay lại vẫn giữ.
4. **Given** có nhiều trang quán, **When** khách chuyển trang, **Then** danh sách đổi theo trang được chọn và cuộn về đầu danh sách.
5. **Given** khách gõ từ khóa ở ô tìm kiếm lớn, **When** bấm "Tìm kiếm" hoặc Enter, **Then** chuyển sang `/tim-kiem` với từ khóa đó.

*Tìm kiếm `/tim-kiem` (ảnh 02)*

6. **Given** khách tìm "phở", **When** trang kết quả hiện, **Then** có tiêu đề "Kết quả cho "phở"" kèm số quán và số món; hai tab "Quán (n)" và "Món (n)", tab Quán mở sẵn; tab Quán là lưới thẻ quán như trang chủ; có phân trang.
7. **Given** trang kết quả, **When** khách dùng khung "Bộ lọc" bên trái (chọn một loại hình; nhập khoảng giá món "từ" và "đến" rồi bấm "Áp dụng"), **Then** cả hai tab lọc theo đó, về trang đầu; dòng chú thích nói khoảng giá chỉ giữ quán có món trong khoảng; "Xóa bộ lọc" bỏ mọi bộ lọc nhưng giữ từ khóa. Từ khóa, bộ lọc, tab và trang nằm trên địa chỉ trang.
8. **Given** tab Món (ảnh chưa vẽ), **When** khách mở tab, **Then** mỗi món là một hàng: ảnh món (hoặc khung trung tính), tên món, giá, tên quán kèm huy hiệu "Tạm nghỉ" khi quán đang nghỉ, phí giao của quán, nhãn "Hết món" khi món hết; bấm hàng thì mở trang quán của món. Ở tab Món không có nút thêm vào giỏ.
9. **Given** tìm không có kết quả (ở một tab hoặc cả hai), **When** trang hiện, **Then** tab đó có trạng thái rỗng nói rõ không tìm thấy gì và gợi ý bỏ bớt bộ lọc hoặc đổi từ khóa (C20 của 006), kèm nút "Xóa bộ lọc" khi đang có bộ lọc.
10. **Given** khách gửi từ khóa rỗng hoặc ngắn hơn 2 ký tự (sau khi bỏ khoảng trắng), **When** bấm tìm, **Then** không gửi yêu cầu, ô tìm kiếm báo "Nhập ít nhất 2 ký tự"; từ khóa dài quá 150 ký tự không gõ thêm được. Mở `/tim-kiem` không kèm từ khóa thì trang hiện lời nhắc nhập từ khóa, không gọi server.
11. **Given** khách nhập giá "đến" nhỏ hơn giá "từ", hoặc giá không phải số nguyên từ 0, **When** bấm "Áp dụng", **Then** bộ lọc báo lỗi tại ô sai và không gửi yêu cầu; nếu server vẫn trả lỗi dữ liệu thì hiện đúng thông điệp của server tại ô tương ứng.

*Chi tiết quán `/quan/:id` (ảnh 03)*

12. **Given** khách mở trang một quán đã duyệt, **When** trang tải xong, **Then** đầu trang có ảnh bìa (khi quán có ảnh bìa; không có thì dải nền trung tính thấp, không ảnh giả), logo (hoặc khung trung tính), tên quán, huy hiệu trạng thái mở cửa, các loại hình, điểm đánh giá hoặc "Chưa có đánh giá", phí giao, địa chỉ (đường, phường, tỉnh) và mô tả quán (giữ xuống dòng, hiển thị như văn bản thuần; không có mô tả thì không hiện khối mô tả).
13. **Given** thực đơn có nhiều danh mục, **When** khách xem, **Then** cột trái là danh sách danh mục kèm số món, bấm vào thì cuộn tới danh mục đó và mục đang xem được đánh dấu; cột giữa là thực đơn theo danh mục đúng thứ tự server; nhóm món không danh mục hiện cuối với tiêu đề "Món khác".
14. **Given** một món trong thực đơn, **When** khách nhìn hàng món, **Then** hàng có ảnh món nhỏ (thử tải ảnh món; không có hoặc lỗi thì khung trung tính), tên (tối đa 2 dòng), mô tả (tối đa 2 dòng), giá, nút "Thêm".
15. **Given** món hết (không còn bán), **When** khách xem, **Then** hàng món vẫn hiện nhưng mờ đi, thay nút "Thêm" bằng nhãn "Hết món" và không thêm được.
16. **Given** quán đang tạm nghỉ, **When** khách mở trang quán (ảnh chưa vẽ), **Then** dưới phần đầu có thông báo "Quán đang tạm nghỉ, chưa nhận đơn"; thực đơn vẫn xem được nhưng mọi nút "Thêm" bị khóa.
17. **Given** quán không có món công khai nào, **When** khách mở trang quán, **Then** cột thực đơn có trạng thái rỗng "Quán chưa có món nào"; cột danh mục ẩn.
18. **Given** mã quán không phải số nguyên dương, hoặc server báo không tìm thấy quán, **When** khách mở `/quan/:id`, **Then** hiện trang "Không tìm thấy quán" kèm nút về trang chủ; với mã không phải số, giao diện không gọi server.

---

### User Story 2 - Khách thêm món vào giỏ, sửa giỏ và đặt hàng COD (Priority: P2)

Là khách hàng, tôi thêm món vào giỏ kèm ghi chú và số lượng, xem giỏ nhỏ ngay bên phải trang quán, sang trang giỏ hàng để sửa số lượng, ghi chú, xóa món hoặc xóa giỏ, rồi sang trang đặt hàng để nhập người nhận, số điện thoại, địa chỉ giao và đặt hàng trả tiền khi nhận. Đặt xong tôi thấy ngay chi tiết đơn vừa tạo.

**Why this priority**: Đây là luồng tạo ra đơn, phần giá trị chính của đồ án ở phía khách. Phụ thuộc P1 (trang quán là nơi thêm món).

**Independent Test**: Đăng nhập bằng một tài khoản khách: ở trang quán mẫu số 1 thêm "Cơm niêu cá kho tộ" số lượng 2 ghi chú "ít hành", biểu tượng giỏ ở thanh trên hiện 1, khung giỏ bên phải có dòng đó; thêm "Phở bò tái nạm" của quán mẫu số 2 thì hiện hộp thoại hỏi xóa giỏ cũ, đồng ý thì giỏ chỉ còn món quán mới; ở `/gio-hang` tăng số lượng, sửa ghi chú, xóa một dòng; sang `/thanh-toan` nhập thông tin người nhận, bấm "Đặt hàng", được chuyển sang `/don-hang/:id` của đơn vừa tạo ở trạng thái "Chờ quán xác nhận" và biểu tượng giỏ về 0.

**Acceptance Scenarios**:

*Thêm món (ảnh 04)*

1. **Given** khách chưa đăng nhập ở trang quán, **When** bấm "Thêm" ở một món, **Then** được chuyển sang trang đăng nhập; đăng nhập xong được đưa về đúng trang quán đó (món chưa tự thêm vào giỏ; khách bấm lại).
2. **Given** khách hàng đã đăng nhập, **When** bấm "Thêm" ở một món còn bán của quán đang mở, **Then** mở hộp thoại "Thêm vào giỏ" có ảnh món, tên, mô tả, đơn giá; ô "Ghi chú cho quán (không bắt buộc)" có bộ đếm ký tự tối đa 200; bộ chọn số lượng 1–99 (mặc định 1, nút giảm khóa ở 1, nút tăng khóa ở 99); nút phụ "Hủy" và nút chính "Thêm vào giỏ" (nút không hiện tiền tự tính).
3. **Given** hộp thoại đang mở, **When** khách bấm "Thêm vào giỏ" và server nhận, **Then** hộp thoại đóng, khung giỏ bên phải và số trên biểu tượng giỏ cập nhật theo giỏ server trả về, có thông báo ngắn "Đã thêm {món} vào giỏ"; nút bị khóa trong lúc chờ để không gửi hai lần.
4. **Given** giỏ đang có món của quán X, **When** khách thêm món của quán Y và server báo giỏ thuộc quán khác, **Then** hiện hộp thoại xác nhận nêu tên quán X đang trong giỏ và hỏi có xóa giỏ cũ để thêm món của quán Y không; chọn "Xóa giỏ và thêm" thì gửi lại đúng món, ghi chú, số lượng kèm xác nhận thay giỏ; chọn "Giữ giỏ cũ" thì không đổi gì.
5. **Given** server từ chối thêm món (món hết, quán tạm nghỉ, món không còn, giỏ đủ 30 dòng, số lượng gộp vượt 99), **When** khách bấm "Thêm vào giỏ", **Then** hộp thoại hiện đúng lý do bằng câu tiếng Việt cụ thể và không đóng; với món hết hoặc món không còn thì thực đơn được tải lại.
6. **Given** người dùng đã đăng nhập nhưng không có vai trò khách hàng (chủ quán, Admin), **When** xem trang quán, **Then** không thấy biểu tượng giỏ và khung giỏ; bấm "Thêm" thì thấy thông báo "Chỉ tài khoản khách hàng mới đặt món được", không gọi server.

*Thanh trên và khung giỏ bên phải trang quán (ảnh 01, 03)*

7. **Given** khách hàng đã đăng nhập, **When** ở bất kỳ trang nào của khung khách, **Then** thanh trên có logo DishDy, "Đơn của tôi", biểu tượng giỏ kèm số dòng trong giỏ (ẩn số khi giỏ trống), và tên tài khoản kèm "Đăng xuất"; khách chưa đăng nhập thấy "Đăng nhập", "Đăng ký" thay cho ba mục đầu. Bấm biểu tượng giỏ thì mở `/gio-hang`.
8. **Given** khách hàng ở trang quán và giỏ thuộc quán này, **When** nhìn cột phải, **Then** khung "Giỏ hàng" có tên quán, từng dòng (tên, ghi chú, bộ chọn số lượng, thành tiền), tạm tính, phí giao, tổng cộng (đều từ server) và nút chính "Xem giỏ hàng" dẫn sang `/gio-hang`. Đổi số lượng ở đây giống ở trang giỏ.
9. **Given** giỏ trống, **When** khách ở trang quán, **Then** khung giỏ hiện "Giỏ hàng trống" và câu ngắn gợi ý bấm "Thêm" để chọn món, không có nút "Xem giỏ hàng".
10. **Given** giỏ đang thuộc một quán khác, **When** khách ở trang quán này, **Then** khung giỏ hiện "Giỏ đang có món của <tên quán>" kèm tổng cộng và nút "Xem giỏ hàng", không liệt kê dòng.

*Trang giỏ hàng `/gio-hang` (ảnh 05)*

11. **Given** giỏ có món, **When** khách mở `/gio-hang`, **Then** thấy chỉ dẫn bước "1 Giỏ hàng → 2 Đặt hàng"; khối "Giỏ hàng của bạn" có liên kết "Xóa giỏ hàng", tên quán kèm huy hiệu trạng thái nhận đơn và phí giao; mỗi dòng có ảnh món (hoặc khung trung tính), tên, đơn giá "/ phần", ghi chú (hoặc liên kết "Thêm ghi chú"), bộ chọn số lượng, thành tiền và nút xóa dòng; cuối khối có liên kết "Thêm món khác từ quán này"; khối "Tóm tắt đơn hàng" có tạm tính, phí giao, tổng cộng, nút chính "Tiến hành đặt hàng" và câu "Giá và tình trạng món được kiểm tra lại khi bạn đặt hàng".
12. **Given** một dòng trong giỏ, **When** khách đổi số lượng, sửa hay xóa ghi chú (ô nhập ngay tại dòng, tối đa 200 ký tự), hoặc xóa dòng, **Then** giỏ hiển thị đúng giỏ server trả về sau thao tác (kể cả khi hai dòng cùng món bị gộp vì ghi chú trùng); trong lúc chờ, dòng đó khóa thao tác; lỗi (vượt 99 khi gộp, dòng không còn) hiện ngay tại dòng và giỏ được tải lại.
13. **Given** giỏ có món, **When** khách bấm "Xóa giỏ hàng", **Then** hiện hộp thoại xác nhận; đồng ý thì giỏ về trạng thái rỗng và số trên biểu tượng giỏ biến mất.
14. **Given** giỏ có dòng món đã hết hoặc không còn bán, **When** khách xem giỏ, **Then** dòng đó mờ, có nhãn "Hết món" (tên món "Món không còn bán" nếu server không còn tên), không có đơn giá và thành tiền; trên khối tóm tắt có thông báo "Có món đã hết, hãy xóa món đó để đặt hàng" và nút "Tiến hành đặt hàng" bị khóa cho tới khi xóa hết các dòng đó.
15. **Given** quán của giỏ đang tạm nghỉ hoặc không còn nhận đơn, **When** khách xem giỏ, **Then** có thông báo "Quán đang tạm nghỉ, chưa đặt được" và nút "Tiến hành đặt hàng" bị khóa; khách vẫn sửa hoặc xóa giỏ được.
16. **Given** giỏ trống hoặc đã hết hạn, **When** khách mở `/gio-hang`, **Then** thấy trạng thái rỗng "Giỏ hàng trống" kèm nút "Xem quán" về trang chủ.

*Trang đặt hàng `/thanh-toan` (ảnh 06)*

17. **Given** giỏ hợp lệ, **When** khách mở `/thanh-toan`, **Then** thấy chỉ dẫn bước (bước 1 đã xong, bước 2 đang làm); khối "Thông tin nhận hàng" gồm họ tên người nhận, số điện thoại, địa chỉ (số nhà, đường), phường/xã, tỉnh/thành phố, ghi chú giao hàng (không bắt buộc, bộ đếm tối đa 255); khối "Phương thức thanh toán" chỉ có một lựa chọn đã chọn sẵn "Thanh toán khi nhận hàng (COD)"; khối "Đơn hàng · <tên quán>" liệt kê "số lượng × tên món", ghi chú, thành tiền và liên kết "Sửa giỏ hàng"; khối tóm tắt có tạm tính, phí giao, tổng cộng, nút chính "Đặt hàng · <tổng từ server>", câu "Bạn có thể hủy đơn khi quán chưa xác nhận" và liên kết "Quay lại giỏ hàng". Biểu mẫu ban đầu luôn trống: giao diện không nhớ hay điền sẵn thông tin người nhận và địa chỉ của lần đặt trước.
18. **Given** khách để trống trường bắt buộc, nhập số điện thoại không phải "0 + 9 chữ số" (sau khi bỏ khoảng trắng và dấu chấm) hoặc vượt độ dài (họ tên, phường, tỉnh 100; địa chỉ, ghi chú 255), **When** bấm "Đặt hàng", **Then** lỗi hiện ngay dưới từng ô và không gửi yêu cầu; lỗi theo trường do server trả cũng hiện dưới đúng ô.
19. **Given** biểu mẫu hợp lệ, **When** khách bấm "Đặt hàng", **Then** yêu cầu mang khóa chống trùng và tổng mong đợi bằng tổng của giỏ đang hiển thị; nút khóa và hiện "Đang đặt hàng…" trong lúc chờ; thành công (tạo mới hoặc server trả lại đơn đã tạo bằng cùng khóa) thì chuyển sang `/don-hang/:id` của đơn đó, giỏ và số trên biểu tượng giỏ về rỗng.
20. **Given** giá món hoặc phí giao đã đổi, **When** server báo giá đã thay đổi kèm giỏ mới, **Then** hiện hộp thoại nói rõ "Giá món hoặc phí giao đã thay đổi" kèm tổng cũ và tổng mới; trang cập nhật theo giỏ mới; khách phải bấm "Đặt hàng" lại (với khóa mới) để đặt theo giá mới.
21. **Given** có món không còn bán lúc đặt, **When** server báo món không còn bán kèm danh sách dòng đã bị loại khỏi giỏ và giỏ còn lại, **Then** hiện hộp thoại liệt kê tên các món đã bị loại (dùng "Món không còn bán" khi thiếu tên); trang cập nhật theo giỏ còn lại; nếu giỏ còn lại trống thì dẫn về `/gio-hang` (trạng thái rỗng).
22. **Given** quán ngừng nhận đơn lúc đặt, **When** server báo quán không nhận đơn, **Then** hiện thông báo "Quán đang tạm nghỉ, chưa đặt được" và nút "Đặt hàng" bị khóa; biểu mẫu giữ nguyên nội dung.
23. **Given** giỏ đã trống hoặc hết hạn lúc đặt, **When** server báo giỏ trống, **Then** hiện thông báo "Giỏ hàng trống hoặc đã hết hạn" kèm nút về `/gio-hang`.
24. **Given** mất mạng, hết giờ chờ, server báo tạm thời không phục vụ được (503: quán, giỏ hoặc mã đơn tạm thời lỗi) hoặc báo yêu cầu trước cùng khóa đang xử lý, **When** khách thấy lỗi, **Then** thông báo nói rõ chuyện gì xảy ra và có nút "Thử lại"; bấm "Thử lại" gửi lại **đúng khóa cũ**, đúng tổng mong đợi và đúng nội dung; nếu khách đã sửa biểu mẫu trước khi thử lại thì dùng khóa mới. Không có lần bấm nào tạo ra hai đơn.
25. **Given** khách mở `/thanh-toan` khi giỏ trống, có dòng hết món hoặc quán đang nghỉ, **When** trang tải, **Then** không cho đặt: giỏ trống thì hiện trạng thái rỗng kèm nút về trang chủ; hai trường hợp còn lại hiện thông báo tương ứng như ở trang giỏ và liên kết "Quay lại giỏ hàng".
26. **Given** khách chưa đăng nhập mở `/gio-hang` hoặc `/thanh-toan`, **When** trang mở, **Then** được chuyển sang đăng nhập rồi quay lại đúng trang đó; người không có vai trò khách hàng thấy trang "Không có quyền".

---

### User Story 3 - Khách xem đơn của tôi, theo dõi trạng thái và hủy đơn (Priority: P3)

Là khách hàng, tôi xem danh sách đơn đã đặt (lọc theo trạng thái, có phân trang), mở chi tiết một đơn để xem món, tiền, địa chỉ giao, tiến trình các bước và thời gian còn lại để quán xác nhận; trạng thái tự cập nhật khi tôi để trang mở; khi quán chưa xác nhận tôi hủy được đơn, kèm lý do nếu muốn.

**Why this priority**: Khép kín luồng của khách sau khi đặt (UC18, UC19, UC17 phần chưa thanh toán). Phụ thuộc P2 (cần có đơn), nhưng kiểm độc lập được với các đơn đã tạo qua API.

**Independent Test**: Với một khách có vài đơn ở trạng thái khác nhau (đơn mới đặt, đơn quán đã đổi trạng thái qua API của chủ quán, đơn đã hủy): `/don-hang` liệt kê đúng thứ tự mới trước, lọc "Đã hủy" chỉ còn đơn hủy; mở đơn chờ xác nhận thấy đếm ngược; dùng API chủ quán xác nhận đơn đó thì trong khoảng 5 giây trang chi tiết tự chuyển sang "Quán đã xác nhận" và nút "Hủy đơn" biến mất; hủy một đơn khác kèm lý do thì đơn sang "Đã hủy" với lý do "Bạn đã hủy đơn".

**Acceptance Scenarios**:

*Danh sách `/don-hang` (ảnh 07)*

1. **Given** khách có đơn, **When** mở `/don-hang`, **Then** thấy tiêu đề "Đơn của tôi", hàng chip lọc "Tất cả", "Chờ quán xác nhận", "Quán đã xác nhận", "Đang chuẩn bị", "Đang giao", "Hoàn tất", "Đã hủy" (chip đang chọn nổi bật); danh sách đơn mới nhất trước; mỗi mục **không có ảnh nhỏ**, gồm tên quán, mã đơn · thời điểm đặt (`dd/MM/yyyy HH:mm`, giờ Việt Nam) · số món, huy hiệu trạng thái, tổng tiền và nút phụ "Xem chi tiết"; có phân trang.
2. **Given** khách chọn một chip, **When** danh sách tải lại, **Then** chỉ còn đơn ở trạng thái đó, về trang đầu; chip và trang nằm trên địa chỉ trang.
3. **Given** khách chưa có đơn nào (hoặc lọc không ra đơn), **When** mở trang, **Then** thấy trạng thái rỗng "Bạn chưa có đơn nào" kèm nút "Xem quán" (hoặc "Không có đơn ở trạng thái này" kèm nút về "Tất cả").

*Chi tiết `/don-hang/:id` (ảnh 08)*

4. **Given** khách mở chi tiết một đơn của mình, **When** trang tải xong, **Then** thấy đường dẫn "Đơn của tôi > <mã đơn>"; tiêu đề "Đơn <mã đơn>" kèm huy hiệu trạng thái; dòng phụ "<tên quán> · Đặt lúc <giờ, ngày>" (tên quán dẫn tới trang quán); khối "Trạng thái đơn" có tiến trình năm bước "Chờ quán xác nhận → Quán đã xác nhận → Đang chuẩn bị → Đang giao → Hoàn tất" với bước hiện tại nổi bật và giờ của các bước đã qua; khối "Giao tới" (người nhận, số điện thoại, địa chỉ, ghi chú giao hàng nếu có); khối "Món đã đặt" (số lượng × tên, ghi chú, thành tiền; tạm tính, phí giao, tổng cộng; dòng "Thanh toán khi nhận hàng (COD) · <trạng thái thanh toán>").
5. **Given** đơn đang "Chờ quán xác nhận", **When** khách xem, **Then** dưới bước hiện tại có đếm ngược "Quán còn mm:ss để xác nhận" tính từ số giây còn lại server trả (không dùng giờ máy khách để tính hạn), đồng bộ lại sau mỗi lần làm mới; hết giờ thì hiện "Đã quá thời gian chờ quán xác nhận". Có câu "Bạn có thể hủy đơn cho đến khi quán xác nhận. Sau đó đơn không hủy được." và nút phụ viền đỏ "Hủy đơn".
6. **Given** khách bấm "Hủy đơn", **When** hộp thoại xác nhận mở (ảnh chưa vẽ), **Then** hộp thoại hỏi có chắc hủy đơn không, có ô "Lý do (không bắt buộc)" tối đa 255 ký tự kèm bộ đếm, nút "Không hủy" và nút nguy hiểm "Hủy đơn"; đồng ý và server nhận thì đơn hiện "Đã hủy", nút hủy biến mất, có thông báo ngắn "Đã hủy đơn".
7. **Given** quán vừa xác nhận đơn trước khi khách bấm hủy, **When** server từ chối hủy, **Then** hộp thoại đóng, hiện đúng thông điệp server ("Không thể hủy: quán đã xác nhận đơn" hoặc "Đơn đã bị hủy") và trang tải lại trạng thái mới.
8. **Given** đơn đã hủy (ảnh chưa vẽ), **When** khách xem, **Then** huy hiệu "Đã hủy"; khối trạng thái thay tiến trình năm bước bằng khối hủy: nhãn lý do hủy theo nguồn chuẩn nhãn ("Bạn đã hủy đơn", "Quán đã từ chối đơn", …), ghi chú hủy nếu có, thời điểm hủy; các bước đã qua trước khi hủy vẫn thấy kèm giờ; không có nút hủy, không có đếm ngược.
9. **Given** đơn chưa ở trạng thái cuối ("Hoàn tất" hoặc "Đã hủy"), **When** khách để trang chi tiết mở, **Then** trang tự làm mới trạng thái mỗi 5 giây (góc khối trạng thái có ghi "Tự cập nhật mỗi 5 giây"); khi đơn tới trạng thái cuối thì ngừng làm mới và bỏ dòng ghi đó.
10. **Given** tab trình duyệt bị ẩn (chuyển tab, thu nhỏ cửa sổ), **When** thời gian trôi, **Then** trang không gửi yêu cầu làm mới; khi tab hiện lại thì làm mới ngay một lần rồi tiếp tục chu kỳ 5 giây nếu đơn chưa ở trạng thái cuối.
11. **Given** mã đơn không phải số nguyên dương, đơn không tồn tại hoặc là đơn của khách khác, **When** khách mở `/don-hang/:id`, **Then** hiện "Không tìm thấy đơn" kèm nút về "Đơn của tôi".
12. **Given** khách chưa đăng nhập mở `/don-hang` hoặc `/don-hang/:id`, **When** trang mở, **Then** được chuyển sang đăng nhập rồi quay lại đúng trang đó; người không có vai trò khách hàng thấy trang "Không có quyền".

---

### Edge Cases

- **Mất phiên giữa chừng:** access token hết hạn khi đang thao tác giỏ hoặc đặt hàng thì cơ chế làm mới phiên sẵn có (tính năng 003) xử lý trong im lặng; làm mới thất bại thì chuyển sang đăng nhập rồi quay lại trang đang ở. Biểu mẫu đặt hàng chưa gửi có thể mất nội dung (chấp nhận).
- **Giới hạn tần suất ở đường công khai** (10 yêu cầu/giây theo địa chỉ): khi server trả "quá nhiều yêu cầu" thì hiện "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút" (câu sẵn có của giao diện) kèm nút thử lại; tìm kiếm chỉ gửi khi bấm tìm hoặc Enter (không gửi theo từng phím gõ). Ảnh món, logo, ảnh bìa không bị giới hạn.
- **Ảnh thiếu hoặc lỗi:** mọi ảnh (logo, ảnh bìa, ảnh món ở thực đơn, kết quả tìm món, giỏ hàng) có khung trung tính thống nhất khi không có hoặc tải lỗi; không dùng ảnh ngẫu nhiên. Danh sách quán và tìm món không có ảnh bìa nên thẻ quán chỉ dùng logo hoặc khung trung tính.
- **Tên rất dài** (quán, món gần 150 ký tự): cắt bằng "…" ở thẻ và hàng món (tối đa 2 dòng), xem đủ ở chỗ có không gian (tiêu đề trang quán, hộp thoại thêm món); không vỡ bố cục, không cuộn ngang.
- **Mô tả quán có ký tự đặc biệt hoặc trông như mã HTML:** hiển thị nguyên văn như chữ, không bao giờ diễn giải thành mã.
- **Quán bị tạm nghỉ hoặc món hết trong lúc khách đang mở trang:** lần thêm món kế tiếp nhận lỗi tương ứng từ server, giao diện hiện lý do và tải lại dữ liệu quán và thực đơn.
- **Giỏ hết hạn (24 giờ) khi khách quay lại:** giỏ hiện rỗng; số trên biểu tượng giỏ biến mất sau khi tải lại giỏ.
- **Người dùng có vai trò khách hàng kèm vai trò khác:** được coi là khách hàng (thấy giỏ và "Đơn của tôi").
- **Bấm "Đặt hàng" hai lần liên tiếp, nhấn Enter nhiều lần, hoặc mở hai tab cùng đặt:** nút khóa trong lúc chờ; cùng một lần đặt chỉ có một khóa, nên server trả lại cùng một đơn; hai tab là hai lần đặt khác nhau thì tab thứ hai nhận "giỏ trống" từ server và hiện thông báo tương ứng.
- **Giá đổi nhiều lần liên tiếp:** mỗi lần server báo giá đổi, trang cập nhật theo giỏ mới; khách luôn đặt theo tổng mới nhất đã thấy.
- **Thao tác ở khung giỏ bên phải và ở trang giỏ cùng lúc trên hai tab:** mỗi thao tác hiển thị giỏ server trả về; khi quay lại tab cũ, giỏ được tải lại.
- **Đơn ở trạng thái "Chờ thanh toán"** (không phát sinh từ COD ở 009, chỉ có khi spec 012 làm VNPay): nếu gặp thì hiển thị đúng nhãn từ nguồn chuẩn nhãn; không có chip lọc riêng cho trạng thái này ở 009.
- **Đếm ngược về 0 mà đơn vẫn "Chờ quán xác nhận"** (tự hủy quá hạn chưa có, thuộc spec 011): hiện "Đã quá thời gian chờ quán xác nhận"; khách vẫn hủy được vì đơn còn chờ xác nhận.
- **Lỗi không dự kiến (500) hoặc lỗi dạng lạ:** hiện "Có lỗi ngoài dự kiến, vui lòng thử lại" kèm nút thử lại; lần đặt hàng kế tiếp sau lỗi này dùng khóa mới.
- **Trang ở chiều rộng khác 1280px:** không được tối ưu (chấp nhận theo quyết định chỉ làm máy tính); ở 1280px không có cuộn ngang.

## Requirements *(mandatory)*

### Functional Requirements

**Chung (khung trang, thanh trên, trạng thái)**

- **FR-001**: Mọi trang của tính năng nằm trong khung trang khách hiện có và được thiết kế cho chiều rộng khoảng 1280px, nội dung căn giữa với độ rộng tối đa thống nhất; không làm bố cục điện thoại, tab dưới đáy, thanh giỏ nổi hay nút dính đáy.
- **FR-002**: Thanh trên là **một thành phần duy nhất** dùng cho mọi trang của khung khách: logo DishDy (về trang chủ); ô tìm kiếm (ở mọi trang trừ trang chủ; trên `/tim-kiem` hiện sẵn từ khóa đang tìm, có nút xóa từ khóa); với khách hàng đã đăng nhập: "Đơn của tôi" (nổi bật khi đang ở các trang đơn), biểu tượng giỏ kèm số dòng trong giỏ, tên tài khoản và "Đăng xuất"; với khách chưa đăng nhập: "Đăng nhập", "Đăng ký"; với người đã đăng nhập không có vai trò khách hàng: chỉ tên tài khoản và "Đăng xuất".
- **FR-003**: Chân trang đơn giản, thống nhất ở mọi trang của khung khách (tên DishDy, năm, dòng "Đồ án 2 · Thanh toán khi nhận hàng (COD)").
- **FR-004**: Mỗi trang và mỗi khối dữ liệu độc lập có đủ bốn trạng thái: đang tải (khung xương đúng hình khối thật), rỗng (câu nói rõ và nút hành động), lỗi (thông báo cụ thể và nút "Thử lại"), có dữ liệu.
- **FR-005**: Mọi chữ trên giao diện bằng tiếng Việt, ngắn, đời thường; thông báo lỗi nói rõ chuyện gì xảy ra và làm gì tiếp. Nhãn trạng thái (đơn, lý do hủy, thanh toán của đơn, trạng thái mở cửa của quán) lấy từ **một nguồn chuẩn nhãn** duy nhất; nhãn nào chưa có thì thêm vào nguồn đó, không đặt nhãn tại chỗ.
- **FR-006**: Tiền hiển thị dạng `45.000₫`; thời gian hiển thị theo giờ Việt Nam dạng `dd/MM/yyyy HH:mm` (hoặc `HH:mm` ở mốc tiến trình); điểm đánh giá một chữ số thập phân với dấu phẩy kèm số lượt, hoặc "Chưa có đánh giá" khi chưa có lượt nào.
- **FR-007**: Giao diện **không tính tiền**: không cộng, nhân hay suy ra số tiền nào; mọi số tiền lấy nguyên từ server. Giao diện **không dùng giờ máy khách** để tính hạn hay thời gian còn lại.
- **FR-008**: Bộ lọc, tab và số trang của các trang danh sách (trang chủ, tìm kiếm, đơn của tôi) nằm trên địa chỉ trang, để tải lại hay bấm quay lại vẫn giữ đúng trạng thái; giá trị lạ trên địa chỉ trang bị bỏ qua về mặc định, không làm hỏng trang.
- **FR-009**: Ba danh sách (quán ở trang chủ, hai tab của tìm kiếm, đơn của tôi) phân trang bằng nút số trang kèm mũi tên trước/sau (như ảnh 02, 07); trang đang xem nổi bật, mũi tên bị khóa ở trang đầu và trang cuối; chỉ có một trang thì không hiện thanh phân trang; số trang nằm trên địa chỉ trang (FR-008). Không dùng "Tải thêm".
- **FR-010**: Mọi nút gửi yêu cầu ghi (thêm món, sửa giỏ, xóa, đặt hàng, hủy đơn) bị khóa trong lúc chờ phản hồi để không gửi hai lần; thao tác bằng bàn phím được và có nhãn truy cập.
- **FR-011**: Mọi ảnh (logo, ảnh bìa, ảnh món) có chữ thay thế, tải lười khi nằm ngoài màn hình đầu, và khung trung tính thống nhất khi không có hoặc lỗi; giao diện chỉ hiển thị ảnh mà server cung cấp, không thêm ảnh trang trí không có nguồn.
- **FR-012**: Khi khách chưa đăng nhập vào trang cần đăng nhập (`/gio-hang`, `/thanh-toan`, `/don-hang`, `/don-hang/:id`) hoặc bấm "Thêm" ở trang quán, giao diện chuyển sang đăng nhập và sau khi đăng nhập đưa khách về đúng trang trước đó. Người đã đăng nhập mà không có vai trò khách hàng vào các trang đó thì thấy trang "Không có quyền". Việc chặn ở giao diện chỉ để trải nghiệm; bảo mật thật do Gateway và service.

**P1 – Duyệt quán, tìm kiếm, chi tiết quán**

- **FR-013**: Trang chủ `/` hiện phần đầu (tiêu đề, dòng giới thiệu, ô tìm kiếm lớn), khối loại hình (đủ các loại hình server trả về, theo thứ tự server) và danh sách quán có phân trang theo thứ tự server; chọn một loại hình thì lọc danh sách theo loại hình đó (một loại hình mỗi lần), bỏ chọn thì về tất cả. Không có banner Flash Sale.
- **FR-014**: Thẻ quán (dùng chung cho trang chủ và tab Quán của tìm kiếm) hiện logo hoặc khung trung tính, tên, huy hiệu trạng thái mở cửa, loại hình, điểm đánh giá hoặc "Chưa có đánh giá", phí giao; cả thẻ là liên kết tới `/quan/:id`.
- **FR-015**: Trang `/tim-kiem` nhận từ khóa 2–150 ký tự (sau khi bỏ khoảng trắng hai đầu và gộp khoảng trắng), hiện hai tab Quán và Món kèm tổng số của từng tab, khung bộ lọc gồm một loại hình và khoảng giá món (số nguyên từ 0, "đến" không nhỏ hơn "từ"), nút "Áp dụng" và "Xóa bộ lọc"; bộ lọc áp cho cả hai tab. Kiểm tra từ khóa và khoảng giá ngay ở giao diện; lỗi dữ liệu từ server hiện tại đúng ô.
- **FR-016**: Tab Món hiện mỗi món một hàng (ảnh món hoặc khung trung tính, tên, giá, tên quán, huy hiệu "Tạm nghỉ" khi quán nghỉ, phí giao, nhãn "Hết món" khi món hết), bấm hàng mở trang quán của món; không thêm vào giỏ từ tab này.
- **FR-017**: Trang `/quan/:id` hiện phần đầu quán (ảnh bìa hoặc dải nền trung tính, logo hoặc khung trung tính, tên, huy hiệu mở cửa, loại hình, đánh giá, phí giao, địa chỉ, mô tả nguyên văn giữ xuống dòng), cột danh mục bên trái (bấm để cuộn tới, đánh dấu mục đang xem), thực đơn theo danh mục ở giữa (nhóm không danh mục đứng cuối, tiêu đề "Món khác") và khung giỏ bên phải (P2; ở P1 cột phải có thể trống).
- **FR-018**: Hàng món hiện ảnh món, tên, mô tả, giá và nút "Thêm"; món hết hiện mờ với nhãn "Hết món", không có nút thêm; quán tạm nghỉ thì có thông báo "Quán đang tạm nghỉ, chưa nhận đơn" và mọi nút "Thêm" bị khóa.
- **FR-019**: Mã quán không phải số nguyên dương thì giao diện hiện "Không tìm thấy quán" mà không gọi server; server báo không tìm thấy quán thì hiện cùng trạng thái đó.

**P2 – Giỏ hàng và đặt hàng COD**

- **FR-020**: Hộp thoại "Thêm vào giỏ" có ảnh, tên, mô tả, đơn giá của món; ô ghi chú tùy chọn tối đa 200 ký tự kèm bộ đếm; bộ chọn số lượng 1–99; nút "Hủy" và "Thêm vào giỏ". Nút "Thêm vào giỏ" không hiện tiền tự tính.
- **FR-021**: Khi server báo giỏ thuộc quán khác, giao diện hiện hộp thoại xác nhận nêu tên quán đang trong giỏ; khách đồng ý thì gửi lại **đúng** món, ghi chú, số lượng kèm xác nhận thay giỏ; khách từ chối thì giỏ giữ nguyên.
- **FR-022**: Các lỗi thêm món (món hết, quán tạm nghỉ, món không còn, giỏ đủ 30 dòng, gộp vượt 99, dịch vụ tạm thời lỗi) đều có câu tiếng Việt riêng; món hết hoặc món không còn thì tải lại thực đơn.
- **FR-023**: Số trên biểu tượng giỏ là **số dòng** của giỏ do server trả về, chỉ hiện với khách hàng đã đăng nhập, ẩn khi giỏ trống; cập nhật sau mọi thao tác giỏ và sau khi đặt hàng thành công.
- **FR-024**: Khung giỏ bên phải trang quán có ba dạng: giỏ thuộc quán này (dòng món, bộ chọn số lượng, tạm tính, phí giao, tổng, nút "Xem giỏ hàng"); giỏ thuộc quán khác (tên quán đó, tổng, nút "Xem giỏ hàng"); giỏ trống (lời nhắc, không có nút). Không hiện với người không phải khách hàng.
- **FR-025**: Trang `/gio-hang` cho phép đổi số lượng (1–99), thêm, sửa, xóa ghi chú (tối đa 200 ký tự), xóa từng dòng và xóa cả giỏ (có hộp thoại xác nhận); sau mỗi thao tác hiển thị đúng giỏ server trả về; có liên kết "Thêm món khác từ quán này" về trang quán của giỏ.
- **FR-026**: Dòng món không còn bán hiện mờ với nhãn "Hết món", không có giá; khi giỏ có dòng như vậy, hoặc quán của giỏ không nhận đơn, hoặc không còn dòng nào bán được, thì nút "Tiến hành đặt hàng" bị khóa kèm câu giải thích.
- **FR-027**: Trang `/thanh-toan` có biểu mẫu người nhận và địa chỉ giao: họ tên (bắt buộc, tối đa 100), số điện thoại (bắt buộc, `0` + 9 chữ số sau khi bỏ khoảng trắng và dấu chấm), địa chỉ số nhà và đường (bắt buộc, tối đa 255), phường/xã và tỉnh/thành phố (bắt buộc, mỗi ô tối đa 100), ghi chú giao hàng (tùy chọn, tối đa 255, có bộ đếm); một phương thức thanh toán duy nhất COD đã chọn sẵn; danh sách món và tóm tắt tiền lấy từ giỏ server vừa trả. Biểu mẫu luôn bắt đầu trống; không lưu thông tin người nhận hay địa chỉ ở trình duyệt.
- **FR-028**: Yêu cầu đặt hàng gửi tổng mong đợi bằng đúng tổng của giỏ đang hiển thị và một khóa chống trùng. Khóa sinh mới cho mỗi lần đặt; dùng lại đúng khóa cũ chỉ khi thử lại cùng một yêu cầu sau mất mạng, hết giờ chờ, lỗi 503 hoặc báo "yêu cầu trước đang xử lý"; sinh khóa mới sau khi đặt thành công, sau mọi lỗi khác, và khi tổng mong đợi hoặc nội dung biểu mẫu đã đổi.
- **FR-029**: Kết quả đặt hàng được xử lý như sau: thành công (đơn mới hoặc đơn đã tạo bằng cùng khóa) → sang `/don-hang/:id`, giỏ về rỗng; giá đổi → hộp thoại nêu tổng cũ và tổng mới, cập nhật theo giỏ mới, khách bấm đặt lại; món không còn bán → hộp thoại liệt kê món bị loại, cập nhật theo giỏ còn lại (trống thì về `/gio-hang`); quán không nhận đơn → thông báo và khóa nút; giỏ trống → thông báo và nút về giỏ; lỗi theo trường → hiện dưới từng ô; 503 hoặc yêu cầu đang xử lý → thông báo và nút "Thử lại" dùng khóa cũ.

**P3 – Đơn của tôi**

- **FR-030**: Trang `/don-hang` liệt kê đơn của khách, mới nhất trước, có phân trang và chip lọc theo trạng thái ("Tất cả" và sáu trạng thái từ "Chờ quán xác nhận" tới "Đã hủy"); mỗi mục không có ảnh nhỏ, hiện tên quán, mã đơn, thời điểm đặt, số món, huy hiệu trạng thái, tổng tiền, nút "Xem chi tiết".
- **FR-031**: Trang `/don-hang/:id` hiện đường dẫn quay lại, mã đơn và huy hiệu trạng thái, tên quán (liên kết tới trang quán) và thời điểm đặt; tiến trình năm bước với giờ của các bước đã qua; khối giao tới; khối món đã đặt với tạm tính, phí giao, tổng, phương thức và trạng thái thanh toán; đơn đã hủy thì thay tiến trình bằng khối hủy (nhãn lý do, ghi chú hủy, thời điểm hủy). *Ghi chú (sinh viên duyệt 2026-12-08, `data-model.md` `orderPayment`): đơn COD chỉ hiện phương thức "Thanh toán khi nhận hàng (COD)", không hiện trạng thái thanh toán.*
- **FR-032**: Đơn "Chờ quán xác nhận" hiện đếm ngược thời gian quán còn để xác nhận, tính từ số giây còn lại do server trả trong lần tải gần nhất và đồng bộ lại sau mỗi lần làm mới; về 0 thì hiện "Đã quá thời gian chờ quán xác nhận".
- **FR-033**: Nút "Hủy đơn" chỉ hiện khi đơn đang "Chờ quán xác nhận"; bấm thì mở hộp thoại xác nhận có ô lý do tùy chọn tối đa 255 ký tự; server từ chối vì trạng thái đã đổi thì hiện đúng thông điệp của server và tải lại đơn.
- **FR-034**: Trang chi tiết tự làm mới đơn mỗi 5 giây khi đơn chưa ở trạng thái cuối và tab đang hiện; ngừng khi đơn tới "Hoàn tất" hoặc "Đã hủy"; không gửi yêu cầu khi tab ẩn; tab hiện lại thì làm mới ngay. Danh sách đơn không tự làm mới theo chu kỳ.
- **FR-035**: Mã đơn không phải số nguyên dương, đơn không có hoặc của khách khác → trạng thái "Không tìm thấy đơn" kèm nút về danh sách.

**Ràng buộc chung**

- **FR-036**: Không thay đổi backend, hợp đồng API, Gateway hay database. Mọi lời gọi đi qua lớp gọi API duy nhất sẵn có của giao diện. *Ngoại lệ đã duyệt (research.md D127)*: Gateway thêm `Idempotency-Key` vào danh sách header CORS cho phép, để trình duyệt đặt hàng được; không đổi gì khác của Gateway, backend hay database.
- **FR-037**: Không thêm thư viện giao diện mới; dùng lại thành phần và quy ước đã có (theme, nguồn chuẩn nhãn, định dạng tiền và giờ, thành phần thẻ quán, thẻ món, giá, huy hiệu trạng thái, hộp thoại xác nhận, đếm ngược, thông báo, khung xương, trạng thái lỗi, ảnh có khung dự phòng). Không chép bố cục, hình ảnh, logo hay chữ của ShopeeFood hay ứng dụng khác. *Ghi chú*: ngoại lệ Gateway ở FR-036 (D127) không thêm thư viện nào.
- **FR-038**: Không có những thứ sau (kể cả khi trông hợp lý): banner hay khối Flash Sale, mã giảm giá, ví điện tử, bản đồ, khoảng cách, thời gian giao dự kiến, nút đặt lại đơn cũ, đánh giá quán (xem hay viết), chuông thông báo, lựa chọn VNPay, sổ địa chỉ.

### Khác với ảnh tham chiếu (có chủ đích)

| Ảnh | Trong ảnh | Trong spec | Lý do |
|---|---|---|---|
| 01 | Ba ảnh món trang trí ở phần đầu | Không có ảnh trang trí | Chỉ hiển thị ảnh server có (FR-011) |
| 01, 02 | Thẻ quán có ảnh món lớn | Logo của quán hoặc khung trung tính | Danh sách quán chỉ có cờ có logo, không có ảnh bìa |
| 02 | Năm loại hình và "Món khác" | Đủ các loại hình server trả | Lấy từ danh sách loại hình của server |
| 01, 02, 03 | Điểm `4.7 (312)` | `4,7 (312)` hoặc "Chưa có đánh giá" | Định dạng mục 5.4 của quy luật giao diện; dữ liệu mẫu chưa có đánh giá |
| 04 | "Thêm vào giỏ · 110.000đ", bộ đếm ghi chú 255 | "Thêm vào giỏ" không kèm tiền; tối đa 200 ký tự | Không tính tiền ở giao diện; hợp đồng giỏ giới hạn ghi chú 200 |
| 04 | Dấu sao nhỏ ở góc | Không có | Chi tiết lạc của công cụ sinh ảnh |
| 05, 06 | Trang nằm trong khung xám | Cùng khung trang như mọi trang | Thống nhất khung trang |
| 05 | Không có nút xóa dòng | Có nút xóa từng dòng | Yêu cầu xóa dòng |
| 07 | Ảnh nhỏ ở mỗi đơn; không có chip "Chờ thanh toán" | Không có ảnh nhỏ; giữ đúng sáu chip như ảnh | Danh sách đơn không có mã quán; COD không có trạng thái chờ thanh toán |

### Key Entities *(include if feature involves data)*

Tất cả lấy từ server qua các hợp đồng đã có; giao diện không lưu lâu dài dữ liệu nghiệp vụ nào.

- **Loại hình**: tên, mã đường dẫn, biểu tượng, thứ tự; dùng cho khối loại hình và bộ lọc.
- **Quán tóm tắt** (danh sách, tìm quán): mã, tên, loại hình, điểm và số lượt đánh giá, phí giao, trạng thái mở cửa, cờ có logo.
- **Quán chi tiết**: như quán tóm tắt kèm địa chỉ (đường, phường, tỉnh), mô tả, cờ có logo, cờ có ảnh bìa.
- **Thực đơn**: các danh mục (mã, tên, có thể rỗng cho nhóm không danh mục) chứa món (mã, tên, mô tả, giá, còn bán hay không).
- **Món tìm thấy**: mã, tên, giá, còn bán hay không, quán (mã, tên, trạng thái mở cửa, phí giao).
- **Giỏ hàng**: quán (mã, tên, đang nhận đơn hay không, phí giao), các dòng (mã dòng, mã món, tên, đường ảnh, ghi chú, số lượng, đơn giá, thành tiền, còn bán hay không), số dòng, tạm tính, phí giao, tổng, hạn giỏ.
- **Bản nháp đặt hàng** (chỉ tồn tại trên trang đặt hàng): thông tin người nhận và địa chỉ giao, tổng mong đợi, khóa chống trùng hiện tại.
- **Đơn tóm tắt** (danh sách): mã, mã đơn, tên quán, trạng thái, phương thức thanh toán, tổng tiền, số món, thời điểm đặt.
- **Đơn chi tiết**: như đơn tóm tắt kèm quán (mã, tên), người nhận, địa chỉ giao, các dòng món, tạm tính, phí giao, giảm giá, tổng, trạng thái thanh toán, hạn và số giây còn lại để quán xác nhận, lý do và ghi chú hủy, thời điểm của từng bước, dòng thời gian các lần đổi trạng thái.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Một người dùng mới với dữ liệu mẫu đi từ trang chủ tới lúc thấy chi tiết đơn vừa đặt (đăng nhập sẵn, chọn quán, thêm 2 món, sửa một ghi chú, nhập địa chỉ, đặt hàng) trong dưới 3 phút, không cần hỏi ai.
- **SC-002**: 100% số tiền hiển thị trên mọi trang khớp đúng con số server trả về; không có chỗ nào giao diện tự tính tiền (kiểm bằng đối chiếu phản hồi server với màn hình ở trang quán, giỏ, đặt hàng, chi tiết đơn).
- **SC-003**: Bấm "Đặt hàng" nhiều lần liên tiếp, hoặc thử lại sau mất mạng hay lỗi 503 giả lập, luôn tạo **đúng 1** đơn.
- **SC-004**: Khi quán đổi trạng thái đơn, trang chi tiết đơn đang mở hiện trạng thái mới trong vòng 10 giây; khi tab ẩn, không có yêu cầu làm mới nào được gửi; khi đơn ở trạng thái cuối, không còn yêu cầu làm mới theo chu kỳ.
- **SC-005**: Mỗi trang trong tính năng (trang chủ, tìm kiếm hai tab, chi tiết quán, giỏ, đặt hàng, đơn của tôi, chi tiết đơn) có ảnh chụp thật ở khoảng 1280px cho cả bốn trạng thái (đang tải, rỗng, lỗi, có dữ liệu) cùng các ca biên: quán tạm nghỉ, món hết, tên dài, hộp thoại đổi quán, hộp thoại giá đổi, hộp thoại hủy đơn, đơn đã hủy; ảnh được xem từng tấm và sinh viên duyệt.
- **SC-006**: Ở khoảng 1280px không trang nào có cuộn ngang; chữ nội dung không nhỏ hơn 14px, chữ phụ không nhỏ hơn 12px; mỗi màn hình có đúng một hành động chính nổi bật.
- **SC-007**: Mọi lỗi nghiệp vụ trong hợp đồng giỏ và đơn mà khách có thể gặp đều có câu tiếng Việt riêng nói rõ chuyện gì xảy ra và làm gì tiếp; không có trường hợp nào chỉ hiện câu chung chung khi lỗi đã biết mã.
- **SC-008**: Khách chưa đăng nhập bấm "Thêm" ở trang quán hoặc mở trang cần đăng nhập, sau khi đăng nhập quay về đúng trang trước đó trong 100% lần thử.
- **SC-009**: Bộ kiểm thử và bản build hiện có của giao diện vẫn chạy xanh; phần logic mới của tính năng (chọn khóa chống trùng, ánh xạ lỗi sang câu tiếng Việt, kiểm tra biểu mẫu, quyết định làm mới định kỳ, đọc và ghi bộ lọc trên địa chỉ trang) có kiểm thử tự động.

## Assumptions

- **Backend đã sẵn sàng và không đổi:** các đường công khai của 006 và 007 (danh sách quán, tìm món, chi tiết quán, thực đơn, loại hình, ảnh món, logo, ảnh bìa) và các đường giỏ, đơn của 008 đã chạy; hợp đồng ở `specs/` là nguồn chuẩn. Nếu khi làm phát hiện hợp đồng thiếu thứ giao diện cần thì dừng và hỏi, không sửa backend.
- **Dữ liệu mẫu thật:** các quán và món đã nạp trong database dev qua `scripts/seed-sample-data.ps1` (11 quán công khai (quán mẫu thứ 12 chờ duyệt nên khách không thấy); có quán tạm ngưng, món hết, tên rất dài, món không danh mục; một số quán có logo và ảnh món). Mã quán thật đổi sau mỗi lần seed lại nên không dùng số thứ tự quán mẫu ("quán mẫu số N") làm mã trong địa chỉ `/quan/:id`. Đơn ở các trạng thái sau "Chờ quán xác nhận" tạo bằng API của chủ quán (chưa có giao diện quán); plan chọn cách (script hoặc lệnh tay). Hiện chưa có lượt đánh giá nào nên thẻ quán đa số hiện "Chưa có đánh giá".
- **Ảnh món trong thực đơn:** thực đơn và kết quả tìm món không có cờ "có ảnh", nên giao diện thử tải ảnh món theo mã món và dùng khung trung tính khi không có (đường ảnh món trả lỗi không tìm thấy). Giỏ và chi tiết đơn có sẵn đường ảnh hoặc không có.
- **Thứ tự quán, món, đơn** do server quyết; giao diện chỉ hiển thị đúng thứ tự đó.
- **Kích thước trang** của danh sách (ví dụ 12 quán mỗi trang cho lưới 4 cột, 10 đơn mỗi trang) do plan chốt trong giới hạn hợp đồng (1–100).
- **Sau khi đăng nhập từ nút "Thêm"**, món không tự thêm vào giỏ; khách bấm lại. Lý do: tránh thêm món ngoài ý muốn khi giá hay tình trạng đã đổi.
- **Tab Món** của trang tìm kiếm chỉ để dẫn tới trang quán; thêm món luôn đi qua trang quán.
- **Quyết định chỉ làm máy tính** được ghi thành một ghi chú ở mục 0 của `docs/frontend-quy-luat-giao-dien.md` trong Phase đầu của implement để sinh viên duyệt; responsive điện thoại làm sau nếu còn thời gian và ghi vào hạn chế (Chương 6).
- **Màn hình đơn của quán** (thuộc 009 theo `docs/cat-giam-pham-vi.md` mục 6A) **không** nằm trong spec này; làm sau bằng prompt trực tiếp khi giao diện khách xong.

### Điều kiện cho plan (ghi lại, không tự quyết ở spec)

1. **Vị trí trang chủ:** trang chủ hiện nằm trong thư mục tính năng xác thực; plan quyết định chuyển sang tính năng duyệt quán thế nào (giữ đường `/`, không làm vỡ kiểm thử hiện có).
2. **Quay lại sau đăng nhập:** plan quyết định cách đưa khách chưa đăng nhập về đúng trang (gồm trang quán sau khi bấm "Thêm" và các trang cần đăng nhập mới), dựa trên những gì tính năng 003 đã có (cơ chế "trang trước đó" của trang đăng nhập, bảo vệ đường theo vai trò); bảng đường dẫn giao diện của 003 phải được cập nhật thêm các đường mới.
3. **Biết vai trò khách hàng:** plan quyết định cách giao diện biết người dùng có vai trò khách hàng để hiện biểu tượng giỏ, "Đơn của tôi" và khung giỏ, dựa trên bản chụp phiên đăng nhập sẵn có.
4. **Ngưỡng tách:** nếu `tasks.md` vượt khoảng 80 task thì tách tại ranh P1 và P2 theo `docs/cat-giam-pham-vi.md` mục 6A nguyên tắc 4; quyết ở bước tasks, trước khi implement.
5. **Ghi chú ảnh tham chiếu:** `docs/tham-chieu/ghi-chu.md` (mô tả tám ảnh bằng lời để sinh viên sửa, theo mục 11.2 của quy luật giao diện) viết ở Phase đầu của implement, **không** viết ở bước specify.
6. **Nhãn còn thiếu ở nguồn chuẩn nhãn** (ví dụ trạng thái mở cửa của quán, trạng thái thanh toán "chưa thanh toán" của đơn): plan liệt kê và thêm vào nguồn chuẩn, không đặt tại chỗ.

### Câu hỏi để một vòng `/speckit-clarify`

1. ~~Trang đặt hàng có nhớ thông tin người nhận và địa chỉ của lần đặt trước không (Acceptance US2-17).~~ Đã chốt: không nhớ (Clarifications, session `/speckit-clarify`).
2. ~~Kiểu phân trang: số trang hay "Tải thêm" (FR-009).~~ Đã chốt: nút số trang (Clarifications, session `/speckit-clarify`).
