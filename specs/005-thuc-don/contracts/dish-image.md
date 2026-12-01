# Hợp đồng ảnh món (tính năng 005)

Ảnh món là tệp **JPEG hoặc PNG** được nhận khi thêm món (`POST /restaurants/me/dishes`, bắt buộc) và khi sửa món (`PUT /restaurants/me/dishes/{dishId}`, tùy chọn). Hợp đồng này mô tả cách **phục vụ** ảnh (FR-037) và quy tắc tệp. Phản hồi của các đường tải ảnh là byte của ảnh, không phải JSON.

## 1. Ba đường phục vụ ảnh

| Đường | Ai gọi | Ở Gateway | Món nào xem được |
|-------|--------|-----------|------------------|
| `GET /api/restaurant-service/dishes/{dishId}/image` | **Ai cũng được, không cần đăng nhập** (trang khách ở 006) | **công khai**, route riêng không giới hạn tần suất (`gateway-delta.md`) | Chỉ món **`APPROVED` và chưa xóa mềm** |
| `GET /api/restaurant-service/restaurants/me/dishes/{dishId}/image` | `MERCHANT` sở hữu món | cần đăng nhập (luật `/restaurants/me/**`) | Mọi món chưa xóa mềm của quán mình, mọi trạng thái |
| `GET /api/restaurant-service/admin/dishes/{dishId}/image` | `ADMIN` | cần đăng nhập (luật `/admin/**`) | Mọi món chưa xóa mềm, mọi trạng thái |

- Đường công khai: món không `APPROVED` (chờ duyệt, bị từ chối, đã bị gỡ), món đã xóa mềm, món không tồn tại đều cho **cùng một phản hồi** `404 DISH_NOT_FOUND`, không lộ khác biệt (FR-037a). `{dishId}` **không phải số**: qua Gateway đường này không khớp mẫu công khai (`[0-9]+`) nên là đường cần đăng nhập, không token hoặc token sai nhận `401 UNAUTHENTICATED`; có token hợp lệ (hoặc gọi thẳng service) thì service trả cùng `404 DISH_NOT_FOUND`. Món vừa duyệt thì ảnh công khai xem được ngay; món vừa bị gỡ, bị sửa (về `PENDING`) hoặc bị xóa thì `404` ở lần hỏi sau (xem bộ nhớ đệm, mục 3).
- Đường của chủ quán: món của quán khác, đã xóa mềm hoặc không tồn tại → `404 DISH_NOT_FOUND` (FR-003). Đường của Admin: món đã xóa mềm hoặc không tồn tại → `404 DISH_NOT_FOUND`.
- Đường của chủ quán chịu các điều kiện chung của `menu-api.md` (chưa nộp hồ sơ → `404 RESTAURANT_NOT_FOUND`; quán chưa duyệt → `409 RESTAURANT_STATE_INVALID`; tạm ngưng nhận đơn vẫn xem được). Đường của Admin không đòi gì về trạng thái quán.
- Phương thức khác `GET` (và `HEAD`) → `405 METHOD_NOT_ALLOWED`; riêng đường công khai, Gateway cho `POST` đi qua không cần token (chuỗi công khai khớp mọi phương thức) nhưng service trả `405`.
- `HEAD` tới đường công khai không khớp route ảnh (route chỉ nhận `GET`) nên đi route chung và **chịu giới hạn tần suất** (kiểm qua Gateway ngày 2026-12-01: phản hồi `HEAD` có header `X-RateLimit-Remaining`, phản hồi `GET` không có).

## 2. Phản hồi thành công

`200` với byte của ảnh và các header:

| Header | Đường công khai | Đường có đăng nhập (chủ quán, Admin) |
|--------|-----------------|--------------------------------------|
| `Content-Type` | `image/jpeg` hoặc `image/png` (loại đã xác định khi lưu, suy từ đuôi khóa tệp, không từ tên người dùng đặt) | như bên trái |
| `Content-Disposition` | `inline` | `inline` |
| `X-Content-Type-Options` | `nosniff` | `nosniff` |
| `Content-Security-Policy` | `default-src 'none'; sandbox` | như bên trái |
| `Cache-Control` | `public, max-age=60` | `private, no-cache` |
| `ETag` | `"<khóa tệp>"` (ví dụ `"6f1c...e2.jpg"`), mạnh vì khóa đổi mỗi khi ảnh đổi | như bên trái |

- `inline` (khác `attachment` của giấy tờ ở 004): ảnh phải hiển thị trong thẻ `img`; loại bị giới hạn ở JPEG và PNG và có `nosniff` nên không bị trình duyệt hiểu thành loại khác.
- `If-None-Match` khớp `ETag` **và** món còn đủ điều kiện (đường công khai: còn `APPROVED`, chưa xóa) → `304 Not Modified` không thân. Món không còn đủ điều kiện thì `404`, **không bao giờ** `304` (kiểm điều kiện trước, so `ETag` sau). Khi `ETag` khớp, service trả `304` mà không mở tệp, kể cả khi tệp đã mất khỏi kho (`500 IMAGE_FILE_MISSING` chỉ xảy ra ở yêu cầu không mang `ETag` khớp).
- Đường dẫn nội bộ của kho tệp và khóa tệp không bao giờ xuất hiện trong thân hay log (khóa chỉ lộ qua `ETag`, là giá trị ngẫu nhiên không tiết lộ đường dẫn).

## 3. Bộ nhớ đệm của trình duyệt (D24 của `research.md`)

- **Đường công khai: `public, max-age=60`.** Trình duyệt giữ ảnh tối đa 60 giây rồi hỏi lại bằng `If-None-Match`; nếu món đã bị gỡ, sửa hoặc xóa trong lúc đó thì nhận `404` (ảnh biến mất sau tối đa 60 giây tính từ lần tải cuối, và không thể thu hồi bản đã cache trước đó nhanh hơn thế). Đây là thời hạn ngắn mà FR-037 đòi.
- **Đường có đăng nhập: `private, no-cache`** (luôn hỏi lại bằng `ETag`, không dùng bộ nhớ đệm dùng chung).
- Khi chủ quán thay ảnh, món về `PENDING` (không còn ảnh công khai); sau khi được duyệt lại ảnh mới có khóa tệp mới nên `ETag` mới, trình duyệt tải lại.

## 4. Ghi chú cho frontend (tính năng sau)

- **Đường có đăng nhập không dùng trực tiếp được với thẻ `img`**: token nằm ở header `Authorization` (không phải cookie) mà thẻ `img` không gửi header. Frontend phải **tải ảnh bằng yêu cầu có token** (Axios `responseType: 'blob'` hoặc `fetch`), tạo URL từ đối tượng Blob (`URL.createObjectURL`) rồi gán cho `img`, và thu hồi URL (`URL.revokeObjectURL`) khi không dùng nữa.
- **Đường công khai dùng được trực tiếp** với `<img src="/api/restaurant-service/dishes/31/image">` (không cần token); chỉ nên dùng cho món đã duyệt (trang khách). Với màn hình quản lý của chủ quán và Admin (có cả món chưa duyệt) dùng đường có đăng nhập.
- Phản hồi `DishView` không chứa URL ảnh: frontend tự ghép từ mã món và tiền tố `/api/restaurant-service` của Gateway.
- Một trang có nhiều ảnh công khai: `GET` tới đường công khai **không bị giới hạn tần suất ở Gateway** (D22 điểm 4, đã duyệt phương án A).

## 5. Quy tắc tệp ảnh

| Quy tắc | Giá trị |
|---------|---------|
| Loại cho phép | JPEG (`FF D8 FF`), PNG (8 byte `89 50 4E 47 0D 0A 1A 0A`) theo **nội dung thật**. `Content-Type` người gửi khai báo chỉ được so với nội dung thật và mâu thuẫn thì từ chối (rỗng hoặc `application/octet-stream` coi như không khai báo). Đuôi tệp và tên tệp người gửi **bị bỏ qua hoàn toàn**. PDF (được `FileTypeDetector` nhận ra ở 004) **bị từ chối** ở đường ảnh |
| Dung lượng | 1 byte đến **5 MiB** (5 242 880 byte); rỗng → `400` tại `image`; quá → `413 PAYLOAD_TOO_LARGE` tại `image` |
| Tên lưu | `<UUID>.<jpg\|png>` do hệ thống sinh, đuôi suy từ loại nội dung đã xác định; tên gốc không lưu |
| Nơi lưu | Thư mục `app.dish-images.dir` (`./data/restaurant-images`; Docker `/data/restaurant-images`, volume `restaurant_images`), tách khỏi kho giấy tờ của 004 |
| Cột `dishes.image_url` | Giữ khóa tương đối, không đường dẫn tuyệt đối |
| Thứ tự ghi | Kiểm hợp lệ → ghi `<UUID>.part` rồi đổi tên nguyên tử → giao dịch DB; lỗi hoặc rollback xóa tệp **mới**; sửa món thành công xóa tệp **cũ** sau khi commit (xóa lỗi thì ghi log lỗi, không làm hỏng thao tác) |
| Tệp mất khỏi kho | `500 IMAGE_FILE_MISSING` với thông báo chung "Không đọc được ảnh món"; log ERROR kèm mã món, không kèm đường dẫn; không đổi trạng thái món |
| Hạn chế | Chỉ kiểm đầu tệp (như D1 của 004): tệp có đầu hợp lệ nhưng thân hỏng vẫn qua; không giải mã ảnh, không kiểm kích thước điểm ảnh |

## 6. Lỗi của đường ảnh

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 404 | `DISH_NOT_FOUND` | Mục 1 |
| 405 | `METHOD_NOT_ALLOWED` | Phương thức khác `GET`/`HEAD` |
| 500 | `IMAGE_FILE_MISSING` | Tệp mất khỏi kho |
| 401 / 403 | `UNAUTHENTICATED` / `FORBIDDEN` | Đường có đăng nhập: không token hoặc sai vai trò (do Gateway, service kiểm lại) |

Đường công khai (mã món là chữ số) không có `401`, `403`; `{dishId}` không phải số không khớp mẫu công khai (mục 1).
