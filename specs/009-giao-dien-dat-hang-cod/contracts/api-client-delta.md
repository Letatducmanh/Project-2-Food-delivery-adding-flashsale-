# Phần thêm vào hợp đồng lớp gọi API của 003 (tính năng 009)

Bổ sung cho `specs/003-giao-dien-xac-thuc/contracts/api-client.md`. **Chỉ cộng thêm**: instance Axios, thuật toán làm mới, `messageFor` và mọi câu ở mục 5 của 003 không đổi. Lý do: research.md D103.

## 1. `ApiError` thêm hai trường

| Trường | Kiểu | Nguồn |
|---|---|---|
| `details` | `Record<string, unknown> \| undefined` | `details` của thân lỗi khi là đối tượng JSON; ngược lại `undefined` |
| `serverMessage` | `string \| undefined` | `message` của thân lỗi nếu là chuỗi không rỗng |

`normalizeAxiosError` điền hai trường; lỗi mạng, hết giờ, lỗi lạ để `undefined`. `message` (câu hiển thị) tính như cũ.

Ai dùng `details` phải kiểm bằng zod trước (schema ở data-model.md mục 6); dữ liệu sai hình dạng → coi như không có `details`.

## 2. Đường dẫn và header mới

| Mục | Giá trị |
|---|---|
| Đường | `/api/restaurant-service/...` (công khai), `/api/order-service/...` (cần đăng nhập, vai trò `CUSTOMER`) |
| Header riêng | `Idempotency-Key: <uuid>` chỉ ở `POST /api/order-service/orders` (research.md D105) |
| `skipAuthRefresh` | **không** đặt cho đường mới: đường công khai bỏ qua token nên gửi kèm không sao; đường order-service cần làm mới khi `401 UNAUTHENTICATED` như 003 |

## 3. Đường ảnh

Ảnh không đi qua Axios: thẻ `<img src>` trỏ thẳng địa chỉ Gateway (`http.defaults.baseURL` + đường), dựng bằng `lib/imageUrls.ts`. Không gắn `Authorization` (đường ảnh công khai).

## 4. Test

`lib/errors.test.ts` thêm: thân có `details` đối tượng → `details` đúng; `details` là mảng hoặc chuỗi → `undefined`; `message` máy chủ → `serverMessage`; mọi ca cũ vẫn xanh.
