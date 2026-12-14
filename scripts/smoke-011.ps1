<#
.SYNOPSIS
  Chạy tự động phần P1 và P2 của specs/011-vnpay-hoan-tien-qua-han/quickstart.md mục 4 (bước V0–V8) qua Gateway thật (T078, T098).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, kafka, discovery-server); api-gateway (cổng 8080),
  identity-service, restaurant-service, order-service bản 011 và payment-service bản 011 đang chạy và đã đăng ký Eureka;
  dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (chủ quán mau.quan01); payment-service chạy với CÙNG
  VNPAY_HASH_SECRET như biến môi trường của phiên này và PAYMENT_PROVIDER=mock (V6, V7 hoàn tiền bằng Mock). Script KHÔNG tự khởi động service, KHÔNG nạp hay xóa dữ liệu,
  KHÔNG dừng hạ tầng.

  Khóa ký IPN: CHỈ đọc từ biến môi trường VNPAY_HASH_SECRET (không có tham số, không có giá trị mặc định, KHÔNG in ra,
  không đưa vào dòng lệnh nào); thiếu thì thoát mã 2. Script tự ký IPN bằng HMAC-SHA512 cùng thuật toán D148 (tham số
  vnp_ bỏ giá trị rỗng, sắp tăng dần theo tên, mã hóa tên và giá trị, nối tên=giá trị bằng &). Liên kết thanh toán
  (paymentUrl) cũng KHÔNG được in; chỉ đọc vnp_Amount, vnp_TxnRef và sự có mặt của vnp_SecureHash.

  Các bước:
    - V0 điều kiện: khóa có đặt; Eureka thấy payment-service và order-service UP; Gateway trả lời; với -CheckDb thêm:
      payment_db có bảng payment_transactions và topic payment-events tồn tại.
    - V1 khách thử đặt đơn A (VNPAY) → PENDING_PAYMENT, UNPAID.
    - V2 lấy liên kết: 201 (chờ tối đa 15 giây nếu payment-service chưa nhận OrderCreated: PREPARING), vnp_Amount =
      tổng × 100, có vnp_SecureHash; đọc trạng thái PENDING; lần hai ra giao dịch mới (vnp_TxnRef khác).
    - V3 IPN thành công (00/00) → RspCode 00; trong 10 giây đơn PENDING_CONFIRMATION, PAID, có confirmDeadline; với
      -CheckDb: đúng một giao dịch SUCCESS, đúng một dòng outbox PaymentCompleted SENT.
    - V4 gọi lại → 02; chữ ký sai → 97; sai số tiền → 04; mã giao dịch lạ → 01; mỗi lần đúng một dòng
      vnpay_ipn_logs (với -CheckDb), dữ liệu không đổi.
    - V5 đơn B: IPN thất bại → 00, đơn CANCELLED lý do PAYMENT_FAILED.
    - V6 đơn D đã trả bị quán từ chối → hoàn SUCCESS, đơn CANCELLED/REFUNDED; với -CheckDb: đúng một lệnh hoàn.
    - V7 đơn E khách hủy ở PENDING_PAYMENT rồi IPN thành công tới muộn → 00, hoàn LATE_PAYMENT, không PaymentCompleted.
    - V8 đơn COD đi hết vòng đời → PAID; với -CheckDb: payments PAID có paid_at, không có lệnh hoàn.
  Phần P3 (V9, -Expiry) thêm ở Phase sau.

  - Email khách thử có hậu tố ngẫu nhiên, khớp mẫu smoke*@example.com nên scripts/clean-test-data.ps1 dọn được tài
    khoản. Mật khẩu sinh ngẫu nhiên, không in ra.
  - Mọi thay đổi dữ liệu đi qua API và IPN. Database chỉ ĐỌC và chỉ khi có -CheckDb. Đơn của khách thử được GIỮ LẠI;
    cuối script in lệnh SQL để xóa riêng các đơn đó (không tự chạy).
  - Thoát với mã 0 nếu mọi bước đạt, 1 nếu có bước không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER Eureka
  Địa chỉ discovery-server. Mặc định http://localhost:8761.

.PARAMETER SeedPassword
  Mật khẩu của chủ quán mẫu (như scripts/seed-sample-data.ps1). Mặc định biến môi trường SEED_PASSWORD. Không in ra.

.PARAMETER CheckDb
  Mặc định TẮT. Bật thì đọc payment_db (docker compose exec postgres psql, CHỈ ĐỌC) và kiểm topic payment-events.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả dạng Markdown vào tệp này.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$Eureka = 'http://localhost:8761',
    [string]$SeedPassword = $env:SEED_PASSWORD,
    [switch]$CheckDb,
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
$topic = 'payment-events'
$kafkaBin = '/opt/kafka/bin'
$kafkaBootstrap = 'localhost:19092'   # listener nội bộ, gọi từ trong container kafka
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-011-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

# Khóa chỉ từ biến môi trường; không in, không ghi tệp, không đưa vào dòng lệnh.
$hashKey = $env:VNPAY_HASH_SECRET
$tmnCode = if ([string]::IsNullOrEmpty($env:VNPAY_TMN_CODE)) { 'MOCK0001' } else { $env:VNPAY_TMN_CODE }

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:block = 'V0'
$script:orderIds = New-Object System.Collections.Generic.List[long]
$customer = $null

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu smoke-010.ps1)
# ---------------------------------------------------------------------------------------------------------------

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
        return @{ Status = 0; Text = ''; Json = $null; Headers = @{}; Error = "curl.exe thoát mã $LASTEXITCODE khi gọi $Method" }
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
# KHÔNG dùng cho phản hồi có paymentUrl: khi trượt hàm này in thân phản hồi.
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

# SQL chỉ dùng dấu nháy đơn và chữ ASCII. CHỈ ĐỌC. Người dùng database của từng service (database/postgres-init).
function Invoke-Db([string]$User, [string]$Db, [string]$Sql) {
    $out = & docker compose exec -T postgres psql -U $User -d $Db -t -A -F '|' -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi ($Db): $Sql" }
    return (($out | Out-String).Trim())
}
function Invoke-PaymentDb([string]$Sql) { return Invoke-Db 'payment_svc' 'payment_db' $Sql }

# Lệnh trong container kafka. Công cụ Kafka ghi thông báo ra stderr; trong PowerShell 5.1 với
# $ErrorActionPreference = 'Stop' stderr của lệnh ngoài thành lỗi dừng script, nên hạ mức trong hàm.
function Invoke-Kafka([string[]]$KafkaArgs) {
    $ErrorActionPreference = 'Continue'
    $out = & docker compose exec -T kafka @KafkaArgs 2>$null
    return @{ Exit = $LASTEXITCODE; Lines = @($out | ForEach-Object { [string]$_ }) }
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

# Thêm món rồi đặt một đơn mới đúng giá bằng phương thức $Method (COD hoặc VNPAY); trả phản hồi đặt hàng.
function New-Order([string]$Method) {
    Invoke-Api -Url "$osGw/cart/items" -Body ([ordered]@{ dishId = $dish.id; quantity = 1 }) -Account $customer | Out-Null
    $cart = Invoke-Api -Method GET -Url "$osGw/cart" -Account $customer
    $body = [ordered]@{ paymentMethod = $Method; expectedTotal = [long]$cart.Json.total; recipientName = "Khách Smoke11 $sfx"
        recipientPhone = '090 123 4567'; deliveryStreet = '12 Lý Thường Kiệt'; deliveryWard = 'Phường Hàng Bài'
        deliveryProvince = 'Hà Nội'; deliveryNote = 'Smoke 011' }
    $r = Invoke-Api -Url "$osGw/orders" -Body $body -Account $customer -Headers @{ 'Idempotency-Key' = (New-Key) }
    if ($r.Status -eq 201) { $script:orderIds.Add([long]$r.Json.id) }
    return $r
}

# ---------------------------------------------------------------------------------------------------------------
# Ký và gọi IPN (cùng thuật toán D148 của VnpaySigner)
# ---------------------------------------------------------------------------------------------------------------

# Mã hóa như java.net.URLEncoder: chữ, số và . - * _ giữ nguyên; khoảng trắng thành +; còn lại %XX (UTF-8, hoa).
function ConvertTo-VnpEncoded([string]$Text) {
    $sb = New-Object System.Text.StringBuilder
    foreach ($b in [System.Text.Encoding]::UTF8.GetBytes($Text)) {
        if (($b -ge 48 -and $b -le 57) -or ($b -ge 65 -and $b -le 90) -or ($b -ge 97 -and $b -le 122) -or $b -eq 46 -or $b -eq 45 -or $b -eq 42 -or $b -eq 95) {
            [void]$sb.Append([char]$b)
        }
        elseif ($b -eq 32) { [void]$sb.Append('+') }
        else { [void]$sb.Append('%' + $b.ToString('X2')) }
    }
    return $sb.ToString()
}

# Chuỗi truy vấn đã sắp và mã hóa (không có vnp_SecureHash), bỏ giá trị rỗng.
function Get-VnpQuery([hashtable]$Params) {
    $names = @($Params.Keys | Where-Object { $_ -ne 'vnp_SecureHash' -and $_ -ne 'vnp_SecureHashType' -and -not [string]::IsNullOrEmpty([string]$Params[$_]) } | ForEach-Object { [string]$_ })
    [Array]::Sort($names, [StringComparer]::Ordinal)
    return (($names | ForEach-Object { (ConvertTo-VnpEncoded $_) + '=' + (ConvertTo-VnpEncoded ([string]$Params[$_])) }) -join '&')
}

# HMAC-SHA512 hex chữ thường của chuỗi, khóa lấy từ $hashKey (không in).
function Get-VnpSignature([string]$Data) {
    $hmac = New-Object System.Security.Cryptography.HMACSHA512 -ArgumentList (, [System.Text.Encoding]::UTF8.GetBytes($hashKey))
    try {
        $bytes = $hmac.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($Data))
        return (($bytes | ForEach-Object { $_.ToString('x2') }) -join '')
    }
    finally { $hmac.Dispose() }
}

# Gọi IPN qua Gateway; -Tamper đổi một tham số SAU khi ký (chữ ký sai). Trả phản hồi của Invoke-Api.
function Send-Ipn([hashtable]$Params, [switch]$Tamper) {
    $query = Get-VnpQuery $Params
    $signature = Get-VnpSignature $query
    if ($Tamper) {
        $changed = $Params.Clone()
        $changed['vnp_ResponseCode'] = '24'
        $query = Get-VnpQuery $changed
    }
    return Invoke-Api -Method GET -Url ("$pyGw/vnpay/ipn?" + $query + '&vnp_SecureHash=' + $signature)
}

# Tham số IPN của một giao dịch: thành công (00/00) hoặc thất bại (24/02, khách hủy ở cổng).
function New-IpnParams([string]$TxnRef, [long]$Total, [bool]$Success) {
    $vn = [System.TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([DateTime]::UtcNow, 'SE Asia Standard Time')
    return @{
        vnp_TmnCode           = $tmnCode
        vnp_Amount            = [string]($Total * 100)
        vnp_BankCode          = 'NCB'
        vnp_BankTranNo        = 'VNP' + (Get-Random -Minimum 10000000 -Maximum 99999999)
        vnp_CardType          = 'ATM'
        vnp_OrderInfo         = 'Thanh toan don hang smoke011'
        vnp_PayDate           = $vn.ToString('yyyyMMddHHmmss', $fmt)
        vnp_ResponseCode      = $(if ($Success) { '00' } else { '24' })
        vnp_TransactionNo     = [string](Get-Random -Minimum 10000000 -Maximum 99999999)
        vnp_TransactionStatus = $(if ($Success) { '00' } else { '02' })
        vnp_TxnRef            = $TxnRef
    }
}

# Lấy liên kết thanh toán, chờ tối đa $Seconds giây khi payment-service chưa nhận OrderCreated (PREPARING).
# KHÔNG lưu và KHÔNG in paymentUrl: chỉ trả các giá trị cần kiểm. Trả @{ Status; Amount100; TxnRef; HasHash; Code; Seconds }.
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

# Sau khi đơn VNPAY đã hủy và có tiền: chờ hoàn xong rồi kiểm đơn (status giữ CANCELLED) và trạng thái thanh toán;
# với -CheckDb thêm đúng một lệnh hoàn SUCCESS đủ tiền và đúng $Completed sự kiện PaymentCompleted.
function Test-Refunded([string]$Name, [long]$OrderId, [long]$Total, [string]$Reason, [int]$Completed) {
    $script:orderState = ''
    $w = Wait-Until 20 {
        $o = Invoke-Api -Method GET -Url "$osGw/orders/$OrderId" -Account $customer
        $script:orderState = "$($o.Json.status)/$($o.Json.paymentStatus)"
        ($o.Json.status -eq 'CANCELLED') -and ($o.Json.paymentStatus -eq 'REFUNDED')
    }
    Add-Result "Đơn $Name đã hoàn tiền, status vẫn CANCELLED (SC-004)" 'CANCELLED/REFUNDED, ≤ 20 giây' ("{0}, {1:0.0} giây" -f $script:orderState, $w.Seconds) $w.Ok
    $st = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$OrderId" -Account $customer
    Check "Trạng thái thanh toán của đơn $Name" '200, REFUNDED' $st 200 { param($x) $x.Json.paymentStatus -eq 'REFUNDED' } 'REFUNDED'
    if ($CheckDb) {
        $byOrder = "payment_id = (select id from payments where order_id = $OrderId)"
        $refund = Invoke-PaymentDb "select count(*) || ':' || coalesce(string_agg(reason || '/' || status || '/' || amount, ','), '') from refunds where $byOrder"
        $expected = "1:$Reason/SUCCESS/$Total"
        Add-Result "Đơn ${Name}: đúng một lệnh hoàn SUCCESS đủ tiền" $expected $refund ($refund -eq $expected)
        $script:outboxState = ''
        $w = Wait-Until 10 {
            $script:outboxState = Invoke-PaymentDb "select count(*) filter (where event_type = 'PaymentRefunded' and status = 'SENT') || ':' || count(*) filter (where event_type = 'PaymentCompleted') from outbox_events where aggregate_type = 'Payment' and aggregate_id = '$OrderId'"
            $script:outboxState -eq "1:$Completed"
        }
        Add-Result "Đơn ${Name}: một PaymentRefunded SENT, $Completed PaymentCompleted" "1:$Completed" $script:outboxState $w.Ok
    }
}

# ---------------------------------------------------------------------------------------------------------------
# Kịch bản
# ---------------------------------------------------------------------------------------------------------------
try {
    Section 'V0' 'điều kiện: khóa, Eureka, Gateway (và payment_db, topic khi có -CheckDb)'
    if ([string]::IsNullOrEmpty($hashKey)) {
        Write-Host 'Thiếu khóa ký: đặt biến môi trường VNPAY_HASH_SECRET (cùng giá trị payment-service đang dùng). Không in giá trị.' -ForegroundColor Red
        exit 2
    }
    if ([string]::IsNullOrEmpty($SeedPassword)) {
        Write-Host 'Thiếu mật khẩu chủ quán mẫu: đặt SEED_PASSWORD hoặc -SeedPassword.' -ForegroundColor Red
        exit 2
    }
    Add-Result 'VNPAY_HASH_SECRET có đặt (không in giá trị)' 'có' 'có' $true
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
    if ($CheckDb) {
        $hasTable = ''
        try { $hasTable = Invoke-PaymentDb "select to_regclass('public.payment_transactions') is not null" } catch { $hasTable = "lỗi: $($_.Exception.Message)" }
        Add-Result 'payment_db có bảng payment_transactions' 't' $hasTable ($hasTable -eq 't')
        $v0 += ($hasTable -eq 't')
        $topics = Invoke-Kafka @("$kafkaBin/kafka-topics.sh", '--bootstrap-server', $kafkaBootstrap, '--list')
        $hasTopic = ($topics.Exit -eq 0) -and ($topics.Lines -contains $topic)
        Add-Result "Topic $topic tồn tại" 'có' $(if ($hasTopic) { 'có' } else { "không (thoát $($topics.Exit))" }) $hasTopic
        $v0 += $hasTopic
    }
    else {
        Write-Host '  [bỏ qua] kiểm payment_db và topic payment-events (không có -CheckDb)' -ForegroundColor Yellow
    }
    if ($v0 -contains $false) {
        Write-Host 'Điều kiện tiên quyết V0 không đủ. Dừng.' -ForegroundColor Red
        exit 2
    }

    $email = "smoke011$sfx@example.com"
    $secret = New-Password
    $reg = Invoke-Api -Url "$idGw/auth/register/customer" -Body ([ordered]@{ fullName = "Smoke11 Khach $sfx"; email = $email; phone = ('09{0}11' -f $sfx); password = $secret })
    Check 'Đăng ký khách thử' '201' $reg 201
    $login = Login $email $secret
    Check 'Đăng nhập khách thử' '200, có accessToken' $login 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    $customer = @{ Email = $email; Id = $reg.Json.id; Token = [string]$login.Json.accessToken }

    $owner = @{ Email = 'mau.quan01@example.com' }
    $l = Login $owner.Email $SeedPassword
    Check "Đăng nhập $($owner.Email)" '200, có accessToken' $l 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    $owner.Token = [string]$l.Json.accessToken
    $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $owner
    $dish = $null
    if ($me.Status -eq 200) { $dish = Get-SellableDish ([long]$me.Json.id) }
    if ($null -eq $dish -or -not $customer.Token -or -not $owner.Token) {
        Write-Host 'Điều kiện tiên quyết không đủ (tài khoản, quán hoặc món còn bán của mau.quan01). Dừng.' -ForegroundColor Red
        exit 2
    }

    Section 'V1' 'đặt đơn A (VNPAY)'
    $a = New-Order 'VNPAY'
    Check 'Đặt đơn A (VNPAY)' '201, PENDING_PAYMENT, UNPAID' $a 201 { param($x) ($x.Json.status -eq 'PENDING_PAYMENT') -and ($x.Json.paymentStatus -eq 'UNPAID') -and ($x.Json.paymentMethod -eq 'VNPAY') } 'PENDING_PAYMENT, UNPAID, VNPAY'
    if ($a.Status -ne 201) { throw 'Không đặt được đơn A; dừng các bước sau.' }
    $orderA = [long]$a.Json.id
    $totalA = [long]$a.Json.totalAmount
    $measures.Add(("Đơn A: id {0}, mã {1}, tổng {2} đồng" -f $orderA, $a.Json.orderCode, $totalA))

    Section 'V2' 'lấy liên kết thanh toán (không in URL)'
    $link1 = Get-PaymentLink $orderA
    $okLink1 = ($link1.Status -eq 201) -and ($link1.Amount100 -eq [string]($totalA * 100)) -and $link1.HasHash -and (-not [string]::IsNullOrEmpty($link1.TxnRef))
    Add-Result 'Lấy liên kết lần 1' "201, vnp_Amount = $($totalA * 100), có vnp_SecureHash" "$($link1.Status), vnp_Amount $($link1.Amount100), hash $(if ($link1.HasHash) { 'có' } else { 'không' })$(if ($link1.Code) { ', mã ' + $link1.Code })" $okLink1
    $measures.Add(("V2: liên kết lần 1 sau {0:0.0} giây" -f $link1.Seconds))
    if (-not $okLink1) { throw 'Không có liên kết hợp lệ cho đơn A; dừng các bước sau.' }
    $st = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderA" -Account $customer
    Check 'Đọc trạng thái thanh toán' '200, PENDING, amount = tổng, VNPAY' $st 200 { param($x) ($x.Json.paymentStatus -eq 'PENDING') -and ([long]$x.Json.amount -eq $totalA) -and ($x.Json.method -eq 'VNPAY') } 'PENDING, amount, VNPAY'
    $link2 = Get-PaymentLink $orderA
    $okLink2 = ($link2.Status -eq 201) -and (-not [string]::IsNullOrEmpty($link2.TxnRef)) -and ($link2.TxnRef -ne $link1.TxnRef)
    Add-Result 'Lấy liên kết lần 2 ra giao dịch mới' '201, vnp_TxnRef khác lần 1' "$($link2.Status), $(if ($okLink2) { 'khác' } else { 'giống hoặc thiếu' })" $okLink2
    if (-not $okLink2) { throw 'Không có giao dịch thứ hai; dừng các bước sau.' }
    if ($CheckDb) {
        $txnCount = Invoke-PaymentDb "select count(*) || ':' || count(*) filter (where status = 'PENDING') from payment_transactions where payment_id = (select id from payments where order_id = $orderA)"
        Add-Result 'payment_transactions của đơn A: 2 giao dịch, cả hai PENDING' '2:2' $txnCount ($txnCount -eq '2:2')
        $logMax = [long](Invoke-PaymentDb 'select coalesce(max(id), 0) from vnpay_ipn_logs')
    }

    Section 'V3' 'IPN thành công (00/00)'
    $ipnA = New-IpnParams $link2.TxnRef $totalA $true
    $ipn1 = Send-Ipn $ipnA
    Check 'IPN thành công cho giao dịch thứ hai' '200, RspCode 00' $ipn1 200 { param($x) $x.Json.RspCode -eq '00' } 'RspCode 00'
    $script:orderState = ''
    $w = Wait-Until 10 {
        $o = Invoke-Api -Method GET -Url "$osGw/orders/$orderA" -Account $customer
        $script:orderState = "$($o.Json.status)/$($o.Json.paymentStatus)/$(if ($o.Json.confirmDeadline) { 'có hạn' } else { 'không hạn' })"
        ($o.Json.status -eq 'PENDING_CONFIRMATION') -and ($o.Json.paymentStatus -eq 'PAID') -and [bool]$o.Json.confirmDeadline
    }
    Add-Result 'Đơn A sang PENDING_CONFIRMATION, PAID, có confirmDeadline trong 10 giây (SC-001)' 'PENDING_CONFIRMATION/PAID/có hạn, ≤ 10 giây' ("{0}, {1:0.0} giây" -f $script:orderState, $w.Seconds) $w.Ok
    $measures.Add(("V3: IPN → đơn PENDING_CONFIRMATION sau {0:0.0} giây" -f $w.Seconds))
    $st = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderA" -Account $customer
    Check 'Đọc trạng thái thanh toán sau IPN' '200, PAID, có paidAt' $st 200 { param($x) ($x.Json.paymentStatus -eq 'PAID') -and [bool]$x.Json.paidAt } 'PAID, paidAt'
    if ($CheckDb) {
        $succ = Invoke-PaymentDb "select count(*) filter (where status = 'SUCCESS') || ':' || count(*) filter (where status = 'PENDING') from payment_transactions where payment_id = (select id from payments where order_id = $orderA)"
        Add-Result 'Đơn A: đúng một giao dịch SUCCESS' '1:1 (SUCCESS:PENDING)' $succ ($succ -eq '1:1')
        $script:outboxState = ''
        $w = Wait-Until 10 {
            $script:outboxState = Invoke-PaymentDb "select count(*) || ':' || count(*) filter (where status = 'SENT') from outbox_events where aggregate_type = 'Payment' and aggregate_id = '$orderA' and event_type = 'PaymentCompleted'"
            $script:outboxState -eq '1:1'
        }
        Add-Result 'Đúng một dòng outbox PaymentCompleted của đơn A, SENT' '1:1 (tổng:SENT)' ("{0}, {1:0.0} giây" -f $script:outboxState, $w.Seconds) $w.Ok
    }

    Section 'V4' 'IPN lặp và sai'
    $ipnRepeat = Send-Ipn $ipnA
    Check 'IPN lặp cùng giao dịch' '200, RspCode 02' $ipnRepeat 200 { param($x) $x.Json.RspCode -eq '02' } 'RspCode 02'
    $ipnBadSig = Send-Ipn $ipnA -Tamper
    Check 'IPN chữ ký sai' '200, RspCode 97' $ipnBadSig 200 { param($x) $x.Json.RspCode -eq '97' } 'RspCode 97'
    $wrongAmount = New-IpnParams $link2.TxnRef $totalA $true
    $wrongAmount['vnp_Amount'] = [string](($totalA + 1) * 100)
    $ipnBadAmount = Send-Ipn $wrongAmount
    Check 'IPN sai số tiền (ký đúng)' '200, RspCode 04' $ipnBadAmount 200 { param($x) $x.Json.RspCode -eq '04' } 'RspCode 04'
    $ipnUnknown = Send-Ipn (New-IpnParams ('NOSUCHREF' + $sfx) $totalA $true)
    Check 'IPN mã giao dịch lạ (ký đúng)' '200, RspCode 01' $ipnUnknown 200 { param($x) $x.Json.RspCode -eq '01' } 'RspCode 01'
    $o = Invoke-Api -Method GET -Url "$osGw/orders/$orderA" -Account $customer
    Check 'Đơn A không đổi sau các IPN lặp và sai' '200, PENDING_CONFIRMATION, PAID' $o 200 { param($x) ($x.Json.status -eq 'PENDING_CONFIRMATION') -and ($x.Json.paymentStatus -eq 'PAID') } 'PENDING_CONFIRMATION, PAID'
    if ($CheckDb) {
        $logs = Invoke-PaymentDb "select count(*) || ':' || coalesce(string_agg(rsp_code, ',' order by rsp_code), '') from vnpay_ipn_logs where id > $logMax"
        Add-Result 'Mỗi lần gọi IPN (V3 và V4) đúng một dòng vnpay_ipn_logs' '5:00,01,02,04,97' $logs ($logs -eq '5:00,01,02,04,97')
        $succ = Invoke-PaymentDb "select count(*) filter (where status = 'SUCCESS') from payment_transactions where payment_id = (select id from payments where order_id = $orderA)"
        Add-Result 'Dữ liệu không đổi: vẫn một giao dịch SUCCESS' '1' $succ ($succ -eq '1')
    }

    Section 'V5' 'IPN thất bại hủy đơn B'
    $b = New-Order 'VNPAY'
    Check 'Đặt đơn B (VNPAY)' '201, PENDING_PAYMENT' $b 201 { param($x) $x.Json.status -eq 'PENDING_PAYMENT' } 'PENDING_PAYMENT'
    if ($b.Status -ne 201) { throw 'Không đặt được đơn B; dừng các bước sau.' }
    $orderB = [long]$b.Json.id
    $totalB = [long]$b.Json.totalAmount
    $linkB = Get-PaymentLink $orderB
    $okLinkB = ($linkB.Status -eq 201) -and (-not [string]::IsNullOrEmpty($linkB.TxnRef))
    Add-Result 'Lấy liên kết cho đơn B' '201' "$($linkB.Status)" $okLinkB
    if (-not $okLinkB) { throw 'Không có liên kết cho đơn B; dừng các bước sau.' }
    $ipnFail = Send-Ipn (New-IpnParams $linkB.TxnRef $totalB $false)
    Check 'IPN thất bại (24/02)' '200, RspCode 00' $ipnFail 200 { param($x) $x.Json.RspCode -eq '00' } 'RspCode 00'
    $script:orderState = ''
    $w = Wait-Until 10 {
        $o = Invoke-Api -Method GET -Url "$osGw/orders/$orderB" -Account $customer
        $script:orderState = "$($o.Json.status)/$($o.Json.cancelReason)"
        ($o.Json.status -eq 'CANCELLED') -and ($o.Json.cancelReason -eq 'PAYMENT_FAILED')
    }
    Add-Result 'Đơn B sang CANCELLED, lý do PAYMENT_FAILED trong 10 giây' 'CANCELLED/PAYMENT_FAILED, ≤ 10 giây' ("{0}, {1:0.0} giây" -f $script:orderState, $w.Seconds) $w.Ok
    $st = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderB" -Account $customer
    Check 'Trạng thái thanh toán của đơn B' '200, FAILED' $st 200 { param($x) $x.Json.paymentStatus -eq 'FAILED' } 'FAILED'

    Section 'V6' 'quán từ chối đơn đã trả → hoàn tiền'
    $d = New-Order 'VNPAY'
    Check 'Đặt đơn D (VNPAY)' '201, PENDING_PAYMENT' $d 201 { param($x) $x.Json.status -eq 'PENDING_PAYMENT' } 'PENDING_PAYMENT'
    if ($d.Status -ne 201) { throw 'Không đặt được đơn D; dừng các bước sau.' }
    $orderD = [long]$d.Json.id
    $totalD = [long]$d.Json.totalAmount
    $linkD = Get-PaymentLink $orderD
    $okLinkD = ($linkD.Status -eq 201) -and (-not [string]::IsNullOrEmpty($linkD.TxnRef))
    Add-Result 'Lấy liên kết cho đơn D' '201' "$($linkD.Status)" $okLinkD
    if (-not $okLinkD) { throw 'Không có liên kết cho đơn D; dừng các bước sau.' }
    $ipnD = Send-Ipn (New-IpnParams $linkD.TxnRef $totalD $true)
    Check 'IPN thành công cho đơn D' '200, RspCode 00' $ipnD 200 { param($x) $x.Json.RspCode -eq '00' } 'RspCode 00'
    $script:orderState = ''
    $w = Wait-Until 10 {
        $o = Invoke-Api -Method GET -Url "$osGw/orders/$orderD" -Account $customer
        $script:orderState = "$($o.Json.status)/$($o.Json.paymentStatus)"
        ($o.Json.status -eq 'PENDING_CONFIRMATION') -and ($o.Json.paymentStatus -eq 'PAID')
    }
    Add-Result 'Đơn D sang PENDING_CONFIRMATION, PAID' 'PENDING_CONFIRMATION/PAID, ≤ 10 giây' ("{0}, {1:0.0} giây" -f $script:orderState, $w.Seconds) $w.Ok
    if (-not $w.Ok) { throw 'Đơn D chưa sang PENDING_CONFIRMATION; dừng các bước sau.' }
    $r = Invoke-Api -Url "$osGw/merchant/orders/$orderD/reject" -Account $owner -Body @{ reason = 'Smoke 011: quán từ chối đơn đã trả' }
    Check 'Quán từ chối đơn D' '200, CANCELLED' $r 200 { param($x) $x.Json.status -eq 'CANCELLED' } 'CANCELLED'
    Test-Refunded 'D' $orderD $totalD 'RESTAURANT_REJECTED' 1

    Section 'V7' 'tiền về muộn sau khi khách hủy'
    $e = New-Order 'VNPAY'
    Check 'Đặt đơn E (VNPAY)' '201, PENDING_PAYMENT' $e 201 { param($x) $x.Json.status -eq 'PENDING_PAYMENT' } 'PENDING_PAYMENT'
    if ($e.Status -ne 201) { throw 'Không đặt được đơn E; dừng các bước sau.' }
    $orderE = [long]$e.Json.id
    $totalE = [long]$e.Json.totalAmount
    $linkE = Get-PaymentLink $orderE
    $okLinkE = ($linkE.Status -eq 201) -and (-not [string]::IsNullOrEmpty($linkE.TxnRef))
    Add-Result 'Lấy liên kết cho đơn E' '201' "$($linkE.Status)" $okLinkE
    if (-not $okLinkE) { throw 'Không có liên kết cho đơn E; dừng các bước sau.' }
    $r = Invoke-Api -Url "$osGw/orders/$orderE/cancel" -Account $customer
    Check 'Khách hủy đơn E ở PENDING_PAYMENT' '200, CANCELLED' $r 200 { param($x) $x.Json.status -eq 'CANCELLED' } 'CANCELLED'
    # Chờ payment-service nhận OrderCancelled: IPN tới sớm hơn thì đi nhánh khác (PaymentCompleted rồi mới hoàn)
    $script:payState = ''
    $w = Wait-Until 10 {
        $p = Invoke-Api -Method GET -Url "$pyGw/payments/orders/$orderE" -Account $customer
        $script:payState = "$($p.Json.paymentStatus)"
        $p.Json.paymentStatus -eq 'CANCELLED'
    }
    Add-Result 'payment-service đã nhận hủy đơn E' 'CANCELLED, ≤ 10 giây' ("{0}, {1:0.0} giây" -f $script:payState, $w.Seconds) $w.Ok
    if (-not $w.Ok) { throw 'payment-service chưa nhận OrderCancelled của đơn E; dừng các bước sau.' }
    $ipnE = Send-Ipn (New-IpnParams $linkE.TxnRef $totalE $true)
    Check 'IPN thành công tới muộn cho đơn E' '200, RspCode 00' $ipnE 200 { param($x) $x.Json.RspCode -eq '00' } 'RspCode 00'
    Test-Refunded 'E' $orderE $totalE 'LATE_PAYMENT' 0

    Section 'V8' 'đơn COD đi hết vòng đời → PAID'
    $c = New-Order 'COD'
    Check 'Đặt đơn C (COD)' '201, PENDING_CONFIRMATION' $c 201 { param($x) $x.Json.status -eq 'PENDING_CONFIRMATION' } 'PENDING_CONFIRMATION'
    if ($c.Status -ne 201) { throw 'Không đặt được đơn C; dừng các bước sau.' }
    $orderC = [long]$c.Json.id
    foreach ($step in @(@('confirm', 'CONFIRMED'), @('start-preparing', 'PREPARING'), @('start-delivering', 'DELIVERING'), @('complete', 'COMPLETED'))) {
        $r = Invoke-Api -Url "$osGw/merchant/orders/$orderC/$($step[0])" -Account $owner
        Check "Đơn C: $($step[0])" "200, $($step[1])" $r 200 { param($x) $x.Json.status -eq $step[1] } "status $($step[1])"
    }
    $final = Invoke-Api -Method GET -Url "$osGw/orders/$orderC" -Account $customer
    Check 'Khách xem đơn C sau khi giao' '200, COMPLETED, PAID' $final 200 { param($x) ($x.Json.status -eq 'COMPLETED') -and ($x.Json.paymentStatus -eq 'PAID') } 'COMPLETED, PAID'
    if ($CheckDb) {
        $script:codState = ''
        $w = Wait-Until 10 {
            $script:codState = Invoke-PaymentDb "select status || ':' || (paid_at is not null) from payments where order_id = $orderC"
            $script:codState -eq 'PAID:true'
        }
        Add-Result 'payments của đơn C: PAID, có paid_at' 'PAID:true' ("{0}, {1:0.0} giây" -f $script:codState, $w.Seconds) $w.Ok
        $refunds = Invoke-PaymentDb "select count(*) from refunds where payment_id = (select id from payments where order_id = $orderC)"
        Add-Result 'Đơn C không có lệnh hoàn' '0' $refunds ($refunds -eq '0')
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
$ids = $script:orderIds -join ', '
if ($null -ne $customer) { Write-Host "Dữ liệu thử giữ lại: khách $($customer.Email) (id $($customer.Id)); đơn $ids" -ForegroundColor Cyan }
if ($script:orderIds.Count -gt 0 -and $null -ne $customer) {
    $idList = $script:orderIds -join ','
    Write-Host 'Lệnh xóa riêng đơn của khách thử (KHÔNG tự chạy; order_items và order_status_history xóa theo ON DELETE CASCADE):' -ForegroundColor Cyan
    Write-Host ("  docker compose exec -T postgres psql -U order_svc -d order_db -c `"DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ({0}); DELETE FROM orders WHERE customer_id = {1} AND id IN ({2});`"" -f (($script:orderIds | ForEach-Object { "'$_'" }) -join ','), $customer.Id, $idList)
    Write-Host '  Tài khoản khách thử: dọn bằng scripts/clean-test-data.ps1 (mẫu smoke*@example.com).'
    Write-Host '  Bản ghi payments, nhật ký IPN và sự kiện payment-events giữ nguyên (không xóa topic).'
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
