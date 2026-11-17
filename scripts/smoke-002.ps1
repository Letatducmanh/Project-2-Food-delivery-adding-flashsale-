<#
.SYNOPSIS
  Chạy tự động các kịch bản của specs/002-tai-khoan/quickstart.md mục 3 qua Gateway thật (T070).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, discovery-server), api-gateway (cổng 8080) và
  identity-service (cổng 8082) đang chạy và đã đăng ký Eureka (xem quickstart.md mục 2). Script KHÔNG tự khởi động
  service.

  - Dữ liệu thử có hậu tố ngẫu nhiên (email smoke<hậu tố>...), chạy lặp được. Không xóa dữ liệu của bạn; tài khoản
    thử để lại trong identity_db (xóa theo quickstart mục 5 nếu muốn).
  - JSON gửi bằng tệp UTF-8 không BOM + curl.exe --data-binary "@tệp" (không truyền chuỗi JSON qua đối số).
  - Kịch bản "dừng Redis" luôn bật lại Redis trong khối finally.
  - Thoát với mã 0 nếu mọi kịch bản đạt, 1 nếu có kịch bản không đạt.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả và số đo dạng Markdown vào tệp này.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$MarkdownOut = ''
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8

$gw = "$Gateway/api/identity-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-002-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$password = 'matkhau123'
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:phoneSeq = 0

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung
# ---------------------------------------------------------------------------------------------------------------

function New-Phone {
    # 10 chữ số bắt đầu bằng 0: "09" + hậu tố 6 số + 2 số thứ tự => duy nhất trong một lần chạy và giữa các lần chạy
    $script:phoneSeq++
    return ('09{0}{1:00}' -f $sfx, $script:phoneSeq)
}

function Write-JsonFile([object]$Object) {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.json')
    [System.IO.File]::WriteAllText($path, ($Object | ConvertTo-Json -Compress -Depth 5), $utf8NoBom)
    return $path
}

# Gọi API bằng curl.exe. Trả về @{ Status; Text; Json; Headers; Seconds }.
function Invoke-Api {
    param(
        [string]$Method = 'POST',
        [string]$Url,
        $Body = $null,                 # hashtable/ordered; $null = không gửi thân
        [string]$RawBody = $null,      # chuỗi JSON thô (dùng cho ca thân sai); ghi ra tệp UTF-8 không BOM
        [hashtable]$Headers = @{},
        [int]$PauseMs = 130            # giữ dưới ngưỡng 10 yêu cầu/giây của Gateway
    )
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $hdrFile = Join-Path $tmpDir "$id.hdr"
    $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-D', $hdrFile, '-w', '%{http_code}|%{time_total}')
    if ($null -ne $Body) {
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + (Write-JsonFile $Body)))
    } elseif ($null -ne $RawBody) {
        $f = Join-Path $tmpDir "$id.raw.json"
        [System.IO.File]::WriteAllText($f, $RawBody, $utf8NoBom)
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + $f))
    }
    foreach ($k in $Headers.Keys) { $curlArgs += @('-H', ("{0}: {1}" -f $k, $Headers[$k])) }
    $meta = (& curl.exe @curlArgs)
    if ($LASTEXITCODE -ne 0) { throw "curl.exe lỗi ($LASTEXITCODE) khi gọi $Method $Url" }
    $parts = ([string]$meta).Split('|')
    $text = ''
    if (Test-Path $outFile) { $text = [System.IO.File]::ReadAllText($outFile, [System.Text.Encoding]::UTF8) }
    $json = $null
    if ($text.Trim().StartsWith('{')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    $hdrs = @{}
    if (Test-Path $hdrFile) {
        foreach ($line in [System.IO.File]::ReadAllLines($hdrFile)) {
            $i = $line.IndexOf(':')
            if ($i -gt 0) { $hdrs[$line.Substring(0, $i).Trim().ToLowerInvariant()] = $line.Substring($i + 1).Trim() }
        }
    }
    if ($PauseMs -gt 0) { Start-Sleep -Milliseconds $PauseMs }
    return @{
        Status  = [int]$parts[0]
        Seconds = [double]::Parse($parts[1], [System.Globalization.CultureInfo]::InvariantCulture)
        Text    = $text
        Json    = $json
        Headers = $hdrs
    }
}

function Add-Result([string]$Scenario, [string]$Expected, [string]$Actual, [bool]$Ok) {
    $results.Add([pscustomobject]@{ Scenario = $Scenario; Expected = $Expected; Actual = $Actual; Ok = $Ok }) | Out-Null
    $mark = if ($Ok) { 'đạt' } else { 'KHÔNG ĐẠT' }
    $color = if ($Ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  (mong đợi {2}, thực tế {3})" -f $mark, $Scenario, $Expected, $Actual) -ForegroundColor $color
}

# Kiểm tra mã HTTP và (tùy chọn) điều kiện thêm; điều kiện thêm sai thì ghi vào cột thực tế.
function Check([string]$Scenario, [string]$Expected, $Response, [int]$ExpectedStatus, [scriptblock]$Extra = $null, [string]$ExtraDesc = '') {
    $ok = ($Response.Status -eq $ExpectedStatus)
    $actual = "$($Response.Status)"
    if ($ok -and $null -ne $Extra) {
        $extraOk = $false
        try { $extraOk = [bool](& $Extra $Response) } catch { $extraOk = $false }
        if (-not $extraOk) { $ok = $false; $actual = "$($Response.Status), sai: $ExtraDesc; thân: $($Response.Text)" }
    } elseif (-not $ok) {
        $actual = "$($Response.Status); thân: $($Response.Text)"
    }
    Add-Result $Scenario $Expected $actual $ok
}

function Invoke-Db([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U identity_svc -d identity_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi: $Sql" }
    return (($out | Out-String).Trim())
}

function Invoke-Redis([string[]]$RedisArgs) {
    $out = & docker compose exec -T redis redis-cli @RedisArgs
    return (($out | Out-String).Trim())
}

function Get-Claims([string]$Jwt) {
    $p = $Jwt.Split('.')[1].Replace('-', '+').Replace('_', '/')
    switch ($p.Length % 4) { 2 { $p += '==' } 3 { $p += '=' } }
    return ([System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($p)) | ConvertFrom-Json)
}

function Register-Customer([string]$Email, [string]$Phone) {
    return Invoke-Api -Url "$gw/auth/register/customer" -Body ([ordered]@{
            fullName = 'Nguyen Van A'; email = $Email; phone = $Phone; password = $password })
}

function Login([string]$Email, [string]$Pwd = $password, [hashtable]$Headers = @{}) {
    return Invoke-Api -Url "$gw/auth/login" -Body ([ordered]@{ email = $Email; password = $Pwd }) -Headers $Headers
}

function Logout($AccessToken, [string]$RefreshToken) {
    $h = @{}
    if ($AccessToken) { $h['Authorization'] = "Bearer $AccessToken" }
    return Invoke-Api -Url "$gw/auth/logout" -Body ([ordered]@{ refreshToken = $RefreshToken }) -Headers $h
}

function Refresh([string]$RefreshToken, [hashtable]$Headers = @{}) {
    return Invoke-Api -Url "$gw/auth/refresh" -Body ([ordered]@{ refreshToken = $RefreshToken }) -Headers $Headers
}

# Đường cần đăng nhập tới service chưa có: 503 nghĩa là Gateway chấp nhận token; 401 nghĩa là Gateway từ chối
function Probe-Token([string]$AccessToken) {
    return Invoke-Api -Method GET -Url "$Gateway/api/order-service/x" -Headers @{ Authorization = "Bearer $AccessToken" }
}

function Sha256Hex([string]$Text) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    return ([BitConverter]::ToString($sha.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($Text))).Replace('-', '').ToLowerInvariant())
}

function Wait-Redis([int]$Seconds = 40) {
    $deadline = (Get-Date).AddSeconds($Seconds)
    while ((Get-Date) -lt $deadline) {
        try { if ((Invoke-Redis @('ping')) -eq 'PONG') { return $true } } catch { }
        Start-Sleep -Milliseconds 500
    }
    return $false
}

function Section([string]$Title) { Write-Host ""; Write-Host "== $Title" -ForegroundColor Cyan }

# ---------------------------------------------------------------------------------------------------------------
# Điều kiện tiên quyết
# ---------------------------------------------------------------------------------------------------------------
Write-Host "smoke-002: hậu tố dữ liệu thử = $sfx; Gateway = $Gateway" -ForegroundColor Cyan
try {
    $probe = Invoke-Api -Method GET -Url "$Gateway/api/order-service/x" -PauseMs 0
    $idProbe = Invoke-Api -Url "$gw/auth/login" -Body ([ordered]@{ email = 'x@example.com'; password = 'x' }) -PauseMs 0
    if ($idProbe.Status -eq 503 -or $idProbe.Status -eq 0) {
        throw "Gateway trả $($idProbe.Status) cho identity-service: service chưa chạy hoặc chưa đăng ký Eureka (xem quickstart mục 2)."
    }
    Invoke-Db 'select 1' | Out-Null
    Invoke-Redis @('ping') | Out-Null
} catch {
    Write-Host "Không đạt điều kiện tiên quyết: $($_.Exception.Message)" -ForegroundColor Red
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 2
}

$emailA = "smoke$sfx.a@example.com"
$emailAUpper = "SMOKE$sfx.A@Example.COM"
$emailMerchant = "smoke$sfx.m@example.com"
$emailC = "smoke$sfx.c@example.com"
$phoneA = New-Phone
$phoneASpaced = $phoneA.Substring(0, 4) + ' ' + $phoneA.Substring(4, 3) + ' ' + $phoneA.Substring(7)
$phoneADotted = $phoneA.Substring(0, 4) + '.' + $phoneA.Substring(4, 3) + '.' + $phoneA.Substring(7)

try {

# ---------------------------------------------------------------------------------------------------------------
Section 'US1 – Đăng ký khách hàng'
# ---------------------------------------------------------------------------------------------------------------
$r = Invoke-Api -Url "$gw/auth/register/customer" -Body ([ordered]@{
        fullName = 'Nguyen Van A'; email = "SMOKE$sfx.A@Example.com"; phone = $phoneASpaced; password = $password; role = 'ADMIN' })
Check 'Đăng ký khách hàng (email hoa, SĐT có dấu cách, gửi thừa role=ADMIN)' '201' $r 201 {
    param($x) ($x.Json.roles.Count -eq 1) -and ($x.Json.roles[0] -eq 'CUSTOMER') -and ($x.Json.email -ceq $emailA) `
        -and ($null -eq $x.Json.accessToken) -and ($null -eq $x.Json.refreshToken) -and ($x.Text -notmatch 'eyJ') } 'roles=[CUSTOMER], email chữ thường, không token'
$userAId = $r.Json.id

$r = Invoke-Api -Url "$gw/auth/register/customer" -Body ([ordered]@{
        fullName = 'Nguyen Van A'; email = $emailAUpper; phone = (New-Phone); password = $password })
Check 'Đăng ký lặp lại email khác hoa/thường' '409 CONFLICT, errors[0].field=email' $r 409 {
    param($x) ($x.Json.code -eq 'CONFLICT') -and ($x.Json.errors[0].field -eq 'email') -and ($x.Json.errors[0].message -like '*Email đã được dùng*') } 'code=CONFLICT, field=email, "Email đã được dùng"'

$r = Invoke-Api -Url "$gw/auth/register/customer" -Body ([ordered]@{
        fullName = 'Nguyen Van A'; email = "smoke$sfx.khac@example.com"; phone = $phoneADotted; password = $password })
Check 'Email mới, cùng SĐT (định dạng dấu chấm)' '409, errors[0].field=phone' $r 409 {
    param($x) ($x.Json.errors[0].field -eq 'phone') } 'field=phone'

$badPasswords = [ordered]@{
    'mật khẩu thiếu chữ số (matkhau)'    = 'matkhau'
    'mật khẩu có dấu cách cuối'          = 'Matkhau12 '
    'mật khẩu có chữ có dấu (mậtkhẩu123)' = 'mậtkhẩu123'
    'mật khẩu 65 ký tự'                  = ('Aa1' + ('x' * 62))
}
foreach ($name in $badPasswords.Keys) {
    $r = Invoke-Api -Url "$gw/auth/register/customer" -Body ([ordered]@{
            fullName = 'Nguyen Van A'; email = "smoke$sfx.bad@example.com"; phone = (New-Phone); password = $badPasswords[$name] })
    Check "Đăng ký, $name" '400 VALIDATION_ERROR tại password' $r 400 {
        param($x) ($x.Json.code -eq 'VALIDATION_ERROR') -and (@($x.Json.errors | Where-Object { $_.field -eq 'password' }).Count -ge 1) } 'lỗi tại password'
}

$badPhones = [ordered]@{ '+84901234567' = '+84901234567'; '090123456 (9 số)' = '090123456' }
foreach ($name in $badPhones.Keys) {
    $r = Invoke-Api -Url "$gw/auth/register/customer" -Body ([ordered]@{
            fullName = 'Nguyen Van A'; email = "smoke$sfx.bad@example.com"; phone = $badPhones[$name]; password = $password })
    Check "Đăng ký, SĐT $name" '400, lỗi tại phone' $r 400 {
        param($x) (@($x.Json.errors | Where-Object { $_.field -eq 'phone' }).Count -ge 1) } 'lỗi tại phone'
}
$r = Invoke-Api -Url "$gw/auth/register/customer" -Body ([ordered]@{
        fullName = 'Nguyen Van A'; email = "smoke$sfx.bad@example.com"; password = $password })
Check 'Đăng ký, thiếu SĐT' '400, lỗi tại phone' $r 400 { param($x) (@($x.Json.errors | Where-Object { $_.field -eq 'phone' }).Count -ge 1) } 'lỗi tại phone'

# Kiểm DB
$row = Invoke-Db "select status || '|' || phone from users where email = '$emailA'"
Add-Result 'DB: tài khoản mới ACTIVE, phone đã chuẩn hóa' "ACTIVE|$phoneA" $row ($row -eq "ACTIVE|$phoneA")
$ob = Invoke-Db "select count(*) || '|' || min(event_type) || '|' || min(status) || '|' || bool_or(payload::text ~* '(phone|password|matkhau|$phoneA)') from outbox_events where aggregate_id = '$userAId'"
Add-Result 'DB: đúng một UserRegistered PENDING, payload không có SĐT/mật khẩu' '1|UserRegistered|PENDING|false' $ob ($ob -eq '1|UserRegistered|PENDING|false')

# ---------------------------------------------------------------------------------------------------------------
Section 'US5 – Đăng ký đối tác'
# ---------------------------------------------------------------------------------------------------------------
$r = Invoke-Api -Url "$gw/auth/register/merchant" -Body ([ordered]@{
        fullName = 'Tran Thi B'; email = $emailMerchant; phone = (New-Phone); password = $password; role = 'ADMIN' })
Check 'Đăng ký đối tác' '201, roles=[MERCHANT]' $r 201 {
    param($x) ($x.Json.roles.Count -eq 1) -and ($x.Json.roles[0] -eq 'MERCHANT') -and ($null -eq $x.Json.accessToken) } 'roles=[MERCHANT], không token'
$merchantId = $r.Json.id
$ob = Invoke-Db "select count(*) || '|' || min(status) from outbox_events where aggregate_id = '$merchantId'"
Add-Result 'DB: thêm một dòng outbox_events PENDING cho đối tác' '1|PENDING' $ob ($ob -eq '1|PENDING')

# ---------------------------------------------------------------------------------------------------------------
Section 'US2 – Đăng nhập'
# ---------------------------------------------------------------------------------------------------------------
$login1 = Login $emailA
Check 'Đăng nhập khách hàng' '200, expiresIn=900, refreshExpiresIn=604800, roles=[CUSTOMER]' $login1 200 {
    param($x) ($x.Json.expiresIn -eq 900) -and ($x.Json.refreshExpiresIn -eq 604800) -and $x.Json.accessToken -and $x.Json.refreshToken `
        -and ($x.Json.user.roles[0] -eq 'CUSTOMER') } 'expiresIn/refreshExpiresIn/token/roles'
$login2 = Login $emailA
$count = Invoke-Db "select count(*) from refresh_tokens where user_id = $userAId"
Add-Result 'DB: đăng nhập hai lần, refresh_tokens của user tăng 2' '2' $count ($count -eq '2')
$hash = Invoke-Db "select token_hash from refresh_tokens where user_id = $userAId order by id desc limit 1"
$hashOk = ($hash -match '^[0-9a-f]{64}$') -and ($hash -ne $login2.Json.refreshToken) -and (-not $hash.Contains($login2.Json.refreshToken))
Add-Result 'DB: token_hash là 64 ký tự hex, không chứa refresh token gốc' '64 hex' $hash.Length $hashOk
Add-Result 'DB: token_hash = SHA-256 của refresh token gốc' 'khớp' $(if ($hash -eq (Sha256Hex $login2.Json.refreshToken)) { 'khớp' } else { 'lệch' }) ($hash -eq (Sha256Hex $login2.Json.refreshToken))

$claims = Get-Claims $login1.Json.accessToken
$names = (@($claims.PSObject.Properties.Name) | Sort-Object) -join ','
Add-Result 'Token truy cập: đúng 5 claim sub, roles, jti, iat, exp; exp − iat = 900' 'exp,iat,jti,roles,sub; 900' "$names; $($claims.exp - $claims.iat)" `
    (($names -eq 'exp,iat,jti,roles,sub') -and (($claims.exp - $claims.iat) -eq 900))
$probe = Probe-Token $login1.Json.accessToken
Check 'Gateway chấp nhận access token (đường chưa có service)' '503, không phải 401' $probe 503

$rAdmin = Login 'admin@giaodoan.local' 'Admin@123'
Check 'Đăng nhập Admin seed' '200, roles=[ADMIN]' $rAdmin 200 { param($x) ($x.Json.user.roles[0] -eq 'ADMIN') } 'roles=[ADMIN]'

$bad1 = Login $emailA 'sai-mat-khau-1'
$bad2 = Login "khongtontai$sfx@example.com" 'sai-mat-khau-1'
$ok1 = ($bad1.Status -eq 401) -and ($bad2.Status -eq 401) -and ($bad1.Json.code -eq 'INVALID_CREDENTIALS') -and ($bad2.Json.code -eq 'INVALID_CREDENTIALS') `
    -and ($bad1.Json.message -eq $bad2.Json.message) `
    -and ((@($bad1.Json.PSObject.Properties.Name) -join ',') -eq (@($bad2.Json.PSObject.Properties.Name) -join ','))
Add-Result 'Sai mật khẩu và email không tồn tại: cùng mã, cùng message, cùng cấu trúc' '401 INVALID_CREDENTIALS (x2, giống nhau)' "$($bad1.Status)/$($bad2.Status); '$($bad1.Json.message)' vs '$($bad2.Json.message)'" $ok1

# LOCKED rồi trả lại (khối finally bảo đảm trả lại)
try {
    Invoke-Db "update users set status='LOCKED', locked_at=now() where email='$emailA'" | Out-Null
    $r = Login $emailA
    Check 'Tài khoản LOCKED, đăng nhập đúng mật khẩu' '403 ACCOUNT_LOCKED' $r 403 { param($x) $x.Json.code -eq 'ACCOUNT_LOCKED' } 'code=ACCOUNT_LOCKED'
    $r = Login $emailA 'sai-mat-khau-1'
    Check 'Tài khoản LOCKED, sai mật khẩu (không lộ trạng thái khóa)' '401 INVALID_CREDENTIALS' $r 401 { param($x) $x.Json.code -eq 'INVALID_CREDENTIALS' } 'code=INVALID_CREDENTIALS'
    $r = Refresh $login1.Json.refreshToken
    Check 'Tài khoản LOCKED, làm mới' '403 ACCOUNT_LOCKED' $r 403 { param($x) $x.Json.code -eq 'ACCOUNT_LOCKED' } 'code=ACCOUNT_LOCKED'
} finally {
    Invoke-Db "update users set status='ACTIVE', locked_at=null, locked_reason=null where email='$emailA'" | Out-Null
}
$r = Login $emailA
Check 'Trả lại ACTIVE, đăng nhập lại được' '200' $r 200

# Địa chỉ client qua X-Forwarded-For giả mạo
$fake = '203.0.113.77'
$rIp = Login $emailA $password @{ 'X-Forwarded-For' = $fake }
$ip = Invoke-Db "select coalesce(ip_address, 'NULL') from refresh_tokens where user_id = $userAId order by id desc limit 1"
Add-Result 'ip_address sau đăng nhập kèm X-Forwarded-For giả mạo: khác NULL và khác giá trị giả' "khác NULL, khác $fake" $ip (($rIp.Status -eq 200) -and ($ip -ne 'NULL') -and ($ip -ne $fake))
$measures.Add("ip_address ghi được (đăng nhập qua Gateway thật, X-Forwarded-For giả = $fake): ``$ip``")

# ---------------------------------------------------------------------------------------------------------------
Section 'US3 – Làm mới'
# ---------------------------------------------------------------------------------------------------------------
$rt = $login1.Json.refreshToken
$oldJti = (Get-Claims $login1.Json.accessToken).jti
$r = Refresh $rt
Check 'Làm mới' '200, accessToken mới (jti khác), không có refreshToken' $r 200 {
    param($x) $x.Json.accessToken -and ($null -eq $x.Json.refreshToken) -and ((Get-Claims $x.Json.accessToken).jti -ne $oldJti) -and ($x.Json.expiresIn -eq 900) } 'jti mới, không refreshToken'
foreach ($i in 1..3) {
    $r = Refresh $rt
    Check "Làm mới lặp lại cùng refresh token (lần $($i + 1))" '200' $r 200
}
$r = Refresh $rt @{ Authorization = 'Bearer rac' }
Check 'Làm mới kèm Authorization rác (đường công khai)' '200' $r 200
$r = Refresh 'token-sai-khong-ton-tai'
Check 'Làm mới bằng refresh token sai' '401 INVALID_REFRESH_TOKEN' $r 401 { param($x) $x.Json.code -eq 'INVALID_REFRESH_TOKEN' } 'code=INVALID_REFRESH_TOKEN'

$sessExp = Login $emailA
$expId = Invoke-Db "select id from refresh_tokens where token_hash = '$(Sha256Hex $sessExp.Json.refreshToken)'"
Invoke-Db "update refresh_tokens set expires_at = now() - interval '1 minute' where id = $expId" | Out-Null
$r = Refresh $sessExp.Json.refreshToken
Check 'Làm mới bằng refresh token đã hết hạn (đặt expires_at quá khứ)' '401 INVALID_REFRESH_TOKEN' $r 401 { param($x) $x.Json.code -eq 'INVALID_REFRESH_TOKEN' } 'code=INVALID_REFRESH_TOKEN'

# ---------------------------------------------------------------------------------------------------------------
Section 'US4 – Đăng xuất'
# ---------------------------------------------------------------------------------------------------------------
$devA = Login $emailA
$devB = Login $emailA
$jtiA = (Get-Claims $devA.Json.accessToken).jti
$r = Logout $devA.Json.accessToken $devA.Json.refreshToken
Check 'Đăng xuất thiết bị A' '204' $r 204
$rev = Invoke-Db "select (revoked_at is not null)::text from refresh_tokens where token_hash = '$(Sha256Hex $devA.Json.refreshToken)'"
Add-Result 'DB: phiên A có revoked_at' 'true' $rev ($rev -eq 'true')
$ttl = [int](Invoke-Redis @('ttl', "auth:blacklist:$jtiA"))
Add-Result 'Redis: TTL khóa auth:blacklist:{jti của A} trong khoảng hợp lệ (900..960)' '900 <= ttl <= 960' "$ttl" (($ttl -ge 900) -and ($ttl -le 960))
$measures.Add("TTL khóa blacklist ngay sau đăng xuất: $ttl giây (access token còn khoảng 15 phút + 60 giây độ lệch)")
$r = Probe-Token $devA.Json.accessToken
Check 'Dùng lại access token của A tới đường cần đăng nhập' '401 UNAUTHENTICATED' $r 401 { param($x) $x.Json.code -eq 'UNAUTHENTICATED' } 'code=UNAUTHENTICATED'
$r = Refresh $devA.Json.refreshToken
Check 'Làm mới bằng refresh token của A' '401 INVALID_REFRESH_TOKEN' $r 401 { param($x) $x.Json.code -eq 'INVALID_REFRESH_TOKEN' } 'code=INVALID_REFRESH_TOKEN'
$r = Probe-Token $devB.Json.accessToken
Check 'Access token của B vẫn dùng được' '503 (Gateway chấp nhận)' $r 503
$r = Refresh $devB.Json.refreshToken
Check 'Refresh token của B vẫn làm mới được' '200' $r 200

# Đăng xuất bằng refresh token của một tài khoản KHÁC
$null = Invoke-Api -Url "$gw/auth/register/customer" -Body ([ordered]@{
        fullName = 'Le Van C'; email = $emailC; phone = (New-Phone); password = $password })
$loginC = Login $emailC
$devA2 = Login $emailA
$jtiC = (Get-Claims $loginC.Json.accessToken).jti
$revokedBefore = Invoke-Db "select count(*) from refresh_tokens where user_id = $userAId and revoked_at is not null"
$r = Logout $loginC.Json.accessToken $devA2.Json.refreshToken
Check 'Đăng xuất bằng access token của C nhưng refresh token của tài khoản A' '400 INVALID_REFRESH_TOKEN' $r 400 { param($x) $x.Json.code -eq 'INVALID_REFRESH_TOKEN' } 'code=INVALID_REFRESH_TOKEN'
$revokedAfter = Invoke-Db "select count(*) from refresh_tokens where user_id = $userAId and revoked_at is not null"
Add-Result 'Cross-user: không có revoked_at mới' "$revokedBefore" "$revokedAfter" ($revokedBefore -eq $revokedAfter)
$exists = Invoke-Redis @('exists', "auth:blacklist:$jtiC")
Add-Result 'Cross-user: không có khóa blacklist mới cho access token của C' '0' $exists ($exists -eq '0')
$r = Refresh $devA2.Json.refreshToken
Check 'Cross-user: refresh token của tài khoản A vẫn làm mới được' '200' $r 200
$r = Probe-Token $loginC.Json.accessToken
Check 'Cross-user: access token của C vẫn dùng được' '503 (Gateway chấp nhận)' $r 503
# Không phân biệt "của người khác" và "không tồn tại"
$rOther = Logout $loginC.Json.accessToken $devA2.Json.refreshToken
$rNone = Logout $loginC.Json.accessToken 'khong-ton-tai-abc'
$same = ($rOther.Status -eq 400) -and ($rNone.Status -eq 400) -and ($rOther.Json.code -eq $rNone.Json.code) -and ($rOther.Json.message -eq $rNone.Json.message)
Add-Result 'Refresh token của người khác và refresh token không tồn tại: cùng mã, cùng message' '400, giống nhau' "$($rOther.Status)/$($rNone.Status)" $same

# Hai thiết bị cùng tài khoản: access token của A3, refresh token của A4
$devA3 = Login $emailA
$devA4 = Login $emailA
$jtiA3 = (Get-Claims $devA3.Json.accessToken).jti
$r = Logout $devA3.Json.accessToken $devA4.Json.refreshToken
Check 'Đăng xuất bằng refresh token của thiết bị khác cùng tài khoản' '204 (hợp lệ)' $r 204
$rev4 = Invoke-Db "select (revoked_at is not null)::text from refresh_tokens where token_hash = '$(Sha256Hex $devA4.Json.refreshToken)'"
Add-Result 'Cùng tài khoản: phiên của refresh token được gửi bị thu hồi' 'true' $rev4 ($rev4 -eq 'true')
$ex3 = Invoke-Redis @('exists', "auth:blacklist:$jtiA3")
Add-Result 'Cùng tài khoản: khóa blacklist ghi cho access token đang dùng' '1' $ex3 ($ex3 -eq '1')
$r = Refresh $devA3.Json.refreshToken
Check 'Cùng tài khoản: phiên của thiết bị A3 (không bị gửi refresh token) vẫn làm mới được' '200' $r 200

$r = Invoke-Api -Url "$gw/auth/logout" -Body ([ordered]@{ refreshToken = $devB.Json.refreshToken })
Check 'Đăng xuất không có Authorization' '401 UNAUTHENTICATED' $r 401 { param($x) $x.Json.code -eq 'UNAUTHENTICATED' } 'code=UNAUTHENTICATED'

# Dừng Redis rồi bật lại (finally luôn bật lại)
$devE = Login $emailA
$redisWasStopped = $false
try {
    & docker compose stop redis | Out-Null
    $redisWasStopped = $true
    Start-Sleep -Seconds 2
    $r = Logout $devE.Json.accessToken $devE.Json.refreshToken
    Check 'Dừng Redis rồi đăng xuất' '503 (Gateway chặn)' $r 503
} finally {
    if ($redisWasStopped) {
        & docker compose start redis | Out-Null
        if (-not (Wait-Redis 40)) { Write-Host 'CẢNH BÁO: Redis chưa trả lời sau khi bật lại; kiểm tra docker compose ps' -ForegroundColor Red }
    }
}
# Gateway nối lại Redis có thể chậm vài giây: thử lại tới 20 giây
$r = $null
$deadline = (Get-Date).AddSeconds(20)
do {
    $r = Logout $devE.Json.accessToken $devE.Json.refreshToken
    if ($r.Status -eq 204) { break }
    Start-Sleep -Milliseconds 1000
} while ((Get-Date) -lt $deadline)
Check 'Bật lại Redis, thử lại đăng xuất' '204' $r 204

# ---------------------------------------------------------------------------------------------------------------
Section 'Cổng: đường công khai'
# ---------------------------------------------------------------------------------------------------------------
$pub = @('register/customer', 'register/merchant', 'login', 'refresh')
foreach ($p in $pub) {
    $r = Invoke-Api -Url "$gw/auth/$p" -RawBody '{}'
    Check "/auth/$p không token" '≠ 401 (400 do thân rỗng)' $r 400
    $r = Invoke-Api -Url "$gw/auth/$p" -RawBody '{}' -Headers @{ Authorization = 'Bearer rac' }
    Check "/auth/$p với Authorization: Bearer rac" '≠ 401 (400 do thân rỗng)' $r 400
}
$r = Invoke-Api -Url "$gw/auth/logout" -RawBody '{"refreshToken":"x"}'
Check '/auth/logout không token' '401' $r 401
$r = Invoke-Api -Url "$gw/auth/logout" -RawBody '{"refreshToken":"x"}' -Headers @{ Authorization = 'Bearer rac' }
Check '/auth/logout với Authorization: Bearer rac' '401' $r 401
$r = Login $emailA
Add-Result 'Phản hồi đường công khai có X-RateLimit-Remaining' 'có header' $(if ($r.Headers.ContainsKey('x-ratelimit-remaining')) { $r.Headers['x-ratelimit-remaining'] } else { 'không có' }) $r.Headers.ContainsKey('x-ratelimit-remaining')

# ---------------------------------------------------------------------------------------------------------------
Section 'Số đo thời gian (qua Gateway thật)'
# ---------------------------------------------------------------------------------------------------------------
function Summarize([string]$Name, [double[]]$Seconds) {
    $avg = ($Seconds | Measure-Object -Average).Average * 1000
    $max = ($Seconds | Measure-Object -Maximum).Maximum * 1000
    $line = ("{0}: {1} lần, trung bình {2:N0} ms, lớn nhất {3:N0} ms" -f $Name, $Seconds.Count, $avg, $max)
    $measures.Add($line)
    Write-Host "  $line"
    Add-Result "SC-008 $Name (10 lần): lớn nhất dưới 1 giây" '< 1000 ms' ("{0:N0} ms (tb {1:N0} ms)" -f $max, $avg) ($max -lt 1000)
}
$tReg = @(); $tLogin = @(); $tRefresh = @()
$timingEmails = @()
foreach ($i in 1..10) {
    $e = "smoke$sfx.t$i@example.com"
    $timingEmails += $e
    $r = Register-Customer $e (New-Phone)
    if ($r.Status -ne 201) { throw "đo thời gian: đăng ký lần $i trả $($r.Status): $($r.Text)" }
    $tReg += $r.Seconds
}
foreach ($i in 1..10) {
    $r = Login $timingEmails[0]
    if ($r.Status -ne 200) { throw "đo thời gian: đăng nhập lần $i trả $($r.Status): $($r.Text)" }
    $tLogin += $r.Seconds
    $lastRt = $r.Json.refreshToken
}
foreach ($i in 1..10) {
    $r = Refresh $lastRt
    if ($r.Status -ne 200) { throw "đo thời gian: làm mới lần $i trả $($r.Status): $($r.Text)" }
    $tRefresh += $r.Seconds
}
Summarize 'Đăng ký' $tReg
Summarize 'Đăng nhập' $tLogin
Summarize 'Làm mới' $tRefresh

# SC-001: từ lúc bắt đầu đăng ký đến lúc đăng nhập xong (hai lệnh curl.exe liền nhau, gồm cả thời gian khởi động tiến trình)
$sw = [System.Diagnostics.Stopwatch]::StartNew()
$r1 = Invoke-Api -Url "$gw/auth/register/customer" -PauseMs 0 -Body ([ordered]@{
        fullName = 'Pham Van D'; email = "smoke$sfx.sc1@example.com"; phone = (New-Phone); password = $password })
$r2 = Invoke-Api -Url "$gw/auth/login" -PauseMs 0 -Body ([ordered]@{ email = "smoke$sfx.sc1@example.com"; password = $password })
$sw.Stop()
$sc1 = $sw.Elapsed.TotalSeconds
$line = ("SC-001 đăng ký rồi đăng nhập xong (một người dùng mới, đo bằng script, hai lệnh curl.exe liền nhau): {0:N2} giây (đăng ký {1:N0} ms + đăng nhập {2:N0} ms trong curl)" -f $sc1, ($r1.Seconds * 1000), ($r2.Seconds * 1000))
$measures.Add($line)
Write-Host "  $line"
Add-Result 'SC-001 đăng ký rồi đăng nhập xong (đo bằng script; đo tay gồm cả thao tác nhập liệu của người dùng)' 'hai bước 201 và 200' "$($r1.Status)/$($r2.Status), $('{0:N2}' -f $sc1) giây" (($r1.Status -eq 201) -and ($r2.Status -eq 200))

# ---------------------------------------------------------------------------------------------------------------
Section 'Cổng: giới hạn tần suất (429)'
# ---------------------------------------------------------------------------------------------------------------
Start-Sleep -Seconds 3   # để bộ đếm của Gateway đầy lại
# Mỗi URL cần một -o riêng, nếu không thân phản hồi của các URL sau bị in ra cùng mã trạng thái
$burstBody = Join-Path $tmpDir 'burst.json'
[System.IO.File]::WriteAllText($burstBody, '{"refreshToken":"x"}', $utf8NoBom)
$burstArgs = @('-s', '-w', '%{http_code}\n', '--parallel', '--parallel-max', '60', '-X', 'POST', '-H', 'Content-Type: application/json', '--data-binary', "@$burstBody")
1..60 | ForEach-Object { $burstArgs += @('-o', 'NUL', "$gw/auth/refresh") }
$codes = (& curl.exe @burstArgs) | Where-Object { $_ -match '^\d{3}$' }
$n429 = @($codes | Where-Object { $_ -eq '429' }).Count
$measures.Add("Giới hạn tần suất: 60 yêu cầu đồng thời tới /auth/refresh -> $n429 yêu cầu nhận 429, $(@($codes).Count - $n429) nhận mã khác")
Add-Result '60 yêu cầu đồng thời tới đường công khai' 'có 429 (giới hạn 10/giây, dồn 20)' "$n429 lần 429 / $(@($codes).Count)" ($n429 -ge 1)
Start-Sleep -Seconds 3

} finally {
    # Dọn tệp tạm. Tài khoản thử (smoke$sfx...) được giữ lại trong identity_db.
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    # Bảo đảm Redis đang chạy dù script lỗi giữa chừng
    try {
        $state = (& docker compose ps --status running --services 2>$null) -contains 'redis'
        if (-not $state) { & docker compose start redis | Out-Null; Wait-Redis 40 | Out-Null }
    } catch { }
}

# ---------------------------------------------------------------------------------------------------------------
# Bảng kết quả và tổng kết
# ---------------------------------------------------------------------------------------------------------------
Write-Host ""
Write-Host "================ KẾT QUẢ ================" -ForegroundColor Cyan
$results | ForEach-Object {
    [pscustomobject]@{
        'Kịch bản'        = $_.Scenario
        'Mã HTTP mong đợi' = $_.Expected
        'Thực tế'         = $_.Actual
        'Kết quả'         = $(if ($_.Ok) { 'đạt' } else { 'KHÔNG ĐẠT' })
    }
} | Format-Table -AutoSize -Wrap

Write-Host "Số đo:" -ForegroundColor Cyan
$measures | ForEach-Object { Write-Host "  $_" }

$pass = @($results | Where-Object { $_.Ok }).Count
$fail = @($results | Where-Object { -not $_.Ok }).Count
Write-Host ""
$summary = "TỔNG KẾT: $($results.Count) kịch bản, $pass đạt, $fail không đạt"
Write-Host $summary -ForegroundColor $(if ($fail -eq 0) { 'Green' } else { 'Red' })

if ($MarkdownOut) {
    $md = New-Object System.Collections.Generic.List[string]
    $md.Add("| Kịch bản | Mã HTTP mong đợi | Thực tế | Kết quả |")
    $md.Add("|----------|------------------|---------|---------|")
    foreach ($x in $results) {
        $cells = @($x.Scenario, $x.Expected, $x.Actual) | ForEach-Object { ([string]$_).Replace('|', '\|').Replace("`r", ' ').Replace("`n", ' ') }
        $verdict = if ($x.Ok) { 'đạt' } else { '**KHÔNG ĐẠT**' }
        $md.Add(('| {0} | {1} | {2} | {3} |' -f $cells[0], $cells[1], $cells[2], $verdict))
    }
    $md.Add("")
    $md.Add("**$summary**")
    $md.Add("")
    $md.Add("Số đo:")
    foreach ($m in $measures) { $md.Add("- $m") }
    [System.IO.File]::WriteAllLines($MarkdownOut, $md, $utf8NoBom)
    Write-Host "Đã ghi Markdown: $MarkdownOut"
}

if ($fail -gt 0) { exit 1 }
exit 0
