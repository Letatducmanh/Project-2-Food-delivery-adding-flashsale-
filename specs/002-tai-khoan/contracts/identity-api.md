# Hợp đồng HTTP của identity-service (tính năng 002)

Áp dụng cho frontend (003) và mọi bên gọi qua Gateway. URL ngoài là `/api/identity-service/<đường-dẫn>`; Gateway cắt hai đoạn đầu nên service nhận `/<đường-dẫn>` (xem `specs/001-nen-tang-he-thong/contracts/gateway-http.md` mục 1). Mọi yêu cầu và phản hồi là `application/json`, UTF-8. Thời gian là số giây epoch hoặc giây tương đối, không có chuỗi ngày.

| Thao tác | Phương thức, URL ngoài | Ở Gateway | Cần đăng nhập |
|----------|------------------------|-----------|---------------|
| Đăng ký khách hàng | `POST /api/identity-service/auth/register/customer` | công khai | không |
| Đăng ký đối tác | `POST /api/identity-service/auth/register/merchant` | công khai | không |
| Đăng nhập | `POST /api/identity-service/auth/login` | công khai | không |
| Làm mới token truy cập | `POST /api/identity-service/auth/refresh` | công khai | không |
| Đăng xuất | `POST /api/identity-service/auth/logout` | cần đăng nhập | có (`Authorization: Bearer`) |

Các yêu cầu khác phương thức `POST` tới năm đường này nhận `405` do service sinh.

## 1. Đăng ký (khách hàng và đối tác dùng chung thân)

Hai đường chỉ khác vai trò gán; **không có trường vai trò**, trường lạ (kể cả `role`, `roles`) bị bỏ qua.

Yêu cầu:

```json
{
  "fullName": "Nguyễn Văn A",
  "email": "Khach@Example.com",
  "phone": "0901 234 567",
  "password": "matkhau123"
}
```

| Trường | Quy tắc (sau chuẩn hóa) |
|--------|-------------------------|
| `fullName` | Bắt buộc, không rỗng, ≤ 100 ký tự (cắt khoảng trắng hai đầu) |
| `email` | Bắt buộc, đúng định dạng, ≤ 255; lưu `trim` + chữ thường |
| `phone` | Bắt buộc; bỏ khoảng trắng và dấu `.`, rồi đúng `0` + 9 chữ số; lưu 10 chữ số liền |
| `password` | Bắt buộc; 8–64 ký tự ASCII in được (`!`…`~`, không dấu cách, không chữ có dấu), có ≥ 1 chữ cái a–z/A–Z và ≥ 1 chữ số |

Thành công `201 Created` (không có token):

```json
{ "id": 42, "email": "khach@example.com", "fullName": "Nguyễn Văn A", "roles": ["CUSTOMER"] }
```

Lỗi:

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Thiếu hoặc sai trường; `errors[]` liệt kê từng trường. Lỗi mật khẩu nêu rõ quy tắc: "Mật khẩu dài 8–64 ký tự, chỉ gồm chữ không dấu, chữ số và ký hiệu (không dấu cách), có ít nhất một chữ cái và một chữ số" |
| 409 | `CONFLICT` | Email và/hoặc số điện thoại đã dùng; `errors[]` có `{"field":"email","message":"Email đã được dùng"}` và/hoặc `{"field":"phone","message":"Số điện thoại đã được dùng"}` |

Thứ tự: kiểm tra dữ liệu (400) trước, trùng (409) sau.

## 2. Đăng nhập

Yêu cầu: `{ "email": "khach@example.com", "password": "matkhau123" }`. Email được chuẩn hóa như đăng ký. Không áp quy tắc mật khẩu của đăng ký (chỉ không rỗng).

Thành công `200 OK`:

```json
{
  "accessToken": "<JWT RS256>",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "refreshToken": "<chuỗi ngẫu nhiên 43 ký tự>",
  "refreshExpiresIn": 604800,
  "user": { "id": 42, "email": "khach@example.com", "fullName": "Nguyễn Văn A", "roles": ["CUSTOMER"] }
}
```

`accessToken` theo `specs/001-nen-tang-he-thong/contracts/auth-token.md` (đúng năm claim `sub`, `roles`, `jti`, `iat`, `exp`; `exp − iat = 900`). Mỗi lần đăng nhập tạo một phiên mới.

Lỗi:

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Thiếu `email` hoặc `password`, hoặc quá dài (email > 255) |
| 401 | `INVALID_CREDENTIALS` | Email không tồn tại **hoặc** sai mật khẩu: cùng mã, cùng `message` ("Email hoặc mật khẩu không đúng") |
| 403 | `ACCOUNT_LOCKED` | Đúng thông tin nhưng tài khoản `LOCKED` ("Tài khoản đã bị khóa") |

Frontend phải phân biệt `401 INVALID_CREDENTIALS` với `401 UNAUTHENTICATED` (do Gateway, token hết hạn) bằng trường `code`.

## 3. Làm mới token truy cập

Yêu cầu: `{ "refreshToken": "<chuỗi đã nhận khi đăng nhập>" }`. Không đòi `Authorization` (token cũ có thể đã hết hạn; nếu gửi, Gateway bỏ qua ở đường công khai).

Thành công `200 OK`:

```json
{ "accessToken": "<JWT RS256 mới>", "tokenType": "Bearer", "expiresIn": 900 }
```

Token mới có `jti` và `iat` mới, vai trò **hiện tại** của tài khoản. **Không** trả refresh token mới: refresh token cũ dùng tiếp tới khi hết hạn hoặc bị thu hồi (không xoay vòng).

Lỗi:

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Thiếu hoặc rỗng `refreshToken` |
| 401 | `INVALID_REFRESH_TOKEN` | Không tồn tại, hết hạn hoặc đã thu hồi (cùng thông điệp "Phiên đăng nhập không hợp lệ hoặc đã hết hạn, vui lòng đăng nhập lại", không nói lý do); buộc đăng nhập lại |
| 403 | `ACCOUNT_LOCKED` | Tài khoản bị khóa; buộc đăng nhập lại |

## 4. Đăng xuất (thiết bị hiện tại)

Yêu cầu: header `Authorization: Bearer <access token>` (Gateway kiểm tra, xóa, và gắn `X-User-Id`, `X-Token-Id`, `X-Token-Expires-At`); thân `{ "refreshToken": "<refresh token của phiên này>" }`.

Thành công `204 No Content`, không thân. Hiệu lực: `refresh_tokens.revoked_at` của phiên đó được đặt (nếu chưa có); `auth:blacklist:{jti}` được ghi với TTL `max(exp − now, 0) + 60` giây (cộng 60 giây vì Gateway chấp nhận token hết hạn tới 60 giây; luôn ghi, kể cả khi access token vừa hết hạn dưới 60 giây). Phiên của thiết bị khác không đổi. Lặp lại với cùng refresh token của đúng chủ vẫn `204` (Gateway sẽ chặn bằng 401 nếu access token đã bị thu hồi; xem gateway-delta.md).

Lỗi:

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Thiếu hoặc rỗng `refreshToken` |
| 400 | `INVALID_REFRESH_TOKEN` | Refresh token không tồn tại **hoặc không thuộc người dùng đang đăng nhập** (không phân biệt hai trường hợp: cùng mã, cùng thông điệp "Phiên đăng nhập không hợp lệ hoặc đã hết hạn, vui lòng đăng nhập lại", cùng cấu trúc); không thu hồi gì, không ghi blacklist |
| 401 | `UNAUTHENTICATED` | Do Gateway: thiếu token, token sai, hết hạn, đã thu hồi |
| 400 | `VALIDATION_ERROR` | `X-User-Id` thiếu hoặc không phải số (không xảy ra qua Gateway; bảo vệ khi gọi thẳng) |
| 503 | `SERVICE_UNAVAILABLE` | Không ghi được blacklist ở Redis; refresh token của phiên **đã bị thu hồi**, thử lại an toàn |

## 5. Định dạng lỗi chung

Cùng bốn trường với Gateway (`specs/001-nen-tang-he-thong/contracts/gateway-http.md` mục 4), thêm `errors` khi có lỗi theo trường:

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Dữ liệu không hợp lệ",
  "timestamp": "2026-11-17T03:15:42Z",
  "traceId": "0b1c6e0e-7f6d-4f0f-9a42-5f1a3c2e9a11",
  "errors": [ { "field": "phone", "message": "Số điện thoại gồm 10 chữ số, bắt đầu bằng 0" } ]
}
```

`traceId` = `X-Correlation-Id` do Gateway gắn (sinh mới nếu thiếu). Lỗi không dự kiến: `500 INTERNAL_ERROR` kèm thông báo chung, không lộ chi tiết nội bộ. Mật khẩu, token, bản băm không bao giờ xuất hiện trong thân lỗi hay log.

### Bảng mã lỗi (trường `code`, mười mã của identity-service)

Mã HTTP do thao tác đặt (cùng một `code` có thể đi với mã HTTP khác nhau). Thông báo của từng thao tác nằm ở mục 1 đến 4.

| HTTP | `code` | Khi nào | Thông báo |
|------|--------|---------|-----------|
| 400 | `VALIDATION_ERROR` | Thiếu hoặc sai trường, JSON hỏng hoặc sai kiểu, header bắt buộc thiếu | "Dữ liệu không hợp lệ" (lỗi theo trường nằm ở `errors[]`); JSON hỏng: "Dữ liệu yêu cầu không hợp lệ" |
| 409 | `CONFLICT` | Email và/hoặc số điện thoại đã dùng | Theo từng trường trong `errors[]` (mục 1) |
| 401 | `INVALID_CREDENTIALS` | Sai email hoặc mật khẩu (không phân biệt) | "Email hoặc mật khẩu không đúng" |
| 401 / 400 | `INVALID_REFRESH_TOKEN` | 401 khi làm mới; 400 khi đăng xuất (không tồn tại hoặc không thuộc người dùng) | "Phiên đăng nhập không hợp lệ hoặc đã hết hạn, vui lòng đăng nhập lại" (chung cho cả hai nơi, không nói lý do) |
| 403 | `ACCOUNT_LOCKED` | Đúng thông tin nhưng tài khoản bị khóa | "Tài khoản đã bị khóa" |
| 503 | `SERVICE_UNAVAILABLE` | Không ghi được blacklist ở Redis (đăng xuất) | Thông báo chung, báo thử lại |
| 500 | `INTERNAL_ERROR` | Lỗi không dự kiến | "Đã xảy ra lỗi, vui lòng thử lại sau" |
| 404 | `NOT_FOUND` | Không có đường nào khớp (lỗi của khung Spring MVC) | "Yêu cầu không hợp lệ" |
| 405 | `METHOD_NOT_ALLOWED` | Đường có thật nhưng sai phương thức HTTP | "Yêu cầu không hợp lệ" |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Kiểu nội dung không được hỗ trợ (không phải JSON) | "Yêu cầu không hợp lệ" |

Ba mã cuối (404, 405, 415) do khung xử lý trả ra, dùng chung một thông báo chung bằng tiếng Việt; thân lỗi không có chi tiết nội bộ (không tên lớp, chuỗi ngoại lệ, SQL). `UNAUTHENTICATED` (401) và `FORBIDDEN` (403) là mã của Gateway, không nằm trong mười mã này.

## 6. Header Gateway gắn cho service (đọc ở đăng xuất)

| Header | Dùng để |
|--------|---------|
| `X-User-Id` | Mã người dùng đang đăng xuất; so với chủ của refresh token |
| `X-Token-Id` | `jti` của access token; khóa `auth:blacklist:{jti}` |
| `X-Token-Expires-At` | `exp` (epoch giây); tính TTL blacklist `max(exp − now, 0) + 60` |
| `X-Correlation-Id` | `traceId` của lỗi |
| `X-Forwarded-For`, `User-Agent` | Dấu vết thiết bị khi đăng nhập |
