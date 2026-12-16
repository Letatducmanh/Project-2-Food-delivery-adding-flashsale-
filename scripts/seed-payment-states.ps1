<#
.SYNOPSIS
  Tạo 7 đơn VNPAY mẫu ở các trạng thái thanh toán khác nhau cho khách mau.khach01@example.com, để chụp ảnh duyệt giao diện
  tính năng 012 (specs/012-giao-dien-thanh-toan/research.md D181, quickstart.md mục 3 và 7, task T064).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy; api-gateway (cổng 8080), identity-service, restaurant-service, order-service
  và payment-service bản 012 đang chạy và đã đăng ký Eureka; payment-service chạy PAYMENT_PROVIDER=mock (đường Mock
  POST /payments/orders/{id}/mock-result); dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (chủ quán mau.quan01,
  mau.quan02; quán mẫu số 1 "Cơm Niêu Hương Sen", số 2 "Phở Bát Đá Ông Tư"). Script KHÔNG tự khởi động service.

  Không cần khóa ký của VNPay: đường Mock tự dựng và ký IPN bên trong payment-service. Script không đọc, không in và không
  ghi khóa nào. Liên kết thanh toán (paymentUrl) KHÔNG được in và KHÔNG được lưu: chỉ kiểm có hay không.

  Các tình huống (tạo từ cũ tới mới, để đơn chờ thanh toán đứng đầu danh sách "Đơn của tôi"):
    (c) quán 1, thanh toán thất bại: lấy liên kết, Mock FAILED → đơn CANCELLED, lý do PAYMENT_FAILED, payments FAILED.
    (d) quán 2, khách hủy khi chưa trả: chưa lấy liên kết, khách hủy → CANCELLED, CUSTOMER_CANCELLED, payments CANCELLED.
    (f) quán 1, thanh toán đến muộn: lấy liên kết, khách hủy, chờ payments CANCELLED, rồi Mock SUCCESS → hoàn LATE_PAYMENT
        (payments PAID kèm lệnh hoàn, hoặc REFUNDED khi hoàn xong); đơn vẫn CANCELLED.
    (e) quán 1, quán từ chối sau khi trả: lấy liên kết, Mock SUCCESS → PENDING_CONFIRMATION/PAID, quán từ chối → CANCELLED,
        RESTAURANT_REJECTED, rồi hoàn tiền (kết quả theo PAYMENT_MOCK_REFUND_MODE: accept → REFUNDED; fail → lệnh hoàn
        PENDING khoảng 2 phút rồi FAILED).
    (b) quán 2, đã trả → chờ quán xác nhận: lấy liên kết, Mock SUCCESS → PENDING_CONFIRMATION, PAID.
    (a2) quán 2, chờ thanh toán, đã lấy liên kết: PENDING_PAYMENT, payments PENDING.
    (a1) quán 1, chờ thanh toán, chưa lấy liên kết: PENDING_PAYMENT, payments PENDING.
  Đơn (a1), (a2) hết hạn thanh toán sau ORDER_PAYMENT_TIMEOUT (mặc định 10 phút) và đơn (b) hết hạn xác nhận sau
  ORDER_CONFIRM_TIMEOUT (mặc định 7 phút): chụp ảnh đếm ngược ngay sau khi chạy.

  Đơn quá hạn thật ("Quá hạn thanh toán"), "Đang hoàn tiền" và "Chưa hoàn được" cần cấu hình service riêng
  (ORDER_PAYMENT_TIMEOUT=1m, ORDER_PAYMENT_GRACE=10s; PAYMENT_MOCK_REFUND_MODE=fail): xem D181, script không tự đổi.

  - Chỉ gọi API qua Gateway, không ghi thẳng vào database. Nghỉ khoảng 150 ms sau mỗi lời gọi (Gateway giới hạn khoảng
    10 yêu cầu/giây).
  - Chạy lại: thêm 7 đơn mới, không xóa đơn cũ. Cuối script IN lệnh SQL xóa các đơn vừa tạo, KHÔNG tự chạy.
  - Mật khẩu (SEED_PASSWORD) chỉ đọc từ biến môi trường hoặc tham số, không có giá trị mặc định, không in, không ghi tệp:
    đăng nhập và đăng ký gửi thân từ bộ nhớ (Invoke-SecretPost); các lời gọi khác (không chứa mật khẩu) dùng curl.exe với
    tệp tạm trong thư mục tạm của script, xóa ngay sau mỗi lời gọi.
  - Thoát với mã 0 nếu mọi bước đạt, 1 nếu có bước không đạt hoặc thiếu món, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER SeedPassword
  Mật khẩu dữ liệu mẫu (chủ quán mẫu và khách mẫu, như scripts/seed-sample-data.ps1). Mặc định biến môi trường
  SEED_PASSWORD. Không in ra.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$SeedPassword = $env:SEED_PASSWORD
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$osGw = "$Gateway/api/order-service"
$pyGw = "$Gateway/api/payment-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("seed-payment-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$CustomerEmail = 'mau.khach01@example.com'
$CustomerName = 'Trần Minh Khang'
$CustomerPhone = '0900300001'   # khách mẫu: 0900 3xx xxx (quán 0900 1xx xxx, chủ quán 0900 2xx xxx)

$results = New-Object System.Collections.Generic.List[object]
$script:orderIds = New-Object System.Collections.Generic.List[long]
$script:rows = New-Object System.Collections.Generic.List[object]
$customer = $null

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu seed-sample-orders.ps1)
# ---------------------------------------------------------------------------------------------------------------

function New-Key { return [guid]::NewGuid().ToString() }

function Write-TextFile([string]$Text, [string]$Ext = 'txt') {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $Ext)
    [System.IO.File]::WriteAllText($path, $Text, $utf8NoBom)
    return $path
}

# Gọi API bằng curl.exe, trả @{ Status; Text; Json; Error }. Thân là đối tượng (đổi sang JSON) hoặc chuỗi JSON.
# Nghỉ 150 ms sau mỗi lời gọi (D121). Mọi tệp tạm bị xóa ngay sau khi đọc (thân phản hồi của payment-link có paymentUrl).
function Invoke-Api {
    param([string]$Method = 'POST', [string]$Url, $Body = $null, $Account = $null, [hashtable]$Headers = @{})
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $temps = New-Object System.Collections.Generic.List[string]
    $temps.Add($outFile)
    $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-w', '%{http_code}')
    if ($null -ne $Body) {
        $json = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Compress -Depth 6 }
        $bodyFile = Write-TextFile $json 'json'
        $temps.Add($bodyFile)
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + $bodyFile))
    }
    if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
    foreach ($k in $Headers.Keys) {
        $headerFile = Write-TextFile ("{0}: {1}" -f $k, $Headers[$k])
        $temps.Add($headerFile)
        $curlArgs += @('-H', ('@' + $headerFile))
    }
    $meta = (& curl.exe @curlArgs)
    $curlExit = $LASTEXITCODE
    $text = ''
    if ($curlExit -eq 0 -and (Test-Path -LiteralPath $outFile)) { $text = [System.IO.File]::ReadAllText($outFile, [System.Text.Encoding]::UTF8) }
    foreach ($t in $temps) { Remove-Item -LiteralPath $t -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Milliseconds 150
    if ($curlExit -ne 0) {
        return @{ Status = 0; Text = ''; Json = $null; Error = "curl.exe thoát mã $curlExit khi gọi $Method $Url" }
    }
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = [int]([string]$meta).Trim(); Text = $text; Json = $parsed; Error = $null }
}

function Add-Result([string]$Step, [bool]$Ok, [string]$Detail = '') {
    $results.Add([pscustomobject]@{ Step = $Step; Ok = $Ok; Detail = $Detail }) | Out-Null
    $mark = if ($Ok) { 'ĐẠT' } else { 'TRƯỢT' }
    $color = if ($Ok) { 'Green' } else { 'Red' }
    $line = "  [$mark] $Step"
    if ($Detail) { $line += "  ($Detail)" }
    Write-Host $line -ForegroundColor $color
}

# Mô tả ngắn một phản hồi lỗi. KHÔNG in thân phản hồi (có thể là phản hồi của payment-link).
function Describe($Response) {
    if ($Response.Error) { return $Response.Error }
    $code = if ($Response.Json -and $Response.Json.code) { " $($Response.Json.code)" } else { '' }
    return "mã $($Response.Status)$code"
}

function Stop-Run([int]$Code, [string]$Message) {
    Write-Host $Message -ForegroundColor Red
    Remove-Item -LiteralPath $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    exit $Code
}

# POST có mật khẩu (đăng nhập, đăng ký): thân chỉ nằm trong bộ nhớ, KHÔNG ghi ra tệp tạm như Invoke-Api.
# Trả cùng dạng @{ Status; Text; Json; Error }. Chạy được trên PowerShell 5.1 và 7.
function Invoke-SecretPost([string]$Url, $Body) {
    $bytes = [System.Text.Encoding]::UTF8.GetBytes(($Body | ConvertTo-Json -Compress -Depth 4))
    $status = 0; $text = ''
    try {
        $w = Invoke-WebRequest -UseBasicParsing -Method Post -Uri $Url -ContentType 'application/json; charset=utf-8' -Body $bytes
        $status = [int]$w.StatusCode
        $w.RawContentStream.Position = 0
        $text = (New-Object System.IO.StreamReader($w.RawContentStream, [System.Text.Encoding]::UTF8)).ReadToEnd()
    } catch {
        if ($null -eq $_.Exception.Response) {
            Start-Sleep -Milliseconds 150
            return @{ Status = 0; Text = ''; Json = $null; Error = "không gọi được POST ${Url}: $($_.Exception.Message)" }
        }
        $status = [int]$_.Exception.Response.StatusCode
        if ($_.ErrorDetails) { $text = [string]$_.ErrorDetails.Message }
        # PowerShell 5.1: ErrorDetails có thể rỗng; đọc thân lỗi từ luồng phản hồi.
        if (-not $text -and $_.Exception.Response.PSObject.Methods['GetResponseStream']) {
            try {
                $text = (New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream(), [System.Text.Encoding]::UTF8)).ReadToEnd()
            } catch { $text = '' }
        }
    }
    Start-Sleep -Milliseconds 150
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = $status; Text = $text; Json = $parsed; Error = $null }
}

function Login([string]$Email, [string]$Pass) {
    return Invoke-SecretPost "$idGw/auth/login" ([ordered]@{ email = $Email; password = $Pass })
}

# Chờ tối đa $Seconds giây đến khi $Probe trả $true; trả @{ Ok; Seconds }.
function Wait-Until([int]$Seconds, [scriptblock]$Probe) {
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    while ($true) {
        $ok = $false
        try { $ok = [bool](& $Probe) } catch { $ok = $false }
        if ($ok -or $clock.Elapsed.TotalSeconds -ge $Seconds) { return @{ Ok = $ok; Seconds = $clock.Elapsed.TotalSeconds } }
        Start-Sleep -Milliseconds 500
    }
}

# Tìm món còn bán theo tên trong thực đơn công khai. Trả @{ Found = @{ tên = món }; Missing = @(tên) }.
function Find-Dishes([long]$RestaurantId, [string[]]$Names) {
    $menu = Invoke-Api -Method GET -Url "$rsGw/restaurants/$RestaurantId/menu"
    $found = @{}
    $missing = New-Object System.Collections.Generic.List[string]
    if ($menu.Status -ne 200) {
        foreach ($n in $Names) { $missing.Add("$n (không đọc được thực đơn: $(Describe $menu))") }
        return @{ Found = $found; Missing = $missing }
    }
    foreach ($n in $Names) {
        $hit = $null
        foreach ($group in @($menu.Json.categories)) {
            foreach ($dish in @($group.dishes)) {
                if (([string]$dish.name).Trim() -eq $n -and $dish.available -eq $true) { $hit = $dish; break }
            }
            if ($hit) { break }
        }
        if ($hit) { $found[$n] = $hit } else { $missing.Add($n) }
    }
    return @{ Found = $found; Missing = $missing }
}

function L($Dish, [int]$Quantity, [string]$Note = '') { return @{ Dish = $Dish; Quantity = $Quantity; Note = $Note } }

# Một đơn VNPAY: xóa giỏ, thêm từng dòng, đọc tổng, đặt hàng với Idempotency-Key mới. Trả id đơn hoặc $null.
function New-VnpayOrder([string]$Label, $Lines, [string]$DeliveryNote) {
    $clear = Invoke-Api -Method DELETE -Url "$osGw/cart" -Account $customer
    if ($clear.Status -ne 200 -and $clear.Status -ne 204) { Add-Result "$Label – xóa giỏ" $false (Describe $clear); return $null }
    foreach ($line in $Lines) {
        $body = [ordered]@{ dishId = [long]$line.Dish.id; quantity = [int]$line.Quantity }
        if ($line.Note) { $body.note = $line.Note }
        $add = Invoke-Api -Url "$osGw/cart/items" -Body $body -Account $customer
        if ($add.Status -ne 200) { Add-Result "$Label – thêm $($line.Dish.name)" $false (Describe $add); return $null }
    }
    $cart = Invoke-Api -Method GET -Url "$osGw/cart" -Account $customer
    if ($cart.Status -ne 200) { Add-Result "$Label – đọc giỏ" $false (Describe $cart); return $null }
    $body = [ordered]@{
        paymentMethod = 'VNPAY'; expectedTotal = [long]$cart.Json.total
        recipientName = $CustomerName; recipientPhone = '0900 300 001'
        deliveryStreet = '18 Nguyễn Thị Minh Khai'; deliveryWard = 'Phường Đa Kao'; deliveryProvince = 'TP. Hồ Chí Minh'
    }
    if ($DeliveryNote) { $body.deliveryNote = $DeliveryNote }
    $placed = Invoke-Api -Url "$osGw/orders" -Body $body -Account $customer -Headers @{ 'Idempotency-Key' = (New-Key) }
    if ($placed.Status -ne 201) { Add-Result "$Label – đặt hàng" $false (Describe $placed); return $null }
    $orderId = [long]$placed.Json.id
    $script:orderIds.Add($orderId)
    $script:rows.Add([pscustomobject]@{ Label = $Label; OrderId = $orderId; Code = [string]$placed.Json.orderCode })
    Add-Result "$Label – đặt đơn $($placed.Json.orderCode) (id $orderId)" ($placed.Json.status -eq 'PENDING_PAYMENT') "tổng $($placed.Json.totalAmount) đồng"
    return $orderId
}

# Chờ payment-service nhận OrderCreated (GET payments không còn PREPARING). Trả phản hồi cuối của GET.
function Wait-PaymentRecord([long]$OrderId, [int]$Seconds = 15) {
    $script:lastPayment = $null
    $w = Wait-Until $Seconds {
        $p = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$OrderId" -Account $customer
        $script:lastPayment = $p
        ($p.Status -eq 200) -and ($p.Json.paymentStatus -ne 'PREPARING')
    }
    return @{ Ok = $w.Ok; Response = $script:lastPayment }
}

# Lấy liên kết thanh toán để payments có giao dịch PENDING. KHÔNG lưu và KHÔNG in paymentUrl: chỉ trả có hay không.
function Request-PaymentLink([long]$OrderId, [int]$Seconds = 15) {
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    $r = $null
    do {
        $r = Invoke-Api -Url "$pyGw/payments/orders/$OrderId/payment-link" -Account $customer
        if ($r.Status -eq 200 -and $r.Json.paymentStatus -eq 'PREPARING' -and $clock.Elapsed.TotalSeconds -lt $Seconds) { Start-Sleep -Milliseconds 1000 } else { break }
    } while ($true)
    $has = ($r.Status -eq 201) -and (-not [string]::IsNullOrEmpty([string]$r.Json.paymentUrl))
    return @{ Ok = $has; Detail = (Describe $r) }
}

# Đường Mock: POST /payments/orders/{id}/mock-result { outcome } (chỉ khi payment-service chạy mock).
function Send-MockResult([long]$OrderId, [string]$Outcome) {
    return Invoke-Api -Url "$pyGw/payments/orders/$OrderId/mock-result" -Body ([ordered]@{ outcome = $Outcome }) -Account $customer
}

# Lấy liên kết rồi gửi kết quả Mock; ghi hai bước. Trả $true nếu cả hai đạt.
function Pay-WithMock([string]$Label, [long]$OrderId, [string]$Outcome) {
    $link = Request-PaymentLink $OrderId
    Add-Result "$Label – lấy liên kết thanh toán" $link.Ok $link.Detail
    if (-not $link.Ok) { return $false }
    $mock = Send-MockResult $OrderId $Outcome
    $okMock = ($mock.Status -eq 200) -and ($mock.Json.outcome -eq $Outcome)
    Add-Result "$Label – Mock $Outcome" $okMock (Describe $mock)
    return $okMock
}

# Chờ đơn tới trạng thái (và lý do hủy nếu có); ghi một bước.
function Wait-Order([string]$Label, [long]$OrderId, [string]$Status, [string]$CancelReason = '', [string]$PaymentStatus = '', [int]$Seconds = 10) {
    $script:orderState = ''
    $w = Wait-Until $Seconds {
        $o = Invoke-Api -Method GET -Url "$osGw/orders/$OrderId" -Account $customer
        $script:orderState = "$($o.Json.status)/$($o.Json.paymentStatus)/$($o.Json.cancelReason)"
        ($o.Json.status -eq $Status) -and ((-not $CancelReason) -or ($o.Json.cancelReason -eq $CancelReason)) -and ((-not $PaymentStatus) -or ($o.Json.paymentStatus -eq $PaymentStatus))
    }
    Add-Result "$Label – đơn sang $Status" $w.Ok ("{0}; {1:0.0} giây" -f $script:orderState, $w.Seconds)
    return $w.Ok
}

# Chờ payments của đơn có trạng thái $Status; ghi một bước.
function Wait-PaymentStatus([string]$Label, [long]$OrderId, [string]$Status, [int]$Seconds = 10) {
    $script:payState = ''
    $w = Wait-Until $Seconds {
        $p = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$OrderId" -Account $customer
        $script:payState = "$($p.Json.paymentStatus)"
        $p.Json.paymentStatus -eq $Status
    }
    Add-Result "$Label – payments sang $Status" $w.Ok ("{0}; {1:0.0} giây" -f $script:payState, $w.Seconds)
    return $w.Ok
}

# Chờ payments có lệnh hoàn (refund khác null); ghi trạng thái và lý do lệnh hoàn. Kết quả phụ thuộc PAYMENT_MOCK_REFUND_MODE.
function Wait-Refund([string]$Label, [long]$OrderId, [string]$ExpectedReason, [int]$Seconds = 20) {
    $script:refundState = ''
    $w = Wait-Until $Seconds {
        $p = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$OrderId" -Account $customer
        $script:refundState = if ($null -ne $p.Json.refund) { "payments $($p.Json.paymentStatus), hoàn $($p.Json.refund.status), lý do $($p.Json.refund.reason)" } else { "payments $($p.Json.paymentStatus), chưa có lệnh hoàn" }
        ($null -ne $p.Json.refund) -and ((-not $ExpectedReason) -or ($p.Json.refund.reason -eq $ExpectedReason))
    }
    Add-Result "$Label – có lệnh hoàn tiền" $w.Ok ("{0}; {1:0.0} giây" -f $script:refundState, $w.Seconds)
    return $w.Ok
}

function Cancel-ByCustomer([string]$Label, [long]$OrderId, [string]$Reason) {
    $r = Invoke-Api -Url "$osGw/orders/$OrderId/cancel" -Body ([ordered]@{ reason = $Reason }) -Account $customer
    $ok = ($r.Status -eq 200) -and ($r.Json.status -eq 'CANCELLED')
    Add-Result "$Label – khách hủy đơn" $ok (Describe $r)
    return $ok
}

# ---------------------------------------------------------------------------------------------------------------
# Điều kiện tiên quyết
# ---------------------------------------------------------------------------------------------------------------
Write-Host '== Điều kiện, tài khoản, quán và món' -ForegroundColor Cyan
if ([string]::IsNullOrEmpty($SeedPassword)) { Stop-Run 2 'Thiếu mật khẩu dữ liệu mẫu: đặt SEED_PASSWORD hoặc -SeedPassword.' }
$health = Invoke-Api -Method GET -Url "$rsGw/restaurants?size=1"
if ($health.Status -ne 200) {
    Stop-Run 2 "Gateway $Gateway hoặc restaurant-service không trả lời danh sách quán công khai ($(Describe $health)). Dừng."
}

# Khách mẫu: đăng nhập; chưa có tài khoản (401) thì đăng ký rồi đăng nhập lại.
$login = Login $CustomerEmail $SeedPassword
if ($login.Status -eq 401) {
    $reg = Invoke-SecretPost "$idGw/auth/register/customer" ([ordered]@{ fullName = $CustomerName; email = $CustomerEmail; phone = $CustomerPhone; password = $SeedPassword })
    if ($reg.Status -ne 201) { Stop-Run 2 "Không đăng ký được $CustomerEmail ($(Describe $reg)). Nếu tài khoản đã có với mật khẩu khác, đặt lại SEED_PASSWORD đúng." }
    Add-Result "Đăng ký $CustomerEmail" $true "id $($reg.Json.id)"
    $login = Login $CustomerEmail $SeedPassword
}
if ($login.Status -ne 200 -or -not $login.Json.accessToken) { Stop-Run 2 "Không đăng nhập được $CustomerEmail ($(Describe $login))." }
if (-not (@($login.Json.user.roles) -contains 'CUSTOMER')) { Stop-Run 2 "$CustomerEmail không có vai trò CUSTOMER." }
$customer = @{ Email = $CustomerEmail; Id = [long]$login.Json.user.id; Token = [string]$login.Json.accessToken }
Add-Result "Đăng nhập $CustomerEmail" $true "id $($customer.Id)"

$owner1 = @{ Email = 'mau.quan01@example.com' }
$owner2 = @{ Email = 'mau.quan02@example.com' }
foreach ($acc in @($owner1, $owner2)) {
    $l = Login $acc.Email $SeedPassword
    if ($l.Status -ne 200 -or -not $l.Json.accessToken) { Stop-Run 2 "Không đăng nhập được $($acc.Email) ($(Describe $l)). Đã chạy scripts/seed-sample-data.ps1 chưa?" }
    $acc.Token = [string]$l.Json.accessToken
    $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $acc
    if ($me.Status -ne 200 -or -not $me.Json.id) { Stop-Run 2 "Không đọc được quán của $($acc.Email) ($(Describe $me))." }
    $acc.RestaurantId = [long]$me.Json.id
    $acc.RestaurantName = [string]$me.Json.name
    Add-Result "Quán của $($acc.Email)" $true "id $($acc.RestaurantId), $($acc.RestaurantName)"
}

$menu1 = Find-Dishes $owner1.RestaurantId @('Cơm niêu cá kho tộ', 'Canh chua cá lóc', 'Trà tắc mật ong')
$menu2 = Find-Dishes $owner2.RestaurantId @('Phở bò tái nạm', 'Bún bò Huế giò heo')
$missing = @($menu1.Missing) + @($menu2.Missing)
if ($missing.Count -gt 0) {
    Write-Host 'Thiếu món còn bán (available = true) theo tên:' -ForegroundColor Red
    foreach ($m in $missing) { Write-Host "  - $m" -ForegroundColor Red }
    Remove-Item -LiteralPath $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    exit 1
}
$comNieu = $menu1.Found['Cơm niêu cá kho tộ']
$canhChua = $menu1.Found['Canh chua cá lóc']
$traTac = $menu1.Found['Trà tắc mật ong']
$pho = $menu2.Found['Phở bò tái nạm']
$bunBo = $menu2.Found['Bún bò Huế giò heo']
Add-Result 'Đủ 5 món còn bán' $true ((@($comNieu, $canhChua, $traTac, $pho, $bunBo) | ForEach-Object { "$($_.name) #$($_.id)" }) -join '; ')

# ---------------------------------------------------------------------------------------------------------------
# 7 đơn VNPAY. Tạo theo thứ tự cũ → mới: đơn đã xử lý trước, đơn chờ thanh toán sau cùng (đứng đầu "Đơn của tôi").
# ---------------------------------------------------------------------------------------------------------------
Write-Host ''
Write-Host '== Tạo và đưa đơn tới trạng thái thanh toán' -ForegroundColor Cyan
try {
    # (c) thanh toán thất bại
    $c = New-VnpayOrder '(c) quán 1, thanh toán thất bại' @((L $canhChua 1), (L $comNieu 1)) ''
    if ($c) {
        if (Pay-WithMock '(c)' $c 'FAILED') { Wait-Order '(c)' $c 'CANCELLED' 'PAYMENT_FAILED' | Out-Null }
    }

    # (d) khách hủy khi chưa trả
    $d = New-VnpayOrder '(d) quán 2, khách hủy khi chưa trả' @((L $pho 1 'không hành')) 'Gọi trước khi tới'
    if ($d) {
        $rec = Wait-PaymentRecord $d
        Add-Result '(d) – payment-service đã nhận đơn' $rec.Ok (Describe $rec.Response)
        if (Cancel-ByCustomer '(d)' $d 'Mình đặt nhầm địa chỉ giao hàng') { Wait-PaymentStatus '(d)' $d 'CANCELLED' | Out-Null }
    }

    # (f) thanh toán đến muộn: khách hủy, rồi Mock SUCCESS
    $f = New-VnpayOrder '(f) quán 1, thanh toán đến muộn' @((L $traTac 2 'ít đá')) ''
    if ($f) {
        $link = Request-PaymentLink $f
        Add-Result '(f) – lấy liên kết thanh toán' $link.Ok $link.Detail
        if ($link.Ok -and (Cancel-ByCustomer '(f)' $f 'Mình đổi ý, không cần nữa')) {
            if (Wait-PaymentStatus '(f)' $f 'CANCELLED') {
                $late = Send-MockResult $f 'SUCCESS'
                Add-Result '(f) – Mock SUCCESS tới muộn' (($late.Status -eq 200) -and ($late.Json.outcome -eq 'SUCCESS')) (Describe $late)
                Wait-Refund '(f)' $f 'LATE_PAYMENT' | Out-Null
            }
        }
    }

    # (e) đã trả, quán từ chối → hoàn tiền (kết quả theo PAYMENT_MOCK_REFUND_MODE)
    $e = New-VnpayOrder '(e) quán 1, quán từ chối sau khi trả' @((L $comNieu 2)) ''
    if ($e) {
        if ((Pay-WithMock '(e)' $e 'SUCCESS') -and (Wait-Order '(e)' $e 'PENDING_CONFIRMATION' '' 'PAID')) {
            $rej = Invoke-Api -Url "$osGw/merchant/orders/$e/reject" -Body ([ordered]@{ reason = 'Quán sắp đóng cửa, không kịp chuẩn bị đơn' }) -Account $owner1
            Add-Result '(e) – quán từ chối' (($rej.Status -eq 200) -and ($rej.Json.status -eq 'CANCELLED')) (Describe $rej)
            Wait-Refund '(e)' $e '' | Out-Null
        }
    }

    # (b) đã trả → chờ quán xác nhận
    $b = New-VnpayOrder '(b) quán 2, đã trả, chờ quán xác nhận' @((L $bunBo 1 'thêm rau sống'), (L $pho 1)) ''
    if ($b) {
        if (Pay-WithMock '(b)' $b 'SUCCESS') { Wait-Order '(b)' $b 'PENDING_CONFIRMATION' '' 'PAID' | Out-Null }
    }

    # (a2) chờ thanh toán, đã lấy liên kết
    $a2 = New-VnpayOrder '(a2) quán 2, chờ thanh toán, đã lấy liên kết' @((L $pho 2)) ''
    if ($a2) {
        $link = Request-PaymentLink $a2
        Add-Result '(a2) – lấy liên kết thanh toán (không trả)' $link.Ok $link.Detail
    }

    # (a1) chờ thanh toán, chưa lấy liên kết
    $a1 = New-VnpayOrder '(a1) quán 1, chờ thanh toán, chưa lấy liên kết' @((L $comNieu 1), (L $traTac 1 'ít đá')) ''
    if ($a1) {
        $rec = Wait-PaymentRecord $a1
        Add-Result '(a1) – payment-service đã nhận đơn, thanh toán PENDING' ($rec.Ok -and ($rec.Response.Json.paymentStatus -eq 'PENDING')) (Describe $rec.Response)
    }
} catch {
    Add-Result 'Chạy hết không lỗi ngoài dự kiến' $false "$($_.Exception.GetType().Name): $($_.Exception.Message) (dòng $($_.InvocationInfo.ScriptLineNumber))"
}

# ---------------------------------------------------------------------------------------------------------------
# Kết quả: đọc lại từng đơn và payments
# ---------------------------------------------------------------------------------------------------------------
Write-Host ''
Write-Host '================ KẾT QUẢ ================' -ForegroundColor Cyan
Write-Host "Khách mẫu: $($customer.Email) (id $($customer.Id)); đơn tạo lần này: $($script:orderIds.Count)/7"
$counts = @{}
foreach ($row in $script:rows) {
    $o = Invoke-Api -Method GET -Url "$osGw/orders/$($row.OrderId)" -Account $customer
    $p = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$($row.OrderId)" -Account $customer
    $status = if ($o.Status -eq 200) { [string]$o.Json.status } else { "(không đọc được: $(Describe $o))" }
    $pay = if ($p.Status -eq 200) { [string]$p.Json.paymentStatus } else { "(không đọc được: $(Describe $p))" }
    $refund = if ($p.Status -eq 200 -and $null -ne $p.Json.refund) { ", hoàn $($p.Json.refund.status)/$($p.Json.refund.reason)" } else { '' }
    $cancel = if ($o.Status -eq 200 -and $o.Json.cancelReason) { ", lý do $($o.Json.cancelReason)" } else { '' }
    $counts[$status] = 1 + [int]$counts[$status]
    Write-Host ("  {0}  {1}: đơn {2}{3}; payments {4}{5}" -f $row.Code, $row.Label, $status, $cancel, $pay, $refund)
}
$expected = [ordered]@{ PENDING_PAYMENT = 2; PENDING_CONFIRMATION = 1; CANCELLED = 4 }
foreach ($k in $expected.Keys) {
    $n = [int]$counts[$k]
    $ok = ($n -eq $expected[$k])
    Write-Host ("  {0,-21} {1} (mong đợi {2})" -f $k, $n, $expected[$k]) -ForegroundColor $(if ($ok) { 'Green' } else { 'Red' })
    if (-not $ok) { Add-Result "Số đơn $k" $false "$n thay vì $($expected[$k])" }
}
if ($script:orderIds.Count -gt 0) { Write-Host "Mã đơn: $($script:orderIds -join ', ')" }

if ($script:orderIds.Count -gt 0) {
    $idList = $script:orderIds -join ','
    $idQuoted = ($script:orderIds | ForEach-Object { "'$_'" }) -join ','
    $payIds = "SELECT id FROM payments WHERE order_id IN ($idList)"
    Write-Host ''
    Write-Host 'Lệnh xóa các đơn vừa tạo (KHÔNG tự chạy; order_items và order_status_history xóa theo ON DELETE CASCADE):' -ForegroundColor Cyan
    Write-Host ("  docker compose exec -T postgres psql -U order_svc -d order_db -c `"DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ({0}); DELETE FROM orders WHERE customer_id = {1} AND id IN ({2});`"" -f $idQuoted, $customer.Id, $idList)
    Write-Host 'Lệnh xóa bản ghi thanh toán của các đơn đó (KHÔNG tự chạy; payment_transactions xóa theo ON DELETE CASCADE):' -ForegroundColor Cyan
    Write-Host ("  docker compose exec -T postgres psql -U payment_svc -d payment_db -c `"DELETE FROM vnpay_ipn_logs WHERE txn_ref IN (SELECT txn_ref FROM payment_transactions WHERE payment_id IN ({0})); DELETE FROM refunds WHERE payment_id IN ({0}); DELETE FROM outbox_events WHERE aggregate_type = 'Payment' AND aggregate_id IN ({1}); DELETE FROM payments WHERE order_id IN ({2}) AND customer_id = {3};`"" -f $payIds, $idQuoted, $idList, $customer.Id)
}

Remove-Item -LiteralPath $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
$fail = @($results | Where-Object { -not $_.Ok }).Count
Write-Host ''
Write-Host ("TỔNG KẾT: {0} bước, {1} trượt" -f $results.Count, $fail) -ForegroundColor $(if ($fail -eq 0) { 'Green' } else { 'Red' })
if ($fail -gt 0) { exit 1 }
exit 0
