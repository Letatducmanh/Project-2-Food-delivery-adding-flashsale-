<#
.SYNOPSIS
  Chạy tự động các kịch bản của specs/007-anh-mo-ta-quan/quickstart.md mục 3 và 4 qua Gateway thật (T091).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, discovery-server); api-gateway (cổng 8080),
  identity-service và restaurant-service (đã có mã 007) đang chạy và đã đăng ký Eureka; dữ liệu mẫu của
  scripts/seed-sample-data.ps1 đã nạp, kể cả ảnh và mô tả quán (tính năng 007). Script KHÔNG tự khởi động service.

  Khối kịch bản:
    - Nền: điều kiện, tài khoản và quán thử (một quán APPROVED, một quán PENDING).
    - Dữ liệu mẫu: 11 quán mẫu công khai có hasLogo, hasCover và mô tả; quán 12 (PENDING) không có ảnh, mô tả, ảnh công
      khai 404.
    - Chủ quán: 12 bước của quickstart mục 3 (đặt, thay, xóa logo; ảnh bìa; mô tả có \r\n; 304 bằng ETag; 409 STALE_VERSION;
      xóa ảnh chưa có không đổi version; tệp .txt đổi đuôi 400 tại image; quán chờ duyệt ảnh 404 cùng thân; quán PENDING
      ghi 409 RESTAURANT_LOCKED), đọc lại chi tiết công khai thấy ngay thay đổi.
    - Song song: hai tab (hai curl.exe) đặt logo cùng version: đúng một 200, một 409 STALE_VERSION, còn đúng một tệp.
    - Kho: số tệp trong kho con restaurants/ khớp số cột logo_url, cover_image_url khác NULL; không có *.part. Chế độ host
      đọc <RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images>/restaurants, chỉ tin thư mục khi nó chứa tệp vừa ghi; không
      thì ghi "không kiểm được" (service chạy trong Docker: dùng -Docker).
    - Hiệu năng: thời gian đặt ảnh 5 MiB qua Gateway (SC-001, mục tiêu dưới 5 giây).
    - Docker (chỉ khi có -Docker): thư mục /data/restaurant-images/restaurants có trong volume restaurant_images và chứa
      tệp vừa ghi (việc chưa đo #4).
    - Redis dừng (chỉ khi có -WithRedisStop).
    - Dọn: xóa logo, ảnh bìa và mô tả của quán thử bằng API; quán thử còn PENDING bị Admin từ chối; sau đó kho không còn
      tệp của quán thử.

  - Dữ liệu thử có hậu tố ngẫu nhiên (email smoke7<hậu tố>..., tên quán "Quan Smoke7 <hậu tố> ..."), chạy lặp được. Email
    khớp mẫu smoke*@example.com nên scripts/clean-test-data.ps1 dọn được tài khoản và quán. Mật khẩu thử sinh ngẫu nhiên,
    không in ra. Admin dùng tài khoản dev có sẵn.
  - Mọi thay đổi dữ liệu đi qua API (Gateway; riêng khối Redis dừng gọi thẳng restaurant-service). Database chỉ được đọc
    (docker compose exec psql) để lấy khóa tệp và đối chiếu kho; Redis chỉ được đọc PING.
  - Mọi tệp thử nằm trong một thư mục tạm riêng của lượt chạy, luôn được xóa ở khối finally.
  - Thoát với mã 0 nếu mọi kịch bản đạt, 1 nếu có kịch bản không đạt, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả và số đo dạng Markdown vào tệp này.

.PARAMETER AdminPassword
  Mật khẩu của Admin có sẵn. Mặc định biến môi trường SMOKE_ADMIN_PASSWORD; không có thì dùng mật khẩu seed dev (công khai,
  chỉ cho máy dev, phải đổi trước demo). Giá trị không được in ra.

.PARAMETER Docker
  Mặc định TẮT. Bật thì đọc kho ảnh quán trong volume Docker restaurant_images (docker run một container chỉ đọc) thay cho
  thư mục host, và kiểm việc chưa đo #4.

.PARAMETER WithRedisStop
  Mặc định TẮT. Bật thì dừng Redis (docker compose stop redis), ghi mô tả và logo gọi thẳng restaurant-service, đọc chi tiết
  qua Gateway, rồi bật lại Redis ở finally. Redis dev dùng chung cho đăng nhập của cả hệ thống nên chỉ bật khi được phép.

.PARAMETER ServiceUrl
  Địa chỉ gọi thẳng restaurant-service cho khối Redis dừng. Mặc định http://localhost:8084.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$MarkdownOut = '',
    [string]$AdminPassword = $env:SMOKE_ADMIN_PASSWORD,
    [switch]$Docker,
    [switch]$WithRedisStop,
    [string]$ServiceUrl = 'http://localhost:8084'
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
$meUrl = "$rsGw/restaurants/me"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-007-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null
$MiB = 1048576

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:phoneSeq = 0
$script:block = 'Nền'

$adminEmail = 'admin@giaodoan.local'
if ([string]::IsNullOrEmpty($AdminPassword)) { $AdminPassword = 'Admin@123' }

# Tên quán mẫu của seed-sample-data.ps1 (quán 1 đến 11 công khai; quán 12 PENDING).
$samplePublic = @('Cơm Niêu Hương Sen', 'Phở Bát Đá Ông Tư', 'Bánh Mì Cô Hai Lúa', 'Trạm Ăn Vặt Hẻm 12', 'Trà Sữa Mây Chiều',
    'Cà Phê Hiên Nắng', 'Lẩu Nướng Bếp Than Hoa', 'Gà Rán Mắm Tỏi Cậu Út', 'Piazza Nhỏ Pizza và Mì Ý', 'Chay An Nhiên',
    'Tiệm Bánh Hạt Dẻ')
$samplePendingEmail = 'mau.quan12@example.com'
$restImgSub = 'restaurants'

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu smoke-006.ps1)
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

# Chạy curl.exe, trả @{ Status; Seconds; Text; Json; Headers; BodyFile; Error }.
function Invoke-Curl {
    param([string[]]$CurlArgs, [string]$OutFile, [string]$HdrFile, [string]$Method, [string]$Url, [int]$PauseMs = 130)
    $meta = (& curl.exe @CurlArgs)
    $exit = $LASTEXITCODE
    if ($exit -ne 0) {
        if ($PauseMs -gt 0) { Start-Sleep -Milliseconds $PauseMs }
        return @{ Status = 0; Seconds = 0.0; Text = ''; Json = $null; Headers = @{}; BodyFile = $OutFile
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
    return @{ Status = [int]$parts[0]; Seconds = [double]::Parse($parts[1], $fmt)
        Text = $text; Json = $json; Headers = $hdrs; BodyFile = $OutFile; Error = $null }
}

# Gọi API JSON bằng curl.exe. Thân gửi bằng tệp UTF-8 không BOM; header phụ gửi qua tệp (-H @tệp).
function Invoke-Api {
    param([string]$Method = 'POST', [string]$Url, $Body = $null, $Account = $null, [hashtable]$Headers = @{}, [int]$PauseMs = 130)
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $hdrFile = Join-Path $tmpDir "$id.hdr"
    $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-D', $hdrFile, '-w', '%{http_code}|%{time_total}')
    if ($null -ne $Body) {
        $f = Write-TextFile ($Body | ConvertTo-Json -Compress -Depth 5) 'json'
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + $f))
    }
    if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
    foreach ($k in $Headers.Keys) { $curlArgs += @('-H', ('@' + (Write-TextFile ("{0}: {1}" -f $k, $Headers[$k])))) }
    return Invoke-Curl -CurlArgs $curlArgs -OutFile $outFile -HdrFile $hdrFile -Method $Method -Url $Url -PauseMs $PauseMs
}

# Gọi API multipart/form-data. Trường chữ ghi ra tệp UTF-8 rồi gửi bằng -F "tên=<tệp". Tệp: @{ Path; Type; Name }.
function Invoke-Multipart {
    param([string]$Method = 'POST', [string]$Url, $Fields = $null, $Files = $null, $Account = $null, [hashtable]$Headers = @{}, [int]$PauseMs = 130)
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
            if ($f.Name) { $part += ';filename=' + $f.Name }
            $curlArgs += @('-F', $part)
        }
    }
    if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
    foreach ($k in $Headers.Keys) { $curlArgs += @('-H', ('@' + (Write-TextFile ("{0}: {1}" -f $k, $Headers[$k])))) }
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

# SQL chỉ dùng dấu nháy đơn và chữ ASCII (PowerShell 5.1 làm hỏng dấu nháy kép và tiếng Việt trong đối số dòng lệnh). CHỈ ĐỌC.
function Invoke-Db([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U restaurant_svc -d restaurant_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi: $Sql" }
    return (($out | Out-String).Trim())
}
function Invoke-IdentityDb([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U identity_svc -d identity_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi (identity_db): $Sql" }
    return (($out | Out-String).Trim())
}
function Get-DbLines([string]$Sql) {
    $v = Invoke-Db $Sql
    if ([string]::IsNullOrEmpty($v)) { return , ([string[]]@()) }
    return , ([string[]]@($v -split "`r?`n" | Where-Object { $_ -ne '' }))
}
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

function Login([string]$Email, [string]$Pass) {
    return Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = $Email; password = $Pass })
}

$script:accounts = New-Object System.Collections.Generic.List[object]

function New-TestAccount([string]$Label, [string]$Email) {
    $secret = New-Password
    $r = Invoke-Api -Url "$idGw/auth/register/merchant" -Body ([ordered]@{ fullName = "Smoke7 $Label"; email = $Email; phone = (New-Phone); password = $secret })
    Check "Đăng ký $Label" '201, roles=[MERCHANT]' $r 201 { param($x) ($x.Json.roles.Count -eq 1) -and ($x.Json.roles[0] -eq 'MERCHANT') } 'roles=[MERCHANT]'
    $acc = @{ Email = $Email; Password = $secret; Id = $r.Json.id; Token = $null; Ok = $false; Label = $Label }
    if ($r.Status -eq 201) { $script:accounts.Add($acc) }
    $l = Login $Email $secret
    Check "Đăng nhập $Label" '200, có accessToken' $l 200 { param($x) [bool]$x.Json.accessToken } 'có accessToken'
    if ($l.Status -eq 200 -and $l.Json.accessToken) { $acc.Token = $l.Json.accessToken; $acc.Ok = $true }
    return $acc
}

function Update-Tokens {
    foreach ($acc in @($owner1, $owner2, $admin)) {
        if ($null -eq $acc) { continue }
        $l = Login $acc.Email $acc.Password
        if ($l.Status -ne 200 -or -not $l.Json.accessToken) { throw "Đăng nhập lại $($acc.Email) trả mã $($l.Status)" }
        $acc.Token = [string]$l.Json.accessToken
    }
}

function Get-Pub([string]$Path, [hashtable]$Headers = @{}, [int]$PauseMs = 130) {
    return Invoke-Api -Method GET -Url "$rsGw$Path" -Headers $Headers -PauseMs $PauseMs
}

function Get-AllPages([string]$Path, [int]$Size = 100) {
    $all = New-Object System.Collections.Generic.List[object]
    $page = 0
    while ($true) {
        $r = Get-Pub "$Path`?size=$Size&page=$page"
        if ($r.Status -ne 200) { throw "GET $Path trang $page trả $($r.Status)" }
        foreach ($it in @($r.Json.content)) { $all.Add($it) }
        $page++
        if ($page -ge [int]$r.Json.totalPages) { break }
    }
    return , $all.ToArray()
}

function Get-Me($Account) { return Invoke-Api -Method GET -Url $meUrl -Account $Account }
function Get-Version($Account) { return [long](Get-Me $Account).Json.version }

function Set-Image($Account, [string]$Slot, $Version, $File) {
    return Invoke-Multipart -Method PUT -Url "$meUrl/$Slot" -Account $Account -Fields ([ordered]@{ version = [string]$Version }) -Files ([ordered]@{ image = $File })
}
function Clear-Image($Account, [string]$Slot, $Version) {
    return Invoke-Api -Method DELETE -Url "$meUrl/$Slot`?version=$Version" -Account $Account
}
function Set-Description($Account, $Version, [string]$Text) {
    return Invoke-Api -Method PUT -Url "$meUrl/description" -Account $Account -Body ([ordered]@{ version = [long]$Version; description = $Text })
}

function Get-Sha256([string]$Path) {
    if (-not (Test-Path -LiteralPath $Path)) { return '' }
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash
}

# --- Tệp thử ------------------------------------------------------------------------------------------------------

function New-TestFiles([string]$Dir) {
    Add-Type -AssemblyName System.Drawing
    $f = [ordered]@{}
    $bmp = New-Object System.Drawing.Bitmap(64, 64)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.Clear([System.Drawing.Color]::FromArgb(240, 236, 228)); $g.Dispose()
    $f['Jpg'] = Join-Path $Dir 'logo.jpg'
    $bmp.Save($f['Jpg'], [System.Drawing.Imaging.ImageFormat]::Jpeg)
    $f['Jpg2'] = Join-Path $Dir 'logo2.jpg'
    $bmp.SetPixel(1, 1, [System.Drawing.Color]::Black)
    $bmp.Save($f['Jpg2'], [System.Drawing.Imaging.ImageFormat]::Jpeg)
    $bmp.Dispose()
    $f['Png'] = Join-Path $Dir 'bia.png'
    [System.IO.File]::WriteAllBytes($f['Png'], [System.Convert]::FromBase64String('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=='))
    $f['Pdf'] = Join-Path $Dir 'giay.pdf'
    [System.IO.File]::WriteAllText($f['Pdf'], "%PDF-1.4`n1 0 obj<<>>endobj`ntrailer<<>>`n%%EOF", $utf8NoBom)
    $f['Txt'] = Join-Path $Dir 'khong-phai-anh.jpg'     # tệp chữ đổi đuôi .jpg
    [System.IO.File]::WriteAllText($f['Txt'], 'day khong phai anh', $utf8NoBom)
    # Ảnh 5 MiB đúng giới hạn: chữ ký JPEG rồi byte ngẫu nhiên (service chỉ kiểm chữ ký, không giải mã điểm ảnh – C1)
    $big = New-Object byte[] (5 * $MiB)
    (New-Object System.Random).NextBytes($big)
    $big[0] = 0xFF; $big[1] = 0xD8; $big[2] = 0xFF; $big[3] = 0xE0
    $f['Big'] = Join-Path $Dir 'lon-5mib.jpg'
    [System.IO.File]::WriteAllBytes($f['Big'], $big)
    return $f
}

function Submit-Restaurant($Account, [string]$Name) {
    return Invoke-Multipart -Url $meUrl -Account $Account -Fields ([ordered]@{
            name = $Name; phone = '0901 234 567'; street = '12 Nguyen Trai'; ward = 'Phuong Ben Thanh'
            province = 'TP. Ho Chi Minh'; cuisineIds = @('1') }) -Files ([ordered]@{
            businessLicense       = @{ Path = $files['Pdf']; Type = 'application/pdf' }
            foodSafetyCertificate = @{ Path = $files['Png']; Type = 'image/png' } })
}

# --- Kho ảnh quán -----------------------------------------------------------------------------------------------

$script:hostStore = $null
$script:storeWhy = 'chưa xác định'
$script:volImgs = ''
$script:pgImage = ''

function Get-HostStoreCandidate {
    $raw = $env:RESTAURANT_IMAGES_DIR
    if ([string]::IsNullOrWhiteSpace($raw)) { $raw = Join-Path $repoRoot 'data/restaurant-images' }
    elseif (-not [System.IO.Path]::IsPathRooted($raw)) { $raw = Join-Path $repoRoot $raw }
    return (Join-Path $raw $restImgSub)
}

# Tệp trong kho con restaurants/; $null khi không đọc được kho. Nơi gọi KHÔNG bọc @(...).
function Get-StoreFiles {
    if ($Docker) {
        if (-not $script:volImgs) { return $null }
        $o = & docker run --rm -v "$($script:volImgs):/d:ro" --entrypoint sh $script:pgImage -c ('if [ -d /d/' + $restImgSub + ' ]; then ls -1A /d/' + $restImgSub + '; fi')
        if ($LASTEXITCODE -ne 0) { return $null }
        return , ([string[]]@($o | Where-Object { -not [string]::IsNullOrWhiteSpace($_) }))
    }
    if ($null -eq $script:hostStore) { return $null }
    return , ([string[]]@(Get-ChildItem -LiteralPath $script:hostStore -File -Force | ForEach-Object { $_.Name }))
}

# Chế độ host: chỉ tin thư mục ứng viên khi nó chứa tệp vừa ghi (khóa đọc từ DB).
function Confirm-HostStore([string]$Key) {
    if ($Docker -or $null -ne $script:hostStore) { return }
    $cand = Get-HostStoreCandidate
    if ($Key -and (Test-Path -LiteralPath (Join-Path $cand $Key))) { $script:hostStore = $cand; $script:storeWhy = ''; return }
    $script:storeWhy = "thư mục '$cand' không chứa tệp vừa ghi; service có thể chạy trong Docker (dùng -Docker) hoặc dùng thư mục khác"
}

function Get-ImageKeys([string]$Where = 'true') {
    return Get-DbLines "select logo_url from restaurants where logo_url is not null and ($Where) union all select cover_image_url from restaurants where cover_image_url is not null and ($Where)"
}

# Đối chiếu kho: tệp trong restaurants/ đúng bằng tập khóa logo_url, cover_image_url khác NULL; không *.part.
function Check-Store([string]$Case) {
    $scenario = "Kho sau '$Case': số tệp trong $restImgSub/ khớp số cột ảnh khác NULL, không .part"
    $storeFiles = Get-StoreFiles
    if ($null -eq $storeFiles) { Add-Skipped $scenario 'khớp, 0 .part' $(if ($Docker) { 'không đọc được volume ảnh' } else { $script:storeWhy }); return }
    $keys = Get-ImageKeys
    $parts = @($storeFiles | Where-Object { $_ -like '*.part' })
    $extra = @($storeFiles | Where-Object { $_ -notlike '*.part' -and $keys -notcontains $_ })
    $missing = @($keys | Where-Object { $storeFiles -notcontains $_ })
    $ok = ($parts.Count -eq 0) -and ($extra.Count -eq 0) -and ($missing.Count -eq 0)
    Add-Result $scenario "tệp = cột ($($keys.Count)), 0 .part" "tệp $($storeFiles.Count), cột $($keys.Count), thừa $($extra.Count), thiếu $($missing.Count), .part $($parts.Count)" $ok
}

# --- curl song song (mẫu smoke-005.ps1) --------------------------------------------------------------------------

function Start-ParallelImage([string]$Url, [string]$Token, [string]$Tag, [long]$Version, [string]$ImagePath) {
    $bodyOut = (Join-Path $tmpDir "par-$Tag.body").Replace('\', '/')
    $cfg = Join-Path $tmpDir "par-$Tag.cfg"
    $code = Join-Path $tmpDir "par-$Tag.code"
    $lines = @('silent', 'show-error', 'request = "PUT"', "url = `"$Url`"", "header = `"Authorization: Bearer $Token`"",
        "form-string = `"version=$Version`"", "form = `"image=@$($ImagePath.Replace('\', '/'));type=image/jpeg`"",
        "output = `"$bodyOut`"", 'write-out = "%{http_code}"')
    [System.IO.File]::WriteAllLines($cfg, [string[]]$lines, $utf8NoBom)
    $p = Start-Process -FilePath 'curl.exe' -ArgumentList @('--config', ('"' + $cfg + '"')) -RedirectStandardOutput $code -WindowStyle Hidden -PassThru
    $null = $p.Handle
    return @{ Process = $p; Code = $code; Body = $bodyOut.Replace('/', '\') }
}
function Wait-Parallel($Job) {
    $null = $Job.Process.WaitForExit(30000)
    $status = 0
    if (Test-Path -LiteralPath $Job.Code) { [void][int]::TryParse(([System.IO.File]::ReadAllText($Job.Code)).Trim(), [ref]$status) }
    $text = ''
    if (Test-Path -LiteralPath $Job.Body) { $text = [System.IO.File]::ReadAllText($Job.Body, [System.Text.Encoding]::UTF8) }
    $json = $null
    if ($text.Trim().StartsWith('{')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    return @{ Status = $status; Text = $text; Json = $json }
}

# ---------------------------------------------------------------------------------------------------------------
# Tệp thử và điều kiện tiên quyết
# ---------------------------------------------------------------------------------------------------------------
Write-Host "smoke-007: hậu tố dữ liệu thử = $sfx; Gateway = $Gateway; Docker: $(if ($Docker) { 'CÓ' } else { 'không' }); Redis dừng: $(if ($WithRedisStop) { 'CÓ' } else { 'không' })" -ForegroundColor Cyan
try {
    $files = New-TestFiles $tmpDir
    $idProbe = Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = 'x@example.com'; password = 'x' }) -PauseMs 0
    if ($idProbe.Status -eq 503 -or $idProbe.Status -eq 0) { throw "Gateway trả $($idProbe.Status) cho identity-service. $($idProbe.Error)" }
    $rsProbe = Get-Pub '/cuisine-types' -PauseMs 0
    if ($rsProbe.Status -ne 200) { throw "Gateway trả $($rsProbe.Status) cho GET /cuisine-types của restaurant-service. $($rsProbe.Error)" }
    $flyway = Invoke-Db "select string_agg(version, ',' order by installed_rank) from flyway_schema_history where success"
    if ($flyway -ne '1,2,3') { throw "flyway_schema_history của restaurant_db là '$flyway', cần '1,2,3'" }
    $redisPong = Invoke-Redis @('PING')
    if ($redisPong -ne 'PONG') { throw "Redis không trả PONG: '$redisPong'" }
    # Service đã có mã 007? Đường ảnh công khai của một mã không tồn tại phải trả 404 RESTAURANT_NOT_FOUND (không phải 401/404 khác)
    $codeProbe = Get-Pub '/restaurants/999999999999/logo' -PauseMs 0
    if ($codeProbe.Status -ne 404 -or $codeProbe.Json.code -ne 'RESTAURANT_NOT_FOUND') { throw "GET /restaurants/{id}/logo trả $($codeProbe.Status) $($codeProbe.Json.code): Gateway hoặc restaurant-service chưa có mã 007?" }
    if ($Docker) {
        $pgId = [string](& docker compose ps -q postgres)
        $script:pgImage = [string](& docker inspect $pgId.Trim() --format '{{.Config.Image}}')
        $script:volImgs = [string](@(& docker volume ls --format '{{.Name}}') | Where-Object { $_ -match '_restaurant_images$' } | Select-Object -First 1)
        if (-not $script:volImgs) { throw 'Không thấy volume *_restaurant_images (chế độ -Docker).' }
    }
} catch {
    Write-Host "Không đạt điều kiện tiên quyết: $($_.Exception.Message)" -ForegroundColor Red
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 2
}

$script:myRestaurants = New-Object System.Collections.Generic.List[long]
$redisStopped = $false
$owner1 = $null; $owner2 = $null; $admin = $null
$rest1 = 0; $rest2 = 0

try {

# ===============================================================================================================
Section 'Nền' 'điều kiện, tài khoản và quán thử'
# ===============================================================================================================
Add-Result 'Nền: flyway_schema_history của restaurant_db' '1,2,3' $flyway ($flyway -eq '1,2,3')
Add-Result 'Nền: Redis trả PONG' 'PONG' $redisPong ($redisPong -eq 'PONG')

$owner1 = New-TestAccount 'chu quan duyet' "smoke7$sfx.o1@example.com"
$owner2 = New-TestAccount 'chu quan cho duyet' "smoke7$sfx.o2@example.com"
$rAdmin = Login $adminEmail $AdminPassword
Check 'Đăng nhập Admin có sẵn' '200, roles=[ADMIN]' $rAdmin 200 { param($x) $x.Json.accessToken -and ($x.Json.user.roles[0] -eq 'ADMIN') } 'ADMIN'
$admin = @{ Email = $adminEmail; Password = $AdminPassword; Token = $rAdmin.Json.accessToken; Ok = [bool]$rAdmin.Json.accessToken }
if (-not ($owner1.Ok -and $owner2.Ok -and $admin.Ok)) { throw 'Thiếu token: dừng.' }

$r = Submit-Restaurant $owner1 "Quan Smoke7 $sfx A"
Check 'Nền: chủ quán 1 nộp hồ sơ' '201, PENDING' $r 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
$rest1 = [long]$r.Json.id
if ($rest1 -gt 0) { $script:myRestaurants.Add($rest1) }
foreach ($d in @($r.Json.documents)) {
    $a = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1/documents/$($d.id)/approve" -Account $admin
    Check "Nền: Admin duyệt giấy $($d.docType)" '200' $a 200
}
$a = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1/approve" -Account $admin
Check 'Nền: Admin duyệt quán 1' '200, APPROVED' $a 200 { param($x) $x.Json.approvalStatus -eq 'APPROVED' } 'APPROVED'

$r = Submit-Restaurant $owner2 "Quan Smoke7 $sfx B"
Check 'Nền: chủ quán 2 nộp hồ sơ (để PENDING)' '201, PENDING' $r 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
$rest2 = [long]$r.Json.id
if ($rest2 -gt 0) { $script:myRestaurants.Add($rest2) }
if ($script:myRestaurants.Count -ne 2) { throw 'Không dựng đủ quán thử: dừng.' }

# ===============================================================================================================
Section 'Dữ liệu mẫu' '11 quán mẫu công khai có logo, ảnh bìa, mô tả; quán 12 thì không (seed-sample-data.ps1)'
# ===============================================================================================================
try {
    $list = Get-AllPages '/restaurants'
    $byName = @{}
    foreach ($it in $list) { $byName[[string]$it.name] = $it }
    $withLogo = @($samplePublic | Where-Object { $byName.ContainsKey($_) -and $byName[$_].hasLogo -eq $true })
    Add-Result 'Dữ liệu mẫu: danh sách công khai có 11 quán mẫu hasLogo: true' '11' "$($withLogo.Count) (thiếu: $(@($samplePublic | Where-Object { $withLogo -notcontains $_ }) -join '; '))" ($withLogo.Count -eq 11)
    $good = 0; $bad = New-Object System.Collections.Generic.List[string]
    foreach ($name in $samplePublic) {
        if (-not $byName.ContainsKey($name)) { $bad.Add("$name (không có trong danh sách)"); continue }
        $d = Get-Pub "/restaurants/$($byName[$name].id)"
        $logo = Get-Pub "/restaurants/$($byName[$name].id)/logo"
        $cover = Get-Pub "/restaurants/$($byName[$name].id)/cover"
        if ($d.Status -eq 200 -and $d.Json.hasCover -eq $true -and $d.Json.hasLogo -eq $true -and $null -ne $d.Json.description -and
            $logo.Status -eq 200 -and $cover.Status -eq 200 -and $logo.Headers['content-type'] -like 'image/*') { $good++ }
        else { $bad.Add("$name (chi tiết $($d.Status), hasCover $($d.Json.hasCover), mô tả $([bool]$d.Json.description), logo $($logo.Status), bìa $($cover.Status))") }
    }
    Add-Result 'Dữ liệu mẫu: mỗi quán mẫu công khai có hasLogo, hasCover, mô tả; logo và ảnh bìa công khai 200' '11' "$good$(if ($bad.Count) { '; sai: ' + ($bad -join '; ') })" ($good -eq 11)

    $owner12 = Invoke-IdentityDb "select id from users where email = '$samplePendingEmail'"
    if ($owner12 -notmatch '^\d+$') { Add-Result 'Dữ liệu mẫu: có tài khoản quán 12' 'có' "không ($owner12)" $false }
    else {
        $row12 = Invoke-Db "select id || '|' || approval_status || '|' || coalesce(logo_url,'-') || '|' || coalesce(cover_image_url,'-') || '|' || (description is null)::text from restaurants where owner_id = $owner12"
        $p = $row12.Split('|')
        Add-Result 'Dữ liệu mẫu: quán 12 PENDING, không logo, không ảnh bìa, không mô tả (đọc DB)' 'PENDING|-|-|true' (($p | Select-Object -Skip 1) -join '|') (($p.Count -eq 5) -and ($p[1] -eq 'PENDING') -and ($p[2] -eq '-') -and ($p[3] -eq '-') -and ($p[4] -eq 'true'))
        if ($p.Count -eq 5) {
            $l12 = Get-Pub "/restaurants/$($p[0])/logo"
            $c12 = Get-Pub "/restaurants/$($p[0])/cover"
            Add-Result 'Dữ liệu mẫu: logo và ảnh bìa công khai của quán 12 là 404 RESTAURANT_NOT_FOUND' '404 404' "$($l12.Status) $($c12.Status)" (($l12.Status -eq 404) -and ($c12.Status -eq 404) -and ($l12.Json.code -eq 'RESTAURANT_NOT_FOUND'))
            $d12 = Get-Pub "/restaurants/$($p[0])"
            Check 'Dữ liệu mẫu: chi tiết công khai quán 12 là 404' '404' $d12 404
        }
    }
} catch { Add-Crash 'Khối dữ liệu mẫu' $_ }

# ===============================================================================================================
Section 'Chủ quán' 'quickstart mục 3: 12 bước, đọc lại chi tiết công khai'
# ===============================================================================================================
try {
    # Bước 1
    $me = Get-Me $owner1
    Check 'Bước 1: GET /restaurants/me có description, hasLogo, hasCover, version' '200, đủ bốn trường, chưa có ảnh' $me 200 {
        param($x) ($x.Json.PSObject.Properties.Name -contains 'description') -and ($x.Json.hasLogo -eq $false) -and ($x.Json.hasCover -eq $false) -and ($null -ne $x.Json.version)
    } 'đủ trường, hasLogo false, hasCover false'
    $v0 = [long]$me.Json.version

    # Bước 2
    $w = Set-Image $owner1 'logo' $v0 @{ Path = $files['Jpg']; Type = 'image/jpeg' }
    Check 'Bước 2: PUT logo (JPEG nhỏ)' "200, hasLogo true, version $($v0 + 1)" $w 200 { param($x) ($x.Json.hasLogo -eq $true) -and ([long]$x.Json.version -eq $v0 + 1) } 'hasLogo, version + 1'
    $logoKey1 = Invoke-Db "select coalesce(logo_url,'') from restaurants where id = $rest1"
    Confirm-HostStore $logoKey1

    # Bước 3
    $pub = Get-Pub "/restaurants/$rest1/logo"
    Check 'Bước 3: GET logo công khai không token' '200, image/jpeg, public max-age=60, ETag, nosniff' $pub 200 {
        param($x) ($x.Headers['content-type'] -eq 'image/jpeg') -and ($x.Headers['cache-control'] -eq 'public, max-age=60') -and $x.Headers['etag'] -and ($x.Headers['x-content-type-options'] -eq 'nosniff')
    } 'tiêu đề'
    Add-Result 'Bước 3: byte ảnh công khai đúng tệp đã đặt' (Get-Sha256 $files['Jpg']) (Get-Sha256 $pub.BodyFile) ((Get-Sha256 $files['Jpg']) -eq (Get-Sha256 $pub.BodyFile))
    $etag1 = [string]$pub.Headers['etag']

    # Bước 4
    $nm = Get-Pub "/restaurants/$rest1/logo" -Headers @{ 'If-None-Match' = $etag1 }
    Check 'Bước 4: If-None-Match đúng ETag' '304' $nm 304

    # Ảnh của chính chủ quán (M3)
    $own = Invoke-Api -Method GET -Url "$meUrl/logo" -Account $owner1
    Check 'Chủ quán xem logo của mình' '200, private, no-cache' $own 200 { param($x) $x.Headers['cache-control'] -eq 'private, no-cache' } 'Cache-Control private'

    # Bước 5
    $stale = Set-Image $owner1 'logo' $v0 @{ Path = $files['Jpg2']; Type = 'image/jpeg' }
    Check-Error 'Bước 5: PUT logo với version cũ' $stale 409 'STALE_VERSION'

    # Thay logo: ETag đổi, tệp cũ bị xóa
    $w = Set-Image $owner1 'logo' (Get-Version $owner1) @{ Path = $files['Jpg2']; Type = 'image/jpeg' }
    Check 'Thay logo bằng ảnh khác' '200' $w 200
    $pub2 = Get-Pub "/restaurants/$rest1/logo"
    Add-Result 'Thay logo: ETag công khai đổi ngay' "khác $etag1" ([string]$pub2.Headers['etag']) (($pub2.Status -eq 200) -and ([string]$pub2.Headers['etag'] -ne $etag1))
    Check-Store 'thay logo'

    # Ảnh bìa
    $w = Set-Image $owner1 'cover' (Get-Version $owner1) @{ Path = $files['Png']; Type = 'image/png' }
    Check 'Đặt ảnh bìa (PNG)' '200, hasCover true' $w 200 { param($x) $x.Json.hasCover -eq $true } 'hasCover'
    $pc = Get-Pub "/restaurants/$rest1/cover"
    Check 'Ảnh bìa công khai' '200, image/png' $pc 200 { param($x) $x.Headers['content-type'] -eq 'image/png' } 'image/png'
    $w = Clear-Image $owner1 'cover' (Get-Version $owner1)
    Check 'Xóa ảnh bìa' '200, hasCover false' $w 200 { param($x) $x.Json.hasCover -eq $false } 'hasCover false'
    Check 'Ảnh bìa công khai sau khi xóa' '404' (Get-Pub "/restaurants/$rest1/cover") 404

    # Bước 6
    $w = Set-Description $owner1 (Get-Version $owner1) "Dòng 1`r`nDòng 2"
    Check 'Bước 6: PUT mô tả có \r\n' '200, mô tả "Dòng 1\nDòng 2"' $w 200 { param($x) [string]$x.Json.description -ceq "Dòng 1`nDòng 2" } 'đổi \r\n thành \n'

    # Bước 7
    $d = Get-Pub "/restaurants/$rest1"
    Check 'Bước 7: chi tiết công khai thấy ngay' '200, mô tả mới, hasLogo true, hasCover false' $d 200 {
        param($x) ([string]$x.Json.description -ceq "Dòng 1`nDòng 2") -and ($x.Json.hasLogo -eq $true) -and ($x.Json.hasCover -eq $false)
    } 'mô tả, hasLogo, hasCover'
    $allRest = Get-AllPages '/restaurants'    # gán trước: hàm trả nguyên mảng, đưa thẳng vào pipeline thì $_ là cả mảng
    $lst = @($allRest | Where-Object { [long]$_.id -eq $rest1 })
    Add-Result 'Danh sách công khai: quán thử có hasLogo true, không có description' 'hasLogo true, không description' "có quán: $($lst.Count -eq 1), hasLogo $($lst[0].hasLogo), description $($lst[0].PSObject.Properties.Name -contains 'description')" (($lst.Count -eq 1) -and ($lst[0].hasLogo -eq $true) -and -not ($lst[0].PSObject.Properties.Name -contains 'description'))

    # Bước 8
    $w = Set-Description $owner1 (Get-Version $owner1) '   '
    Check 'Bước 8: mô tả chỉ có khoảng trắng nghĩa là xóa' '200, description null' $w 200 { param($x) $null -eq $x.Json.description } 'null'
    Check 'Bước 8: chi tiết công khai thấy description null' '200, null' (Get-Pub "/restaurants/$rest1") 200 { param($x) $null -eq $x.Json.description } 'null'

    # Bước 9
    $vb = Get-Version $owner1
    $w = Clear-Image $owner1 'cover' $vb
    Check 'Bước 9: xóa ảnh bìa khi chưa có' "200, version giữ $vb" $w 200 { param($x) [long]$x.Json.version -eq $vb } 'version không đổi'

    # Bước 10
    $w = Set-Image $owner1 'logo' (Get-Version $owner1) @{ Path = $files['Txt']; Type = 'image/jpeg' }
    Check-Error 'Bước 10: tệp chữ đổi đuôi .jpg' $w 400 'VALIDATION_ERROR' 'image'

    # Bước 11
    $hidden = Get-Pub "/restaurants/$rest2/logo"
    $none = Get-Pub '/restaurants/999999999999/logo'
    Add-Result 'Bước 11: logo của quán chờ duyệt là 404 cùng thân với quán không tồn tại' '404 RESTAURANT_NOT_FOUND, cùng message' "$($hidden.Status) $($hidden.Json.code) '$($hidden.Json.message)' / $($none.Status) '$($none.Json.message)'" (($hidden.Status -eq 404) -and ($none.Status -eq 404) -and ($hidden.Json.code -eq 'RESTAURANT_NOT_FOUND') -and ($hidden.Json.message -eq $none.Json.message))

    # Bước 12
    $v2 = Get-Version $owner2
    Check-Error 'Bước 12: quán PENDING đặt logo' (Set-Image $owner2 'logo' $v2 @{ Path = $files['Jpg']; Type = 'image/jpeg' }) 409 'RESTAURANT_LOCKED'
    Check-Error 'Bước 12: quán PENDING đặt mô tả' (Set-Description $owner2 $v2 'Mo ta') 409 'RESTAURANT_LOCKED'
    Add-Result 'Bước 12: version quán PENDING không đổi' "$v2" "$(Get-Version $owner2)" ((Get-Version $owner2) -eq $v2)

    # Gateway: token sai và header giả không ảnh hưởng đường ảnh công khai
    $forged = Get-Pub "/restaurants/$rest1/logo" -Headers @{ 'Authorization' = 'Bearer khong.hop.le'; 'X-User-Id' = '1'; 'X-User-Roles' = 'ADMIN' }
    Check 'Gateway: logo công khai với token sai và header giả' '200' $forged 200
} catch { Add-Crash 'Khối chủ quán' $_ }

# ===============================================================================================================
Section 'Song song' 'hai tab đặt logo cùng version'
# ===============================================================================================================
try {
    $vr = Get-Version $owner1
    $before = Invoke-Db "select coalesce(logo_url,'') from restaurants where id = $rest1"
    $j1 = Start-ParallelImage "$meUrl/logo" $owner1.Token 'tab1' $vr $files['Jpg']
    $j2 = Start-ParallelImage "$meUrl/logo" $owner1.Token 'tab2' $vr $files['Jpg2']
    $t1 = Wait-Parallel $j1; $t2 = Wait-Parallel $j2
    $codes = (@($t1.Status, $t2.Status) | Sort-Object) -join ','
    $loser = @($t1, $t2) | Where-Object { $_.Status -eq 409 } | Select-Object -First 1
    Add-Result 'Hai tab PUT logo cùng version' 'đúng một 200 và một 409 STALE_VERSION' "mã $codes; code bên thua $($loser.Json.code)" (($codes -eq '200,409') -and ($loser.Json.code -eq 'STALE_VERSION'))
    $after = Invoke-Db "select coalesce(logo_url,'') || '|' || version::text from restaurants where id = $rest1"
    $pa = $after.Split('|')
    Add-Result 'Hai tab: logo đổi đúng một lần (version + 1)' "logo khác trước, version $($vr + 1)" "logo khác: $($pa[0] -ne $before), version $($pa[1])" (($pa[0] -ne $before) -and ([long]$pa[1] -eq $vr + 1))
    Check-Store 'hai tab'
} catch { Add-Crash 'Khối song song' $_ }

# ===============================================================================================================
Section 'Hiệu năng' 'SC-001: đặt ảnh 5 MiB qua Gateway dưới 5 giây'
# ===============================================================================================================
try {
    $w = Set-Image $owner1 'cover' (Get-Version $owner1) @{ Path = $files['Big']; Type = 'image/jpeg' }
    $secs = $w.Seconds.ToString('0.000', $fmt)
    Check "Đặt ảnh bìa 5 MiB ($(5 * $MiB) byte)" '200, dưới 5 giây' $w 200 { param($x) $x.Seconds -lt 5.0 } "dưới 5 giây (đo $secs giây)"
    $measures.Add("Đặt ảnh 5 MiB ($(5 * $MiB) byte) qua Gateway: $secs giây (mục tiêu dưới 5 giây; SC-001; việc chưa đo #5)")
    $big = Get-Pub "/restaurants/$rest1/cover"
    Add-Result 'Ảnh bìa 5 MiB đọc công khai đúng byte' (Get-Sha256 $files['Big']) (Get-Sha256 $big.BodyFile) (($big.Status -eq 200) -and ((Get-Sha256 $files['Big']) -eq (Get-Sha256 $big.BodyFile)))
    $measures.Add(("Đọc ảnh 5 MiB công khai: {0} giây" -f $big.Seconds.ToString('0.000', $fmt)))
    Check-Store 'ảnh 5 MiB'
} catch { Add-Crash 'Khối hiệu năng' $_ }

# ===============================================================================================================
if ($Docker) {
Section 'Docker' 'việc chưa đo #4: thư mục restaurants/ trong volume restaurant_images'
# ===============================================================================================================
try {
    $stat = & docker run --rm -v "$($script:volImgs):/d:ro" --entrypoint sh $script:pgImage -c ('if [ -d /d/' + $restImgSub + ' ]; then stat -c ''%U:%G %a'' /d/' + $restImgSub + '; else echo KHONG-CO; fi')
    $stat = (($stat | Out-String).Trim())
    $cur = Get-ImageKeys "id = $rest1"
    $vfiles = Get-StoreFiles
    $present = @($cur | Where-Object { $vfiles -contains $_ })
    Add-Result "Docker: /data/restaurant-images/$restImgSub có trong volume $($script:volImgs) và chứa ảnh vừa ghi" "thư mục có, $($cur.Count) tệp của quán thử" "thư mục: $stat; tệp của quán thử có trong volume: $($present.Count)/$($cur.Count)" (($stat -ne 'KHONG-CO') -and ($cur.Count -gt 0) -and ($present.Count -eq $cur.Count))
    $measures.Add("Docker (việc chưa đo #4): thư mục $restImgSub/ trong volume $($script:volImgs): $stat; $($vfiles.Count) tệp")
} catch { Add-Crash 'Khối Docker' $_ }
}

# ===============================================================================================================
if ($WithRedisStop) {
Section 'Redis dừng' 'ghi mô tả và logo gọi thẳng service, đọc chi tiết qua Gateway; bật lại ở finally'
# ===============================================================================================================
try {
    Update-Tokens
    $directProbe = Invoke-Api -Method GET -Url "$ServiceUrl/cuisine-types" -PauseMs 0
    Write-Host '  dừng Redis: docker compose stop redis' -ForegroundColor Yellow
    $redisStopped = $true
    $stopExit = Invoke-Compose @('stop', 'redis')
    if ($stopExit -ne 0) { throw "docker compose stop redis thoát mã $stopExit" }
    Start-Sleep -Seconds 2
    if ($directProbe.Status -eq 200) {
        $hdr = @{ 'X-User-Id' = [string]$owner1.Id; 'X-User-Roles' = 'MERCHANT' }
        $cur = Invoke-Api -Method GET -Url "$ServiceUrl/restaurants/me" -Headers $hdr
        $w = Invoke-Api -Method PUT -Url "$ServiceUrl/restaurants/me/description" -Headers $hdr -Body ([ordered]@{ version = [long]$cur.Json.version; description = 'Mo ta khi Redis dung' })
        Check 'Redis dừng: đặt mô tả gọi thẳng service' '200' $w 200
        $measures.Add(("Redis dừng: đặt mô tả {0} giây" -f $w.Seconds.ToString('0.000', $fmt)))
        $w = Invoke-Multipart -Method PUT -Url "$ServiceUrl/restaurants/me/logo" -Headers $hdr -Fields ([ordered]@{ version = [string]([long]$cur.Json.version + 1) }) -Files ([ordered]@{ image = @{ Path = $files['Jpg']; Type = 'image/jpeg' } })
        Check 'Redis dừng: đặt logo gọi thẳng service' '200' $w 200
        $measures.Add(("Redis dừng: đặt logo {0} giây" -f $w.Seconds.ToString('0.000', $fmt)))
    } else {
        Add-Skipped 'Redis dừng: ghi gọi thẳng restaurant-service' '200' "không gọi thẳng được $ServiceUrl (mã $($directProbe.Status))"
    }
    $d = Get-Pub "/restaurants/$rest1"
    Check 'Redis dừng: chi tiết qua Gateway thấy mô tả mới' '200' $d 200 { param($x) ($directProbe.Status -ne 200) -or ($x.Json.description -eq 'Mo ta khi Redis dung') } 'mô tả mới'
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
        Add-Result 'Redis dừng: bật lại và trả PONG' 'PONG trong 90 giây' "$(if ($healthy) { 'PONG' } else { 'không trả lời' })" $healthy
        if ($healthy) {
            $back = $null
            for ($i = 0; $i -lt 30; $i++) { $back = Invoke-Api -Method GET -Url $meUrl -Account $owner1 -PauseMs 1000; if ($back.Status -eq 200) { break } }
            $d = Get-Pub "/restaurants/$rest1"
            Check 'Redis bật lại: chi tiết công khai thấy dữ liệu mới' '200, mô tả mới' $d 200 { param($x) ($directProbe.Status -ne 200) -or ($x.Json.description -eq 'Mo ta khi Redis dung') } 'mô tả mới'
        }
    }
}
}

} catch {
    Add-Crash 'Script' $_
} finally {
    # ===========================================================================================================
    Section 'Dọn' 'xóa ảnh và mô tả của quán thử bằng API; từ chối quán thử còn PENDING'
    # ===========================================================================================================
    try {
        if ($null -ne $owner1 -and $owner1.Ok -and $rest1 -gt 0) {
            Update-Tokens
            foreach ($slot in @('logo', 'cover')) {
                $c = Clear-Image $owner1 $slot (Get-Version $owner1)
                Check "Dọn: xóa $slot của quán thử" '200' $c 200
            }
            $c = Set-Description $owner1 (Get-Version $owner1) ''
            Check 'Dọn: xóa mô tả của quán thử' '200, null' $c 200 { param($x) $null -eq $x.Json.description } 'null'
        }
        if ($null -ne $admin -and $admin.Token -and $rest2 -gt 0) {
            $c = Invoke-Api -Url "$rsGw/admin/restaurants/$rest2/reject" -Account $admin -Body ([ordered]@{ reason = 'smoke-007 don dep ho so' })
            Check 'Dọn: Admin từ chối quán thử còn PENDING' '200' $c 200
        }
        if ($script:myRestaurants.Count -gt 0) {
            $leftKeys = Get-ImageKeys "id in ($($script:myRestaurants -join ','))"
            Add-Result 'Dọn: quán thử không còn cột ảnh khác NULL' '0' "$($leftKeys.Count)" ($leftKeys.Count -eq 0)
            Check-Store 'dọn'
        }
    } catch { Add-Crash 'Khối dọn' $_ }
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
$blocks = @('Nền', 'Dữ liệu mẫu', 'Chủ quán', 'Song song', 'Hiệu năng', 'Docker', 'Redis dừng', 'Dọn')
$blockRows = foreach ($bl in $blocks) {
    $in = @($results | Where-Object { $_.Block -eq $bl })
    if ($in.Count -eq 0) { continue }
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
$accountLines = @($script:accounts | ForEach-Object { "$($_.Email) (MERCHANT, id $($_.Id), $($_.Label))" })
$accountLines | ForEach-Object { Write-Host "  $_" }
Write-Host "  mã quán thử trong restaurant_db: $($script:myRestaurants -join ', ')"

$mode = if ($Docker) { 'Docker' } else { 'host' }
$summary = "TỔNG KẾT ($mode): $($results.Count) kịch bản, $pass đạt, $fail không đạt, $skipped không kiểm được; $([int]$runClock.Elapsed.TotalSeconds) giây"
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
