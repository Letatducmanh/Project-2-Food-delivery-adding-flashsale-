# Delta: khóa Redis và script (sửa hợp đồng 013 và 014)

Căn cứ: [research.md](../research.md) D234, D239. Nội dung ba script không đổi. Hai tệp gốc chỉ được sửa ở bước implement.

## 1. `specs/014-fs-giu-suat/contracts/redis-scripts.md`

- **Mục 3:** `ROLLBACK` có thêm bên gọi thứ hai là `ReservationReleaser` (hoàn kho). Bên gọi phải vừa chuyển được lượt giữ sang `RELEASED` trong giao dịch **đang mở** (lượt giữ gắn với đơn khác thì không chuyển được, nên không gọi), và truyền đúng `quantity`, `customer_id` của lượt giữ đó. `NOT_BUYER` và `STOCK_GONE` là kết quả bình thường.
- **Mục 4:** 015 đọc `fs:stock` để đối soát và xóa sớm khóa của phiên khớp. Vẫn không thêm khóa nào.

## 2. `specs/013-fs-phien/contracts/redis-keys.md`

| Khóa | Bên cộng lại | Bên xóa |
|---|---|---|
| `fs:stock:{itemId}` | hoàn kho, chỉ khi khóa còn | đối soát, khi cả phiên khớp |
| `fs:buyers:{itemId}` | | hoàn kho bỏ một khách; đối soát xóa cả khóa |
| `fs:session:{id}`, `fs:item:{itemId}` | | đối soát, khi cả phiên khớp |

Phiên lệch hoặc mất khóa: giữ nguyên các khóa còn lại tới hạn sẵn có (`end_at` + 1 ngày). Hạn của khóa không đổi.

Sau khi khóa đã xóa, yêu cầu mua món của phiên nhận "không có suất bán này" như `purchase-api.md` của 014 đã ghi.
