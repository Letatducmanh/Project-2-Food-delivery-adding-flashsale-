# Hợp đồng API chủ quán: logo, ảnh bìa, mô tả (tính năng 007)

Mọi đường dưới `/api/restaurant-service/restaurants/me/...` qua Gateway (service thấy `/restaurants/me/...`). Đều đòi vai trò `MERCHANT` (luật `/restaurants/me/**` có sẵn ở Gateway và `RoleInterceptor`). Quán xác định bằng `X-User-Id`; **không có mã quán trong đường dẫn**. Lỗi theo định dạng chung ở `specs/004-nha-hang/contracts/restaurant-api.md` mục 17 (`code`, `message`, `timestamp`, `traceId`, và `errors[]` khi lỗi theo trường). **Không thêm mã lỗi mới.** Lý do từng điểm: D63–D69 ở [../research.md](../research.md).

## 0. Danh sách đường

| # | Đường | Việc | Thân | Thành công |
|---|-------|------|------|------------|
| M1 | `PUT /restaurants/me/logo` | đặt hoặc thay logo | `multipart/form-data`: `version`, `image` | `200` `RestaurantView` |
| M2 | `DELETE /restaurants/me/logo?version=N` | xóa logo | không | `200` `RestaurantView` |
| M3 | `GET /restaurants/me/logo` | xem logo của mình | không | `200` byte ảnh; `304` |
| M4 | `PUT /restaurants/me/cover` | đặt hoặc thay ảnh bìa | như M1 | `200` `RestaurantView` |
| M5 | `DELETE /restaurants/me/cover?version=N` | xóa ảnh bìa | không | `200` `RestaurantView` |
| M6 | `GET /restaurants/me/cover` | xem ảnh bìa của mình | không | `200` byte ảnh; `304` |
| M7 | `PUT /restaurants/me/description` | đặt, sửa, xóa mô tả | JSON `{"version": N, "description": "…"}` | `200` `RestaurantView` |
| (004) | `GET /restaurants/me` | hồ sơ của mình | không | `200` `RestaurantView` **có thêm** ba trường |

Phương thức khác trên các đường này: `405 METHOD_NOT_ALLOWED`.

## 1. `RestaurantView` (phần thêm)

Ba trường **nối ở cuối** bản ghi (sau `documents`); mọi trường cũ giữ nguyên tên, kiểu, ý nghĩa. Bản ghi này cũng là phản hồi của `POST /restaurants/me`, `PUT /restaurants/me`, các đường duyệt của Admin (D75).

| Trường | Kiểu | Ý nghĩa |
|--------|------|---------|
| `description` | chuỗi hoặc `null` | mô tả đã chuẩn hóa; `null` khi chưa có |
| `hasLogo` | boolean | quán có logo |
| `hasCover` | boolean | quán có ảnh bìa |

Không trường nào chứa khóa tệp hay đường dẫn. Ví dụ phần cuối của một phản hồi:

```json
{ "...": "...", "documents": [ ], "description": "Quán phở gia truyền.\nMở cửa từ sáng.", "hasLogo": true, "hasCover": false }
```

## 2. M1, M4 – đặt hoặc thay ảnh

`PUT /restaurants/me/logo` và `PUT /restaurants/me/cover`, `Content-Type: multipart/form-data`.

| Phần | Bắt buộc | Quy tắc |
|------|----------|---------|
| `version` | có | số nguyên không âm, 1–18 chữ số: phiên bản hồ sơ client đang giữ |
| `image` | có, **đúng một phần** | JPEG hoặc PNG theo **nội dung thật**, 1 byte đến 5 MiB (5 242 880 byte); không kiểm điểm ảnh (C1) |

Kiểm loại giống ảnh món (005): chữ ký tệp quyết định; nội dung không phải JPEG, PNG → `400`; `Content-Type` khai báo là `image/jpeg` hay `image/png` nhưng mâu thuẫn với nội dung → `400`; khai báo là `application/octet-stream` hoặc thiếu thì coi như không khai báo; đổi đuôi tên tệp không có tác dụng. Tên tệp gốc không được lưu.

**Thứ tự kiểm** (dừng ở lỗi đầu tiên theo bậc, các lỗi cùng bậc 400 gom lại một phản hồi):

| Bậc | Lỗi | Phản hồi |
|-----|-----|----------|
| 1 | thiếu `X-User-Id` / sai vai trò | `401` / `403` |
| 2 | `version` thiếu hoặc không hợp lệ; thiếu phần `image`; hai phần `image` trở lên | `400 VALIDATION_ERROR`, `errors[]` tại `version` và/hoặc `image` |
| 3 | ảnh quá 5 MiB | `413 PAYLOAD_TOO_LARGE`, `errors[].field = image`, "Ảnh vượt quá 5 MiB" |
| 4 | ảnh rỗng, không phải JPEG/PNG, khai báo mâu thuẫn | `400 VALIDATION_ERROR` tại `image` |
| 5 | chưa có quán | `404 RESTAURANT_NOT_FOUND` ("Bạn chưa nộp hồ sơ nhà hàng") |
| 6 | `version` ≠ phiên bản hiện tại | `409 STALE_VERSION` |
| 7 | hồ sơ `PENDING` | `409 RESTAURANT_LOCKED` |
| 8 | thành công | `200` `RestaurantView` với `version` mới (= cũ + 1), cờ tương ứng `true` |

Thông điệp tại `image` (C3, giống 005): "Thiếu ảnh" (thiếu phần tệp; đây là chuỗi mới, 005 nói "Thiếu ảnh món"), "Ảnh không được rỗng", "Ảnh phải là JPEG hoặc PNG", "Ảnh vượt quá 5 MiB", "Chỉ được gửi một ảnh" (hai phần `image` trở lên, bậc 2; chốt sau việc đo #1: Spring không tự báo lỗi mà lấy một phần). Thân quá `max-request-size` (21 MiB) cấp framework → `413` không có `errors[]` (như 005). Đã qua bậc 3–4 thì ảnh mới đã nằm trong kho; mọi lỗi từ bậc 5 trở đi **xóa ảnh mới** và để nguyên ảnh cũ.

Hiệu ứng khi thành công: khóa tệp mới vào cột; tệp cũ (nếu có) bị xóa **sau commit**; `version` tăng 1; đệm công khai của quán bị làm mất hiệu lực (W18, W20). Thay ảnh bằng đúng byte đang có vẫn là thao tác ghi (khóa tệp mới, `version` tăng).

## 3. M2, M5 – xóa ảnh

`DELETE /restaurants/me/logo?version=N`, `DELETE /restaurants/me/cover?version=N` (D64, **CẦN DUYỆT**).

| Bậc | Lỗi | Phản hồi |
|-----|-----|----------|
| 1 | `401`, `403` | như trên |
| 2 | `version` thiếu, không phải số nguyên không âm vừa 64 bit, hoặc gửi lặp | `400` tại `version` ("Thiếu số phiên bản hoặc không hợp lệ") |
| 3 | chưa có quán | `404` |
| 4 | `version` lệch | `409 STALE_VERSION` |
| 5 | hồ sơ `PENDING` | `409 RESTAURANT_LOCKED` |
| 6 | **ảnh đó chưa có** | `200` `RestaurantView` hiện tại, **không ghi, không tăng `version`, không xóa đệm** (C2) |
| 7 | có ảnh | `200`; cột về `NULL`, tệp bị xóa sau commit, `version` + 1, xóa đệm (W19, W21) |

Xóa ảnh này không đụng ảnh kia (hai ảnh độc lập).

## 4. M3, M6 – xem ảnh của mình

`GET /restaurants/me/logo`, `GET /restaurants/me/cover`; chủ quán xem ở **mọi trạng thái hồ sơ** (kể cả `PENDING`, `REJECTED`).

| Điều kiện | Phản hồi |
|-----------|----------|
| có ảnh | `200`, thân là byte ảnh, `Content-Type: image/jpeg` hoặc `image/png` theo nội dung |
| `If-None-Match` khớp `ETag` | `304`, không thân |
| chưa có quán | `404 RESTAURANT_NOT_FOUND` ("Bạn chưa nộp hồ sơ nhà hàng") |
| có quán, chưa có ảnh đó | `404 RESTAURANT_NOT_FOUND` ("Quán chưa có logo" hoặc "Quán chưa có ảnh bìa") |
| tệp mất khỏi kho | `500 IMAGE_FILE_MISSING` ("Không đọc được ảnh quán") |

Tiêu đề (giống ảnh món chế độ riêng tư của 005): `Cache-Control: private, no-cache`, `ETag: "<khóa tệp>"`, `Content-Disposition: inline`, `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`. `HEAD` đi cùng `GET`.

Giao diện biết quán có ảnh hay không từ `hasLogo`, `hasCover` của `GET /restaurants/me`, nên không cần phân biệt các `404` bằng mã.

## 5. M7 – đặt, sửa, xóa mô tả

`PUT /restaurants/me/description`, `Content-Type: application/json`:

```json
{ "version": 7, "description": "Quán phở gia truyền.\nMở cửa từ sáng." }
```

Chuẩn hóa (D74, theo thứ tự): (1) đổi `\r\n` thành `\n`; (2) còn ký tự điều khiển (nhóm Unicode `Cc`: U+0000–U+001F, U+007F–U+009F) khác `\n`, kể cả tab, `\r` đứng riêng, NUL → `400`; cùng bước, sau nhóm `Cc`: ký tự thay thế (surrogate, U+D800–U+DFFF) đứng riêng, kể cả hai nửa đảo thứ tự → `400` (thêm sau việc đo #3: trình điều khiển JDBC đổi nó thành `?` âm thầm; cặp thay thế hợp lệ như emoji vẫn nhận); (3) cắt khoảng trắng hai đầu; (4) trống → **xóa mô tả** (lưu `NULL`, không lưu chuỗi rỗng); (5) quá **500 ký tự** (đếm code point; xuống dòng tính một ký tự) → `400`. `<`, `&`, emoji, chữ có dấu được nhận và trả nguyên văn.

| Bậc | Lỗi | Phản hồi |
|-----|-----|----------|
| 1 | `401`, `403` | như trên |
| 2 | thân thiếu hoặc không phải JSON đối tượng; `version` thiếu hoặc sai; `description` **vắng, `null`, hoặc không phải chuỗi** (D65, **CẦN DUYỆT**) | `400` tại `version` và/hoặc `description` |
| 3 | mô tả có ký tự điều khiển; có ký tự thay thế đứng riêng; quá 500 code point | `400` tại `description` ("Mô tả không được chứa ký tự điều khiển (kể cả tab)"; "Mô tả chứa ký tự không hợp lệ"; "Mô tả tối đa 500 ký tự") |
| 4 | chưa có quán | `404` |
| 5 | `version` lệch | `409 STALE_VERSION` |
| 6 | hồ sơ `PENDING` | `409 RESTAURANT_LOCKED` |
| 7 | mô tả đã chuẩn hóa **bằng** giá trị đang lưu (kể cả cả hai trống) | `200` hiện trạng, **không ghi, không tăng `version`, không xóa đệm** |
| 8 | thay đổi | `200`; `version` + 1; xóa đệm (W22 nếu đặt hoặc sửa, W23 nếu xóa) |

Thân quá 1 MiB bị Gateway chặn `413` (route chung). Mô tả là văn bản thuần: service không thoát, không biến đổi ký tự; nơi hiển thị phải thoát.

## 6. Ca đồng thời

Mọi đường ghi khóa dòng quán (`findByOwnerIdForUpdate`) rồi mới kiểm `version`. Hai yêu cầu cùng `version`: một thành công (`version` + 1), một nhận `409 STALE_VERSION`; ảnh mới của yêu cầu thua bị xóa. Logo, ảnh bìa và mô tả dùng chung `version` nên cũng loại trừ nhau. Không bao giờ có hai logo.

## 7. Bảng lỗi tóm tắt

| HTTP | `code` | Ở đâu |
|------|--------|-------|
| 400 | `VALIDATION_ERROR` | `version`, `image`, `description` |
| 401, 403 | `UNAUTHENTICATED`, `FORBIDDEN` | Gateway và `RoleInterceptor` |
| 404 | `RESTAURANT_NOT_FOUND` | chưa có quán; chưa có ảnh (M3, M6) |
| 405 | `METHOD_NOT_ALLOWED` | phương thức khác |
| 409 | `STALE_VERSION`, `RESTAURANT_LOCKED` | M1, M2, M4, M5, M7 |
| 413 | `PAYLOAD_TOO_LARGE` | ảnh > 5 MiB tại `image`; Gateway 6 MiB cho M1, M4; thân quá giới hạn framework |
| 500 | `IMAGE_FILE_MISSING`, `INTERNAL_ERROR` | M3, M6 khi tệp mất; lỗi không dự kiến |
