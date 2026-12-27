<#
.SYNOPSIS
  Load test đường mua Flash Sale: tối đa 1.000 khách tranh 100 suất, đo độ trễ và kiểm tính đúng.

.DESCRIPTION
  Điều kiện: Docker Compose đang chạy với hồ sơ gateway, cấu hình mặc định; dữ liệu mẫu của scripts/seed-sample-data.ps1 đã
  nạp; có image k6 (script KHÔNG tự tải); có Node; đặt SEED_PASSWORD (chủ quán mẫu) và SMOKE_ADMIN_PASSWORD (Admin). Script
  KHÔNG khởi động hay cấu hình lại service.

  Các bước:
    - Kiểm điều kiện, tạo một phiên "Load test <giờ>" với mỗi lần chạy một món riêng của mau.quan01.
    - Mỗi lần chạy: ký token cho một dải khách riêng (từ 900000001), k6 chạy trong mạng Docker của Compose và bắn đồng loạt,
      docker stats lấy mẫu liên tục, rồi kiểm tính đúng trên Redis và PostgreSQL (chỉ đọc).
    - Sau B1: trả tiền giả lập và quán xác nhận 30 đơn. Giữa hai lần: chờ suất chưa trả tiền hoàn hết.
    - Cuối: chờ phiên kết thúc và đối soát.

  Sai tính đúng thì dừng ngay, không chạy lần sau, giữ nguyên dữ liệu. Không xóa dữ liệu; cuối cùng in lệnh dọn.
  Kết quả thô ghi vào docs/load-test/ket-qua/<ngày-giờ>/, không có token, mật khẩu hay liên kết thanh toán.

  Thoát mã 0 nếu mọi bước kiểm đạt, 1 nếu có bước trượt, 2 nếu điều kiện tiên quyết không đúng (chưa tạo phiên).

.PARAMETER Quick
  Phiên 5 phút, chỉ lần W và một lần 50 khách tranh 10 suất, các bước kiểm 1 đến 6. Khoảng 4 phút.

.PARAMETER Gateway
  Địa chỉ Gateway nhìn từ máy host (đăng nhập, tạo phiên, trả tiền). Mặc định http://localhost:8080.

.PARAMETER K6Image
  Image k6 đã ghim phiên bản.

.PARAMETER OutRoot
  Thư mục chứa kết quả. Mặc định docs/load-test/ket-qua.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File scripts/load-test/run.ps1 -Quick
#>
[CmdletBinding()]
param(
    [switch]$Quick,
    [string]$Gateway = 'http://localhost:8080',
    [string]$K6Image = 'grafana/k6:2.4.0',
    [string]$OutRoot = ''
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$inv = [System.Globalization.CultureInfo]::InvariantCulture

$network = 'food-delivery_default'
$k6Gateway = 'http://api-gateway:8080'
$owner = 'mau.quan01@example.com'
$deadLetterTopics = @('flashsale-events.order-service-flashsale.DLT', 'order-events.flashsale-service.DLT')
$tokenTtlSeconds = 600
$holdSeconds = 300
$reconcileSeconds = 300 + 120 + 30   # thời hạn giữ chỗ + khoảng đệm + một nhịp đối soát
$firstCustomer = 900000001

if ($Quick) {
    $sessionMinutes = 5
    $startInSeconds = 45
    $plan = @(
        @{ Name = 'W'; Customers = 50; Stock = 200; Max = 1; Quantity = 1; Burst = 1; Pay = 0 }
        @{ Name = 'Q'; Customers = 50; Stock = 10; Max = 1; Quantity = 1; Burst = 1; Pay = 0 }
    )
} else {
    $sessionMinutes = 60
    $startInSeconds = 60
    $plan = @(
        @{ Name = 'W'; Customers = 50; Stock = 200; Max = 1; Quantity = 1; Burst = 1; Pay = 0 }
        @{ Name = 'A1'; Customers = 100; Stock = 100; Max = 1; Quantity = 1; Burst = 1; Pay = 0 }
        @{ Name = 'A2'; Customers = 300; Stock = 100; Max = 1; Quantity = 1; Burst = 1; Pay = 0 }
        @{ Name = 'B1'; Customers = 1000; Stock = 100; Max = 1; Quantity = 1; Burst = 1; Pay = 30 }
        @{ Name = 'B2'; Customers = 1000; Stock = 100; Max = 1; Quantity = 1; Burst = 1; Pay = 0 }
        @{ Name = 'B3'; Customers = 1000; Stock = 100; Max = 1; Quantity = 1; Burst = 1; Pay = 0 }
        @{ Name = 'C'; Customers = 200; Stock = 500; Max = 2; Quantity = 2; Burst = 8; Pay = 0 }
    )
}

# Cấu hình mặc định phải đúng như docker-compose.yml, để số đo là của hệ thống như nó được giao
$expectedConfig = [ordered]@{
    'api-gateway'       = [ordered]@{ FLASHSALE_PURCHASE_RATE = '2'; FLASHSALE_PURCHASE_BURST = '5' }
    'flashsale-service' = [ordered]@{
        FLASHSALE_RESERVATION_HOLD = '5m'; FLASHSALE_PURCHASE_MAX_CONCURRENT = '20'; FLASHSALE_DB_POOL_SIZE = '30'
        FLASHSALE_LIFECYCLE_INTERVAL = '5s'; FLASHSALE_PRELOAD_WINDOW = '5m'; FLASHSALE_READBACK_LOCK_TIMEOUT = '1s'
        FLASHSALE_SWEEP_INTERVAL = '10s'; FLASHSALE_SWEEP_GRACE = '30s'; FLASHSALE_RECONCILE_BUFFER = '2m'
        FLASHSALE_ORDER_EVENTS_RETRY_INTERVAL = '3s'
    }
    'order-service'     = [ordered]@{ ORDER_PAYMENT_TIMEOUT = '10m'; ORDER_CONFIRM_TIMEOUT = '7m'; ORDER_PAYMENT_GRACE = '30s'; ORDER_FS_RETRY_INTERVAL = '3s' }
    'payment-service'   = [ordered]@{ PAYMENT_PROVIDER = 'mock' }
}

$script:tokens = @{}            # token Admin và chủ quán, chỉ trong bộ nhớ
$script:sessionId = 0
$script:progress = 'chưa tạo phiên'
$script:checks = New-Object System.Collections.Generic.List[object]
$script:runs = New-Object System.Collections.Generic.List[object]
$script:broken = $false         # có sai tính đúng: không chạy lần sau
$script:k6Container = ''
$script:statsJob = $null
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ('load-test-' + [guid]::NewGuid().ToString('N'))
$stamp = [DateTime]::Now.ToString('yyyyMMdd-HHmmss', $inv)
if (-not $OutRoot) { $OutRoot = Join-Path $repoRoot 'docs\load-test\ket-qua' }
$outDir = Join-Path $OutRoot $stamp

Add-Type -AssemblyName System.Net.Http
$http = New-Object System.Net.Http.HttpClient
$http.Timeout = [TimeSpan]::FromSeconds(20)

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung
# ---------------------------------------------------------------------------------------------------------------

function Stop-Precondition([string]$Message) {
    Write-Host "$Message Chưa tạo phiên nào." -ForegroundColor Red
    if (Test-Path -LiteralPath $tmpDir) { Remove-Item -Recurse -Force $tmpDir }
    exit 2
}

# Gọi API, trả @{ Status; Json }. Thân, token và phản hồi chỉ nằm trong bộ nhớ. Status = 0 khi không kết nối được.
function Invoke-Api([string]$Method, [string]$Path, $Body = $null, [string]$Token = '') {
    $request = New-Object System.Net.Http.HttpRequestMessage((New-Object System.Net.Http.HttpMethod($Method)), "$Gateway/api/$Path")
    if ($Token) { $request.Headers.Authorization = New-Object System.Net.Http.Headers.AuthenticationHeaderValue('Bearer', $Token) }
    if ($null -ne $Body) {
        $request.Content = New-Object System.Net.Http.StringContent(($Body | ConvertTo-Json -Compress -Depth 6), [System.Text.Encoding]::UTF8, 'application/json')
    }
    try {
        $response = $http.SendAsync($request).GetAwaiter().GetResult()
        $text = [System.Text.Encoding]::UTF8.GetString($response.Content.ReadAsByteArrayAsync().GetAwaiter().GetResult())
    } catch {
        return @{ Status = 0; Json = $null }
    } finally {
        Start-Sleep -Milliseconds 120   # Gateway giới hạn 10 yêu cầu/giây
    }
    $parsed = $null
    try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null }
    return @{ Status = [int]$response.StatusCode; Json = $parsed }
}

# Mã HTTP và mã lỗi; không bao giờ in thân phản hồi.
function Describe($Response) {
    if ($Response.Status -eq 0) { return 'không kết nối được' }
    $code = if ($Response.Json -and $Response.Json.code) { " $($Response.Json.code)" } else { '' }
    return "mã $($Response.Status)$code"
}

# Token Admin hoặc chủ quán, đăng nhập lại sau 10 phút (token sống 15 phút).
function Get-StaffToken([string]$Email, [string]$Password) {
    $held = $script:tokens[$Email]
    if ($held -and ([DateTime]::UtcNow - $held.At).TotalMinutes -lt 10) { return $held.Token }
    $r = Invoke-Api 'POST' 'identity-service/auth/login' ([ordered]@{ email = $Email; password = $Password })
    if ($r.Status -ne 200 -or -not $r.Json.accessToken) { throw "Không đăng nhập được $Email ($(Describe $r))." }
    $script:tokens[$Email] = @{ Token = [string]$r.Json.accessToken; At = [DateTime]::UtcNow }
    return $script:tokens[$Email].Token
}
function Get-AdminToken { return Get-StaffToken 'admin@giaodoan.local' $env:SMOKE_ADMIN_PASSWORD }
function Get-OwnerToken { return Get-StaffToken $owner $env:SEED_PASSWORD }

# Lệnh chỉ đọc trong container; trả từng dòng (nơi gọi bọc @() khi cần mảng). Lỗi thì ném.
function Read-Container([string]$What, [string[]]$DockerArgs) {
    $out = @(& docker @DockerArgs)
    if ($LASTEXITCODE -ne 0) { throw "Không đọc được $What (docker thoát mã $LASTEXITCODE)." }
    return $out | ForEach-Object { ([string]$_).Trim() } | Where-Object { $_ -ne '' }
}
function Read-Db([string]$Service, [string]$Sql) {
    return Read-Container "${Service}_db" @('compose', 'exec', '-T', 'postgres', 'psql', '-U', "${Service}_svc", '-d', "${Service}_db", '-t', '-A', '-F', '|', '-v', 'ON_ERROR_STOP=1', '-c', $Sql)
}
function Read-DbRow([string]$Service, [string]$Sql) { return [string](@(Read-Db $Service $Sql)[0]) }
function Read-Redis([string[]]$RedisArgs) {
    return [string](@(Read-Container 'Redis' (@('compose', 'exec', '-T', 'redis', 'redis-cli') + $RedisArgs))[0])
}
# Số bản ghi của một topic (tổng offset cuối của mọi partition)
function Get-RecordCount([string]$Topic) {
    $sum = [long]0
    foreach ($line in (Read-Container "topic $Topic" @('compose', 'exec', '-T', 'kafka', '/opt/kafka/bin/kafka-get-offsets.sh', '--bootstrap-server', 'localhost:19092', '--topic', $Topic))) {
        if ($line -match ':(\d+)$') { $sum += [long]$Matches[1] }
    }
    return $sum
}

function Wait-Until([int]$Seconds, [int]$EverySeconds, [scriptblock]$Probe, [scriptblock]$Progress = $null) {
    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    $nextNote = 30
    while ($true) {
        if (& $Probe) { return $true }
        if ($clock.Elapsed.TotalSeconds -ge $Seconds) { return $false }
        if ($Progress -and $clock.Elapsed.TotalSeconds -ge $nextNote) { Write-Host "  ... $(& $Progress)"; $nextNote += 60 }
        Start-Sleep -Seconds $EverySeconds
    }
}

# Kết quả một bước kiểm. Kind 'integrity' trượt thì dừng cả buổi chạy; 'criterion' trượt thì ghi nhận rồi chạy tiếp.
function Add-Check([string]$Run, [string]$Id, [string]$Text, [string]$Expected, [string]$Actual, [bool]$Ok, [string]$Kind = 'integrity') {
    $script:checks.Add([pscustomobject][ordered]@{ run = $Run; id = $Id; check = $Text; expected = $Expected; actual = $Actual; ok = $Ok; kind = $Kind })
    if (-not $Ok -and $Kind -eq 'integrity') { $script:broken = $true }
    $mark = if ($Ok) { 'ĐẠT' } else { 'TRƯỢT' }
    Write-Host "  [$mark] $Run-$Id $Text (mong đợi $Expected, thực tế $Actual)" -ForegroundColor $(if ($Ok) { 'Green' } else { 'Red' })
}

function Save-Json([string]$Name, $Value) {
    [System.IO.File]::WriteAllText((Join-Path $outDir $Name), ($Value | ConvertTo-Json -Depth 8), $utf8NoBom)
}
function Save-Lines([string]$Name, [string[]]$Lines) {
    [System.IO.File]::WriteAllLines((Join-Path $outDir $Name), $Lines, $utf8NoBom)
}

# Phân vị theo hạng gần nhất trên mảng số.
function Get-Stats([double[]]$Values) {
    if ($null -eq $Values -or $Values.Count -eq 0) { return [ordered]@{ count = 0; p50 = $null; p95 = $null; p99 = $null; max = $null } }
    $sorted = [double[]]$Values.Clone()
    [Array]::Sort($sorted)
    $at = { param($p) [math]::Round($sorted[[int][math]::Max([math]::Ceiling($p * $sorted.Count) - 1, 0)], 1) }
    return [ordered]@{ count = $sorted.Count; p50 = (& $at 0.5); p95 = (& $at 0.95); p99 = (& $at 0.99); max = (& $at 1) }
}

function ConvertTo-Iso([DateTime]$Utc) { return $Utc.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", $inv) }

# ---------------------------------------------------------------------------------------------------------------
# Số đo từ các dòng của khách
# ---------------------------------------------------------------------------------------------------------------
function Measure-Customers($Customers) {
    $latency = @{ all = (New-Object System.Collections.Generic.List[double]) }
    $counts = @{}
    $outcomes = @{}
    $perSecond = @{}
    $finals = New-Object System.Collections.Generic.List[double]
    $lastEnd = 0; $lastBought = 0; $late = 0; $total = 0
    foreach ($c in $Customers) {
        $outcomes[$c.o] = 1 + [int]$outcomes[$c.o]
        if ($null -ne $c.f) { $finals.Add([double]$c.f) }
        if ($c.s -gt $late) { $late = $c.s }
        foreach ($a in $c.a) {
            $kind = [string]$a[3]
            $total++
            $counts[$kind] = 1 + [int]$counts[$kind]
            if (-not $latency.ContainsKey($kind)) { $latency[$kind] = New-Object System.Collections.Generic.List[double] }
            $latency[$kind].Add([double]$a[2]); $latency['all'].Add([double]$a[2])
            $second = [int][math]::Floor($a[0] / 1000)
            $perSecond[$second] = 1 + [int]$perSecond[$second]
            if ($a[1] -gt $lastEnd) { $lastEnd = $a[1] }
            if ($kind -eq '201' -and $a[1] -gt $lastBought) { $lastBought = $a[1] }
        }
    }
    $table = [ordered]@{}
    foreach ($k in ($counts.Keys | Sort-Object)) {
        $table[$k] = [ordered]@{ count = $counts[$k]; percent = [math]::Round(100.0 * $counts[$k] / $total, 1); latencyMs = (Get-Stats $latency[$k].ToArray()) }
    }
    $outcomeTable = [ordered]@{}
    foreach ($k in ($outcomes.Keys | Sort-Object)) { $outcomeTable[$k] = $outcomes[$k] }
    $peak = ($perSecond.Values | Measure-Object -Maximum).Maximum
    return [ordered]@{
        requests = $total
        requestsByKind = $table
        latencyAllMs = (Get-Stats $latency['all'].ToArray())
        customers = @($Customers).Count
        outcomes = $outcomeTable
        timeToFinalMs = (Get-Stats $finals.ToArray())
        attemptsPerCustomer = [math]::Round($total / [math]::Max(@($Customers).Count, 1), 2)
        lastPurchaseMs = $lastBought
        firingMs = $lastEnd
        requestsPerSecond = [math]::Round($total / [math]::Max($lastEnd / 1000.0, 0.001), 1)
        peakRequestsInOneSecond = $peak
        latestStartMs = $late
    }
}

function Measure-Containers([string]$Path) {
    $max = @{}
    $samples = @{}
    foreach ($line in [System.IO.File]::ReadAllLines($Path)) {
        $p = $line.Split(',')
        if ($p.Count -lt 4 -or $p[0] -eq 'time') { continue }
        $name = $p[1] -replace '^food-delivery-', '' -replace '-\d+$', '' -replace '^load-test-k6.*$', 'k6'
        $cpu = [double]::Parse($p[2], $inv); $mem = [double]::Parse($p[3], $inv)
        if (-not $max.ContainsKey($name)) { $max[$name] = @{ Cpu = 0.0; Mem = 0.0 }; $samples[$name] = 0 }
        $samples[$name]++
        if ($cpu -gt $max[$name].Cpu) { $max[$name].Cpu = $cpu }
        if ($mem -gt $max[$name].Mem) { $max[$name].Mem = $mem }
    }
    $table = [ordered]@{}
    foreach ($n in ($max.Keys | Sort-Object)) { $table[$n] = [ordered]@{ maxCpuPercent = $max[$n].Cpu; maxMemoryMiB = $max[$n].Mem; samples = $samples[$n] } }
    return $table
}

# ---------------------------------------------------------------------------------------------------------------
# Lấy mẫu docker stats ở tiến trình nền, tới khi có tệp dừng
# ---------------------------------------------------------------------------------------------------------------
$statsLoop = {
    param($Csv, $StopFile)
    $inv = [System.Globalization.CultureInfo]::InvariantCulture
    $unit = @{ 'B' = 1 / 1MB; 'KiB' = 1 / 1KB; 'MiB' = 1; 'GiB' = 1024 }
    [System.IO.File]::WriteAllText($Csv, "time,container,cpu_percent,memory_mib`r`n")
    while (-not (Test-Path -LiteralPath $StopFile)) {
        $time = [DateTime]::UtcNow.ToString('HH:mm:ss.fff', $inv)
        $rows = foreach ($line in @(& docker stats --no-stream --format '{{.Name}}|{{.CPUPerc}}|{{.MemUsage}}')) {
            $p = ([string]$line).Split('|')
            if ($p.Count -eq 3 -and $p[0] -match '^(food-delivery-|load-test-k6)' -and $p[2] -match '^([\d.]+)([KMG]?i?B)') {
                $mem = [math]::Round([double]::Parse($Matches[1], $inv) * $unit[$Matches[2]], 1)
                '{0},{1},{2},{3}' -f $time, $p[0], $p[1].TrimEnd('%'), $mem.ToString($inv)
            }
        }
        if ($rows) { [System.IO.File]::AppendAllText($Csv, (($rows -join "`r`n") + "`r`n")) }
        Start-Sleep -Milliseconds 200   # docker stats --no-stream tự mất khoảng 2 giây
    }
}

function Stop-StatsJob {
    if ($null -eq $script:statsJob) { return }
    [System.IO.File]::WriteAllText((Join-Path $tmpDir 'stop-stats'), '')
    Wait-Job $script:statsJob -Timeout 15 | Out-Null
    Remove-Job $script:statsJob -Force
    $script:statsJob = $null
}

# ---------------------------------------------------------------------------------------------------------------
# Đọc trạng thái một món (chỉ đọc). Phần trong cơ sở dữ liệu là một câu lệnh nên nhất quán.
# ---------------------------------------------------------------------------------------------------------------
function Read-ItemState([long]$ItemId) {
    $row = (Read-DbRow 'flashsale' ("/* item-state */ select i.total_quantity, i.sold_quantity, " +
        "coalesce(sum(r.quantity) filter (where r.status <> 'RELEASED'), 0), " +
        "count(r.id) filter (where r.status <> 'RELEASED'), " +
        "count(distinct r.customer_id) filter (where r.status <> 'RELEASED'), " +
        "coalesce(floor(extract(epoch from min(r.expires_at) filter (where r.status <> 'RELEASED') - now())), 0) " +
        "from flash_sale_items i left join flash_sale_reservations r on r.item_id = i.id where i.id = $ItemId group by i.id")).Split('|')
    return @{
        Total = [long]$row[0]; Sold = [long]$row[1]; Held = [long]$row[2]; Reservations = [long]$row[3]; Holders = [long]$row[4]
        SecondsLeft = [long]$row[5]
        Stock = Read-Redis @('GET', "fs:stock:$ItemId"); Buyers = Read-Redis @('SCARD', "fs:buyers:$ItemId")
    }
}

# Lượt giữ của món: mã, khách, số lượng, trạng thái, giờ tạo và giờ hoàn trễ so với hạn (mili giây)
function Read-Reservations([long]$ItemId) {
    return Read-Db 'flashsale' ("/* reservations */ select id, customer_id, quantity, status, floor(extract(epoch from created_at) * 1000)::bigint, " +
        "coalesce(floor(extract(epoch from released_at - expires_at) * 1000)::bigint::text, ''), coalesce(release_reason, '') " +
        "from flash_sale_reservations where item_id = $ItemId order by created_at, id")
}

# Đơn của cả dải khách: mã lượt giữ, loại đơn, mã đơn, khách, trạng thái, giờ tạo
function Read-Orders([long]$From, [long]$To) {
    return Read-Db 'order' ("/* orders */ select coalesce(flash_sale_reservation_id::text, ''), order_type, id, customer_id, status, floor(extract(epoch from created_at) * 1000)::bigint " +
        "from orders where customer_id between $From and $To order by id")
}

# ---------------------------------------------------------------------------------------------------------------
# Các bước kiểm 1 đến 6 của một lần chạy
# ---------------------------------------------------------------------------------------------------------------
function Test-Run($Run, $Customers, $Metrics) {
    $name = $Run.Name
    $wantReservations = [math]::Min($Run.Customers, [math]::Floor($Run.Stock / $Run.Quantity))
    $wantSlots = $wantReservations * $Run.Quantity
    $s = Read-ItemState $Run.ItemId
    $rows = @(Read-Reservations $Run.ItemId)
    $stock = if ($s.Stock -match '^-?\d+$') { [long]$s.Stock } else { $null }

    Add-Check $name '1' 'fs:stock + suất đang giữ = tổng số suất, fs:stock không âm' "$($Run.Stock), >= 0" "$($s.Stock) + $($s.Held)" ($null -ne $stock -and $stock -ge 0 -and $stock + $s.Held -eq $Run.Stock)
    Add-Check $name '2a' 'sold_quantity = suất đang giữ, không vượt tổng' "bằng nhau, <= $($Run.Stock)" "sold $($s.Sold), giữ $($s.Held)" ($s.Sold -eq $s.Held -and $s.Sold -le $s.Total -and $s.Total -eq $Run.Stock)
    Add-Check $name '2b' 'Số suất bán ra và còn lại trên Redis đúng kịch bản' "bán $wantSlots, còn $($Run.Stock - $wantSlots)" "bán $($s.Sold), còn $($s.Stock)" ($s.Sold -eq $wantSlots -and $stock -eq $Run.Stock - $wantSlots)
    Add-Check $name '3' 'Mỗi khách tối đa một lượt giữ; fs:buyers = số lượt giữ' "$wantReservations lượt, $wantReservations khách, fs:buyers $wantReservations" "$($s.Reservations) lượt, $($s.Holders) khách, fs:buyers $($s.Buyers)" ($s.Reservations -eq $wantReservations -and $s.Holders -eq $s.Reservations -and $s.Buyers -eq "$($s.Reservations)")

    # 4: khách k6 thấy mua được <-> khách có lượt giữ
    $bought = @{}; foreach ($c in $Customers) { if ($c.o -eq 'BOUGHT') { $bought["$($c.c)"] = $true } }
    $holding = @{}; $created = @{}
    foreach ($line in $rows) { $p = $line.Split('|'); if ($p[3] -ne 'RELEASED') { $holding[$p[1]] = $true }; $created[$p[0]] = [long]$p[4] }
    $onlyK6 = @($bought.Keys | Where-Object { -not $holding.ContainsKey($_) } | Sort-Object)
    $onlyDb = @($holding.Keys | Where-Object { -not $bought.ContainsKey($_) } | Sort-Object)
    $detail = "$($bought.Count) và $($holding.Count)"
    if ($onlyK6.Count) { $detail += "; chỉ k6 thấy: $($onlyK6 -join ' ')" }
    if ($onlyDb.Count) { $detail += "; chỉ có trong cơ sở dữ liệu: $($onlyDb -join ' ')" }
    Add-Check $name '4' 'Khách k6 thấy mua được = khách có lượt giữ' 'khớp từng khách' $detail ($onlyK6.Count -eq 0 -and $onlyDb.Count -eq 0)

    # 5: đúng một đơn FLASH_SALE cho mỗi lượt giữ, chờ tối đa 60 giây
    $script:orders = @()
    Wait-Until 60 2 { $script:orders = @(Read-Orders $Run.From $Run.To); $script:orders.Count -ge $rows.Count } | Out-Null
    $byReservation = @{}; $wrong = 0
    $lag = New-Object System.Collections.Generic.List[double]
    foreach ($line in $script:orders) {
        $p = $line.Split('|')
        if ($p[1] -ne 'FLASH_SALE' -or -not $created.ContainsKey($p[0])) { $wrong++; continue }
        $byReservation[$p[0]] = 1 + [int]$byReservation[$p[0]]
        $lag.Add([double]$p[5] - $created[$p[0]])
    }
    $missing = @($created.Keys | Where-Object { -not $byReservation.ContainsKey($_) }).Count
    $double = @($byReservation.Values | Where-Object { $_ -gt 1 }).Count
    Add-Check $name '5' 'Mỗi lượt giữ có đúng một đơn FLASH_SALE trong 60 giây' "$($rows.Count) đơn, thiếu 0, trùng 0, lạ 0" "$($script:orders.Count) đơn, thiếu $missing, trùng $double, lạ $wrong" ($missing -eq 0 -and $double -eq 0 -and $wrong -eq 0)
    $Metrics.reservationToOrderMs = Get-Stats $lag.ToArray()

    # 6: outbox đã phát hết, topic thông điệp hỏng không tăng
    $outboxSql = "/* outbox */ select count(*) filter (where status = 'SENT'), count(*) filter (where status = 'PENDING'), count(*) filter (where status = 'FAILED') from outbox_events " +
        "where aggregate_type = 'FlashSaleReservation' and aggregate_id in (select id::text from flash_sale_reservations where item_id = $($Run.ItemId))"
    $script:outbox = ''
    Wait-Until 60 2 { $script:outbox = Read-DbRow 'flashsale' $outboxSql; $script:outbox -eq "$($rows.Count)|0|0" } | Out-Null
    Add-Check $name '6a' 'Outbox của lần chạy: SENT|PENDING|FAILED' "$($rows.Count)|0|0" $script:outbox ($script:outbox -eq "$($rows.Count)|0|0")
    $dead = @($deadLetterTopics | ForEach-Object { Get-RecordCount $_ })
    Add-Check $name '6b' 'Hai topic thông điệp hỏng không tăng' "$($script:deadBefore -join ', ')" "$($dead -join ', ')" (($dead -join ',') -eq ($script:deadBefore -join ','))
    $left = (Read-ItemState $Run.ItemId).SecondsLeft
    Add-Check $name '6c' 'Kiểm xong trước khi hết hạn giữ suất' 'còn > 0 giây' "còn $left giây" ($left -gt 0)

    # Chuẩn đạt về phía khách
    $noResult = [int]$Metrics.outcomes['NO_RESULT']
    Add-Check $name 'K1' 'Mọi khách có kết quả cuối trong 60 giây' "$($Run.Customers) khách, 0 chưa có" "$(@($Customers).Count) khách, $noResult chưa có" ($noResult -eq 0 -and @($Customers).Count -eq $Run.Customers) 'criterion'
    $bad5xx = 0; foreach ($k in $Metrics.requestsByKind.Keys) { if ($k -match '^5\d\d_' -and $k -notmatch '^503_') { $bad5xx += $Metrics.requestsByKind[$k].count } }
    Add-Check $name 'K2' 'Không có 5xx nào ngoài 503' '0' "$bad5xx" ($bad5xx -eq 0) 'criterion'
    return
}

# Trả tiền giả lập và quán xác nhận $Run.Pay đơn đầu tiên, trước khi hết hạn giữ.
function Invoke-Payments($Run, $CustomerTokens) {
    $chosen = @($script:orders | Select-Object -First $Run.Pay | ForEach-Object { $p = $_.Split('|'); @{ Order = [long]$p[2]; Customer = $p[3] } })
    $ids = ($chosen | ForEach-Object { $_.Order }) -join ','
    $countSql = { param($Status) "/* order-status */ select count(*) from orders where id in ($ids) and status = '$Status'" }
    Write-Host "  Trả tiền giả lập và xác nhận $($chosen.Count) đơn..."
    $paid = 0
    foreach ($o in $chosen) {
        $token = $CustomerTokens[$o.Customer]
        # Phải lấy liên kết thì mới có giao dịch để trả; chỉ xem mã trạng thái, không giữ liên kết
        $linked = Wait-Until 20 1 { (Invoke-Api 'POST' "payment-service/payments/orders/$($o.Order)/payment-link" $null $token).Status -eq 201 }
        if ($linked -and (Invoke-Api 'POST' "payment-service/payments/orders/$($o.Order)/mock-result" ([ordered]@{ outcome = 'SUCCESS' }) $token).Status -eq 200) { $paid++ }
    }
    $waiting = Wait-Until 40 2 { (Read-DbRow 'order' (& $countSql 'PENDING_CONFIRMATION')) -eq "$($chosen.Count)" }
    if ($waiting) {
        foreach ($o in $chosen) {
            Wait-Until 10 1 { @(200, 409) -contains (Invoke-Api 'POST' "order-service/merchant/orders/$($o.Order)/confirm" $null (Get-OwnerToken)).Status } | Out-Null
        }
    }
    $confirmed = Read-DbRow 'order' (& $countSql 'CONFIRMED')
    Add-Check $Run.Name '7a' 'Trả tiền giả lập và quán xác nhận trước hạn giữ' "$($Run.Pay) đơn CONFIRMED" "trả $paid, CONFIRMED $confirmed" ($confirmed -eq "$($Run.Pay)")
}

# Bước kiểm 7: chờ suất chưa trả tiền hoàn hết rồi so lại.
function Test-Release($Run, $Metrics) {
    $keep = $Run.Pay * $Run.Quantity
    $script:itemState = Read-ItemState $Run.ItemId
    $limit = [int][math]::Max($script:itemState.SecondsLeft, 0) + 240
    Write-Host "  Chờ suất chưa trả tiền của $($Run.Name) hoàn hết (tối đa $limit giây)..."
    Wait-Until $limit 5 { $script:itemState = Read-ItemState $Run.ItemId; $script:itemState.Held -le $keep } { "còn $($script:itemState.Held - $keep) suất chưa hoàn" } | Out-Null
    $s = Read-ItemState $Run.ItemId
    $want = "còn $($Run.Stock - $keep), sold $keep, fs:buyers $($Run.Pay)"
    $have = "còn $($s.Stock), sold $($s.Sold), fs:buyers $($s.Buyers)"
    Add-Check $Run.Name '7' 'Suất chưa trả tiền hoàn đủ, Redis và sold_quantity khớp' $want $have ($want -eq $have -and $s.Held -eq $keep)
    $rows = @(Read-Reservations $Run.ItemId)
    $delays = New-Object System.Collections.Generic.List[double]
    foreach ($line in $rows) { $p = $line.Split('|'); if ($p[5] -ne '') { $delays.Add([double]$p[5]) } }
    $Metrics.releaseAfterExpiryMs = Get-Stats $delays.ToArray()
    Save-Lines "$($Run.Name)-luot-giu.csv" (@('reservation_id|customer_id|quantity|status|created_at_ms|released_after_expiry_ms|release_reason') + $rows)
}

# ---------------------------------------------------------------------------------------------------------------
# Một lần chạy
# ---------------------------------------------------------------------------------------------------------------
function Invoke-Run($Run) {
    $name = $Run.Name
    Write-Host ''
    Write-Host "== $name`: $($Run.Customers) khách, $($Run.Stock) suất, mỗi khách $($Run.Quantity) suất, $($Run.Burst) yêu cầu đầu cùng lúc" -ForegroundColor Cyan
    $left = [int](Read-DbRow 'flashsale' "/* session-left */ select floor(extract(epoch from end_at - now())) from flash_sale_sessions where id = $($script:sessionId) and status = 'ACTIVE'")
    if ($left -lt 75) { throw "Phiên chỉ còn $left giây, không đủ cho lần $name." }

    $dir = Join-Path $tmpDir $name
    $in = Join-Path $dir 'in'; $out = Join-Path $dir 'out'
    New-Item -ItemType Directory -Path $in, $out | Out-Null
    $tokenFile = Join-Path $in 'tokens.json'
    Copy-Item (Join-Path $PSScriptRoot 'purchase.js') $in
    & node (Join-Path $PSScriptRoot 'mint-tokens.mjs') --key (Join-Path $repoRoot 'secrets\jwt-private.pem') --from $Run.From --count $Run.Customers --ttl $tokenTtlSeconds --out $tokenFile | ForEach-Object { Write-Host "  $_" }
    if ($LASTEXITCODE -ne 0) { throw 'Không ký được token.' }

    $csv = Join-Path $dir 'stats.csv'
    Remove-Item -LiteralPath (Join-Path $tmpDir 'stop-stats') -Force -ErrorAction SilentlyContinue
    $script:statsJob = Start-Job -ScriptBlock $statsLoop -ArgumentList $csv, (Join-Path $tmpDir 'stop-stats')
    Wait-Until 20 1 { (Test-Path -LiteralPath $csv) -and (Get-Item -LiteralPath $csv).Length -gt 60 } | Out-Null

    $script:k6Container = "load-test-k6-$stamp-$name".ToLowerInvariant()
    $firedAt = ConvertTo-Iso ([DateTime]::UtcNow)
    & docker run --rm --pull never --name $script:k6Container --network $network -v "${in}:/in:ro" -v "${out}:/out" `
        -e 'TOKENS_FILE=/in/tokens.json' -e 'OUT_DIR=/out' -e "BASE_URL=$k6Gateway" -e "ITEM_ID=$($Run.ItemId)" `
        -e "QUANTITY=$($Run.Quantity)" -e "CUSTOMERS=$($Run.Customers)" -e "BURST=$($Run.Burst)" `
        $K6Image run --quiet --no-usage-report --log-format raw --log-output 'file=/out/k6.log' --console-output /out/customers.ndjson /in/purchase.js
    $k6Exit = $LASTEXITCODE
    $script:k6Container = ''
    Stop-StatsJob
    # Token để trả tiền thì giữ trong bộ nhớ, tệp xóa ngay
    $customerTokens = @{}
    if ($Run.Pay -gt 0) { foreach ($t in ([System.IO.File]::ReadAllText($tokenFile) | ConvertFrom-Json)) { $customerTokens["$($t.id)"] = $t.token } }
    Remove-Item -LiteralPath $tokenFile -Force
    $lines = @(); $customerFile = Join-Path $out 'customers.ndjson'
    if (Test-Path -LiteralPath $customerFile) { $lines = @([System.IO.File]::ReadAllLines($customerFile) | Where-Object { $_.StartsWith('{') }) }
    Save-Lines "$name-khach.ndjson" $lines
    Copy-Item $csv (Join-Path $outDir "$name-docker-stats.csv")
    foreach ($f in @('k6-summary.json', 'k6.log')) {
        $path = Join-Path $out $f
        if ((Test-Path -LiteralPath $path) -and (Get-Item -LiteralPath $path).Length -gt 0) { Copy-Item $path (Join-Path $outDir "$name-$f") }
    }
    if ($k6Exit -ne 0 -or $lines.Count -eq 0) { throw "k6 của lần $name thoát mã $k6Exit, có $($lines.Count) dòng khách. Xem $name-k6.log trong thư mục kết quả." }

    $customers = @($lines | ForEach-Object { $_ | ConvertFrom-Json })
    $metrics = Measure-Customers $customers
    $metrics.containers = Measure-Containers $csv
    $record = [ordered]@{ run = $name; warmup = ($name -eq 'W'); itemId = $Run.ItemId; dish = $Run.Dish; plan = [ordered]@{ customers = $Run.Customers; stock = $Run.Stock; maxPerCustomer = $Run.Max; quantity = $Run.Quantity; burst = $Run.Burst; pay = $Run.Pay }; startedAt = $firedAt; metrics = $metrics }
    $script:runs.Add($record)
    $f = $metrics.timeToFinalMs; $l = $metrics.latencyAllMs
    Write-Host ('  {0} yêu cầu trong {1:0.0} giây; độ trễ p50 {2} p95 {3} p99 {4} ms; khách có kết quả p50 {5} p95 {6} lớn nhất {7} ms' -f $metrics.requests, ($metrics.firingMs / 1000), $l.p50, $l.p95, $l.p99, $f.p50, $f.p95, $f.max)
    Write-Host ('  ' + (($metrics.requestsByKind.Keys | ForEach-Object { "$_ $($metrics.requestsByKind[$_].count)" }) -join ', '))

    # Yêu cầu k6 bỏ chờ có thể còn chạy nốt ở service
    Start-Sleep -Seconds 3
    Test-Run $Run $customers $metrics
    Save-Json "$name-so-do.json" $record
    if ($script:broken) { Save-Lines "$name-luot-giu.csv" (@('reservation_id|customer_id|quantity|status|created_at_ms|released_after_expiry_ms|release_reason') + @(Read-Reservations $Run.ItemId)); return }
    if ($Quick) { return }
    if ($Run.Pay -gt 0) { Invoke-Payments $Run $customerTokens; $customerTokens = $null }
    if ($script:broken) { return }
    Test-Release $Run $metrics
    Save-Json "$name-so-do.json" $record
}

# ---------------------------------------------------------------------------------------------------------------
# 0. Điều kiện
# ---------------------------------------------------------------------------------------------------------------
Write-Host '== Điều kiện' -ForegroundColor Cyan
if ([string]::IsNullOrEmpty($env:SEED_PASSWORD) -or [string]::IsNullOrEmpty($env:SMOKE_ADMIN_PASSWORD)) {
    Stop-Precondition 'Thiếu mật khẩu: đặt SEED_PASSWORD (chủ quán mẫu) và SMOKE_ADMIN_PASSWORD (Admin).'
}
if (-not (Get-Command node -ErrorAction SilentlyContinue)) { Stop-Precondition 'Không có Node trong PATH.' }
$ErrorActionPreference = 'Continue'
$imageId = [string](@(& docker image inspect --format '{{.Id}}' $K6Image 2>$null)[0])
$imageOk = $LASTEXITCODE -eq 0
$ErrorActionPreference = 'Stop'
if (-not $imageOk) { Stop-Precondition "Chưa có image $K6Image trên máy (docker pull $K6Image)." }

$containers = @{}
foreach ($line in (Read-Container 'danh sách container' @('compose', 'ps', '--format', '{{.Service}}|{{.Name}}|{{.Health}}'))) { $p = $line.Split('|'); $containers[$p[0]] = @{ Name = $p[1]; Health = $p[2] } }
$needed = @('postgres', 'redis', 'kafka', 'discovery-server', 'api-gateway', 'identity-service', 'restaurant-service', 'order-service', 'payment-service', 'flashsale-service')
$down = @($needed | Where-Object { -not $containers.ContainsKey($_) -or $containers[$_].Health -ne 'healthy' })
if ($down.Count -gt 0) { Stop-Precondition "Container chưa healthy: $($down -join ', ')." }

$config = [ordered]@{}
$different = @()
foreach ($service in $expectedConfig.Keys) {
    $values = @{}
    # Chỉ giữ các biến trong danh sách trên; biến khác (có bí mật) không được in hay ghi
    foreach ($line in (Read-Container "cấu hình $service" @('inspect', '--format', '{{range .Config.Env}}{{println .}}{{end}}', $containers[$service].Name))) {
        $i = $line.IndexOf('='); if ($i -gt 0 -and $expectedConfig[$service].Contains($line.Substring(0, $i))) { $values[$line.Substring(0, $i)] = $line.Substring($i + 1) }
    }
    foreach ($k in $expectedConfig[$service].Keys) {
        $config[$k] = $values[$k]
        if ($values[$k] -ne $expectedConfig[$service][$k]) { $different += "$service $k = $($values[$k]) (mặc định $($expectedConfig[$service][$k]))" }
    }
}
if ($different.Count -gt 0) { Stop-Precondition "Cấu hình khác mặc định: $($different -join '; ')." }

foreach ($path in @('restaurant-service/restaurants?size=1', 'flashsale-service/sessions')) {
    $r = Invoke-Api 'GET' $path
    if ($r.Status -ne 200) { Stop-Precondition "Gateway chưa gọi được $path ($(Describe $r))." }
}
try {
    Get-AdminToken | Out-Null; Get-OwnerToken | Out-Null
    $script:deadBefore = @($deadLetterTopics | ForEach-Object { Get-RecordCount $_ })
    # Dải khách riêng cho lần chạy này: mỗi phút một khối 10.000 mã, kể từ 2026-12-01
    $from = $firstCustomer + [long][math]::Floor(([DateTime]::UtcNow - [DateTime]::new(2026, 12, 1, 0, 0, 0, [DateTimeKind]::Utc)).TotalMinutes) * 10000
    foreach ($run in $plan) { $run.From = $from; $run.To = $from + $run.Customers - 1; $from += 1000 }
    $low = $plan[0].From; $high = $plan[-1].To
    $clash = [long](Read-DbRow 'identity' "/* real-users */ select count(*) from users where id >= $firstCustomer") +
        [long](Read-DbRow 'order' "/* used-orders */ select count(*) from orders where customer_id between $low and $high") +
        [long](Read-DbRow 'flashsale' "/* used-reservations */ select count(*) from flash_sale_reservations where customer_id between $low and $high")
    if ($clash -ne 0) { throw "Dải mã khách $low đến $high trùng dữ liệu đã có." }
    $before = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
    $dbNow = [long](Read-DbRow 'flashsale' '/* clock */ select floor(extract(epoch from clock_timestamp()) * 1000)::bigint')
    $after = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
    $skew = [long]($dbNow - ($before + $after) / 2)
    if ([math]::Abs($skew) -gt 5000) { throw "Đồng hồ của Docker lệch máy host $skew mili giây." }
} catch { Stop-Precondition "$($_.Exception.Message)" }

$me = Invoke-Api 'GET' 'restaurant-service/restaurants/me' $null (Get-OwnerToken)
$menu = if ($me.Status -eq 200) { Invoke-Api 'GET' "restaurant-service/restaurants/$($me.Json.id)/menu" } else { $me }
if ($menu.Status -ne 200) { Stop-Precondition "Không đọc được thực đơn của $owner ($(Describe $menu))." }
$dishes = @($menu.Json.categories | ForEach-Object { $_.dishes } | Where-Object { $_.available -and $_.price -gt 1 } | Sort-Object id)
if ($dishes.Count -lt $plan.Count) { Stop-Precondition "$owner chỉ có $($dishes.Count) món đang bán, cần $($plan.Count)." }

New-Item -ItemType Directory -Path $tmpDir, $outDir -Force | Out-Null
$dockerInfo = ([string](Read-Container 'thông tin Docker' @('info', '--format', '{{.NCPU}}|{{.MemTotal}}|{{.OperatingSystem}}'))).Split('|')
Save-Json 'moi-truong.json' ([ordered]@{
    startedAt = ConvertTo-Iso ([DateTime]::UtcNow)
    mode = if ($Quick) { 'Quick' } else { 'đầy đủ' }
    commit = [string](& git rev-parse --short HEAD)
    host = [ordered]@{ cpu = [string](Get-CimInstance Win32_Processor | Select-Object -First 1).Name; logicalProcessors = [Environment]::ProcessorCount; memoryGiB = [math]::Round((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory / 1GB, 1); os = [string](Get-CimInstance Win32_OperatingSystem).Caption }
    docker = [ordered]@{ version = [string](Read-Container 'phiên bản Docker' @('version', '--format', '{{.Server.Version}}')); cpus = [int]$dockerInfo[0]; memoryGiB = [math]::Round([double]$dockerInfo[1] / 1GB, 1); os = $dockerInfo[2] }
    k6 = [ordered]@{ image = $K6Image; id = $imageId }
    config = $config
    dockerClockMinusHostMs = $skew
    customerIds = "$low đến $high"
})
Write-Host "  Đủ điều kiện. Kết quả thô: $outDir"

# ---------------------------------------------------------------------------------------------------------------
# 1. Phiên và món; 2. các lần chạy; 3. đối soát
# ---------------------------------------------------------------------------------------------------------------
$exitCode = 1
$stopReason = $null
$failed = @()
$finished = $false
try {
    Write-Host '== Phiên' -ForegroundColor Cyan
    $startAt = [DateTime]::UtcNow.AddSeconds($startInSeconds)
    $sessionName = 'Load test ' + [DateTime]::Now.ToString('HH:mm dd/MM', $inv)
    $r = Invoke-Api 'POST' 'flashsale-service/admin/sessions' ([ordered]@{ name = $sessionName; startAt = (ConvertTo-Iso $startAt); endAt = (ConvertTo-Iso $startAt.AddMinutes($sessionMinutes)) }) (Get-AdminToken)
    if ($r.Status -eq 409 -and $r.Json.code -eq 'SESSION_OVERLAP') {
        $o = $r.Json.details.overlapping
        throw "Khung giờ chồng phiên '$($o.name)' (id $($o.id)), $($o.startAt) đến $($o.endAt) (UTC). Chờ phiên đó kết thúc rồi chạy lại."
    }
    if ($r.Status -ne 201) { throw "Không tạo được phiên ($(Describe $r))." }
    $script:sessionId = [long]$r.Json.id
    $script:progress = "đã tạo phiên $($script:sessionId)"
    for ($i = 0; $i -lt $plan.Count; $i++) {
        $run = $plan[$i]; $dish = $dishes[$i]
        $run.Dish = [string]$dish.name
        $sale = [long][math]::Max([math]::Floor([double]$dish.price * 0.7), 1)
        $item = Invoke-Api 'POST' 'flashsale-service/merchant/items' ([ordered]@{ sessionId = $script:sessionId; dishId = [long]$dish.id; salePrice = $sale; totalQuantity = $run.Stock; maxPerCustomer = $run.Max }) (Get-OwnerToken)
        if ($item.Status -ne 201) { throw "Không đăng ký được món cho lần $($run.Name) ($(Describe $item))." }
        $run.ItemId = [long]$item.Json.id
        $ok = Invoke-Api 'POST' "flashsale-service/admin/items/$($run.ItemId)/approve" @{} (Get-AdminToken)
        if ($ok.Status -ne 200) { throw "Không duyệt được món cho lần $($run.Name) ($(Describe $ok))." }
    }
    Write-Host "  Phiên '$sessionName' (id $($script:sessionId)), $($plan.Count) món. Chờ mở..."
    $stockKeys = @($plan | ForEach-Object { "fs:stock:$($_.ItemId)" })
    $open = Wait-Until ($startInSeconds + 60) 2 {
        (Read-DbRow 'flashsale' "/* session-status */ select status from flash_sale_sessions where id = $($script:sessionId)") -eq 'ACTIVE' -and (Read-Redis (@('EXISTS') + $stockKeys)) -eq "$($plan.Count)"
    }
    if (-not $open) { throw 'Phiên không mở hoặc món chưa nạp đủ vào Redis.' }
    $script:progress = "phiên $($script:sessionId) đang mở, chưa chạy lần nào"

    foreach ($run in $plan) {
        $script:progress = "đang ở lần $($run.Name)"
        Invoke-Run $run
        if ($script:broken) { throw "SAI TÍNH ĐÚNG ở lần $($run.Name): dừng, giữ nguyên dữ liệu, không chạy lần sau." }
        $script:progress = "xong lần $($run.Name)"
    }

    if (-not $Quick) {
        Write-Host ''
        Write-Host '== Đối soát sau khi phiên kết thúc' -ForegroundColor Cyan
        $script:progress = 'đã chạy hết các lần, đang chờ đối soát'
        $sessionLeft = "/* session-end */ select floor(extract(epoch from end_at - now())), reconciled_at is not null from flash_sale_sessions where id = $($script:sessionId)"
        $script:ending = (Read-DbRow 'flashsale' $sessionLeft).Split('|')
        $limit = [int][math]::Max([long]$script:ending[0], 0) + $reconcileSeconds + 120
        $done = Wait-Until $limit 10 { $script:ending = (Read-DbRow 'flashsale' $sessionLeft).Split('|'); $script:ending[1] -eq 't' } { "chờ đối soát, còn khoảng $([math]::Max([long]$script:ending[0] + $reconcileSeconds, 0)) giây" }
        $lines = @(Read-Db 'flashsale' ("/* reconciliations */ select i.id, c.total_quantity, c.redis_remaining, c.db_active_count, c.difference from flash_sale_items i " +
            "left join flash_sale_reconciliations c on c.item_id = i.id where i.session_id = $($script:sessionId) order by i.id, c.id"))
        Save-Lines 'doi-soat.csv' (@('item_id|total_quantity|redis_remaining|db_active_count|difference') + $lines)
        foreach ($run in $plan) {
            $want = "$($run.Stock)|$($run.Stock - $run.Pay * $run.Quantity)|$($run.Pay * $run.Quantity)|0"
            $have = (@($lines | Where-Object { $_.StartsWith("$($run.ItemId)|") } | ForEach-Object { $_.Substring($_.IndexOf('|') + 1) }) -join '; ')
            Add-Check $run.Name '8' 'Đối soát: tổng|còn trên Redis|chưa hoàn|lệch' $want $have ($done -and $want -eq $have)
        }
    }
    $finished = $true
    $script:progress = 'chạy hết'
} catch {
    Write-Host ''
    Write-Host "DỪNG: $($_.Exception.Message)" -ForegroundColor Red
    Write-Host "Đã tới: $($script:progress)." -ForegroundColor Yellow
    $stopReason = [string]$_.Exception.Message
} finally {
    # Chạy cả khi bấm Ctrl+C: bỏ token trước, rồi mới tới việc khác
    if (Test-Path -LiteralPath $tmpDir) { Get-ChildItem -LiteralPath $tmpDir -Recurse -Filter 'tokens.json' | Remove-Item -Force }
    $ErrorActionPreference = 'Continue'
    if ($script:k6Container) { & docker rm -f $script:k6Container 2>$null | Out-Null }
    Stop-StatsJob
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    if ($script:sessionId -gt 0 -and -not $finished) {
        try {
            $state = (Read-DbRow 'flashsale' "/* session-version */ select status, version from flash_sale_sessions where id = $($script:sessionId)").Split('|')
            if ($state[0] -eq 'SCHEDULED') {
                $c = Invoke-Api 'POST' "flashsale-service/admin/sessions/$($script:sessionId)/cancel" ([ordered]@{ reason = 'Load test dừng giữa chừng'; version = [int]$state[1] }) (Get-AdminToken)
                Write-Host "Hủy phiên $($script:sessionId): $(Describe $c)." -ForegroundColor Yellow
            } else { Write-Host "Phiên $($script:sessionId) đang $($state[0]), không hủy được; để nguyên." -ForegroundColor Yellow }
        } catch { Write-Host "Chưa kiểm được trạng thái phiên $($script:sessionId): $($_.Exception.Message)" -ForegroundColor Red }
    }
    $failed = @($script:checks | Where-Object { -not $_.ok })
    Save-Json 'ket-qua-kiem.json' ([ordered]@{ finished = $finished; reached = $script:progress; stopReason = $stopReason; sessionId = $script:sessionId; passed = $script:checks.Count - $failed.Count; failed = $failed.Count; checks = $script:checks.ToArray() })
}

Write-Host ''
Write-Host '================ KẾT QUẢ ================' -ForegroundColor Cyan
foreach ($record in $script:runs) {
    $m = $record.metrics
    Write-Host ('  {0,-3} {1,5} yêu cầu  {2,7} yêu cầu/giây  p95 {3} ms  khách p95 {4} ms  suất cuối bán lúc {5} ms' -f $record.run, $m.requests, $m.requestsPerSecond, $m.latencyAllMs.p95, $m.timeToFinalMs.p95, $m.lastPurchaseMs)
}
foreach ($x in $failed) { Write-Host "  [TRƯỢT] $($x.run)-$($x.id) $($x.check) | mong đợi: $($x.expected) | thực tế: $($x.actual)" -ForegroundColor Red }
Write-Host "Bước kiểm: $($script:checks.Count - $failed.Count) đạt, $($failed.Count) trượt. Kết quả thô: $outDir"
if ($script:sessionId -gt 0) {
    $items = "select id from flash_sale_items where session_id = $($script:sessionId)"
    $orderFilter = "customer_id between $low and $high"
    Write-Host ''
    Write-Host 'Dữ liệu được giữ nguyên. Lệnh dọn, CHỈ chạy khi đã đọc xong kết quả và phiên đã đối soát:' -ForegroundColor Cyan
    Write-Host "  docker compose exec -T postgres psql -U flashsale_svc -d flashsale_db -c `"begin; delete from outbox_events where (aggregate_type = 'FlashSaleSession' and aggregate_id = '$($script:sessionId)') or (aggregate_type = 'FlashSaleReservation' and aggregate_id in (select id::text from flash_sale_reservations where item_id in ($items))); delete from flash_sale_reconciliations where item_id in ($items); delete from flash_sale_reservations where item_id in ($items); delete from flash_sale_items where session_id = $($script:sessionId); delete from flash_sale_sessions where id = $($script:sessionId); commit;`""
    Write-Host "  docker compose exec -T postgres psql -U order_svc -d order_db -c `"begin; delete from outbox_events where aggregate_id in (select id::text from orders where $orderFilter); delete from orders where $orderFilter; commit;`""
    $payments = "select id from payments where $orderFilter"
    Write-Host "  docker compose exec -T postgres psql -U payment_svc -d payment_db -c `"begin; delete from vnpay_ipn_logs where txn_ref in (select txn_ref from payment_transactions where payment_id in ($payments)); delete from outbox_events where aggregate_type = 'Payment' and aggregate_id in (select order_id::text from payments where $orderFilter); delete from refunds where payment_id in ($payments); delete from payments where $orderFilter; commit;`""
    Write-Host '  (bản ghi Kafka và processed_events ở lại)'
}
if ($finished -and $failed.Count -eq 0) { $exitCode = 0 }
exit $exitCode
