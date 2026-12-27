<#
.SYNOPSIS
  Tạo hai phiên Flash Sale mẫu để xem và chụp ảnh giao diện mua Flash Sale (tính năng 016).

.DESCRIPTION
  Điều kiện: Docker Compose đang chạy với hồ sơ gateway (Gateway, identity, restaurant, flashsale; thêm order, payment khi
  dùng -SoldOut); dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp; Admin có sẵn admin@giaodoan.local. Script KHÔNG tự
  khởi động service.

  Các bước:
    - Đăng nhập Admin và bốn chủ quán mẫu; tìm bảy món theo tên trong thực đơn công khai. Thiếu món thì in tên, thoát mã 1.
    - Hủy qua API Admin các phiên SCHEDULED có đúng tên "Flash Sale đợt 1" hoặc "Flash Sale đợt 2" của lần chạy trước.
      Không đụng phiên tên khác. Khung giờ chồng phiên khác (409 SESSION_OVERLAP) thì in phiên đó và thoát mã 1.
    - "Flash Sale đợt 1" mở sau -StartInMinutes phút, dài -DurationMinutes phút, bốn món. "Flash Sale đợt 2" mở 60 phút sau
      khi đợt 1 kết thúc, dài 60 phút, ba món. Chủ quán đăng ký, Admin duyệt.
    - Chờ tới khi GET /sessions công khai thấy đợt 1 ACTIVE đủ bốn món, in giờ kết thúc theo giờ Việt Nam.
    - -SoldOut: đăng ký một khách tạm mới cho mỗi lần chạy (smoke16<số ngẫu nhiên>@example.com, mật khẩu ngẫu nhiên chỉ nằm
      trong bộ nhớ, sau lần chạy không đăng nhập lại được). Khách này mua suất bánh mì duy nhất, trả tiền bằng đường Mock,
      rồi quán xác nhận đơn. Tài khoản và đơn ở lại trong hệ thống.
      Phải đi hết tới bước quán xác nhận, nếu không suất tự hoàn sau vài phút. Cần PAYMENT_PROVIDER=mock.

  Lỗi giữa chừng khi hai phiên vừa tạo còn SCHEDULED thì script tự hủy chúng, để không có phiên mở ra mà thiếu món.
  Chỉ gọi API qua Gateway, không INSERT. Mật khẩu và token chỉ nằm trong bộ nhớ: không in, không ghi ra tệp, không nằm trên
  dòng lệnh. Liên kết thanh toán và thông tin người nhận cũng không in.

  Thoát với mã 0 nếu xong, 1 nếu có bước không đạt hoặc thiếu món, 2 nếu điều kiện tiên quyết không đúng (chưa làm gì).

.PARAMETER StartInMinutes
  Số phút từ lúc tạo tới khi đợt 1 mở. Mặc định 2.

.PARAMETER DurationMinutes
  Độ dài đợt 1 (phút). Mặc định 60.

.PARAMETER SoldOut
  Làm cho món "Bánh mì thịt nướng" hết suất.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts/seed-flash-sale.ps1 -SoldOut
  Đặt trước hai biến môi trường SEED_PASSWORD (chủ quán mẫu) và SMOKE_ADMIN_PASSWORD (Admin).
#>
[CmdletBinding()]
param(
    [ValidateRange(1, 1440)][int]$StartInMinutes = 2,
    [ValidateRange(1, 1440)][int]$DurationMinutes = 60,
    [switch]$SoldOut,
    [string]$Gateway = 'http://localhost:8080'
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

if ([string]::IsNullOrEmpty($env:SEED_PASSWORD) -or [string]::IsNullOrEmpty($env:SMOKE_ADMIN_PASSWORD)) {
    Write-Host 'Thiếu mật khẩu: đặt biến môi trường SEED_PASSWORD (chủ quán mẫu) và SMOKE_ADMIN_PASSWORD (Admin). Chưa làm gì.' -ForegroundColor Red
    exit 2
}

Add-Type -AssemblyName System.Net.Http
$http = New-Object System.Net.Http.HttpClient
$http.Timeout = [TimeSpan]::FromSeconds(20)
$fmt = [System.Globalization.CultureInfo]::InvariantCulture

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$fsGw = "$Gateway/api/flashsale-service"
$osGw = "$Gateway/api/order-service"
$pyGw = "$Gateway/api/payment-service"

$Name1 = 'Flash Sale đợt 1'
$Name2 = 'Flash Sale đợt 2'
$SoldOutDish = 'Bánh mì thịt nướng'
$SecondStartAfterMinutes = 60
$SecondDurationMinutes = 60

$plan = @(
    @{ Session = 1; Owner = 'mau.quan01'; Dish = 'Cơm niêu cá kho tộ'; Price = 45000; Total = 87; Max = 2 }
    @{ Session = 1; Owner = 'mau.quan02'; Dish = 'Phở bò tái nạm'; Price = 39000; Total = 42; Max = 2 }
    @{ Session = 1; Owner = 'mau.quan05'; Dish = 'Trà sữa trân châu đường đen'; Price = 29000; Total = 5; Max = 2 }
    @{ Session = 1; Owner = 'mau.quan03'; Dish = $SoldOutDish; Price = 15000; Total = 1; Max = 1 }
    @{ Session = 2; Owner = 'mau.quan01'; Dish = 'Cơm niêu gà nướng sả'; Price = 50000; Total = 50; Max = 2 }
    @{ Session = 2; Owner = 'mau.quan02'; Dish = 'Phở gà ta'; Price = 36000; Total = 50; Max = 2 }
    @{ Session = 2; Owner = 'mau.quan05'; Dish = 'Trà đào cam sả'; Price = 31000; Total = 50; Max = 2 }
)

$script:admin = $null
$script:created = New-Object System.Collections.Generic.List[object]   # phiên do lần chạy này tạo

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung
# ---------------------------------------------------------------------------------------------------------------

# Gọi API, trả @{ Status; Json }. Mọi thứ (thân, token, phản hồi) chỉ nằm trong bộ nhớ. Status = 0 khi không kết nối được.
function Invoke-Api([string]$Method, [string]$Url, $Body = $null, [string]$Token = '') {
    $request = New-Object System.Net.Http.HttpRequestMessage((New-Object System.Net.Http.HttpMethod($Method)), $Url)
    if ($Token) { $request.Headers.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue('Bearer', $Token) }
    if ($null -ne $Body) {
        $json = $Body | ConvertTo-Json -Compress -Depth 6
        $request.Content = New-Object System.Net.Http.StringContent($json, [System.Text.Encoding]::UTF8, 'application/json')
    }
    try {
        $response = $http.SendAsync($request).GetAwaiter().GetResult()
        $text = [System.Text.Encoding]::UTF8.GetString($response.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult())
    } catch {
        return @{ Status = 0; Json = $null }
    } finally {
        Start-Sleep -Milliseconds 150   # Gateway giới hạn khoảng 10 yêu cầu/giây
    }
    $parsed = $null
    if ($text.Trim().StartsWith('{') -or $text.Trim().StartsWith('[')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = [int]$response.StatusCode; Json = $parsed }
}

# Mã HTTP và mã lỗi; không bao giờ in thân phản hồi.
function Describe($Response) {
    if ($Response.Status -eq 0) { return 'không kết nối được' }
    $code = if ($Response.Json -and $Response.Json.code) { " $($Response.Json.code)" } else { '' }
    return "mã $($Response.Status)$code"
}

function Write-Ok([string]$Text) { Write-Host "  [ĐẠT] $Text" -ForegroundColor Green }

function ConvertTo-VnTime($Value) {
    # ConvertFrom-Json của PowerShell 7 đổi chuỗi ISO thành DateTime, của 5.1 thì giữ chuỗi
    $utc = if ($Value -is [DateTime]) { $Value.ToUniversalTime() } else { [DateTimeOffset]::Parse([string]$Value, $fmt).UtcDateTime }
    return $utc.AddHours(7).ToString('HH:mm dd/MM/yyyy', $fmt)
}

function ConvertTo-Iso([DateTime]$Utc) { return $Utc.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", $fmt) }

# Hủy các phiên do lần chạy này tạo mà còn SCHEDULED (dùng khi lỗi giữa chừng).
function Undo-CreatedSessions {
    foreach ($s in $script:created) {
        $r = Invoke-Api 'POST' "$fsGw/admin/sessions/$($s.Id)/cancel" ([ordered]@{ reason = 'Tạo phiên mẫu bị lỗi'; version = $s.Version }) $script:admin
        if ($r.Status -eq 200) { Write-Host "  Đã hủy phiên vừa tạo: $($s.Name) (id $($s.Id))." -ForegroundColor Yellow }
        else { Write-Host "  KHÔNG hủy được phiên vừa tạo: $($s.Name) (id $($s.Id)), $(Describe $r). Kiểm tra bằng tay." -ForegroundColor Red }
    }
}

function Stop-Run([int]$Code, [string]$Message) {
    Write-Host $Message -ForegroundColor Red
    if ($script:created.Count -gt 0) { Undo-CreatedSessions }
    exit $Code
}

# Chờ tối đa $Seconds giây tới khi $Probe trả $true.
function Wait-Until([int]$Seconds, [scriptblock]$Probe) {
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    while ($true) {
        if (& $Probe) { return $true }
        if ($clock.Elapsed.TotalSeconds -ge $Seconds) { return $false }
        Start-Sleep -Seconds 1
    }
}

function Get-Token([string]$Email, [string]$Password) {
    $r = Invoke-Api 'POST' "$idGw/auth/login" ([ordered]@{ email = $Email; password = $Password })
    if ($r.Status -ne 200 -or -not $r.Json.accessToken) { Stop-Run 2 "Không đăng nhập được $Email ($(Describe $r)). Chưa tạo gì." }
    return [string]$r.Json.accessToken
}

function New-Session([string]$Name, [DateTime]$StartAt, [DateTime]$EndAt) {
    $r = Invoke-Api 'POST' "$fsGw/admin/sessions" ([ordered]@{ name = $Name; startAt = (ConvertTo-Iso $StartAt); endAt = (ConvertTo-Iso $EndAt) }) $script:admin
    if ($r.Status -eq 409 -and $r.Json.code -eq 'SESSION_OVERLAP') {
        $o = if ($r.Json.details) { $r.Json.details.overlapping } else { $null }
        $what = if ($o) { "$($o.name) (id $($o.id)), $(ConvertTo-VnTime $o.startAt) đến $(ConvertTo-VnTime $o.endAt)" } else { 'không rõ phiên nào' }
        Stop-Run 1 "Khung giờ của '$Name' chồng phiên đã có: $what. Đổi -StartInMinutes, -DurationMinutes hoặc chờ phiên đó kết thúc."
    }
    if ($r.Status -ne 201) { Stop-Run 1 "Không tạo được phiên '$Name' ($(Describe $r))." }
    $script:created.Add(@{ Id = [long]$r.Json.id; Name = $Name; Version = $r.Json.version })
    Write-Ok "Tạo phiên $Name (id $($r.Json.id)), mở $(ConvertTo-VnTime $r.Json.startAt)"
    return [long]$r.Json.id
}

# ---------------------------------------------------------------------------------------------------------------
# Điều kiện, tài khoản, món
# ---------------------------------------------------------------------------------------------------------------
Write-Host '== Điều kiện, tài khoản, món' -ForegroundColor Cyan
foreach ($probe in @(@{ Name = 'restaurant-service'; Url = "$rsGw/restaurants?size=1" }, @{ Name = 'flashsale-service'; Url = "$fsGw/sessions" })) {
    $r = Invoke-Api 'GET' $probe.Url
    if ($r.Status -ne 200) { Stop-Run 2 "Gateway $Gateway chưa gọi được $($probe.Name) ($(Describe $r)). Chưa làm gì." }
}
$script:admin = Get-Token 'admin@giaodoan.local' $env:SMOKE_ADMIN_PASSWORD
$owners = @{}
foreach ($key in ($plan | ForEach-Object { $_.Owner } | Select-Object -Unique)) {
    $token = Get-Token "$key@example.com" $env:SEED_PASSWORD
    $me = Invoke-Api 'GET' "$rsGw/restaurants/me" $null $token
    if ($me.Status -ne 200) { Stop-Run 2 "Không đọc được quán của $key ($(Describe $me)). Đã chạy scripts/seed-sample-data.ps1 chưa?" }
    $menu = Invoke-Api 'GET' "$rsGw/restaurants/$($me.Json.id)/menu"
    if ($menu.Status -ne 200) { Stop-Run 2 "Không đọc được thực đơn công khai của $key ($(Describe $menu))." }
    $owners[$key] = @{ Token = $token; Dishes = @($menu.Json.categories | ForEach-Object { $_.dishes }) }
}
$missing = New-Object System.Collections.Generic.List[string]
foreach ($p in $plan) {
    $dish = @($owners[$p.Owner].Dishes | Where-Object { ([string]$_.name).Trim() -ceq $p.Dish -and $_.available }) | Select-Object -First 1
    if ($dish) { $p.DishId = [long]$dish.id } else { $missing.Add("$($p.Dish) ($($p.Owner))") }
}
if ($missing.Count -gt 0) {
    Stop-Run 1 ("Thiếu món còn bán trong thực đơn công khai:`n  - " + ($missing -join "`n  - "))
}
Write-Ok 'Đăng nhập Admin và bốn chủ quán; đủ bảy món'

$buyer = ''
if ($SoldOut) {
    # Khách tạm như New-Customer của smoke-015.ps1. Mật khẩu có chữ cái và chữ số (PasswordRules của identity-service).
    $email = "smoke16$(Get-Random -Minimum 100000 -Maximum 1000000)@example.com"
    $buyerName = 'Lê Thu Hà'
    $buyerPhone = "09$(Get-Random -Minimum 10000000 -Maximum 100000000)"
    $secret = 'Sm' + [guid]::NewGuid().ToString('N').Substring(0, 14) + '8'
    $reg = Invoke-Api 'POST' "$idGw/auth/register/customer" ([ordered]@{ fullName = $buyerName; email = $email; phone = $buyerPhone; password = $secret })
    if ($reg.Status -ne 201) { Stop-Run 2 "Không đăng ký được khách tạm $email ($(Describe $reg)). Chưa tạo phiên." }
    $buyer = Get-Token $email $secret
    $secret = $null
    # Đơn không có thật: đường Mock trả PAYMENT_NOT_FOUND; không ở chế độ mock thì đường không tồn tại (NOT_FOUND)
    $mockProbe = Invoke-Api 'POST' "$pyGw/payments/orders/999999999999/mock-result" ([ordered]@{ outcome = 'SUCCESS' }) $buyer
    if ($mockProbe.Json.code -ne 'PAYMENT_NOT_FOUND') {
        Stop-Run 2 "-SoldOut cần payment-service chạy PAYMENT_PROVIDER=mock ($(Describe $mockProbe)). Chưa tạo phiên."
    }
    Write-Ok "Đăng ký và đăng nhập khách tạm $email; payment-service ở chế độ mock"
}

# ---------------------------------------------------------------------------------------------------------------
# Hủy phiên mẫu cũ, tạo phiên mới, đăng ký và duyệt món
# ---------------------------------------------------------------------------------------------------------------
Write-Host '== Phiên mẫu' -ForegroundColor Cyan
$old = New-Object System.Collections.Generic.List[object]
$page = 0
do {
    $r = Invoke-Api 'GET' "$fsGw/admin/sessions?status=SCHEDULED&page=$page&size=100" $null $script:admin
    if ($r.Status -ne 200) { Stop-Run 1 "Không đọc được danh sách phiên ($(Describe $r))." }
    foreach ($s in @($r.Json.content)) { if ($s -and ($s.name -ceq $Name1 -or $s.name -ceq $Name2)) { $old.Add($s) } }
    $page++
} while ($page -lt [int]$r.Json.totalPages)
foreach ($s in $old) {
    $r = Invoke-Api 'POST' "$fsGw/admin/sessions/$($s.id)/cancel" ([ordered]@{ reason = 'Thay bằng phiên mẫu mới'; version = $s.version }) $script:admin
    if ($r.Status -ne 200) { Stop-Run 1 "Không hủy được phiên mẫu cũ $($s.name) (id $($s.id)), $(Describe $r)." }
    Write-Ok "Hủy phiên mẫu cũ $($s.name) (id $($s.id))"
}

$start1 = [DateTime]::UtcNow.AddMinutes($StartInMinutes)
$end1 = $start1.AddMinutes($DurationMinutes)
$start2 = $end1.AddMinutes($SecondStartAfterMinutes)
$sessionIds = @{}
$sessionIds[1] = New-Session $Name1 $start1 $end1
$sessionIds[2] = New-Session $Name2 $start2 $start2.AddMinutes($SecondDurationMinutes)

foreach ($p in $plan) {
    $body = [ordered]@{ sessionId = $sessionIds[$p.Session]; dishId = $p.DishId; salePrice = $p.Price; totalQuantity = $p.Total; maxPerCustomer = $p.Max }
    $item = Invoke-Api 'POST' "$fsGw/merchant/items" $body $owners[$p.Owner].Token
    if ($item.Status -ne 201) { Stop-Run 1 "Không đăng ký được món $($p.Dish) ($(Describe $item))." }
    $p.ItemId = [long]$item.Json.id
    $approve = Invoke-Api 'POST' "$fsGw/admin/items/$($p.ItemId)/approve" @{} $script:admin
    if ($approve.Status -ne 200) { Stop-Run 1 "Không duyệt được món $($p.Dish) ($(Describe $approve))." }
    Write-Ok "Đợt $($p.Session): $($p.Dish), $($p.Price) đồng, $($p.Total) suất"
}
# Từ đây hai phiên đã đủ món: lỗi về sau không hủy chúng nữa
$script:created.Clear()

$wait = [int][math]::Max([math]::Ceiling(($start1 - [DateTime]::UtcNow).TotalSeconds), 0) + 60
Write-Host "  Chờ đợt 1 mở (tối đa $wait giây)..."
$want = @($plan | Where-Object { $_.Session -eq 1 }).Count
$open = Wait-Until $wait {
    $r = Invoke-Api 'GET' "$fsGw/sessions"
    $s = @($r.Json.sessions | Where-Object { $_.sessionId -eq $sessionIds[1] }) | Select-Object -First 1
    [bool]($s -and $s.status -eq 'ACTIVE' -and @($s.items).Count -eq $want)
}
if (-not $open) { Stop-Run 1 "Đợt 1 (id $($sessionIds[1])) chưa ACTIVE đủ $want món sau $wait giây. Xem nhật ký flashsale-service." }
Write-Ok "Đợt 1 đang mở đủ $want món"

# ---------------------------------------------------------------------------------------------------------------
# -SoldOut: mua, trả tiền, quán xác nhận
# ---------------------------------------------------------------------------------------------------------------
if ($SoldOut) {
    Write-Host "== Làm hết suất món $SoldOutDish" -ForegroundColor Cyan
    $retry = 'Suất chưa được giữ chắc: đơn dở sẽ tự hủy và suất tự hoàn sau vài phút.'
    $target = $plan | Where-Object { $_.Dish -ceq $SoldOutDish }
    $order = [ordered]@{
        itemId = $target.ItemId; quantity = 1; recipientName = $buyerName; recipientPhone = $buyerPhone
        deliveryStreet = '25 Lý Thường Kiệt'; deliveryWard = 'Phường Cửa Nam'; deliveryProvince = 'Hà Nội'
    }
    # Lượt mua đầu sau khi service khởi động lại có thể trả 503 (specs/014-fs-giu-suat): thử lại tối đa 5 lần, cách 3 giây
    $maxRetries = 5
    $retries = 0
    $buy = Invoke-Api 'POST' "$fsGw/reservations" $order $buyer
    while ($retries -lt $maxRetries -and @(0, 429, 503) -contains $buy.Status) {
        $retries++
        Write-Host "  Chưa giữ được suất ($(Describe $buy)); thử lại $retries/$maxRetries sau 3 giây..." -ForegroundColor Yellow
        Start-Sleep -Seconds 3
        $buy = Invoke-Api 'POST' "$fsGw/reservations" $order $buyer
    }
    $reservationId = ''
    if ($buy.Status -eq 201) {
        $reservationId = [string]$buy.Json.reservationId
    } elseif ($retries -gt 0 -and $buy.Status -eq 409 -and $buy.Json.code -eq 'ALREADY_RESERVED' -and $buy.Json.details.reservationId) {
        # Lần gửi trước thực ra đã giữ được suất dù trả lỗi: đi tiếp với đúng lượt giữ đó
        $reservationId = [string]$buy.Json.details.reservationId
        Write-Ok 'Lần gửi trước đã giữ được suất; dùng lượt giữ đó'
    }
    if (-not $reservationId) { Stop-Run 1 "Không giữ được suất ($(Describe $buy))." }

    $script:orderId = 0
    $ordered = Wait-Until 60 {
        $r = Invoke-Api 'GET' "$fsGw/reservations/$reservationId" $null $buyer
        if ($r.Status -eq 200 -and $r.Json.status -eq 'ORDERED') { $script:orderId = [long]$r.Json.orderId }
        $script:orderId -gt 0
    }
    if (-not $ordered) { Stop-Run 1 "Chưa có đơn sau 60 giây. $retry" }
    Write-Ok "Giữ suất và có đơn (id $($script:orderId))"

    # Phải lấy liên kết thì mới có giao dịch để trả; chỉ xem mã trạng thái, không giữ liên kết
    if (-not (Wait-Until 30 { (Invoke-Api 'POST' "$pyGw/payments/orders/$($script:orderId)/payment-link" $null $buyer).Status -eq 201 })) {
        Stop-Run 1 "Không lấy được liên kết thanh toán. $retry"
    }
    $paid = Invoke-Api 'POST' "$pyGw/payments/orders/$($script:orderId)/mock-result" ([ordered]@{ outcome = 'SUCCESS' }) $buyer
    if ($paid.Status -ne 200) { Stop-Run 1 "Không trả được tiền bằng đường Mock ($(Describe $paid)). $retry" }
    if (-not (Wait-Until 30 { (Invoke-Api 'GET' "$osGw/orders/$($script:orderId)" $null $buyer).Json.status -eq 'PENDING_CONFIRMATION' })) {
        Stop-Run 1 'Đơn đã trả tiền nhưng chưa chuyển sang chờ quán xác nhận sau 30 giây. Quán không xác nhận thì đơn tự hủy và suất tự hoàn.'
    }
    $confirm = Invoke-Api 'POST' "$osGw/merchant/orders/$($script:orderId)/confirm" $null $owners[$target.Owner].Token
    if ($confirm.Status -ne 200) { Stop-Run 1 "Quán chưa xác nhận được đơn ($(Describe $confirm)). Đơn sẽ tự hủy và suất tự hoàn sau vài phút." }
    Write-Ok 'Đã trả tiền và quán đã xác nhận đơn'

    $r = Invoke-Api 'GET' "$fsGw/sessions"
    $left = @($r.Json.sessions | ForEach-Object { $_.items } | Where-Object { $_.itemId -eq $target.ItemId }) | Select-Object -First 1
    if ($null -eq $left -or $left.remaining -ne 0) { Stop-Run 1 "Món $SoldOutDish chưa hiện là hết suất trong danh sách công khai." }
    Write-Ok "$SoldOutDish đã hết suất"
}

Write-Host ''
Write-Host "XONG. $Name1 kết thúc lúc $(ConvertTo-VnTime $end1), $Name2 mở lúc $(ConvertTo-VnTime $start2) (giờ Việt Nam)." -ForegroundColor Green
exit 0
