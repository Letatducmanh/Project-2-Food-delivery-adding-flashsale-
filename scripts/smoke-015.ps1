<#
.SYNOPSIS
  Smoke cho đơn Flash Sale, hoàn kho và đối soát (tính năng 015; specs/015-fs-don-hoan-kho/quickstart.md mục 3).

.DESCRIPTION
  Điều kiện: Docker Compose đang chạy với hồ sơ gateway; image order-service, flashsale-service, api-gateway đã dựng lại từ
  mã của 015; payment-service có VNPAY_HASH_SECRET; dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (chủ quán
  mau.quan01 có món còn bán); Admin có sẵn admin@giaodoan.local. flashsale-service phải chạy với
  FLASHSALE_RESERVATION_HOLD=1m và FLASHSALE_RECONCILE_BUFFER=70s (bước 9 tính giờ chờ theo hai giá trị này), payment-service
  với PAYMENT_PROVIDER=mock (bước 6 trả tiền bằng đường Mock); khối lệnh trong quickstart.md đã đặt cả ba. Script KHÔNG tự
  khởi động hay dựng lại service và KHÔNG nạp dữ liệu mẫu. Cả script chạy khoảng 9 phút.

  Script GHI dữ liệu: một phiên riêng (tên bắt đầu bằng 'Smoke015'), một món đăng ký, hai tài khoản khách mới, vài đơn. Cuối
  script hủy các đơn còn sống, chờ lượt giữ RELEASED, rồi mới dọn phiên, đăng ký, lượt giữ, dòng outbox và khóa Redis CỦA
  PHIÊN ĐÓ (tắt bằng -KeepData). Đơn, tài khoản khách và thông điệp đã lên topic thì ở lại vì không có đường xóa.

  Mật khẩu chỉ nằm trong bộ nhớ (SEED_PASSWORD, SMOKE_ADMIN_PASSWORD; mật khẩu khách sinh ngẫu nhiên). Không in mật khẩu,
  token, thông tin nhận hàng, liên kết thanh toán hay nội dung thông điệp Kafka.

  Bước 0 kiểm điều kiện; 1 tạo phiên; 2 mua và chờ có đơn; 3 đọc đơn, lấy liên kết thanh toán; 4 đọc lượt giữ của người
  khác; 5 bỏ thanh toán, chờ hoàn kho; 6 mua lại và trả tiền; 7 đơn COD thường; 8 hai topic thông điệp hỏng; 9 đối soát sau
  khi phiên kết thúc; 10 dọn, kèm kiểm dòng đối soát không đổi khi đơn bị hủy muộn.

  Thoát với mã 0 nếu mọi bước đạt, 1 nếu có bước không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER SeedPassword
  Mật khẩu của chủ quán mẫu. Mặc định biến môi trường SEED_PASSWORD. Không in ra.

.PARAMETER AdminPassword
  Mật khẩu của Admin có sẵn. Mặc định biến môi trường SMOKE_ADMIN_PASSWORD. Không in ra.

.PARAMETER WaitOnly
  Chỉ chạy bước 0: chờ tối đa 180 giây tới khi Gateway gọi được cả năm service. Không tạo dữ liệu.

.PARAMETER KeepData
  Không xóa dữ liệu của phiên thử (đơn còn sống vẫn được hủy).

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả dạng Markdown vào tệp này.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$SeedPassword = $env:SEED_PASSWORD,
    [string]$AdminPassword = $env:SMOKE_ADMIN_PASSWORD,
    [switch]$WaitOnly,
    [switch]$KeepData,
    [string]$MarkdownOut = ''
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
$runClock = [System.Diagnostics.Stopwatch]::StartNew()
$runStartIso = [DateTime]::UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", [System.Globalization.CultureInfo]::InvariantCulture)

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$fsGw = "$Gateway/api/flashsale-service"
$osGw = "$Gateway/api/order-service"
$pyGw = "$Gateway/api/payment-service"
$deadLetterTopics = @('flashsale-events.order-service-flashsale.DLT', 'order-events.flashsale-service.DLT')
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-015-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho tên phiên và tài khoản thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:block = '0'
$script:sessionId = 0
$script:itemId = 0
$script:admin = $null
$script:merchant = $null
$script:customers = New-Object System.Collections.Generic.List[object]

$startInSeconds = 60
# Phiên 240 giây: đủ cho bước 1 đến 8, và đối soát (bước 9) xong trước khi đơn chờ quán xác nhận bị hủy vì quá hạn (7 phút)
$lengthSeconds = 240
$totalQuantity = 5
$holdSeconds = 60              # FLASHSALE_RESERVATION_HOLD=1m
$reconcileBufferSeconds = 70   # FLASHSALE_RECONCILE_BUFFER=70s
$reconcileIntervalSeconds = 30 # app.flashsale.reconcile.interval
$script:reconciledLine = ''
# Thông tin nhận hàng giả
$marks = @("SMOKETEN$sfx", ('09{0}99' -f $sfx), "SMOKEDUONG$sfx")

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo smoke-014.ps1)
# ---------------------------------------------------------------------------------------------------------------

function Write-TextFile([string]$Text, [string]$Ext = 'txt') {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $Ext)
    [System.IO.File]::WriteAllText($path, $Text, $utf8NoBom)
    return $path
}

# Gọi API bằng curl.exe, trả @{ Status; Json; Error }. KHÔNG dùng cho thân có mật khẩu (xem Invoke-SecretPost).
function Invoke-Api {
    param([string]$Method = 'POST', [string]$Url, $Body = $null, $Account = $null, [hashtable]$Headers = @{})
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $temps = New-Object System.Collections.Generic.List[string]
    $temps.Add($outFile)
    $curlArgs = @('-s', '-S', '--max-time', '20', '-X', $Method, $Url, '-o', $outFile, '-w', '%{http_code}')
    if ($null -ne $Body) {
        $json = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Compress -Depth 6 }
        $bodyFile = Write-TextFile $json 'json'
        $temps.Add($bodyFile)
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + $bodyFile))
    }
    if ($null -ne $Account) {
        # Tiêu đề Authorization đi qua tệp tạm để token không nằm trên dòng lệnh
        $authFile = Write-TextFile ("Authorization: Bearer {0}" -f $Account.Token)
        $temps.Add($authFile)
        $curlArgs += @('-H', ('@' + $authFile))
    }
    foreach ($k in $Headers.Keys) {
        $headerFile = Write-TextFile ("{0}: {1}" -f $k, $Headers[$k])
        $temps.Add($headerFile)
        $curlArgs += @('-H', ('@' + $headerFile))
    }
    $ErrorActionPreference = 'Continue'
    $meta = (& curl.exe @curlArgs 2>$null)
    $curlExit = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    $text = ''
    if ($curlExit -eq 0 -and (Test-Path -LiteralPath $outFile)) { $text = [System.IO.File]::ReadAllText($outFile, [System.Text.Encoding]::UTF8) }
    foreach ($t in $temps) { Remove-Item -LiteralPath $t -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Milliseconds 100
    if ($curlExit -ne 0) {
        return @{ Status = 0; Json = $null; Error = "curl.exe thoát mã $curlExit khi gọi $Method" }
    }
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = [int]([string]$meta).Trim(); Json = $parsed; Error = $null }
}

# POST có mật khẩu (đăng ký, đăng nhập): thân chỉ nằm trong bộ nhớ, KHÔNG ghi ra tệp tạm.
function Invoke-SecretPost([string]$Url, $Body) {
    $bytes = [System.Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Compress -Depth 4))
    $status = 0; $text = ''
    try {
        $w = Invoke-WebRequest -UseBasicParsing -Method Post -Uri $Url -ContentType 'application/json; charset=utf-8' -Body $bytes -TimeoutSec 20
        $status = [int]$w.StatusCode
        $w.RawContentStream.Position = 0
        $text = (New-Object System.IO.StreamReader($w.RawContentStream, [System.Text.Encoding]::UTF8)).ReadToEnd()
    } catch {
        if ($null -eq $_.Exception.Response) {
            Start-Sleep -Milliseconds 100
            return @{ Status = 0; Json = $null; Error = "không gọi được POST $Url" }
        }
        $status = [int]$_.Exception.Response.StatusCode
    }
    Start-Sleep -Milliseconds 100
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = $status; Json = $parsed; Error = $null }
}

function Login([string]$Email, [string]$Pass) {
    return Invoke-SecretPost "$idGw/auth/login" ([ordered]@{ email = $Email; password = $Pass })
}

function Add-Result([string]$Scenario, [string]$Expected, [string]$Actual, [bool]$Ok) {
    $results.Add([pscustomobject]@{ Block = $script:block; Scenario = $Scenario; Expected = $Expected; Actual = $Actual; Ok = $Ok }) | Out-Null
    $mark = if ($Ok) { 'ĐẠT' } else { 'TRƯỢT' }
    $color = if ($Ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  (mong đợi {2}, thực tế {3})" -f $mark, $Scenario, $Expected, $Actual) -ForegroundColor $color
}

# Kiểm mã HTTP và (tùy chọn) điều kiện thêm. Không bao giờ in thân phản hồi: có thông tin nhận hàng và liên kết thanh toán.
function Check([string]$Scenario, [string]$Expected, $Response, [int]$ExpectedStatus, [scriptblock]$Extra = $null) {
    $passed = ($Response.Status -eq $ExpectedStatus)
    if ($passed -and $null -ne $Extra) {
        try { $passed = [bool](& $Extra $Response) } catch { $passed = $false }
    }
    $actual = "$($Response.Status)"
    if ($null -ne $Response.Json -and $Response.Json.code) { $actual += " $($Response.Json.code)" }
    if (-not $passed -and $Response.Error) { $actual += "; $($Response.Error)" }
    Add-Result $Scenario $Expected $actual $passed
}

function Section([string]$Block, [string]$Title) {
    $script:block = $Block
    Write-Host ""; Write-Host "== Bước $Block – $Title" -ForegroundColor Cyan
}

# Chờ tối đa $Seconds giây đến khi $Probe trả $true; trả @{ Ok; Seconds }.
function Wait-Until([int]$Seconds, [scriptblock]$Probe) {
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    while ($true) {
        $ok = $false
        try { $ok = [bool](& $Probe) } catch { $ok = $false }
        if ($ok -or $clock.Elapsed.TotalSeconds -ge $Seconds) { return @{ Ok = $ok; Seconds = $clock.Elapsed.TotalSeconds } }
        Start-Sleep -Milliseconds 1000
    }
}

function Invoke-Redis([string[]]$RedisArgs) {
    $out = & docker compose exec -T redis redis-cli @RedisArgs
    if ($LASTEXITCODE -ne 0) { throw "redis-cli lỗi: $($RedisArgs -join ' ')" }
    return (($out | Out-String).Trim())
}
function Invoke-Db([string]$User, [string]$Database, [string]$Sql) {
    $out = & docker compose exec -T postgres psql -U $User -d $Database -t -A -F '|' -v ON_ERROR_STOP=1 -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi ($Database)" }
    return (($out | Out-String).Trim())
}
function Invoke-FlashSaleDb([string]$Sql) { return Invoke-Db 'flashsale_svc' 'flashsale_db' $Sql }
function Invoke-OrderDb([string]$Sql) { return Invoke-Db 'order_svc' 'order_db' $Sql }

# Số bản ghi đã ghi vào một topic (tổng offset cuối của mọi partition). Topic chưa có thì -1.
function Get-RecordCount([string]$Topic) {
    $ErrorActionPreference = 'Continue'
    $out = & docker compose exec -T kafka /opt/kafka/bin/kafka-get-offsets.sh --bootstrap-server localhost:19092 --topic $Topic 2>$null
    if ($LASTEXITCODE -ne 0) { return -1 }
    $sum = 0
    foreach ($line in @($out)) {
        if ([string]$line -match ':(\d+)\s*$') { $sum += [long]$Matches[1] }
    }
    return $sum
}

function Add-Measure([string]$Text) { $measures.Add($Text) | Out-Null }

function New-Password { return ('Sm' + [guid]::NewGuid().ToString('N').Substring(0, 14) + '8') }

function New-Customer([string]$Tag, [string]$PhoneTail) {
    $email = "smoke15$Tag$sfx@example.com"
    $secret = New-Password
    $reg = Invoke-SecretPost "$idGw/auth/register/customer" ([ordered]@{ fullName = "Smoke15 Khach $Tag $sfx"; email = $email; phone = ('09{0}{1}' -f $sfx, $PhoneTail); password = $secret })
    Add-Result "Đăng ký khách thử $Tag" '201' "$($reg.Status)" ($reg.Status -eq 201)
    $login = Login $email $secret
    $token = ''
    if ($login.Status -eq 200) { $token = [string]$login.Json.accessToken }
    Add-Result "Đăng nhập khách thử $Tag" '200, có accessToken' "$($login.Status)" ([bool]$token)
    if (-not $token) { throw 'Không có tài khoản khách thử; dừng các bước sau.' }
    $customer = @{ Token = $token }
    $script:customers.Add($customer)
    return $customer
}

function New-Delivery {
    return [ordered]@{ recipientName = $marks[0]; recipientPhone = $marks[1]; deliveryStreet = $marks[2]
        deliveryWard = 'Phường Hàng Bài'; deliveryProvince = 'Hà Nội' }
}

function Buy($Account, [int]$Quantity) {
    $body = New-Delivery
    $body.itemId = $script:itemId
    $body.quantity = $Quantity
    return Invoke-Api -Url "$fsGw/reservations" -Account $Account -Body $body
}

function Get-Reservation($Account, [string]$Id) {
    return Invoke-Api -Method GET -Url "$fsGw/reservations/$Id" -Account $Account
}

# Chờ lượt giữ tới trạng thái $Status; trả @{ Ok; Seconds; Json }.
function Wait-Reservation($Account, [string]$Id, [string]$Status, [int]$Seconds) {
    $script:seen = $null
    $w = Wait-Until $Seconds {
        $r = Get-Reservation $Account $Id
        if ($r.Status -eq 200) { $script:seen = $r.Json }
        ($r.Status -eq 200) -and ($r.Json.status -eq $Status)
    }
    return @{ Ok = $w.Ok; Seconds = $w.Seconds; Json = $script:seen }
}

# ---------------------------------------------------------------------------------------------------------------
# Bước 0: Gateway gọi được cả năm service
# ---------------------------------------------------------------------------------------------------------------

# Trả danh sách service chưa gọi được sau tối đa $Seconds giây; rỗng là đủ. Sai mật khẩu thì thoát mã 2 ngay.
function Wait-Services([int]$Seconds) {
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    while ($true) {
        $missing = @()
        if ($null -eq $script:admin) {
            $la = Login 'admin@giaodoan.local' $AdminPassword
            if ($la.Status -eq 401) { Write-Host 'Sai mật khẩu Admin (401). Dừng.' -ForegroundColor Red; exit 2 }
            if ($la.Status -eq 200) { $script:admin = @{ Token = [string]$la.Json.accessToken } }
        }
        if ($null -eq $script:merchant) {
            $lm = Login 'mau.quan01@example.com' $SeedPassword
            if ($lm.Status -eq 401) { Write-Host 'Sai mật khẩu chủ quán mẫu (401). Dừng.' -ForegroundColor Red; exit 2 }
            if ($lm.Status -eq 200) { $script:merchant = @{ Token = [string]$lm.Json.accessToken } }
        }
        if ($null -eq $script:admin -or $null -eq $script:merchant) { $missing += 'identity-service' }
        if ((Invoke-Api -Method GET -Url "$rsGw/restaurants?size=1").Status -ne 200) { $missing += 'restaurant-service' }
        if ((Invoke-Api -Method GET -Url "$fsGw/sessions").Status -ne 200) { $missing += 'flashsale-service' }
        if ($null -eq $script:merchant -or (Invoke-Api -Method GET -Url "$osGw/merchant/orders/pending" -Account $script:merchant).Status -ne 200) { $missing += 'order-service' }
        if ($null -eq $script:admin -or (Invoke-Api -Method GET -Url "$pyGw/admin/refunds?size=1" -Account $script:admin).Status -ne 200) { $missing += 'payment-service' }
        if ($missing.Count -eq 0 -or $clock.Elapsed.TotalSeconds -ge $Seconds) { return $missing }
        Start-Sleep -Seconds 3
    }
}

# ---------------------------------------------------------------------------------------------------------------
# Kịch bản
# ---------------------------------------------------------------------------------------------------------------

Section '0' 'điều kiện: mật khẩu, Gateway và năm service'
if ([string]::IsNullOrEmpty($SeedPassword) -or [string]::IsNullOrEmpty($AdminPassword)) {
    Write-Host 'Thiếu mật khẩu: đặt SEED_PASSWORD (chủ quán mẫu) và SMOKE_ADMIN_PASSWORD (Admin). Chưa làm gì.' -ForegroundColor Red
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 2
}
$missing = @(Wait-Services 180)
if ($missing.Count -gt 0) {
    Write-Host "Gateway chưa gọi được: $($missing -join ', '). Chưa tạo dữ liệu nào." -ForegroundColor Red
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 2
}
Add-Result 'Gateway gọi được cả năm service' 'đủ 5' 'đủ 5' $true
if ($WaitOnly) {
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 0
}

try {
    $ready = $false
    try { $ready = ((Invoke-Redis @('PING')) -eq 'PONG') -and ((Invoke-FlashSaleDb 'select 1') -eq '1') -and ((Invoke-OrderDb 'select 1') -eq '1') } catch { $ready = $false }
    if (-not $ready) { Write-Host 'Không đọc được Redis hoặc PostgreSQL qua docker compose exec. Chưa tạo dữ liệu nào.' -ForegroundColor Red; exit 2 }
    $deadBefore = @($deadLetterTopics | ForEach-Object { Get-RecordCount $_ })
    $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $script:merchant
    $dish = $null
    if ($me.Status -eq 200) {
        $menu = Invoke-Api -Method GET -Url "$rsGw/restaurants/$($me.Json.id)/menu"
        if ($menu.Status -eq 200) { $dish = @($menu.Json.categories | ForEach-Object { $_.dishes } | Where-Object { $_.available }) | Select-Object -First 1 }
    }
    if ($null -eq $dish) { Write-Host 'Quán mẫu không có món còn bán. Chưa tạo dữ liệu nào.' -ForegroundColor Red; exit 2 }

    Section '1' 'tạo phiên, đăng ký và duyệt món, chờ ACTIVE'
    $startAt = [DateTime]::UtcNow.AddSeconds($startInSeconds)
    $endAt = $startAt.AddSeconds($lengthSeconds)
    $iso = { param($t) $t.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", [System.Globalization.CultureInfo]::InvariantCulture) }
    $created = Invoke-Api -Url "$fsGw/admin/sessions" -Account $script:admin -Body ([ordered]@{ name = "Smoke015 $sfx"; startAt = (& $iso $startAt); endAt = (& $iso $endAt) })
    Check 'Admin tạo phiên' '201' $created 201
    if ($created.Status -ne 201) { throw 'Không tạo được phiên (khung giờ có thể chồng với phiên khác chưa kết thúc); dừng các bước sau.' }
    $script:sessionId = [long]$created.Json.id
    $sale = [long][math]::Floor([double]$dish.price * 0.7)
    if ($sale -lt 1 -or $sale -ge [long]$dish.price) { $sale = [long]$dish.price - 1 }
    $item = Invoke-Api -Url "$fsGw/merchant/items" -Account $script:merchant -Body ([ordered]@{ sessionId = $script:sessionId; dishId = [long]$dish.id; salePrice = $sale; totalQuantity = $totalQuantity; maxPerCustomer = 2 })
    if ($item.Status -ne 201) { throw "Không đăng ký được món (mã $($item.Status)); dừng các bước sau." }
    $script:itemId = [long]$item.Json.id
    Check 'Admin duyệt món' '200' (Invoke-Api -Url "$fsGw/admin/items/$($script:itemId)/approve" -Account $script:admin -Body '{}') 200
    $c1 = New-Customer 'a' '14'
    $c2 = New-Customer 'b' '15'
    $untilStart = [int][math]::Max([math]::Ceiling(($startAt - [DateTime]::UtcNow).TotalSeconds), 0)
    Write-Host "  Chờ tối đa $($untilStart + 40) giây tới khi phiên mở..."
    $open = Wait-Until ($untilStart + 40) { ((Invoke-FlashSaleDb "select status from flash_sale_sessions where id = $($script:sessionId)") -eq 'ACTIVE') -and ((Invoke-Redis @('EXISTS', "fs:stock:$($script:itemId)")) -eq '1') }
    Add-Result 'Phiên ACTIVE và món đã nạp Redis' 'có' $(if ($open.Ok) { 'có' } else { 'không' }) $open.Ok
    if (-not $open.Ok) { throw 'Phiên không mở; dừng các bước sau.' }

    Section '2' 'khách 1 mua 2 suất, chờ có đơn (SC-006)'
    $first = Buy $c1 2
    Check 'Khách 1 mua 2 suất' '201' $first 201
    if ($first.Status -ne 201) { throw 'Lượt mua đầu không thành công; các bước sau phụ thuộc nó nên dừng.' }
    $firstId = [string]$first.Json.reservationId
    $expiresAt = ([DateTime]$first.Json.expiresAt).ToUniversalTime()
    $ordered = Wait-Reservation $c1 $firstId 'ORDERED' 10
    $orderId = 0
    if ($ordered.Ok -and $ordered.Json.orderId) { $orderId = [long]$ordered.Json.orderId }
    Add-Result 'Lượt giữ thành ORDERED kèm orderId trong 10 giây' 'ORDERED, có orderId' ("{0}, orderId {1}, {2:0.0} giây" -f $ordered.Json.status, $orderId, $ordered.Seconds) ($ordered.Ok -and $orderId -gt 0)
    Add-Measure ("SC-006: có đơn sau {0:0.0} giây kể từ khi giữ suất (hỏi mỗi giây)." -f $ordered.Seconds)
    if ($orderId -le 0) { throw 'Không có đơn; các bước sau phụ thuộc nó nên dừng.' }

    Section '3' 'đọc đơn và lấy liên kết thanh toán'
    $order = Invoke-Api -Method GET -Url "$osGw/orders/$orderId" -Account $c1
    Check 'Đơn chờ thanh toán, đúng món và tổng tiền' '200, PENDING_PAYMENT' $order 200 {
        param($x)
        ($x.Json.status -eq 'PENDING_PAYMENT') -and ($x.Json.paymentMethod -eq 'VNPAY') -and ([long]$x.Json.subtotal -eq 2 * $sale) -and
        ([long]$x.Json.totalAmount -eq [long]$x.Json.subtotal + [long]$x.Json.shippingFee - [long]$x.Json.discountAmount)
    }
    $orderType = Invoke-OrderDb "select order_type from orders where id = $orderId"
    Add-Result 'Loại đơn trong order_db' 'FLASH_SALE' $orderType ($orderType -eq 'FLASH_SALE')
    $script:link = $null
    $linked = Wait-Until 15 {
        $script:link = Invoke-Api -Url "$pyGw/payments/orders/$orderId/payment-link" -Account $c1
        $script:link.Status -eq 201
    }
    Add-Result 'Lấy được liên kết thanh toán' '201, có liên kết' "$($script:link.Status) $($script:link.Json.code)" ($linked.Ok -and [bool]$script:link.Json.paymentUrl)
    $script:link = $null

    Section '4' 'lượt giữ của người khác và mã sai dạng'
    Check 'Khách 2 đọc lượt giữ của khách 1' '404 NOT_FOUND' (Get-Reservation $c2 $firstId) 404 { param($x) $x.Json.code -eq 'NOT_FOUND' }
    Check 'Đọc lượt giữ với mã sai dạng' '404 NOT_FOUND' (Get-Reservation $c1 'khong-phai-uuid') 404 { param($x) $x.Json.code -eq 'NOT_FOUND' }

    Section '5' 'không trả tiền, chờ quá hạn (SC-007)'
    $wait = [int][math]::Max([math]::Ceiling(($expiresAt - [DateTime]::UtcNow).TotalSeconds), 0) + 90
    Write-Host "  Chờ tối đa $wait giây..."
    $released = Wait-Reservation $c1 $firstId 'RELEASED' $wait
    $late = ([DateTime]::UtcNow - $expiresAt).TotalSeconds
    Add-Result 'Lượt giữ RELEASED vì quá hạn thanh toán' 'RELEASED, PAYMENT_TIMEOUT' "$($released.Json.status), $($released.Json.releaseReason)" ($released.Ok -and $released.Json.releaseReason -eq 'PAYMENT_TIMEOUT')
    Add-Result 'Hoàn kho trong G + nhịp quét + 10 giây sau hạn giữ chỗ' '≤ 50 giây (giá trị mặc định)' ("{0:0} giây" -f $late) ($released.Ok -and $late -le 50)
    Add-Measure ("SC-007: thấy RELEASED {0:0} giây sau hạn giữ chỗ (hỏi mỗi giây)." -f $late)
    $stock = Invoke-Redis @('GET', "fs:stock:$($script:itemId)")
    Add-Result 'Số suất trên Redis về như cũ' "$totalQuantity" $stock ($stock -eq "$totalQuantity")

    Section '6' 'khách 1 mua lại món đó'
    $second = Buy $c1 2
    Check 'Khách 1 mua lại' '201' $second 201
    if ($second.Status -eq 201) {
        $again = Wait-Reservation $c1 ([string]$second.Json.reservationId) 'ORDERED' 10
        Add-Result 'Có đơn mới' 'ORDERED, orderId khác đơn trước' "$($again.Json.status), orderId $($again.Json.orderId)" ($again.Ok -and [long]$again.Json.orderId -ne $orderId)
        # Trả tiền ngay, trước hạn giữ chỗ, để đơn còn sống tới lúc đối soát
        if ($again.Ok -and $again.Json.orderId) {
            $paidId = [long]$again.Json.orderId
            $script:link = $null
            $linked = Wait-Until 15 {
                $script:link = Invoke-Api -Url "$pyGw/payments/orders/$paidId/payment-link" -Account $c1
                $script:link.Status -eq 201
            }
            Add-Result 'Lấy được liên kết thanh toán của đơn mới' '201' "$($script:link.Status) $($script:link.Json.code)" $linked.Ok
            $script:link = $null
            $mock = Invoke-Api -Url "$pyGw/payments/orders/$paidId/mock-result" -Account $c1 -Body ([ordered]@{ outcome = 'SUCCESS' })
            Check 'Trả tiền bằng đường Mock (404 NOT_FOUND = payment-service không chạy PAYMENT_PROVIDER=mock)' '200' $mock 200
            $paid = Wait-Until 15 { (Invoke-Api -Method GET -Url "$osGw/orders/$paidId" -Account $c1).Json.status -eq 'PENDING_CONFIRMATION' }
            Add-Result 'Đơn đã trả tiền, chờ quán xác nhận' 'PENDING_CONFIRMATION' $(if ($paid.Ok) { 'PENDING_CONFIRMATION' } else { 'chưa' }) $paid.Ok
        }
    }

    Section '7' 'đơn COD thường rồi hủy: phần Flash Sale không đổi'
    $snapshot = {
        $rows = Invoke-FlashSaleDb "select coalesce(string_agg(status || ':' || quantity, ',' order by id), '') from flash_sale_reservations where item_id = $($script:itemId)"
        $sold = Invoke-FlashSaleDb "select sold_quantity from flash_sale_items where id = $($script:itemId)"
        "$rows / sold $sold / stock $(Invoke-Redis @('GET', "fs:stock:$($script:itemId)"))"
    }
    $before = & $snapshot
    Check 'Khách 2 thêm món vào giỏ' '200' (Invoke-Api -Url "$osGw/cart/items" -Account $c2 -Body ([ordered]@{ dishId = [long]$dish.id; quantity = 1 })) 200
    $cart = Invoke-Api -Method GET -Url "$osGw/cart" -Account $c2
    $body = New-Delivery
    $body.paymentMethod = 'COD'
    $body.expectedTotal = [long]$cart.Json.total
    $cod = Invoke-Api -Url "$osGw/orders" -Account $c2 -Body $body -Headers @{ 'Idempotency-Key' = [guid]::NewGuid().ToString() }
    Check 'Khách 2 đặt đơn COD' '201' $cod 201
    if ($cod.Status -eq 201) {
        $codId = [long]$cod.Json.id
        Check 'Khách 2 hủy đơn COD' '200' (Invoke-Api -Url "$osGw/orders/$codId/cancel" -Account $c2 -Body ([ordered]@{ reason = 'Smoke 015' })) 200
        $sent = Wait-Until 15 { (Invoke-OrderDb "select count(*) from outbox_events where aggregate_id = '$codId' and event_type = 'OrderCancelled' and status = 'SENT'") -eq '1' }
        Add-Result 'OrderCancelled của đơn COD đã phát' 'SENT' $(if ($sent.Ok) { 'SENT' } else { 'chưa' }) $sent.Ok
        Start-Sleep -Seconds 3
        $after = & $snapshot
        Add-Result 'Lượt giữ và số suất không đổi' $before $after ($before -eq $after)
    }

    Section '8' 'hai topic thông điệp hỏng'
    for ($i = 0; $i -lt $deadLetterTopics.Count; $i++) {
        $now = Get-RecordCount $deadLetterTopics[$i]
        Add-Result "Không có bản ghi mới ở $($deadLetterTopics[$i])" 'tăng 0' "trước $($deadBefore[$i]), sau $now" ($now -ge 0 -and $now -le [math]::Max($deadBefore[$i], 0))
    }

    Section '9' 'phiên kết thúc: đối soát và dọn Redis (SC-008)'
    $s = $script:sessionId
    $lineSql = "select coalesce(string_agg(total_quantity || '|' || redis_remaining || '|' || db_active_count || '|' || difference, ';' order by id), '') from flash_sale_reconciliations where item_id = $($script:itemId)"
    $sessionKeys = @("fs:session:$s", "fs:item:$($script:itemId)", "fs:stock:$($script:itemId)", "fs:buyers:$($script:itemId)")
    $due = $endAt.AddSeconds($holdSeconds + $reconcileBufferSeconds)
    $wait = [int][math]::Max([math]::Ceiling(($due - [DateTime]::UtcNow).TotalSeconds), 0) + $reconcileIntervalSeconds + 30
    Write-Host "  Chờ tối đa $wait giây (giờ kết thúc + thời hạn giữ chỗ + khoảng đệm + một nhịp)..."
    $done = Wait-Until $wait { (Invoke-FlashSaleDb "select reconciled_at is not null from flash_sale_sessions where id = $s") -eq 't' }
    $late = ([DateTime]::UtcNow - $due).TotalSeconds
    Add-Result 'Phiên được đánh dấu đã đối soát' 'có' $(if ($done.Ok) { 'có' } else { 'không' }) $done.Ok
    $line = Invoke-FlashSaleDb $lineSql
    $expected = "$totalQuantity|$($totalQuantity - 2)|2|0"
    Add-Result 'Đúng một dòng đối soát: tổng|còn trên Redis|chưa hoàn kho|lệch' $expected $line ($line -eq $expected)
    $exists = Invoke-Redis (@('EXISTS') + $sessionKeys)
    Add-Result 'Khóa Redis của phiên đã dọn' '0' $exists ($exists -eq '0')
    Add-Measure ("SC-008: đối soát xong {0:0} giây sau mốc giờ kết thúc + thời hạn giữ chỗ + khoảng đệm; dòng {1}." -f $late, $line)
    if ($done.Ok) { $script:reconciledLine = $line }
} catch {
    Add-Result "Bước $($script:block) chạy hết không lỗi ngoài dự kiến" 'không có ngoại lệ' "$($_.Exception.GetType().Name): $($_.Exception.Message) (dòng $($_.InvocationInfo.ScriptLineNumber))" $false
} finally {
    # Chỉ đụng dữ liệu của phiên do chính lần chạy này tạo. Hủy đơn còn sống TRƯỚC, chờ lượt giữ RELEASED, rồi mới xóa:
    # xóa lượt giữ trước thì OrderCancelled tới sau không còn gì để hoàn.
    if ($script:sessionId -gt 0) {
        try {
            Section '10' "dọn phiên $($script:sessionId)"
            $s = $script:sessionId
            $items = "select id from flash_sale_items where session_id = $s"
            $liveSql = "select count(*) from flash_sale_reservations where item_id in ($items) and status in ('RESERVED', 'ORDERED')"
            $clear = Wait-Until 90 {
                $live = Invoke-FlashSaleDb "select coalesce(string_agg(order_id::text, ','), '') from flash_sale_reservations where item_id in ($items) and status = 'ORDERED'"
                foreach ($id in @($live.Split(',') | Where-Object { $_ })) {
                    foreach ($c in $script:customers) {
                        if ((Invoke-Api -Url "$osGw/orders/$id/cancel" -Account $c -Body ([ordered]@{ reason = 'Smoke 015' })).Status -eq 200) { break }
                    }
                }
                (Invoke-FlashSaleDb $liveSql) -eq '0'
            }
            Add-Result 'Không còn lượt giữ RESERVED hay ORDERED' '0' (Invoke-FlashSaleDb $liveSql) $clear.Ok
            if ($script:reconciledLine) {
                # Đơn đã trả tiền vừa bị hủy muộn: hoàn kho vẫn chạy, dòng đối soát và Redis không đổi
                $lineAfter = Invoke-FlashSaleDb "select coalesce(string_agg(total_quantity || '|' || redis_remaining || '|' || db_active_count || '|' || difference, ';' order by id), '') from flash_sale_reconciliations where item_id = $($script:itemId)"
                Add-Result 'Hủy đơn sau đối soát: dòng đối soát không đổi' $script:reconciledLine $lineAfter ($lineAfter -eq $script:reconciledLine)
                $recreated = Invoke-Redis @('EXISTS', "fs:session:$s", "fs:item:$($script:itemId)", "fs:stock:$($script:itemId)", "fs:buyers:$($script:itemId)")
                Add-Result 'Hủy đơn sau đối soát: khóa Redis không bị tạo lại' '0' $recreated ($recreated -eq '0')
            }
            if (-not $KeepData -and $clear.Ok) {
                $clean = "begin; " +
                    "delete from outbox_events where (aggregate_type = 'FlashSaleSession' and aggregate_id = '$s') or (aggregate_type = 'FlashSaleReservation' and aggregate_id in (select id::text from flash_sale_reservations where item_id in ($items))); " +
                    "delete from flash_sale_reconciliations where item_id in ($items); " +
                    "delete from flash_sale_reservations where item_id in ($items); " +
                    "delete from flash_sale_items where session_id = $s; " +
                    "delete from flash_sale_sessions where id = $s; commit;"
                Invoke-FlashSaleDb $clean | Out-Null
                $keys = @("fs:session:$s", "fs:item:$($script:itemId)", "fs:stock:$($script:itemId)", "fs:buyers:$($script:itemId)")
                Invoke-Redis (@('DEL') + $keys) | Out-Null
                $left = Invoke-FlashSaleDb "select count(*) from flash_sale_sessions where id = $s"
                $leftKeys = Invoke-Redis (@('EXISTS') + $keys)
                Add-Result 'Phiên thử và khóa Redis đã xóa' '0 dòng, 0 khóa' "$left dòng, $leftKeys khóa" (($left -eq '0') -and ($leftKeys -eq '0'))
            } elseif (-not $clear.Ok) {
                Write-Host "  GIỮ NGUYÊN dữ liệu của phiên $s vì còn lượt giữ chưa hoàn." -ForegroundColor Yellow
            }
            $logText = (& docker compose logs --no-color --no-log-prefix --since $runStartIso flashsale-service | Out-String)
            $missingWarnings = ([regex]::Matches($logText, 'Không có lượt giữ')).Count
            Add-Result 'Nhật ký flashsale-service không có cảnh báo "Không có lượt giữ"' '0, nhật ký không rỗng' "$missingWarnings" (($missingWarnings -eq 0) -and ($logText.Trim().Length -gt 0))
            $mismatches = ([regex]::Matches($logText, "(Đối soát lệch|Không đối soát được)[^\r\n]*sessionId=$s,")).Count
            Add-Result 'Nhật ký không báo lệch hay không đối soát được cho phiên thử' '0' "$mismatches" ($mismatches -eq 0)
            $logText = $null
        } catch {
            Add-Result 'Bước 10 (dọn) chạy hết' 'không có ngoại lệ' "$($_.Exception.GetType().Name): $($_.Exception.Message)" $false
        }
    }
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
}

# ---------------------------------------------------------------------------------------------------------------
# Bảng kết quả và tổng kết
# ---------------------------------------------------------------------------------------------------------------
$runClock.Stop()
$failed = @($results | Where-Object { -not $_.Ok })
$pass = @($results | Where-Object { $_.Ok }).Count
$fail = $failed.Count

Write-Host ""
Write-Host "================ KẾT QUẢ ================" -ForegroundColor Cyan
if ($fail -gt 0) {
    Write-Host "Bước trượt:" -ForegroundColor Red
    foreach ($x in $failed) { Write-Host ("  [{0}] {1} | mong đợi: {2} | thực tế: {3}" -f $x.Block, $x.Scenario, $x.Expected, $x.Actual) -ForegroundColor Red }
}
Write-Host "Số đo và ghi nhận:" -ForegroundColor Cyan
$measures | ForEach-Object { Write-Host "  $_" }
$summary = "TỔNG KẾT: $($results.Count) bước kiểm, $pass đạt, $fail trượt; $([int]$runClock.Elapsed.TotalSeconds) giây"
Write-Host ""
Write-Host $summary -ForegroundColor $(if ($fail -eq 0) { 'Green' } else { 'Red' })

if ($MarkdownOut) {
    $md = New-Object System.Collections.Generic.List[string]
    $md.Add("**$summary**")
    $md.Add('')
    $md.Add('| Bước | Kiểm | Mong đợi | Thực tế | Kết quả |')
    $md.Add('|------|------|----------|---------|---------|')
    foreach ($x in $results) {
        $cells = @($x.Scenario, $x.Expected, $x.Actual) | ForEach-Object { ([string]$_).Replace('|', '\|').Replace("`r", ' ').Replace("`n", ' ') }
        $verdict = if ($x.Ok) { 'ĐẠT' } else { '**TRƯỢT**' }
        $md.Add(('| {0} | {1} | {2} | {3} | {4} |' -f $x.Block, $cells[0], $cells[1], $cells[2], $verdict))
    }
    $md.Add('')
    $md.Add('Số đo và ghi nhận:')
    $md.Add('')
    foreach ($m in $measures) { $md.Add("- $m") }
    $outPath = $MarkdownOut
    if (-not [System.IO.Path]::IsPathRooted($outPath)) { $outPath = Join-Path $repoRoot $outPath }
    [System.IO.File]::WriteAllLines($outPath, $md, $utf8NoBom)
    Write-Host "Đã ghi Markdown: $outPath"
}

if ($fail -gt 0) { exit 1 }
exit 0
