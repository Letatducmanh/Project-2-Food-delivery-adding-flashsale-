<#
.SYNOPSIS
  Chạy tự động các kịch bản của specs/006-khach-xem-quan/quickstart.md mục 3 và 4 qua Gateway thật (T139 đến T144).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, discovery-server); api-gateway (cổng 8080),
  identity-service và restaurant-service đang chạy và đã đăng ký Eureka (chạy từ máy host hoặc bằng profile gateway);
  dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (12 quán mau.quan01..12). Script KHÔNG tự khởi động service.

  Khối kịch bản: Nền; Đọc (Story 1 đến 5 trên dữ liệu mẫu, so theo TÊN quán mẫu, không theo tổng, và các ca ký tự lạ %00,
  %ZZ, giá); Ghi (17 thao tác W01 đến W17 của data-model.md mục 4: nạp đệm, ghi qua Gateway, đệm bị xóa, đọc lại ngay thấy
  thay đổi); Đệm; Bảo mật; Hiệu năng (SC-002); Redis dừng (chỉ khi có -IncludeRedisDown).

  - Dữ liệu thử có hậu tố ngẫu nhiên (email smoke6<hậu tố>..., tên quán và món chứa "Smoke6 <hậu tố>"), chạy lặp được. Email
    khớp mẫu smoke*@example.com nên scripts/clean-test-data.ps1 dọn được. Script không xóa dữ liệu thử; danh sách được in ở cuối.
    Mật khẩu thử sinh ngẫu nhiên mỗi lượt, không in ra. Admin dùng tài khoản dev có sẵn (không tạo mới).
  - Đọc đệm Redis và đếm dữ liệu bằng docker compose exec (redis-cli, psql); JSON gửi bằng tệp UTF-8 không BOM; từ khóa mã
    hóa bằng [uri]::EscapeDataString; không đẩy dữ liệu qua stdin vào container (BOM và \r của PowerShell 5.1).
  - Mọi tệp thử nằm trong một thư mục tạm riêng của lượt chạy, luôn được xóa ở khối finally.
  - Thoát với mã 0 nếu mọi kịch bản đạt, 1 nếu có kịch bản không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả và số đo dạng Markdown vào tệp này.

.PARAMETER AdminPassword
  Mật khẩu của Admin có sẵn. Mặc định lấy từ biến môi trường SMOKE_ADMIN_PASSWORD; không có cả hai thì dùng mật khẩu
  seed dev (công khai, chỉ cho máy dev, phải đổi trước demo). Giá trị không được in ra.

.PARAMETER IncludeRedisDown
  Mặc định TẮT. Bật thì chạy thêm khối Redis dừng: docker compose stop redis, kiểm đường đọc và ghi, rồi bật lại trong
  finally. Redis dev dùng chung cho đăng nhập của cả hệ thống nên chỉ bật khi chấp nhận gián đoạn ngắn.

.PARAMETER ServiceUrl
  Địa chỉ gọi thẳng restaurant-service (khối Redis dừng ghi không qua Gateway vì Gateway cần Redis để xác thực). Mặc định
  http://localhost:8084. Không gọi thẳng được (ví dụ chế độ Docker, cổng không publish) thì ca ghi ghi "không kiểm được".
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$MarkdownOut = '',
    [string]$AdminPassword = $env:SMOKE_ADMIN_PASSWORD,
    [switch]$IncludeRedisDown,
    [string]$ServiceUrl = 'http://localhost:8084'
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
$runClock = [System.Diagnostics.Stopwatch]::StartNew()

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-006-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:phoneSeq = 0
$script:curlCalls = 0
$script:block = 'Nền'

# Admin có sẵn. Mật khẩu: tham số -AdminPassword, mặc định lấy từ SMOKE_ADMIN_PASSWORD; không có cả hai thì dùng mật khẩu
# SEED DEV dưới đây (công khai trong dữ liệu khởi tạo và tài liệu của repo, chỉ cho máy dev, PHẢI ĐỔI TRƯỚC DEMO).
$adminEmail = 'admin@giaodoan.local'
if ([string]::IsNullOrEmpty($AdminPassword)) { $AdminPassword = 'Admin@123' }

# Tên quán mẫu của seed-sample-data.ps1: so theo tên, không theo tổng.
$sampleOpen = @('Cơm Niêu Hương Sen', 'Phở Bát Đá Ông Tư', 'Bánh Mì Cô Hai Lúa', 'Trạm Ăn Vặt Hẻm 12', 'Trà Sữa Mây Chiều',
    'Cà Phê Hiên Nắng', 'Lẩu Nướng Bếp Than Hoa', 'Gà Rán Mắm Tỏi Cậu Út', 'Piazza Nhỏ Pizza và Mì Ý', 'Chay An Nhiên')
$samplePaused = 'Tiệm Bánh Hạt Dẻ'
$samplePending = 'Hải Sản Biển Xanh'

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu smoke-005.ps1)
# ---------------------------------------------------------------------------------------------------------------

function New-Phone {
    $script:phoneSeq++
    return ('09{0}{1:00}' -f $sfx, $script:phoneSeq)
}

function New-Password { return ('Sm' + [guid]::NewGuid().ToString('N').Substring(0, 14) + '7') }

function Write-TextFile([string]$Text, [string]$Ext = 'txt') {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $Ext)
    [System.IO.File]::WriteAllText($path, $Text, $utf8NoBom)
    return $path
}

# Chạy curl.exe, trả @{ Status; Seconds; Text; Json; Headers; Error }.
function Invoke-Curl {
    param([string[]]$CurlArgs, [string]$OutFile, [string]$HdrFile, [string]$Method, [string]$Url, [int]$PauseMs = 130)
    $script:curlCalls++
    $meta = (& curl.exe @CurlArgs)
    $exit = $LASTEXITCODE
    if ($exit -ne 0) {
        if ($PauseMs -gt 0) { Start-Sleep -Milliseconds $PauseMs }
        return @{ Status = 0; Seconds = 0.0; Text = ''; Json = $null; Headers = @{}
            Error = "curl.exe thoát mã $exit khi gọi $Method $Url" }
    }
    $parts = ([string]$meta).Split('|')
    $text = ''
    if (Test-Path -LiteralPath $OutFile) { $text = [System.IO.File]::ReadAllText($OutFile, [System.Text.Encoding]::UTF8) }
    $json = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    $hdrs = @{}
    if (Test-Path -LiteralPath $HdrFile) {
        foreach ($line in [System.IO.File]::ReadAllLines($HdrFile)) {
            $i = $line.IndexOf(':')
            if ($i -gt 0) { $hdrs[$line.Substring(0, $i).Trim().ToLowerInvariant()] = $line.Substring($i + 1).Trim() }
        }
    }
    if ($PauseMs -gt 0) { Start-Sleep -Milliseconds $PauseMs }
    return @{ Status = [int]$parts[0]; Seconds = [double]::Parse($parts[1], [System.Globalization.CultureInfo]::InvariantCulture)
        Text = $text; Json = $json; Headers = $hdrs; Error = $null }
}

# Gọi API JSON bằng curl.exe. Thân gửi bằng tệp UTF-8 không BOM; header phụ gửi qua tệp (-H @tệp).
function Invoke-Api {
    param([string]$Method = 'POST', [string]$Url, $Body = $null, [string]$RawBody = $null, $Account = $null,
        [hashtable]$Headers = @{}, [int]$PauseMs = 130)
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $hdrFile = Join-Path $tmpDir "$id.hdr"
    $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-D', $hdrFile, '-w', '%{http_code}|%{time_total}')
    if ($null -ne $Body) {
        $f = Write-TextFile ($Body | ConvertTo-Json -Compress -Depth 5) 'json'
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + $f))
    } elseif ($RawBody) {
        $f = Write-TextFile $RawBody 'json'
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + $f))
    }
    if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
    foreach ($k in $Headers.Keys) { $curlArgs += @('-H', ('@' + (Write-TextFile ("{0}: {1}" -f $k, $Headers[$k])))) }
    return Invoke-Curl -CurlArgs $curlArgs -OutFile $outFile -HdrFile $hdrFile -Method $Method -Url $Url -PauseMs $PauseMs
}

# Gọi API multipart/form-data. Trường chữ ghi ra tệp UTF-8 rồi gửi bằng -F "tên=<tệp". Tệp: @{ Path; Type }.
function Invoke-Multipart {
    param([string]$Method = 'POST', [string]$Url, $Fields = $null, $Files = $null, $Account = $null, [int]$PauseMs = 130)
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $hdrFile = Join-Path $tmpDir "$id.hdr"
    $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-D', $hdrFile, '-w', '%{http_code}|%{time_total}')
    if ($null -ne $Fields) {
        foreach ($name in $Fields.Keys) {
            foreach ($value in @($Fields[$name])) { $curlArgs += @('-F', ("{0}=<{1}" -f $name, (Write-TextFile ([string]$value)))) }
        }
    }
    if ($null -ne $Files) {
        foreach ($name in $Files.Keys) {
            $f = $Files[$name]
            $part = '{0}=@"{1}"' -f $name, $f.Path
            if ($f.Type) { $part += ';type=' + $f.Type }
            $curlArgs += @('-F', $part)
        }
    }
    if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
    return Invoke-Curl -CurlArgs $curlArgs -OutFile $outFile -HdrFile $hdrFile -Method $Method -Url $Url -PauseMs $PauseMs
}

function Add-Result([string]$Scenario, [string]$Expected, [string]$Actual, [bool]$Ok) {
    $results.Add([pscustomobject]@{ Block = $script:block; Scenario = $Scenario; Expected = $Expected; Actual = $Actual; Ok = $Ok; Skipped = $false }) | Out-Null
    $mark = if ($Ok) { 'đạt' } else { 'KHÔNG ĐẠT' }
    $color = if ($Ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  (mong đợi {2}, thực tế {3})" -f $mark, $Scenario, $Expected, $Actual) -ForegroundColor $color
}

function Add-Skipped([string]$Scenario, [string]$Expected, [string]$Reason) {
    $results.Add([pscustomobject]@{ Block = $script:block; Scenario = $Scenario; Expected = $Expected; Actual = "không kiểm được: $Reason"; Ok = $true; Skipped = $true }) | Out-Null
    Write-Host ("  [không kiểm được] {0}  (mong đợi {1}; lý do: {2})" -f $Scenario, $Expected, $Reason) -ForegroundColor Yellow
}

# Kiểm mã HTTP và (tùy chọn) điều kiện thêm. Khối điều kiện chạy trong phạm vi của Check nên KHÔNG dùng biến trùng tên
# Scenario, Expected, Response, ExpectedStatus, Extra, ExtraDesc, passed, actual.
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

# Kiểm mã HTTP và code lỗi; $Field khác rỗng thì phải có errors[].field đúng.
function Check-Error([string]$Scenario, $Response, [int]$Status, [string]$Code, [string]$Field = '') {
    $want = "$Status $Code"
    $got = "$($Response.Status) $($Response.Json.code)"
    $passed = ($Response.Status -eq $Status) -and ($Response.Json.code -eq $Code)
    if ($Field) {
        $want += ", lỗi tại $Field"
        $fields = @($Response.Json.errors | ForEach-Object { $_.field }) -join ','
        $got += ", lỗi tại $fields"
        $passed = $passed -and (@($Response.Json.errors | Where-Object { $_.field -eq $Field }).Count -ge 1)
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

# SQL chỉ dùng dấu nháy đơn và chữ ASCII (PowerShell 5.1 làm hỏng dấu nháy kép và tiếng Việt trong đối số dòng lệnh).
function Invoke-Db([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U restaurant_svc -d restaurant_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi: $Sql" }
    return (($out | Out-String).Trim())
}
function Get-DbValue([string]$Sql) {
    try { return (Invoke-Db $Sql) } catch { return "LỖI-DB: $($_.Exception.Message)" }
}
# Như Invoke-Db nhưng ở identity_db (chỉ đọc; T157 lấy mã chủ quán mau.*).
function Invoke-IdentityDb([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U identity_svc -d identity_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi (identity_db): $Sql" }
    return (($out | Out-String).Trim())
}
# Các dòng kết quả của Invoke-Db (cột cách nhau bằng '|'); trả mảng chuỗi, nơi gọi không bọc thêm @(...).
function Get-DbRows([string]$Sql) {
    $v = Invoke-Db $Sql
    if ([string]::IsNullOrEmpty($v)) { return , ([string[]]@()) }
    return , ([string[]]@($v -split "`r?`n" | Where-Object { $_ -ne '' }))
}
# Chữ tiếng Việt lấy từ database dạng hex (encode(convert_to(x, 'UTF8'), 'hex')): PowerShell 5.1 làm hỏng tiếng Việt
# trong đầu ra của lệnh ngoài; hex không có ký tự xuống dòng như base64.
function ConvertFrom-Hex([string]$Hex) {
    $bytes = New-Object byte[] ($Hex.Length / 2)
    for ($i = 0; $i -lt $bytes.Length; $i++) { $bytes[$i] = [System.Convert]::ToByte($Hex.Substring($i * 2, 2), 16) }
    return [System.Text.Encoding]::UTF8.GetString($bytes)
}
# Từ khóa tìm kiếm từ một tên: cắt 150 ký tự, mã hóa phần trăm.
function Get-Query([string]$Name) {
    $cut = $Name
    if ($cut.Length -gt 150) { $cut = $cut.Substring(0, 150) }
    return [uri]::EscapeDataString($cut)
}

# redis-cli trong container redis; đối số truyền riêng từng cái (không qua stdin). Trả chuỗi đã cắt khoảng trắng.
function Invoke-Redis([string[]]$RedisArgs) {
    $out = & docker compose exec -T redis redis-cli @RedisArgs
    if ($LASTEXITCODE -ne 0) { throw "redis-cli lỗi: $($RedisArgs -join ' ')" }
    return (($out | Out-String).Trim())
}
# docker compose (stop, start) ghi tiến trình ra stderr; PowerShell 5.1 với 'Stop' coi đó là lỗi, nên hạ mức trong hàm.
function Invoke-Compose([string[]]$ComposeArgs) {
    $ErrorActionPreference = 'Continue'
    & docker compose @ComposeArgs 2>&1 | Out-Null
    return $LASTEXITCODE
}
function Get-Gen([long]$RestaurantId) {
    $v = Invoke-Redis @('GET', "restaurant:gen::$RestaurantId")
    if ([string]::IsNullOrEmpty($v)) { return 0 }
    return [long]$v
}
function Test-KeyExists([string]$Key) { return ((Invoke-Redis @('EXISTS', $Key)) -eq '1') }

function Login([string]$Email, [string]$Pass) {
    return Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = $Email; password = $Pass })
}

$script:accounts = New-Object System.Collections.Generic.List[object]

function New-TestAccount([string]$Kind, [string]$Role, [string]$Label, [string]$Email) {
    $secret = New-Password
    $r = Invoke-Api -Url "$idGw/auth/register/$Kind" -Body ([ordered]@{ fullName = "Smoke6 $Label"; email = $Email; phone = (New-Phone); password = $secret })
    Check "Đăng ký $Label ($Kind)" "201, roles=[$Role]" $r 201 { param($x) ($x.Json.roles.Count -eq 1) -and ($x.Json.roles[0] -eq $Role) } "roles=[$Role]"
    $acc = @{ Email = $Email; Password = $secret; Id = $r.Json.id; Token = $null; Ok = $false; Label = $Label; Role = $Role }
    if ($r.Status -eq 201) { $script:accounts.Add($acc) }
    $l = Login $Email $secret
    Check "Đăng nhập $Label" "200, roles=[$Role], có accessToken" $l 200 { param($x) $x.Json.accessToken -and ($x.Json.user.roles[0] -eq $Role) } "có accessToken, roles=[$Role]"
    if ($l.Status -eq 200 -and $l.Json.accessToken) { $acc.Token = $l.Json.accessToken; $acc.Ok = $true }
    return $acc
}

# Đăng nhập lại mọi tài khoản đang dùng (access token sống 15 phút).
function Update-Tokens {
    foreach ($acc in @($owner1, $ownerApprove, $ownerReject, $customer, $admin)) {
        $l = Login $acc.Email $acc.Password
        if ($l.Status -ne 200 -or -not $l.Json.accessToken) { throw "Đăng nhập lại $($acc.Email) trả mã $($l.Status): $($l.Text)" }
        $acc.Token = [string]$l.Json.accessToken
    }
}

# --- Đọc công khai -----------------------------------------------------------------------------------------------

function Get-Pub([string]$Path, [hashtable]$Headers = @{}, [int]$PauseMs = 130) {
    return Invoke-Api -Method GET -Url "$rsGw$Path" -Headers $Headers -PauseMs $PauseMs
}

# Mọi trang của một danh sách; trả mảng phần tử (không bọc thêm ở nơi gọi) và ghi mã lỗi đầu tiên vào $script:pageError.
$script:pageError = ''
function Get-AllPages([string]$Path, [int]$Size = 5) {
    $all = New-Object System.Collections.Generic.List[object]
    $script:pageError = ''
    $sep = '?'
    if ($Path.Contains('?')) { $sep = '&' }
    $page = 0
    while ($true) {
        $r = Get-Pub "$Path${sep}size=$Size&page=$page"
        if ($r.Status -ne 200) { $script:pageError = "trang $page trả $($r.Status): $($r.Text)"; break }
        foreach ($it in @($r.Json.content)) { $all.Add($it) }
        $page++
        if ($page -ge [int]$r.Json.totalPages) { break }
    }
    return , $all.ToArray()
}

# Duyệt đệ quy JSON, trả danh sách đường dẫn trường không được có (contracts/public-api.md mục 6). Ngoại lệ duy nhất:
# description của MÓN trong thực đơn (categories[].dishes[]), và (tính năng 007, D76) description ở GỐC phản hồi chi tiết
# quán ($.description; chỉ phản hồi chi tiết có trường này ở gốc). Danh sách quán, tìm món và mọi chỗ khác vẫn cấm.
$forbiddenNames = @('phone', 'ownerId', 'version', 'approvalStatus', 'reviewNote', 'reviewedBy', 'reviewedAt', 'documents',
    'openTime', 'closeTime', 'createdAt', 'updatedAt', 'submittedAt', 'image', 'images', 'imageUrl', 'logoUrl',
    'coverImageUrl', 'imagePath', 'imageKey', 'fileKey', 'storageKey', 'fileUrl', 'searchText', 'deletedAt')
function Find-Forbidden($Node, [string]$Path, [System.Collections.Generic.List[string]]$Bad) {
    if ($null -eq $Node) { return }
    if ($Node -is [System.Management.Automation.PSCustomObject]) {
        foreach ($p in $Node.PSObject.Properties) {
            $child = "$Path.$($p.Name)"
            $menuDish = ($Path -match '^\$\.categories\[\d+\]\.dishes\[\d+\]$')
            $detailRoot = ($Path -eq '$')
            if (($forbiddenNames -contains $p.Name) -or ($p.Name -eq 'description' -and -not $menuDish -and -not $detailRoot)) { $Bad.Add($child) }
            Find-Forbidden $p.Value $child $Bad
        }
    } elseif ($Node -is [System.Array]) {
        for ($i = 0; $i -lt $Node.Count; $i++) { Find-Forbidden $Node[$i] "$Path[$i]" $Bad }
    } elseif ($Node -is [string]) {
        if ($Node -match '(?i)(/image(\?|$)|\.(png|jpe?g|webp|pdf)$)') { $Bad.Add("$Path (chuỗi trông như đường ảnh hoặc tên tệp)") }
    }
}
function Test-NoForbidden([string]$Scenario, $Response) {
    $bad = New-Object System.Collections.Generic.List[string]
    Find-Forbidden $Response.Json '$' $bad
    Add-Result $Scenario 'không có trường nội bộ' "$($bad.Count) vi phạm: $($bad -join ', ')" ($Response.Status -eq 200 -and $bad.Count -eq 0)
}

function Get-Names($Items) { return @($Items | ForEach-Object { $_.name }) }

# --- Tệp thử ------------------------------------------------------------------------------------------------------

function New-TestFiles([string]$Dir) {
    $f = [ordered]@{}
    $f['Png'] = Join-Path $Dir 'mon.png'
    [System.IO.File]::WriteAllBytes($f['Png'], [System.Convert]::FromBase64String('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=='))
    $f['Pdf'] = Join-Path $Dir 'giay.pdf'
    [System.IO.File]::WriteAllText($f['Pdf'], "%PDF-1.4`n1 0 obj<<>>endobj`ntrailer<<>>`n%%EOF", $utf8NoBom)
    return $f
}

# --- Quán và món thử (đường của 004 và 005) -----------------------------------------------------------------------

function Submit-Restaurant($Account, [string]$Name) {
    return Invoke-Multipart -Url "$rsGw/restaurants/me" -Account $Account -Fields ([ordered]@{
            name = $Name; phone = '0901 234 567'; street = '12 Nguyen Trai'; ward = 'Phuong Ben Thanh'
            province = 'TP. Ho Chi Minh'; cuisineIds = @('2', '1') }) -Files ([ordered]@{
            businessLicense       = @{ Path = $files['Pdf']; Type = 'application/pdf' }
            foodSafetyCertificate = @{ Path = $files['Png']; Type = 'image/png' } })
}

function Approve-Documents([long]$RestaurantId, $Documents) {
    foreach ($d in @($Documents)) {
        $a = Invoke-Api -Url "$rsGw/admin/restaurants/$RestaurantId/documents/$($d.id)/approve" -Account $admin
        Check "Nền: Admin duyệt giấy $($d.docType) của quán $RestaurantId" '200, APPROVED' $a 200 { param($x) $x.Json.status -eq 'APPROVED' } 'APPROVED'
    }
}

$dishesUrl = "$rsGw/restaurants/me/dishes"
$catsUrl = "$rsGw/restaurants/me/menu-categories"
$adminDishes = "$rsGw/admin/dishes"

function New-Dish($Account, [string]$Name, $Price = '55000', $CategoryId = $null) {
    $fields = [ordered]@{ name = $Name; description = 'Mo ta mon thu'; price = $Price }
    if ($null -ne $CategoryId) { $fields['categoryId'] = $CategoryId }
    return Invoke-Multipart -Url $dishesUrl -Account $Account -Fields $fields -Files ([ordered]@{ image = @{ Path = $files['Png']; Type = 'image/png' } })
}
function Get-Dish($Account, $Id) { return Invoke-Api -Method GET -Url "$dishesUrl/$Id" -Account $Account }
function Get-DishVersion($Account, $Id) { return [int](Get-Dish $Account $Id).Json.version }

# Dựng món đã duyệt (qua đúng các đường API); sai thì ném lỗi để dừng khối đang chạy. Trả @{ Id; Name }.
function New-ApprovedDish([string]$Tag, $CategoryId = $null, $Price = '55000') {
    $name = "Mon Smoke6 $sfx $Tag"
    $r = New-Dish $owner1 $name -Price $Price -CategoryId $CategoryId
    if ($r.Status -ne 201) { throw "Dựng món '$Tag': thêm món trả $($r.Status): $($r.Text)" }
    $id = [long]$r.Json.id
    $a = Invoke-Api -Url "$adminDishes/$id/approve" -Account $admin
    if ($a.Status -ne 200) { throw "Dựng món '$Tag': Admin duyệt trả $($a.Status): $($a.Text)" }
    return @{ Id = $id; Name = $name }
}
function New-PendingDish([string]$Tag) {
    $name = "Mon Smoke6 $sfx $Tag"
    $r = New-Dish $owner1 $name
    if ($r.Status -ne 201) { throw "Dựng món '$Tag': thêm món trả $($r.Status): $($r.Text)" }
    return @{ Id = [long]$r.Json.id; Name = $name }
}

function Find-MenuDish($MenuResponse, [long]$DishId) {
    foreach ($g in @($MenuResponse.Json.categories)) { foreach ($d in @($g.dishes)) { if ($d.id -eq $DishId) { return @{ Dish = $d; Group = $g } } } }
    return $null
}

# Một thao tác ghi (W01 đến W17): nạp đệm → số thế hệ trước → ghi → hai khóa đệm mất ngay → số thế hệ tăng 1 → đọc lại
# ngay thấy thay đổi. $Write trả phản hồi của lời gọi ghi; $After nhận (chi tiết, thực đơn) và trả [bool].
function Test-Write([string]$Code, [string]$Title, [long]$RestaurantId, [scriptblock]$Write, [int]$WriteStatus,
    [scriptblock]$After, [string]$AfterDesc, [switch]$NoPrime) {
    $detailKey = "restaurant:detail::$RestaurantId"
    $menuKey = "restaurant:menu::$RestaurantId"
    if (-not $NoPrime) {
        $null = Get-Pub "/restaurants/$RestaurantId"
        $null = Get-Pub "/restaurants/$RestaurantId/menu"
        $primed = (Test-KeyExists $detailKey) -and (Test-KeyExists $menuKey)
        Add-Result "$Code`: nạp đệm chi tiết và thực đơn" 'cả hai khóa có trong Redis' "chi tiết: $(Test-KeyExists $detailKey), thực đơn: $(Test-KeyExists $menuKey)" $primed
    }
    $genBefore = Get-Gen $RestaurantId
    $w = & $Write
    Check "$Code`: $Title" "$WriteStatus" $w $WriteStatus
    if ($w.Status -ne $WriteStatus) { return }
    $gone = -not ((Test-KeyExists $detailKey) -or (Test-KeyExists $menuKey))
    Add-Result "$Code`: đệm bị xóa ngay sau khi ghi (trước khi đọc lại)" 'cả hai khóa không còn' "chi tiết: $(Test-KeyExists $detailKey), thực đơn: $(Test-KeyExists $menuKey)" $gone
    $genAfter = Get-Gen $RestaurantId
    Add-Result "$Code`: số thế hệ tăng đúng 1" "$($genBefore + 1)" "$genAfter (trước $genBefore)" ($genAfter -eq ($genBefore + 1))
    $d = Get-Pub "/restaurants/$RestaurantId"
    $m = Get-Pub "/restaurants/$RestaurantId/menu"
    $ok = $false
    try { $ok = [bool](& $After $d $m) } catch { $ok = $false }
    Add-Result "$Code`: đọc lại ngay thấy thay đổi ($AfterDesc)" "$AfterDesc" "chi tiết $($d.Status), thực đơn $($m.Status)$(if (-not $ok) { '; sai: ' + $m.Text })" $ok
}

# ---------------------------------------------------------------------------------------------------------------
# Tệp thử và điều kiện tiên quyết
# ---------------------------------------------------------------------------------------------------------------
Write-Host "smoke-006: hậu tố dữ liệu thử = $sfx; Gateway = $Gateway; Redis dừng: $(if ($IncludeRedisDown) { 'CÓ' } else { 'không' })" -ForegroundColor Cyan
try {
    $files = New-TestFiles $tmpDir
    $idProbe = Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = 'x@example.com'; password = 'x' }) -PauseMs 0
    if ($idProbe.Status -eq 503 -or $idProbe.Status -eq 0) { throw "Gateway trả $($idProbe.Status) cho identity-service (xem quickstart mục 1). $($idProbe.Error)" }
    $rsProbe = Get-Pub '/cuisine-types' -PauseMs 0
    if ($rsProbe.Status -ne 200) { throw "Gateway trả $($rsProbe.Status) cho GET /cuisine-types của restaurant-service. $($rsProbe.Error)" }
    $flyway = Invoke-Db "select string_agg(version, ',' order by installed_rank) from flyway_schema_history where success"
    if ($flyway -ne '1,2,3') { throw "flyway_schema_history của restaurant_db là '$flyway', cần '1,2,3'" }
    $redisPong = Invoke-Redis @('PING')
    if ($redisPong -ne 'PONG') { throw "Redis không trả PONG: '$redisPong'" }
    $probeList = Get-AllPages '/restaurants' 100
    $missingSample = @(($sampleOpen + $samplePaused) | Where-Object { (Get-Names $probeList) -notcontains $_ })
    if ($missingSample.Count -gt 0) { throw "Thiếu quán mẫu trong danh sách công khai: $($missingSample -join '; '). Chạy scripts/seed-sample-data.ps1 trước." }
} catch {
    Write-Host "Không đạt điều kiện tiên quyết: $($_.Exception.Message)" -ForegroundColor Red
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 2
}

$script:myRestaurants = New-Object System.Collections.Generic.List[long]
$redisStopped = $false

try {

# ===============================================================================================================
Section 'Nền' 'điều kiện, dữ liệu mẫu theo tên, tài khoản và quán thử'
# ===============================================================================================================
Add-Result 'Nền: flyway_schema_history của restaurant_db' '1,2,3' $flyway ($flyway -eq '1,2,3')
Add-Result 'Nền: Redis trả PONG' 'PONG' $redisPong ($redisPong -eq 'PONG')
Add-Result 'Nền: 10 quán mẫu đang mở và "Tiệm Bánh Hạt Dẻ" có trong danh sách công khai (theo tên)' 'đủ 11 tên' "$(@(($sampleOpen + $samplePaused) | Where-Object { (Get-Names $probeList) -contains $_ }).Count) tên" $true

$owner1 = New-TestAccount 'merchant' 'MERCHANT' 'chu quan 1' "smoke6$sfx.o1@example.com"
$ownerApprove = New-TestAccount 'merchant' 'MERCHANT' 'chu quan se duoc duyet' "smoke6$sfx.oa@example.com"
$ownerReject = New-TestAccount 'merchant' 'MERCHANT' 'chu quan se bi tu choi' "smoke6$sfx.or@example.com"
$customer = New-TestAccount 'customer' 'CUSTOMER' 'khach hang' "smoke6$sfx.c1@example.com"
$rAdmin = Login $adminEmail $AdminPassword
Check 'Đăng nhập Admin có sẵn' '200, roles=[ADMIN], có accessToken' $rAdmin 200 { param($x) $x.Json.accessToken -and ($x.Json.user.roles[0] -eq 'ADMIN') } 'ADMIN'
$admin = @{ Email = $adminEmail; Password = $AdminPassword; Id = $rAdmin.Json.user.id; Token = $rAdmin.Json.accessToken; Ok = [bool]$rAdmin.Json.accessToken }
if (-not ($owner1.Ok -and $ownerApprove.Ok -and $ownerReject.Ok -and $customer.Ok -and $admin.Ok)) { throw 'Thiếu token: dừng.' }

$r = Submit-Restaurant $owner1 "Quan Smoke6 $sfx A"
Check 'Nền: chủ quán 1 nộp hồ sơ' '201, PENDING' $r 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
$rest1 = [long]$r.Json.id
Approve-Documents $rest1 $r.Json.documents
$a = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1/approve" -Account $admin
Check 'Nền: Admin duyệt quán 1' '200, APPROVED' $a 200 { param($x) $x.Json.approvalStatus -eq 'APPROVED' } 'APPROVED'
$script:myRestaurants.Add($rest1)

# Hai quán chờ duyệt cho W16 và W17 (nộp hồ sơ ở nền; chưa duyệt)
$r = Submit-Restaurant $ownerApprove "Quan Smoke6 $sfx B"
Check 'Nền: quán sẽ được duyệt ở W16 nộp hồ sơ' '201, PENDING' $r 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
$restApprove = [long]$r.Json.id
Approve-Documents $restApprove $r.Json.documents
$r = Submit-Restaurant $ownerReject "Quan Smoke6 $sfx C"
Check 'Nền: quán sẽ bị từ chối ở W17 nộp hồ sơ' '201, PENDING' $r 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
$restReject = [long]$r.Json.id
foreach ($x in @($restApprove, $restReject)) { if ($x -gt 0) { $script:myRestaurants.Add($x) } }
if ($script:myRestaurants.Count -ne 3) { throw 'Không dựng đủ quán thử: dừng.' }

# ===============================================================================================================
Section 'Đọc' 'Story 1 đến 5 trên dữ liệu mẫu (so theo tên quán mẫu, không theo tổng)'
# ===============================================================================================================
try {
# --- Story 1: danh sách ---
$all = Get-AllPages '/restaurants' 5
Add-Result 'Story 1: duyệt mọi trang (size=5) không lỗi' 'mọi trang 200' "$($all.Count) quán; $script:pageError" ($script:pageError -eq '' -and $all.Count -ge 11)
$allNames = Get-Names $all
$missing = @($sampleOpen + $samplePaused | Where-Object { $allNames -notcontains $_ })
Add-Result 'Story 1: đủ 10 quán mẫu đang mở và quán tạm ngưng theo tên' 'không thiếu quán nào' "thiếu: $($missing -join '; ')" ($missing.Count -eq 0)
Add-Result 'Story 1: quán chờ duyệt "Hải Sản Biển Xanh" và quán thử chờ duyệt không có trong danh sách' 'không có' "$(@($allNames | Where-Object { $_ -eq $samplePending -or $_ -like "Quan Smoke6 $sfx B" -or $_ -like "Quan Smoke6 $sfx C" }) -join '; ')" `
    (@($allNames | Where-Object { $_ -eq $samplePending -or $_ -eq "Quan Smoke6 $sfx B" -or $_ -eq "Quan Smoke6 $sfx C" }).Count -eq 0)
$states = @($all | ForEach-Object { $_.operatingStatus })
$firstPaused = [array]::IndexOf($states, 'PAUSED')
$lastOpen = [array]::LastIndexOf($states, 'OPEN')
Add-Result 'Story 1: quán OPEN đứng trước mọi quán PAUSED' 'chỉ số quán PAUSED đầu tiên lớn hơn chỉ số OPEN cuối' "PAUSED đầu $firstPaused, OPEN cuối $lastOpen" ($firstPaused -lt 0 -or $firstPaused -gt $lastOpen)
$pausedItem = @($all | Where-Object { $_.name -eq $samplePaused })[0]
Add-Result 'Story 1: "Tiệm Bánh Hạt Dẻ" là PAUSED' 'PAUSED' "$($pausedItem.operatingStatus)" ($pausedItem.operatingStatus -eq 'PAUSED')
$page2 = Get-Pub '/restaurants?size=5&page=2'
Check 'Story 1: size=5&page=2' '200, tối đa 5 quán, đúng page và size' $page2 200 { param($x) ($x.Json.content.Count -le 5) -and ($x.Json.page -eq 2) -and ($x.Json.size -eq 5) } 'page, size'
Check 'Story 1: trang vượt dữ liệu (page=9999)' '200, content rỗng' (Get-Pub '/restaurants?page=9999') 200 { param($x) $x.Json.content.Count -eq 0 } 'content rỗng'
Check-Error 'Story 1: size=101' (Get-Pub '/restaurants?size=101') 400 'VALIDATION_ERROR' 'size'
Test-NoForbidden 'Story 1: trang đầu không lộ trường nội bộ (số điện thoại, đường ảnh, ...)' (Get-Pub '/restaurants?size=100')

# --- Story 2: chi tiết và thực đơn ---
$byName = @{}
foreach ($it in $all) { $byName[[string]$it.name] = [long]$it.id }
$pho = $byName['Phở Bát Đá Ông Tư']
$d = Get-Pub "/restaurants/$pho"
Check 'Story 2: chi tiết "Phở Bát Đá Ông Tư"' '200, đủ trường, có loại hình' $d 200 { param($x) $x.Json.name -and $x.Json.cuisines.Count -ge 1 -and $x.Json.street } 'name, cuisines, street'
Test-NoForbidden 'Story 2: chi tiết không lộ số điện thoại hay trường nội bộ' $d
$m = Get-Pub "/restaurants/$pho/menu"
$phoDishes = @($m.Json.categories | ForEach-Object { $_.dishes } | ForEach-Object { $_ })
Check 'Story 2: thực đơn "Phở Bát Đá Ông Tư"' '200, 10 món, đúng 2 món available=false' $m 200 { param($x) ($phoDishes.Count -eq 10) -and (@($phoDishes | Where-Object { $_.available -eq $false }).Count -eq 2) } "10 món, 2 hết (thực tế $($phoDishes.Count), hết $(@($phoDishes | Where-Object { $_.available -eq $false }).Count))"
Test-NoForbidden 'Story 2: thực đơn không lộ trường nội bộ (description của món là ngoại lệ)' $m
$tra = Get-Pub "/restaurants/$($byName['Trà Sữa Mây Chiều'])/menu"
$lastGroup = @($tra.Json.categories)[-1]
Check 'Story 2: thực đơn "Trà Sữa Mây Chiều": món không danh mục ở nhóm cuối' '200, nhóm cuối id null, name null' $tra 200 { param($x) ($null -eq $lastGroup.id) -and ($null -eq $lastGroup.name) -and ($lastGroup.dishes.Count -ge 1) } 'nhóm id null cuối'
Check 'Story 2: thực đơn "Chay An Nhiên" (mọi món chờ duyệt)' '200, categories rỗng' (Get-Pub "/restaurants/$($byName['Chay An Nhiên'])/menu") 200 { param($x) $x.Json.categories.Count -eq 0 } 'categories rỗng'
$pendingId = Get-DbValue "select id from restaurants where name like 'H%i S%n Bi%n Xanh' and approval_status = 'PENDING' limit 1"
if ($pendingId -match '^\d+$') {
    Check-Error 'Story 2: chi tiết quán chờ duyệt' (Get-Pub "/restaurants/$pendingId") 404 'RESTAURANT_NOT_FOUND'
    Check-Error 'Story 2: thực đơn quán chờ duyệt' (Get-Pub "/restaurants/$pendingId/menu") 404 'RESTAURANT_NOT_FOUND'
} else { Add-Skipped 'Story 2: quán chờ duyệt' '404' "không tìm thấy quán mẫu chờ duyệt trong DB ($pendingId)" }
Check-Error 'Story 2: mã 999999' (Get-Pub '/restaurants/999999') 404 'RESTAURANT_NOT_FOUND'
Check 'Story 2: mã "abc" không token' '401 (không khớp mẫu công khai)' (Get-Pub '/restaurants/abc') 401
$dishId = ($phoDishes | Select-Object -First 1).id
$img = Invoke-Api -Method GET -Url "$rsGw/dishes/$dishId/image"
if ($img.Status -eq 500 -and $img.Json.code -eq 'IMAGE_FILE_MISSING') {
    # Ảnh của dữ liệu mẫu nằm ở kho của nơi đã chạy seed (ví dụ volume Docker); service đang chạy dùng kho khác
    Add-Skipped 'Story 2: ảnh món mẫu công khai' '200, ảnh' 'kho ảnh của service đang chạy không chứa ảnh dữ liệu mẫu (500 IMAGE_FILE_MISSING); ảnh món thử được kiểm ở khối Ghi'
} else {
    Check 'Story 2: ảnh món mẫu công khai' '200, ảnh' $img 200 { param($x) $x.Headers['content-type'] -like 'image/*' } 'Content-Type image/*'
}

# --- Story 3: loại hình ---
$chay = Get-AllPages '/restaurants?cuisine=mon-chay' 100
$chayNames = Get-Names $chay
Add-Result 'Story 3: cuisine=mon-chay gồm quán có loại phụ' '"Cơm Niêu Hương Sen" và "Chay An Nhiên"' "$($chayNames -join '; ')" (($chayNames -contains 'Cơm Niêu Hương Sen') -and ($chayNames -contains 'Chay An Nhiên'))
Check-Error 'Story 3: cuisine=khong-co' (Get-Pub '/restaurants?cuisine=khong-co') 400 'VALIDATION_ERROR' 'cuisine'
Check-Error 'Story 3: hai giá trị cuisine' (Get-Pub '/restaurants?cuisine=mon-chay&cuisine=com') 400 'VALIDATION_ERROR' 'cuisine'
$ct = Get-Pub '/cuisine-types'
Check 'Story 3: /cuisine-types (đã đệm) giữ nguyên hình dạng 004' '200, 12 loại' $ct 200 { param($x) $x.Json.Count -eq 12 } '12 loại'

# --- Story 4: tìm kiếm ---
$bunbo = [uri]::EscapeDataString('bún bò')
$q1 = Get-AllPages "/dishes?q=$bunbo" 100
$q2 = Get-AllPages '/dishes?q=bun%20bo' 100
$q3 = Get-AllPages '/dishes?q=BUN%20BO' 100
Add-Result 'Story 4: "bún bò", "bun bo", "BUN BO" cùng tập món' 'bằng nhau và không rỗng' "$($q1.Count), $($q2.Count), $($q3.Count) món" `
    (($q1.Count -gt 0) -and ((@($q1 | ForEach-Object { $_.id }) -join ',') -eq (@($q2 | ForEach-Object { $_.id }) -join ',')) -and ((@($q2 | ForEach-Object { $_.id }) -join ',') -eq (@($q3 | ForEach-Object { $_.id }) -join ',')))
Add-Result 'Story 4: kết quả có "Bún bò Huế giò heo"' 'có' "$((Get-Names $q1) -join '; ')" ((Get-Names $q1) -contains 'Bún bò Huế giò heo')
Add-Result 'Story 4: "bun hue" không khớp "Bún bò Huế giò heo"' 'không có món đó' "$((Get-Names (Get-AllPages '/dishes?q=bun%20hue' 100)) -join '; ')" ((Get-Names (Get-AllPages '/dishes?q=bun%20hue' 100)) -notcontains 'Bún bò Huế giò heo')
Check-Error 'Story 4: q=a (1 ký tự)' (Get-Pub '/dishes?q=a') 400 'VALIDATION_ERROR' 'q'
Check-Error 'Story 4: đường món không có q' (Get-Pub '/dishes') 400 'VALIDATION_ERROR' 'q'
$rq = Get-AllPages '/restaurants?q=pho' 100
Add-Result 'Story 4: tìm quán "pho" gồm "Phở Bát Đá Ông Tư"' 'có' "$((Get-Names $rq) -join '; ')" ((Get-Names $rq) -contains 'Phở Bát Đá Ông Tư')
Check 'Story 4: món trong kết quả có đủ trường theo hợp đồng' '200, id, name, price, available, restaurant{id,name,operatingStatus,deliveryFee}' (Get-Pub "/dishes?q=$bunbo") 200 `
    { param($x) $c = $x.Json.content[0]; $c.id -and $c.name -and ($null -ne $c.price) -and ($null -ne $c.available) -and $c.restaurant.id -and $c.restaurant.name -and $c.restaurant.operatingStatus -and ($null -ne $c.restaurant.deliveryFee) } 'trường món và quán'
Test-NoForbidden 'Story 4: kết quả tìm món không lộ trường nội bộ' (Get-Pub "/dishes?q=$bunbo")

# --- Story 5: giá, so với tập tính độc lập từ thực đơn ---
$sampleIds = @{}
foreach ($n in ($sampleOpen + $samplePaused)) { $sampleIds[$n] = $byName[$n] }
$under = New-Object System.Collections.Generic.List[string]
foreach ($n in $sampleIds.Keys) {
    $mm = Get-Pub "/restaurants/$($sampleIds[$n])/menu"
    $prices = @($mm.Json.categories | ForEach-Object { $_.dishes } | ForEach-Object { $_ } | ForEach-Object { [long]$_.price })
    if (@($prices | Where-Object { $_ -le 20000 }).Count -gt 0) { $under.Add($n) }
}
$byPrice = Get-AllPages '/restaurants?maxPrice=20000' 100
$apiUnder = @((Get-Names $byPrice) | Where-Object { ($sampleOpen + $samplePaused) -contains $_ })
Add-Result 'Story 5: maxPrice=20000 trả đúng tập quán mẫu có món giá ≤ 20000 (tính từ thực đơn)' "$($under.Count) quán: $(($under | Sort-Object) -join '; ')" "$($apiUnder.Count) quán: $(($apiUnder | Sort-Object) -join '; ')" `
    ((($under | Sort-Object) -join ';') -ceq (($apiUnder | Sort-Object) -join ';'))
Check-Error 'Story 5: minPrice=5&maxPrice=1 (khoảng ngược)' (Get-Pub '/restaurants?minPrice=5&maxPrice=1') 400 'VALIDATION_ERROR' 'maxPrice'

# --- Ca bắt buộc: ký tự lạ qua Gateway thật. Ghi mã trạng thái thật và nội dung lỗi; lớp nào chặn thì ghi rõ ---
$base = Get-Pub '/restaurants?size=1'
$r1 = Get-Pub '/restaurants?q=%00&size=1'
Add-Result 'Ký tự lạ: GET /restaurants?q=%00 (chỉ ký tự U+0000 sau giải mã)' '200, như không có q (totalElements bằng danh sách đầy đủ)' "mã $($r1.Status); totalElements $($r1.Json.totalElements) so với $($base.Json.totalElements); thân: $(($r1.Text).Substring(0, [Math]::Min(300, $r1.Text.Length)))" `
    (($r1.Status -eq 200) -and ($r1.Json.totalElements -eq $base.Json.totalElements))
# %ZZ (mã hóa phần trăm sai): sinh viên chọn hướng A (2026-12-04). Gateway trả 400 thân rỗng, không Content-Type, do
# tầng HTTP trước ứng dụng của Gateway; KHÔNG theo định dạng lỗi chuẩn gateway-http.md mục 4. Hạn chế đã biết, ghi ở
# docs/tien-do-thiet-ke-csdl.md mục 16.3. Test đơn vị vẫn là bảo đảm chính.
foreach ($zzPath in @('/restaurants?q=%ZZ&size=1', '/dishes?q=%ZZ', '/restaurants?cuisine=%ZZ')) {
    $r2 = Get-Pub $zzPath
    $zzType = $r2.Headers['content-type']
    $zzOk = ($r2.Status -eq 400) -and ($r2.Text.Length -eq 0) -and [string]::IsNullOrEmpty($zzType)
    Add-Result "Ký tự lạ: GET $zzPath (mã hóa phần trăm sai)" 'Gateway trả 400, thân rỗng, không có Content-Type; không phải 5xx (tầng HTTP trước ứng dụng ở Gateway, không theo định dạng lỗi chuẩn)' `
        "mã $($r2.Status); Content-Type $(if ([string]::IsNullOrEmpty($zzType)) { '(không có)' } else { $zzType }); độ dài thân $($r2.Text.Length)" $zzOk
}
$r3 = Get-Pub '/dishes?q=%00'
Add-Result 'Ký tự lạ: GET /dishes?q=%00' '400 VALIDATION_ERROR tại q (từ khóa rỗng)' "mã $($r3.Status); code $($r3.Json.code); lỗi tại $(@($r3.Json.errors | ForEach-Object { $_.field }) -join ','); thân: $(($r3.Text).Substring(0, [Math]::Min(300, $r3.Text.Length)))" `
    (($r3.Status -eq 400) -and ($r3.Json.code -eq 'VALIDATION_ERROR') -and (@($r3.Json.errors | Where-Object { $_.field -eq 'q' }).Count -ge 1))
$r4 = Get-Pub '/restaurants?cuisine=%00'
Add-Result 'Ký tự lạ: GET /restaurants?cuisine=%00' '400 VALIDATION_ERROR tại cuisine' "mã $($r4.Status); code $($r4.Json.code); lỗi tại $(@($r4.Json.errors | ForEach-Object { $_.field }) -join ','); thân: $(($r4.Text).Substring(0, [Math]::Min(300, $r4.Text.Length)))" `
    (($r4.Status -eq 400) -and ($r4.Json.code -eq 'VALIDATION_ERROR') -and (@($r4.Json.errors | Where-Object { $_.field -eq 'cuisine' }).Count -ge 1))
$r5 = Get-Pub '/restaurants?minPrice=10000&maxPrice=50000&size=100'
Add-Result 'Giá hợp lệ: GET /restaurants?minPrice=10000&maxPrice=50000' '200, mọi quán là tập con của danh sách đầy đủ' "mã $($r5.Status); $($r5.Json.totalElements) quán" `
    (($r5.Status -eq 200) -and (@($r5.Json.content | Where-Object { $allNames -notcontains $_.name }).Count -eq 0))
$r6 = Get-Pub '/restaurants?minPrice=-1'
Add-Result 'Giá sai: GET /restaurants?minPrice=-1' '400 VALIDATION_ERROR tại minPrice' "mã $($r6.Status); code $($r6.Json.code); lỗi tại $(@($r6.Json.errors | ForEach-Object { $_.field }) -join ','); thân: $(($r6.Text).Substring(0, [Math]::Min(300, $r6.Text.Length)))" `
    (($r6.Status -eq 400) -and (@($r6.Json.errors | Where-Object { $_.field -eq 'minPrice' }).Count -ge 1))
$r7 = Get-Pub '/restaurants?minPrice=5&maxPrice=1'
Add-Result 'Giá sai: GET /restaurants?minPrice=5&maxPrice=1 (khoảng ngược)' '400 VALIDATION_ERROR tại maxPrice' "mã $($r7.Status); code $($r7.Json.code); lỗi tại $(@($r7.Json.errors | ForEach-Object { $_.field }) -join ','); thân: $(($r7.Text).Substring(0, [Math]::Min(300, $r7.Text.Length)))" `
    (($r7.Status -eq 400) -and (@($r7.Json.errors | Where-Object { $_.field -eq 'maxPrice' }).Count -ge 1))
$r8 = Get-Pub '/restaurants?q=a&cuisine=khong-co&minPrice=-1&maxPrice=abc&page=-1&size=0'
Add-Result 'Gom lỗi: q, cuisine, minPrice, maxPrice, page, size cùng sai' '400, đúng 6 lỗi theo thứ tự q, cuisine, minPrice, maxPrice, page, size' "mã $($r8.Status); lỗi tại $(@($r8.Json.errors | ForEach-Object { $_.field }) -join ',')" `
    (($r8.Status -eq 400) -and ((@($r8.Json.errors | ForEach-Object { $_.field }) -join ',') -eq 'q,cuisine,minPrice,maxPrice,page,size'))

# --- SC-003 trên dữ liệu mẫu (T157, chỉ đọc): quán mẫu và món mẫu không công khai không lộ ở bất kỳ đâu ---
# Quán mẫu là quán của chủ quán mau.quan*@example.com (mã chủ lấy ở identity_db). SQL chỉ dùng chữ ASCII, dấu nháy đơn.
$mauOwners = Invoke-IdentityDb "select coalesce(string_agg(id::text, ',' order by id), '') from users where email like 'mau.quan%@example.com'"
if ($mauOwners -notmatch '^\d+(,\d+)*$') { throw "Không lấy được mã chủ quán mau.*: '$mauOwners'" }
$sampleRows = Get-DbRows "select id, approval_status, encode(convert_to(name, 'UTF8'), 'hex') from restaurants where owner_id in ($mauOwners) order by id"
$sampleRest = @($sampleRows | ForEach-Object { $p = $_.Split('|'); [pscustomobject]@{ Id = [long]$p[0]; Status = $p[1]; Name = (ConvertFrom-Hex $p[2]) } })
$publicRest = @($sampleRest | Where-Object { $_.Status -eq 'APPROVED' })
$hiddenRest = @($sampleRest | Where-Object { $_.Status -ne 'APPROVED' })
Add-Result 'SC-003: quán mẫu (chủ mau.quan*) trong restaurant_db' '12 quán: 11 APPROVED (công khai), 1 không công khai' `
    "$($sampleRest.Count) quán: $($publicRest.Count) APPROVED, $($hiddenRest.Count) không công khai ($(($hiddenRest | ForEach-Object { "$($_.Id) $($_.Status)" }) -join '; '))" `
    (($sampleRest.Count -eq 12) -and ($publicRest.Count -eq 11) -and ($hiddenRest.Count -eq 1))
$allIds = @($all | ForEach-Object { [long]$_.id })
foreach ($hr in $hiddenRest) {
    $label = "quán ẩn ""$($hr.Name)"" (mã $($hr.Id), $($hr.Status))"
    Add-Result "SC-003: $label không có trong GET /restaurants (mọi trang)" 'không có' "$(@($allIds | Where-Object { $_ -eq $hr.Id }).Count) lần, $($all.Count) quán đã duyệt; $script:pageError" `
        ((@($allIds | Where-Object { $_ -eq $hr.Id }).Count -eq 0) -and ($script:pageError -eq ''))
    $byQ = Get-AllPages "/restaurants?q=$(Get-Query $hr.Name)" 100
    Add-Result "SC-003: $label không có khi tìm q=<tên quán>" 'không có (mọi trang)' "$($byQ.Count) quán trả về: $((Get-Names $byQ) -join '; '); $script:pageError" `
        ((@($byQ | Where-Object { [long]$_.id -eq $hr.Id }).Count -eq 0) -and ($script:pageError -eq ''))
    Check-Error "SC-003: chi tiết $label" (Get-Pub "/restaurants/$($hr.Id)") 404 'RESTAURANT_NOT_FOUND'
    Check-Error "SC-003: thực đơn $label" (Get-Pub "/restaurants/$($hr.Id)/menu") 404 'RESTAURANT_NOT_FOUND'
}
$publicIdList = ($publicRest | ForEach-Object { $_.Id }) -join ','
$hiddenRows = Get-DbRows ("select d.id, d.restaurant_id, d.price, d.approval_status, (d.deleted_at is not null), encode(convert_to(d.name, 'UTF8'), 'hex')" +
    " from dishes d join restaurants r on r.id = d.restaurant_id where r.owner_id in ($mauOwners)" +
    " and (d.approval_status <> 'APPROVED' or d.deleted_at is not null) order by d.id")
$hiddenDish = @($hiddenRows | ForEach-Object { $p = $_.Split('|')
        [pscustomobject]@{ Id = [long]$p[0]; RestaurantId = [long]$p[1]; Price = [long]$p[2]; Status = $p[3]; Deleted = ($p[4] -eq 't'); Name = (ConvertFrom-Hex $p[5]) } })
$kinds = "$(@($hiddenDish | Where-Object { -not $_.Deleted -and $_.Status -eq 'PENDING' }).Count) PENDING, " +
    "$(@($hiddenDish | Where-Object { -not $_.Deleted -and $_.Status -eq 'REJECTED' }).Count) REJECTED, " +
    "$(@($hiddenDish | Where-Object { -not $_.Deleted -and $_.Status -eq 'REMOVED' }).Count) REMOVED, " +
    "$(@($hiddenDish | Where-Object { $_.Deleted }).Count) xóa mềm"
Add-Result 'SC-003: món mẫu không công khai trong restaurant_db' '16: 13 PENDING, 1 REJECTED, 1 REMOVED, 1 xóa mềm' "$($hiddenDish.Count): $kinds" `
    (($hiddenDish.Count -eq 16) -and ($kinds -eq '13 PENDING, 1 REJECTED, 1 REMOVED, 1 xóa mềm'))
# Thực đơn của mọi quán mẫu công khai: không có mã món ẩn nào; tổng số món bằng số món công khai đếm ở database
$menuIds = New-Object System.Collections.Generic.List[long]
$menuErrors = New-Object System.Collections.Generic.List[string]
foreach ($pr in $publicRest) {
    $mm = Get-Pub "/restaurants/$($pr.Id)/menu"
    if ($mm.Status -ne 200) { $menuErrors.Add("$($pr.Id): $($mm.Status)"); continue }
    foreach ($g in @($mm.Json.categories)) { foreach ($dd in @($g.dishes)) { $menuIds.Add([long]$dd.id) } }
}
$dbVisible = [long](Invoke-Db "select count(*) from dishes where restaurant_id in ($publicIdList) and approval_status = 'APPROVED' and deleted_at is null")
$leaked = @($hiddenDish | Where-Object { $menuIds.Contains($_.Id) })
Add-Result "SC-003: thực đơn của $($publicRest.Count) quán mẫu công khai không có món ẩn nào" "0 món ẩn; tổng số món bằng database ($dbVisible)" `
    "$($leaked.Count) món ẩn ($(($leaked | ForEach-Object { $_.Id }) -join ',')); $($menuIds.Count) món trong thực đơn; lỗi: $($menuErrors -join '; ')" `
    (($leaked.Count -eq 0) -and ($menuIds.Count -eq $dbVisible) -and ($menuErrors.Count -eq 0))
foreach ($hd in $hiddenDish) {
    $label = "món ẩn mã $($hd.Id) ($(if ($hd.Deleted) { 'xóa mềm' } else { $hd.Status }), quán $($hd.RestaurantId), giá $($hd.Price))"
    $found = Get-AllPages "/dishes?q=$(Get-Query $hd.Name)" 100
    Add-Result "SC-003: $label không có khi tìm GET /dishes?q=<tên món>" 'không có (mọi trang)' "$($found.Count) món trả về, có món ẩn: $(@($found | Where-Object { [long]$_.id -eq $hd.Id }).Count -gt 0); $script:pageError" `
        ((@($found | Where-Object { [long]$_.id -eq $hd.Id }).Count -eq 0) -and ($script:pageError -eq ''))
    # Lọc đúng giá của món ẩn: tập quán trả về phải bằng tập tính độc lập ở database chỉ từ món công khai
    $byPriceHidden = Get-AllPages "/restaurants?minPrice=$($hd.Price)&maxPrice=$($hd.Price)" 100
    $apiSet = (@($byPriceHidden | ForEach-Object { [long]$_.id } | Sort-Object) -join ',')
    $dbSet = Invoke-Db ("select coalesce(string_agg(distinct r.id::text, ','), '') from restaurants r join dishes d on d.restaurant_id = r.id" +
        " where r.approval_status = 'APPROVED' and d.approval_status = 'APPROVED' and d.deleted_at is null and d.price = $($hd.Price)")
    $dbSet = (@($dbSet.Split(',') | Where-Object { $_ -ne '' } | ForEach-Object { [long]$_ } | Sort-Object) -join ',')
    $inApi = @($byPriceHidden | Where-Object { [long]$_.id -eq $hd.RestaurantId }).Count -gt 0
    Add-Result "SC-003: lọc minPrice=maxPrice=$($hd.Price) không làm quán $($hd.RestaurantId) khớp vì $label" "tập quán bằng tập tính từ món công khai: [$dbSet]" `
        "[$apiSet]; quán $($hd.RestaurantId) có trong kết quả: $inApi; $script:pageError" (($apiSet -eq $dbSet) -and ($script:pageError -eq ''))
}
} catch { Add-Crash 'Khối Đọc' $_ }

# ===============================================================================================================
Section 'Ghi' '17 thao tác W01 đến W17: nạp đệm, ghi qua Gateway, đệm bị xóa, đọc lại ngay thấy thay đổi'
# ===============================================================================================================
try {
Update-Tokens
function New-Cat($Account, [string]$Name) { return Invoke-Api -Url $catsUrl -Account $Account -Body ([ordered]@{ name = $Name }) }
$c1 = New-Cat $owner1 'Mon chinh'
$c2 = New-Cat $owner1 'Do uong'
if ($c1.Status -ne 201 -or $c2.Status -ne 201) { throw "Dựng danh mục: $($c1.Status), $($c2.Status)" }
$cat1 = [long]$c1.Json.id
$cat2 = [long]$c2.Json.id
$dish1 = New-ApprovedDish 'W03' $cat1
$dish2 = New-ApprovedDish 'W04' $cat1
$dish3 = New-ApprovedDish 'W05' $cat1
$dish4 = New-ApprovedDish 'W02' $cat1
$dish5 = New-ApprovedDish 'W06' $cat1
$dish6 = New-ApprovedDish 'W15' $cat1
$dishPending13 = New-PendingDish 'W13'
$dishPending14 = New-PendingDish 'W14'

# W01 thêm món
$newDishName = "Mon Smoke6 $sfx W01"
$script:w01 = $null
Test-Write 'W01' 'thêm món (chờ duyệt)' $rest1 { $script:w01 = New-Dish $owner1 $newDishName; $script:w01 } 201 { param($d, $m) ($null -eq (Find-MenuDish $m ([long]$script:w01.Json.id))) -and ($m.Status -eq 200) } 'thực đơn chưa có món chờ duyệt'
# W02 sửa món (về chờ duyệt, món biến khỏi thực đơn)
Test-Write 'W02' 'sửa tên món đã duyệt' $rest1 {
    Invoke-Multipart -Method PUT -Url "$dishesUrl/$($dish4.Id)" -Account $owner1 -Fields ([ordered]@{ version = (Get-DishVersion $owner1 $dish4.Id); name = "$($dish4.Name) sua"; description = 'Mo ta mon thu' })
} 200 { param($d, $m) $null -eq (Find-MenuDish $m $dish4.Id) } 'món biến khỏi thực đơn (chờ duyệt lại)'
# W03 đổi danh mục
Test-Write 'W03' 'đổi danh mục món' $rest1 {
    Invoke-Api -Method PUT -Url "$dishesUrl/$($dish1.Id)/category" -Account $owner1 -Body ([ordered]@{ version = (Get-DishVersion $owner1 $dish1.Id); categoryId = $cat2 })
} 200 { param($d, $m) $f = Find-MenuDish $m $dish1.Id; ($null -ne $f) -and ($f.Group.id -eq $cat2) } 'món ở nhóm mới'
# W04 đổi giá
Test-Write 'W04' 'đổi giá món' $rest1 {
    Invoke-Api -Method PUT -Url "$dishesUrl/$($dish2.Id)/price" -Account $owner1 -Body ([ordered]@{ version = (Get-DishVersion $owner1 $dish2.Id); price = 61000 })
} 200 { param($d, $m) $f = Find-MenuDish $m $dish2.Id; ($null -ne $f) -and ($f.Dish.price -eq 61000) } 'giá mới 61000'
# W05 còn, hết món
Test-Write 'W05' 'đánh dấu hết món' $rest1 {
    Invoke-Api -Method PUT -Url "$dishesUrl/$($dish3.Id)/availability" -Account $owner1 -Body ([ordered]@{ available = $false })
} 200 { param($d, $m) $f = Find-MenuDish $m $dish3.Id; ($null -ne $f) -and ($f.Dish.available -eq $false) } 'món available=false'
# W06 xóa món
Test-Write 'W06' 'xóa món' $rest1 { Invoke-Api -Method DELETE -Url "$dishesUrl/$($dish5.Id)" -Account $owner1 } 204 { param($d, $m) $null -eq (Find-MenuDish $m $dish5.Id) } 'món biến mất'
# W07 tạo danh mục
$script:w07 = $null
Test-Write 'W07' 'tạo danh mục' $rest1 { $script:w07 = New-Cat $owner1 'Trang mieng'; $script:w07 } 201 { param($d, $m) $m.Status -eq 200 } 'thực đơn đọc được (danh mục rỗng bị ẩn)'
$cat3 = [long]$script:w07.Json.id
# W08 đổi tên danh mục: đưa một món vào danh mục 3 để danh mục hiện trong thực đơn
$moved = Invoke-Api -Method PUT -Url "$dishesUrl/$($dish2.Id)/category" -Account $owner1 -Body ([ordered]@{ version = (Get-DishVersion $owner1 $dish2.Id); categoryId = $cat3 })
if ($moved.Status -ne 200) { throw "Đưa món vào danh mục 3 trả $($moved.Status)" }
Test-Write 'W08' 'đổi tên danh mục' $rest1 { Invoke-Api -Method PUT -Url "$catsUrl/$cat3" -Account $owner1 -Body ([ordered]@{ name = 'Trang mieng moi' }) } 200 `
    { param($d, $m) $f = Find-MenuDish $m $dish2.Id; ($null -ne $f) -and ($f.Group.name -ceq 'Trang mieng moi') } 'tên nhóm mới'
# W09 sắp xếp danh mục
$order = @($cat3, $cat2, $cat1)
Test-Write 'W09' 'sắp xếp lại danh mục' $rest1 { Invoke-Api -Method PUT -Url "$catsUrl/order" -Account $owner1 -Body ([ordered]@{ categoryIds = $order }) } 200 `
    { param($d, $m) $ids = @($m.Json.categories | Where-Object { $null -ne $_.id } | ForEach-Object { [long]$_.id }); (($ids | Where-Object { $order -contains $_ }) -join ',') -eq ((@($order) | Where-Object { $ids -contains $_ }) -join ',') } 'thứ tự nhóm theo thứ tự mới'
# W10 xóa danh mục (món sang nhóm không tên)
Test-Write 'W10' 'xóa danh mục đang có món' $rest1 { Invoke-Api -Method DELETE -Url "$catsUrl/$cat2" -Account $owner1 } 204 `
    { param($d, $m) $f = Find-MenuDish $m $dish1.Id; ($null -ne $f) -and ($null -eq $f.Group.id) } 'món sang nhóm không tên'
# W11 sửa thông tin quán
$newName = "Quan Smoke6 $sfx A doi ten"
Test-Write 'W11' 'sửa thông tin quán' $rest1 {
    $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $owner1
    Invoke-Api -Method PUT -Url "$rsGw/restaurants/me" -Account $owner1 -Body ([ordered]@{ version = [int]$me.Json.version; name = $newName; phone = '0933 111 222'; street = '99 Le Loi'; ward = 'Phuong Ben Nghe'; province = 'TP. Ho Chi Minh'; cuisineIds = @(2, 1) })
} 200 { param($d, $m) ($d.Json.name -ceq $newName) -and ($d.Json.street -ceq '99 Le Loi') } 'tên và địa chỉ mới'
# W12 bật nhận đơn
Test-Write 'W12' 'bật nhận đơn' $rest1 { Invoke-Api -Method PUT -Url "$rsGw/restaurants/me/operating-status" -Account $owner1 -Body ([ordered]@{ status = 'OPEN' }) } 200 `
    { param($d, $m) $d.Json.operatingStatus -eq 'OPEN' } 'operatingStatus OPEN'
# W13, W14, W15 Admin
Test-Write 'W13' 'Admin duyệt món' $rest1 { Invoke-Api -Url "$adminDishes/$($dishPending13.Id)/approve" -Account $admin } 200 `
    { param($d, $m) $null -ne (Find-MenuDish $m $dishPending13.Id) } 'món xuất hiện'
$img = Invoke-Api -Method GET -Url "$rsGw/dishes/$($dishPending13.Id)/image"
Check 'Ghi: ảnh công khai của món thử vừa được duyệt (theo mã món, phản hồi thực đơn không có đường ảnh)' '200, ảnh' $img 200 { param($x) $x.Headers['content-type'] -like 'image/*' } 'Content-Type image/*'
Test-Write 'W14' 'Admin từ chối món' $rest1 { Invoke-Api -Url "$adminDishes/$($dishPending14.Id)/reject" -Account $admin -Body ([ordered]@{ reason = 'smoke6 tu choi mon' }) } 200 `
    { param($d, $m) $null -eq (Find-MenuDish $m $dishPending14.Id) } 'món không xuất hiện'
Test-Write 'W15' 'Admin gỡ món' $rest1 { Invoke-Api -Url "$adminDishes/$($dish6.Id)/remove" -Account $admin -Body ([ordered]@{ reason = 'smoke6 go mon' }) } 200 `
    { param($d, $m) $null -eq (Find-MenuDish $m $dish6.Id) } 'món biến mất'
# W16, W17: quán chờ duyệt trả 404 và không được đệm, nên không có bước nạp đệm
$k404 = Get-Pub "/restaurants/$restApprove"
Add-Result 'W16: quán chờ duyệt trả 404 trước khi duyệt' '404 RESTAURANT_NOT_FOUND' "$($k404.Status) $($k404.Json.code)" (($k404.Status -eq 404) -and ($k404.Json.code -eq 'RESTAURANT_NOT_FOUND'))
Test-Write 'W16' 'Admin duyệt quán' $restApprove { Invoke-Api -Url "$rsGw/admin/restaurants/$restApprove/approve" -Account $admin } 200 `
    { param($d, $m) ($d.Status -eq 200) -and ($m.Status -eq 200) } 'quán từ 404 thành thấy được' -NoPrime
$k404 = Get-Pub "/restaurants/$restReject"
Add-Result 'W17: quán chờ duyệt trả 404 trước khi từ chối' '404 RESTAURANT_NOT_FOUND' "$($k404.Status) $($k404.Json.code)" (($k404.Status -eq 404) -and ($k404.Json.code -eq 'RESTAURANT_NOT_FOUND'))
Test-Write 'W17' 'Admin từ chối quán' $restReject { Invoke-Api -Url "$rsGw/admin/restaurants/$restReject/reject" -Account $admin -Body ([ordered]@{ reason = 'smoke6 tu choi quan' }) } 200 `
    { param($d, $m) ($d.Status -eq 404) -and ($m.Status -eq 404) } 'vẫn 404' -NoPrime
} catch { Add-Crash 'Khối Ghi' $_ }

# ===============================================================================================================
Section 'Đệm' 'khóa, thời gian sống, bản hỏng, không tìm thấy không tạo khóa'
# ===============================================================================================================
try {
$dk = "restaurant:detail::$rest1"
$mk = "restaurant:menu::$rest1"
Invoke-Redis @('DEL', $dk, $mk) | Out-Null
$null = Get-Pub "/restaurants/$rest1"
$null = Get-Pub "/restaurants/$rest1/menu"
$keys = @((Invoke-Redis @('--scan', '--pattern', "restaurant:*::$rest1")) -split "`r?`n" | Where-Object { $_ } | Sort-Object)
Add-Result 'Đệm: sau khi đọc, đúng các khóa chi tiết, thực đơn, số thế hệ của quán' "restaurant:detail::$rest1, restaurant:gen::$rest1, restaurant:menu::$rest1" ($keys -join ', ') `
    ((($keys -join ',') -eq "restaurant:detail::$rest1,restaurant:gen::$rest1,restaurant:menu::$rest1"))
$ttlD = [long](Invoke-Redis @('TTL', $dk))
$ttlM = [long](Invoke-Redis @('TTL', $mk))
Add-Result 'Đệm: thời gian sống chi tiết và thực đơn' 'trong khoảng 1 đến 600 giây' "chi tiết $ttlD, thực đơn $ttlM" (($ttlD -gt 0 -and $ttlD -le 600) -and ($ttlM -gt 0 -and $ttlM -le 600))
Add-Result 'Đệm: số thế hệ không có thời gian sống' '-1' "$(Invoke-Redis @('TTL', "restaurant:gen::$rest1"))" ((Invoke-Redis @('TTL', "restaurant:gen::$rest1")) -eq '-1')
$cached = Invoke-Redis @('GET', $dk)
Add-Result 'Đệm: giá trị là phong bì {"v":2,"data":...}' 'bắt đầu bằng {"v":2,"data":' "$($cached.Substring(0, [Math]::Min(40, $cached.Length)))" ($cached.StartsWith('{"v":2,"data":'))
$good = (Get-Pub "/restaurants/$rest1").Text
Invoke-Redis @('SET', $dk, 'khong-phai-json') | Out-Null
$after = Get-Pub "/restaurants/$rest1"
Add-Result 'Đệm: bản hỏng bị thay bằng bản đúng và vẫn trả 200 cùng nội dung' '200, nội dung như trước, khóa là phong bì {"v":2,"data":' "mã $($after.Status); khóa: $((Invoke-Redis @('GET', $dk)).Substring(0, 14))" `
    (($after.Status -eq 200) -and ($after.Text -ceq $good) -and ((Invoke-Redis @('GET', $dk)).StartsWith('{"v":2,"data":')))
$before404 = @((Invoke-Redis @('--scan', '--pattern', 'restaurant:*')) -split "`r?`n" | Where-Object { $_ }).Count
$null = Get-Pub '/restaurants/999999'
$null = Get-Pub '/restaurants/999999/menu'
$null = Get-Pub "/restaurants/$restReject"
$after404 = @((Invoke-Redis @('--scan', '--pattern', 'restaurant:*')) -split "`r?`n" | Where-Object { $_ }).Count
Add-Result 'Đệm: "không tìm thấy" (mã lạ, quán bị từ chối) không tạo khóa' "số khóa restaurant:* không đổi ($before404)" "$after404" ($after404 -eq $before404)
$null = Get-Pub '/cuisine-types'
Add-Result 'Đệm: danh sách loại hình có khóa cuisine-types::all, TTL không quá 86400 giây' '1 khóa, TTL trong (0, 86400]' "TTL $(Invoke-Redis @('TTL', 'cuisine-types::all'))" ((([long](Invoke-Redis @('TTL', 'cuisine-types::all'))) -gt 0) -and (([long](Invoke-Redis @('TTL', 'cuisine-types::all'))) -le 86400))
} catch { Add-Crash 'Khối Đệm' $_ }

# ===============================================================================================================
Section 'Bảo mật' 'token, header giả, đường không công khai, phương thức'
# ===============================================================================================================
try {
Update-Tokens
$anon = Get-Pub '/restaurants?size=5'
$bad = Get-Pub '/restaurants?size=5' @{ Authorization = 'Bearer khong.phai.token' }
Check 'Bảo mật: token sai trên đường công khai bị bỏ qua' '200, cùng nội dung như không token' $bad 200 { param($x) $x.Text -ceq $anon.Text } 'cùng nội dung'
$fake = Get-Pub '/restaurants?size=5' @{ 'X-User-Id' = '1'; 'X-User-Roles' = 'ADMIN' }
Check 'Bảo mật: header X-User-Id, X-User-Roles giả bị bỏ qua' '200, cùng nội dung như không token' $fake 200 { param($x) $x.Text -ceq $anon.Text } 'cùng nội dung'
Check 'Bảo mật: /restaurants/me không token' '401' (Get-Pub '/restaurants/me') 401
Check 'Bảo mật: /restaurants/me với header giả, không token' '401' (Get-Pub '/restaurants/me' @{ 'X-User-Id' = '1'; 'X-User-Roles' = 'MERCHANT' }) 401
Check 'Bảo mật: /restaurants/me với token khách hàng' '403' (Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $customer) 403
Check 'Bảo mật: /restaurants/me/menu không token' '401' (Get-Pub '/restaurants/me/menu') 401
foreach ($p in @('/restaurants/abc', '/restaurants/1a', '/restaurants/-1', "/restaurants/$rest1/x", "/restaurants/$rest1/menu/x")) {
    Check "Bảo mật: $p không khớp mẫu công khai, không token" '401' (Get-Pub $p) 401
}
Check 'Bảo mật: mã có số 0 đầu (007)' '200, cùng quán (khớp mẫu công khai, không 401)' (Get-Pub "/restaurants/00$rest1") 200 { param($x) $x.Json.id -eq $rest1 } 'cùng quán với mã không số 0'
foreach ($path in @("/restaurants/$rest1", '/restaurants', '/dishes?q=pho')) {
    $p = Invoke-Api -Method POST -Url "$rsGw$path" -RawBody '{}'
    Check-Error "Bảo mật: POST $path (đường công khai chỉ có GET)" $p 405 'METHOD_NOT_ALLOWED'
}
$h = Get-Pub '/restaurants?size=1'
Add-Result 'Bảo mật: đường công khai có header giới hạn tần suất' 'có X-RateLimit-Remaining' "$($h.Headers['x-ratelimit-remaining'])" ($null -ne $h.Headers['x-ratelimit-remaining'])
} catch { Add-Crash 'Khối Bảo mật' $_ }

# ===============================================================================================================
Section 'Hiệu năng' 'SC-002: 20 lượt đo mỗi loại, đạt khi giá trị lớn nhất dưới 1,0 giây'
# ===============================================================================================================
try {
function Measure-View([string]$Name, [string]$Path, [scriptblock]$BeforeEach = $null) {
    $null = Get-Pub $Path   # lượt làm nóng
    $times = New-Object System.Collections.Generic.List[double]
    $bad = 0
    for ($i = 0; $i -lt 20; $i++) {
        if ($null -ne $BeforeEach) { & $BeforeEach }
        $r = Get-Pub $Path
        if ($r.Status -ne 200) { $bad++ }
        $times.Add($r.Seconds)
    }
    $sorted = @($times | Sort-Object)
    $median = ($sorted[9] + $sorted[10]) / 2
    $max = $sorted[19]
    $fmt = [System.Globalization.CultureInfo]::InvariantCulture
    $measures.Add(("SC-002 {0}: trung vị {1} giây, lớn nhất {2} giây (20 lượt, ngưỡng 1,0)" -f $Name, $median.ToString('0.000', $fmt), $max.ToString('0.000', $fmt)))
    Add-Result "Hiệu năng: $Name" 'mọi lượt 200 và lớn nhất dưới 1,0 giây' ("lớn nhất {0} giây, trung vị {1}, lượt lỗi {2}" -f $max.ToString('0.000', $fmt), $median.ToString('0.000', $fmt), $bad) (($bad -eq 0) -and ($max -lt 1.0))
}
$dk = "restaurant:detail::$rest1"
$mk = "restaurant:menu::$rest1"
Measure-View 'danh sách quán' '/restaurants?size=20'
Measure-View 'lọc loại hình' '/restaurants?cuisine=bun-pho-mien&size=20'
Measure-View 'tìm món' '/dishes?q=bun'
Measure-View 'chi tiết quán, trúng đệm' "/restaurants/$rest1"
Measure-View 'chi tiết quán, trượt đệm' "/restaurants/$rest1" { Invoke-Redis @('DEL', $dk) | Out-Null }
Measure-View 'thực đơn, trúng đệm' "/restaurants/$rest1/menu"
Measure-View 'thực đơn, trượt đệm' "/restaurants/$rest1/menu" { Invoke-Redis @('DEL', $mk) | Out-Null }
# T158 (SC-002): thêm lọc khoảng giá, tìm quán, kết hợp bộ lọc, và chi tiết, thực đơn của một QUÁN MẪU
Measure-View 'lọc khoảng giá' '/restaurants?minPrice=20000&maxPrice=60000&size=20'
Measure-View 'tìm quán' '/restaurants?q=pho&size=20'
Measure-View 'kết hợp bộ lọc' '/restaurants?q=com&cuisine=com&maxPrice=50000'
$samplePho = Get-DbValue "select r.id from restaurants r where r.approval_status = 'APPROVED' and r.search_text = 'pho bat da ong tu' limit 1"
if ($samplePho -match '^\d+$') {
    $sdk = "restaurant:detail::$samplePho"
    $smk = "restaurant:menu::$samplePho"
    Measure-View 'chi tiết quán mẫu, trúng đệm' "/restaurants/$samplePho"
    Measure-View 'chi tiết quán mẫu, trượt đệm' "/restaurants/$samplePho" { Invoke-Redis @('DEL', $sdk) | Out-Null }
    Measure-View 'thực đơn quán mẫu, trúng đệm' "/restaurants/$samplePho/menu"
    Measure-View 'thực đơn quán mẫu, trượt đệm' "/restaurants/$samplePho/menu" { Invoke-Redis @('DEL', $smk) | Out-Null }
} else {
    Add-Result 'Hiệu năng: tìm quán mẫu "Phở Bát Đá Ông Tư" để đo' 'có mã quán' "không thấy ($samplePho)" $false
}
} catch { Add-Crash 'Khối Hiệu năng' $_ }

# ===============================================================================================================
if ($IncludeRedisDown) {
Section 'Redis dừng' 'đọc qua Gateway, ghi gọi thẳng service, đường cần đăng nhập; bật lại ở finally'
# ===============================================================================================================
try {
Update-Tokens
$fmt = [System.Globalization.CultureInfo]::InvariantCulture
$directProbe = Invoke-Api -Method GET -Url "$ServiceUrl/cuisine-types" -PauseMs 0
$direct = ($directProbe.Status -eq 200)
Write-Host '  dừng Redis: docker compose stop redis' -ForegroundColor Yellow
$redisStopped = $true   # đặt trước khi dừng: lỗi giữa chừng vẫn bật lại ở finally
$stopExit = Invoke-Compose @('stop', 'redis')
if ($stopExit -ne 0) { throw "docker compose stop redis thoát mã $stopExit" }
Start-Sleep -Seconds 2
$tList = Get-Pub '/restaurants?size=5'
Check 'Redis dừng: danh sách quán qua Gateway' '200' $tList 200
$measures.Add(("Redis dừng: danh sách {0} giây" -f $tList.Seconds.ToString('0.000', $fmt)))
$tDetail = Get-Pub "/restaurants/$rest1"
Check 'Redis dừng: chi tiết quán qua Gateway (đọc database, chậm thêm)' '200, đúng quán' $tDetail 200 { param($x) $x.Json.id -eq $rest1 } 'đúng quán'
$measures.Add(("Redis dừng: chi tiết {0} giây" -f $tDetail.Seconds.ToString('0.000', $fmt)))
$tMenu = Get-Pub "/restaurants/$rest1/menu"
Check 'Redis dừng: thực đơn qua Gateway' '200' $tMenu 200
$measures.Add(("Redis dừng: thực đơn {0} giây" -f $tMenu.Seconds.ToString('0.000', $fmt)))
$tSearch = Get-Pub '/dishes?q=pho'
Check 'Redis dừng: tìm món qua Gateway' '200' $tSearch 200
$measures.Add(("Redis dừng: tìm món {0} giây" -f $tSearch.Seconds.ToString('0.000', $fmt)))
$tMe = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $owner1
Check 'Redis dừng: đường cần đăng nhập qua Gateway' '503' $tMe 503
if ($direct) {
    $ownerHeaders = @{ 'X-User-Id' = [string]$owner1.Id; 'X-User-Roles' = 'MERCHANT' }
    $cur = Invoke-Api -Method GET -Url "$ServiceUrl/restaurants/me/dishes/$($dish2.Id)" -Headers $ownerHeaders
    $w = Invoke-Api -Method PUT -Url "$ServiceUrl/restaurants/me/dishes/$($dish2.Id)/price" -Headers $ownerHeaders -Body ([ordered]@{ version = [int]$cur.Json.version; price = 62000 })
    Check 'Redis dừng: ghi (đổi giá) gọi thẳng restaurant-service vẫn thành công' '200, giá 62000' $w 200 { param($x) $x.Json.price -eq 62000 } 'price 62000'
    $measures.Add(("Redis dừng: ghi đổi giá gọi thẳng service {0} giây" -f $w.Seconds.ToString('0.000', $fmt)))
} else {
    Add-Skipped 'Redis dừng: ghi gọi thẳng restaurant-service' '200' "không gọi thẳng được $ServiceUrl (mã $($directProbe.Status); chế độ Docker không publish cổng 8084)"
}
} catch { Add-Crash 'Khối Redis dừng' $_ }
finally {
    if ($redisStopped) {
        Write-Host '  bật lại Redis: docker compose start redis' -ForegroundColor Yellow
        $null = Invoke-Compose @('start', 'redis')
        $deadline = (Get-Date).AddSeconds(90)
        $healthy = $false
        while ((Get-Date) -lt $deadline) {
            $pong = ''
            try { $pong = (& docker compose exec -T redis redis-cli PING 2>$null | Out-String).Trim() } catch { $pong = '' }
            if ($pong -eq 'PONG') { $healthy = $true; break }
            Start-Sleep -Seconds 2
        }
        $redisStopped = -not $healthy
        Add-Result 'Redis dừng: bật lại Redis và chờ trả lời PONG' 'PONG trong 90 giây' "$(if ($healthy) { 'PONG' } else { 'không trả lời' })" $healthy
        if ($healthy) {
            # Gateway và service cần một lúc để nối lại
            $after = $null
            for ($i = 0; $i -lt 30; $i++) {
                $after = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $owner1 -PauseMs 1000
                if ($after.Status -eq 200) { break }
            }
            Add-Result 'Redis bật lại: đường cần đăng nhập qua Gateway trở lại' '200' "$($after.Status)" ($after.Status -eq 200)
        }
    }
}
}

} catch {
    Add-Crash 'Script' $_
} finally {
    # Quán thử còn chờ duyệt thì Admin từ chối để không tích hồ sơ chờ (theo mẫu smoke-005).
    try {
        if ($null -ne $admin -and $admin.Token -and $script:myRestaurants.Count -gt 0) {
            $admin.Token = [string](Login $adminEmail $AdminPassword).Json.accessToken
            $left = Get-DbValue "select id from restaurants where id in ($($script:myRestaurants -join ',')) and approval_status = 'PENDING'"
            foreach ($leftId in @($left -split "`r?`n" | Where-Object { $_ -match '^\d+$' })) {
                $c = Invoke-Api -Url "$rsGw/admin/restaurants/$leftId/reject" -Account $admin -Body ([ordered]@{ reason = 'smoke-006 don dep ho so' })
                Write-Host "  dọn hồ sơ chờ $leftId của lượt chạy: từ chối -> $($c.Status)" -ForegroundColor DarkYellow
            }
        }
    } catch { Write-Host "  không dọn được hồ sơ chờ: $($_.Exception.Message)" -ForegroundColor DarkYellow }
    if ($redisStopped) { Write-Host 'CẢNH BÁO: Redis có thể vẫn đang dừng. Chạy: docker compose start redis' -ForegroundColor Red }
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
}

# ---------------------------------------------------------------------------------------------------------------
# Bảng kết quả và tổng kết
# ---------------------------------------------------------------------------------------------------------------
$runClock.Stop()
$failed = @($results | Where-Object { -not $_.Ok })
$skipped = @($results | Where-Object { $_.Skipped }).Count
$pass = @($results | Where-Object { $_.Ok -and -not $_.Skipped }).Count
$fail = $failed.Count

Write-Host ""
Write-Host "================ KẾT QUẢ THEO KHỐI ================" -ForegroundColor Cyan
$blocks = @('Nền', 'Đọc', 'Ghi', 'Đệm', 'Bảo mật', 'Hiệu năng', 'Redis dừng')
$blockRows = foreach ($bl in $blocks) {
    $in = @($results | Where-Object { $_.Block -eq $bl })
    [pscustomobject]@{ Khoi = $bl; Tong = $in.Count; Dat = @($in | Where-Object { $_.Ok -and -not $_.Skipped }).Count
        Truot = @($in | Where-Object { -not $_.Ok }).Count; KhongKiemDuoc = @($in | Where-Object { $_.Skipped }).Count }
}
$blockRows | Format-Table -AutoSize | Out-String | Write-Host
if ($fail -gt 0) {
    Write-Host "Kịch bản không đạt:" -ForegroundColor Red
    foreach ($x in $failed) { Write-Host ("  [{0}] {1} | mong đợi: {2} | thực tế: {3}" -f $x.Block, $x.Scenario, $x.Expected, $x.Actual) -ForegroundColor Red }
}
Write-Host "Số đo:" -ForegroundColor Cyan
$measures | ForEach-Object { Write-Host "  $_" }
Write-Host "Tài khoản thử đã tạo (giữ lại trong identity_db; dọn bằng scripts/clean-test-data.ps1):" -ForegroundColor Cyan
$accountLines = @($script:accounts | ForEach-Object { "$($_.Email) ($($_.Role), id $($_.Id), $($_.Label))" })
$accountLines | ForEach-Object { Write-Host "  $_" }
Write-Host "  mã quán thử trong restaurant_db: $($script:myRestaurants -join ', ')"

$summary = "TỔNG KẾT: $($results.Count) kịch bản, $pass đạt, $fail không đạt, $skipped không kiểm được; $([int]$runClock.Elapsed.TotalSeconds) giây"
Write-Host ""
Write-Host $summary -ForegroundColor $(if ($fail -eq 0) { 'Green' } else { 'Red' })

if ($MarkdownOut) {
    $md = New-Object System.Collections.Generic.List[string]
    $md.Add('| Khối | Tổng | Đạt | Không đạt | Không kiểm được |')
    $md.Add('|------|------|-----|-----------|-----------------|')
    foreach ($b in $blockRows) { $md.Add(('| {0} | {1} | {2} | {3} | {4} |' -f $b.Khoi, $b.Tong, $b.Dat, $b.Truot, $b.KhongKiemDuoc)) }
    $md.Add('')
    $md.Add("**$summary**")
    $md.Add('')
    $md.Add('Số đo:')
    $md.Add('')
    foreach ($m in $measures) { $md.Add("- $m") }
    $md.Add('')
    $md.Add('Tài khoản thử đã tạo (giữ lại trong identity_db):')
    $md.Add('')
    foreach ($line in $accountLines) { $md.Add("- $line") }
    $md.Add('')
    $md.Add("Mã quán thử trong restaurant_db: $($script:myRestaurants -join ', ').")
    $md.Add('')
    $md.Add('| Khối | Kịch bản | Mong đợi | Thực tế | Kết quả |')
    $md.Add('|------|----------|----------|---------|---------|')
    foreach ($x in $results) {
        $cells = @($x.Scenario, $x.Expected, $x.Actual) | ForEach-Object { ([string]$_).Replace('|', '\|').Replace("`r", ' ').Replace("`n", ' ') }
        $verdict = if ($x.Skipped) { 'không kiểm được' } elseif ($x.Ok) { 'đạt' } else { '**KHÔNG ĐẠT**' }
        $md.Add(('| {0} | {1} | {2} | {3} | {4} |' -f $x.Block, $cells[0], $cells[1], $cells[2], $verdict))
    }
    $outPath = $MarkdownOut
    if (-not [System.IO.Path]::IsPathRooted($outPath)) { $outPath = Join-Path $repoRoot $outPath }
    [System.IO.File]::WriteAllLines($outPath, $md, $utf8NoBom)
    Write-Host "Đã ghi Markdown: $outPath"
}

if ($fail -gt 0) { exit 1 }
exit 0
