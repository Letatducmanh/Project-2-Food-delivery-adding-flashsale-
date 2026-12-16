# Ghi chú ảnh tham chiếu – tính năng 009 (đã duyệt 2026-12-08)

Tám ảnh trong `docs/tham-chieu/009-khach/` **chỉ là tham chiếu bố cục và cảm giác**, không phải đặc tả. Khi ảnh khác spec thì theo `specs/009-giao-dien-dat-hang-cod/spec.md`. Không chép hình ảnh, logo, chữ hay ảnh món trong ảnh. Mọi ảnh vẽ ở bề rộng khoảng 1280px (quyết định chỉ làm máy tính, ghi chú mục 0 của `docs/frontend-quy-luat-giao-dien.md`).

Ghi theo quy luật mục 11.2: mật độ thẻ, thứ bậc cỡ chữ, vị trí nút chính, cách chia nhóm.

## Điểm chung của cả tám ảnh

- Khung trang: thanh trên nền trắng có viền dưới mảnh; nội dung giữa trang rộng khoảng 1000–1100px, nền xám rất nhạt; chân trang một dòng chữ phụ.
- Thanh trên: logo bên trái; bên phải "Đơn của tôi" (chữ thường, đổi màu cam khi đang ở khu đơn), biểu tượng giỏ có huy hiệu số đỏ nhỏ, chữ cái đầu tên trong vòng tròn và tên người dùng.
- Khối nội dung là thẻ trắng bo góc nhỏ, viền xám mảnh, gần như không đổ bóng. Khoảng cách giữa các thẻ đều, khoảng 16–24px.
- Thứ bậc chữ: tiêu đề trang lớn đậm (khoảng 28–32px); tiêu đề khối vừa (khoảng 18px) đậm; tên quán, tên món đậm cỡ thường; chữ phụ (loại hình, mô tả, mốc giờ) nhỏ màu xám.
- Màu cam đỏ chỉ dùng cho: nút chính, chip hoặc tab đang chọn, liên kết hành động ("Xóa bộ lọc", "Sửa giỏ hàng"), số trang đang xem. Phần còn lại trung tính.
- Mỗi màn hình có đúng một nút chính nền cam đỏ; nút phụ là nút viền.
- Giá tiền đậm, căn phải trong danh sách món.

## 01 – Trang chủ

- Phần đầu là một thẻ lớn: tiêu đề "Hôm nay bạn muốn ăn gì?" rất lớn, một dòng giới thiệu xám, ô tìm kiếm rộng khoảng nửa thẻ kèm nút "Tìm kiếm" cam đỏ ngay bên phải. Bên phải thẻ có ba ảnh món trang trí (spec bỏ, xem bảng dưới).
- Khối "Loại hình": tiêu đề vừa; 12 chip xếp lưới 6 cột × 2 hàng, mỗi chip có biểu tượng nét mảnh bên trái và tên loại hình, nền trắng viền xám, cao khoảng 40px.
- Tiêu đề danh sách "Quán trên DishDy · 12 quán" bên trái; chú thích thứ tự sắp xếp nhỏ màu xám căn phải cùng hàng.
- Lưới 4 cột thẻ quán, 3 hàng. Mỗi thẻ: ảnh phía trên tỉ lệ khoảng 16:9; dưới là tên quán đậm một dòng, huy hiệu "Đang mở" (xanh nhạt) hoặc "Tạm nghỉ" (xám) căn phải cùng hàng tên; dòng loại hình xám; dòng sao + điểm (lượt) · phí giao. Mật độ vừa, chữ trong thẻ nhỏ (khoảng 12–14px).
- Không có nút chính nào khác ngoài "Tìm kiếm".

## 02 – Kết quả tìm kiếm

- Ô tìm kiếm chuyển lên giữa thanh trên, có nút xóa (×) và nút "Tìm kiếm" cam đỏ.
- Tiêu đề lớn `Kết quả cho "phở"`, dưới là dòng xám "23 quán · 41 món".
- Bố cục 2 cột: bên trái thẻ "Bộ lọc" rộng khoảng 200–260px (tiêu đề "Bộ lọc" và liên kết cam "Xóa bộ lọc" cùng hàng; nhóm "Loại hình" là danh sách nút tròn; nhóm "Khoảng giá món" hai ô số nối bằng gạch ngang, chú thích nhỏ xám; nút "Áp dụng" cam đỏ rộng hết thẻ). Bên phải là hai tab "Quán (23)", "Món (41)", tab đang chọn chữ cam có gạch chân cam.
- Lưới 3 cột thẻ quán, cùng mẫu thẻ ảnh 01 nhưng huy hiệu trạng thái nằm ở dòng cuối, căn phải.
- Phân trang giữa dưới lưới: mũi tên trái (khóa, xám), ô số 1 nền cam chữ trắng, ô số 2 viền xám, mũi tên phải.

## 03 – Chi tiết quán

- Thẻ phần đầu rộng hết nội dung: ảnh bìa ngang thấp (khoảng 130px) ở trên; dưới là logo vuông khoảng 72px bo góc bên trái, cạnh đó tên quán lớn đậm + huy hiệu "Đang mở", dòng loại hình xám, dòng sao · phí giao · địa chỉ, rồi một dòng mô tả.
- Bố cục 3 cột: cột trái hẹp (khoảng 180px) là danh sách danh mục "{tên} ({số})", mục đang xem nền cam rất nhạt có vạch cam bên trái; cột giữa rộng là thực đơn; cột phải (khoảng 210px) là thẻ "Giỏ hàng".
- Thực đơn: tiêu đề danh mục đậm; mỗi món một hàng gồm ảnh vuông nhỏ khoảng 32px, tên đậm, mô tả một dòng xám nhỏ, giá đậm căn phải, nút viền nhỏ "+ Thêm". Món hết: cả hàng mờ, thay nút bằng huy hiệu xám "Hết món". Danh mục cách nhau bằng đường kẻ mảnh.
- Thẻ "Giỏ hàng": tên quán · số món xám; mỗi dòng tên + thành tiền đậm, ghi chú nhỏ xám, bộ tăng giảm số lượng nhỏ; ba dòng Tạm tính, Phí giao, Tổng cộng (đậm, lớn hơn); nút chính "Xem giỏ hàng" rộng hết thẻ ở đáy.
- Nút chính duy nhất của màn hình là "Xem giỏ hàng"; nút "Thêm" là nút viền.

## 04 – Hộp thoại thêm món

- Nền trang tối mờ phía sau; hộp thoại giữa màn hình rộng khoảng 380px, tiêu đề "Thêm vào giỏ" và nút đóng × trên cùng, đường kẻ dưới tiêu đề.
- Khối món: ảnh vuông khoảng 80px bên trái; bên phải tên đậm, mô tả xám, giá đậm.
- "Ghi chú cho quán (không bắt buộc)" là nhãn đậm nhỏ, ô nhập nhiều dòng, bộ đếm ký tự xám nhỏ căn phải dưới ô.
- "Số lượng" bên trái, bộ tăng giảm bên phải cùng hàng.
- Đáy hộp thoại: nút viền "Hủy" và nút chính "Thêm vào giỏ" chia đôi bề ngang.

## 05 – Giỏ hàng

- Thanh bước trên cùng giữa trang: "1 Giỏ hàng" (số trong vòng tròn cam, chữ cam) → mũi tên → "2 Đặt hàng" (xám).
- Bố cục 2 cột: trái là thẻ "Giỏ hàng của bạn" (tiêu đề + liên kết cam "Xóa giỏ hàng" cùng hàng; dòng tên quán + huy hiệu trạng thái + "Phí giao" căn phải; mỗi dòng món gồm ảnh khoảng 72px, tên đậm, "{giá} / phần" xám, ghi chú hoặc liên kết cam "Thêm ghi chú" có biểu tượng bút, bộ tăng giảm cỡ vừa, thành tiền đậm căn phải; cuối thẻ liên kết cam "+ Thêm món khác từ quán này"). Phải là thẻ "Tóm tắt đơn hàng" hẹp hơn (khoảng 300px): Tạm tính (n món), Phí giao, đường kẻ, Tổng cộng lớn đậm, nút chính "Tiến hành đặt hàng" rộng hết thẻ, câu nhỏ xám giải thích giá được kiểm lại.
- Các dòng món cách nhau bằng đường kẻ mảnh, mỗi dòng cao khoảng 100px.

## 06 – Đặt hàng

- Thanh bước: "✓ Giỏ hàng" (đã xong, dấu tích xám) → "2 Đặt hàng" (cam).
- Bố cục 2 cột: trái gồm ba thẻ chồng nhau — "Thông tin nhận hàng" (nhãn nhỏ trên từng ô; "Phường / Xã" và "Tỉnh / Thành phố" nằm cùng hàng; ô ghi chú nhiều dòng có bộ đếm `n/255`), "Phương thức thanh toán" (một lựa chọn duy nhất có nút tròn đã chọn, khung viền cam nền cam rất nhạt, dòng phụ "Trả tiền mặt cho người giao hàng"), "Đơn hàng · {tên quán}" (liên kết cam "Sửa giỏ hàng"; mỗi dòng "{số} × {tên}", ghi chú nhỏ, thành tiền đậm căn phải). Phải là thẻ "Tóm tắt đơn hàng" có nút chính "Đặt hàng · 180.000đ", câu nhỏ "Bạn có thể hủy đơn khi quán chưa xác nhận", liên kết cam "Quay lại giỏ hàng".

## 07 – Đơn của tôi

- Tiêu đề trang lớn "Đơn của tôi".
- Hàng chip lọc: "Tất cả" (nền cam chữ trắng khi chọn) rồi sáu chip trạng thái viền xám, bo tròn hẳn.
- Danh sách thẻ đơn rộng hết nội dung, mỗi thẻ một hàng: ảnh món nhỏ bên trái (spec bỏ), tên quán đậm, dòng xám "{mã đơn} · {ngày giờ} · {n} món", hàng dưới huy hiệu trạng thái + tổng tiền đậm; nút viền "Xem chi tiết ›" căn phải giữa thẻ.
- Phân trang giữa dưới danh sách như ảnh 02.

## 08 – Chi tiết đơn

- Đường dẫn nhỏ "Đơn của tôi › {mã đơn}"; tiêu đề lớn "Đơn {mã}" + huy hiệu trạng thái cùng hàng; dòng xám "{tên quán} · Đặt lúc {giờ}, {ngày}".
- Thẻ "Trạng thái đơn" rộng hết: góc phải "Tự cập nhật mỗi 5 giây" kèm biểu tượng làm mới; tiến trình năm bước ngang (vòng tròn nối bằng đường kẻ, bước hiện tại vòng vàng đậm và chữ đậm, giờ `HH:mm` dưới bước đã qua); dưới bước hiện tại là nhãn nhỏ nền vàng nhạt "Quán còn mm:ss để xác nhận"; đường kẻ; câu giải thích quyền hủy bên trái và nút viền đỏ "Hủy đơn" bên phải.
- Hai thẻ cạnh nhau: "Giao tới" (người nhận · số điện thoại, địa chỉ, ghi chú giao hàng xám) và "Món đã đặt" (dòng "{số} × {tên}" + ghi chú nhỏ + thành tiền; Tạm tính, Phí giao; Tổng cộng lớn đậm; dòng xám "Thanh toán khi nhận hàng (COD) · Chưa thanh toán").
- Màn hình này không có nút nền cam; hành động duy nhất là "Hủy đơn" dạng viền đỏ.

## Khác với ảnh tham chiếu (có chủ đích) – chép từ spec.md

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

---

# 012 – thanh toán (ảnh tham chiếu ở `docs/tham-chieu/012-thanh-toan/`, chờ sinh viên duyệt)

Chín ảnh 1152×864 do sinh viên tạo bằng công cụ sinh ảnh, dùng cho `specs/012-giao-dien-thanh-toan/`. **Chỉ tham chiếu bố cục và cảm giác, không phải đặc tả.** Chữ, mã đơn (`DD-28491-03` trong ảnh; thật là `DH` + ngày + bốn chữ số), tên quán, số tiền, đường dẫn trình duyệt và giờ trong ảnh đều là minh họa. Khi lệch với hợp đồng, mã thật, `docs/frontend-quy-luat-giao-dien.md` và `frontend/src/lib/status.ts` thì theo mã và tài liệu. Chỉ web máy tính khoảng 1280px; không có ảnh 390px.

## Điểm chung của chín ảnh

- Thanh đầu giống 009 ở logo, "Đơn của tôi", giỏ hàng, tài khoản; có thể có ô tìm kiếm hay chuông ở vài ảnh, **không làm** (giữ thanh đầu của 009: tìm kiếm chỉ ở trang không phải trang chủ, không chuông).
- Màu chủ đạo cam của DishDy, nền sáng, thẻ bo góc nhẹ có viền mảnh; huy hiệu trạng thái nhỏ, bo tròn; mỗi màn hình có một hành động chính nổi bật. Màu và cỡ chữ thật theo `frontend/src/styles/theme.css`, không lấy từ ảnh.
- Ngôn ngữ nhẹ nhàng, ngắn, tiếng Việt, đơn vị tiền `132.000₫`.

## Ghi chú từng ảnh

| Ảnh | Màn hình | Thuộc | Dùng làm gì | Chỗ lệch với hệ thống |
|---|---|---|---|---|
| 01 | Trang đặt hàng chọn VNPay | US1 | Hai ô lựa chọn COD và VNPay; ô VNPay chọn có viền cam và mô tả ngắn; nút chính "Thanh toán qua VNPay · tổng" | Mô tả "trong 10 phút" viết cứng (số phút là cấu hình, không viết cứng); dòng "Phí giao hàng (1.2 km)" và "Khuyến mãi" không có trong hệ thống; thông tin giao hàng ở ảnh là bản tóm tắt chỉ đọc, thật là biểu mẫu nhập như 009; ảnh để VNPay chọn sẵn, thật là COD chọn sẵn |
| 02 | Trang cổng thanh toán giả lập (Mock) | US1 | Thẻ giữa trang, biểu ngữ "Chế độ thử nghiệm, không trừ tiền thật", bảng mã đơn và số tiền, hai nút "Thanh toán thất bại" (phụ) và "Thanh toán thành công" (chính), chú thích chỉ dùng ở môi trường thử nghiệm | Đường dẫn trong ảnh chỉ minh họa; dòng "Quán" và "Thời gian còn lại" không có trong liên kết thanh toán (không lấy giờ máy khách); trang này chỉ có khi Q1 chọn làm và `PAYMENT_PROVIDER=mock` |
| 03 | Trang kết quả đang xác nhận | US1 | Vòng quay, "Đang xác nhận thanh toán", mã đơn, số tiền, nút phụ "Xem đơn của tôi" | Màu vòng quay xanh dương: theo màu của `theme.css`; câu "Vui lòng không đóng trang này" không cần (đóng trang không làm mất đơn); đường dẫn cố định là `/thanh-toan/ket-qua` |
| 04 | Trang kết quả thành công | US1 | Dấu tích xanh, "Thanh toán thành công", bảng mã đơn, quán, số tiền, thời gian thanh toán, trạng thái "Chờ quán xác nhận"; nút chính "Xem đơn hàng", liên kết "Về trang chủ" | Tên quán và trạng thái đơn không có trong trả lời của payment-service: Q8 quyết có đọc thêm đơn không; thời gian theo `dd/MM/yyyy HH:mm` |
| 05 | Trang kết quả thất bại | US1 | Dấu X đỏ, "Thanh toán không thành công", bảng mã đơn, số tiền, trạng thái "Đã hủy", lý do "Thanh toán thất bại"; nút chính "Về trang chủ", nút phụ "Xem đơn hàng" | **Câu "đặt lại từ giỏ hàng" sai** (giỏ bị xóa ngay khi đặt đơn): bỏ; không có nút thanh toán lại (ĐM-02) |
| 06 | Đơn của tôi, có đơn chờ thanh toán | US2 | Hàng đơn chờ thanh toán nổi bật bằng viền cam; "Còn 08:45 để thanh toán"; nút "Hủy đơn" và "Thanh toán" | Các chip lọc trong ảnh (Chờ thanh toán, Đang xử lý, Hoàn tất, Đã hủy) chỉ là gợi ý; bộ chip thật theo Q5 vì API lọc một trạng thái mỗi lần; dòng tóm tắt tên món không có (danh sách chỉ có "{n} món"); đường dẫn trang trong ảnh không làm |
| 07 | Chi tiết đơn chờ thanh toán | US2 | Huy hiệu "Chờ thanh toán", đồng hồ đếm ngược lớn kèm câu đơn sẽ tự hủy khi hết giờ, nút "Hủy đơn" và nút chính "Thanh toán 132.000₫", dòng "VNPay · Chưa thanh toán" | Tiến trình dọc ở ảnh: thật là tiến trình ngang trong thẻ "Trạng thái đơn" của 009, thêm bước "Chờ thanh toán" và "Đã thanh toán"; chữ "Đột đơn" là lỗi chính tả (đúng "Đặt đơn", nhãn thật theo `status.ts`); "Thông tin quán" có địa chỉ quán và dòng "Khuyến mãi" không có dữ liệu |
| 08 | Chi tiết đơn đã hủy, đang hoàn tiền | US3 | Thẻ lý do hủy ("Quán đã từ chối đơn"); thẻ "Hoàn tiền" với huy hiệu "Đang hoàn tiền", số tiền; mốc "Đã thanh toán" trong tiến trình | Câu "việc này thường mất vài phút" không được hứa; lý do hủy theo nhãn thật của `status.ts` |
| 09 | Chi tiết đơn, chưa hoàn được | US3 | Thẻ "Hoàn tiền" huy hiệu đỏ "Chưa hoàn được", lời nhắn cần người xử lý | **Liên kết "Liên hệ hỗ trợ" và nhắc "bộ phận hỗ trợ" phải bỏ** (hệ thống chưa có kênh hỗ trợ; chỉ chữ, nhắc giữ mã đơn, Q7); mốc "Đã thanh toán 16/12/2026" lớn hơn ngày đặt 15/12: ngày trong ảnh sai logic, giờ thật lấy từ server |

## Trạng thái không có ảnh (thiết kế theo bốn trạng thái mỗi trang và cùng phong cách)

- Trang đặt hàng: đang chuẩn bị liên kết thanh toán; lỗi lấy liên kết (đơn đã tạo, có "Thử lại" và liên kết tới đơn); các lỗi theo mã `PAYMENT_*`.
- Trang kết quả: hết hạn thanh toán; chờ quá giới hạn (nút "Kiểm tra lại"); không xác định được đơn; lỗi tải; không tìm thấy.
- Đơn của tôi và chi tiết: đơn quá hạn thanh toán (ẩn nút "Thanh toán", đơn sắp tự hủy); hộp thoại hủy đơn chờ thanh toán; đơn bị hủy do thanh toán thất bại hoặc quá hạn (chưa bị trừ tiền); đơn thanh toán đến muộn.
- Khối hoàn tiền: trạng thái "Đã hoàn tiền" (ảnh chỉ có "Đang hoàn tiền" và "Chưa hoàn được"); lỗi tải phần hoàn tiền.

## Khác với ảnh tham chiếu (tóm tắt, bảng đầy đủ ở spec 012)

| Ảnh | Trong ảnh | Trong hệ thống | Lý do |
|---|---|---|---|
| 01 | "trong 10 phút", dòng phí theo khoảng cách, khuyến mãi | Không nêu số phút; chỉ Tạm tính, Phí giao, Tổng cộng từ server | Số phút là cấu hình; không có khoảng cách và mã giảm giá |
| 02 | "Quán ăn", "Thời gian còn lại" trên trang Mock | Chỉ mã đơn, số tiền | Liên kết không chứa tên quán; không dùng giờ máy khách |
| 04, 05 | Dòng "Quán" và "Trạng thái" | Tùy Q8 | payment-service không trả hai trường này |
| 05 | "đặt lại từ giỏ hàng" | Bỏ | Giỏ đã xóa; ĐM-02 |
| 06 | Tóm tắt tên món; chip nhóm | "{n} món"; chip theo Q5 | Danh sách đơn không có tên món; API không có nhóm trạng thái |
| 07 | Tiến trình dọc, địa chỉ quán, "Đột đơn" | Tiến trình ngang của 009, không địa chỉ quán, "Đặt đơn" | Giữ cấu trúc 009; dữ liệu không có; lỗi chính tả |
| 08, 09 | "thường mất vài phút", "Liên hệ hỗ trợ" | Không hứa thời gian, không liên kết hỗ trợ | Không có cơ sở; không có kênh hỗ trợ |
