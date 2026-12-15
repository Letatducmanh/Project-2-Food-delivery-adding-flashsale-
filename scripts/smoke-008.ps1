<#
.SYNOPSIS
  Chạy tự động luồng chính E1–E15 của specs/008-order-service/quickstart.md mục 4 qua Gateway thật (T065).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, discovery-server); api-gateway (cổng 8080),
  identity-service, restaurant-service (có đường nội bộ /internal/order-lookup của 008) và order-service đang chạy và đã
  đăng ký Eureka; dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (chủ quán mau.quan01, mau.quan02). Script KHÔNG tự
  khởi động service, KHÔNG nạp hay xóa dữ liệu.

  Khối kịch bản:
    - Nền: đăng ký và đăng nhập một khách thử mới; đăng nhập chủ quán mẫu 01 và 02; lấy quán và một món còn bán của
      mỗi quán.
    - Giỏ: E1 thêm món, E2 cùng món cùng ghi chú (sau khi bỏ khoảng trắng) gộp dòng, E3 món quán khác → 409.
    - Đặt hàng: E4 tạo đơn COD, E5 gửi lại cùng khóa → 200, E5b cùng khóa nhưng expectedTotal + 1000 → 409
      IDEMPOTENCY_KEY_REUSED (khi có -CheckDb còn kiểm số đơn của khách thử không tăng), E6 giỏ trống, E7 giá sai →
      409 PRICE_CHANGED, E8 VNPAY → 201 PENDING_PAYMENT (011).
    - Quán: E9 quán khác xem đơn → 403, E10 quán 01 đi hết vòng đời, E11 bước sai → 409.
    - Hủy: E12 khách hủy, E13 quán từ chối rồi khách hủy → 409, E14 lọc đơn đã hủy.
    - Nội bộ: E15 /internal/order-lookup qua Gateway → 403 với mọi token và không token; thêm ca chữ hoa của G9
      (/INTERNAL, /Internal) chỉ ghi mã nhận được, không tính đạt hay trượt (T066).
    - Database (chỉ khi có -CheckDb): đọc order_db, mỗi đơn có order_items, mốc lịch sử theo bước, outbox đúng loại
      (theo loại sự kiện, không phụ thuộc trạng thái PENDING hay SENT vì OutboxRelay đánh SENT ngay sau khi Kafka xác nhận).

  E16 (tắt restaurant-service) không nằm trong script: chạy tay theo quickstart.md mục 4.

  - Email khách thử có hậu tố ngẫu nhiên, khớp mẫu smoke*@example.com nên scripts/clean-test-data.ps1 dọn được tài
    khoản. Mật khẩu sinh ngẫu nhiên, không in ra.
  - Mọi thay đổi dữ liệu đi qua API. Đơn của khách thử được GIỮ LẠI; cuối script in lệnh SQL để xóa riêng các đơn đó
    (không tự chạy, không đụng dữ liệu mẫu).
  - Thoát với mã 0 nếu mọi kịch bản đạt, 1 nếu có kịch bản không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER SeedPassword
  Mật khẩu của chủ quán mẫu (như scripts/seed-sample-data.ps1). Mặc định biến môi trường SEED_PASSWORD. Không in ra.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả dạng Markdown vào tệp này.

.PARAMETER CheckDb
  Mặc định TẮT. Bật thì đọc order_db (docker compose exec postgres psql, CHỈ ĐỌC) để đối chiếu order_items, lịch sử
  và outbox của các đơn vừa tạo.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$SeedPassword = $env:SEED_PASSWORD,
    [string]$MarkdownOut = '',
    [switch]$CheckDb
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
$runClock = [System.Diagnostics.Stopwatch]::StartNew()
$fmt = [System.Globalization.CultureInfo]::InvariantCulture

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$osGw = "$Gateway/api/order-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-008-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:block = 'Nền'
$script:orderIds = New-Object System.Collections.Generic.List[long]
$customer = $null

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu smoke-007.ps1)
# ---------------------------------------------------------------------------------------------------------------

# Thời điểm ISO của API. PowerShell 7 tự đổi chuỗi ngày sang DateTime khi ConvertFrom-Json; 5.1 giữ chuỗi.
function To-Instant($Value) {
    if ($Value -is [DateTime]) { return [DateTimeOffset]$Value.ToUniversalTime() }
    return [DateTimeOffset]::Parse([string]$Value, $fmt)
}

function New-Password { return ('Sm' + [guid]::NewGuid().ToString('N').Substring(0, 14) + '8') }
function New-Key { return [guid]::NewGuid().ToString() }

function Write-TextFile([string]$Text, [string]$Ext = 'txt') {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $Ext)
    [System.IO.File]::WriteAllText($path, $Text, $utf8NoBom)
    return $path
}

# Gọi API bằng curl.exe, trả @{ Status; Text; Json; Headers; Error }. Thân là đối tượng (đổi sang JSON) hoặc chuỗi JSON.
function Invoke-Api {
    param([string]$Method = 'POST', [string]$Url, $Body = $null, $Account = $null, [hashtable]$Headers = @{})
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $hdrFile = Join-Path $tmpDir "$id.hdr"
    $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-D', $hdrFile, '-w', '%{http_code}|%{time_total}')
    if ($null -ne $Body) {
        $json = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Compress -Depth 6 }
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + (Write-TextFile $json 'json')))
    }
    if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
    foreach ($k in $Headers.Keys) { $curlArgs += @('-H', ('@' + (Write-TextFile ("{0}: {1}" -f $k, $Headers[$k])))) }
    $meta = (& curl.exe @curlArgs)
    if ($LASTEXITCODE -ne 0) {
        return @{ Status = 0; Text = ''; Json = $null; Headers = @{}; Error = "curl.exe thoát mã $LASTEXITCODE khi gọi $Method $Url" }
    }
    $parts = ([string]$meta).Split('|')
    $text = ''
    if (Test-Path -LiteralPath $outFile) { $text = [System.IO.File]::ReadAllText($outFile, [System.Text.Encoding]::UTF8) }
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    $hdrs = @{}
    if (Test-Path -LiteralPath $hdrFile) {
        foreach ($line in [System.IO.File]::ReadAllLines($hdrFile)) {
            $i = $line.IndexOf(':')
            if ($i -gt 0) { $hdrs[$line.Substring(0, $i).Trim().ToLowerInvariant()] = $line.Substring($i + 1).Trim() }
        }
    }
    Start-Sleep -Milliseconds 100
    return @{ Status = [int]$parts[0]; Seconds = [double]::Parse($parts[1], $fmt); Text = $text; Json = $parsed; Headers = $hdrs; Error = $null }
}

function Add-Result([string]$Scenario, [string]$Expected, [string]$Actual, [bool]$Ok) {
    $results.Add([pscustomobject]@{ Block = $script:block; Scenario = $Scenario; Expected = $Expected; Actual = $Actual; Ok = $Ok }) | Out-Null
    $mark = if ($Ok) { 'ĐẠT' } else { 'TRƯỢT' }
    $color = if ($Ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  (mong đợi {2}, thực tế {3})" -f $mark, $Scenario, $Expected, $Actual) -ForegroundColor $color
}

# Kiểm mã HTTP và (tùy chọn) điều kiện thêm. Khối điều kiện KHÔNG dùng biến trùng tên với tham số của Check.
function Check([string]$Scenario, [string]$Expected, $Response, [int]$ExpectedStatus, [scriptblock]$Extra = $null, [string]$ExtraDesc = '') {
    $passed = ($Response.Status -eq $ExpectedStatus)
    $actual = "$($Response.Status)"
    $shown = "$($Response.Text)"
    if ($shown.Length -gt 400) { $shown = $shown.Substring(0, 400) + '…' }
    if ($passed -and $null -ne $Extra) {
        $more = $false
        try { $more = [bool](& $Extra $Response) } catch { $more = $false }
        if (-not $more) { $passed = $false; $actual = "$($Response.Status), sai: $ExtraDesc; thân: $shown" }
    } elseif (-not $passed) {
        $actual = "$($Response.Status); thân: $shown"
    }
    if (-not $passed -and $Response.Error) { $actual = "$($Response.Status); $($Response.Error)" }
    Add-Result $Scenario $Expected $actual $passed
}

# Kiểm mã HTTP và code lỗi của phong bì lỗi chung.
function Check-Error([string]$Scenario, $Response, [int]$Status, [string]$Code, [scriptblock]$Extra = $null, [string]$ExtraDesc = '') {
    $want = "$Status $Code"
    if ($ExtraDesc) { $want += ", $ExtraDesc" }
    $got = "$($Response.Status) $($Response.Json.code)"
    $passed = ($Response.Status -eq $Status) -and ($Response.Json.code -eq $Code)
    if ($passed -and $null -ne $Extra) {
        $more = $false
        try { $more = [bool](& $Extra $Response) } catch { $more = $false }
        if (-not $more) { $passed = $false; $got += ", sai: $ExtraDesc" }
    }
    if (-not $passed) { $got += "; thân: $($Response.Text) $($Response.Error)" }
    Add-Result $Scenario $want $got $passed
}

function Section([string]$Block, [string]$Title) {
    $script:block = $Block
    Write-Host ""; Write-Host "== $Block – $Title" -ForegroundColor Cyan
}

function Add-Crash([string]$What, $ErrorRecord) {
    Add-Result "$What chạy hết không lỗi ngoài dự kiến" 'không có ngoại lệ' "$($ErrorRecord.Exception.GetType().Name): $($ErrorRecord.Exception.Message) (dòng $($ErrorRecord.InvocationInfo.ScriptLineNumber))" $false
}

# SQL chỉ dùng dấu nháy đơn và chữ ASCII. CHỈ ĐỌC.
function Invoke-OrderDb([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U order_svc -d order_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi (order_db): $Sql" }
    return (($out | Out-String).Trim())
}

function Login([string]$Email, [string]$Pass) {
    return Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = $Email; password = $Pass })
}

# Một món còn bán của quán (thực đơn công khai).
function Get-SellableDish([long]$RestaurantId) {
    $menu = Invoke-Api -Method GET -Url "$rsGw/restaurants/$RestaurantId/menu"
    if ($menu.Status -ne 200) { return $null }
    foreach ($group in @($menu.Json.categories)) {
        foreach ($dish in @($group.dishes)) { if ($dish.available) { return $dish } }
    }
    return $null
}

function Get-Cart { return Invoke-Api -Method GET -Url "$osGw/cart" -Account $customer }

function Add-ToCart([long]$DishId, [int]$Quantity, $Note = $null, [bool]$Replace = $false) {
    $body = [ordered]@{ dishId = $DishId; quantity = $Quantity }
    if ($null -ne $Note) { $body.note = $Note }
    if ($Replace) { $body.replaceCart = $true }
    return Invoke-Api -Url "$osGw/cart/items" -Body $body -Account $customer
}

function New-OrderBody([long]$ExpectedTotal, [string]$Method = 'COD') {
    return [ordered]@{ paymentMethod = $Method; expectedTotal = $ExpectedTotal; recipientName = "Khách Smoke8 $sfx"
        recipientPhone = '090 123 4567'; deliveryStreet = '12 Lý Thường Kiệt'; deliveryWard = 'Phường Hàng Bài'
        deliveryProvince = 'Hà Nội'; deliveryNote = 'Smoke 008' }
}

function Place-Order($Body, [string]$Key) {
    return Invoke-Api -Url "$osGw/orders" -Body $Body -Account $customer -Headers @{ 'Idempotency-Key' = $Key }
}

# Thêm món rồi đặt một đơn COD mới đúng giá; trả phản hồi đặt hàng.
function New-PendingOrder {
    Add-ToCart $dish1.id 1 | Out-Null
    $cart = Get-Cart
    $r = Place-Order (New-OrderBody ([long]$cart.Json.total)) (New-Key)
    if ($r.Status -eq 201) { $script:orderIds.Add([long]$r.Json.id) }
    return $r
}

function Merchant-Act($Account, [long]$OrderId, [string]$Action, $Body = $null) {
    return Invoke-Api -Url "$osGw/merchant/orders/$OrderId/$Action" -Body $Body -Account $Account
}

# ---------------------------------------------------------------------------------------------------------------
# Kịch bản
# ---------------------------------------------------------------------------------------------------------------
try {
    Section 'Nền' 'điều kiện, tài khoản, quán và món'
    if ([string]::IsNullOrEmpty($SeedPassword)) {
        Write-Host 'Thiếu mật khẩu chủ quán mẫu: đặt SEED_PASSWORD hoặc -SeedPassword.' -ForegroundColor Red
        exit 2
    }
    $health = Invoke-Api -Method GET -Url "$rsGw/restaurants?size=1"
    if ($health.Status -ne 200) {
        Write-Host "Gateway $Gateway hoặc restaurant-service không trả lời danh sách quán công khai (mã $($health.Status)). Dừng." -ForegroundColor Red
        exit 2
    }

    $email = "smoke8$sfx@example.com"
    $secret = New-Password
    $reg = Invoke-Api -Url "$idGw/auth/register/customer" -Body ([ordered]@{ fullName = "Smoke8 Khach $sfx"; email = $email; phone = ('09{0}88' -f $sfx); password = $secret })
    Check 'Đăng ký khách thử' '201, roles=[CUSTOMER]' $reg 201 { param($x) ($x.Json.roles.Count -eq 1) -and ($x.Json.roles[0] -eq 'CUSTOMER') } 'roles=[CUSTOMER]'
    $login = Login $email $secret
    Check 'Đăng nhập khách thử' '200, có accessToken' $login 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    $customer = @{ Email = $email; Id = $reg.Json.id; Token = [string]$login.Json.accessToken }

    $owner1 = @{ Email = 'mau.quan01@example.com' }
    $owner2 = @{ Email = 'mau.quan02@example.com' }
    foreach ($acc in @($owner1, $owner2)) {
        $l = Login $acc.Email $SeedPassword
        Check "Đăng nhập $($acc.Email)" '200, có accessToken' $l 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
        $acc.Token = [string]$l.Json.accessToken
        $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $acc
        Check "Quán của $($acc.Email)" '200, có id' $me 200 { param($x) [bool]$x.Json.id } 'có id'
        $acc.RestaurantId = [long]$me.Json.id
    }
    $dish1 = Get-SellableDish $owner1.RestaurantId
    $dish2 = Get-SellableDish $owner2.RestaurantId
    Add-Result 'Món còn bán của quán 01 và 02' 'có cả hai' ("quán 01: {0}; quán 02: {1}" -f $(if ($dish1) { "món $($dish1.id) giá $($dish1.price)" } else { 'không có' }), $(if ($dish2) { "món $($dish2.id)" } else { 'không có' })) ($null -ne $dish1 -and $null -ne $dish2)
    if ($null -eq $dish1 -or $null -eq $dish2 -or -not $customer.Token -or -not $owner1.Token -or -not $owner2.Token) {
        Write-Host 'Điều kiện tiên quyết không đủ (tài khoản, quán hoặc món). Dừng.' -ForegroundColor Red
        exit 2
    }

    Section 'Giỏ' 'E1–E3'
    $e1 = Add-ToCart $dish1.id 2 'ít hành'
    $fee = [long]$e1.Json.shippingFee
    Check 'E1 thêm món 2 phần, ghi chú "ít hành"' '200, một dòng, total = 2 × giá + phí giao' $e1 200 { param($x) (@($x.Json.items).Count -eq 1) -and ([long]$x.Json.total -eq 2 * [long]$dish1.price + [long]$x.Json.shippingFee) } 'một dòng và total đúng'
    $e2 = Add-ToCart $dish1.id 1 ' ít hành '
    Check 'E2 cùng món, ghi chú " ít hành " thêm 1' '200, vẫn một dòng, quantity 3' $e2 200 { param($x) (@($x.Json.items).Count -eq 1) -and ([int]$x.Json.items[0].quantity -eq 3) } 'một dòng, quantity 3'
    $e3 = Add-ToCart $dish2.id 1
    Check-Error 'E3 thêm món quán 02, không replaceCart' $e3 409 'CART_RESTAURANT_CONFLICT' { param($x) [long]$x.Json.details.currentRestaurant.id -eq $owner1.RestaurantId } 'details.currentRestaurant là quán 01'

    Section 'Đặt hàng' 'E4–E8 (kèm E5b)'
    $cart = Get-Cart
    $total = [long]$cart.Json.total
    $key = New-Key
    $e4 = Place-Order (New-OrderBody $total) $key
    $vnToday = [System.TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([DateTime]::UtcNow, 'SE Asia Standard Time').ToString('yyMMdd')
    Check 'E4 đặt hàng COD với Idempotency-Key' "201, PENDING_CONFIRMATION, mã DH$vnToday####, hạn = tạo + 7 phút, có Location" $e4 201 {
        param($x)
        $created = To-Instant $x.Json.createdAt
        $deadline = To-Instant $x.Json.confirmDeadline
        ($x.Json.status -eq 'PENDING_CONFIRMATION') -and ([string]$x.Json.orderCode -match "^DH$vnToday\d{4}$") -and
        ([int]($deadline - $created).TotalSeconds -eq 420) -and ([long]$x.Json.totalAmount -eq $total) -and
        ($x.Json.paymentStatus -eq 'UNPAID') -and ([string]$x.Headers['location'] -eq "/api/order-service/orders/$($x.Json.id)")
    } 'trạng thái, mã đơn, hạn, tổng, Location'
    $orderA = [long]$e4.Json.id
    if ($e4.Status -eq 201) { $script:orderIds.Add($orderA) }
    $measures.Add(("E4: đơn {0} mã {1}, tổng {2} đồng (phí giao {3}), {4:0.000} s" -f $orderA, $e4.Json.orderCode, $total, $fee, $e4.Seconds))
    $e5 = Place-Order (New-OrderBody $total) $key
    Check 'E5 gửi lại E4 cùng khóa' "200, cùng id $orderA" $e5 200 { param($x) [long]$x.Json.id -eq $orderA } 'cùng id'
    # E5b: cùng khóa của E4 nhưng chỉ đổi expectedTotal (các trường khác giữ nguyên để không dính kiểm hợp lệ khác)
    $ordersBeforeE5b = $null
    if ($CheckDb) {
        try { $ordersBeforeE5b = [int](Invoke-OrderDb "select count(*) from orders where customer_id = $($customer.Id)") } catch { Add-Crash 'E5b đọc số đơn trước' $_ }
    }
    $e5b = Place-Order (New-OrderBody ($total + 1000)) $key
    Check-Error 'E5b gửi lại khóa E4 với expectedTotal + 1000' $e5b 409 'IDEMPOTENCY_KEY_REUSED'
    if ($CheckDb -and $null -ne $ordersBeforeE5b) {
        try {
            $ordersAfterE5b = [int](Invoke-OrderDb "select count(*) from orders where customer_id = $($customer.Id)")
            Add-Result 'E5b không tạo đơn mới (order_db)' "$ordersBeforeE5b đơn" "$ordersAfterE5b đơn" ($ordersAfterE5b -eq $ordersBeforeE5b)
        } catch { Add-Crash 'E5b đọc số đơn sau' $_ }
    }
    $e6 = Get-Cart
    Check 'E6 giỏ sau khi đặt' '200, giỏ trống' $e6 200 { param($x) @($x.Json.items).Count -eq 0 } 'không còn dòng'

    Add-ToCart $dish1.id 1 | Out-Null
    $cart = Get-Cart
    $right = [long]$cart.Json.total
    $e7 = Place-Order (New-OrderBody ($right - 1)) (New-Key)
    Check-Error 'E7 đặt với expectedTotal sai 1 đồng' $e7 409 'PRICE_CHANGED' { param($x) [long]$x.Json.details.cart.total -eq $right } "details.cart.total = $right"
    $e8 = Place-Order (New-OrderBody $right 'VNPAY') (New-Key)
    Check 'E8 đặt hàng paymentMethod VNPAY (011)' '201, PENDING_PAYMENT, VNPAY, UNPAID' $e8 201 { param($x) ($x.Json.status -eq 'PENDING_PAYMENT') -and ($x.Json.paymentMethod -eq 'VNPAY') -and ($x.Json.paymentStatus -eq 'UNPAID') } 'PENDING_PAYMENT, VNPAY, UNPAID'
    if ($e8.Status -eq 201) { $script:orderIds.Add([long]$e8.Json.id) }
    $afterE8 = Get-Cart
    Add-Result 'E7 không tạo đơn; E8 tạo đơn VNPAY và xóa giỏ' '0 dòng' "$(@($afterE8.Json.items).Count) dòng" (@($afterE8.Json.items).Count -eq 0)

    Section 'Quán' 'E9–E11'
    $e9 = Invoke-Api -Method GET -Url "$osGw/merchant/orders/$orderA" -Account $owner2
    Check-Error 'E9 chủ quán 02 xem đơn của quán 01' $e9 403 'FORBIDDEN'
    $pending = Invoke-Api -Method GET -Url "$osGw/merchant/orders/pending?size=100" -Account $owner1
    Check 'E10 quán 01 thấy đơn trong pending' "200, có đơn $orderA, confirmRemainingSeconds ≥ 0" $pending 200 {
        param($x)
        $row = @($x.Json.content | Where-Object { [long]$_.id -eq $orderA })
        ($row.Count -eq 1) -and ([long]$row[0].confirmRemainingSeconds -ge 0)
    } 'có đơn và thời gian còn lại'
    $steps = @(@('confirm', 'CONFIRMED'), @('start-preparing', 'PREPARING'), @('start-delivering', 'DELIVERING'), @('complete', 'COMPLETED'))
    foreach ($step in $steps) {
        $r = Merchant-Act $owner1 $orderA $step[0]
        Check "E10 $($step[0])" "200, $($step[1])" $r 200 { param($x) $x.Json.status -eq $step[1] } "status $($step[1])"
    }
    $final = Invoke-Api -Method GET -Url "$osGw/orders/$orderA" -Account $customer
    Check 'E10 khách xem đơn sau khi giao' '200, COMPLETED, PAID, 5 mốc thời gian' $final 200 { param($x) ($x.Json.status -eq 'COMPLETED') -and ($x.Json.paymentStatus -eq 'PAID') -and (@($x.Json.timeline).Count -eq 5) } 'COMPLETED, PAID, 5 mốc'
    $e11 = Merchant-Act $owner1 $orderA 'confirm'
    Check-Error 'E11 confirm lại đơn đã COMPLETED' $e11 409 'INVALID_STATUS_TRANSITION' { param($x) $x.Json.details.currentStatus -eq 'COMPLETED' } 'details.currentStatus = COMPLETED'

    Section 'Hủy' 'E12–E14'
    $b = New-PendingOrder
    $orderB = [long]$b.Json.id
    $e12 = Invoke-Api -Url "$osGw/orders/$orderB/cancel" -Body ([ordered]@{ reason = 'Đặt nhầm món' }) -Account $customer
    Check 'E12 khách hủy đơn chờ xác nhận' '200 CANCELLED, CUSTOMER_CANCELLED' $e12 200 { param($x) ($x.Json.status -eq 'CANCELLED') -and ($x.Json.cancelReason -eq 'CUSTOMER_CANCELLED') -and ($x.Json.cancelNote -eq 'Đặt nhầm món') } 'CANCELLED, CUSTOMER_CANCELLED, cancelNote'
    $c = New-PendingOrder
    $orderC = [long]$c.Json.id
    $e13 = Merchant-Act $owner1 $orderC 'reject' ([ordered]@{ reason = 'Hết nguyên liệu' })
    Check 'E13 quán từ chối' '200 CANCELLED, RESTAURANT_REJECTED' $e13 200 { param($x) ($x.Json.status -eq 'CANCELLED') -and ($x.Json.cancelReason -eq 'RESTAURANT_REJECTED') } 'CANCELLED, RESTAURANT_REJECTED'
    $e13b = Invoke-Api -Url "$osGw/orders/$orderC/cancel" -Account $customer
    Check-Error 'E13 khách hủy đơn đã bị từ chối' $e13b 409 'INVALID_STATUS_TRANSITION' { param($x) $x.Json.message -eq 'Đơn đã bị hủy' } 'message "Đơn đã bị hủy"'
    $e14 = Invoke-Api -Method GET -Url "$osGw/orders?status=CANCELLED" -Account $customer
    Check 'E14 lọc đơn CANCELLED của khách' "200, đúng hai đơn $orderB, $orderC" $e14 200 {
        param($x)
        $ids = @($x.Json.content | ForEach-Object { [long]$_.id } | Sort-Object)
        ($ids.Count -eq 2) -and ($ids -contains $orderB) -and ($ids -contains $orderC)
    } 'đúng hai đơn đã hủy'

    Section 'Nội bộ' 'E15 và G9 chữ hoa'
    $lookup = "$rsGw/internal/order-lookup?dishIds=$($dish1.id)"
    foreach ($who in @(@('không token', $null), @('token khách', $customer), @('token chủ quán', $owner1))) {
        $r = Invoke-Api -Method GET -Url $lookup -Account $who[1]
        Check "E15 /internal/order-lookup với $($who[0])" '403' $r 403
    }
    foreach ($variant in @('INTERNAL', 'Internal')) {
        $r = Invoke-Api -Method GET -Url "$rsGw/$variant/order-lookup?dishIds=$($dish1.id)" -Account $customer
        $measures.Add(("G9 chữ hoa /api/restaurant-service/{0}/order-lookup: mã {1} (không tính đạt hay trượt; 404 là Gateway cho qua và restaurant-service không có đường này)" -f $variant, $r.Status))
        Write-Host ("  [ghi nhận] G9 /{0}/order-lookup → {1}" -f $variant, $r.Status) -ForegroundColor Yellow
    }

    if ($CheckDb) {
        Section 'Database' 'order_db (chỉ đọc)'
        try {
            $ids = $script:orderIds -join ','
            $items = Invoke-OrderDb "select count(distinct order_id) from order_items where order_id in ($ids)"
            Add-Result 'Mỗi đơn có order_items' "$($script:orderIds.Count)" $items ([int]$items -eq $script:orderIds.Count)
            $hist = Invoke-OrderDb "select count(*) from order_status_history where order_id = $orderA"
            Add-Result "Đơn $orderA có 5 mốc lịch sử" '5' $hist ([int]$hist -eq 5)
            $events = Invoke-OrderDb "select string_agg(event_type, ',' order by event_type) from outbox_events where aggregate_id = '$orderA'"
            Add-Result "Outbox của đơn $orderA (không có dòng cho start-preparing)" 'OrderCompleted,OrderConfirmed,OrderCreated,OrderDelivering' $events ($events -eq 'OrderCompleted,OrderConfirmed,OrderCreated,OrderDelivering')
        } catch { Add-Crash 'Khối database' $_ }
    }
} catch {
    Add-Crash "Khối $($script:block)" $_
} finally {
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
    Write-Host "Kịch bản trượt:" -ForegroundColor Red
    foreach ($x in $failed) { Write-Host ("  [{0}] {1} | mong đợi: {2} | thực tế: {3}" -f $x.Block, $x.Scenario, $x.Expected, $x.Actual) -ForegroundColor Red }
}
Write-Host "Số đo và ghi nhận:" -ForegroundColor Cyan
$measures | ForEach-Object { Write-Host "  $_" }
$ids = $script:orderIds -join ', '
Write-Host "Dữ liệu thử giữ lại: khách $($customer.Email) (id $($customer.Id)); đơn $ids" -ForegroundColor Cyan
if ($script:orderIds.Count -gt 0) {
    $idList = $script:orderIds -join ','
    Write-Host 'Lệnh xóa riêng đơn của khách thử (KHÔNG tự chạy; order_items và order_status_history xóa theo ON DELETE CASCADE):' -ForegroundColor Cyan
    Write-Host ("  docker compose exec -T postgres psql -U order_svc -d order_db -c `"DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ({0}); DELETE FROM orders WHERE customer_id = {1} AND id IN ({2});`"" -f (($script:orderIds | ForEach-Object { "'$_'" }) -join ','), $customer.Id, $idList)
    Write-Host '  Tài khoản khách thử: dọn bằng scripts/clean-test-data.ps1 (mẫu smoke*@example.com).'
}
$summary = "TỔNG KẾT: $($results.Count) kịch bản, $pass đạt, $fail trượt; $([int]$runClock.Elapsed.TotalSeconds) giây"
Write-Host ""
Write-Host $summary -ForegroundColor $(if ($fail -eq 0) { 'Green' } else { 'Red' })

if ($MarkdownOut) {
    $md = New-Object System.Collections.Generic.List[string]
    $md.Add("**$summary**")
    $md.Add('')
    $md.Add('| Khối | Kịch bản | Mong đợi | Thực tế | Kết quả |')
    $md.Add('|------|----------|----------|---------|---------|')
    foreach ($x in $results) {
        $cells = @($x.Scenario, $x.Expected, $x.Actual) | ForEach-Object { ([string]$_).Replace('|', '\|').Replace("`r", ' ').Replace("`n", ' ') }
        $verdict = if ($x.Ok) { 'ĐẠT' } else { '**TRƯỢT**' }
        $md.Add(('| {0} | {1} | {2} | {3} | {4} |' -f $x.Block, $cells[0], $cells[1], $cells[2], $verdict))
    }
    $md.Add('')
    $md.Add('Số đo và ghi nhận:')
    $md.Add('')
    foreach ($m in $measures) { $md.Add("- $m") }
    $md.Add('')
    $md.Add("Dữ liệu thử giữ lại: khách $($customer.Email) (id $($customer.Id)); đơn $ids.")
    $outPath = $MarkdownOut
    if (-not [System.IO.Path]::IsPathRooted($outPath)) { $outPath = Join-Path $repoRoot $outPath }
    [System.IO.File]::WriteAllLines($outPath, $md, $utf8NoBom)
    Write-Host "Đã ghi Markdown: $outPath"
}

if ($fail -gt 0) { exit 1 }
exit 0
