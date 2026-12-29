<#
.SYNOPSIS
  Tạo dữ liệu mẫu cho môi trường dev: 12 quán (mỗi quán một chủ quán riêng) kèm thực đơn, đi qua API của Gateway.

.DESCRIPTION
  Đáp ứng docs/frontend-quy-luat-giao-dien.md mục 11.1 (dữ liệu mẫu thật): 12 quán phủ đủ 12 loại hình đã nạp sẵn (đọc từ
  GET /cuisine-types), 3 quán có loại hình thứ hai, phí giao từ 0 đến 25.000 đồng khác nhau, mỗi quán có 8–12 món chia 2–4 danh
  mục, giá là bội số của 1.000 đồng trong khoảng 15.000–150.000. Mọi thứ đi qua đúng quy tắc nghiệp vụ: đăng ký chủ quán, nộp hồ sơ
  kèm giấy tờ giả, Admin duyệt giấy tờ, hồ sơ và món qua API Admin. KHÔNG INSERT thẳng vào database.

  Tài khoản chủ quán: mau.quan01@example.com … mau.quan12@example.com (mật khẩu -SeedPassword). Tiền tố "mau." được
  clean-test-data.ps1 luôn giữ lại.

  Các ca biên có trong dữ liệu (quán 1…12):
    (a) quán 12 nộp hồ sơ xong nhưng để PENDING (API chặn thêm món cho quán chưa duyệt nên quán này không có món);
    (b) quán 11 đã duyệt rồi chuyển sang tạm ngưng nhận đơn (PAUSED);
    (c) quán 10 đã duyệt nhưng mọi món đều PENDING;
    (d) quán 1 có một món tên rất dài (gần đúng giới hạn 150 ký tự);
    (e) quán 2 có 2 món hết (available = false);
    (f) quán 3 có 3 món PENDING;
    (g) quán 4 có 1 món REJECTED và 1 món REMOVED, đều kèm lý do;
    (h) quán 5 có 1 món không thuộc danh mục nào;
    (i) quán 6 có 1 món đã xóa mềm (món này không hiện qua API; nằm ngoài 8–12 món hiển thị).

  Chạy lại được nhiều lần: tài khoản, quán, danh mục, món đã có (theo email, tên quán của chủ quán, tên danh mục, tên món) thì bỏ
  qua; món dở dang (đã tạo mà chưa duyệt) được làm tiếp cho đúng trạng thái mong muốn. Ngoại lệ nhỏ: món xóa mềm của quán 6 không
  thấy được qua API nên nếu lần chạy trước dừng đúng giữa lúc quán 6 chưa có món nào khác, lần sau có thể tạo thêm một món xóa
  mềm nữa (vô hình với người dùng).

  Điều kiện: hạ tầng và ba service (api-gateway, identity-service, restaurant-service) đang chạy. Script KHÔNG tự khởi động service.

  Ảnh món: nếu có scripts/seed/anh/<tên-món-không-dấu-nối-bằng-gạch>.jpg hoặc .png thì dùng; không thì sinh ảnh giữ chỗ trung
  tính (nền nhạt có tên món, JPEG). Xem scripts/seed/anh/README.md.

  Ảnh và mô tả quán (tính năng 007, FR-017): quán 1–11 có logo và ảnh bìa, lấy từ scripts/seed/anh/quan/quan-NN-logo.jpg và
  quan-NN-bia.jpg; thiếu tệp nào thì sinh ảnh giữ chỗ cho tệp đó (JPEG 256×256 hoặc 1200×400: nền nhạt, tên quán, chữ "Ảnh giữ
  chỗ"). Quán cũng có mô tả 1–3 câu. Ảnh và mô tả đặt qua PUT /restaurants/me/logo, /cover, /description sau khi quán đã duyệt và đã
  đặt tình trạng nhận đơn. Idempotent: đã có logo, ảnh bìa và đúng mô tả thì bỏ qua (chạy lại không đổi version). Quán 12 (PENDING)
  bị khóa nên cố ý không có ảnh và mô tả.

  Chế độ -WhatIf: chỉ in kế hoạch (và đọc danh sách loại hình công khai); không đăng nhập, không ghi gì, không cần mật khẩu.

  Số điện thoại và địa chỉ là giả: điện thoại dạng 0900 1xx xxx (quán), 0900 2xx xxx (chủ quán); địa chỉ là hẻm và số nhà tự đặt.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER SeedPassword
  Mật khẩu chung của 12 tài khoản chủ quán mẫu. Mặc định biến môi trường SEED_PASSWORD. Quy tắc của identity-service:
  8–64 ký tự ASCII in được, không dấu cách, có ít nhất một chữ cái và một chữ số. Không được ghi vào tệp trong repo, không được in ra.

.PARAMETER AdminPassword
  Mật khẩu của Admin có sẵn (admin@giaodoan.local). Mặc định biến môi trường SMOKE_ADMIN_PASSWORD. Không được in ra.
#>
[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$SeedPassword = $env:SEED_PASSWORD,
    [string]$AdminPassword = $env:SMOKE_ADMIN_PASSWORD
)

$isPlan = [bool]$WhatIfPreference
$WhatIfPreference = $false            # để New-Item, Remove-Item bên dưới vẫn chạy thật; chế độ xem kế hoạch tự xử lý bằng $isPlan
$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = New-Object System.Text.UTF8Encoding($false)

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$seedImgDir = Join-Path $PSScriptRoot 'seed/anh'
$adminEmail = 'admin@giaodoan.local'
$MiB = 1048576

# ---------------------------------------------------------------------------------------------------------------
# Dữ liệu mẫu
# Mỗi món: @(tên, mô tả một dòng, giá, danh mục ('' = không danh mục), cờ tùy chọn)
# Cờ: 'P' = để PENDING; 'R:lý do' = bị từ chối; 'X:lý do' = bị gỡ; 'H' = hết món; 'D' = xóa mềm. Không cờ = đã duyệt, còn món.
# ---------------------------------------------------------------------------------------------------------------

$longDishName = 'Cơm niêu cá kho tộ ăn kèm canh chua rau muống, đậu hũ sốt cà chua, rau luộc chấm kho quẹt, dưa leo muối chua ngọt và trứng chiên cho hai người ăn tối'

$Restaurants = @(
    @{ N = 1; Name = 'Cơm Niêu Hương Sen'; OwnerName = 'Nguyễn Thị Hương'; Street = '27/4 Hẻm 214 Lê Văn Thọ'; Ward = 'Phường 11'
        Fee = 15000; Cuisines = @(1, 10); Categories = @('Cơm niêu', 'Món thêm', 'Đồ uống')
        Dishes = @(
            @('Cơm niêu cá kho tộ', 'Cá lóc kho tộ đậm vị, cơm niêu cháy giòn dưới đáy', 65000, 'Cơm niêu'),
            @('Cơm niêu thịt kho trứng', 'Thịt ba chỉ kho nước dừa với trứng vịt', 59000, 'Cơm niêu'),
            @('Cơm niêu sườn rim mặn ngọt', 'Sườn non rim cháy cạnh, ăn kèm dưa leo', 69000, 'Cơm niêu'),
            @('Cơm niêu gà nướng sả', 'Đùi gà ướp sả ớt nướng than, da giòn', 72000, 'Cơm niêu'),
            @('Cơm niêu chay nấm đùi gà', 'Nấm đùi gà sốt tiêu xanh, rau củ xào thập cẩm', 58000, 'Cơm niêu'),
            @($longDishName, 'Phần ăn đầy đủ cho hai người, đủ món mặn, canh và rau', 149000, 'Cơm niêu'),
            @('Canh chua cá lóc', 'Cá lóc nấu me, thơm, cà chua, bạc hà', 45000, 'Món thêm'),
            @('Đậu hũ sốt cà chua', 'Đậu hũ non chiên vàng sốt cà chua hành lá', 35000, 'Món thêm'),
            @('Rau muống xào tỏi', 'Rau muống xào lửa lớn, tỏi phi thơm', 30000, 'Món thêm'),
            @('Trứng chiên hành', 'Trứng gà ta chiên hành lá, vàng giòn mép', 20000, 'Món thêm'),
            @('Nước sấu đá', 'Sấu ngâm đường phèn, uống lạnh', 22000, 'Đồ uống'),
            @('Trà tắc mật ong', 'Tắc tươi vắt với mật ong rừng', 25000, 'Đồ uống')
        ) },
    @{ N = 2; Name = 'Phở Bát Đá Ông Tư'; OwnerName = 'Trần Văn Tư'; Street = '85 Đường Số 7'; Ward = 'Phường Tân Phong'
        Fee = 10000; Cuisines = @(2); Categories = @('Phở và bún', 'Món thêm', 'Đồ uống')
        Dishes = @(
            @('Phở bò tái nạm', 'Nước dùng hầm xương 12 tiếng, bò tái và nạm gân', 55000, 'Phở và bún'),
            @('Phở bò đặc biệt', 'Tái, nạm, gầu, gân, sách đủ vị', 69000, 'Phở và bún'),
            @('Phở gà ta', 'Gà ta xé phay, hành lá, lá chanh', 52000, 'Phở và bún'),
            @('Bún bò Huế giò heo', 'Sả, mắm ruốc, giò heo hầm mềm, chả cua', 59000, 'Phở và bún'),
            @('Bún riêu cua đồng', 'Riêu cua đồng, đậu hũ chiên, cà chua, huyết', 52000, 'Phở và bún'),
            @('Miến gà xé', 'Miến dong dai, gà ta xé, nấm mèo', 48000, 'Phở và bún', 'H'),
            @('Hủ tiếu Nam Vang', 'Tôm, thịt bằm, tim gan, nước dùng ngọt thanh', 58000, 'Phở và bún', 'H'),
            @('Quẩy giòn (3 cái)', 'Quẩy chiên mới, chấm nước dùng', 15000, 'Món thêm'),
            @('Thêm bò viên (5 viên)', 'Bò viên gân giòn sần sật', 25000, 'Món thêm'),
            @('Trà đắng giải nhiệt', 'Trà đắng ướp lạnh, ít đường', 15000, 'Đồ uống')
        ) },
    @{ N = 3; Name = 'Bánh Mì Cô Hai Lúa'; OwnerName = 'Lê Thị Hai'; Street = '12/9 Hẻm 45 Phan Văn Trị'; Ward = 'Phường 5'
        Fee = 5000; Cuisines = @(3); Categories = @('Bánh mì', 'Xôi', 'Đồ uống')
        Dishes = @(
            @('Bánh mì thịt nướng', 'Thịt heo nướng than, đồ chua, rau thơm, sốt tương', 25000, 'Bánh mì'),
            @('Bánh mì chả lụa pate', 'Chả lụa, pate gan, bơ béo, dưa leo', 22000, 'Bánh mì'),
            @('Bánh mì xíu mại', 'Xíu mại viên sốt cà, chan nước sốt nóng', 28000, 'Bánh mì'),
            @('Bánh mì ốp la', 'Hai trứng ốp la lòng đào, tiêu, nước tương', 20000, 'Bánh mì'),
            @('Bánh mì heo quay', 'Heo quay da giòn, hành ngò, tương ớt', 30000, 'Bánh mì', 'P'),
            @('Xôi mặn thập cẩm', 'Xôi dẻo, lạp xưởng, trứng cút, chà bông, hành phi', 35000, 'Xôi'),
            @('Xôi gà xé', 'Xôi trắng, gà xé, hành phi, nước mỡ gà', 32000, 'Xôi'),
            @('Xôi đậu xanh ruốc', 'Đậu xanh nấu nhuyễn, ruốc, mỡ hành', 20000, 'Xôi', 'P'),
            @('Xôi bắp mỡ hành', 'Bắp nếp nấu xôi, mỡ hành, muối mè', 18000, 'Xôi', 'P'),
            @('Sữa đậu nành nóng', 'Đậu nành nấu tại quán, ít đường', 15000, 'Đồ uống')
        ) },
    @{ N = 4; Name = 'Trạm Ăn Vặt Hẻm 12'; OwnerName = 'Phạm Quốc Bảo'; Street = '146 Hẻm 12 Nguyễn Thị Thập'; Ward = 'Phường Tân Phú'
        Fee = 8000; Cuisines = @(4); Categories = @('Chiên giòn', 'Trộn và lắc', 'Món cuốn và ngâm')
        Dishes = @(
            @('Cá viên chiên', 'Cá viên chiên giòn, chấm tương ớt chua ngọt', 22000, 'Chiên giòn'),
            @('Phô mai que', 'Phô mai kéo sợi, bọc bột giòn rụm', 30000, 'Chiên giòn'),
            @('Khoai tây lắc', 'Khoai tây chiên lắc bột phô mai', 27000, 'Chiên giòn'),
            @('Nem chua rán', 'Nem chua Thanh Hóa chiên vàng, ăn kèm tương ớt', 32000, 'Chiên giòn'),
            @('Bắp xào bơ tép', 'Bắp ngọt xào bơ, tép khô, hành phi', 25000, 'Trộn và lắc'),
            @('Bánh tráng trộn', 'Bánh tráng, xoài, trứng cút, khô bò, rau răm', 25000, 'Trộn và lắc'),
            @('Bánh tráng nướng trứng', 'Bánh tráng nướng than, trứng, hành, xúc xích', 20000, 'Trộn và lắc'),
            @('Xoài lắc muối tôm', 'Xoài xanh giòn lắc muối tôm Tây Ninh', 28000, 'Trộn và lắc'),
            @('Gỏi cuốn tôm thịt', 'Tôm, thịt luộc, bún, rau sống, nước mắm pha', 30000, 'Món cuốn và ngâm', 'R:Ảnh món không rõ, mô tả chưa khớp với món thực tế'),
            @('Chân gà sả tắc', 'Chân gà rút xương ngâm sả tắc cay nhẹ', 45000, 'Món cuốn và ngâm', 'X:Món vi phạm quy định về nguồn gốc nguyên liệu')
        ) },
    @{ N = 5; Name = 'Trà Sữa Mây Chiều'; OwnerName = 'Đặng Thu Trang'; Street = '33 Đường Số 18'; Ward = 'Phường Hiệp Bình Chánh'
        Fee = 12000; Cuisines = @(5); Categories = @('Trà sữa', 'Trà trái cây', 'Topping')
        Dishes = @(
            @('Trà sữa trân châu đường đen', 'Trân châu nấu mới mỗi giờ, sữa tươi béo nhẹ', 42000, 'Trà sữa'),
            @('Trà sữa oolong nướng', 'Oolong rang củi, thơm khói nhẹ, vị hậu ngọt', 40000, 'Trà sữa'),
            @('Trà sữa matcha', 'Matcha Nhật xay mịn, ít ngọt', 45000, 'Trà sữa'),
            @('Hồng trà sữa pudding', 'Hồng trà đậm, pudding trứng mềm', 42000, 'Trà sữa'),
            @('Sữa tươi trân châu đường đen', 'Sữa tươi nguyên kem, không trà', 48000, 'Trà sữa'),
            @('Trà đào cam sả', 'Đào miếng, cam vàng, sả đập dập', 45000, 'Trà trái cây'),
            @('Trà vải hoa hồng', 'Vải thiều, cánh hồng sấy, trà lài', 45000, 'Trà trái cây'),
            @('Trà dâu tằm lắc', 'Dâu tằm Đà Lạt lắc đá, chua ngọt', 48000, 'Trà trái cây'),
            @('Thêm kem cheese', 'Lớp kem phô mai béo mặn phủ mặt ly', 15000, 'Topping'),
            @('Combo 2 ly trà sữa size L', 'Chọn hai vị trà sữa bất kỳ, tặng thêm topping', 99000, '')
        ) },
    @{ N = 6; Name = 'Cà Phê Hiên Nắng'; OwnerName = 'Võ Minh Khôi'; Street = '9/2 Hẻm 98 Trần Quang Diệu'; Ward = 'Phường 14'
        Fee = 0; Cuisines = @(6); Categories = @('Cà phê', 'Trà và nước', 'Bánh ngọt')
        Dishes = @(
            @('Cà phê sữa đá', 'Robusta rang mộc pha phin, sữa đặc', 29000, 'Cà phê'),
            @('Bạc xỉu', 'Nhiều sữa, ít cà phê, vị ngọt dịu', 32000, 'Cà phê'),
            @('Cà phê muối', 'Lớp kem muối mặn béo phủ cà phê sữa', 35000, 'Cà phê'),
            @('Cold brew cam vàng', 'Cà phê ủ lạnh 18 tiếng, nước cam vàng', 45000, 'Cà phê'),
            @('Cà phê đen đá', 'Đậm, đắng, không đường', 25000, 'Cà phê'),
            @('Cappuccino', 'Espresso, sữa nóng đánh bọt mịn', 49000, 'Cà phê'),
            @('Trà hoa cúc mật ong', 'Hoa cúc khô, mật ong rừng, uống nóng hoặc lạnh', 38000, 'Trà và nước'),
            @('Matcha latte', 'Matcha pha sữa tươi, đá viên', 49000, 'Trà và nước'),
            @('Bánh flan caramel', 'Flan trứng sữa, caramel đắng nhẹ', 25000, 'Bánh ngọt'),
            @('Croissant bơ', 'Bánh sừng bò nướng mới, bơ Pháp', 35000, 'Bánh ngọt'),
            @('Cà phê dừa (ngưng bán)', 'Cà phê xay cùng sinh tố dừa, đã ngưng theo mùa', 39000, 'Cà phê', 'D')
        ) },
    @{ N = 7; Name = 'Lẩu Nướng Bếp Than Hoa'; OwnerName = 'Hoàng Văn Lộc'; Street = '205 Đường Số 3'; Ward = 'Phường Bình Trưng Tây'
        Fee = 22000; Cuisines = @(7, 12); Categories = @('Lẩu', 'Nướng và hấp', 'Món kèm')
        Dishes = @(
            @('Lẩu Thái chua cay (1 người)', 'Nước lẩu tom yum, tôm, mực, nấm', 99000, 'Lẩu'),
            @('Lẩu bò nhúng dấm (2 người)', 'Bò Úc thái mỏng nhúng nước dấm, rau sống', 149000, 'Lẩu'),
            @('Lẩu nấm chay (1 người)', 'Năm loại nấm tươi, rau củ, nước dùng ngọt thanh', 89000, 'Lẩu'),
            @('Lẩu cá kèo lá giang (2 người)', 'Cá kèo tươi nấu lá giang, ăn kèm bún', 145000, 'Lẩu'),
            @('Ba chỉ bò Mỹ nướng', 'Ba chỉ bò cuộn, ướp sốt tiêu đen', 99000, 'Nướng và hấp'),
            @('Sườn heo nướng mật ong', 'Sườn cọng ướp mật ong, nướng than hoa', 89000, 'Nướng và hấp'),
            @('Mực nướng sa tế', 'Mực lá tươi nướng, phết sa tế tỏi ớt', 120000, 'Nướng và hấp'),
            @('Tôm sú nướng muối ớt', 'Tôm sú size lớn, muối ớt xanh', 135000, 'Nướng và hấp'),
            @('Nghêu hấp sả', 'Nghêu tươi hấp sả ớt, nước chấm me', 65000, 'Nướng và hấp'),
            @('Rau nhúng lẩu', 'Rau muống, cải thảo, nấm, bắp non', 35000, 'Món kèm'),
            @('Bún tươi thêm', 'Phần bún tươi nhúng lẩu', 15000, 'Món kèm'),
            @('Nước mía sấu', 'Nước mía ép tươi, sấu dầm', 25000, 'Món kèm')
        ) },
    @{ N = 8; Name = 'Gà Rán Mắm Tỏi Cậu Út'; OwnerName = 'Bùi Thanh Tùng'; Street = '71 Hẻm 330 Tân Kỳ Tân Quý'; Ward = 'Phường Sơn Kỳ'
        Fee = 18000; Cuisines = @(8); Categories = @('Gà rán', 'Burger và cơm', 'Món kèm')
        Dishes = @(
            @('Gà rán giòn (1 miếng)', 'Đùi hoặc ức gà tẩm bột chiên giòn', 35000, 'Gà rán'),
            @('Gà rán sốt mắm tỏi (3 miếng)', 'Gà rán đảo sốt mắm tỏi ớt', 89000, 'Gà rán'),
            @('Gà không xương sốt phô mai', 'Gà phi lê chiên, sốt phô mai béo', 69000, 'Gà rán'),
            @('Cánh gà BBQ (6 cánh)', 'Cánh gà nướng sốt BBQ khói', 79000, 'Gà rán'),
            @('Burger gà giòn', 'Gà giòn, xà lách, sốt mayonnaise', 45000, 'Burger và cơm'),
            @('Burger bò phô mai', 'Bò xay nướng, phô mai tan chảy, dưa chua', 55000, 'Burger và cơm'),
            @('Cơm gà teriyaki', 'Gà cắt miếng sốt teriyaki, cơm trắng, rau củ', 52000, 'Burger và cơm'),
            @('Khoai tây chiên lớn', 'Khoai cắt sợi chiên vàng, rắc muối', 29000, 'Món kèm'),
            @('Salad bắp cải', 'Bắp cải tím trắng, cà rốt, sốt kem chua', 20000, 'Món kèm'),
            @('Trà chanh mật ong', 'Chanh tươi, mật ong, đá viên', 22000, 'Món kèm')
        ) },
    @{ N = 9; Name = 'Piazza Nhỏ Pizza và Mì Ý'; OwnerName = 'Ngô Thị Lan Anh'; Street = '18 Đường Số 11'; Ward = 'Phường Thảo Điền'
        Fee = 20000; Cuisines = @(9, 11); Categories = @('Pizza', 'Mì Ý', 'Khai vị và tráng miệng')
        Dishes = @(
            @('Pizza hải sản 12 inch', 'Tôm, mực, nghêu, sốt cà chua và phô mai mozzarella', 139000, 'Pizza'),
            @('Pizza bò phô mai 12 inch', 'Bò bằm, hành tây, ba loại phô mai', 129000, 'Pizza'),
            @('Pizza margherita 12 inch', 'Cà chua, mozzarella, húng quế tươi', 99000, 'Pizza'),
            @('Pizza nấm thịt xông khói', 'Nấm tươi, thịt xông khói, phô mai kéo sợi', 119000, 'Pizza'),
            @('Mì Ý bò bằm', 'Sốt bolognese ninh chậm, phô mai bào', 69000, 'Mì Ý'),
            @('Mì Ý kem nấm', 'Sốt kem tươi, nấm mix, tiêu đen', 65000, 'Mì Ý'),
            @('Mì Ý hải sản sốt cà', 'Tôm, mực, sốt cà chua tỏi', 85000, 'Mì Ý'),
            @('Salad Caesar gà', 'Xà lách romaine, gà nướng, bánh mì nướng giòn', 55000, 'Khai vị và tráng miệng'),
            @('Súp bí đỏ kem', 'Bí đỏ nghiền với kem tươi, ăn kèm bánh mì', 39000, 'Khai vị và tráng miệng'),
            @('Tiramisu', 'Bánh tiramisu lạnh, cacao đắng', 45000, 'Khai vị và tráng miệng'),
            @('Panna cotta dâu', 'Panna cotta mềm mịn, sốt dâu tươi', 42000, 'Khai vị và tráng miệng')
        ) },
    @{ N = 10; Name = 'Chay An Nhiên'; OwnerName = 'Phan Thị Diệu'; Street = '56/7 Hẻm 120 Quang Trung'; Ward = 'Phường 8'
        Fee = 14000; Cuisines = @(10); Categories = @('Món chính', 'Món nhẹ', 'Đồ uống và tráng miệng')
        Dishes = @(
            @('Bún riêu chay', 'Riêu đậu hũ cà chua, nấm rơm, rau sống', 45000, 'Món chính', 'P'),
            @('Cơm chiên nấm', 'Cơm chiên nấm đông cô, rau củ, nước tương', 48000, 'Món chính', 'P'),
            @('Phở chay nấm hương', 'Nước dùng củ cải, nấm hương, bắp cải', 49000, 'Món chính', 'P'),
            @('Đậu hũ sốt nấm', 'Đậu hũ non sốt nấm bào ngư, hành lá', 42000, 'Món chính', 'P'),
            @('Mì xào rau củ', 'Mì trứng xào cải, cà rốt, nấm, đậu hũ chiên', 46000, 'Món chính', 'P'),
            @('Canh nấm thập cẩm', 'Nấm linh chi, nấm mèo, rong biển, rau củ', 35000, 'Món chính', 'P'),
            @('Chả giò chay (5 cuốn)', 'Cuốn khoai môn, nấm, miến, chiên giòn', 38000, 'Món nhẹ', 'P'),
            @('Gỏi cuốn chay', 'Cuốn rau sống, đậu hũ, bún, chấm tương đậu', 30000, 'Món nhẹ', 'P'),
            @('Sữa hạt sen', 'Hạt sen nấu nhuyễn, ít ngọt, uống lạnh', 28000, 'Đồ uống và tráng miệng', 'P'),
            @('Chè dưỡng nhan chay', 'Táo đỏ, kỷ tử, hạt sen, nhựa đào', 25000, 'Đồ uống và tráng miệng', 'P')
        ) },
    @{ N = 11; Name = 'Tiệm Bánh Hạt Dẻ'; OwnerName = 'Trương Mỹ Linh'; Street = '102 Đường Số 22'; Ward = 'Phường Phước Long B'
        Fee = 25000; Cuisines = @(11); Categories = @('Bánh ngọt', 'Tráng miệng', 'Đồ uống'); PausedAfterApproval = $true
        Dishes = @(
            @('Bánh bông lan trứng muối', 'Bông lan mềm, sốt trứng muối, chà bông', 35000, 'Bánh ngọt'),
            @('Bánh su kem (6 cái)', 'Vỏ su giòn nhẹ, kem custard vani', 45000, 'Bánh ngọt'),
            @('Bánh mousse chanh dây', 'Mousse chua ngọt, đế bánh quy bơ', 48000, 'Bánh ngọt'),
            @('Cheesecake dâu', 'Phô mai kem nướng, mứt dâu tây', 52000, 'Bánh ngọt'),
            @('Bánh cuộn matcha', 'Bông lan matcha cuộn kem tươi', 42000, 'Bánh ngọt'),
            @('Tiramisu ly', 'Tiramisu đóng ly, cacao và cà phê', 38000, 'Tráng miệng'),
            @('Chè khúc bạch', 'Khúc bạch phô mai, vải, hạnh nhân lát', 32000, 'Tráng miệng'),
            @('Sữa chua nếp cẩm', 'Sữa chua dẻo, nếp cẩm, nước cốt dừa', 28000, 'Tráng miệng'),
            @('Panna cotta xoài', 'Panna cotta, xoài chín, bạc hà', 35000, 'Tráng miệng'),
            @('Nước ép cam tươi', 'Cam sành vắt tươi, không đường', 35000, 'Đồ uống')
        ) },
    @{ N = 12; Name = 'Hải Sản Biển Xanh'; OwnerName = 'Lý Văn Hải'; Street = '4 Hẻm 77 Võ Văn Ngân'; Ward = 'Phường Linh Chiểu'
        Fee = 24000; Cuisines = @(12); Categories = @(); PendingOnly = $true
        Dishes = @() }
)

$RestaurantPhoneBase = 900100000   # quán: 0900 1xx xxx
$OwnerPhoneBase = 900200000        # chủ quán: 0900 2xx xxx
foreach ($r in $Restaurants) {
    $r.Email = ('mau.quan{0:00}@example.com' -f $r.N)
    $r.Phone = '0' + [string]($RestaurantPhoneBase + $r.N)
    $r.OwnerPhone = '0' + [string]($OwnerPhoneBase + $r.N)
    $r.Province = 'TP. Hồ Chí Minh'
}

# Mô tả quán (tính năng 007, FR-017): 1–3 câu, không quá 500 ký tự, đã ở dạng chuẩn hóa (không khoảng trắng hai đầu, xuống dòng
# là `n) để so sánh y hệt với giá trị đã lưu. Quán 12 (PENDING) cố ý không có mô tả và ảnh.
$Descriptions = @{
    1  = 'Cơm niêu nấu từng nồi đất, cháy giòn dưới đáy. Món kho và món canh đổi theo mùa.'
    2  = "Phở bát đá giữ nóng tới thìa cuối.`nNước dùng hầm xương bò 12 tiếng, không dùng bột ngọt."
    3  = 'Bánh mì nướng lại bằng lò than mỗi sáng, nhân làm tại quán. Xôi nấu nếp cái hoa vàng.'
    4  = 'Đồ ăn vặt chiên tại chỗ, giao nóng giòn. Nước chấm và tương ớt pha theo công thức riêng.'
    5  = "Trà ủ lạnh mỗi ngày, trân châu nấu mới từng mẻ.`nĐường và đá chọn theo ý bạn."
    6  = 'Cà phê rang mộc, pha phin hoặc máy. Một góc hiên nhỏ cho buổi sáng chậm rãi.'
    7  = "Lẩu và đồ nướng than hoa cho nhóm bạn.`nThịt ướp trong ngày, rau rửa sạch ba lần.`nGọi trước một tiếng để quán chuẩn bị đủ phần."
    8  = 'Gà rán hai lần cho da giòn lâu, sốt mắm tỏi làm từ nước mắm Phú Quốc.'
    9  = 'Pizza đế mỏng nướng lò đá, mì Ý sốt nấu mới. Phô mai mozzarella kéo sợi.'
    10 = "Món chay thanh đạm từ rau củ và nấm.`nKhông dùng hành, tỏi theo yêu cầu."
    11 = 'Bánh ngọt làm trong ngày, ít đường. Tiệm đang tạm ngưng nhận đơn, mời bạn quay lại sau.'
}
foreach ($r in $Restaurants) {
    $r.Description = $(if ($r.PendingOnly) { $null } else { $Descriptions[[int]$r.N] })
}

# ---------------------------------------------------------------------------------------------------------------
# Hàm xử lý dữ liệu mẫu
# ---------------------------------------------------------------------------------------------------------------

function Get-DishSpec($d) {
    $flag = ''
    if ($d.Count -ge 5) { $flag = [string]$d[4] }
    $spec = @{ Name = ([string]$d[0]).Normalize(); Desc = [string]$d[1]; Price = [long]$d[2]; Category = ([string]$d[3]).Normalize()
        State = 'APPROVED'; Reason = ''; Avail = $true; Delete = $false }
    if ($flag -eq 'P') { $spec.State = 'PENDING' }
    elseif ($flag -eq 'H') { $spec.Avail = $false }
    elseif ($flag -eq 'D') { $spec.Delete = $true }
    elseif ($flag.StartsWith('R:')) { $spec.State = 'REJECTED'; $spec.Reason = $flag.Substring(2) }
    elseif ($flag.StartsWith('X:')) { $spec.State = 'REMOVED'; $spec.Reason = $flag.Substring(2) }
    elseif ($flag -ne '') { throw "Cờ món không hợp lệ: '$flag' ($($d[0]))" }
    return $spec
}

# Kiểm tra dữ liệu mẫu theo đúng yêu cầu trước khi chạm vào hệ thống.
function Test-SeedData {
    $errors = New-Object System.Collections.Generic.List[string]
    if ($Restaurants.Count -ne 12) { $errors.Add("Cần 12 quán, có $($Restaurants.Count)") }
    $covered = @{}
    $twoCuisine = 0
    $fees = @{}
    foreach ($r in $Restaurants) {
        $tag = "Quán $($r.N) ($($r.Name))"
        foreach ($c in $r.Cuisines) { $covered[$c] = $true }
        if ($r.Cuisines.Count -eq 2) { $twoCuisine++ }
        if ($r.Fee -lt 0 -or $r.Fee -gt 25000 -or ($r.Fee % 1000) -ne 0) { $errors.Add("$tag phí giao $($r.Fee) ngoài 0–25.000 hoặc không là bội số của 1.000") }
        $fees[$r.Fee] = $true
        $specs = @($r.Dishes | ForEach-Object { Get-DishSpec $_ })
        $visible = @($specs | Where-Object { -not $_.Delete })
        if ($r.PendingOnly) {
            if ($specs.Count -ne 0) { $errors.Add("$tag chưa duyệt nên không được có món") }
        }
        else {
            if ($visible.Count -lt 8 -or $visible.Count -gt 12) { $errors.Add("$tag có $($visible.Count) món hiển thị, cần 8–12") }
            $usedCats = @($visible | Where-Object { $_.Category -ne '' } | ForEach-Object { $_.Category } | Sort-Object -Unique)
            if ($r.Categories.Count -lt 2 -or $r.Categories.Count -gt 4) { $errors.Add("$tag có $($r.Categories.Count) danh mục, cần 2–4") }
            foreach ($u in $usedCats) { if (@($r.Categories | Where-Object { $_.Normalize() -eq $u }).Count -eq 0) { $errors.Add("$tag dùng danh mục '$u' chưa khai báo") } }
        }
        $names = @{}
        foreach ($s in $specs) {
            if ($s.Price -lt 15000 -or $s.Price -gt 150000 -or ($s.Price % 1000) -ne 0) { $errors.Add("$tag món '$($s.Name)' giá $($s.Price) ngoài 15.000–150.000 hoặc không là bội số của 1.000") }
            if ($s.Name.Length -gt 150 -or $s.Name.Length -lt 3) { $errors.Add("$tag tên món dài $($s.Name.Length) ký tự: '$($s.Name)'") }
            if ($s.Desc.Length -gt 1000 -or $s.Desc.Length -eq 0 -or $s.Desc.Contains("`n")) { $errors.Add("$tag mô tả món '$($s.Name)' không hợp lệ (cần một dòng)") }
            if ($s.Reason.Length -gt 500) { $errors.Add("$tag lý do món '$($s.Name)' quá 500 ký tự") }
            if ($names.ContainsKey($s.Name)) { $errors.Add("$tag trùng tên món '$($s.Name)'") }
            $names[$s.Name] = $true
        }
    }
    foreach ($i in 1..12) { if (-not $covered.ContainsKey($i)) { $errors.Add("Loại hình thứ $i chưa quán nào chọn") } }
    if ($twoCuisine -ne 3) { $errors.Add("Cần đúng 3 quán có loại hình thứ hai, có $twoCuisine") }
    if ($fees.Count -ne 12) { $errors.Add("Phí giao phải khác nhau giữa các quán, chỉ có $($fees.Count) giá trị khác nhau") }

    # Các ca biên
    $q = @{}
    foreach ($r in $Restaurants) { $q[$r.N] = @($r.Dishes | ForEach-Object { Get-DishSpec $_ }) }
    if (@($q[1] | Where-Object { $_.Name.Length -ge 140 -and $_.Name.Length -le 150 }).Count -ne 1) { $errors.Add('(d) quán 1 cần đúng một món tên dài 140–150 ký tự') }
    if (@($q[2] | Where-Object { -not $_.Avail }).Count -ne 2) { $errors.Add('(e) quán 2 cần đúng 2 món hết') }
    if (@($q[3] | Where-Object { $_.State -eq 'PENDING' }).Count -ne 3) { $errors.Add('(f) quán 3 cần đúng 3 món PENDING') }
    if (@($q[4] | Where-Object { $_.State -eq 'REJECTED' -and $_.Reason }).Count -ne 1 -or @($q[4] | Where-Object { $_.State -eq 'REMOVED' -and $_.Reason }).Count -ne 1) { $errors.Add('(g) quán 4 cần 1 món REJECTED và 1 món REMOVED, đều có lý do') }
    if (@($q[5] | Where-Object { $_.Category -eq '' }).Count -ne 1) { $errors.Add('(h) quán 5 cần đúng 1 món không danh mục') }
    if (@($q[6] | Where-Object { $_.Delete }).Count -ne 1) { $errors.Add('(i) quán 6 cần đúng 1 món xóa mềm') }
    if (@($q[10] | Where-Object { $_.State -ne 'PENDING' }).Count -ne 0 -or $q[10].Count -eq 0) { $errors.Add('(c) quán 10 cần mọi món PENDING') }
    if (-not $Restaurants[10].PausedAfterApproval) { $errors.Add('(b) quán 11 cần PausedAfterApproval') }
    # Mô tả quán (007): quán công khai có mô tả 1–500 code point, đã chuẩn hóa, không ký tự điều khiển ngoài \n; quán 12 không có
    foreach ($r in $Restaurants) {
        $d = $r.Description
        if ($r.PendingOnly) { if ($null -ne $d) { $errors.Add("Quán $($r.N) chờ duyệt không được có mô tả") } ; continue }
        if (-not $d -or $d.Trim() -ne $d -or $d.Length -gt 500 -or $d -match '[\x00-\x09\x0B-\x1F\x7F]' -or $d.Contains("`r")) { $errors.Add("Quán $($r.N) mô tả trống, quá 500 ký tự, có khoảng trắng hai đầu hoặc ký tự điều khiển") }
    }
    if (-not $Restaurants[11].PendingOnly) { $errors.Add('(a) quán 12 cần PendingOnly') }
    if ($errors.Count -gt 0) { throw ("Dữ liệu mẫu trong script sai:`n  - " + ($errors -join "`n  - ")) }
}

function ConvertTo-Slug([string]$Text) {
    $n = $Text.ToLowerInvariant().Replace([string][char]0x0111, 'd').Normalize([System.Text.NormalizationForm]::FormD)
    $sb = New-Object System.Text.StringBuilder
    foreach ($ch in $n.ToCharArray()) {
        if ([System.Globalization.CharUnicodeInfo]::GetUnicodeCategory($ch) -ne [System.Globalization.UnicodeCategory]::NonSpacingMark) { [void]$sb.Append($ch) }
    }
    return ([regex]::Replace($sb.ToString(), '[^a-z0-9]+', '-')).Trim('-')
}

function Get-RealImagePath([string]$DishName) {
    $slug = ConvertTo-Slug $DishName
    foreach ($ext in @('jpg', 'png')) {
        $p = Join-Path $seedImgDir "$slug.$ext"
        if (Test-Path -LiteralPath $p) { return $p }
    }
    return $null
}

# ---------------------------------------------------------------------------------------------------------------
# Kế hoạch (-WhatIf) và kiểm tra dữ liệu
# ---------------------------------------------------------------------------------------------------------------

Test-SeedData

function Get-StateCounts($Specs) {
    $live = @($Specs | Where-Object { -not $_.Delete })
    $c = [ordered]@{ APPROVED = 0; PENDING = 0; REJECTED = 0; REMOVED = 0 }
    foreach ($s in $live) { $c[$s.State]++ }
    return $c
}

function Get-CuisineMap {
    # GET công khai, chỉ đọc. Trả mảng cuisine sắp theo displayOrder, hoặc $null nếu Gateway chưa chạy.
    try {
        $out = & curl.exe -s -S -m 15 "$rsGw/cuisine-types"
        if ($LASTEXITCODE -ne 0) { return $null }
        $arr = @(([string]($out -join '')) | ConvertFrom-Json)
        return @($arr | Sort-Object displayOrder)
    }
    catch { return $null }
}

# Bảng chữ tự dựng: Format-Table của PowerShell 5.1 âm thầm bỏ cột khi bề rộng cửa sổ hẹp.
function Write-Grid($Rows, [string[]]$Cols) {
    $list = @($Rows)
    $widths = @{}
    foreach ($c in $Cols) {
        $w = $c.Length
        foreach ($r in $list) { $len = ([string]$r.$c).Length; if ($len -gt $w) { $w = $len } }
        $widths[$c] = $w
    }
    Write-Host (($Cols | ForEach-Object { $_.PadRight($widths[$_]) }) -join '  ') -ForegroundColor Cyan
    Write-Host (($Cols | ForEach-Object { '-' * $widths[$_] }) -join '  ')
    foreach ($r in $list) {
        $cells = foreach ($c in $Cols) {
            $v = $r.$c
            if ($v -is [int] -or $v -is [long]) { ([string]$v).PadLeft($widths[$c]) } else { ([string]$v).PadRight($widths[$c]) }
        }
        Write-Host ($cells -join '  ')
    }
}

function Write-Plan {
    Write-Host ''
    Write-Host '== KẾ HOẠCH (-WhatIf): chưa đăng nhập, chưa tạo gì ==' -ForegroundColor Yellow
    $cuisines = Get-CuisineMap
    if ($null -eq $cuisines -or $cuisines.Count -ne 12) {
        Write-Host '  (Gateway chưa trả danh sách loại hình; hiển thị theo thứ tự 1–12)' -ForegroundColor DarkYellow
        $cuisines = @(1..12 | ForEach-Object { [pscustomobject]@{ id = $_; name = "Loại hình #$_" } })
    }
    $haveSeedPw = -not [string]::IsNullOrEmpty($SeedPassword)
    $haveAdminPw = -not [string]::IsNullOrEmpty($AdminPassword)
    Write-Host ("Mật khẩu: SEED_PASSWORD/-SeedPassword {0}; SMOKE_ADMIN_PASSWORD/-AdminPassword {1} (không hiển thị giá trị). Khi chạy thật thiếu một trong hai là dừng." -f $(if ($haveSeedPw) { 'đã có' } else { 'CHƯA CÓ' }), $(if ($haveAdminPw) { 'đã có' } else { 'CHƯA CÓ' }))

    $existing = @()
    try {
        $out = & docker exec food-delivery-postgres-1 psql -U postgres -d identity_db -t -A -c "select email from users where email like 'mau.quan%@example.com' order by email" 2>$null
        if ($LASTEXITCODE -eq 0) { $existing = @($out | Where-Object { $_ }) }
    }
    catch { $existing = @() }
    Write-Host ("Tài khoản mau.quan* đã có trong identity_db (đọc thử, chỉ đọc): {0}/12" -f $existing.Count)

    $rows = foreach ($r in $Restaurants) {
        $specs = @($r.Dishes | ForEach-Object { Get-DishSpec $_ })
        $c = Get-StateCounts $specs
        $withReal = @($specs | Where-Object { Get-RealImagePath $_.Name }).Count
        $cu = ($r.Cuisines | ForEach-Object { $i = $_; ($cuisines | Where-Object { $_.id -eq $i -or [int]$_.displayOrder -eq $i } | Select-Object -First 1).name }) -join ' + '
        $r.CuisineText = $cu
        $status = 'APPROVED/OPEN'
        if ($r.PendingOnly) { $status = 'PENDING' }
        elseif ($r.PausedAfterApproval) { $status = 'APPROVED/PAUSED' }
        [pscustomobject]@{
            So = $r.N; Quan = $r.Name; Phi = $r.Fee; TrangThai = $status
            Mon = $specs.Count; Duyet = $c.APPROVED; Cho = $c.PENDING; TuChoi = $c.REJECTED; Go = $c.REMOVED
            Het = @($specs | Where-Object { -not $_.Avail }).Count; KhongDM = @($specs | Where-Object { $_.Category -eq '' -and -not $_.Delete }).Count
            XoaMem = @($specs | Where-Object { $_.Delete }).Count; AnhThat = $withReal
            Anh = $(if ($r.PendingOnly) { 'không (bị khóa)' } else { 'logo+bìa' })
            MoTa = $(if ($r.PendingOnly) { 'không (bị khóa)' } else { "$($r.Description.Length) ký tự" })
        }
    }
    Write-Grid $rows @("So", "Quan", "Phi", "TrangThai", "Mon", "Duyet", "Cho", "TuChoi", "Go", "Het", "KhongDM", "XoaMem", "AnhThat", "Anh", "MoTa")

    $total = ($rows | Measure-Object Mon -Sum).Sum
    $real = ($rows | Measure-Object AnhThat -Sum).Sum
    Write-Host ''
    Write-Host ("Tổng: 12 tài khoản chủ quán, 12 quán (11 duyệt, 1 chờ duyệt), 24 giấy tờ giả, {0} món ({1} có ảnh thật trong scripts/seed/anh, {2} dùng ảnh giữ chỗ)." -f $total, $real, ($total - $real))
    Write-Host 'Mỗi quán đã duyệt: Admin duyệt 2 giấy tờ rồi hồ sơ; chủ quán bật nhận đơn (quán 11 sau đó tạm ngưng); đặt logo, ảnh bìa nếu còn thiếu (ảnh trong scripts/seed/anh/quan, không có tệp thì ảnh giữ chỗ) và mô tả nếu còn thiếu hoặc khác; tạo danh mục; tạo món; Admin duyệt, từ chối hoặc gỡ món theo ca biên.'
    Write-Host 'Quán 12 (PENDING) bị khóa: cố ý không đặt ảnh và mô tả.'
    Write-Host ''
    foreach ($r in $Restaurants) {
        Write-Host ("  Quán {0,2} – {1} | {2}, {3}, {4} | ĐT {5} | chủ: {6} ({7})" -f $r.N, $r.Name, $r.Street, $r.Ward, $r.Province, $r.Phone, $r.OwnerName, $r.OwnerPhone)
        Write-Host ("           email chủ: {0}; loại hình: {1}" -f $r.Email, $r.CuisineText)
        if ($r.Categories.Count -gt 0) { Write-Host ("           danh mục: {0}" -f ($r.Categories -join '; ')) }
    }
    Write-Host ''
    Write-Host 'Ca biên: (a) quán 12 PENDING; (b) quán 11 PAUSED; (c) quán 10 món đều PENDING; (d) quán 1 món tên dài' ($longDishName.Length) 'ký tự; (e) quán 2 hai món hết; (f) quán 3 ba món PENDING; (g) quán 4 một REJECTED, một REMOVED; (h) quán 5 một món không danh mục; (i) quán 6 một món xóa mềm.'
    Write-Host 'Ghi chú: quán 12 chưa duyệt nên API chặn thêm món (RESTAURANT_STATE_INVALID); điểm sao và số lượt đánh giá không có API để đặt (đến khi làm tính năng đánh giá).'
}

if ($isPlan) {
    Write-Plan
    Write-Host ''
    Write-Host 'Kiểm tra dữ liệu mẫu trong script: đạt. (-WhatIf: không tạo gì)' -ForegroundColor Green
    exit 0
}

# ---------------------------------------------------------------------------------------------------------------
# Từ đây là chạy thật
# ---------------------------------------------------------------------------------------------------------------

if ([string]::IsNullOrEmpty($SeedPassword)) { Write-Host 'Thiếu mật khẩu chủ quán mẫu: đặt biến môi trường SEED_PASSWORD hoặc truyền -SeedPassword.' -ForegroundColor Red; exit 2 }
if ([string]::IsNullOrEmpty($AdminPassword)) { Write-Host 'Thiếu mật khẩu Admin: đặt biến môi trường SMOKE_ADMIN_PASSWORD hoặc truyền -AdminPassword.' -ForegroundColor Red; exit 2 }
if ($SeedPassword -notmatch '^[!-~]{8,64}$' -or $SeedPassword -notmatch '[A-Za-z]' -or $SeedPassword -notmatch '[0-9]') {
    Write-Host 'SeedPassword không hợp lệ: cần 8–64 ký tự ASCII in được (không dấu cách, không chữ có dấu), có ít nhất một chữ cái và một chữ số.' -ForegroundColor Red
    exit 2
}

Add-Type -AssemblyName System.Drawing
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("seed-sample-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

function Write-TextFile([string]$Text, [string]$Ext = 'txt') {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $Ext)
    [System.IO.File]::WriteAllText($path, $Text, $utf8NoBom)
    return $path
}

# Chạy curl.exe, trả @{ Status; Text; Json; Error }. Mã 429 (giới hạn tần suất của Gateway) được thử lại.
function Invoke-Curl {
    param([string[]]$CurlArgs, [string]$OutFile, [string]$Method, [string]$Url, [int]$PauseMs = 130)
    $meta = (& curl.exe @CurlArgs)
    $exit = $LASTEXITCODE
    if ($PauseMs -gt 0) { Start-Sleep -Milliseconds $PauseMs }
    if ($exit -ne 0) { return @{ Status = 0; Text = ''; Json = $null; Error = "curl.exe thoát mã $exit khi gọi $Method $Url" } }
    $text = ''
    if (Test-Path -LiteralPath $OutFile) { $text = [System.IO.File]::ReadAllText($OutFile, [System.Text.Encoding]::UTF8) }
    $json = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    return @{ Status = [int]([string]$meta).Split('|')[0]; Text = $text; Json = $json; Error = $null }
}

function Invoke-Api {
    param([string]$Method = 'POST', [string]$Url, $Body = $null, $Account = $null)
    for ($attempt = 1; $attempt -le 5; $attempt++) {
        $outFile = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.body')
        $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-w', '%{http_code}|%{time_total}')
        if ($null -ne $Body) {
            $f = Write-TextFile ($Body | ConvertTo-Json -Compress -Depth 5) 'json'
            $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + $f))
        }
        if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
        $r = Invoke-Curl -CurlArgs $curlArgs -OutFile $outFile -Method $Method -Url $Url
        if ($r.Status -ne 429) { return $r }
        Start-Sleep -Seconds (2 * $attempt)
    }
    return $r
}

# multipart/form-data: trường chữ gửi bằng -F "tên=<tệp" (giữ đúng tiếng Việt), tệp gửi bằng -F "tên=@tệp;type=..."
function Invoke-Multipart {
    param([string]$Method = 'POST', [string]$Url, $Fields = $null, $Files = $null, $Account = $null)
    for ($attempt = 1; $attempt -le 5; $attempt++) {
        $outFile = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.body')
        $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-w', '%{http_code}|%{time_total}')
        if ($null -ne $Fields) {
            foreach ($name in $Fields.Keys) {
                foreach ($value in @($Fields[$name])) { $curlArgs += @('-F', ("{0}=<{1}" -f $name, (Write-TextFile ([string]$value)))) }
            }
        }
        if ($null -ne $Files) {
            foreach ($name in $Files.Keys) {
                $f = $Files[$name]
                $part = '{0}=@"{1}"' -f $name, $f.Path
                if ($f.Type) { $part += ';type=' + $f.Type }
                $curlArgs += @('-F', $part)
            }
        }
        if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
        $r = Invoke-Curl -CurlArgs $curlArgs -OutFile $outFile -Method $Method -Url $Url
        if ($r.Status -ne 429) { return $r }
        Start-Sleep -Seconds (2 * $attempt)
    }
    return $r
}

# Gọi API, mong đợi một trong các mã; sai thì ném lỗi (không in mật khẩu: thân yêu cầu không bao giờ nằm trong thông báo).
function Assert-Status($Response, [int[]]$Expected, [string]$What) {
    if ($Response.Error) { throw "${What}: $($Response.Error)" }
    if ($Expected -notcontains $Response.Status) {
        $shown = "$($Response.Text)"
        if ($shown.Length -gt 400) { $shown = $shown.Substring(0, 400) + '…' }
        throw "${What}: mã $($Response.Status), mong đợi $($Expected -join '/'); thân: $shown"
    }
    return $Response
}

# --- Ảnh --------------------------------------------------------------------------------------------------------

$palette = @('#F3EDE4', '#EEF1EA', '#EAF0F3', '#F2ECEF', '#F1EFE6', '#EDEFF4')

function Save-Jpeg($Bitmap, [string]$Path) {
    $codec = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq 'image/jpeg' } | Select-Object -First 1
    $params = New-Object System.Drawing.Imaging.EncoderParameters(1)
    $params.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter([System.Drawing.Imaging.Encoder]::Quality, [long]82)
    $Bitmap.Save($Path, $codec, $params)
}

# Vẽ chữ xuống dòng tự động trong khung, thu nhỏ cỡ chữ đến khi vừa.
function Add-FittedText($Graphics, [string]$Text, [System.Drawing.RectangleF]$Rect, $Brush, [float]$StartSize, [float]$MinSize, [System.Drawing.FontStyle]$Style) {
    $fmt = New-Object System.Drawing.StringFormat
    $fmt.Alignment = [System.Drawing.StringAlignment]::Center
    $fmt.LineAlignment = [System.Drawing.StringAlignment]::Center
    $size = $StartSize
    while ($true) {
        $font = New-Object System.Drawing.Font('Segoe UI', $size, $Style, [System.Drawing.GraphicsUnit]::Pixel)
        $measured = $Graphics.MeasureString($Text, $font, [int]$Rect.Width, $fmt)
        if ($measured.Height -le $Rect.Height -or $size -le $MinSize) { break }
        $font.Dispose()
        $size -= 2
    }
    $Graphics.DrawString($Text, $font, $Brush, $Rect, $fmt)
    $font.Dispose()
}

function New-PlaceholderImage([string]$DishName) {
    $hash = 0
    foreach ($ch in $DishName.ToCharArray()) { $hash = ($hash * 31 + [int]$ch) % 1000003 }
    $bg = [System.Drawing.ColorTranslator]::FromHtml($palette[$hash % $palette.Count])
    $bmp = New-Object System.Drawing.Bitmap(640, 480)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    try {
        $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
        $g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
        $g.Clear($bg)
        $ink = New-Object System.Drawing.SolidBrush ([System.Drawing.ColorTranslator]::FromHtml('#3F3A34'))
        $faint = New-Object System.Drawing.SolidBrush ([System.Drawing.ColorTranslator]::FromHtml('#8B847A'))
        Add-FittedText $g $DishName (New-Object System.Drawing.RectangleF(48, 60, 544, 300)) $ink 40 16 ([System.Drawing.FontStyle]::Bold)
        Add-FittedText $g 'Ảnh giữ chỗ' (New-Object System.Drawing.RectangleF(48, 400, 544, 40)) $faint 20 20 ([System.Drawing.FontStyle]::Regular)
    }
    finally { $g.Dispose() }
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.jpg')
    Save-Jpeg $bmp $path
    $bmp.Dispose()
    return $path
}

# Trả @{ Path; Type; Source } cho ảnh món: ảnh thật nếu có và hợp lệ, không thì ảnh giữ chỗ.
function Get-DishImage([string]$DishName) {
    $real = Get-RealImagePath $DishName
    if ($real) {
        $bytes = [System.IO.File]::ReadAllBytes($real)
        $type = $null
        if ($bytes.Length -ge 3 -and $bytes[0] -eq 0xFF -and $bytes[1] -eq 0xD8 -and $bytes[2] -eq 0xFF) { $type = 'image/jpeg' }
        elseif ($bytes.Length -ge 8 -and $bytes[0] -eq 0x89 -and $bytes[1] -eq 0x50 -and $bytes[2] -eq 0x4E -and $bytes[3] -eq 0x47) { $type = 'image/png' }
        if ($type -and $bytes.Length -ge 1 -and $bytes.Length -le (5 * $MiB)) { return @{ Path = $real; Type = $type; Source = 'thật' } }
        Write-Host "    ! Ảnh '$real' không phải JPEG/PNG hợp lệ hoặc quá 5 MiB; dùng ảnh giữ chỗ." -ForegroundColor DarkYellow
    }
    return @{ Path = (New-PlaceholderImage $DishName); Type = 'image/jpeg'; Source = 'giữ chỗ' }
}

# Ảnh giữ chỗ của quán (tính năng 007): logo vuông 256×256 hoặc ảnh bìa 1200×400, nền trung tính, tên quán và "Ảnh giữ chỗ".
function New-RestaurantPlaceholder([string]$RestaurantName, [int]$Width, [int]$Height) {
    $hash = 0
    foreach ($ch in $RestaurantName.ToCharArray()) { $hash = ($hash * 31 + [int]$ch) % 1000003 }
    $bg = [System.Drawing.ColorTranslator]::FromHtml($palette[$hash % $palette.Count])
    $bmp = New-Object System.Drawing.Bitmap($Width, $Height)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    try {
        $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
        $g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
        $g.Clear($bg)
        $ink = New-Object System.Drawing.SolidBrush ([System.Drawing.ColorTranslator]::FromHtml('#3F3A34'))
        $faint = New-Object System.Drawing.SolidBrush ([System.Drawing.ColorTranslator]::FromHtml('#8B847A'))
        $pad = [int]($Width * 0.08)
        $noteH = [int]([Math]::Max(24, $Height * 0.12))
        $nameRect = New-Object System.Drawing.RectangleF($pad, $pad, ($Width - 2 * $pad), ($Height - 2 * $pad - $noteH))
        $noteRect = New-Object System.Drawing.RectangleF($pad, ($Height - $pad - $noteH), ($Width - 2 * $pad), $noteH)
        $start = [float]([Math]::Min(64, $Height * 0.2))
        Add-FittedText $g $RestaurantName $nameRect $ink $start 12 ([System.Drawing.FontStyle]::Bold)
        Add-FittedText $g 'Ảnh giữ chỗ' $noteRect $faint ([float]([Math]::Min(22, $noteH * 0.7))) 10 ([System.Drawing.FontStyle]::Regular)
    }
    finally { $g.Dispose() }
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.jpg')
    Save-Jpeg $bmp $path
    $bmp.Dispose()
    return $path
}

# Giấy tờ giả: ảnh nhỏ ghi rõ là dữ liệu mẫu, không có giá trị pháp lý.
function New-FakeDocument([string]$Title, [string]$RestaurantName, [string]$Format) {
    $bmp = New-Object System.Drawing.Bitmap(595, 842)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    try {
        $g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
        $g.Clear([System.Drawing.Color]::White)
        $ink = New-Object System.Drawing.SolidBrush ([System.Drawing.ColorTranslator]::FromHtml('#333333'))
        $pen = New-Object System.Drawing.Pen ([System.Drawing.ColorTranslator]::FromHtml('#999999'), 2)
        $g.DrawRectangle($pen, 30, 30, 535, 782)
        Add-FittedText $g $Title (New-Object System.Drawing.RectangleF(60, 100, 475, 120)) $ink 30 18 ([System.Drawing.FontStyle]::Bold)
        Add-FittedText $g $RestaurantName (New-Object System.Drawing.RectangleF(60, 260, 475, 100)) $ink 26 16 ([System.Drawing.FontStyle]::Regular)
        Add-FittedText $g 'GIẤY TỜ GIẢ DÙNG CHO DỮ LIỆU MẪU, KHÔNG CÓ GIÁ TRỊ PHÁP LÝ' (New-Object System.Drawing.RectangleF(60, 640, 475, 100)) $ink 18 12 ([System.Drawing.FontStyle]::Regular)
    }
    finally { $g.Dispose() }
    $ext = if ($Format -eq 'png') { 'png' } else { 'jpg' }
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $ext)
    if ($Format -eq 'png') { $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png) } else { Save-Jpeg $bmp $path }
    $bmp.Dispose()
    return $path
}

# --- Tài khoản --------------------------------------------------------------------------------------------------

function Get-Login([string]$Email, [string]$Pass) {
    return Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = $Email; password = $Pass })
}

# Đăng nhập chủ quán; chưa có tài khoản thì đăng ký rồi đăng nhập. Trả @{ Email; Token; Created }.
function Get-OwnerAccount($R) {
    $l = Get-Login $R.Email $SeedPassword
    $created = $false
    if ($l.Status -ne 200 -or -not $l.Json.accessToken) {
        $reg = Invoke-Api -Url "$idGw/auth/register/merchant" -Body ([ordered]@{ fullName = $R.OwnerName; email = $R.Email; phone = $R.OwnerPhone; password = $SeedPassword })
        if ($reg.Status -eq 409) { throw "Tài khoản $($R.Email) hoặc số điện thoại $($R.OwnerPhone) đã được dùng mà mật khẩu không khớp SeedPassword. Dùng đúng SeedPassword của lần chạy trước, hoặc dọn tài khoản này." }
        Assert-Status $reg @(201) "Đăng ký $($R.Email)" | Out-Null
        $created = $true
        $l = Get-Login $R.Email $SeedPassword
        Assert-Status $l @(200) "Đăng nhập $($R.Email)" | Out-Null
    }
    return @{ Email = $R.Email; Token = [string]$l.Json.accessToken; Created = $created }
}

# --- Quán -------------------------------------------------------------------------------------------------------

function Get-MyRestaurant($Account) {
    $r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $Account
    if ($r.Status -eq 404) { return $null }
    Assert-Status $r @(200) 'Xem hồ sơ quán' | Out-Null
    return $r.Json
}

function Submit-Restaurant($Account, $R, [long[]]$CuisineIds) {
    $gp = New-FakeDocument 'GIẤY PHÉP KINH DOANH' $R.Name 'png'
    $at = New-FakeDocument 'GIẤY CHỨNG NHẬN CƠ SỞ ĐỦ ĐIỀU KIỆN AN TOÀN THỰC PHẨM' $R.Name 'jpg'
    $fields = [ordered]@{ name = $R.Name; phone = $R.Phone; street = $R.Street; ward = $R.Ward; province = $R.Province
        deliveryFee = [string]$R.Fee; cuisineIds = @($CuisineIds | ForEach-Object { [string]$_ }) }
    $files = [ordered]@{ businessLicense = @{ Path = $gp; Type = 'image/png' }; foodSafetyCertificate = @{ Path = $at; Type = 'image/jpeg' } }
    $r = Invoke-Multipart -Url "$rsGw/restaurants/me" -Fields $fields -Files $files -Account $Account
    Assert-Status $r @(201) "Nộp hồ sơ quán $($R.Name)" | Out-Null
    return $r.Json
}

# Admin duyệt các giấy đang PENDING rồi hồ sơ. Trả $true nếu vừa duyệt hồ sơ.
function Approve-RestaurantAsAdmin($Admin, $Rest, [string]$Label) {
    $rid = [long]$Rest.id
    foreach ($d in @($Rest.documents)) {
        if ($d.status -eq 'PENDING') {
            Assert-Status (Invoke-Api -Url "$rsGw/admin/restaurants/$rid/documents/$($d.id)/approve" -Account $Admin) @(200) "Duyệt giấy $($d.docType) của $Label" | Out-Null
        }
        elseif ($d.status -eq 'REJECTED') { throw "Giấy $($d.docType) của $Label đang REJECTED; cần xử lý tay." }
    }
    Assert-Status (Invoke-Api -Url "$rsGw/admin/restaurants/$rid/approve" -Account $Admin) @(200) "Duyệt hồ sơ $Label" | Out-Null
    return $true
}

function Set-Operating($Account, [string]$Status, [string]$Label) {
    Assert-Status (Invoke-Api -Method PUT -Url "$rsGw/restaurants/me/operating-status" -Account $Account -Body ([ordered]@{ status = $Status })) @(200) "Đặt nhận đơn $Status của $Label" | Out-Null
}

# Logo, ảnh bìa, mô tả của quán (tính năng 007, FR-017). Idempotent: so hasLogo, hasCover, description với mong muốn và chỉ đặt
# phần còn thiếu hoặc khác; chạy lần hai không ghi gì nên không đổi version. Luôn đọc lại GET /restaurants/me để lấy version
# hiện tại ngay trước mỗi lần ghi. Trả danh sách việc đã làm.
# Ảnh: dùng scripts/seed/anh/quan/quan-NN-logo.jpg và quan-NN-bia.jpg nếu có, không thì ảnh giữ chỗ.
function Sync-RestaurantMedia($Account, $R, [string]$Label) {
    $done = New-Object System.Collections.Generic.List[string]
    $slots = @(
        @{ Slot = 'logo'; Flag = 'hasLogo'; W = 256; H = 256; Text = 'logo'; File = 'logo' },
        @{ Slot = 'cover'; Flag = 'hasCover'; W = 1200; H = 400; Text = 'ảnh bìa'; File = 'bia' }
    )
    foreach ($s in $slots) {
        $rest = Get-MyRestaurant $Account
        if ($rest.($s.Flag)) { continue }
        $real = Join-Path $seedImgDir ('quan/quan-{0:00}-{1}.jpg' -f $R.N, $s.File)
        $img = $(if (Test-Path -LiteralPath $real) { $real } else { New-RestaurantPlaceholder $R.Name $s.W $s.H })
        $resp = Invoke-Multipart -Method PUT -Url "$rsGw/restaurants/me/$($s.Slot)" -Fields ([ordered]@{ version = [string]$rest.version }) -Files ([ordered]@{ image = @{ Path = $img; Type = 'image/jpeg' } }) -Account $Account
        Assert-Status $resp @(200) "Đặt $($s.Text) của $Label" | Out-Null
        $done.Add($s.Text)
    }
    $rest = Get-MyRestaurant $Account
    $want = [string]$R.Description
    $have = if ($null -eq $rest.description) { '' } else { [string]$rest.description }
    if ($have -cne $want) {
        $resp = Invoke-Api -Method PUT -Url "$rsGw/restaurants/me/description" -Account $Account -Body ([ordered]@{ version = [long]$rest.version; description = $want })
        Assert-Status $resp @(200) "Đặt mô tả của $Label" | Out-Null
        $done.Add('mô tả')
    }
    return ,$done.ToArray()
}

# --- Danh mục và món --------------------------------------------------------------------------------------------

function Get-OwnCategories($Account) {
    $r = Assert-Status (Invoke-Api -Method GET -Url "$rsGw/restaurants/me/menu-categories" -Account $Account) @(200) 'Danh sách danh mục'
    return @($r.Json)
}

function Get-OwnDishes($Account) {
    $all = New-Object System.Collections.Generic.List[object]
    $page = 0
    while ($true) {
        $r = Assert-Status (Invoke-Api -Method GET -Url "$rsGw/restaurants/me/dishes?page=$page&size=100" -Account $Account) @(200) 'Danh sách món'
        foreach ($d in @($r.Json.content)) { $all.Add($d) }
        $page++
        if ($page -ge [int]$r.Json.totalPages) { break }
    }
    return ,$all.ToArray()
}

function New-DishFor($Account, $Spec, $CategoryIds, [string]$Label) {
    $img = Get-DishImage $Spec.Name
    $fields = [ordered]@{ name = $Spec.Name; description = $Spec.Desc; price = [string]$Spec.Price }
    if ($Spec.Category -ne '') { $fields['categoryId'] = [string]$CategoryIds[$Spec.Category] }
    $r = Invoke-Multipart -Url "$rsGw/restaurants/me/dishes" -Fields $fields -Files ([ordered]@{ image = @{ Path = $img.Path; Type = $img.Type } }) -Account $Account
    Assert-Status $r @(201) "Thêm món '$($Spec.Name)' của $Label" | Out-Null
    return $r.Json
}

function Sync-Dish($Admin, $Account, $Dish, $Spec, [string]$Label) {
    $id = [long]$Dish.id
    $st = [string]$Dish.approvalStatus
    $changes = New-Object System.Collections.Generic.List[string]
    if (($Spec.State -eq 'APPROVED' -or $Spec.State -eq 'REMOVED') -and $st -eq 'PENDING') {
        Assert-Status (Invoke-Api -Url "$rsGw/admin/dishes/$id/approve" -Account $Admin) @(200) "Duyệt món '$($Spec.Name)'" | Out-Null
        $st = 'APPROVED'; $changes.Add('duyệt')
    }
    if ($Spec.State -eq 'REJECTED' -and $st -eq 'PENDING') {
        Assert-Status (Invoke-Api -Url "$rsGw/admin/dishes/$id/reject" -Account $Admin -Body ([ordered]@{ reason = $Spec.Reason })) @(200) "Từ chối món '$($Spec.Name)'" | Out-Null
        $st = 'REJECTED'; $changes.Add('từ chối')
    }
    if ($Spec.State -eq 'REMOVED' -and $st -eq 'APPROVED') {
        Assert-Status (Invoke-Api -Url "$rsGw/admin/dishes/$id/remove" -Account $Admin -Body ([ordered]@{ reason = $Spec.Reason })) @(200) "Gỡ món '$($Spec.Name)'" | Out-Null
        $st = 'REMOVED'; $changes.Add('gỡ')
    }
    if (-not $Spec.Avail -and $Dish.available -and ($st -eq 'APPROVED' -or $st -eq 'REJECTED')) {
        Assert-Status (Invoke-Api -Method PUT -Url "$rsGw/restaurants/me/dishes/$id/availability" -Account $Account -Body ([ordered]@{ available = $false })) @(200) "Đặt hết món '$($Spec.Name)'" | Out-Null
        $changes.Add('hết món')
    }
    if ($st -ne $Spec.State) { Write-Host ("    ! Món '{0}' đang {1}, mong đợi {2}; bỏ qua." -f $Spec.Name, $st, $Spec.State) -ForegroundColor DarkYellow }
    return $changes
}

# --- Chạy -------------------------------------------------------------------------------------------------------

$summary = New-Object System.Collections.Generic.List[object]
$failures = New-Object System.Collections.Generic.List[string]
$clock = [System.Diagnostics.Stopwatch]::StartNew()

try {
    Write-Host '== seed-sample-data.ps1: tạo dữ liệu mẫu qua Gateway ==' -ForegroundColor Yellow
    $cuisines = Get-CuisineMap
    if ($null -eq $cuisines -or $cuisines.Count -ne 12) { throw "GET /cuisine-types không trả 12 loại hình (Gateway và restaurant-service đã chạy chưa?)." }
    $cuisineIds = @($cuisines | ForEach-Object { [long]$_.id })

    # Dừng ngay nếu Admin không đăng nhập được, trước khi tạo bất cứ thứ gì
    $adminCheck = Get-Login $adminEmail $AdminPassword
    if ($adminCheck.Status -ne 200 -or -not $adminCheck.Json.accessToken) {
        Write-Host "Không đăng nhập được Admin (mã $($adminCheck.Status)): AdminPassword/SMOKE_ADMIN_PASSWORD không khớp mật khẩu Admin trong identity_db. Chưa tạo gì." -ForegroundColor Red
        exit 2
    }

    foreach ($r in $Restaurants) {
        $label = "quán $($r.N) ($($r.Name))"
        Write-Host ''
        Write-Host "-- $label" -ForegroundColor Cyan
        $row = [ordered]@{ So = $r.N; Quan = $r.Name; LoaiHinh = (($r.Cuisines | ForEach-Object { $cuisines[$_ - 1].name }) -join ' + '); MaQuan = ''; TrangThai = ''
            PENDING = 0; APPROVED = 0; REJECTED = 0; REMOVED = 0; Het = 0; KhongDM = 0; Anh = ''; MoTa = ''; Version = ''; GhiChu = '' }
        try {
            # Đăng nhập lại Admin mỗi quán: access token chỉ sống 15 phút
            $adminLogin = Get-Login $adminEmail $AdminPassword
            if ($adminLogin.Status -ne 200 -or -not $adminLogin.Json.accessToken) { throw "Không đăng nhập được Admin (mã $($adminLogin.Status)); kiểm tra AdminPassword." }
            $admin = @{ Token = [string]$adminLogin.Json.accessToken }

            $owner = Get-OwnerAccount $r
            Write-Host ("   chủ quán {0}: {1}" -f $r.Email, $(if ($owner.Created) { 'đã tạo' } else { 'đã có' }))

            $rest = Get-MyRestaurant $owner

            if ($null -eq $rest) {
                $rest = Submit-Restaurant $owner $r @($r.Cuisines | ForEach-Object { $cuisineIds[$_ - 1] })
                Write-Host "   đã nộp hồ sơ (mã $($rest.id))"
            }
            else { Write-Host "   quán đã có (mã $($rest.id), $($rest.approvalStatus))" }

            if (-not $r.PendingOnly -and $rest.approvalStatus -eq 'PENDING') {
                Approve-RestaurantAsAdmin $admin $rest $label | Out-Null
                Write-Host '   Admin đã duyệt giấy tờ và hồ sơ'
                $rest = Get-MyRestaurant $owner
                Set-Operating $owner 'OPEN' $label
                if ($r.PausedAfterApproval) { Set-Operating $owner 'PAUSED' $label; Write-Host '   đã bật rồi tạm ngưng nhận đơn' }
                else { Write-Host '   đã bật nhận đơn' }
                $rest = Get-MyRestaurant $owner
            }
            elseif (-not $r.PendingOnly -and $rest.approvalStatus -ne 'APPROVED') {
                throw "Quán đang $($rest.approvalStatus), không tự xử lý được; cần xem tay."
            }

            if ($r.PendingOnly) { Write-Host '   ảnh và mô tả quán: quán PENDING bị khóa, cố ý không đặt' }

            if (-not $r.PendingOnly -and $rest.approvalStatus -eq 'APPROVED') {
                # Ảnh và mô tả quán (tính năng 007): sau khi đã duyệt và đã đặt tình trạng nhận đơn
                $media = Sync-RestaurantMedia $owner $r $label
                Write-Host ("   ảnh và mô tả quán: {0}" -f $(if ($media.Count -gt 0) { 'đã đặt ' + ($media -join ', ') } else { 'đã đủ, bỏ qua' }))

                # Danh mục
                $catIds = @{}
                foreach ($c in (Get-OwnCategories $owner)) { $catIds[([string]$c.name).Normalize()] = [long]$c.id }
                foreach ($name in $r.Categories) {
                    $n = $name.Normalize()
                    if (-not $catIds.ContainsKey($n)) {
                        $cr = Assert-Status (Invoke-Api -Url "$rsGw/restaurants/me/menu-categories" -Account $owner -Body ([ordered]@{ name = $n })) @(201) "Tạo danh mục '$n'"
                        $catIds[$n] = [long]$cr.Json.id
                    }
                }
                Write-Host ("   danh mục: {0}" -f ($r.Categories -join '; '))

                # Món
                $specs = @($r.Dishes | ForEach-Object { Get-DishSpec $_ })
                $existing = Get-OwnDishes $owner       # không bọc @(): hàm đã trả nguyên mảng, bọc thêm sẽ lồng mảng
                $byName = @{}
                foreach ($d in $existing) { $byName[([string]$d.name).Normalize()] = $d }
                $made = 0; $skipped = 0; $touched = 0
                foreach ($s in @($specs | Where-Object { $_.Delete })) {
                    if ($byName.ContainsKey($s.Name)) {
                        Assert-Status (Invoke-Api -Method DELETE -Url "$rsGw/restaurants/me/dishes/$($byName[$s.Name].id)" -Account $owner) @(204) "Xóa mềm món '$($s.Name)'" | Out-Null
                        $byName.Remove($s.Name); $touched++
                    }
                    elseif ($existing.Count -eq 0) {
                        $dd = New-DishFor $owner $s $catIds $label
                        Assert-Status (Invoke-Api -Method DELETE -Url "$rsGw/restaurants/me/dishes/$($dd.id)" -Account $owner) @(204) "Xóa mềm món '$($s.Name)'" | Out-Null
                        $made++; $touched++
                    }
                }
                foreach ($s in @($specs | Where-Object { -not $_.Delete })) {
                    if ($byName.ContainsKey($s.Name)) { $dish = $byName[$s.Name]; $skipped++ }
                    else { $dish = New-DishFor $owner $s $catIds $label; $made++ }
                    $ch = Sync-Dish $admin $owner $dish $s $label
                    if ($ch.Count -gt 0) { $touched++ }
                }
                Write-Host ("   món: tạo mới {0}, đã có {1}, có thao tác kiểm duyệt hoặc xóa {2}" -f $made, $skipped, $touched)
            }

            # Số liệu cuối quán, đọc lại từ API
            $final = Get-MyRestaurant $owner
            $row.MaQuan = $final.id
            $row.TrangThai = "$($final.approvalStatus)/$($final.operatingStatus)"
            $row.Anh = (@($(if ($final.hasLogo) { 'logo' }), $(if ($final.hasCover) { 'bìa' })) | Where-Object { $_ }) -join '+'
            if ($row.Anh -eq '') { $row.Anh = 'không' }
            $row.MoTa = $(if ($null -eq $final.description) { 'không' } else { "$(([string]$final.description).Length) ký tự" })
            $row.Version = [string]$final.version
            if ($final.approvalStatus -eq 'APPROVED') {
                $dishes = Get-OwnDishes $owner
                foreach ($d in $dishes) {
                    $row[[string]$d.approvalStatus]++
                    if (-not $d.available) { $row.Het++ }
                    if ($null -eq $d.categoryId) { $row.KhongDM++ }
                }
            }
            if ($r.N -eq 1) { $row.GhiChu = 'món tên dài' }
            if ($r.N -eq 6) { $row.GhiChu = '+1 món xóa mềm' }
            if ($r.N -eq 12) { $row.GhiChu = 'chờ duyệt, chưa thêm món được' }
        }
        catch {
            $failures.Add("$label : $($_.Exception.Message)")
            $row.GhiChu = 'LỖI: ' + $_.Exception.Message
            Write-Host "   LỖI: $($_.Exception.Message)" -ForegroundColor Red
        }
        $summary.Add([pscustomobject]$row)
    }
}
finally {
    Remove-Item -LiteralPath $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
}

Write-Host ''
Write-Host '== TÓM TẮT ==' -ForegroundColor Yellow
Write-Grid $summary.ToArray() @("So", "MaQuan", "Quan", "TrangThai", "APPROVED", "PENDING", "REJECTED", "REMOVED", "Het", "KhongDM", "Anh", "MoTa", "Version", "GhiChu")
Write-Host ""
Write-Grid $summary.ToArray() @("So", "LoaiHinh")
Write-Host ("Thời gian: {0:N0} giây" -f $clock.Elapsed.TotalSeconds)
if ($failures.Count -gt 0) {
    Write-Host ''
    Write-Host "CÓ $($failures.Count) QUÁN LỖI (chạy lại script để làm tiếp phần dở):" -ForegroundColor Red
    $failures | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    exit 1
}
Write-Host 'Xong. Chạy lại script là an toàn: phần đã có sẽ được bỏ qua.' -ForegroundColor Green
exit 0
