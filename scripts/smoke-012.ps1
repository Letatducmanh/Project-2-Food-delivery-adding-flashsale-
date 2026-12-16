<#
.SYNOPSIS
  Smoke nhỏ cho giao diện thanh toán VNPay (tính năng 012): kiểm hai thay đổi backend của 012 qua Gateway thật,
  đó là trường paymentRemainingSeconds và đường Mock POST /payments/orders/{id}/mock-result (T062, V0–V7).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy; api-gateway (cổng 8080), identity-service, restaurant-service, order-service
  và payment-service bản 012 đang chạy và đã đăng ký Eureka; dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (chủ quán
  mau.quan01). Chế độ thường: payment-service chạy PAYMENT_PROVIDER=mock. Script KHÔNG tự khởi động service, KHÔNG nạp hay
  xóa dữ liệu, KHÔNG dừng hạ tầng, KHÔNG đọc database.

  Không cần khóa ký: đường Mock tự dựng và ký IPN bên trong payment-service. Script không đọc, không in và không ghi bất kỳ
  khóa nào của VNPay. Mật khẩu mẫu (SEED_PASSWORD) và mật khẩu khách thử chỉ nằm trong bộ nhớ: gửi bằng Invoke-WebRequest,
  không ghi tệp tạm, không in. Liên kết thanh toán (paymentUrl) KHÔNG được in và KHÔNG được lưu: chỉ kiểm có hay không
  như Get-PaymentLink của smoke-011; mọi tệp tạm của lời gọi curl.exe bị xóa ngay sau khi đọc.

  Các bước (chế độ thường):
    - V0 điều kiện: SEED_PASSWORD có đặt; Eureka thấy payment-service và order-service UP; Gateway trả lời; đăng ký hai khách
      thử và đăng nhập; đăng nhập mau.quan01 để lấy một món còn bán.
    - V1 đơn VNPAY mới (A): GET /payments có paymentRemainingSeconds trong (0, hạn] và giảm theo thời gian; đơn COD: null.
    - V2 POST payment-link của A → 201 (vnp_Amount = tổng × 100, có vnp_SecureHash; không in liên kết).
    - V3 mock-result SUCCESS → 200 (ipnRspCode 00); trong 10 giây đơn A PENDING_CONFIRMATION, payments PAID, remaining null.
    - V4 mock-result lần hai → 409 PAYMENT_NOT_PENDING.
    - V5 đơn VNPAY thứ hai (B): mock-result FAILED → trong 10 giây CANCELLED, lý do PAYMENT_FAILED, payments FAILED.
    - V6 khách khác đọc payments và gọi mock-result của đơn A → 404 PAYMENT_NOT_FOUND.
  Với -ExpectNoMock (payment-service chạy PAYMENT_PROVIDER=vnpay, khóa và mã đối tác giả sinh ngẫu nhiên, không gọi VNPay thật):
    - V0 như trên, rồi V7 mock-result của một đơn VNPAY của chính khách → 404 NOT_FOUND (đường không tồn tại; khác
      PAYMENT_NOT_FOUND). Không chạy V1–V6 vì chúng cần đường Mock.

  - Email khách thử có hậu tố ngẫu nhiên, khớp mẫu smoke*@example.com nên scripts/clean-test-data.ps1 dọn được tài khoản.
  - Mọi thay đổi dữ liệu đi qua API. Đơn của khách thử được GIỮ LẠI; cuối script IN lệnh SQL để xóa riêng các đơn đó
    (KHÔNG tự chạy).
  - Thoát với mã 0 nếu mọi bước đạt, 1 nếu có bước không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER Eureka
  Địa chỉ discovery-server. Mặc định http://localhost:8761.

.PARAMETER SeedPassword
  Mật khẩu của chủ quán mẫu (như scripts/seed-sample-data.ps1). Mặc định biến môi trường SEED_PASSWORD. Không in ra.

.PARAMETER ExpectNoMock
  Mặc định TẮT. Bật khi payment-service chạy PAYMENT_PROVIDER=vnpay: chỉ chạy V0 và V7 (đường Mock phải không tồn tại).

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả dạng Markdown vào tệp này.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$Eureka = 'http://localhost:8761',
    [string]$SeedPassword = $env:SEED_PASSWORD,
    [switch]$ExpectNoMock,
    [string]$MarkdownOut = ''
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
$pyGw = "$Gateway/api/payment-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-012-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:block = 'V0'
$script:orderIds = New-Object System.Collections.Generic.List[long]
$customer = $null
$other = $null
$dish = $null

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu smoke-011.ps1 và seed-sample-orders.ps1)
# ---------------------------------------------------------------------------------------------------------------

function New-Password { return ('Sm' + [guid]::NewGuid().ToString('N').Substring(0, 14) + '8') }
function New-Key { return [guid]::NewGuid().ToString() }

function Write-TextFile([string]$Text, [string]$Ext = 'txt') {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $Ext)
    [System.IO.File]::WriteAllText($path, $Text, $utf8NoBom)
    return $path
}

# Gọi API bằng curl.exe, trả @{ Status; Text; Json; Error }. KHÔNG dùng cho thân có mật khẩu (xem Invoke-SecretPost).
# Mọi tệp tạm (thân yêu cầu, thân phản hồi) bị xóa ngay sau khi đọc: thân phản hồi của payment-link có paymentUrl.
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
    Start-Sleep -Milliseconds 100
    if ($curlExit -ne 0) {
        return @{ Status = 0; Text = ''; Json = $null; Error = "curl.exe thoát mã $curlExit khi gọi $Method" }
    }
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = [int]([string]$meta).Trim(); Text = $text; Json = $parsed; Error = $null }
}

# POST có mật khẩu (đăng nhập, đăng ký): thân chỉ nằm trong bộ nhớ, KHÔNG ghi ra tệp tạm. Chạy được trên PowerShell 5.1 và 7.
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
            Start-Sleep -Milliseconds 100
            return @{ Status = 0; Text = ''; Json = $null; Error = "không gọi được POST ${Url}: $($_.Exception.Message)" }
        }
        $status = [int]$_.Exception.Response.StatusCode
        if ($_.ErrorDetails) { $text = [string]$_.ErrorDetails.Message }
        if (-not $text -and $_.Exception.Response.PSObject.Methods['GetResponseStream']) {
            try { $text = (New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream(), [System.Text.Encoding]::UTF8)).ReadToEnd() } catch { $text = '' }
        }
    }
    Start-Sleep -Milliseconds 100
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = $status; Text = $text; Json = $parsed; Error = $null }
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

# Kiểm mã HTTP và (tùy chọn) điều kiện thêm. KHÔNG dùng cho phản hồi có paymentUrl: khi trượt hàm này in thân phản hồi.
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

function Section([string]$Block, [string]$Title) {
    $script:block = $Block
    Write-Host ""; Write-Host "== $Block – $Title" -ForegroundColor Cyan
}

function Add-Crash([string]$What, $ErrorRecord) {
    Add-Result "$What chạy hết không lỗi ngoài dự kiến" 'không có ngoại lệ' "$($ErrorRecord.Exception.GetType().Name): $($ErrorRecord.Exception.Message) (dòng $($ErrorRecord.InvocationInfo.ScriptLineNumber))" $false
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

# Đổi giá trị thời điểm trong JSON (chuỗi ISO-8601 ở PowerShell 5.1, DateTime ở bản mới) sang UTC; rỗng → $null.
function ConvertTo-UtcTime($Value) {
    if ($null -eq $Value -or "$Value" -eq '') { return $null }
    if ($Value -is [DateTime]) { return $Value.ToUniversalTime() }
    $text = ([string]$Value) -replace '(\.\d{7})\d+', '$1'   # .NET đọc tối đa 7 chữ số phần giây
    return [DateTimeOffset]::Parse($text, $fmt, [System.Globalization.DateTimeStyles]::AssumeUniversal).UtcDateTime
}

# Một món còn bán của quán (thực đơn công khai).
function Get-SellableDish([long]$RestaurantId) {
    $menu = Invoke-Api -Method GET -Url "$rsGw/restaurants/$RestaurantId/menu"
    if ($menu.Status -ne 200) { return $null }
    foreach ($group in @($menu.Json.categories)) {
        foreach ($d in @($group.dishes)) { if ($d.available) { return $d } }
    }
    return $null
}

# Xóa giỏ, thêm một món, đặt một đơn mới đúng giá bằng phương thức $Method (COD hoặc VNPAY); trả phản hồi đặt hàng.
function New-Order([string]$Method) {
    Invoke-Api -Method DELETE -Url "$osGw/cart" -Account $customer | Out-Null
    Invoke-Api -Url "$osGw/cart/items" -Body ([ordered]@{ dishId = $dish.id; quantity = 1 }) -Account $customer | Out-Null
    $cart = Invoke-Api -Method GET -Url "$osGw/cart" -Account $customer
    $body = [ordered]@{ paymentMethod = $Method; expectedTotal = [long]$cart.Json.total; recipientName = "Khách Smoke12 $sfx"
        recipientPhone = '090 123 4567'; deliveryStreet = '12 Lý Thường Kiệt'; deliveryWard = 'Phường Hàng Bài'
        deliveryProvince = 'Hà Nội'; deliveryNote = 'Smoke 012' }
    $r = Invoke-Api -Url "$osGw/orders" -Body $body -Account $customer -Headers @{ 'Idempotency-Key' = (New-Key) }
    if ($r.Status -eq 201) { $script:orderIds.Add([long]$r.Json.id) }
    return $r
}

# Đọc payments của đơn, chờ tối đa $Seconds giây khi payment-service chưa nhận OrderCreated (PREPARING). Trả phản hồi cuối.
function Get-PaymentReady([long]$OrderId, [int]$Seconds = 15, $Account = $customer) {
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    do {
        $r = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$OrderId" -Account $Account
        $preparing = ($r.Status -eq 200) -and ($r.Json.paymentStatus -eq 'PREPARING')
        if ($preparing -and $clock.Elapsed.TotalSeconds -lt $Seconds) { Start-Sleep -Milliseconds 1000 } else { break }
    } while ($true)
    return $r
}

# Lấy liên kết thanh toán. KHÔNG lưu và KHÔNG in paymentUrl: chỉ trả các giá trị cần kiểm.
# Trả @{ Status; Amount100; TxnRef; HasHash; Code; Seconds }.
function Get-PaymentLink([long]$OrderId, [int]$Seconds = 15) {
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    $r = $null
    do {
        $r = Invoke-Api -Url "$pyGw/payments/orders/$OrderId/payment-link" -Account $customer
        if ($r.Status -eq 200 -and $r.Json.paymentStatus -eq 'PREPARING' -and $clock.Elapsed.TotalSeconds -lt $Seconds) { Start-Sleep -Milliseconds 1000 } else { break }
    } while ($true)
    $out = @{ Status = $r.Status; Amount100 = $null; TxnRef = $null; HasHash = $false; Code = [string]$r.Json.code; Seconds = $clock.Elapsed.TotalSeconds }
    if ($r.Status -eq 201 -and $null -ne $r.Json.paymentUrl) {
        $url = [string]$r.Json.paymentUrl
        $q = $url.Substring($url.IndexOf('?') + 1)
        foreach ($pair in $q.Split('&')) {
            $kv = $pair.Split('=', 2)
            if ($kv.Count -ne 2) { continue }
            $val = [uri]::UnescapeDataString($kv[1].Replace('+', ' '))
            if ($kv[0] -eq 'vnp_Amount') { $out.Amount100 = $val }
            elseif ($kv[0] -eq 'vnp_TxnRef') { $out.TxnRef = $val }
            elseif ($kv[0] -eq 'vnp_SecureHash') { $out.HasHash = -not [string]::IsNullOrEmpty($val) }
        }
    }
    return $out
}

# Đường Mock của payment-service: POST /payments/orders/{id}/mock-result với { outcome }. Không có paymentUrl trong phản hồi.
function Send-MockResult([long]$OrderId, [string]$Outcome, $Account = $customer) {
    return Invoke-Api -Url "$pyGw/payments/orders/$OrderId/mock-result" -Body ([ordered]@{ outcome = $Outcome }) -Account $Account
}

# ---------------------------------------------------------------------------------------------------------------
# Kịch bản
# ---------------------------------------------------------------------------------------------------------------
try {
    Section 'V0' 'điều kiện: mật khẩu mẫu, Eureka, Gateway, tài khoản'
    if ([string]::IsNullOrEmpty($SeedPassword)) {
        Write-Host 'Thiếu mật khẩu chủ quán mẫu: đặt SEED_PASSWORD hoặc -SeedPassword.' -ForegroundColor Red
        exit 2
    }
    $v0 = @()
    foreach ($app in @('PAYMENT-SERVICE', 'ORDER-SERVICE')) {
        $eu = Invoke-Api -Method GET -Url "$Eureka/eureka/apps/$app" -Headers @{ 'Accept' = 'application/json' }
        $upCount = 0
        if ($eu.Status -eq 200 -and $null -ne $eu.Json) { $upCount = @(@($eu.Json.application.instance) | Where-Object { $_.status -eq 'UP' }).Count }
        Add-Result "$app có mặt và UP trên Eureka" '200, ≥ 1 bản UP' "$($eu.Status), $upCount bản UP" ($upCount -ge 1)
        $v0 += ($upCount -ge 1)
    }
    $health = Invoke-Api -Method GET -Url "$rsGw/restaurants?size=1"
    Add-Result 'Gateway và restaurant-service trả lời' '200' "$($health.Status)" ($health.Status -eq 200)
    $v0 += ($health.Status -eq 200)
    if ($v0 -contains $false) {
        Write-Host 'Điều kiện tiên quyết V0 không đủ. Dừng.' -ForegroundColor Red
        exit 2
    }

    $emailA = "smoke012a$sfx@example.com"
    $emailB = "smoke012b$sfx@example.com"
    $passA = New-Password
    $passB = New-Password
    $regA = Invoke-SecretPost "$idGw/auth/register/customer" ([ordered]@{ fullName = "Smoke12 Khach A $sfx"; email = $emailA; phone = ('09{0}12' -f $sfx); password = $passA })
    Check 'Đăng ký khách thử A' '201' $regA 201
    $regB = Invoke-SecretPost "$idGw/auth/register/customer" ([ordered]@{ fullName = "Smoke12 Khach B $sfx"; email = $emailB; phone = ('09{0}13' -f $sfx); password = $passB })
    Check 'Đăng ký khách thử B (khách khác ở V6, V7)' '201' $regB 201
    $loginA = Login $emailA $passA
    Check 'Đăng nhập khách thử A' '200, có accessToken' $loginA 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    $loginB = Login $emailB $passB
    Check 'Đăng nhập khách thử B' '200, có accessToken' $loginB 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    $customer = @{ Email = $emailA; Id = $regA.Json.id; Token = [string]$loginA.Json.accessToken }
    $other = @{ Email = $emailB; Id = $regB.Json.id; Token = [string]$loginB.Json.accessToken }

    $owner = @{ Email = 'mau.quan01@example.com' }
    $l = Login $owner.Email $SeedPassword
    Check "Đăng nhập $($owner.Email)" '200, có accessToken' $l 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    $owner.Token = [string]$l.Json.accessToken
    $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $owner
    if ($me.Status -eq 200) { $dish = Get-SellableDish ([long]$me.Json.id) }
    if ($null -eq $dish -or -not $customer.Token -or -not $other.Token -or -not $owner.Token) {
        Write-Host 'Điều kiện tiên quyết không đủ (tài khoản, quán hoặc món còn bán của mau.quan01). Dừng.' -ForegroundColor Red
        exit 2
    }

    if ($ExpectNoMock) {
        Section 'V7' 'payment-service ở chế độ vnpay: đường Mock không tồn tại'
        $n = New-Order 'VNPAY'
        Check 'Đặt đơn VNPAY của khách A' '201, PENDING_PAYMENT' $n 201 { param($x) $x.Json.status -eq 'PENDING_PAYMENT' } 'PENDING_PAYMENT'
        if ($n.Status -ne 201) { throw 'Không đặt được đơn; dừng V7.' }
        $orderN = [long]$n.Json.id
        $ready = Get-PaymentReady $orderN
        Add-Result 'payment-service đã nhận đơn (bản ghi thanh toán có mặt)' '200, không PREPARING' "$($ready.Status), $($ready.Json.paymentStatus)" (($ready.Status -eq 200) -and ($ready.Json.paymentStatus -ne 'PREPARING'))
        $mock = Send-MockResult $orderN 'SUCCESS'
        Check 'mock-result của đơn VNPAY thật (chủ đơn)' '404, mã NOT_FOUND (đường không tồn tại)' $mock 404 { param($x) $x.Json.code -eq 'NOT_FOUND' } 'mã NOT_FOUND, không phải PAYMENT_NOT_FOUND'
        $st = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderN" -Account $customer
        Check 'Thanh toán của đơn không đổi sau lời gọi mock-result' '200, PENDING' $st 200 { param($x) $x.Json.paymentStatus -eq 'PENDING' } 'PENDING'
    }
    else {
        Section 'V1' 'đơn VNPAY mới: paymentRemainingSeconds trong (0, hạn] và giảm; đơn COD: null'
        $a = New-Order 'VNPAY'
        Check 'Đặt đơn A (VNPAY)' '201, PENDING_PAYMENT, UNPAID' $a 201 { param($x) ($x.Json.status -eq 'PENDING_PAYMENT') -and ($x.Json.paymentStatus -eq 'UNPAID') -and ($x.Json.paymentMethod -eq 'VNPAY') } 'PENDING_PAYMENT, UNPAID, VNPAY'
        if ($a.Status -ne 201) { throw 'Không đặt được đơn A; dừng các bước sau.' }
        $orderA = [long]$a.Json.id
        $totalA = [long]$a.Json.totalAmount
        $created = ConvertTo-UtcTime $a.Json.createdAt
        $p1 = Get-PaymentReady $orderA
        Check 'GET payments của đơn A' '200, VNPAY, PENDING, có paymentDeadline' $p1 200 { param($x) ($x.Json.method -eq 'VNPAY') -and ($x.Json.paymentStatus -eq 'PENDING') -and [bool]$x.Json.paymentDeadline } 'VNPAY, PENDING, paymentDeadline'
        if ($p1.Status -ne 200 -or $null -eq $p1.Json.paymentRemainingSeconds) {
            Add-Result 'paymentRemainingSeconds có mặt (số) ở đơn A' 'số nguyên' "$($p1.Json.paymentRemainingSeconds)" $false
            throw 'Thiếu paymentRemainingSeconds ở đơn A; dừng các bước sau.'
        }
        $deadline = ConvertTo-UtcTime $p1.Json.paymentDeadline
        $window = [Math]::Ceiling(($deadline - $created).TotalSeconds)
        $r1 = [long]$p1.Json.paymentRemainingSeconds
        Add-Result 'paymentRemainingSeconds ở (0, hạn]' "0 < giá trị ≤ $window" "$r1" (($r1 -gt 0) -and ($r1 -le $window))
        Start-Sleep -Seconds 3
        $p2 = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderA" -Account $customer
        $r2 = if ($p2.Status -eq 200 -and $null -ne $p2.Json.paymentRemainingSeconds) { [long]$p2.Json.paymentRemainingSeconds } else { -1 }
        Add-Result 'paymentRemainingSeconds giảm theo thời gian (sau 3 giây)' "giảm 2 đến 6 giây (từ $r1)" "$r2" (($r2 -ge 0) -and (($r1 - $r2) -ge 2) -and (($r1 - $r2) -le 6))
        $measures.Add(("Đơn A: id {0}, mã {1}, tổng {2} đồng; hạn thanh toán {3} giây; còn {4} rồi {5} giây" -f $orderA, $a.Json.orderCode, $totalA, $window, $r1, $r2))

        $c = New-Order 'COD'
        Check 'Đặt đơn COD (đối chứng)' '201, PENDING_CONFIRMATION' $c 201 { param($x) $x.Json.status -eq 'PENDING_CONFIRMATION' } 'PENDING_CONFIRMATION'
        if ($c.Status -eq 201) {
            $pc = Get-PaymentReady ([long]$c.Json.id)
            $hasField = ($null -ne $pc.Json) -and (@($pc.Json.PSObject.Properties.Name) -contains 'paymentRemainingSeconds')
            Add-Result 'Đơn COD: paymentRemainingSeconds có trường và bằng null' '200, COD, trường có mặt, null' "$($pc.Status), $($pc.Json.method), trường $(if ($hasField) { 'có' } else { 'không' }), giá trị $(if ($null -eq $pc.Json.paymentRemainingSeconds) { 'null' } else { $pc.Json.paymentRemainingSeconds })" (($pc.Status -eq 200) -and ($pc.Json.method -eq 'COD') -and $hasField -and ($null -eq $pc.Json.paymentRemainingSeconds))
        }

        Section 'V2' 'POST payment-link của đơn A (không in liên kết)'
        $link = Get-PaymentLink $orderA
        $okLink = ($link.Status -eq 201) -and ($link.Amount100 -eq [string]($totalA * 100)) -and $link.HasHash -and (-not [string]::IsNullOrEmpty($link.TxnRef))
        Add-Result 'Lấy liên kết' "201, vnp_Amount = $($totalA * 100), có vnp_SecureHash" "$($link.Status), vnp_Amount $($link.Amount100), hash $(if ($link.HasHash) { 'có' } else { 'không' })$(if ($link.Code) { ', mã ' + $link.Code })" $okLink
        if (-not $okLink) { throw 'Không có liên kết hợp lệ cho đơn A; dừng các bước sau.' }

        Section 'V3' 'mock-result SUCCESS → đơn PENDING_CONFIRMATION, payments PAID'
        $m1 = Send-MockResult $orderA 'SUCCESS'
        Check 'mock-result SUCCESS' '200, outcome SUCCESS, ipnRspCode 00' $m1 200 { param($x) ($x.Json.outcome -eq 'SUCCESS') -and ($x.Json.ipnRspCode -eq '00') } 'SUCCESS, 00'
        $script:orderState = ''
        $w = Wait-Until 10 {
            $o = Invoke-Api -Method GET -Url "$osGw/orders/$orderA" -Account $customer
            $script:orderState = "$($o.Json.status)/$($o.Json.paymentStatus)"
            ($o.Json.status -eq 'PENDING_CONFIRMATION') -and ($o.Json.paymentStatus -eq 'PAID')
        }
        Add-Result 'Đơn A sang PENDING_CONFIRMATION, PAID trong 10 giây' 'PENDING_CONFIRMATION/PAID, ≤ 10 giây' ("{0}, {1:0.0} giây" -f $script:orderState, $w.Seconds) $w.Ok
        $measures.Add(("V3: mock-result → đơn PENDING_CONFIRMATION sau {0:0.0} giây" -f $w.Seconds))
        $st = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderA" -Account $customer
        Check 'payments sau mock-result' '200, PAID, có paidAt, paymentRemainingSeconds null' $st 200 { param($x) ($x.Json.paymentStatus -eq 'PAID') -and [bool]$x.Json.paidAt -and ($null -eq $x.Json.paymentRemainingSeconds) } 'PAID, paidAt, remaining null'

        Section 'V4' 'mock-result lần hai → 409 PAYMENT_NOT_PENDING'
        $m2 = Send-MockResult $orderA 'SUCCESS'
        Check 'mock-result lần hai' '409, PAYMENT_NOT_PENDING' $m2 409 { param($x) $x.Json.code -eq 'PAYMENT_NOT_PENDING' } 'PAYMENT_NOT_PENDING'

        Section 'V5' 'đơn B: mock-result FAILED → CANCELLED, PAYMENT_FAILED'
        $b = New-Order 'VNPAY'
        Check 'Đặt đơn B (VNPAY)' '201, PENDING_PAYMENT' $b 201 { param($x) $x.Json.status -eq 'PENDING_PAYMENT' } 'PENDING_PAYMENT'
        if ($b.Status -ne 201) { throw 'Không đặt được đơn B; dừng các bước sau.' }
        $orderB = [long]$b.Json.id
        $linkB = Get-PaymentLink $orderB
        Add-Result 'Lấy liên kết cho đơn B' '201' "$($linkB.Status)" (($linkB.Status -eq 201) -and (-not [string]::IsNullOrEmpty($linkB.TxnRef)))
        if ($linkB.Status -ne 201) { throw 'Không có liên kết cho đơn B; dừng các bước sau.' }
        $mf = Send-MockResult $orderB 'FAILED'
        Check 'mock-result FAILED' '200, outcome FAILED, ipnRspCode 00' $mf 200 { param($x) ($x.Json.outcome -eq 'FAILED') -and ($x.Json.ipnRspCode -eq '00') } 'FAILED, 00'
        $script:orderState = ''
        $w = Wait-Until 10 {
            $o = Invoke-Api -Method GET -Url "$osGw/orders/$orderB" -Account $customer
            $script:orderState = "$($o.Json.status)/$($o.Json.cancelReason)"
            ($o.Json.status -eq 'CANCELLED') -and ($o.Json.cancelReason -eq 'PAYMENT_FAILED')
        }
        Add-Result 'Đơn B sang CANCELLED, lý do PAYMENT_FAILED trong 10 giây' 'CANCELLED/PAYMENT_FAILED, ≤ 10 giây' ("{0}, {1:0.0} giây" -f $script:orderState, $w.Seconds) $w.Ok
        $stB = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderB" -Account $customer
        Check 'payments của đơn B' '200, FAILED, paymentRemainingSeconds null' $stB 200 { param($x) ($x.Json.paymentStatus -eq 'FAILED') -and ($null -eq $x.Json.paymentRemainingSeconds) } 'FAILED, remaining null'

        Section 'V6' 'khách khác không thấy thanh toán của đơn A'
        $o1 = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderA" -Account $other
        Check 'Khách B đọc payments của đơn A' '404, PAYMENT_NOT_FOUND' $o1 404 { param($x) $x.Json.code -eq 'PAYMENT_NOT_FOUND' } 'PAYMENT_NOT_FOUND'
        $o2 = Send-MockResult $orderA 'SUCCESS' $other
        Check 'Khách B gọi mock-result của đơn A' '404, PAYMENT_NOT_FOUND' $o2 404 { param($x) $x.Json.code -eq 'PAYMENT_NOT_FOUND' } 'PAYMENT_NOT_FOUND'
        Write-Host '  [bỏ qua] V7 đường Mock không tồn tại (cần payment-service chạy vnpay và công tắc -ExpectNoMock)' -ForegroundColor Yellow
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
    Write-Host "Bước trượt:" -ForegroundColor Red
    foreach ($x in $failed) { Write-Host ("  [{0}] {1} | mong đợi: {2} | thực tế: {3}" -f $x.Block, $x.Scenario, $x.Expected, $x.Actual) -ForegroundColor Red }
}
Write-Host "Số đo và ghi nhận:" -ForegroundColor Cyan
$measures | ForEach-Object { Write-Host "  $_" }
if ($null -ne $customer -and $script:orderIds.Count -gt 0) {
    $ids = $script:orderIds -join ', '
    Write-Host "Dữ liệu thử giữ lại: khách $($customer.Email) (id $($customer.Id)); đơn $ids" -ForegroundColor Cyan
    Write-Host 'Lệnh xóa riêng đơn của khách thử (KHÔNG tự chạy; order_items và order_status_history xóa theo ON DELETE CASCADE):' -ForegroundColor Cyan
    Write-Host ("  docker compose exec -T postgres psql -U order_svc -d order_db -c `"DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ({0}); DELETE FROM orders WHERE customer_id = {1} AND id IN ({2});`"" -f (($script:orderIds | ForEach-Object { "'$_'" }) -join ','), $customer.Id, ($script:orderIds -join ','))
    Write-Host '  Tài khoản khách thử và bản ghi payments của họ: dọn bằng scripts/clean-test-data.ps1 (mẫu smoke*@example.com).'
}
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
