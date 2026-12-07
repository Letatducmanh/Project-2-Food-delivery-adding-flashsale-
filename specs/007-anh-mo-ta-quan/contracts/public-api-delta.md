# Phần thêm vào hợp đồng công khai của 006 (tính năng 007)

Bổ sung cho `specs/006-khach-xem-quan/contracts/public-api.md`. **Chỉ thêm trường**: không đổi tên, kiểu, ý nghĩa, thứ tự tương đối của trường cũ; trường mới nối ở cuối bản ghi. Số câu SQL cố định của 006 giữ nguyên (P1 3, 4 khi có `q`; P2 3; P3 1; P4 2). Lý do: D71, D72 ở [../research.md](../research.md).

## 1. P1 – danh sách quán: thêm `hasLogo`

| Trường mới | Kiểu | Ý nghĩa |
|------------|------|---------|
| `hasLogo` | boolean | quán có logo; khi `true`, logo ở `GET /restaurants/{id}/logo` |

```json
{
  "id": 145, "name": "Phở Bát Đá Ông Tư",
  "cuisines": [ { "id": 2, "name": "Bún, phở, miến", "slug": "bun-pho-mien", "icon": "/icons/cuisine/bun-pho-mien.svg", "position": 1 } ],
  "ratingAvg": 0.00, "ratingCount": 0, "deliveryFee": 15000, "operatingStatus": "OPEN",
  "hasLogo": true
}
```

- Mỗi phần tử trong `content` có `hasLogo`, kể cả khi có `q`, `cuisine`, `minPrice`, `maxPrice`. Cờ **không ảnh hưởng** thứ tự, tìm kiếm hay lọc.
- Danh sách **không** có `description` và **không** có `hasCover`.

## 2. P2 – tìm món: không đổi

`restaurant` lồng trong kết quả vẫn là `{id, name, operatingStatus, deliveryFee}`, **không có `hasLogo`**. Giao diện muốn logo quán ở kết quả tìm món phải ghép từ `restaurant.id` và đường ảnh công khai, hoặc gọi P3. Đây là điểm ghi ở "Điểm cần xem lại" số 1 của [../plan.md](../plan.md); thêm cờ vào P2 cần sửa spec.

## 3. P3 – chi tiết quán: thêm `hasLogo`, `hasCover`, `description`

| Trường mới | Kiểu | Ý nghĩa |
|------------|------|---------|
| `hasLogo` | boolean | quán có logo |
| `hasCover` | boolean | quán có ảnh bìa; khi `true`, ảnh ở `GET /restaurants/{id}/cover` |
| `description` | chuỗi hoặc `null` | mô tả quán, văn bản thuần, có thể chứa `\n`; `null` (trường vẫn có mặt) khi chưa có |

```json
{
  "id": 145, "name": "Phở Bát Đá Ông Tư",
  "street": "…", "ward": "…", "province": "…",
  "cuisines": [ { "id": 2, "name": "Bún, phở, miến", "slug": "bun-pho-mien", "icon": "…", "position": 1 } ],
  "ratingAvg": 0.00, "ratingCount": 0, "deliveryFee": 15000, "operatingStatus": "OPEN",
  "hasLogo": true, "hasCover": false, "description": "Quán phở gia truyền.\nMở cửa từ sáng."
}
```

- Nội dung mô tả trả **nguyên văn đã lưu** (đã chuẩn hóa lúc ghi); nơi hiển thị phải thoát.
- Quán chưa duyệt, bị từ chối, không tồn tại: vẫn `404` như 006, không lộ mô tả.

## 4. P4 – thực đơn: không đổi

`description` của **món** (đã có) giữ nguyên.

## 5. Sửa mục 6 của 006 "Trường không bao giờ xuất hiện"

Bỏ `description` **của quán** khỏi danh sách đó **chỉ ở P3**; ở P1, P2, P4 `description` của quán vẫn không xuất hiện (P4 chỉ có `description` của món). Thêm tên sau vào danh sách: `logoKey`, `coverKey`, `logo_url`, `cover_image_url`, `logoUrl`, `coverImageUrl` (khóa tệp, đường dẫn kho và URL ảnh không bao giờ ra ngoài; chỉ có cờ và hai đường ảnh công khai ở [public-image-api.md](public-image-api.md)). Câu "Tính năng ảnh quán thêm cả trường báo quán có ảnh hay không" của 006 đã được thực hiện bằng `hasLogo`, `hasCover`.

## 6. Đệm và phiên bản (D72)

Giá trị đệm chi tiết quán (`restaurant:detail::{id}`) tăng phong bì `v` từ 1 lên **2**. Bản `v = 1` còn trong Redis bị coi là hỏng, bị xóa và thay bằng bản đọc từ database. Thực đơn (`restaurant:menu::{id}`) và loại hình giữ `v = 1`. Redis hỏng hoặc dừng: các phản hồi này vẫn trả đúng từ database, **không** thêm lỗi cho người gọi (như 006).

## 7. Hiệu lực sau khi chủ quán ghi

Sau khi thao tác của chủ quán (W18–W23, [../data-model.md](../data-model.md) mục 4) thành công, P3 phản ánh **ngay** trong lần đọc kế tiếp (đệm bị làm mất hiệu lực sau commit). P1 không đệm nên luôn mới.
