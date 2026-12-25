<#
.SYNOPSIS
  Smoke cho đường mua Flash Sale (tính năng 014, quickstart.md mục 3): giữ suất, từ chối đúng mã, giới hạn tốc độ của Gateway,
  sự kiện FlashSaleReserved lên Kafka, và (tùy chọn) Kafka dừng thì vẫn mua được.

.DESCRIPTION
  Điều kiện: Docker Compose đang chạy với hồ sơ gateway, image flashsale-service và api-gateway đã dựng lại từ mã của 014;
  dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (chủ quán mau.quan01 có ít nhất hai món còn bán); Admin có sẵn
  admin@giaodoan.local. Script KHÔNG tự khởi động hay dựng lại service và KHÔNG nạp dữ liệu mẫu.

  Script GHI dữ liệu: một phiên riêng (tên bắt đầu bằng 'Smoke014'), hai món đăng ký, hai tài khoản khách mới. Cuối script tự
  dọn phiên, đăng ký, lượt giữ, dòng outbox và khóa Redis CỦA PHIÊN ĐÓ (tắt bằng -KeepData). Hai tài khoản khách và các thông
  điệp đã lên topic thì ở lại vì không có đường xóa.

  Mật khẩu chỉ nằm trong bộ nhớ (SEED_PASSWORD, SMOKE_ADMIN_PASSWORD; mật khẩu khách sinh ngẫu nhiên). Không in mật khẩu,
  token, thông tin nhận hàng hay nội dung thông điệp Kafka.

  Các bước (món A: 3 suất, tối đa 2 mỗi khách; món B: 1 suất, tối đa 1):
    - V0 điều kiện: mật khẩu, Eureka, Gateway, Redis, PostgreSQL.
    - V1 đăng nhập, tạo phiên bắt đầu sau 60 giây, đăng ký và duyệt hai món, đăng ký hai khách.
    - V2 chờ phiên ACTIVE; khách 1 mua A 2 suất → 201; mua lại → 409 ALREADY_RESERVED kèm đúng lượt giữ.
    - V3 khách 2 mua A: 3 suất → 409 LIMIT_EXCEEDED; 2 suất → 409 SOLD_OUT; 1 suất → 201.
    - V4 không token → 401; MERCHANT → 403; 8 yêu cầu cùng lúc của một khách → có 429, còn lại 409.
    - V5 cơ sở dữ liệu, topic flashsale-events và nhật ký của service.
    - V6 (chỉ khi có -StopKafka) dừng Kafka, khách 2 mua B → 201, dòng PENDING; bật lại Kafka → SENT.
    - V7 dọn.

  Thoát với mã 0 nếu mọi bước đạt, 1 nếu có bước không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER Eureka
  Địa chỉ discovery-server. Mặc định http://localhost:8761.

.PARAMETER SeedPassword
  Mật khẩu của chủ quán mẫu. Mặc định biến môi trường SEED_PASSWORD. Không in ra.

.PARAMETER AdminPassword
  Mật khẩu của Admin có sẵn. Mặc định biến môi trường SMOKE_ADMIN_PASSWORD. Không in ra.

.PARAMETER StopKafka
  Mặc định TẮT. Bật thì chạy thêm V6: docker compose stop kafka rồi start kafka (luôn bật lại, kể cả khi bước đó lỗi). Mọi
  service khác dùng Kafka cũng bị gián đoạn trong lúc này.

.PARAMETER KeepData
  Không dọn dữ liệu của phiên thử.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả dạng Markdown vào tệp này.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$Eureka = 'http://localhost:8761',
    [string]$SeedPassword = $env:SEED_PASSWORD,
    [string]$AdminPassword = $env:SMOKE_ADMIN_PASSWORD,
    [switch]$StopKafka,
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
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-014-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho tên phiên và tài khoản thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:block = 'V0'
$script:sessionId = 0
$script:itemIds = New-Object System.Collections.Generic.List[long]
$script:kafkaStopped = $false

$startInSeconds = 60
$lengthSeconds = 420
# Thông tin nhận hàng giả, dùng làm giá trị đánh dấu khi quét nhật ký của service
$marks = @("SMOKETEN$sfx", ('09{0}99' -f $sfx), "SMOKEDUONG$sfx", "SMOKEPHUONG$sfx", "SMOKETINH$sfx")

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (sao từ smoke-013.ps1)
# ---------------------------------------------------------------------------------------------------------------

function Write-TextFile([string]$Text, [string]$Ext = 'txt') {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $Ext)
    [System.IO.File]::WriteAllText($path, $Text, $utf8NoBom)
    return $path
}

# Gọi API bằng curl.exe, trả @{ Status; Text; Json; Error }. KHÔNG dùng cho thân có mật khẩu (xem Invoke-SecretPost).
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

# POST có mật khẩu (đăng nhập): thân chỉ nằm trong bộ nhớ, KHÔNG ghi ra tệp tạm. Chạy được trên PowerShell 5.1 và 7.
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

# Kiểm mã HTTP và (tùy chọn) điều kiện thêm.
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
        Start-Sleep -Milliseconds 1000
    }
}

# Hai món còn bán của quán (thực đơn công khai).
function Get-SellableDishes([long]$RestaurantId, [int]$Count) {
    $menu = Invoke-Api -Method GET -Url "$rsGw/restaurants/$RestaurantId/menu"
    $found = New-Object System.Collections.Generic.List[object]
    if ($menu.Status -ne 200) { return @() }
    foreach ($group in @($menu.Json.categories)) {
        foreach ($d in @($group.dishes)) {
            if ($d.available -and $found.Count -lt $Count) { $found.Add($d) }
        }
    }
    return $found.ToArray()
}

function Invoke-Redis([string[]]$RedisArgs) {
    $out = & docker compose exec -T redis redis-cli @RedisArgs
    if ($LASTEXITCODE -ne 0) { throw "redis-cli lỗi: $($RedisArgs -join ' ')" }
    return (($out | Out-String).Trim())
}
function Invoke-FlashSaleDb([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U flashsale_svc -d flashsale_db -t -A -F '|' -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi (flashsale_db): $Sql" }
    return (($out | Out-String).Trim())
}

function Add-Measure([string]$Text) { $measures.Add($Text) | Out-Null }

# ---------------------------------------------------------------------------------------------------------------
# Hàm của đường mua
# ---------------------------------------------------------------------------------------------------------------

function New-Password { return ('Sm' + [guid]::NewGuid().ToString('N').Substring(0, 14) + '8') }

function New-Order([long]$ItemId, [int]$Quantity) {
    return ([ordered]@{ itemId = $ItemId; quantity = $Quantity; recipientName = $marks[0]; recipientPhone = $marks[1]; deliveryStreet = $marks[2]; deliveryWard = $marks[3]; deliveryProvince = $marks[4] })
}

function Buy($Account, [long]$ItemId, [int]$Quantity) {
    return Invoke-Api -Url "$fsGw/reservations" -Account $Account -Body (New-Order $ItemId $Quantity)
}

# Gửi $Count yêu cầu mua CÙNG LÚC bằng một tiến trình curl; trả danh sách mã HTTP.
function Buy-Parallel($Account, [long]$ItemId, [int]$Count) {
    $bodyFile = Write-TextFile ((New-Order $ItemId 1) | ConvertTo-Json -Compress) 'json'
    $authFile = Write-TextFile ("Authorization: Bearer {0}" -f $Account.Token)
    $curlArgs = @('-s', '--parallel', '--parallel-immediate', '--parallel-max', "$Count", '-X', 'POST', '-H', 'Content-Type: application/json', '-H', ('@' + $authFile), '--data-binary', ('@' + $bodyFile), '-w', '%{http_code}\n')
    for ($i = 0; $i -lt $Count; $i++) { $curlArgs += @('-o', (Join-Path $tmpDir "parallel-$i.body"), "$fsGw/reservations") }
    $codes = @(& curl.exe @curlArgs | Where-Object { $_ -match '^\d{3}$' } | ForEach-Object { [int]$_ })
    Remove-Item -LiteralPath $bodyFile, $authFile -Force -ErrorAction SilentlyContinue
    return $codes
}

function New-Customer([string]$Tag, [string]$PhoneTail) {
    $email = "smoke14$Tag$sfx@example.com"
    $secret = New-Password
    $reg = Invoke-SecretPost "$idGw/auth/register/customer" ([ordered]@{ fullName = "Smoke14 Khach $Tag $sfx"; email = $email; phone = ('09{0}{1}' -f $sfx, $PhoneTail); password = $secret })
    Add-Result "Đăng ký khách thử $Tag" '201' "$($reg.Status)" ($reg.Status -eq 201)
    $login = Login $email $secret
    $token = ''
    if ($login.Status -eq 200) { $token = [string]$login.Json.accessToken }
    Add-Result "Đăng nhập khách thử $Tag" '200, có accessToken' "$($login.Status)" ([bool]$token)
    if (-not $token) { throw 'Không có tài khoản khách thử; dừng các bước sau.' }
    return @{ Token = $token }
}

# Số thông điệp trên topic khớp $Pattern. Chỉ đếm, KHÔNG in nội dung (có thông tin nhận hàng).
function Count-Messages([string[]]$Lines, [string[]]$Patterns) {
    return @($Lines | Where-Object { $line = $_; @($Patterns | Where-Object { $line -notmatch $_ }).Count -eq 0 }).Count
}

function Start-KafkaAgain {
    & docker compose start kafka | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'docker compose start kafka lỗi' }
    $script:kafkaStopped = $false
}

# ---------------------------------------------------------------------------------------------------------------
# Kịch bản
# ---------------------------------------------------------------------------------------------------------------
try {
    Section 'V0' 'điều kiện: mật khẩu, Eureka, Gateway, Redis, PostgreSQL'
    if ([string]::IsNullOrEmpty($SeedPassword) -or [string]::IsNullOrEmpty($AdminPassword)) {
        Write-Host 'Thiếu mật khẩu: đặt SEED_PASSWORD (chủ quán mẫu) và SMOKE_ADMIN_PASSWORD (Admin) hoặc truyền -SeedPassword, -AdminPassword.' -ForegroundColor Red
        exit 2
    }
    $v0 = @()
    $eu = Invoke-Api -Method GET -Url "$Eureka/eureka/apps/FLASHSALE-SERVICE" -Headers @{ 'Accept' = 'application/json' }
    $upCount = 0
    if ($eu.Status -eq 200 -and $null -ne $eu.Json) { $upCount = @(@($eu.Json.application.instance) | Where-Object { $_.status -eq 'UP' }).Count }
    Add-Result 'FLASHSALE-SERVICE có mặt và UP trên Eureka' '200, ≥ 1 bản UP' "$($eu.Status), $upCount bản UP" ($upCount -ge 1)
    $v0 += ($upCount -ge 1)
    $health = Invoke-Api -Method GET -Url "$rsGw/restaurants?size=1"
    Add-Result 'Gateway và restaurant-service trả lời' '200' "$($health.Status)" ($health.Status -eq 200)
    $v0 += ($health.Status -eq 200)
    $redisOk = $false
    try { $redisOk = ((Invoke-Redis @('PING')) -eq 'PONG') } catch { $redisOk = $false }
    Add-Result 'Đọc được Redis qua docker compose exec' 'PONG' $(if ($redisOk) { 'PONG' } else { 'lỗi' }) $redisOk
    $v0 += $redisOk
    $dbOk = $false
    try { $dbOk = ((Invoke-FlashSaleDb 'select 1') -eq '1') } catch { $dbOk = $false }
    Add-Result 'Đọc được flashsale_db qua docker compose exec' '1' $(if ($dbOk) { '1' } else { 'lỗi' }) $dbOk
    $v0 += $dbOk
    if ($v0 -contains $false) {
        Write-Host 'Điều kiện tiên quyết V0 không đủ. Dừng.' -ForegroundColor Red
        exit 2
    }

    Section 'V1' 'đăng nhập, tạo phiên, đăng ký và duyệt hai món, hai khách'
    $la = Login 'admin@giaodoan.local' $AdminPassword
    $lm = Login 'mau.quan01@example.com' $SeedPassword
    Add-Result 'Đăng nhập Admin và chủ quán mẫu' '200, 200' "$($la.Status), $($lm.Status)" (($la.Status -eq 200) -and ($lm.Status -eq 200))
    if ($la.Status -ne 200 -or $lm.Status -ne 200) { Write-Host 'Điều kiện tiên quyết không đủ (tài khoản). Dừng.' -ForegroundColor Red; exit 2 }
    $admin = @{ Token = [string]$la.Json.accessToken }
    $merchant = @{ Token = [string]$lm.Json.accessToken }
    $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $merchant
    $dishes = @()
    if ($me.Status -eq 200) { $dishes = @(Get-SellableDishes ([long]$me.Json.id) 2) }
    if ($dishes.Count -lt 2) { Write-Host 'Quán mẫu không có đủ hai món còn bán. Dừng.' -ForegroundColor Red; exit 2 }

    $startAt = [DateTime]::UtcNow.AddSeconds($startInSeconds)
    $endAt = $startAt.AddSeconds($lengthSeconds)
    $iso = { param($t) $t.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", [System.Globalization.CultureInfo]::InvariantCulture) }
    $created = Invoke-Api -Url "$fsGw/admin/sessions" -Account $admin -Body ([ordered]@{ name = "Smoke014 $sfx"; startAt = (& $iso $startAt); endAt = (& $iso $endAt) })
    Check 'Admin tạo phiên' '201, SCHEDULED' $created 201 { param($x) $x.Json.status -eq 'SCHEDULED' } 'SCHEDULED'
    if ($created.Status -ne 201) { throw 'Không tạo được phiên (khung giờ có thể chồng với phiên khác chưa kết thúc); dừng các bước sau.' }
    $script:sessionId = [long]$created.Json.id

    $limits = @(@{ Total = 3; Max = 2 }, @{ Total = 1; Max = 1 })
    for ($i = 0; $i -lt 2; $i++) {
        $d = $dishes[$i]
        $sale = [long][math]::Floor([double]$d.price * 0.7)
        if ($sale -lt 1 -or $sale -ge [long]$d.price) { $sale = [long]$d.price - 1 }
        $r = Invoke-Api -Url "$fsGw/merchant/items" -Account $merchant -Body ([ordered]@{ sessionId = $script:sessionId; dishId = [long]$d.id; salePrice = $sale; totalQuantity = $limits[$i].Total; maxPerCustomer = $limits[$i].Max })
        if ($r.Status -ne 201) { throw "Không đăng ký được món thứ $($i + 1) (mã $($r.Status)); dừng các bước sau." }
        $script:itemIds.Add([long]$r.Json.id)
        $ap = Invoke-Api -Url "$fsGw/admin/items/$($r.Json.id)/approve" -Account $admin -Body '{}'
        Check "Đăng ký và duyệt món $(@('A', 'B')[$i])" '200, APPROVED' $ap 200 { param($x) $x.Json.status -eq 'APPROVED' } 'APPROVED'
    }
    $itemA = $script:itemIds[0]
    $itemB = $script:itemIds[1]
    $c1 = New-Customer 'a' '14'
    $c2 = New-Customer 'b' '15'

    Section 'V2' 'phiên ACTIVE; khách 1 mua, rồi mua lại'
    $untilStart = [int][math]::Max([math]::Ceiling(($startAt - [DateTime]::UtcNow).TotalSeconds), 0)
    Write-Host "  Chờ tối đa $($untilStart + 40) giây tới khi phiên mở..."
    $open = Wait-Until ($untilStart + 40) { ((Invoke-FlashSaleDb "select status from flash_sale_sessions where id = $($script:sessionId)") -eq 'ACTIVE') -and ((Invoke-Redis @('EXISTS', "fs:stock:$itemA", "fs:stock:$itemB")) -eq '2') }
    Add-Result 'Phiên ACTIVE và cả hai món đã nạp Redis' 'có' $(if ($open.Ok) { 'có' } else { 'không' }) $open.Ok
    if (-not $open.Ok) { throw 'Phiên không mở; dừng các bước sau.' }

    $clock = [System.Diagnostics.Stopwatch]::StartNew()
    $b1 = Buy $c1 $itemA 2
    Add-Measure ("Lượt mua đầu tiên của lần chạy này: mã {0}, {1} ms (gồm cả curl)." -f $b1.Status, $clock.ElapsedMilliseconds)
    Check 'Khách 1 mua A 2 suất' '201, RESERVED, có reservationId và expiresAt' $b1 201 { param($x) ($x.Json.status -eq 'RESERVED') -and $x.Json.reservationId -and $x.Json.expiresAt } 'RESERVED, reservationId, expiresAt'
    if ($b1.Status -ne 201) { throw 'Lượt mua đầu không thành công; các bước sau phụ thuộc nó nên dừng.' }
    $again = Buy $c1 $itemA 1
    Check 'Khách 1 mua lại A' '409, ALREADY_RESERVED, đúng lượt giữ cũ' $again 409 { param($x) ($x.Json.code -eq 'ALREADY_RESERVED') -and ($x.Json.details.reservationId -eq $b1.Json.reservationId) -and ("$($x.Json.details.expiresAt)" -eq "$($b1.Json.expiresAt)") } 'ALREADY_RESERVED, cùng reservationId và expiresAt'

    Section 'V3' 'khách 2: vượt hạn mức, hết suất, rồi lấy suất cuối'
    Check 'Khách 2 mua A 3 suất' '409, LIMIT_EXCEEDED' (Buy $c2 $itemA 3) 409 { param($x) $x.Json.code -eq 'LIMIT_EXCEEDED' } 'LIMIT_EXCEEDED'
    Check 'Khách 2 mua A 2 suất (còn 1)' '409, SOLD_OUT' (Buy $c2 $itemA 2) 409 { param($x) $x.Json.code -eq 'SOLD_OUT' } 'SOLD_OUT'
    $b2 = Buy $c2 $itemA 1
    Check 'Khách 2 mua A 1 suất' '201' $b2 201
    $stockA = Invoke-Redis @('GET', "fs:stock:$itemA")
    Add-Result 'fs:stock của A' '0' $stockA ($stockA -eq '0')

    Section 'V4' 'Gateway: 401, 403, giới hạn tốc độ'
    Check 'Mua không token' '401' (Invoke-Api -Url "$fsGw/reservations" -Body (New-Order $itemA 1)) 401
    Check 'Mua bằng token MERCHANT' '403' (Buy $merchant $itemA 1) 403
    $codes = @(Buy-Parallel $c1 $itemA 8)
    $n429 = @($codes | Where-Object { $_ -eq 429 }).Count
    $n409 = @($codes | Where-Object { $_ -eq 409 }).Count
    Add-Result '8 yêu cầu cùng lúc của khách 1' 'có 429, còn lại 409' "$n429 lần 429, $n409 lần 409, tổng $($codes.Count)" (($codes.Count -eq 8) -and ($n429 -ge 1) -and (($n429 + $n409) -eq 8))

    Section 'V5' 'cơ sở dữ liệu, Kafka, nhật ký'
    $sold = Invoke-FlashSaleDb "select string_agg(sold_quantity::text, ',' order by id) from flash_sale_items where session_id = $($script:sessionId)"
    Add-Result 'sold_quantity của A và B' '3,0' $sold ($sold -eq '3,0')
    $held = Invoke-FlashSaleDb "select string_agg(quantity::text, ',' order by quantity desc) from flash_sale_reservations where item_id = $itemA"
    Add-Result 'Lượt giữ của A (số suất)' '2,1' $held ($held -eq '2,1')
    $reservedIds = @([string]$b1.Json.reservationId, [string]$b2.Json.reservationId)
    $idSql = ($reservedIds | ForEach-Object { "'$_'" }) -join ','
    $sent = Wait-Until 15 { (Invoke-FlashSaleDb "select count(*) from outbox_events where event_type = 'FlashSaleReserved' and aggregate_id in ($idSql) and status = 'SENT'") -eq '2' }
    $rows = Invoke-FlashSaleDb "select count(*) from outbox_events where event_type = 'FlashSaleReserved' and aggregate_id in ($idSql)"
    Add-Result 'Hai dòng outbox FlashSaleReserved, đều SENT' '2 dòng, SENT' "$rows dòng, $(if ($sent.Ok) { 'SENT' } else { 'chưa SENT hết' })" ($sent.Ok -and ($rows -eq '2'))
    $lines = @(& docker compose exec -T kafka sh -c '/opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:19092 --topic flashsale-events --from-beginning --timeout-ms 8000 2>/dev/null')
    $msgReserved = Count-Messages $lines @('"eventType"\s*:\s*"FlashSaleReserved"', ('"sessionId"\s*:\s*{0}\b' -f $script:sessionId))
    $msgStarted = Count-Messages $lines @('"eventType"\s*:\s*"FlashSaleSessionStarted"', ('"sessionId"\s*:\s*{0}\b' -f $script:sessionId))
    $lines = $null
    Add-Result 'Thông điệp của phiên thử trên flashsale-events' '2 FlashSaleReserved, 1 FlashSaleSessionStarted' "$msgReserved, $msgStarted" (($msgReserved -eq 2) -and ($msgStarted -eq 1))

    if ($StopKafka) {
        Section 'V6' 'Kafka dừng: vẫn mua được; Kafka trở lại: sự kiện tới nơi'
        Write-Host '  dừng Kafka: docker compose stop kafka' -ForegroundColor Yellow
        $script:kafkaStopped = $true
        & docker compose stop kafka | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'docker compose stop kafka lỗi' }
        $clock = [System.Diagnostics.Stopwatch]::StartNew()
        $b3 = Buy $c2 $itemB 1
        Add-Measure ("Mua khi Kafka dừng: mã {0}, {1} ms (gồm cả curl)." -f $b3.Status, $clock.ElapsedMilliseconds)
        Check 'Khách 2 mua B khi Kafka dừng' '201' $b3 201
        if ($b3.Status -eq 201) {
            $rowSql = "select status || ',' || retry_count from outbox_events where aggregate_id = '$($b3.Json.reservationId)'"
            $pending = Invoke-FlashSaleDb $rowSql
            Add-Result 'Dòng outbox của B lúc Kafka dừng' 'PENDING,0' $pending ($pending -eq 'PENDING,0')
            Write-Host '  bật lại Kafka: docker compose start kafka' -ForegroundColor Yellow
            Start-KafkaAgain
            $back = Wait-Until 90 { (Invoke-FlashSaleDb $rowSql) -eq 'SENT,0' }
            Add-Result 'Dòng outbox của B sau khi Kafka trở lại' 'SENT, retry_count 0' (Invoke-FlashSaleDb $rowSql) $back.Ok
            Add-Measure ("Kafka trở lại: dòng B SENT sau {0:0.0} giây kể từ lệnh start (gồm thời gian broker khởi động)." -f $back.Seconds)
        }
    } else {
        Add-Measure 'V6 (dừng Kafka) không chạy vì không có -StopKafka.'
    }

    $script:block = 'V5'
    $logText = (& docker compose logs --no-color --no-log-prefix --since $runStartIso flashsale-service | Out-String)
    $leaks = @(($marks + @('recipientPhone', 'payload=')) | Where-Object { $logText.Contains($_) }).Count
    Add-Result 'Nhật ký flashsale-service không có thông tin nhận hàng hay nội dung sự kiện' '0 dấu hiệu, nhật ký không rỗng' "$leaks dấu hiệu, $($logText.Length) ký tự" (($leaks -eq 0) -and ($logText.Trim().Length -gt 0))
    $logText = $null
} catch {
    Add-Crash "Khối $($script:block)" $_
} finally {
    if ($script:kafkaStopped) {
        Write-Host '  bật lại Kafka: docker compose start kafka' -ForegroundColor Yellow
        try { Start-KafkaAgain } catch { Write-Host 'CẢNH BÁO: Kafka có thể vẫn đang dừng. Chạy: docker compose start kafka' -ForegroundColor Red }
    }
    # Chỉ xóa dữ liệu của phiên do chính lần chạy này tạo; theo thứ tự khóa ngoại, trong một giao dịch
    if ($script:sessionId -gt 0 -and -not $KeepData) {
        try {
            Section 'V7' "dọn phiên $($script:sessionId)"
            $s = $script:sessionId
            $items = "select id from flash_sale_items where session_id = $s"
            $clean = "begin; " +
                "delete from outbox_events where (aggregate_type = 'FlashSaleSession' and aggregate_id = '$s') or (aggregate_type = 'FlashSaleReservation' and aggregate_id in (select id::text from flash_sale_reservations where item_id in ($items))); " +
                "delete from flash_sale_reconciliations where item_id in ($items); " +
                "delete from flash_sale_reservations where item_id in ($items); " +
                "delete from flash_sale_items where session_id = $s; " +
                "delete from flash_sale_sessions where id = $s; commit;"
            & docker compose exec -T postgres psql -U flashsale_svc -d flashsale_db -q -v ON_ERROR_STOP=1 -c $clean | Out-Null
            if ($LASTEXITCODE -ne 0) { throw 'psql lỗi khi dọn' }
            $keys = @("fs:session:$s") + @($script:itemIds | ForEach-Object { "fs:item:$_"; "fs:stock:$_"; "fs:buyers:$_" })
            Invoke-Redis (@('DEL') + $keys) | Out-Null
            $left = Invoke-FlashSaleDb "select count(*) from flash_sale_sessions where id = $s"
            $leftKeys = Invoke-Redis (@('EXISTS') + $keys)
            Add-Result 'Phiên thử và khóa Redis đã xóa' '0 dòng, 0 khóa' "$left dòng, $leftKeys khóa" (($left -eq '0') -and ($leftKeys -eq '0'))
        } catch {
            Add-Crash 'Khối V7 (dọn)' $_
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
if ($script:sessionId -gt 0 -and $KeepData) {
    Write-Host "Dữ liệu thử giữ lại (-KeepData): phiên $($script:sessionId), tên bắt đầu bằng 'Smoke014'; đăng ký $($script:itemIds -join ', ')" -ForegroundColor Cyan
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
