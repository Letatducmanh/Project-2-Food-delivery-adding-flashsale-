-- =====================================================================
-- restaurant_db  ·  V2__seed_cuisine_types.sql
-- 12 loại hình quán cố định (đã chốt trong kế hoạch, mục 4).
-- Khi chưa làm UC33 (Could), muốn đổi danh sách thì thêm migration V3.
-- =====================================================================
INSERT INTO cuisine_types (name, slug, icon, display_order) VALUES
    ('Cơm',                    'com',             '/icons/cuisine/com.svg',             1),
    ('Bún, phở, miến',         'bun-pho-mien',    '/icons/cuisine/bun-pho-mien.svg',    2),
    ('Bánh mì, xôi',           'banh-mi-xoi',     '/icons/cuisine/banh-mi-xoi.svg',     3),
    ('Đồ ăn vặt',              'do-an-vat',       '/icons/cuisine/do-an-vat.svg',       4),
    ('Trà sữa, đồ uống',       'tra-sua-do-uong', '/icons/cuisine/tra-sua-do-uong.svg', 5),
    ('Cà phê',                 'ca-phe',          '/icons/cuisine/ca-phe.svg',          6),
    ('Lẩu, nướng',             'lau-nuong',       '/icons/cuisine/lau-nuong.svg',       7),
    ('Gà rán, đồ ăn nhanh',    'ga-ran-fastfood', '/icons/cuisine/ga-ran-fastfood.svg', 8),
    ('Pizza, món Âu',          'pizza-mon-au',    '/icons/cuisine/pizza-mon-au.svg',    9),
    ('Món chay',               'mon-chay',        '/icons/cuisine/mon-chay.svg',        10),
    ('Bánh ngọt, tráng miệng', 'banh-ngot',       '/icons/cuisine/banh-ngot.svg',       11),
    ('Hải sản',                'hai-san',         '/icons/cuisine/hai-san.svg',         12);
