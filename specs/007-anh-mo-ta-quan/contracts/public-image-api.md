# Hợp đồng đường ảnh công khai của quán (tính năng 007)

Hai đường `GET` không cần đăng nhập, theo mẫu `GET /dishes/{id}/image` của 005 (chế độ công khai). Qua Gateway: `/api/restaurant-service/restaurants/{id}/logo` và `/api/restaurant-service/restaurants/{id}/cover`. Lý do: D69, D70 ở [../research.md](../research.md).

## 1. Đường

| Đường | Việc |
|-------|------|
| `GET /restaurants/{id}/logo` | logo của quán |
| `GET /restaurants/{id}/cover` | ảnh bìa của quán |

- `{id}`: chỉ chữ số, vừa 64 bit (`007` là `7`). Ở Gateway mẫu là `{id:[0-9]+}`; mã không phải số không khớp mẫu công khai nên nhận `401` khi chưa đăng nhập (như 006).
- `HEAD` đi cùng `GET` (không thân). Phương thức khác: `405 METHOD_NOT_ALLOWED`.
- Không có tham số truy vấn; tham số lạ bị bỏ qua.

## 2. Điều kiện trả ảnh

Trả `200` **chỉ khi** quán tồn tại, `approval_status = 'APPROVED'` và cột ảnh tương ứng khác `NULL`. Mọi trường hợp khác trả **cùng một phản hồi**:

```json
{ "code": "RESTAURANT_NOT_FOUND", "message": "Không tìm thấy ảnh quán", "timestamp": "…", "traceId": "…" }
```

(`404`). Gồm: quán không tồn tại; `PENDING`; `REJECTED`; quán `APPROVED` chưa có ảnh đó; mã quá lớn hoặc không phải số tới được service. Không thể suy ra từ phản hồi liệu quán có tồn tại hay đang ở trạng thái nào (FR-012). Quán tạm ngưng nhận đơn (`PAUSED`) **vẫn** trả ảnh.

Điều kiện kiểm **trước** so `ETag`: quán ẩn không bao giờ nhận `304`.

## 3. Phản hồi thành công

| Mục | Giá trị |
|-----|---------|
| Trạng thái | `200` |
| `Content-Type` | `image/jpeg` hoặc `image/png` theo **nội dung thật** của tệp |
| `Cache-Control` | `public, max-age=60` |
| `ETag` | `"<khóa tệp>"` (đổi mỗi lần thay ảnh) |
| `Content-Disposition` | `inline` |
| `X-Content-Type-Options` | `nosniff` |
| `Content-Security-Policy` | `default-src 'none'; sandbox` |
| `Content-Length` | kích thước tệp |

`If-None-Match` khớp `ETag` (kể cả danh sách giá trị và `*` theo `DishImageService.matches`) → `304`, không thân, vẫn có `ETag` và `Cache-Control`.

Tệp có trong database nhưng mất khỏi kho → `500 IMAGE_FILE_MISSING` ("Không đọc được ảnh quán"); log ghi mã quán, **không** ghi khóa tệp.

## 4. Hiệu lực sau khi đổi ảnh

Ảnh thay hoặc xóa có hiệu lực **ngay ở service** (không đệm Redis cho ảnh). Trình duyệt hoặc CDN có thể giữ bản cũ tối đa 60 giây (`max-age=60`); sau đó `ETag` mới tải bản mới. Đây là hành vi chấp nhận của FR-011 và Story 3 kịch bản 8. Giao diện nên ghép đường ảnh từ `id` và chỉ tải khi `hasLogo` hoặc `hasCover` là `true` (P1, P3 ở [public-api-delta.md](public-api-delta.md)).

## 5. Gateway

Không `RequestRateLimiter` (như ảnh món); vẫn `RequestSize` 1MB mặc định; không đòi token, token sai hoặc hết hạn vẫn `200`; `X-User-Id`, `X-User-Roles` giả bị xóa. Chi tiết ở [gateway-delta.md](gateway-delta.md).

## 6. Bảng lỗi

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 401 | `UNAUTHENTICATED` | chỉ từ Gateway: `{id}` không phải số, không token |
| 404 | `RESTAURANT_NOT_FOUND` | mục 2 |
| 405 | `METHOD_NOT_ALLOWED` | phương thức khác |
| 500 | `IMAGE_FILE_MISSING` | tệp mất khỏi kho |
| 500 | `INTERNAL_ERROR` | lỗi không dự kiến |

Không có `429` (không giới hạn tần suất), không có `403`.
