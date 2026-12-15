<#
.SYNOPSIS
  Dọn dữ liệu thử (smoke, kiểm tay) khỏi identity_db, restaurant_db, payment_db và kho tệp của restaurant-service. Mặc định chỉ XEM THỬ.

.DESCRIPTION
  Không có -Apply: chỉ đọc database và thư mục, in danh sách sẽ xóa, danh sách giữ lại, các nghi vấn và số lượng. Không xóa, không ghi gì.
  Có -Apply: sao lưu identity_db và restaurant_db (pg_dump -Fc) vào data/backup/, và payment_db khi có bản ghi thanh toán để xóa,
  rồi xóa trong MỘT giao dịch cho mỗi database (đúng thứ tự khóa ngoại, mọi DELETE đều có điều kiện theo danh sách mã cụ thể),
  rồi xóa tệp của các quán đã xóa, rồi in số liệu trước và sau.

  payment_db (tính năng 010, research.md D142): xóa bản ghi payments có customer_id thuộc danh sách tài khoản thử ở dưới
  (danh sách lấy TRƯỚC khi xóa tài khoản ở identity_db; giao dịch payment_db chạy trước giao dịch identity_db), kèm
  payment_transactions của chúng (ON DELETE CASCADE). Bản ghi payments có customer_id không còn trong identity_db.users
  (ví dụ khách thử đã bị xóa ở lần dọn trước) chỉ được liệt kê là NGHI VẤN, KHÔNG bị xóa. Không đụng processed_events
  (không gắn được với khách; giữ lại để thông điệp cũ không bị xử lý lại), không đụng order_db.

  Tính năng 011 (T125): cùng giao dịch đó xóa trước, theo đúng thứ tự, vnpay_ipn_logs (txn_ref của các giao dịch thuộc
  thanh toán sẽ xóa), refunds (theo payment_id) và outbox_events có aggregate_type = 'Payment' của các đơn thuộc thanh
  toán sẽ xóa. Còn refunds PENDING thì cảnh báo (payment-service đang chạy có thể đang xử lý) nhưng vẫn xóa. Nhật ký IPN
  có txn_ref không còn giao dịch và sự kiện Payment không còn thanh toán chỉ được đếm là NGHI VẤN, KHÔNG bị xóa.
  payment_db chưa có hoặc chưa có bảng payments (payment-service chưa chạy Flyway) thì bỏ qua phần này.

  Đối tượng bị xóa (chỉ những gì khớp mẫu dưới đây):
    - Tài khoản có email khớp: smoke*@example.com, khach.thu*@example.com, chu.thu*@example.com, khoa.thu*@example.com, dk.*@example.com,
      t095-*@example.com, diag*@example.com
      (kèm refresh token, mã xác thực, địa chỉ, vai trò, sự kiện outbox User của các tài khoản đó).
    - Quán có tên chứa Smoke4, Smoke5, T095 (không phân biệt hoa thường) hoặc thuộc chủ quán thử bị xóa ở trên
      (kèm danh mục, món, giấy tờ, loại hình, sự kiện outbox của quán và món, tệp giấy tờ, tệp ảnh món, tệp logo và ảnh bìa
      của quán ở kho con restaurants/ của kho ảnh – tính năng 007).
  Luôn giữ: Admin seed (admin@giaodoan.local), mọi email bắt đầu bằng "mau." (dữ liệu mẫu của seed-sample-data.ps1) và quán của họ
  (trừ khi có -IncludeSample), mọi thứ không khớp mẫu (ví dụ ten.dai.thu, ducmanh, bogiaoduc).
  Tệp mồ côi (không có bản ghi) và tệp .part được liệt kê là nghi vấn, KHÔNG bị xóa.

  Khi -Apply: bản sao lưu phải qua kiểm tra (tệp dump tồn tại ở máy host, kích thước > 0, đọc được bằng pg_restore --list)
  thì mới xóa; sai điều nào thì dừng, không xóa gì.

  Khóa đệm Redis (tính năng 006, FR-027): xem thử in SỐ KHÓA sẽ xóa; -Apply xóa các khóa đệm công khai của restaurant-service,
  ngay sau hai giao dịch xóa thành công và trước khi xóa tệp, và cả khi không có tài khoản hay quán nào để xóa (đệm có thể còn
  sót từ lần dọn trước). Chỉ đúng ba loại khóa: restaurant:detail::<số>, restaurant:menu::<số>, cuisine-types::all. Không bao giờ
  xóa restaurant:gen::* (số thế hệ chống ghi đệm cũ), auth:*, request_rate_limiter.* và không FLUSHDB. Không nối được Redis thì
  cảnh báo vàng và bỏ qua bước này; mã thoát không đổi.

  Không bao giờ: docker compose down -v, xóa volume hay database, sửa schema, TRUNCATE, DELETE không có điều kiện.
  Điều kiện: container PostgreSQL đang chạy (mặc định food-delivery-postgres-1). Dùng docker exec, không cần cổng máy 5434.

.PARAMETER Apply
  Thực sự sao lưu và xóa. Thiếu tham số này thì chỉ xem thử.

.PARAMETER IncludeSample
  Mặc định tắt. Bật thì xóa cả tài khoản mau.* và dữ liệu của chúng (quán, danh mục, món, ảnh, giấy tờ, sự kiện), dùng để
  dựng lại dữ liệu mẫu từ seed-sample-data.ps1. Admin seed vẫn luôn được giữ.

.PARAMETER PgContainer
  Tên container PostgreSQL. Mặc định food-delivery-postgres-1.

.PARAMETER RedisContainer
  Tên container Redis. Mặc định food-delivery-redis-1. Dùng docker exec redis-cli, không cần cổng máy 6380.

.PARAMETER DocumentsDir
  Thư mục giấy tờ trên máy host. Mặc định biến môi trường RESTAURANT_DOCUMENTS_DIR, không có thì <repo>/data/restaurant-documents.

.PARAMETER ImagesDir
  Thư mục ảnh món trên máy host. Mặc định biến môi trường RESTAURANT_IMAGES_DIR, không có thì <repo>/data/restaurant-images.
  Ảnh quán (logo, ảnh bìa; tính năng 007) nằm ở thư mục con <ImagesDir>/restaurants, và restaurants/ trong volume ảnh.

.PARAMETER BackupDir
  Nơi lưu bản sao lưu. Mặc định <repo>/data/backup (đã nằm trong .gitignore qua data/).
#>
[CmdletBinding()]
param(
    [switch]$Apply,
    [switch]$IncludeSample,
    [string]$PgContainer = 'food-delivery-postgres-1',
    [string]$RedisContainer = 'food-delivery-redis-1',
    [string]$DocumentsDir = $env:RESTAURANT_DOCUMENTS_DIR,
    [string]$ImagesDir = $env:RESTAURANT_IMAGES_DIR,
    [string]$BackupDir = ''
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = New-Object System.Text.UTF8Encoding($false)   # không BOM khi đẩy chữ vào docker qua stdin

if ([string]::IsNullOrWhiteSpace($DocumentsDir)) { $DocumentsDir = Join-Path $repoRoot 'data/restaurant-documents' }
if ([string]::IsNullOrWhiteSpace($ImagesDir)) { $ImagesDir = Join-Path $repoRoot 'data/restaurant-images' }
if ([string]::IsNullOrWhiteSpace($BackupDir)) { $BackupDir = Join-Path $repoRoot 'data/backup' }

$script:Pg = $PgContainer
$script:Redis = $RedisContainer
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$fileNameRx = '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(pdf|png|jpg|jpeg)$'   # quy ước đặt tên của 004 và 005: <UUID>.<đuôi>

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung
# ---------------------------------------------------------------------------------------------------------------

# SQL chỉ dùng dấu nháy đơn và chữ ASCII (PowerShell 5.1 làm hỏng dấu nháy kép và tiếng Việt trong đối số dòng lệnh).
function Get-Rows([string]$Db, [string]$Sql) {
    $out = & docker exec $script:Pg psql -U postgres -d $Db -v ON_ERROR_STOP=1 -t -A -F '|' -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi ($Db): $Sql" }
    $rows = New-Object 'System.Collections.Generic.List[string[]]'
    foreach ($line in @($out)) {
        $s = [string]$line
        if (-not [string]::IsNullOrWhiteSpace($s)) { $rows.Add($s.Split('|')) }
    }
    return , $rows
}

function Get-Scalar([string]$Db, [string]$Sql) {
    $r = Get-Rows $Db $Sql
    if ($r.Count -eq 0) { return '' }
    return $r[0][0]
}

function ConvertTo-InList($Values) {
    $arr = @($Values)
    if ($arr.Count -eq 0) { return '0' }       # danh sách rỗng: mã 0 không tồn tại
    return ($arr -join ',')
}

function ConvertTo-QuotedList($Values) {
    $arr = @($Values)
    if ($arr.Count -eq 0) { return "'-'" }
    return (($arr | ForEach-Object { "'" + $_ + "'" }) -join ',')
}

function Write-Table($Rows, [string]$Title) {
    Write-Host ''
    Write-Host $Title -ForegroundColor Cyan
    $list = @($Rows)
    if ($list.Count -eq 0) { Write-Host '  (không có)'; return }
    ($list | Format-Table -AutoSize | Out-String -Width 220).TrimEnd() | Write-Host
}

function Get-CountMap([string]$Db, [string[]]$Tables) {
    $m = [ordered]@{}
    foreach ($t in $Tables) { $m[$t] = [long](Get-Scalar $Db "select count(*) from $t") }
    return $m
}

function Write-BeforeAfter([string]$Title, $Before, $After) {
    $rows = foreach ($k in $Before.Keys) {
        [pscustomobject]@{ Bang = $k; Truoc = $Before[$k]; Sau = $After[$k]; Xoa = $Before[$k] - $After[$k] }
    }
    Write-Table $rows $Title
}

function Get-VolumeName([string]$Suffix) {
    $names = @(& docker volume ls --format '{{.Name}}') | Where-Object { $_ -match ('_' + $Suffix + '$') }
    if (@($names).Count -eq 0) { return '' }
    return [string]@($names)[0]
}

# $Sub: thư mục con trong volume (ví dụ restaurants của ảnh quán, tính năng 007); chưa có thư mục con thì trả rỗng.
function Get-VolumeFiles([string]$Volume, [string]$Sub = '') {
    if ([string]::IsNullOrEmpty($Volume)) { return @() }
    if ($Sub) { $o = & docker run --rm -v "${Volume}:/d:ro" --entrypoint sh $script:PgImage -c ('if [ -d /d/' + $Sub + ' ]; then ls -1A /d/' + $Sub + '; fi') }
    else { $o = & docker run --rm -v "${Volume}:/d:ro" --entrypoint ls $script:PgImage -1A /d }
    if ($LASTEXITCODE -ne 0) { throw "Không liệt kê được volume $Volume" }
    return @($o | Where-Object { -not [string]::IsNullOrWhiteSpace($_) })
}

function Get-HostFiles([string]$Dir) {
    if (-not (Test-Path -LiteralPath $Dir)) { return @() }
    return @(Get-ChildItem -LiteralPath $Dir -File -Force | ForEach-Object { $_.Name })
}

# Khóa đệm công khai của restaurant-service (research.md D59): chỉ ba loại này; mọi khóa khác (restaurant:gen::*, auth:*,
# request_rate_limiter.*) không bao giờ bị đụng tới. Tên khóa được lọc lại bằng biểu thức chính quy trước khi xóa.
$cacheKeyRx = '^(restaurant:detail::[0-9]+|restaurant:menu::[0-9]+|cuisine-types::all)$'

# Danh sách khóa đệm đang có; $null khi không nối được Redis. Nơi gọi KHÔNG bọc @(...) quanh kết quả.
function Get-CacheKeys {
    # PowerShell 5.1: với $ErrorActionPreference = 'Stop', stderr của lệnh ngoài (kể cả khi 2>$null) thành lỗi dừng
    # script; ở đây Redis không nối được chỉ là cảnh báo, nên hạ mức trong hàm và bắt mọi lỗi.
    $ErrorActionPreference = 'Continue'
    try {
        $running = (& docker inspect $script:Redis --format '{{.State.Running}}' 2>$null)
        if ($LASTEXITCODE -ne 0 -or $running -ne 'true') { return $null }
        $found = New-Object 'System.Collections.Generic.List[string]'
        foreach ($pattern in @('restaurant:detail::*', 'restaurant:menu::*', 'cuisine-types::all')) {
            $out = & docker exec $script:Redis redis-cli --scan --pattern $pattern 2>$null
            if ($LASTEXITCODE -ne 0) { return $null }
            foreach ($line in @($out)) {
                $key = ([string]$line).Trim()
                if ($key -match $cacheKeyRx -and -not $found.Contains($key)) { $found.Add($key) }
            }
        }
        return , $found
    }
    catch { return $null }
}

function Write-CacheWarning {
    Write-Host "CẢNH BÁO: không nối được Redis ($script:Redis); bỏ qua khóa đệm. Đệm công khai có thể còn dữ liệu của quán đã xóa (tối đa 10 phút; loại hình 24 giờ). Mã thoát không đổi." -ForegroundColor Yellow
}

function Get-CacheSummary($Keys) {
    $detail = @($Keys | Where-Object { $_ -like 'restaurant:detail::*' }).Count
    $menu = @($Keys | Where-Object { $_ -like 'restaurant:menu::*' }).Count
    $cuisine = @($Keys | Where-Object { $_ -eq 'cuisine-types::all' }).Count
    return "restaurant:detail=$detail, restaurant:menu=$menu, cuisine-types=$cuisine"
}

# Xóa khóa đệm bằng DEL, khóa truyền BẰNG ĐỐI SỐ (không qua stdin: PowerShell 5.1 chèn BOM và \r). Chạy từng nhóm 100 khóa.
function Remove-CacheKeys {
    $keys = Get-CacheKeys
    if ($null -eq $keys) { Write-CacheWarning; return }
    if ($keys.Count -eq 0) { Write-Host 'Khóa đệm Redis: không có khóa nào để xóa.'; return }
    $deleted = 0
    $ErrorActionPreference = 'Continue'   # như Get-CacheKeys: lỗi Redis chỉ là cảnh báo
    try {
        for ($i = 0; $i -lt $keys.Count; $i += 100) {
            $last = [Math]::Min($i + 99, $keys.Count - 1)
            $chunk = $keys.GetRange($i, $last - $i + 1).ToArray()
            $n = & docker exec $script:Redis redis-cli DEL $chunk 2>$null
            if ($LASTEXITCODE -ne 0) { Write-CacheWarning; return }
            $deleted += [int]([string]$n).Trim()
        }
    }
    catch { Write-CacheWarning; return }
    Write-Host ("Khóa đệm Redis: đã xóa {0} khóa ({1}); giữ nguyên restaurant:gen::*, auth:*, request_rate_limiter.*." -f $deleted, (Get-CacheSummary $keys)) -ForegroundColor Green
}

# ---------------------------------------------------------------------------------------------------------------
# Điều kiện tiên quyết
# ---------------------------------------------------------------------------------------------------------------

$state = (& docker inspect $script:Pg --format '{{.State.Health.Status}}' 2>$null)
if ($LASTEXITCODE -ne 0 -or $state -ne 'healthy') { Write-Host "Container $script:Pg không chạy hoặc chưa healthy ($state)." -ForegroundColor Red; exit 2 }
$script:PgImage = [string](& docker inspect $script:Pg --format '{{.Config.Image}}')
$volDocs = Get-VolumeName 'restaurant_documents'
$volImgs = Get-VolumeName 'restaurant_images'

$modeText = if ($Apply) { 'ÁP DỤNG (sẽ xóa thật)' } else { 'XEM THỬ (không xóa gì)' }
if ($IncludeSample) { $modeText += ', KÈM DỮ LIỆU MẪU mau.*' }
Write-Host "== clean-test-data.ps1 – chế độ: $modeText" -ForegroundColor Yellow
Write-Host "   container: $script:Pg ($script:PgImage); thư mục giấy tờ: $DocumentsDir; thư mục ảnh: $ImagesDir"
Write-Host "   volume giấy tờ: $(if ($volDocs) { $volDocs } else { '(không có)' }); volume ảnh: $(if ($volImgs) { $volImgs } else { '(không có)' })"

# ---------------------------------------------------------------------------------------------------------------
# 1. identity_db: tài khoản
# ---------------------------------------------------------------------------------------------------------------

$testUserWhere = "(email like 'smoke%@example.com' or email like 'khach.thu%@example.com' or email like 'chu.thu%@example.com' or email like 'khoa.thu%@example.com' or email like 'dk.%@example.com' or email like 't095-%@example.com' or email like 'diag%@example.com'"
if ($IncludeSample) { $testUserWhere += " or email like 'mau.%'" }
$testUserWhere += ") and email <> 'admin@giaodoan.local'"
if (-not $IncludeSample) { $testUserWhere += " and email not like 'mau.%'" }

$rows = Get-Rows 'identity_db' "select id, email, full_name, status, to_char(created_at at time zone 'UTC','YYYY-MM-DD HH24:MI') from users where $testUserWhere order by id"
$delUsers = @($rows | ForEach-Object { [pscustomobject]@{ Ma = [long]$_[0]; Email = $_[1]; HoTen = $_[2]; TrangThai = $_[3]; Tao = $_[4] } })
$delUserIds = @($delUsers | ForEach-Object { $_.Ma })

$rows = Get-Rows 'identity_db' "select id, email, full_name, status, to_char(created_at at time zone 'UTC','YYYY-MM-DD HH24:MI') from users where not ($testUserWhere) order by id"
$keepUsers = @($rows | ForEach-Object {
        $note = 'giữ: không khớp mẫu'
        if ($_[1] -eq 'admin@giaodoan.local') { $note = 'giữ: Admin seed' }
        elseif ($_[1] -like 'mau.*') { $note = 'giữ: dữ liệu mẫu (mau.)' }
        elseif ($_[1] -like '*@example.com' -or $_[2] -match '(?i)smoke|thu|diag') { $note = 'NGHI VẤN: giống tài khoản thử, không khớp mẫu, giữ' }
        $short = $_[2]
        if ($short.Length -gt 30) { $short = $short.Substring(0, 29) + '…' }
        [pscustomobject]@{ Ma = [long]$_[0]; Email = $_[1]; HoTen = $short; TrangThai = $_[3]; GhiChu = $note }
    })
$mauIds = @($keepUsers | Where-Object { $_.Email -like 'mau.*' } | ForEach-Object { $_.Ma })
$protectedOwnerIds = @($keepUsers | Where-Object { $_.Email -like 'mau.*' -or $_.Email -eq 'admin@giaodoan.local' } | ForEach-Object { $_.Ma })

$idList = ConvertTo-InList $delUserIds
$idQuoted = ConvertTo-QuotedList $delUserIds
$userDeps = [ordered]@{
    'refresh_tokens'      = [long](Get-Scalar 'identity_db' "select count(*) from refresh_tokens where user_id in ($idList)")
    'verification_tokens' = [long](Get-Scalar 'identity_db' "select count(*) from verification_tokens where user_id in ($idList)")
    'addresses'           = [long](Get-Scalar 'identity_db' "select count(*) from addresses where user_id in ($idList)")
    'user_roles'          = [long](Get-Scalar 'identity_db' "select count(*) from user_roles where user_id in ($idList)")
    'outbox_events (User)' = [long](Get-Scalar 'identity_db' "select count(*) from outbox_events where aggregate_type = 'User' and aggregate_id in ($idQuoted)")
}
$identityTables = @('users', 'user_roles', 'refresh_tokens', 'verification_tokens', 'addresses', 'outbox_events')
$identityBefore = Get-CountMap 'identity_db' $identityTables

Write-Host ''
Write-Host '################ identity_db ################' -ForegroundColor Magenta
$byPattern = @($delUsers | Group-Object { ($_.Email -replace '[0-9]+', 'N') -replace '^(smoke|khach\.thu|chu\.thu|khoa\.thu|dk)[^@]*', '$1*' } | Sort-Object Name | ForEach-Object { [pscustomobject]@{ Mau = $_.Name; SoLuong = $_.Count; MaNhoNhat = ($_.Group | Measure-Object Ma -Minimum).Minimum; MaLonNhat = ($_.Group | Measure-Object Ma -Maximum).Maximum } })
Write-Table $byPattern "Tài khoản SẼ XÓA: $($delUsers.Count) (gộp theo mẫu email)"
Write-Table $delUsers "Tài khoản SẼ XÓA – chi tiết ($($delUsers.Count))"
Write-Table ($userDeps.Keys | ForEach-Object { [pscustomobject]@{ Bang = $_; SoDongSeXoa = $userDeps[$_] } }) 'Dữ liệu đi kèm của các tài khoản sẽ xóa (identity_db)'
Write-Table $keepUsers "Tài khoản GIỮ LẠI ($($keepUsers.Count))"

# ---------------------------------------------------------------------------------------------------------------
# 2. restaurant_db: quán và dữ liệu đi kèm
# ---------------------------------------------------------------------------------------------------------------

$ownerGuard = "r.owner_id not in ($(ConvertTo-InList $protectedOwnerIds))"
$testRestWhere = "(lower(r.name) like '%smoke4%' or lower(r.name) like '%smoke5%' or lower(r.name) like '%t095%' or r.owner_id in ($idList)) and $ownerGuard"

$rows = Get-Rows 'restaurant_db' "select r.id, r.owner_id, r.name, r.approval_status, r.operating_status, (select count(*) from dishes d where d.restaurant_id = r.id), (select count(*) from menu_categories c where c.restaurant_id = r.id), (select count(*) from restaurant_documents x where x.restaurant_id = r.id) from restaurants r where $testRestWhere order by r.id"
$delRests = @($rows | ForEach-Object { [pscustomobject]@{ Ma = [long]$_[0]; Chu = [long]$_[1]; Ten = $_[2]; Duyet = $_[3]; NhanDon = $_[4]; Mon = [int]$_[5]; DanhMuc = [int]$_[6]; GiayTo = [int]$_[7] } })
$delRestIds = @($delRests | ForEach-Object { $_.Ma })

$rows = Get-Rows 'restaurant_db' "select r.id, r.owner_id, r.name, r.approval_status, r.operating_status, (select count(*) from dishes d where d.restaurant_id = r.id), (select count(*) from menu_categories c where c.restaurant_id = r.id), (select count(*) from restaurant_documents x where x.restaurant_id = r.id) from restaurants r where not ($testRestWhere) order by r.id"
$ownerEmail = @{}
foreach ($u in $keepUsers) { $ownerEmail[[long]$u.Ma] = $u.Email }
$keepRests = @($rows | ForEach-Object {
        $owner = [long]$_[1]
        $note = 'giữ: không khớp mẫu'
        if ($ownerEmail.ContainsKey($owner) -and $ownerEmail[$owner] -like 'mau.*') { $note = 'giữ: quán dữ liệu mẫu' }
        elseif ($_[2] -match '(?i)diag|smoke|thu|test') { $note = 'NGHI VẤN: tên giống quán thử, chủ không khớp mẫu, giữ' }
        [pscustomobject]@{ Ma = [long]$_[0]; Chu = $owner; EmailChu = $ownerEmail[$owner]; Ten = $_[2]; Duyet = $_[3]; NhanDon = $_[4]; Mon = [int]$_[5]; DanhMuc = [int]$_[6]; GiayTo = [int]$_[7]; GhiChu = $note }
    })

$rList = ConvertTo-InList $delRestIds
$restDeps = [ordered]@{
    'review_items'         = [long](Get-Scalar 'restaurant_db' "select count(*) from review_items where review_id in (select id from reviews where restaurant_id in ($rList))")
    'reviews'              = [long](Get-Scalar 'restaurant_db' "select count(*) from reviews where restaurant_id in ($rList)")
    'completed_order_items' = [long](Get-Scalar 'restaurant_db' "select count(*) from completed_order_items where order_id in (select order_id from completed_orders where restaurant_id in ($rList))")
    'completed_orders'     = [long](Get-Scalar 'restaurant_db' "select count(*) from completed_orders where restaurant_id in ($rList)")
    'outbox_events (Dish)' = [long](Get-Scalar 'restaurant_db' "select count(*) from outbox_events where aggregate_type = 'Dish' and aggregate_id in (select id::text from dishes where restaurant_id in ($rList))")
    'outbox_events (Restaurant)' = [long](Get-Scalar 'restaurant_db' "select count(*) from outbox_events where aggregate_type = 'Restaurant' and aggregate_id in ($(ConvertTo-QuotedList $delRestIds))")
    'dish_documents'       = [long](Get-Scalar 'restaurant_db' "select count(*) from dish_documents where dish_id in (select id from dishes where restaurant_id in ($rList))")
    'dishes'               = [long](Get-Scalar 'restaurant_db' "select count(*) from dishes where restaurant_id in ($rList)")
    'menu_categories'      = [long](Get-Scalar 'restaurant_db' "select count(*) from menu_categories where restaurant_id in ($rList)")
    'restaurant_documents' = [long](Get-Scalar 'restaurant_db' "select count(*) from restaurant_documents where restaurant_id in ($rList)")
    'restaurant_cuisines'  = [long](Get-Scalar 'restaurant_db' "select count(*) from restaurant_cuisines where restaurant_id in ($rList)")
}
$restaurantTables = @('restaurants', 'restaurant_cuisines', 'restaurant_documents', 'menu_categories', 'dishes', 'dish_documents', 'outbox_events', 'completed_orders', 'reviews')
$restaurantBefore = Get-CountMap 'restaurant_db' $restaurantTables

Write-Host ''
Write-Host '################ restaurant_db ################' -ForegroundColor Magenta
$byRestPattern = @($delRests | Group-Object { (($_.Ten -replace '[0-9]+', 'N') -replace ' (A|B|C|D|E|b)( |$)', ' <chữ>$2') } | Sort-Object Name | ForEach-Object { [pscustomobject]@{ Mau = $_.Name; SoLuong = $_.Count; Duyet = (($_.Group | Group-Object Duyet | ForEach-Object { "$($_.Name)=$($_.Count)" }) -join ' '); MaNhoNhat = ($_.Group | Measure-Object Ma -Minimum).Minimum; MaLonNhat = ($_.Group | Measure-Object Ma -Maximum).Maximum } })
Write-Table $byRestPattern "Quán SẼ XÓA: $($delRests.Count) (gộp theo mẫu tên)"
Write-Table $delRests "Quán SẼ XÓA – chi tiết ($($delRests.Count))"
Write-Table ($restDeps.Keys | ForEach-Object { [pscustomobject]@{ Bang = $_; SoDongSeXoa = $restDeps[$_] } }) 'Dữ liệu đi kèm của các quán sẽ xóa (restaurant_db)'
Write-Table $keepRests "Quán GIỮ LẠI ($($keepRests.Count))"

# ---------------------------------------------------------------------------------------------------------------
# 2b. payment_db: thanh toán của tài khoản thử (tính năng 010, research.md D142)
# ---------------------------------------------------------------------------------------------------------------
# Danh sách mã tài khoản thử ($delUserIds) đã lấy ở mục 1, TRƯỚC mọi lệnh xóa ở identity_db. Không đụng processed_events
# và order_db. Hai database riêng nên việc so customer_id với identity_db.users làm ở PowerShell.

$payDbExists = (Get-Scalar 'postgres' "select count(*) from pg_database where datname = 'payment_db'") -eq '1'
$payReady = $false
if ($payDbExists) { $payReady = (Get-Scalar 'payment_db' "select to_regclass('public.payments') is not null") -eq 't' }
$delPays = @()
$delPayIds = @()
$paySuspects = @()
$paySuspectRows = 0
$payTxCount = 0
$payRefundCount = 0
$payRefundByStatus = @()
$payRefundPending = 0
$payIpnCount = 0
$payOutboxCount = 0
$payOrderIds = "'-'"
$payOrphanIpn = 0
$payOrphanOutbox = 0
$paymentTables = @('payments', 'payment_transactions', 'refunds', 'vnpay_ipn_logs', 'outbox_events', 'processed_events')
$paymentBefore = $null

Write-Host ''
Write-Host '################ payment_db ################' -ForegroundColor Magenta
if (-not $payReady) {
    $why = if ($payDbExists) { 'chưa có bảng payments (payment-service chưa chạy Flyway)' } else { 'không tồn tại' }
    Write-Host "payment_db $why`: bỏ qua phần thanh toán." -ForegroundColor Yellow
}
else {
    $payWhere = "customer_id in ($idList)"
    $rows = Get-Rows 'payment_db' "select id, order_id, order_code, customer_id, method, amount, status, to_char(created_at at time zone 'UTC','YYYY-MM-DD HH24:MI') from payments where $payWhere order by id"
    $delPays = @($rows | ForEach-Object { [pscustomobject]@{ Ma = [long]$_[0]; Don = [long]$_[1]; MaDon = $_[2]; Khach = [long]$_[3]; HinhThuc = $_[4]; SoTien = [long]$_[5]; TrangThai = $_[6]; Tao = $_[7] } })
    $delPayIds = @($delPays | ForEach-Object { $_.Ma })
    $pList = ConvertTo-InList $delPayIds
    $payTxCount = [long](Get-Scalar 'payment_db' "select count(*) from payment_transactions where payment_id in ($pList)")
    $payRefundByStatus = @((Get-Rows 'payment_db' "select status, count(*) from refunds where payment_id in ($pList) group by status order by status") | ForEach-Object { [pscustomobject]@{ TrangThai = $_[0]; SoDongSeXoa = [long]$_[1] } })
    $payRefundCount = [long]($payRefundByStatus | Measure-Object SoDongSeXoa -Sum).Sum
    $payRefundPending = [long]($payRefundByStatus | Where-Object { $_.TrangThai -eq 'PENDING' } | Measure-Object SoDongSeXoa -Sum).Sum
    $payIpnCount = [long](Get-Scalar 'payment_db' "select count(*) from vnpay_ipn_logs where txn_ref in (select txn_ref from payment_transactions where payment_id in ($pList))")
    # aggregate_id của sự kiện Payment là mã đơn dạng chuỗi (PaymentEventWriter)
    $payOrderIds = ConvertTo-QuotedList @($delPays | ForEach-Object { $_.Don })
    $payOutboxCount = [long](Get-Scalar 'payment_db' "select count(*) from outbox_events where aggregate_type = 'Payment' and aggregate_id in ($payOrderIds)")
    $payOrphanIpn = [long](Get-Scalar 'payment_db' "select count(*) from vnpay_ipn_logs l where not exists (select 1 from payment_transactions t where t.txn_ref = l.txn_ref)")
    $payOrphanOutbox = [long](Get-Scalar 'payment_db' "select count(*) from outbox_events o where o.aggregate_type = 'Payment' and not exists (select 1 from payments p where p.order_id::text = o.aggregate_id)")

    $userIds = New-Object 'System.Collections.Generic.HashSet[long]'
    foreach ($r in (Get-Rows 'identity_db' 'select id from users')) { [void]$userIds.Add([long]$r[0]) }
    $rows = Get-Rows 'payment_db' "select customer_id, count(*), string_agg(distinct status, ' '), min(order_id), max(order_id) from payments group by customer_id order by customer_id"
    $paySuspects = @($rows | Where-Object { -not $userIds.Contains([long]$_[0]) } | ForEach-Object {
            [pscustomobject]@{ Khach = [long]$_[0]; SoBanGhi = [long]$_[1]; TrangThai = $_[2]; DonNhoNhat = [long]$_[3]; DonLonNhat = [long]$_[4]; GhiChu = 'NGHI VẤN: khách không còn trong identity_db.users, giữ' }
        })
    $paySuspectRows = [long]($paySuspects | Measure-Object SoBanGhi -Sum).Sum
    $paymentBefore = Get-CountMap 'payment_db' $paymentTables

    $byPayStatus = @($delPays | Group-Object TrangThai | Sort-Object Name | ForEach-Object { [pscustomobject]@{ TrangThai = $_.Name; SoLuong = $_.Count; TongTien = ($_.Group | Measure-Object SoTien -Sum).Sum } })
    Write-Table $byPayStatus "Thanh toán SẼ XÓA: $($delPays.Count) (gộp theo trạng thái)"
    Write-Table $delPays "Thanh toán SẼ XÓA – chi tiết ($($delPays.Count))"
    Write-Table @(
        [pscustomobject]@{ Bang = 'vnpay_ipn_logs'; SoDongSeXoa = $payIpnCount }
        [pscustomobject]@{ Bang = 'refunds'; SoDongSeXoa = $payRefundCount }
        [pscustomobject]@{ Bang = 'outbox_events (Payment)'; SoDongSeXoa = $payOutboxCount }
        [pscustomobject]@{ Bang = 'payment_transactions (ON DELETE CASCADE)'; SoDongSeXoa = $payTxCount }
    ) 'Dữ liệu đi kèm của các thanh toán sẽ xóa (payment_db)'
    Write-Table $payRefundByStatus 'refunds sẽ xóa, theo trạng thái'
    if ($payRefundPending -gt 0) {
        Write-Host "CẢNH BÁO: có $payRefundPending lệnh hoàn PENDING sẽ bị xóa; payment-service đang chạy có thể đang xử lý chúng." -ForegroundColor Yellow
    }
    Write-Table $paySuspects "NGHI VẤN – thanh toán của khách không còn trong identity_db.users; KHÔNG xóa ($(@($paySuspects).Count) khách, $paySuspectRows bản ghi)"
    Write-Host "NGHI VẤN – không xóa: vnpay_ipn_logs có txn_ref không còn giao dịch: $payOrphanIpn; sự kiện Payment không còn thanh toán: $payOrphanOutbox" -ForegroundColor Cyan
    Write-Host ("payment_db hiện có: payments {0}, payment_transactions {1}, refunds {2}, vnpay_ipn_logs {3}, outbox_events {4}, processed_events {5} (processed_events không bị đụng tới)" -f $paymentBefore['payments'], $paymentBefore['payment_transactions'], $paymentBefore['refunds'], $paymentBefore['vnpay_ipn_logs'], $paymentBefore['outbox_events'], $paymentBefore['processed_events'])
}

# ---------------------------------------------------------------------------------------------------------------
# 3. Tệp trong kho
# ---------------------------------------------------------------------------------------------------------------

$delDocFiles = @((Get-Rows 'restaurant_db' "select file_url from restaurant_documents where restaurant_id in ($rList)") | ForEach-Object { $_[0] })
$allDocFiles = @((Get-Rows 'restaurant_db' 'select file_url from restaurant_documents') | ForEach-Object { $_[0] })
$delImgFiles = @((Get-Rows 'restaurant_db' "select image_url from dishes where restaurant_id in ($rList) and image_url is not null") | ForEach-Object { $_[0] })
$allImgFiles = @((Get-Rows 'restaurant_db' 'select image_url from dishes where image_url is not null') | ForEach-Object { $_[0] })
# Ảnh quán (tính năng 007): logo_url, cover_image_url là khóa <UUID>.<đuôi> trong kho con restaurants/ của kho ảnh
$delRestImgFiles = @((Get-Rows 'restaurant_db' "select logo_url from restaurants where id in ($rList) and logo_url is not null union all select cover_image_url from restaurants where id in ($rList) and cover_image_url is not null") | ForEach-Object { $_[0] })
$allRestImgFiles = @((Get-Rows 'restaurant_db' 'select logo_url from restaurants where logo_url is not null union all select cover_image_url from restaurants where cover_image_url is not null') | ForEach-Object { $_[0] })
$restImgSub = 'restaurants'
$RestImagesDir = Join-Path $ImagesDir $restImgSub

$hostDocs = Get-HostFiles $DocumentsDir
$hostImgs = Get-HostFiles $ImagesDir              # chỉ tệp (-File): thư mục con restaurants/ không bị tính
$hostRestImgs = Get-HostFiles $RestImagesDir
$vDocs = Get-VolumeFiles $volDocs
$vImgs = @(Get-VolumeFiles $volImgs | Where-Object { $_ -ne $restImgSub })   # restaurants là thư mục con, không phải ảnh món lạ
$vRestImgs = Get-VolumeFiles $volImgs $restImgSub

$filePlan = New-Object System.Collections.Generic.List[object]
foreach ($f in $delDocFiles) {
    $filePlan.Add([pscustomobject]@{ Loai = 'giấy tờ'; Tep = $f; Host = ($hostDocs -contains $f); Volume = ($vDocs -contains $f); HopLe = ($f -match $fileNameRx) })
}
foreach ($f in $delImgFiles) {
    $filePlan.Add([pscustomobject]@{ Loai = 'ảnh món'; Tep = $f; Host = ($hostImgs -contains $f); Volume = ($vImgs -contains $f); HopLe = ($f -match $fileNameRx) })
}
foreach ($f in $delRestImgFiles) {
    $filePlan.Add([pscustomobject]@{ Loai = 'ảnh quán'; Tep = $f; Host = ($hostRestImgs -contains $f); Volume = ($vRestImgs -contains $f); HopLe = ($f -match $fileNameRx) })
}
$plannedHost = @($filePlan | Where-Object { $_.Host -and $_.HopLe })
$plannedVol = @($filePlan | Where-Object { $_.Volume -and $_.HopLe })
$plannedMissing = @($filePlan | Where-Object { -not $_.Host -and -not $_.Volume })
$plannedBadName = @($filePlan | Where-Object { -not $_.HopLe })

$orphans = New-Object System.Collections.Generic.List[object]
foreach ($f in $hostDocs) { if ($allDocFiles -notcontains $f) { $orphans.Add([pscustomobject]@{ Loai = 'giấy tờ'; Noi = 'host'; Tep = $f; LyDo = $(if ($f -like '*.part') { 'tệp .part' } else { 'không có bản ghi' }) }) } }
foreach ($f in $vDocs) { if ($allDocFiles -notcontains $f) { $orphans.Add([pscustomobject]@{ Loai = 'giấy tờ'; Noi = 'volume'; Tep = $f; LyDo = $(if ($f -like '*.part') { 'tệp .part' } else { 'không có bản ghi' }) }) } }
foreach ($f in $hostImgs) { if ($allImgFiles -notcontains $f) { $orphans.Add([pscustomobject]@{ Loai = 'ảnh món'; Noi = 'host'; Tep = $f; LyDo = $(if ($f -like '*.part') { 'tệp .part' } else { 'không có bản ghi' }) }) } }
foreach ($f in $vImgs) { if ($allImgFiles -notcontains $f) { $orphans.Add([pscustomobject]@{ Loai = 'ảnh món'; Noi = 'volume'; Tep = $f; LyDo = $(if ($f -like '*.part') { 'tệp .part' } else { 'không có bản ghi' }) }) } }
foreach ($f in $hostRestImgs) { if ($allRestImgFiles -notcontains $f) { $orphans.Add([pscustomobject]@{ Loai = 'ảnh quán'; Noi = 'host'; Tep = $f; LyDo = $(if ($f -like '*.part') { 'tệp .part' } else { 'không có bản ghi' }) }) } }
foreach ($f in $vRestImgs) { if ($allRestImgFiles -notcontains $f) { $orphans.Add([pscustomobject]@{ Loai = 'ảnh quán'; Noi = 'volume'; Tep = $f; LyDo = $(if ($f -like '*.part') { 'tệp .part' } else { 'không có bản ghi' }) }) } }

Write-Host ''
Write-Host '################ Tệp trong kho ################' -ForegroundColor Magenta
Write-Host ("Đang có: giấy tờ host {0}, giấy tờ volume {1}, ảnh món host {2}, ảnh món volume {3}, ảnh quán host {4}, ảnh quán volume {5} (kho con {6}/)" -f $hostDocs.Count, $vDocs.Count, $hostImgs.Count, $vImgs.Count, $hostRestImgs.Count, $vRestImgs.Count, $restImgSub)
Write-Host ("Bản ghi của quán sẽ xóa tham chiếu: {0} tệp giấy tờ, {1} tệp ảnh món, {2} tệp ảnh quán" -f $delDocFiles.Count, $delImgFiles.Count, $delRestImgFiles.Count)
Write-Host ("SẼ XÓA: {0} tệp ở host, {1} tệp ở volume; không thấy tệp ở đâu cả: {2} (chỉ xóa dòng DB); tên không đúng quy ước <UUID>.<đuôi> (không đụng tới): {3}" -f $plannedHost.Count, $plannedVol.Count, $plannedMissing.Count, $plannedBadName.Count)
if ($plannedMissing.Count -gt 0) { Write-Table ($plannedMissing | Select-Object Loai, Tep) 'Bản ghi sẽ xóa nhưng tệp không có trong kho (host lẫn volume)' }
Write-Table ($orphans | Sort-Object Loai, Noi, Tep) "NGHI VẤN – tệp mồ côi hoặc .part (không có bản ghi tham chiếu); KHÔNG xóa ($($orphans.Count))"

# ---------------------------------------------------------------------------------------------------------------
# 4. Sự kiện outbox không gắn với đối tượng nào còn tồn tại (nghi vấn)
# ---------------------------------------------------------------------------------------------------------------

$orphanIdentityEvents = [long](Get-Scalar 'identity_db' "select count(*) from outbox_events where aggregate_type = 'User' and (aggregate_id !~ '^[0-9]+$' or aggregate_id::bigint not in (select id from users))")
$orphanRestEvents = [long](Get-Scalar 'restaurant_db' "select count(*) from outbox_events where (aggregate_type = 'Restaurant' and aggregate_id not in (select id::text from restaurants)) or (aggregate_type = 'Dish' and aggregate_id not in (select id::text from dishes))")
Write-Host ''
Write-Host 'NGHI VẤN – sự kiện outbox mà đối tượng gốc không còn (không xóa):' -ForegroundColor Cyan
Write-Host "  identity_db: $orphanIdentityEvents; restaurant_db: $orphanRestEvents"

# ---------------------------------------------------------------------------------------------------------------
# 5. Tổng kết xem thử, hoặc áp dụng
# ---------------------------------------------------------------------------------------------------------------

Write-Host ''
Write-Host '================ TÓM TẮT ================' -ForegroundColor Yellow
Write-Host ("Tài khoản: xóa {0}, giữ {1}   |   Quán: xóa {2}, giữ {3}   |   Tệp: xóa {4} (host) + {5} (volume)" -f $delUsers.Count, $keepUsers.Count, $delRests.Count, $keepRests.Count, $plannedHost.Count, $plannedVol.Count)
if ($payReady) {
    Write-Host ("Thanh toán (payment_db): xóa {0} bản ghi payments (+ {1} payment_transactions, {2} refunds, {3} vnpay_ipn_logs, {4} outbox_events); nghi vấn giữ lại {5} bản ghi của {6} khách" -f $delPays.Count, $payTxCount, $payRefundCount, $payIpnCount, $payOutboxCount, $paySuspectRows, @($paySuspects).Count)
}
else {
    Write-Host 'Thanh toán (payment_db): bỏ qua (chưa có bảng payments).'
}

$previewKeys = Get-CacheKeys
if ($null -eq $previewKeys) {
    Write-Host "Khóa đệm Redis: không nối được container $script:Redis (sẽ cảnh báo và bỏ qua)." -ForegroundColor Yellow
}
else {
    Write-Host ("Khóa đệm Redis SẼ XÓA: {0} ({1}); giữ nguyên restaurant:gen::*, auth:*, request_rate_limiter.*." -f $previewKeys.Count, (Get-CacheSummary $previewKeys))
}

if (-not $Apply) {
    Write-Host 'Chế độ xem thử: KHÔNG xóa gì. Chạy lại với -Apply để sao lưu rồi xóa.' -ForegroundColor Green
    exit 0
}

if ($delUsers.Count -eq 0 -and $delRests.Count -eq 0) {
    # Không có gì để xóa trong database, nhưng đệm có thể còn sót từ lần dọn trước: vẫn xóa khóa đệm
    Remove-CacheKeys
    Write-Host 'Không có gì để xóa.'
    exit 0
}

# --- Sao lưu -----------------------------------------------------------------------------------------------------
New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
$ignored = & git check-ignore -q (Join-Path $BackupDir 'x.dump')
if ($LASTEXITCODE -ne 0) { Write-Host "CẢNH BÁO: $BackupDir chưa nằm trong .gitignore." -ForegroundColor Red; exit 2 }

$cleanPayments = $payReady -and $delPays.Count -gt 0
$backupDbs = @('identity_db', 'restaurant_db')
if ($cleanPayments) { $backupDbs += 'payment_db' }

foreach ($db in $backupDbs) {
    $inside = "/tmp/$db-$stamp.dump"
    & docker exec $script:Pg pg_dump -U postgres -Fc -f $inside $db
    if ($LASTEXITCODE -ne 0) { throw "pg_dump $db lỗi" }
    $target = Join-Path $BackupDir "$db-$stamp.dump"
    & docker cp "${script:Pg}:$inside" $target
    if ($LASTEXITCODE -ne 0) { throw "docker cp $db lỗi" }
    & docker exec $script:Pg rm -f $inside | Out-Null
    # Kiểm bản sao lưu ở máy host TRƯỚC khi xóa bất cứ thứ gì: tồn tại, > 0 byte, đọc được bằng pg_restore --list
    if (-not (Test-Path -LiteralPath $target)) { throw "Bản sao lưu $db không có ở $target; dừng, chưa xóa gì" }
    $size = (Get-Item -LiteralPath $target).Length
    if ($size -le 0) { throw "Bản sao lưu $db rỗng; dừng, chưa xóa gì" }
    $verify = "/tmp/verify-$db-$stamp.dump"
    & docker cp $target "${script:Pg}:$verify"
    if ($LASTEXITCODE -ne 0) { throw "Không đưa bản sao lưu $db vào container để kiểm; dừng, chưa xóa gì" }
    $listing = @(& docker exec $script:Pg pg_restore --list $verify)
    $listExit = $LASTEXITCODE
    & docker exec $script:Pg rm -f $verify | Out-Null
    $entries = @($listing | Where-Object { $_ -and -not $_.StartsWith(';') }).Count
    if ($listExit -ne 0 -or $entries -lt 10) { throw "Bản sao lưu $db không đọc được bằng pg_restore --list (thoát $listExit, $entries mục); dừng, chưa xóa gì" }
    Write-Host ("Đã sao lưu và kiểm {0}: {1} ({2:N0} byte, {3} mục pg_restore --list)" -f $db, $target, $size, $entries) -ForegroundColor Green
}

function Invoke-SqlFile([string]$Db, [string]$Name, [string]$Sql) {
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    $local = Join-Path ([System.IO.Path]::GetTempPath()) "$Name-$stamp.sql"
    [System.IO.File]::WriteAllText($local, $Sql, $utf8)
    try {
        & docker cp $local "${script:Pg}:/tmp/$Name.sql"
        if ($LASTEXITCODE -ne 0) { throw "docker cp $Name lỗi" }
        # -1: một giao dịch; ON_ERROR_STOP: lỗi đầu tiên hủy cả giao dịch
        & docker exec $script:Pg psql -U postgres -d $Db -v ON_ERROR_STOP=1 -1 -f "/tmp/$Name.sql"
        if ($LASTEXITCODE -ne 0) { throw "Giao dịch xóa trên $Db lỗi và đã được hủy (không đổi gì ở $Db)" }
    }
    finally {
        & docker exec $script:Pg rm -f "/tmp/$Name.sql" | Out-Null
        Remove-Item -LiteralPath $local -Force -ErrorAction SilentlyContinue
    }
}

# --- payment_db: TRƯỚC identity_db (lỗi ở đây thì tài khoản thử còn nguyên, chạy lại được) ---------------------------
if ($cleanPayments) {
    $payIdList = ConvertTo-InList $delPayIds
    # Thứ tự: nhật ký IPN phải xóa khi payment_transactions còn (txn_ref lấy từ đó); refunds trước payments (khóa ngoại)
    $sql = @"
DELETE FROM vnpay_ipn_logs WHERE txn_ref IN (SELECT txn_ref FROM payment_transactions WHERE payment_id IN ($payIdList));
DELETE FROM refunds        WHERE payment_id IN ($payIdList);
DELETE FROM outbox_events  WHERE aggregate_type = 'Payment' AND aggregate_id IN ($payOrderIds);
DELETE FROM payments       WHERE id IN ($payIdList) AND customer_id IN ($idList);
"@
    Write-Host 'Xóa payment_db ...'
    Invoke-SqlFile 'payment_db' 'clean-payment' $sql
}

# --- identity_db -------------------------------------------------------------------------------------------------
if ($delUsers.Count -gt 0) {
    $sql = @"
DELETE FROM refresh_tokens      WHERE user_id IN ($idList);
DELETE FROM verification_tokens WHERE user_id IN ($idList);
DELETE FROM addresses           WHERE user_id IN ($idList);
DELETE FROM outbox_events       WHERE aggregate_type = 'User' AND aggregate_id IN ($idQuoted);
DELETE FROM user_roles          WHERE user_id IN ($idList);
DELETE FROM users               WHERE id IN ($idList) AND $testUserWhere;
"@
    Write-Host 'Xóa identity_db ...'
    Invoke-SqlFile 'identity_db' 'clean-identity' $sql
}

# --- restaurant_db -----------------------------------------------------------------------------------------------
if ($delRests.Count -gt 0) {
    $sql = @"
DELETE FROM review_items          WHERE review_id IN (SELECT id FROM reviews WHERE restaurant_id IN ($rList));
DELETE FROM reviews               WHERE restaurant_id IN ($rList);
DELETE FROM completed_order_items WHERE order_id IN (SELECT order_id FROM completed_orders WHERE restaurant_id IN ($rList));
DELETE FROM completed_orders      WHERE restaurant_id IN ($rList);
DELETE FROM outbox_events         WHERE aggregate_type = 'Dish' AND aggregate_id IN (SELECT id::text FROM dishes WHERE restaurant_id IN ($rList));
DELETE FROM outbox_events         WHERE aggregate_type = 'Restaurant' AND aggregate_id IN ($(ConvertTo-QuotedList $delRestIds));
DELETE FROM dish_documents        WHERE dish_id IN (SELECT id FROM dishes WHERE restaurant_id IN ($rList));
DELETE FROM dishes                WHERE restaurant_id IN ($rList);
DELETE FROM menu_categories       WHERE restaurant_id IN ($rList);
DELETE FROM restaurant_documents  WHERE restaurant_id IN ($rList);
DELETE FROM restaurant_cuisines   WHERE restaurant_id IN ($rList);
DELETE FROM restaurants           WHERE id IN ($rList) AND owner_id NOT IN ($(ConvertTo-InList $protectedOwnerIds));
"@
    Write-Host 'Xóa restaurant_db ...'
    Invoke-SqlFile 'restaurant_db' 'clean-restaurant' $sql
}

# --- Khóa đệm Redis: ngay sau hai giao dịch xóa thành công, trước khi xóa tệp -------------------------------------------
Remove-CacheKeys

# --- Tệp (chỉ của các quán vừa xóa, chỉ tên đúng quy ước <UUID>.<đuôi>) -----------------------------------------------
$deletedHost = 0
foreach ($p in $plannedHost) {
    $dir = if ($p.Loai -eq 'giấy tờ') { $DocumentsDir } elseif ($p.Loai -eq 'ảnh quán') { $RestImagesDir } else { $ImagesDir }
    $path = Join-Path $dir $p.Tep
    if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Force; $deletedHost++ }
}
Write-Host "Đã xóa $deletedHost tệp ở host."

function Remove-VolumeFiles([string]$Volume, [string[]]$Names, [string]$Sub = '') {
    if ([string]::IsNullOrEmpty($Volume) -or @($Names).Count -eq 0) { return }
    # Tên tệp (UUID) đi qua stdin. PowerShell 5.1 chèn BOM vào đầu và \r vào cuối luồng nên tên đầu và tên cuối hỏng;
    # grep -o chỉ giữ đúng chuỗi <UUID>.<đuôi>, bỏ mọi ký tự thừa, rồi xargs xóa từng tệp trong /d (hoặc /d/<Sub>).
    $dir = if ($Sub) { '/d/' + $Sub } else { '/d' }
    ($Names -join "`n") | & docker run --rm -i -v "${Volume}:/d" --entrypoint sh $script:PgImage -c ('cd ' + $dir + ' && grep -oE ''[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.(pdf|png|jpg|jpeg)'' | xargs -r rm -f --')
    if ($LASTEXITCODE -ne 0) { throw "Xóa tệp trong volume $Volume lỗi" }
    # Kiểm lại: tệp vừa xóa không được còn trong volume
    $left = @(Get-VolumeFiles $Volume $Sub | Where-Object { $Names -contains $_ })
    if ($left.Count -gt 0) { throw "Volume $Volume còn $($left.Count) tệp lẽ ra đã xóa: $($left -join ', ')" }
}
$volDocNames = @($plannedVol | Where-Object { $_.Loai -eq 'giấy tờ' } | ForEach-Object { $_.Tep })
$volImgNames = @($plannedVol | Where-Object { $_.Loai -eq 'ảnh món' } | ForEach-Object { $_.Tep })
$volRestImgNames = @($plannedVol | Where-Object { $_.Loai -eq 'ảnh quán' } | ForEach-Object { $_.Tep })
Remove-VolumeFiles $volDocs $volDocNames
Remove-VolumeFiles $volImgs $volImgNames
Remove-VolumeFiles $volImgs $volRestImgNames $restImgSub
Write-Host ("Đã yêu cầu xóa {0} tệp giấy tờ, {1} tệp ảnh món và {2} tệp ảnh quán ở volume." -f $volDocNames.Count, $volImgNames.Count, $volRestImgNames.Count)

# --- Số liệu sau ------------------------------------------------------------------------------------------------
$identityAfter = Get-CountMap 'identity_db' $identityTables
$restaurantAfter = Get-CountMap 'restaurant_db' $restaurantTables
Write-BeforeAfter 'identity_db: trước và sau' $identityBefore $identityAfter
Write-BeforeAfter 'restaurant_db: trước và sau' $restaurantBefore $restaurantAfter
if ($payReady) {
    $paymentAfter = Get-CountMap 'payment_db' $paymentTables
    Write-BeforeAfter 'payment_db: trước và sau' $paymentBefore $paymentAfter
}
$hostDocsAfter = Get-HostFiles $DocumentsDir
$vDocsAfter = Get-VolumeFiles $volDocs
$vImgsAfter = @(Get-VolumeFiles $volImgs | Where-Object { $_ -ne $restImgSub })
$vRestImgsAfter = Get-VolumeFiles $volImgs $restImgSub
Write-Host ("Tệp giấy tờ host: {0} -> {1}; volume giấy tờ: {2} -> {3}; volume ảnh món: {4} -> {5}; volume ảnh quán: {6} -> {7}" -f $hostDocs.Count, $hostDocsAfter.Count, $vDocs.Count, $vDocsAfter.Count, $vImgs.Count, $vImgsAfter.Count, $vRestImgs.Count, $vRestImgsAfter.Count)
Write-Host 'Hoàn tất. Bản sao lưu nằm trong data/backup/ (khôi phục bằng pg_restore nếu cần).' -ForegroundColor Green
