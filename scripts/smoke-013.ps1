<#
.SYNOPSIS
  Smoke cho flashsale-service (tính năng 013, SC-009): tạo phiên, đăng ký và duyệt món, nạp Redis, mở phiên đúng giờ, khách
  xem danh sách công khai, đóng phiên, và các kiểm Gateway (405, 403, 401).

.DESCRIPTION
  Điều kiện: Docker Compose đang chạy với hồ sơ gateway (docker compose --profile gateway up -d --build flashsale-service ...);
  api-gateway (cổng 8080), identity-service, restaurant-service và flashsale-service đã đăng ký Eureka; dữ liệu mẫu của
  scripts/seed-sample-data.ps1 đã nạp (chủ quán mau.quan01 có quán và ít nhất hai món còn bán); Admin có sẵn
  admin@giaodoan.local. Script KHÔNG tự khởi động service, KHÔNG nạp hay xóa dữ liệu, KHÔNG dừng hạ tầng. Việc đọc Redis
  (redis-cli) và outbox (psql) đều CHỈ ĐỌC, qua "docker compose exec" chạy từ thư mục gốc repo.

  Nhịp quét và cửa sổ nạp: mặc định của service là 5 giây và 5 phút (đã chốt), đủ cho kịch bản này. Muốn chạy nhanh hơn,
  đặt FLASHSALE_LIFECYCLE_INTERVAL và FLASHSALE_PRELOAD_WINDOW (ví dụ trong .env hoặc biến môi trường) TRƯỚC khi dựng service;
  docker-compose.yml đã truyền hai biến này vào container. Script không sửa mặc định nào của service.

  Mật khẩu chỉ nằm trong bộ nhớ (SEED_PASSWORD của chủ quán mẫu, SMOKE_ADMIN_PASSWORD của Admin); gửi bằng Invoke-WebRequest,
  không ghi tệp tạm, không in. Không có mật khẩu hay token cứng trong script.

  Các bước:
    - V0 điều kiện: mật khẩu có đặt; Eureka thấy FLASHSALE-SERVICE UP; Gateway trả lời; đọc được Redis và PostgreSQL.
    - V1 Gateway: POST /sessions không token → 405 METHOD_NOT_ALLOWED (không phải 401); /internal/x → 403;
      /admin/sessions không token → 401; token MERCHANT vào /admin/sessions → 403; GET /sessions không token → 200.
    - V2 đăng nhập Admin và Merchant; lấy hai món còn bán của quán mẫu.
    - V3 Admin tạo phiên (bắt đầu sau khoảng 90 giây, dài 150 giây) → 201 SCHEDULED; tạo lại khung giờ chồng → 409 SESSION_OVERLAP.
    - V4 Merchant thấy phiên; đăng ký hai món → 201 PENDING; món không tồn tại → 404 DISH_NOT_FOUND; Admin duyệt một, từ chối một.
    - V5 chờ cửa sổ nạp: fs:session, fs:item, fs:stock của món đã duyệt có trong Redis (fs:stock bằng số suất, hạn khóa vào
      khoảng giờ kết thúc cộng một ngày); món bị từ chối không có khóa; khách thấy phiên SCHEDULED, không có remaining.
    - V6 tới giờ bắt đầu: phiên ACTIVE trong vòng một nhịp quét cộng biên độ; khách không token thấy món đã duyệt với remaining
      đúng; đúng một dòng outbox FlashSaleSessionStarted.
    - V7 tới giờ kết thúc: phiên ENDED và biến khỏi danh sách công khai; khóa Redis vẫn còn (xóa theo TTL); vẫn đúng một dòng outbox.

  - Mọi thay đổi dữ liệu đi qua API. Phiên và đăng ký thử được GIỮ LẠI; cuối script IN lệnh dọn (KHÔNG tự chạy).
  - Thoát với mã 0 nếu mọi bước đạt, 1 nếu có bước không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER Eureka
  Địa chỉ discovery-server. Mặc định http://localhost:8761.

.PARAMETER SeedPassword
  Mật khẩu của chủ quán mẫu (như scripts/seed-sample-data.ps1). Mặc định biến môi trường SEED_PASSWORD. Không in ra.

.PARAMETER AdminPassword
  Mật khẩu của Admin có sẵn (admin@giaodoan.local). Mặc định biến môi trường SMOKE_ADMIN_PASSWORD. Không in ra.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả dạng Markdown vào tệp này.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$Eureka = 'http://localhost:8761',
    [string]$SeedPassword = $env:SEED_PASSWORD,
    [string]$AdminPassword = $env:SMOKE_ADMIN_PASSWORD,
    [string]$MarkdownOut = ''
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
$runClock = [System.Diagnostics.Stopwatch]::StartNew()

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$fsGw = "$Gateway/api/flashsale-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-013-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho tên phiên thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:block = 'V0'
$script:sessionId = 0
$script:itemIds = New-Object System.Collections.Generic.List[long]
$admin = $null
$merchant = $null

# Cấu hình của kịch bản: bắt đầu sau $startInSeconds giây, kéo dài $lengthSeconds giây (nằm trong cửa sổ nạp mặc định 5 phút).
$startInSeconds = 90
$lengthSeconds = 150
$quantity = 40
$maxPerCustomer = 2

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu smoke-011.ps1 và smoke-012.ps1)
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

# Đọc CHỈ ĐỌC qua docker compose (chạy từ thư mục gốc repo). Redis: lệnh redis-cli; PostgreSQL: psql của flashsale_db.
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

function Get-Public { return Invoke-Api -Method GET -Url "$fsGw/sessions" }

# Phiên thử trong phản hồi công khai (hoặc $null).
function Find-PublicSession($Response, [long]$SessionId) {
    if ($Response.Status -ne 200 -or $null -eq $Response.Json) { return $null }
    foreach ($s in @($Response.Json.sessions)) { if ([long]$s.sessionId -eq $SessionId) { return $s } }
    return $null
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

    Section 'V1' 'Gateway: 405, 403, 401, 200'
    $post = Invoke-Api -Url "$fsGw/sessions" -Body '{}'
    Check 'POST /sessions không token' '405, METHOD_NOT_ALLOWED (không phải 401)' $post 405 { param($x) $x.Json.code -eq 'METHOD_NOT_ALLOWED' } 'METHOD_NOT_ALLOWED'
    $internal = Invoke-Api -Method GET -Url "$fsGw/internal/x"
    Check 'GET /internal/x' '403' $internal 403
    $noToken = Invoke-Api -Method GET -Url "$fsGw/admin/sessions"
    Check 'GET /admin/sessions không token' '401' $noToken 401
    $pub0 = Get-Public
    Check 'GET /sessions không token' '200, có serverTime và sessions' $pub0 200 { param($x) ($null -ne $x.Json.serverTime) -and ($null -ne $x.Json.sessions -or $x.Text -match '"sessions"') } 'serverTime, sessions'

    Section 'V2' 'đăng nhập Admin và Merchant, lấy hai món còn bán'
    $la = Login 'admin@giaodoan.local' $AdminPassword
    Check 'Đăng nhập Admin' '200, có accessToken' $la 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    $lm = Login 'mau.quan01@example.com' $SeedPassword
    Check 'Đăng nhập chủ quán mau.quan01' '200, có accessToken' $lm 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    $admin = @{ Token = [string]$la.Json.accessToken }
    $merchant = @{ Token = [string]$lm.Json.accessToken }
    $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $merchant
    $dishes = @()
    if ($me.Status -eq 200) { $dishes = @(Get-SellableDishes ([long]$me.Json.id) 2) }
    Add-Result 'Quán mẫu có ít nhất hai món còn bán' '2 món' "$($dishes.Count) món" ($dishes.Count -ge 2)
    if ($dishes.Count -lt 2 -or -not $admin.Token -or -not $merchant.Token) {
        Write-Host 'Điều kiện tiên quyết không đủ (tài khoản, quán hoặc món còn bán). Dừng.' -ForegroundColor Red
        exit 2
    }
    $asMerchant = Invoke-Api -Method GET -Url "$fsGw/admin/sessions" -Account $merchant
    Check 'Token MERCHANT vào /admin/sessions' '403' $asMerchant 403

    Section 'V3' 'Admin tạo phiên; khung giờ chồng bị từ chối'
    $startAt = [DateTime]::UtcNow.AddSeconds($startInSeconds)
    $endAt = $startAt.AddSeconds($lengthSeconds)
    $startIso = $startAt.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", [System.Globalization.CultureInfo]::InvariantCulture)
    $endIso = $endAt.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'", [System.Globalization.CultureInfo]::InvariantCulture)
    $created = Invoke-Api -Url "$fsGw/admin/sessions" -Account $admin -Body ([ordered]@{ name = "Smoke013 $sfx"; startAt = $startIso; endAt = $endIso })
    Check 'Admin tạo phiên' '201, SCHEDULED' $created 201 { param($x) $x.Json.status -eq 'SCHEDULED' } 'SCHEDULED'
    if ($created.Status -ne 201) { throw 'Không tạo được phiên (khung giờ có thể chồng với phiên khác chưa kết thúc); dừng các bước sau.' }
    $script:sessionId = [long]$created.Json.id
    $overlap = Invoke-Api -Url "$fsGw/admin/sessions" -Account $admin -Body ([ordered]@{ name = "Smoke013 trung $sfx"; startAt = $startIso; endAt = $endIso })
    Check 'Tạo lại đúng khung giờ' '409, SESSION_OVERLAP, có details.overlapping' $overlap 409 { param($x) ($x.Json.code -eq 'SESSION_OVERLAP') -and ($null -ne $x.Json.details.overlapping) } 'SESSION_OVERLAP, overlapping'

    Section 'V4' 'Merchant đăng ký hai món; Admin duyệt một, từ chối một'
    $list = Invoke-Api -Method GET -Url "$fsGw/merchant/sessions" -Account $merchant
    Check 'Merchant thấy phiên vừa tạo' '200, có phiên' $list 200 { param($x) @(@($x.Json.content) | Where-Object { [long]$_.id -eq $script:sessionId }).Count -eq 1 } 'có phiên thử'
    $regs = @()
    foreach ($d in $dishes) {
        $sale = [long][math]::Floor([double]$d.price * 0.7)
        if ($sale -lt 1 -or $sale -ge [long]$d.price) { $sale = [long]$d.price - 1 }
        $r = Invoke-Api -Url "$fsGw/merchant/items" -Account $merchant -Body ([ordered]@{ sessionId = $script:sessionId; dishId = [long]$d.id; salePrice = $sale; totalQuantity = $quantity; maxPerCustomer = $maxPerCustomer })
        Check "Đăng ký món $($d.id)" '201, PENDING' $r 201 { param($x) $x.Json.status -eq 'PENDING' } 'PENDING'
        if ($r.Status -ne 201) { throw 'Không đăng ký được món; dừng các bước sau.' }
        $script:itemIds.Add([long]$r.Json.id)
        $regs += $r
    }
    $ghost = Invoke-Api -Url "$fsGw/merchant/items" -Account $merchant -Body ([ordered]@{ sessionId = $script:sessionId; dishId = 999999999; salePrice = 1000; totalQuantity = 10; maxPerCustomer = 1 })
    Check 'Đăng ký món không tồn tại' '404, DISH_NOT_FOUND' $ghost 404 { param($x) $x.Json.code -eq 'DISH_NOT_FOUND' } 'DISH_NOT_FOUND'
    $approvedId = $script:itemIds[0]
    $rejectedId = $script:itemIds[1]
    $ap = Invoke-Api -Url "$fsGw/admin/items/$approvedId/approve" -Account $admin -Body '{}'
    Check 'Admin duyệt món thứ nhất' '200, APPROVED' $ap 200 { param($x) $x.Json.status -eq 'APPROVED' } 'APPROVED'
    $rj = Invoke-Api -Url "$fsGw/admin/items/$rejectedId/reject" -Account $admin -Body ([ordered]@{ reason = 'Smoke 013: từ chối thử' })
    Check 'Admin từ chối món thứ hai' '200, REJECTED' $rj 200 { param($x) $x.Json.status -eq 'REJECTED' } 'REJECTED'

    Section 'V5' 'cửa sổ nạp: khóa Redis của món đã duyệt'
    $w5 = Wait-Until 90 { (Invoke-Redis @('EXISTS', "fs:stock:$approvedId")) -eq '1' }
    Add-Result 'fs:stock của món đã duyệt xuất hiện' 'có, trong 90 giây' ("{0}, {1:0.0} giây" -f $(if ($w5.Ok) { 'có' } else { 'không' }), $w5.Seconds) $w5.Ok
    Add-Measure ("Nạp trước: fs:stock xuất hiện sau {0:0.0} giây kể từ lúc duyệt." -f $w5.Seconds)
    if ($w5.Ok) {
        Add-Result 'fs:session có trong Redis' '1' (Invoke-Redis @('EXISTS', "fs:session:$($script:sessionId)")) ((Invoke-Redis @('EXISTS', "fs:session:$($script:sessionId)")) -eq '1')
        Add-Result 'fs:item của món đã duyệt có trong Redis' '1' (Invoke-Redis @('EXISTS', "fs:item:$approvedId")) ((Invoke-Redis @('EXISTS', "fs:item:$approvedId")) -eq '1')
        $stock = Invoke-Redis @('GET', "fs:stock:$approvedId")
        Add-Result 'fs:stock bằng số suất đăng ký' "$quantity" $stock ($stock -eq "$quantity")
        $pttl = [long](Invoke-Redis @('PTTL', "fs:stock:$approvedId"))
        $wantMs = [long](($endAt.AddDays(1) - [DateTime]::UtcNow).TotalMilliseconds)
        Add-Result 'Hạn khóa vào khoảng giờ kết thúc cộng một ngày (sai số 5 phút)' "≈ $wantMs ms" "$pttl ms" ([math]::Abs($pttl - $wantMs) -lt 300000)
    }
    Add-Result 'Món bị từ chối không có khóa fs:stock' '0' (Invoke-Redis @('EXISTS', "fs:stock:$rejectedId")) ((Invoke-Redis @('EXISTS', "fs:stock:$rejectedId")) -eq '0')
    $pubScheduled = Get-Public
    $sSched = Find-PublicSession $pubScheduled $script:sessionId
    Add-Result 'Khách thấy phiên SCHEDULED với đúng một món đã duyệt, không có remaining' 'SCHEDULED, 1 món, không remaining' $(if ($null -eq $sSched) { 'không thấy phiên' } else { "$($sSched.status), $(@($sSched.items).Count) món" }) (($null -ne $sSched) -and ($sSched.status -eq 'SCHEDULED') -and (@($sSched.items).Count -eq 1) -and ($null -eq $sSched.items[0].remaining) -and ([long]$sSched.items[0].itemId -eq $approvedId))

    Section 'V6' 'tới giờ bắt đầu: phiên ACTIVE, remaining, đúng một dòng outbox'
    $untilStart = [int][math]::Ceiling(($startAt - [DateTime]::UtcNow).TotalSeconds)
    Write-Host ("  Chờ tối đa {0} giây tới giờ bắt đầu cộng biên độ..." -f ([math]::Max($untilStart, 0) + 40))
    $w6 = Wait-Until ([math]::Max($untilStart, 0) + 40) { (Invoke-FlashSaleDb "select status from flash_sale_sessions where id = $($script:sessionId)") -eq 'ACTIVE' }
    $lateSeconds = ([DateTime]::UtcNow - $startAt).TotalSeconds
    Add-Result 'Phiên chuyển ACTIVE sau giờ bắt đầu' 'ACTIVE' $(if ($w6.Ok) { 'ACTIVE' } else { 'chưa ACTIVE' }) $w6.Ok
    Add-Measure ("Mở phiên: ACTIVE sau giờ bắt đầu khoảng {0:0.0} giây (nhịp quét mặc định 5 giây)." -f $lateSeconds)
    $pubActive = Get-Public
    $sAct = Find-PublicSession $pubActive $script:sessionId
    $remaining = $null
    if ($null -ne $sAct -and @($sAct.items).Count -gt 0) { $remaining = $sAct.items[0].remaining }
    Add-Result 'Khách (không token) thấy phiên ACTIVE với món đã duyệt và remaining đúng' "ACTIVE, 1 món, remaining $quantity" $(if ($null -eq $sAct) { 'không thấy phiên' } else { "$($sAct.status), $(@($sAct.items).Count) món, remaining $remaining" }) (($null -ne $sAct) -and ($sAct.status -eq 'ACTIVE') -and ($sAct.itemsAvailable -eq $true) -and (@($sAct.items).Count -eq 1) -and ([long]$sAct.items[0].itemId -eq $approvedId) -and ([long]$remaining -eq $quantity))
    $outbox = Invoke-FlashSaleDb "select count(*) from outbox_events where aggregate_type = 'FlashSaleSession' and aggregate_id = '$($script:sessionId)' and event_type = 'FlashSaleSessionStarted' and topic = 'flashsale-events' and status = 'PENDING'"
    Add-Result 'Đúng một dòng outbox FlashSaleSessionStarted (PENDING)' '1' $outbox ($outbox -eq '1')

    Section 'V7' 'tới giờ kết thúc: ENDED, biến khỏi danh sách, khóa Redis còn'
    $untilEnd = [int][math]::Ceiling(($endAt - [DateTime]::UtcNow).TotalSeconds)
    Write-Host ("  Chờ tối đa {0} giây tới giờ kết thúc cộng biên độ..." -f ([math]::Max($untilEnd, 0) + 40))
    $w7 = Wait-Until ([math]::Max($untilEnd, 0) + 40) { (Invoke-FlashSaleDb "select status from flash_sale_sessions where id = $($script:sessionId)") -eq 'ENDED' }
    $lateEnd = ([DateTime]::UtcNow - $endAt).TotalSeconds
    Add-Result 'Phiên chuyển ENDED sau giờ kết thúc' 'ENDED' $(if ($w7.Ok) { 'ENDED' } else { 'chưa ENDED' }) $w7.Ok
    Add-Measure ("Đóng phiên: ENDED sau giờ kết thúc khoảng {0:0.0} giây." -f $lateEnd)
    $pubEnded = Get-Public
    $sEnd = Find-PublicSession $pubEnded $script:sessionId
    Add-Result 'Phiên biến khỏi danh sách công khai' 'không còn' $(if ($null -eq $sEnd) { 'không còn' } else { 'vẫn còn' }) ($null -eq $sEnd)
    Add-Result 'Khóa Redis của món vẫn còn (xóa theo TTL)' '1' (Invoke-Redis @('EXISTS', "fs:stock:$approvedId")) ((Invoke-Redis @('EXISTS', "fs:stock:$approvedId")) -eq '1')
    $outbox2 = Invoke-FlashSaleDb "select count(*) from outbox_events where aggregate_type = 'FlashSaleSession' and aggregate_id = '$($script:sessionId)'"
    Add-Result 'Vẫn đúng một dòng outbox của phiên (đóng không ghi thêm)' '1' $outbox2 ($outbox2 -eq '1')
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
if ($script:sessionId -gt 0) {
    Write-Host "Dữ liệu thử giữ lại: phiên $($script:sessionId) (tên bắt đầu bằng 'Smoke013'); đăng ký $($script:itemIds -join ', ')" -ForegroundColor Cyan
    Write-Host 'Lệnh dọn riêng dữ liệu thử (KHÔNG tự chạy; xóa đăng ký, dòng outbox, rồi phiên, và các khóa Redis còn lại):' -ForegroundColor Cyan
    $idList = if ($script:itemIds.Count -gt 0) { ($script:itemIds -join ',') } else { '0' }
    Write-Host ("  docker compose exec -T postgres psql -U flashsale_svc -d flashsale_db -c `"DELETE FROM outbox_events WHERE aggregate_type = 'FlashSaleSession' AND aggregate_id = '{0}'; DELETE FROM flash_sale_items WHERE session_id = {0}; DELETE FROM flash_sale_sessions WHERE id = {0};`"" -f $script:sessionId)
    Write-Host ("  docker compose exec -T redis redis-cli DEL fs:session:{0} {1}" -f $script:sessionId, (($script:itemIds | ForEach-Object { "fs:item:$_ fs:stock:$_" }) -join ' '))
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
