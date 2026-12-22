# Thay đổi cho `specs/008-order-service/contracts/restaurant-internal-api.md` (FR-402)

**Chỉ ghi thêm bên gọi; không đổi bất kỳ điều gì khác của hợp đồng cũ.** Thao tác khi implement (một task, sửa tệp 008 tại chỗ):

1. Dòng đầu của tệp: *"**Chỉ order-service gọi**, qua OpenFeign trong mạng Docker (`lb://restaurant-service`)."* đổi thành: *"**Chỉ order-service và flashsale-service gọi** (flashsale-service từ tính năng 013), qua OpenFeign trong mạng Docker (`lb://restaurant-service`)."*
2. Cuối tệp thêm mục:

```markdown
## Bên gọi thứ hai: flashsale-service (013)

flashsale-service gọi cùng đường, **cùng hợp đồng, không đổi trường nào**, ở hai nơi:
- đăng ký món (Merchant): một mã món mỗi lời gọi, dùng `dishes[].{id, restaurantId, name, price, approvalStatus, deleted, hasImage}` và `restaurants[].{id, name, ownerId, approvalStatus}`; **không** dùng `available`, `operatingStatus`, `deliveryFee`;
- nạp suất vào Redis (bộ lập lịch): tối đa 31 mã mỗi lời gọi (giới hạn của đường này; flashsale-service chia lô), kiểm lại món còn `APPROVED`, chưa xóa mềm và quán còn `APPROVED`.
Gateway vẫn chặn đường này từ ngoài (`denied-paths`). Chi tiết: `specs/013-fs-phien/research.md` D193, D194.
```

## Kiểm chứng rằng không phải sửa restaurant-service

- `order-lookup` đã trả mọi trường flashsale-service cần: `approvalStatus`, `deleted`, `price`, `hasImage` của món; `ownerId`, `approvalStatus`, `name` của quán. **Không trả khóa ảnh**, flashsale-service lưu đường ảnh công khai như order-service (A4).
- Không có `X-User-*` ở đường này; không cần đổi luật vai trò.
- Test của restaurant-service không đổi (hợp đồng không đổi).
