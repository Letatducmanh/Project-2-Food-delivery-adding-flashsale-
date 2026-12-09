<#
.SYNOPSIS
  Chạy tự động các bước K0–K6 của specs/010-kafka-thanh-toan-nen/quickstart.md mục 5 qua Gateway, Kafka và PostgreSQL thật (T042).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, kafka, discovery-server); api-gateway (cổng 8080),
  identity-service, restaurant-service, order-service bản 010 (có bộ phát outbox) và payment-service đang chạy và đã
  đăng ký Eureka; dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (chủ quán mau.quan01). Script KHÔNG tự khởi
  động service, KHÔNG nạp hay xóa dữ liệu, KHÔNG dừng hạ tầng và KHÔNG xóa topic.

  Các bước:
    - K0 điều kiện: payment_db có bảng payments (Flyway đã chạy), topic order-events tồn tại, payment-service có mặt
      và UP trên Eureka (FR-030). Thiếu điều nào thì thoát 2.
    - K1 khách thử mới đặt đơn A (COD); chủ quán mau.quan01 xác nhận, chuẩn bị, giao, hoàn tất.
    - K2 khách thử đặt đơn B rồi hủy.
    - K3 trong tối đa 10 giây mọi dòng outbox của A và B là SENT (SC-001).
    - K4 đọc order-events từ đầu (kafka-console-consumer.sh trong container kafka, in khóa), lọc khóa A và B:
      A có OrderCreated, OrderConfirmed, OrderDelivering, OrderCompleted đúng thứ tự; B có OrderCreated, OrderCancelled.
    - K5 trong tối đa 10 giây: payments của A là PAID, có paid_at, amount = tổng tiền đơn; của B là CANCELLED (SC-004, SC-005).
    - K6 phát lại thông điệp OrderCreated của A (kafka-console-producer.sh, parse.key=true, cùng khóa và giá trị), chờ
      5 giây: A vẫn đúng 1 bản ghi PAID, version không đổi; processed_events có đúng 1 dòng với eventId đó (SC-003).
      Thông điệp phát lại là bản sao của thông điệp đã có, không tạo dữ liệu nghiệp vụ mới.

  - Email khách thử có hậu tố ngẫu nhiên, khớp mẫu smoke*@example.com nên scripts/clean-test-data.ps1 dọn được tài
    khoản và bản ghi payments của khách đó. Mật khẩu sinh ngẫu nhiên, không in ra.
  - Mọi thay đổi dữ liệu đi qua API (trừ K6 phát lại một thông điệp có sẵn). Database chỉ ĐỌC. Đơn của khách thử được
    GIỮ LẠI; cuối script in lệnh SQL để xóa riêng các đơn đó (không tự chạy).
  - Thoát với mã 0 nếu mọi bước đạt, 1 nếu có bước không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER Eureka
  Địa chỉ discovery-server. Mặc định http://localhost:8761.

.PARAMETER SeedPassword
  Mật khẩu của chủ quán mẫu (như scripts/seed-sample-data.ps1). Mặc định biến môi trường SEED_PASSWORD. Không in ra.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả dạng Markdown vào tệp này.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$Eureka = 'http://localhost:8761',
    [string]$SeedPassword = $env:SEED_PASSWORD,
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
$topic = 'order-events'
$kafkaBin = '/opt/kafka/bin'
$kafkaBootstrap = 'localhost:19092'   # listener nội bộ, gọi từ trong container kafka
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-010-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:block = 'K0'
$script:orderIds = New-Object System.Collections.Generic.List[long]
$customer = $null

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu smoke-008.ps1)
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
function Invoke-OrderDb([string]$Sql) { return Invoke-Db 'order_svc' 'order_db' $Sql }
function Invoke-PaymentDb([string]$Sql) { return Invoke-Db 'payment_svc' 'payment_db' $Sql }

# Lệnh trong container kafka. Công cụ Kafka ghi thông báo ra stderr (ví dụ "Processed a total of N messages"); trong
# PowerShell 5.1 với $ErrorActionPreference = 'Stop' stderr của lệnh ngoài thành lỗi dừng script, nên hạ mức trong hàm.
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

# Thêm món rồi đặt một đơn COD mới đúng giá; trả phản hồi đặt hàng.
function New-CodOrder {
    Invoke-Api -Url "$osGw/cart/items" -Body ([ordered]@{ dishId = $dish.id; quantity = 1 }) -Account $customer | Out-Null
    $cart = Invoke-Api -Method GET -Url "$osGw/cart" -Account $customer
    $body = [ordered]@{ paymentMethod = 'COD'; expectedTotal = [long]$cart.Json.total; recipientName = "Khách Smoke10 $sfx"
        recipientPhone = '090 123 4567'; deliveryStreet = '12 Lý Thường Kiệt'; deliveryWard = 'Phường Hàng Bài'
        deliveryProvince = 'Hà Nội'; deliveryNote = 'Smoke 010' }
    $r = Invoke-Api -Url "$osGw/orders" -Body $body -Account $customer -Headers @{ 'Idempotency-Key' = (New-Key) }
    if ($r.Status -eq 201) { $script:orderIds.Add([long]$r.Json.id) }
    return $r
}

# ---------------------------------------------------------------------------------------------------------------
# Kịch bản
# ---------------------------------------------------------------------------------------------------------------
try {
    Section 'K0' 'điều kiện: payment_db, topic, Eureka, Gateway'
    if ([string]::IsNullOrEmpty($SeedPassword)) {
        Write-Host 'Thiếu mật khẩu chủ quán mẫu: đặt SEED_PASSWORD hoặc -SeedPassword.' -ForegroundColor Red
        exit 2
    }
    $k0 = @()
    $hasPayments = ''
    try { $hasPayments = Invoke-PaymentDb "select to_regclass('public.payments') is not null" } catch { $hasPayments = "lỗi: $($_.Exception.Message)" }
    Add-Result 'payment_db có bảng payments' 't' $hasPayments ($hasPayments -eq 't')
    $k0 += ($hasPayments -eq 't')

    $topics = Invoke-Kafka @("$kafkaBin/kafka-topics.sh", '--bootstrap-server', $kafkaBootstrap, '--list')
    $hasTopic = ($topics.Exit -eq 0) -and ($topics.Lines -contains $topic)
    Add-Result "Topic $topic tồn tại" 'có' $(if ($hasTopic) { 'có' } else { "không (thoát $($topics.Exit))" }) $hasTopic
    $k0 += $hasTopic

    $eu = Invoke-Api -Method GET -Url "$Eureka/eureka/apps/PAYMENT-SERVICE" -Headers @{ 'Accept' = 'application/json' }
    $upCount = 0
    if ($eu.Status -eq 200 -and $null -ne $eu.Json) { $upCount = @(@($eu.Json.application.instance) | Where-Object { $_.status -eq 'UP' }).Count }
    Add-Result 'payment-service có mặt và UP trên Eureka' '200, ≥ 1 bản UP' "$($eu.Status), $upCount bản UP" ($upCount -ge 1)
    $k0 += ($upCount -ge 1)

    $health = Invoke-Api -Method GET -Url "$rsGw/restaurants?size=1"
    Add-Result 'Gateway và restaurant-service trả lời' '200' "$($health.Status)" ($health.Status -eq 200)
    $k0 += ($health.Status -eq 200)
    if ($k0 -contains $false) {
        Write-Host 'Điều kiện tiên quyết K0 không đủ. Dừng.' -ForegroundColor Red
        exit 2
    }

    Section 'K1' 'đơn A đi hết vòng đời'
    $email = "smoke10$sfx@example.com"
    $secret = New-Password
    $reg = Invoke-Api -Url "$idGw/auth/register/customer" -Body ([ordered]@{ fullName = "Smoke10 Khach $sfx"; email = $email; phone = ('09{0}10' -f $sfx); password = $secret })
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

    $a = New-CodOrder
    Check 'Đặt đơn A (COD)' '201, PENDING_CONFIRMATION' $a 201 { param($x) $x.Json.status -eq 'PENDING_CONFIRMATION' } 'PENDING_CONFIRMATION'
    $orderA = [long]$a.Json.id
    $totalA = [long]$a.Json.totalAmount
    foreach ($step in @(@('confirm', 'CONFIRMED'), @('start-preparing', 'PREPARING'), @('start-delivering', 'DELIVERING'), @('complete', 'COMPLETED'))) {
        $r = Invoke-Api -Url "$osGw/merchant/orders/$orderA/$($step[0])" -Account $owner
        Check "Đơn A: $($step[0])" "200, $($step[1])" $r 200 { param($x) $x.Json.status -eq $step[1] } "status $($step[1])"
    }
    $measures.Add(("Đơn A: id {0}, mã {1}, tổng {2} đồng" -f $orderA, $a.Json.orderCode, $totalA))

    Section 'K2' 'đơn B khách hủy'
    $b = New-CodOrder
    Check 'Đặt đơn B (COD)' '201' $b 201
    $orderB = [long]$b.Json.id
    $cancel = Invoke-Api -Url "$osGw/orders/$orderB/cancel" -Body ([ordered]@{ reason = 'Smoke 010' }) -Account $customer
    Check 'Khách hủy đơn B' '200, CANCELLED' $cancel 200 { param($x) $x.Json.status -eq 'CANCELLED' } 'CANCELLED'
    $measures.Add(("Đơn B: id {0}, mã {1}" -f $orderB, $b.Json.orderCode))

    Section 'K3' 'outbox của A và B là SENT trong 10 giây'
    $outboxWhere = "aggregate_type = 'Order' and aggregate_id in ('$orderA','$orderB')"
    $script:outboxState = ''
    $w = Wait-Until 10 {
        $script:outboxState = Invoke-OrderDb "select count(*), count(*) filter (where status = 'SENT') from outbox_events where $outboxWhere"
        $p = $script:outboxState.Split('|')
        ([int]$p[0] -eq 6) -and ([int]$p[1] -eq 6)
    }
    Add-Result 'Mọi dòng outbox của A (4) và B (2) là SENT' '6 dòng, 6 SENT, ≤ 10 giây' ("{0} (tổng|SENT), {1:0.0} giây" -f $script:outboxState, $w.Seconds) $w.Ok
    $measures.Add(("K3: outbox SENT sau {0:0.0} giây" -f $w.Seconds))

    Section 'K4' "thứ tự sự kiện theo khóa trên $topic"
    $consumed = Invoke-Kafka @("$kafkaBin/kafka-console-consumer.sh", '--bootstrap-server', $kafkaBootstrap, '--topic', $topic, '--from-beginning', '--property', 'print.key=true', '--timeout-ms', '10000')
    $byKey = @{ "$orderA" = (New-Object System.Collections.Generic.List[string]); "$orderB" = (New-Object System.Collections.Generic.List[string]) }
    $createdA = $null
    foreach ($line in $consumed.Lines) {
        $tab = $line.IndexOf("`t")
        if ($tab -le 0) { continue }
        $key = $line.Substring(0, $tab)
        if (-not $byKey.ContainsKey($key)) { continue }
        $value = $line.Substring($tab + 1)
        try { $evt = $value | ConvertFrom-Json } catch { continue }
        $byKey[$key].Add([string]$evt.eventType)
        if ($key -eq "$orderA" -and $evt.eventType -eq 'OrderCreated' -and $null -eq $createdA) { $createdA = @{ EventId = [string]$evt.eventId; Value = $value } }
    }
    $seqA = $byKey["$orderA"] -join ','
    $seqB = $byKey["$orderB"] -join ','
    $wantA = 'OrderCreated,OrderConfirmed,OrderDelivering,OrderCompleted'
    $wantB = 'OrderCreated,OrderCancelled'
    Add-Result "Khóa $orderA (đơn A) đúng thứ tự" $wantA $(if ($seqA) { $seqA } else { "(không có; đọc $($consumed.Lines.Count) thông điệp)" }) ($seqA -eq $wantA)
    Add-Result "Khóa $orderB (đơn B) đúng thứ tự" $wantB $(if ($seqB) { $seqB } else { '(không có)' }) ($seqB -eq $wantB)
    $measures.Add(("K4: đọc {0} thông điệp từ đầu {1}" -f $consumed.Lines.Count, $topic))

    Section 'K5' 'payments của A và B trong 10 giây'
    $script:payState = ''
    $w = Wait-Until 10 {
        $script:payState = Invoke-PaymentDb "select string_agg(order_id || ':' || status || ':' || amount || ':' || (paid_at is not null) || ':' || version, ',' order by order_id) from payments where order_id in ($orderA, $orderB)"
        $rs = @($script:payState -split ',')
        (@($rs | Where-Object { $_ -match ('^{0}:PAID:{1}:true:\d+$' -f $orderA, $totalA) }).Count -eq 1) -and
        (@($rs | Where-Object { $_ -match ('^{0}:CANCELLED:' -f $orderB) }).Count -eq 1)
    }
    $rowsAB = @($script:payState -split ',')
    $rowA = @($rowsAB | Where-Object { $_ -like "${orderA}:*" })
    $rowB = @($rowsAB | Where-Object { $_ -like "${orderB}:*" })
    $okA = ($rowA.Count -eq 1) -and ($rowA[0] -match ('^{0}:PAID:{1}:true:\d+$' -f $orderA, $totalA))
    $okB = ($rowB.Count -eq 1) -and ($rowB[0] -match ('^{0}:CANCELLED:\d+:(true|false):\d+$' -f $orderB))
    Add-Result 'Đơn A: 1 bản ghi PAID, có paid_at, amount = tổng tiền' "PAID, amount $totalA, paid_at có" $(if ($rowA.Count -gt 0) { $rowA -join ' ' } else { '(không có)' }) $okA
    Add-Result 'Đơn B: 1 bản ghi CANCELLED' 'CANCELLED' $(if ($rowB.Count -gt 0) { $rowB -join ' ' } else { '(không có)' }) $okB
    $measures.Add(("K5: payments (order_id:status:amount:paid_at:version) = {0}, chờ {1:0.0} giây" -f $script:payState, $w.Seconds))

    Section 'K6' 'phát lại OrderCreated của A'
    if ($null -eq $createdA) {
        Add-Result 'Có thông điệp OrderCreated của A để phát lại' 'có' 'không (K4 không thấy)' $false
    }
    else {
        $versionA = ''
        if ($okA) { $versionA = ($rowA[0] -split ':')[4] }
        # Ghi khóa|giá trị ra tệp UTF-8 không BOM rồi chép vào container: không đẩy qua stdin của PowerShell 5.1 (chèn BOM).
        $local = Write-TextFile ("{0}|{1}`n" -f $orderA, $createdA.Value)
        $inside = "/tmp/smoke010-k6-$sfx.txt"
        # docker cp theo mã container (docker compose cp có thể hiểu "C:" của đường dẫn Windows là tên service)
        $kafkaId = [string](@(& docker compose ps -q kafka) | Select-Object -First 1)
        if ([string]::IsNullOrWhiteSpace($kafkaId)) { throw 'Không tìm thấy container của service kafka' }
        & docker cp $local "${kafkaId}:$inside" | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'docker cp vào container kafka lỗi' }
        $produced = Invoke-Kafka @('sh', '-c', "$kafkaBin/kafka-console-producer.sh --bootstrap-server $kafkaBootstrap --topic $topic --property parse.key=true --property 'key.separator=|' < $inside")
        Invoke-Kafka @('rm', '-f', $inside) | Out-Null
        Add-Result "Phát lại OrderCreated (eventId $($createdA.EventId)) với khóa $orderA" 'thoát 0' "thoát $($produced.Exit)" ($produced.Exit -eq 0)
        Start-Sleep -Seconds 5
        $after = Invoke-PaymentDb "select count(*) || ':' || max(status) || ':' || max(version) from payments where order_id = $orderA"
        Add-Result 'Đơn A vẫn 1 bản ghi PAID, version không đổi' "1:PAID:$versionA" $after ($after -eq "1:PAID:$versionA")
        $processed = Invoke-PaymentDb "select count(*) from processed_events where event_id = '$($createdA.EventId)'"
        Add-Result 'processed_events có đúng 1 dòng với eventId đó' '1' $processed ($processed -eq '1')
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
if ($script:orderIds.Count -gt 0) {
    $idList = $script:orderIds -join ','
    Write-Host 'Lệnh xóa riêng đơn của khách thử (KHÔNG tự chạy; order_items và order_status_history xóa theo ON DELETE CASCADE):' -ForegroundColor Cyan
    Write-Host ("  docker compose exec -T postgres psql -U order_svc -d order_db -c `"DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN ({0}); DELETE FROM orders WHERE customer_id = {1} AND id IN ({2});`"" -f (($script:orderIds | ForEach-Object { "'$_'" }) -join ','), $customer.Id, $idList)
    Write-Host '  Tài khoản khách thử và bản ghi payments của khách đó: dọn bằng scripts/clean-test-data.ps1 (mẫu smoke*@example.com).'
    Write-Host '  Thông điệp trên order-events và dòng processed_events giữ nguyên (không xóa topic).'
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
