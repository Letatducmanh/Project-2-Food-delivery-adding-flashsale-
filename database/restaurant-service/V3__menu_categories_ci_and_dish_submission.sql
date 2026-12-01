-- =====================================================================
-- restaurant_db — V3: thực đơn và kiểm duyệt món (tính năng 005-thuc-don)
-- Nguồn: specs/005-thuc-don/data-model.md mục 3, research.md D19, D20, D21.
-- V1, V2 KHÔNG đổi (Constitution IV); V3 chỉ thêm một chỉ mục duy nhất, hai cột và thay một chỉ mục.
-- =====================================================================

-- 1) Tên danh mục không trùng trong một quán, KHÔNG phân biệt chữ hoa chữ thường (FR-006, FR-040).
--    uq_menu_categories_name của V1 chỉ chặn trùng đúng từng ký tự. Chữ có dấu và không dấu vẫn là hai tên khác nhau.
--    Mã ứng dụng chuẩn hóa NFC trước khi ghi (lower() không gộp dạng Unicode tổ hợp với dựng sẵn, D19).
CREATE UNIQUE INDEX uq_menu_categories_name_ci ON menu_categories (restaurant_id, lower(name));
COMMENT ON INDEX uq_menu_categories_name_ci IS 'Tên danh mục không trùng trong một quán, không phân biệt hoa thường (chữ có dấu và không dấu là hai tên khác nhau); mã chuẩn hóa NFC trước khi ghi';

-- 2) Thời điểm gửi duyệt gần nhất của món (FR-026). Chỉ mã tạo món và mã đưa món về chờ duyệt (sửa nội dung, đổi giá món bị
--    từ chối) ghi cột này; không đổi trong lúc món chờ duyệt, và không bị tính năng đánh giá về sau (cập nhật rating_*)
--    làm đổi như updated_at.
ALTER TABLE dishes ADD COLUMN submitted_at TIMESTAMPTZ NOT NULL DEFAULT now();
UPDATE dishes SET submitted_at = created_at;
COMMENT ON COLUMN dishes.submitted_at IS 'Thời điểm gửi duyệt gần nhất (tạo món, hoặc sửa/đổi giá rồi gửi lại); chỉ mã tạo món và mã gửi lại ghi; sắp hàng chờ của Admin';

-- 3) Món đã từng có quyết định của Admin rồi được gửi lại (FR-026: "món sửa lại"). Cần cột riêng vì FR-018 xóa
--    review_note, reviewed_by, reviewed_at khi gửi lại. Không bao giờ quay về false.
ALTER TABLE dishes ADD COLUMN resubmitted BOOLEAN NOT NULL DEFAULT false;
COMMENT ON COLUMN dishes.resubmitted IS 'true khi món đã từng được Admin duyệt hoặc từ chối rồi chủ quán sửa và gửi lại (loại yêu cầu "món sửa lại"); không bao giờ quay về false';

-- 4) Hàng chờ theo thời điểm gửi: thay chỉ mục theo updated_at của V1 (không còn truy vấn nào dùng nó).
DROP INDEX idx_dishes_pending;
CREATE INDEX idx_dishes_pending_queue ON dishes (submitted_at, id)
    WHERE approval_status = 'PENDING' AND deleted_at IS NULL;
COMMENT ON INDEX idx_dishes_pending_queue IS 'Hàng chờ duyệt món của Admin: submitted_at tăng dần rồi id tăng dần (FR-026)';
