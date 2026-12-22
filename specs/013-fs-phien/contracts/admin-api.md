# API Admin của flashsale-service (013)

Vai trò `ADMIN`. Hình dạng và mã lỗi: [common.md](common.md). Đường phía service; qua Gateway thêm `/api/flashsale-service`. Nguồn: FR-101–FR-106, FR-209–FR-211, research D187, D190, D196, D197.

## 1. `GET /admin/sessions?status=&page=&size=`

`status` (tùy chọn): `SCHEDULED`, `ACTIVE`, `ENDED`, `CANCELLED`; sai → `400`. Sắp theo `start_at`: **tăng dần** cho `SCHEDULED`, `ACTIVE`; **giảm dần** cho `ENDED`, `CANCELLED` và khi không lọc. `200`: `PageResponse<SessionView>`.

## 2. `POST /admin/sessions`

```json
{ "name": "Flash Sale trưa 12h", "startAt": "2026-12-20T05:00:00Z", "endAt": "2026-12-20T06:00:00Z" }
```

Kiểm: `name` không rỗng sau khi cắt khoảng trắng, ≤ 100 ký tự; `startAt`, `endAt` có múi giờ; `startAt` **sau** thời điểm hiện tại của service; `endAt` sau `startAt`; không chồng phiên chưa hủy (nửa khoảng: chạm đầu mút hợp lệ). Lỗi: `400 VALIDATION_ERROR` (theo trường), `409 SESSION_OVERLAP`. `201` `SessionView` (`status = SCHEDULED`, `version = 0`, `createdBy` = `X-User-Id`, không trả ra).

## 3. `PUT /admin/sessions/{id}`

```json
{ "name": "…", "startAt": "…", "endAt": "…", "version": 3 }
```

Chỉ khi `SCHEDULED`; cùng kiểm tra như tạo (phiên không chồng với chính nó); `version` bắt buộc. Lỗi: `404 SESSION_NOT_FOUND`, `409 SESSION_NOT_SCHEDULED`, `409 VERSION_CONFLICT` (lệch `version`, hoặc bộ lập lịch/Admin khác vừa đổi phiên), `409 SESSION_OVERLAP`, `400`. `200` `SessionView` (`version` + 1). Sau commit, khóa Redis của phiên (nếu có) bị xóa (D197); lỗi Redis **không** làm yêu cầu lỗi.

## 4. `POST /admin/sessions/{id}/cancel`

```json
{ "reason": "Trùng sự kiện khác", "version": 3 }
```

`reason` 1–255 ký tự, không toàn khoảng trắng; chỉ khi `SCHEDULED`. Lỗi như mục 3 (không có `SESSION_OVERLAP`). `200` `SessionView` (`status = CANCELLED`, `cancelReason`). Khung giờ được giải phóng; các đăng ký của phiên **giữ nguyên trạng thái** (FR-214).

## 5. `GET /admin/sessions/{id}/items?status=&page=&size=`

Đăng ký của phiên ở **mọi** trạng thái của phiên. `status` (tùy chọn) lọc theo trạng thái đăng ký. Sắp theo `id` tăng dần. `200`: `PageResponse<ItemView>` (bản Admin: có `merchantId`, `reviewedBy`; `sessionStatus` của phiên). `404 SESSION_NOT_FOUND`.

## 6. `POST /admin/items/{itemId}/approve`

Không thân (hoặc `{}`). Điều kiện: đăng ký `PENDING` **và** phiên `SCHEDULED` (đọc hàng phiên `FOR SHARE`, D190). Đặt `APPROVED`, `reviewed_by`, `reviewed_at`. Lỗi: `404 ITEM_NOT_FOUND`, `409 SESSION_NOT_SCHEDULED`, `409 ITEM_ALREADY_REVIEWED` (hai Admin cùng xử lý: bên thua). `200` `ItemView`. Món được nạp vào Redis ở lượt quét kế tiếp trong cửa sổ nạp hoặc lúc mở (D196); API **không** đảm bảo khóa Redis đã có khi trả lời.

## 7. `POST /admin/items/{itemId}/reject`

```json
{ "reason": "Giá sale quá thấp" }
```

`reason` 1–500 ký tự, không toàn khoảng trắng. Điều kiện và lỗi như mục 6. `200` `ItemView` (`status = REJECTED`, `reviewNote`). Đăng ký bị từ chối không đăng ký lại cùng món cùng phiên (`ITEM_ALREADY_REGISTERED` ở API Merchant).

## 8. Không có ở 013

Gỡ món khỏi phiên (UC35.3), sửa đăng ký, xóa phiên, xem đối soát, phát lại sự kiện.
