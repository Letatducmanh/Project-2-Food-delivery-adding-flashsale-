-- =====================================================================
-- Kiểm thử lược đồ: nạp dữ liệu mẫu nhất quán giữa 6 database rồi thử
-- các trường hợp SAI để chắc chắn ràng buộc chặn được.
-- Chạy bằng tài khoản postgres sau khi đã chạy toàn bộ V1, V2:
--   psql -U postgres -v ON_ERROR_STOP=1 -f test/kiem-thu-rang-buoc.sql
-- Mỗi dòng "OK:" là một ràng buộc đã chặn đúng; gặp "SAI:" là lỗi thiết kế.
-- =====================================================================

-- ############################ identity_db ############################
\connect identity_db
INSERT INTO users (email, password_hash, full_name, phone, status, email_verified_at) VALUES
  ('an.nguyen@example.com',  '$2a$10$abcdefghijklmnopqrstuuJ1rN0sQ1d9mF3m5kFQ2nq5o6xS4u0vW', 'Nguyễn Văn An', '0901000001', 'ACTIVE', now()),
  ('binh.tran@example.com',  '$2a$10$abcdefghijklmnopqrstuuJ1rN0sQ1d9mF3m5kFQ2nq5o6xS4u0vW', 'Trần Thị Bình', '0901000002', 'ACTIVE', now()),
  ('quan.bunbo@example.com', '$2a$10$abcdefghijklmnopqrstuuJ1rN0sQ1d9mF3m5kFQ2nq5o6xS4u0vW', 'Lê Văn Cường', '0901000003', 'ACTIVE', now());
INSERT INTO user_roles (user_id, role_id)
SELECT id, CASE WHEN email LIKE 'quan.%' THEN 2 ELSE 1 END FROM users WHERE email <> 'admin@giaodoan.local';
INSERT INTO addresses (user_id, label, recipient_name, recipient_phone, street, ward, province, is_default)
SELECT id, 'Nhà', full_name, phone, '12 Nguyễn Trãi', 'Phường Bến Thành', 'TP. Hồ Chí Minh', true
FROM users WHERE email = 'an.nguyen@example.com';

DO $$ BEGIN
  INSERT INTO users (email, password_hash, full_name) VALUES ('AN.NGUYEN@example.com', 'x', 'Trùng email viết hoa');
  RAISE EXCEPTION 'SAI: nhận email viết hoa';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: email phải lưu chữ thường'; END $$;
DO $$ BEGIN
  INSERT INTO users (email, full_name) VALUES ('khongmatkhau@example.com', 'Không có mật khẩu');
  RAISE EXCEPTION 'SAI: tài khoản không có mật khẩu lẫn Google';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: phải có mật khẩu hoặc google_id'; END $$;
DO $$ BEGIN
  INSERT INTO addresses (user_id, recipient_name, recipient_phone, street, ward, province, is_default)
  SELECT id, 'A', '0901', 'B', 'C', 'D', true FROM users WHERE email = 'an.nguyen@example.com';
  RAISE EXCEPTION 'SAI: 2 địa chỉ mặc định';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: mỗi khách tối đa 1 địa chỉ mặc định'; END $$;
DO $$ BEGIN
  UPDATE users SET status = 'LOCKED' WHERE email = 'binh.tran@example.com';
  RAISE EXCEPTION 'SAI: khóa tài khoản mà không có thời điểm khóa';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: khóa tài khoản phải có locked_at'; END $$;

-- ########################### restaurant_db ###########################
\connect restaurant_db
INSERT INTO restaurants (owner_id, name, phone, street, ward, province, delivery_fee, approval_status,
                         reviewed_by, reviewed_at, operating_status)
VALUES (4, 'Bún Bò Huế O Xuân', '0283000001', '45 Lê Lợi', 'Phường Sài Gòn', 'TP. Hồ Chí Minh', 15000,
        'APPROVED', 1, now(), 'OPEN');
INSERT INTO restaurant_cuisines VALUES (1, 2, 1), (1, 1, 2);
INSERT INTO restaurant_documents (restaurant_id, doc_type, file_name, file_url, content_type, file_size_bytes, status, reviewed_by, reviewed_at)
VALUES (1, 'BUSINESS_LICENSE', 'gpkd.pdf', '/uploads/restaurants/1/gpkd.pdf', 'application/pdf', 250000, 'APPROVED', 1, now()),
       (1, 'FOOD_SAFETY_CERTIFICATE', 'attp.pdf', '/uploads/restaurants/1/attp.pdf', 'application/pdf', 310000, 'APPROVED', 1, now());
INSERT INTO menu_categories (restaurant_id, name, display_order) VALUES (1, 'Món chính', 1), (1, 'Đồ uống', 2);
INSERT INTO dishes (restaurant_id, category_id, name, price, approval_status, reviewed_by, reviewed_at) VALUES
  (1, 1, 'Bún bò Huế đặc biệt', 55000, 'APPROVED', 1, now()),
  (1, 1, 'Bún bò giò heo',      45000, 'APPROVED', 1, now()),
  (1, 2, 'Trà đá',               5000, 'APPROVED', 1, now()),
  (1, 1, 'Bún bò chả cua',      50000, 'PENDING',  NULL, NULL);

DO $$ BEGIN
  INSERT INTO restaurant_cuisines VALUES (1, 3, 3);
  RAISE EXCEPTION 'SAI: quán có 3 loại hình';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: mỗi quán tối đa 2 loại hình'; END $$;
DO $$ BEGIN
  INSERT INTO restaurants (owner_id, name, phone, street, ward, province, operating_status)
  VALUES (99, 'Quán chưa duyệt', '0283', 'x', 'y', 'z', 'OPEN');
  RAISE EXCEPTION 'SAI: quán chưa duyệt mà mở nhận đơn';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: chỉ quán đã duyệt mới được OPEN'; END $$;
DO $$ BEGIN
  INSERT INTO restaurants (owner_id, name, phone, street, ward, province) VALUES (99, 'Quán B', '0283', 'x', 'y', 'z');
  INSERT INTO menu_categories (restaurant_id, name) VALUES (currval('restaurants_id_seq'), 'Danh mục quán B');
  INSERT INTO dishes (restaurant_id, category_id, name, price) VALUES (1, currval('menu_categories_id_seq'), 'Món lạc danh mục', 10000);
  RAISE EXCEPTION 'SAI: món gắn vào danh mục của quán khác';
EXCEPTION WHEN foreign_key_violation THEN RAISE NOTICE 'OK: danh mục của món phải thuộc cùng quán'; END $$;
DO $$ BEGIN
  UPDATE dishes SET approval_status = 'REJECTED' WHERE id = 4;
  RAISE EXCEPTION 'SAI: từ chối món không có lý do';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: từ chối/gỡ món phải có lý do'; END $$;

-- Xóa danh mục: món còn nguyên, chỉ mất category_id
INSERT INTO menu_categories (restaurant_id, name) VALUES (1, 'Món thêm');
INSERT INTO dishes (restaurant_id, category_id, name, price, approval_status, reviewed_by, reviewed_at)
VALUES (1, currval('menu_categories_id_seq'), 'Quẩy', 5000, 'APPROVED', 1, now());
DELETE FROM menu_categories WHERE name = 'Món thêm';
DO $$ BEGIN
  IF (SELECT category_id FROM dishes WHERE name = 'Quẩy') IS NULL AND (SELECT restaurant_id FROM dishes WHERE name = 'Quẩy') = 1
  THEN RAISE NOTICE 'OK: xóa danh mục chỉ đặt category_id = NULL, giữ restaurant_id';
  ELSE RAISE EXCEPTION 'SAI: ON DELETE SET NULL (category_id)'; END IF; END $$;

-- Tìm kiếm không dấu
DO $$ BEGIN
  IF (SELECT count(*) FROM dishes WHERE search_text LIKE '%' || fn_search_text('bun bo') || '%') = 3
  THEN RAISE NOTICE 'OK: gõ "bun bo" tìm ra 3 món "Bún bò…"';
  ELSE RAISE EXCEPTION 'SAI: tìm kiếm không dấu'; END IF; END $$;

-- Đơn 1 hoàn tất → có thể đánh giá
INSERT INTO completed_orders (order_id, restaurant_id, customer_id, completed_at) VALUES (1, 1, 2, now());
INSERT INTO completed_order_items VALUES (1, 1, 'Bún bò Huế đặc biệt'), (1, 3, 'Trà đá');
INSERT INTO reviews (order_id, restaurant_id, customer_id, customer_name, comment, rating_avg)
VALUES (1, 1, 2, 'Nguyễn Văn An', 'Nước dùng đậm đà, giao nhanh', 4.5);
INSERT INTO review_items VALUES (currval('reviews_id_seq'), 1, 5), (currval('reviews_id_seq'), 3, 4);
DO $$ BEGIN
  INSERT INTO reviews (order_id, restaurant_id, customer_id, customer_name, rating_avg) VALUES (1, 1, 2, 'An', 5);
  RAISE EXCEPTION 'SAI: đánh giá 1 đơn 2 lần';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: mỗi đơn chỉ đánh giá 1 lần'; END $$;
DO $$ BEGIN
  INSERT INTO reviews (order_id, restaurant_id, customer_id, customer_name, rating_avg) VALUES (777, 1, 2, 'An', 5);
  RAISE EXCEPTION 'SAI: đánh giá đơn chưa hoàn tất';
EXCEPTION WHEN foreign_key_violation THEN RAISE NOTICE 'OK: chỉ đơn đã hoàn tất mới được đánh giá'; END $$;

-- ############################## order_db #############################
\connect order_db
-- Đơn VNPay đã hoàn tất (dùng ở trên), đơn COD đang chờ xác nhận
INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id, payment_method, status,
                    payment_status, recipient_name, recipient_phone, delivery_street, delivery_ward, delivery_province,
                    subtotal, shipping_fee, total_amount, paid_at, confirmed_at, preparing_at, delivering_at, completed_at,
                    payment_deadline, confirm_deadline)
VALUES ('DH2610190001', 2, 1, 'Bún Bò Huế O Xuân', 4, 'VNPAY', 'COMPLETED', 'PAID',
        'Nguyễn Văn An', '0901000001', '12 Nguyễn Trãi', 'Phường Bến Thành', 'TP. Hồ Chí Minh',
        60000, 15000, 75000, now(), now(), now(), now(), now(), now() + interval '15 min', now() + interval '10 min');
INSERT INTO order_items (order_id, dish_id, dish_name, unit_price, quantity, note, line_total) VALUES
  (1, 1, 'Bún bò Huế đặc biệt', 55000, 1, 'Không hành', 55000),
  (1, 3, 'Trà đá', 5000, 1, NULL, 5000);
INSERT INTO order_status_history (order_id, from_status, to_status, actor_type, actor_id) VALUES
  (1, NULL, 'PENDING_PAYMENT', 'CUSTOMER', 2), (1, 'PENDING_PAYMENT', 'PENDING_CONFIRMATION', 'SYSTEM', NULL),
  (1, 'PENDING_CONFIRMATION', 'CONFIRMED', 'MERCHANT', 4), (1, 'CONFIRMED', 'PREPARING', 'MERCHANT', 4),
  (1, 'PREPARING', 'DELIVERING', 'MERCHANT', 4), (1, 'DELIVERING', 'COMPLETED', 'MERCHANT', 4);
INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id, payment_method, status,
                    recipient_name, recipient_phone, delivery_street, delivery_ward, delivery_province,
                    subtotal, shipping_fee, total_amount, confirm_deadline)
VALUES ('DH2610190002', 3, 1, 'Bún Bò Huế O Xuân', 4, 'COD', 'PENDING_CONFIRMATION',
        'Trần Thị Bình', '0901000002', '8 Hai Bà Trưng', 'Phường Sài Gòn', 'TP. Hồ Chí Minh',
        90000, 15000, 105000, now() + interval '10 min');
INSERT INTO order_items (order_id, dish_id, dish_name, unit_price, quantity, note, line_total) VALUES
  (2, 2, 'Bún bò giò heo', 45000, 1, 'Ít cay', 45000),
  (2, 2, 'Bún bò giò heo', 45000, 1, NULL, 45000);

DO $$ BEGIN
  INSERT INTO order_items (order_id, dish_id, dish_name, unit_price, quantity, note, line_total)
  VALUES (2, 2, 'Bún bò giò heo', 45000, 1, 'Ít cay', 45000);
  RAISE EXCEPTION 'SAI: cùng món cùng ghi chú thành 2 dòng';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: cùng món + cùng ghi chú phải gộp số lượng'; END $$;
DO $$ BEGIN
  UPDATE orders SET total_amount = 1 WHERE id = 2;
  RAISE EXCEPTION 'SAI: tổng tiền lệch';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: total = subtotal + phí giao − giảm giá'; END $$;
DO $$ BEGIN
  UPDATE order_items SET line_total = 1 WHERE order_id = 2 AND note = 'Ít cay';
  RAISE EXCEPTION 'SAI: thành tiền dòng lệch';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: line_total = đơn giá × số lượng'; END $$;
DO $$ BEGIN
  INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id, order_type,
                      flash_sale_reservation_id, payment_method, status, recipient_name, recipient_phone,
                      delivery_street, delivery_ward, delivery_province, subtotal, total_amount)
  VALUES ('DH-FS-COD', 2, 1, 'x', 4, 'FLASH_SALE', gen_random_uuid(), 'COD', 'PENDING_CONFIRMATION',
          'a', 'b', 'c', 'd', 'e', 10000, 10000);
  RAISE EXCEPTION 'SAI: đơn Flash Sale trả COD';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: đơn Flash Sale chỉ thanh toán VNPay'; END $$;
DO $$ BEGIN
  UPDATE orders SET status = 'CANCELLED', cancelled_at = now() WHERE id = 2;
  RAISE EXCEPTION 'SAI: hủy đơn không ghi lý do';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: đơn hủy phải có cancel_reason'; END $$;
-- Hai sự kiện FlashSaleReserved trùng không tạo được 2 đơn
INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id, order_type,
                    flash_sale_reservation_id, payment_method, status, recipient_name, recipient_phone,
                    delivery_street, delivery_ward, delivery_province, subtotal, total_amount, payment_deadline)
VALUES ('DH2610190003', 2, 1, 'Bún Bò Huế O Xuân', 4, 'FLASH_SALE', '6f1c2a3e-1111-4c4c-9a9a-000000000001', 'VNPAY',
        'PENDING_PAYMENT', 'Nguyễn Văn An', '0901000001', '12 Nguyễn Trãi', 'Phường Bến Thành', 'TP. Hồ Chí Minh',
        25000, 25000, now() + interval '10 min');
INSERT INTO order_items (order_id, dish_id, dish_name, unit_price, original_price, quantity, line_total)
VALUES (currval('orders_id_seq'), 1, 'Bún bò Huế đặc biệt', 25000, 55000, 1, 25000);
DO $$ BEGIN
  INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id, order_type,
                      flash_sale_reservation_id, payment_method, status, recipient_name, recipient_phone,
                      delivery_street, delivery_ward, delivery_province, subtotal, total_amount)
  VALUES ('DH2610190004', 2, 1, 'x', 4, 'FLASH_SALE', '6f1c2a3e-1111-4c4c-9a9a-000000000001', 'VNPAY',
          'PENDING_PAYMENT', 'a', 'b', 'c', 'd', 'e', 25000, 25000);
  RAISE EXCEPTION 'SAI: 1 lượt giữ suất tạo 2 đơn';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: mỗi lượt giữ suất chỉ tạo 1 đơn'; END $$;

-- ############################# payment_db ############################
\connect payment_db
INSERT INTO payments (order_id, order_code, customer_id, method, amount, status, paid_at)
VALUES (1, 'DH2610190001', 2, 'VNPAY', 75000, 'PAID', now()),
       (2, 'DH2610190002', 3, 'COD', 105000, 'PENDING', NULL);
INSERT INTO payment_transactions (payment_id, txn_ref, amount, status, client_ip, bank_code, vnp_transaction_no,
                                  vnp_response_code, vnp_transaction_status, vnp_pay_date, expires_at, completed_at)
VALUES (1, 'DH2610190001-1', 75000, 'SUCCESS', '113.161.1.1', 'NCB', '14512345', '00', '00', now(), now() + interval '15 min', now());
INSERT INTO vnpay_ipn_logs (txn_ref, query_params, signature_valid, result, rsp_code) VALUES
  ('DH2610190001-1', '{"vnp_ResponseCode":"00"}', true, 'PROCESSED', '00'),
  ('DH2610190001-1', '{"vnp_ResponseCode":"00"}', true, 'DUPLICATE', '02');
DO $$ BEGIN
  INSERT INTO payment_transactions (payment_id, txn_ref, amount, status, client_ip, expires_at)
  VALUES (1, 'DH2610190001-2', 75000, 'SUCCESS', '1.1.1.1', now() + interval '15 min');
  RAISE EXCEPTION 'SAI: 1 thanh toán có 2 giao dịch thành công';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: tối đa 1 giao dịch SUCCESS mỗi thanh toán'; END $$;
INSERT INTO refunds (payment_id, amount, reason, vnp_request_id) VALUES (1, 75000, 'RESTAURANT_REJECTED', 'RF2610190001');
DO $$ BEGIN
  INSERT INTO refunds (payment_id, amount, reason, vnp_request_id) VALUES (1, 75000, 'RESTAURANT_REJECTED', 'RF2610190002');
  RAISE EXCEPTION 'SAI: hoàn tiền 2 lần';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: không tạo 2 lệnh hoàn tiền cho 1 thanh toán'; END $$;
DO $$ BEGIN
  UPDATE payments SET status = 'REFUNDED', refunded_at = now() WHERE id = 2;
  RAISE EXCEPTION 'SAI: hoàn tiền đơn COD';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: đơn COD không có hoàn tiền'; END $$;

-- ############################ flashsale_db ###########################
\connect flashsale_db
INSERT INTO flash_sale_sessions (name, start_at, end_at, created_by)
VALUES ('Flash Sale trưa 12h', date_trunc('day', now()) + interval '1 day 12 hours',
        date_trunc('day', now()) + interval '1 day 13 hours', 1);
INSERT INTO flash_sale_items (session_id, restaurant_id, restaurant_name, merchant_id, dish_id, dish_name,
                              original_price, sale_price, total_quantity, status, reviewed_by, reviewed_at)
VALUES (1, 1, 'Bún Bò Huế O Xuân', 4, 1, 'Bún bò Huế đặc biệt', 55000, 25000, 2, 'APPROVED', 1, now());
DO $$ BEGIN
  INSERT INTO flash_sale_sessions (name, start_at, end_at, created_by)
  VALUES ('Phiên chồng giờ', date_trunc('day', now()) + interval '1 day 12 hours 30 min',
          date_trunc('day', now()) + interval '1 day 14 hours', 1);
  RAISE EXCEPTION 'SAI: 2 phiên chồng khung giờ';
EXCEPTION WHEN exclusion_violation THEN RAISE NOTICE 'OK: các phiên không được chồng khung giờ'; END $$;
-- Phiên đã hủy thì khung giờ được dùng lại
INSERT INTO flash_sale_sessions (name, start_at, end_at, status, cancel_reason, created_by)
VALUES ('Phiên đã hủy', date_trunc('day', now()) + interval '1 day 12 hours',
        date_trunc('day', now()) + interval '1 day 13 hours', 'CANCELLED', 'Tạo nhầm', 1);
DO $$ BEGIN
  INSERT INTO flash_sale_items (session_id, restaurant_id, restaurant_name, merchant_id, dish_id, dish_name,
                                original_price, sale_price, total_quantity)
  VALUES (1, 1, 'x', 4, 2, 'y', 45000, 45000, 10);
  RAISE EXCEPTION 'SAI: giá sale không nhỏ hơn giá gốc';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: giá sale phải nhỏ hơn giá gốc'; END $$;

-- Giữ 2 suất cho 2 khách (đủ 2/2)
INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, expires_at)
VALUES ('6f1c2a3e-1111-4c4c-9a9a-000000000001', 1, 2, 25000, now() + interval '10 min'),
       ('6f1c2a3e-1111-4c4c-9a9a-000000000002', 1, 3, 25000, now() + interval '10 min');
UPDATE flash_sale_items SET sold_quantity = sold_quantity + 2 WHERE id = 1;
DO $$ BEGIN
  INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, expires_at)
  VALUES (gen_random_uuid(), 1, 2, 25000, now() + interval '10 min');
  RAISE EXCEPTION 'SAI: 1 khách có 2 lượt giữ cùng món';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: mỗi khách tối đa 1 lượt giữ mỗi món'; END $$;
DO $$ BEGIN
  UPDATE flash_sale_items SET sold_quantity = sold_quantity + 1 WHERE id = 1;
  RAISE EXCEPTION 'SAI: bán suất thứ 3 khi chỉ có 2';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: DB chặn oversell (sold_quantity ≤ total_quantity)'; END $$;
-- Khách 3 quá hạn → hoàn kho → khách đó được giữ lại suất
UPDATE flash_sale_reservations SET status = 'RELEASED', release_reason = 'PAYMENT_TIMEOUT', released_at = now()
WHERE id = '6f1c2a3e-1111-4c4c-9a9a-000000000002';
UPDATE flash_sale_items SET sold_quantity = sold_quantity - 1 WHERE id = 1;
INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, expires_at)
VALUES ('6f1c2a3e-1111-4c4c-9a9a-000000000003', 1, 3, 25000, now() + interval '10 min');
UPDATE flash_sale_items SET sold_quantity = sold_quantity + 1 WHERE id = 1;
DO $$ BEGIN RAISE NOTICE 'OK: hoàn kho xong khách được giữ lại suất'; END $$;
INSERT INTO flash_sale_reconciliations (item_id, total_quantity, redis_remaining, db_active_count)
SELECT i.id, i.total_quantity, 0, COALESCE(sum(r.quantity) FILTER (WHERE r.status <> 'RELEASED'), 0)
FROM flash_sale_items i LEFT JOIN flash_sale_reservations r ON r.item_id = i.id GROUP BY i.id;
DO $$ BEGIN
  IF (SELECT difference FROM flash_sale_reconciliations ORDER BY id DESC LIMIT 1) = 0
  THEN RAISE NOTICE 'OK: đối soát Redis ↔ DB khớp (difference = 0)';
  ELSE RAISE EXCEPTION 'SAI: đối soát lệch'; END IF; END $$;

-- Hướng B (chốt 2026-10-28): hạn mức mua nhiều suất và số lượng của lượt giữ
INSERT INTO flash_sale_items (session_id, restaurant_id, restaurant_name, merchant_id, dish_id, dish_name,
                              original_price, sale_price, total_quantity, max_per_customer, status, reviewed_by, reviewed_at)
VALUES (1, 1, 'Bún Bò Huế O Xuân', 4, 2, 'Bún bò giò heo', 45000, 30000, 10, 3, 'APPROVED', 1, now());
DO $$ BEGIN
  INSERT INTO flash_sale_items (session_id, restaurant_id, restaurant_name, merchant_id, dish_id, dish_name,
                                original_price, sale_price, total_quantity, max_per_customer)
  VALUES (1, 1, 'x', 4, 3, 'y', 5000, 3000, 10, 0);
  RAISE EXCEPTION 'SAI: hạn mức mỗi khách bằng 0';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: hạn mức mỗi khách phải lớn hơn 0'; END $$;
DO $$ BEGIN
  INSERT INTO flash_sale_items (session_id, restaurant_id, restaurant_name, merchant_id, dish_id, dish_name,
                                original_price, sale_price, total_quantity, max_per_customer)
  VALUES (1, 1, 'x', 4, 3, 'y', 5000, 3000, 10, 11);
  RAISE EXCEPTION 'SAI: hạn mức mỗi khách lớn hơn tổng số suất';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: hạn mức mỗi khách không được vượt tổng số suất'; END $$;
DO $$ BEGIN
  INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, expires_at)
  VALUES (gen_random_uuid(), (SELECT id FROM flash_sale_items WHERE dish_id = 2), 2, 30000, 0, now() + interval '10 min');
  RAISE EXCEPTION 'SAI: lượt giữ có số lượng 0';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: số lượng của lượt giữ phải lớn hơn 0'; END $$;
DO $$ BEGIN
  INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, expires_at)
  VALUES (gen_random_uuid(), (SELECT id FROM flash_sale_items WHERE dish_id = 2), 2, 30000, 100, now() + interval '10 min');
  RAISE EXCEPTION 'SAI: lượt giữ có số lượng 100';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: số lượng của lượt giữ tối đa 99 (khớp order_items)'; END $$;
-- Khách 2 giữ 3 suất (đúng hạn mức) trong một lượt giữ
INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, expires_at)
SELECT gen_random_uuid(), id, 2, 30000, 3, now() + interval '10 min' FROM flash_sale_items WHERE dish_id = 2;
UPDATE flash_sale_items SET sold_quantity = sold_quantity + 3 WHERE dish_id = 2;
DO $$ BEGIN
  INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, expires_at)
  VALUES (gen_random_uuid(), (SELECT id FROM flash_sale_items WHERE dish_id = 2), 2, 30000, 1, now() + interval '10 min');
  RAISE EXCEPTION 'SAI: 1 khách có 2 lượt giữ cùng món dù mỗi lượt nhỏ';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: mỗi khách chỉ 1 lượt giữ mỗi món, dù mua nhiều suất'; END $$;
DO $$ BEGIN
  UPDATE flash_sale_items SET sold_quantity = sold_quantity + 8 WHERE dish_id = 2;
  RAISE EXCEPTION 'SAI: giữ vượt tổng số suất bằng lượt giữ nhiều suất';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: DB chặn oversell khi lượt giữ có nhiều suất'; END $$;
-- Đối soát tính theo tổng quantity: total 10 − Redis còn 7 − DB đang giữ 3 = 0
INSERT INTO flash_sale_reconciliations (item_id, total_quantity, redis_remaining, db_active_count)
SELECT i.id, i.total_quantity, 7, COALESCE(sum(r.quantity) FILTER (WHERE r.status <> 'RELEASED'), 0)
FROM flash_sale_items i LEFT JOIN flash_sale_reservations r ON r.item_id = i.id
WHERE i.dish_id = 2 GROUP BY i.id;
DO $$ BEGIN
  IF (SELECT difference FROM flash_sale_reconciliations ORDER BY id DESC LIMIT 1) = 0
  THEN RAISE NOTICE 'OK: đối soát khớp khi lượt giữ có nhiều suất (difference = 0)';
  ELSE RAISE EXCEPTION 'SAI: đối soát lệch với lượt giữ nhiều suất'; END IF; END $$;

-- Gỡ món khỏi phiên (chốt 2026-10-28): REMOVED phải có lý do; lượt giữ đã có vẫn hợp lệ
DO $$ BEGIN
  UPDATE flash_sale_items SET status = 'REMOVED' WHERE dish_id = 2;
  RAISE EXCEPTION 'SAI: gỡ món khỏi phiên mà không có lý do';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: gỡ món khỏi phiên phải có lý do'; END $$;
UPDATE flash_sale_items SET status = 'REMOVED', review_note = 'Món vi phạm', reviewed_by = 1, reviewed_at = now()
WHERE dish_id = 2;
DO $$ BEGIN
  IF (SELECT count(*) FROM flash_sale_reservations r JOIN flash_sale_items i ON i.id = r.item_id
      WHERE i.dish_id = 2 AND r.status = 'RESERVED' AND r.quantity = 3) = 1
  THEN RAISE NOTICE 'OK: gỡ món không đụng đến lượt giữ đã có (vẫn hợp lệ)';
  ELSE RAISE EXCEPTION 'SAI: lượt giữ bị ảnh hưởng khi gỡ món'; END IF; END $$;
INSERT INTO flash_sale_reconciliations (item_id, total_quantity, redis_remaining, db_active_count)
SELECT i.id, i.total_quantity, 7, COALESCE(sum(r.quantity) FILTER (WHERE r.status <> 'RELEASED'), 0)
FROM flash_sale_items i LEFT JOIN flash_sale_reservations r ON r.item_id = i.id
WHERE i.dish_id = 2 GROUP BY i.id;
DO $$ BEGIN
  IF (SELECT difference FROM flash_sale_reconciliations ORDER BY id DESC LIMIT 1) = 0
  THEN RAISE NOTICE 'OK: đối soát vẫn khớp sau khi gỡ món (difference = 0)';
  ELSE RAISE EXCEPTION 'SAI: đối soát lệch sau khi gỡ món'; END IF; END $$;

-- ########################## notification_db ##########################
\connect notification_db
INSERT INTO user_contacts VALUES (2, 'an.nguyen@example.com', 'Nguyễn Văn An', now());
INSERT INTO notifications (recipient_id, type, title, content, reference_type, reference_id, source_event_id)
VALUES (2, 'ORDER_COMPLETED', 'Đơn DH2610190001 đã giao', 'Chúc bạn ngon miệng! Hãy đánh giá món ăn.', 'ORDER', 1,
        '9b2f4c1d-2222-4d4d-8b8b-000000000001');
DO $$ BEGIN
  INSERT INTO notifications (recipient_id, type, title, content, reference_type, reference_id, source_event_id)
  VALUES (2, 'ORDER_COMPLETED', 'Trùng', 'Trùng', 'ORDER', 1, '9b2f4c1d-2222-4d4d-8b8b-000000000001');
  RAISE EXCEPTION 'SAI: 1 sự kiện tạo 2 thông báo cho cùng người';
EXCEPTION WHEN unique_violation THEN RAISE NOTICE 'OK: sự kiện lặp không tạo thông báo trùng'; END $$;
DO $$ BEGIN
  UPDATE notifications SET is_read = true WHERE id = 1;
  RAISE EXCEPTION 'SAI: đã đọc mà không có thời điểm đọc';
EXCEPTION WHEN check_violation THEN RAISE NOTICE 'OK: đánh dấu đã đọc phải có read_at'; END $$;