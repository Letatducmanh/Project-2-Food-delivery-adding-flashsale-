<#
.SYNOPSIS
  Chạy tự động các kịch bản của specs/005-thuc-don/quickstart.md mục 3 qua Gateway thật (T089 đến T094).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, discovery-server); api-gateway (cổng 8080),
  identity-service và restaurant-service đang chạy và đã đăng ký Eureka (chạy từ máy host hoặc bằng profile gateway).
  Script KHÔNG tự khởi động service.

  Khối kịch bản: Nền; US5 danh mục; US1 thêm món; US2 Admin duyệt, từ chối, sự kiện; US3 sửa và gửi lại; US4 giá,
  còn/hết, xóa; US6 gỡ món và danh sách theo quán; Ảnh món; Bảo mật qua Gateway; Ngoài (tạm ngưng nhận đơn, hai
  curl.exe song song, SC-001, SC-002); cuối cùng là tệp ảnh mất khỏi kho (thuộc khối Ảnh món, đặt cuối vì làm kho thiếu
  tệp). Khi kho ảnh của restaurant-service không phải thư mục dùng chung của máy host (ví dụ volume Docker), các kịch bản
  kiểm kho tệp ghi "không kiểm được" thay vì đạt hoặc không đạt.

  - Dữ liệu thử có hậu tố ngẫu nhiên (email smoke5<hậu tố>..., tên quán và món chứa "Smoke5 <hậu tố>"), chạy lặp được.
    Script không xóa dữ liệu; tài khoản và hồ sơ thử được liệt kê ở cuối kết quả để dọn sau. Mật khẩu thử sinh ngẫu
    nhiên mỗi lượt, không in ra. Admin dùng tài khoản dev có sẵn (không tạo mới).
  - JSON gửi bằng tệp UTF-8 không BOM + curl.exe --data-binary "@tệp"; trường chữ của biểu mẫu gửi bằng
    curl.exe -F "tên=<tệp" (giữ đúng tiếng Việt); tệp tải lên gửi bằng curl.exe -F "tên=@tệp".
  - Mọi tệp thử nằm trong một thư mục tạm riêng của lượt chạy, luôn được xóa ở khối finally.
  - Thoát với mã 0 nếu mọi kịch bản đạt, 1 nếu có kịch bản không đạt, 2 nếu điều kiện tiên quyết hoặc tệp thử không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER MarkdownOut
  Nếu có, ghi bảng kết quả và số đo dạng Markdown vào tệp này.

.PARAMETER AdminPassword
  Mật khẩu của Admin có sẵn. Mặc định lấy từ biến môi trường SMOKE_ADMIN_PASSWORD; không có cả hai thì dùng mật khẩu
  seed dev (công khai, chỉ cho máy dev, phải đổi trước demo). Giá trị không được in ra.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$MarkdownOut = '',
    [string]$AdminPassword = $env:SMOKE_ADMIN_PASSWORD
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
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-005-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:phoneSeq = 0
$script:curlCalls = 0
$script:block = 'Nền'

$MiB = 1048576

# Admin có sẵn (dữ liệu khởi tạo của identity-service). Mật khẩu: tham số -AdminPassword, mặc định lấy từ biến môi
# trường SMOKE_ADMIN_PASSWORD; không có cả hai thì dùng mật khẩu SEED DEV dưới đây. Đây là mật khẩu seed CÔNG KHAI (nằm
# trong dữ liệu khởi tạo và tài liệu của repo), chỉ dùng cho máy dev và PHẢI ĐỔI TRƯỚC DEMO (ngoại lệ của T089). Tên biến
# PowerShell không phân biệt hoa thường nên $adminPassword ở dưới chính là tham số $AdminPassword. Mật khẩu của các tài
# khoản thử KHÔNG dùng giá trị này mà được sinh ngẫu nhiên ở New-Password.
$adminEmail = 'admin@giaodoan.local'
if ([string]::IsNullOrEmpty($AdminPassword)) { $AdminPassword = 'Admin@123' }

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung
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

function Reset-CurlCount { $script:curlCalls = 0 }

# Chạy curl.exe, đọc tệp thân và tệp header, trả @{ Status; Seconds; Text; Json; Headers; HeaderLines; BodyFile; Error }.
function Invoke-Curl {
    param([string[]]$CurlArgs, [string]$OutFile, [string]$HdrFile, [string]$Method, [string]$Url, [int]$PauseMs = 130)
    $script:curlCalls++
    $meta = (& curl.exe @CurlArgs)
    $exit = $LASTEXITCODE
    if ($exit -ne 0) {
        if ($PauseMs -gt 0) { Start-Sleep -Milliseconds $PauseMs }
        return @{ Status = 0; Seconds = 0.0; Text = ''; Json = $null; Headers = @{}; HeaderLines = @(); BodyFile = $OutFile
            Error = "curl.exe thoát mã $exit khi gọi $Method $Url" }
    }
    $parts = ([string]$meta).Split('|')
    $text = ''
    if (Test-Path -LiteralPath $OutFile) { $text = [System.IO.File]::ReadAllText($OutFile, [System.Text.Encoding]::UTF8) }
    $json = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    $hdrs = @{}
    $lines = @()
    if (Test-Path -LiteralPath $HdrFile) {
        $lines = [System.IO.File]::ReadAllLines($HdrFile)
        foreach ($line in $lines) {
            $i = $line.IndexOf(':')
            if ($i -gt 0) { $hdrs[$line.Substring(0, $i).Trim().ToLowerInvariant()] = $line.Substring($i + 1).Trim() }
        }
    }
    if ($PauseMs -gt 0) { Start-Sleep -Milliseconds $PauseMs }
    return @{ Status = [int]$parts[0]; Seconds = [double]::Parse($parts[1], [System.Globalization.CultureInfo]::InvariantCulture)
        Text = $text; Json = $json; Headers = $hdrs; HeaderLines = $lines; BodyFile = $OutFile; Error = $null }
}

# Gọi API JSON bằng curl.exe. Thân gửi bằng tệp UTF-8 không BOM.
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
    # Header phụ gửi qua tệp (-H @tệp): PowerShell 5.1 làm mất dấu nháy kép trong đối số, mà If-None-Match cần đúng ETag
    # có nháy.
    foreach ($k in $Headers.Keys) { $curlArgs += @('-H', ('@' + (Write-TextFile ("{0}: {1}" -f $k, $Headers[$k])))) }
    return Invoke-Curl -CurlArgs $curlArgs -OutFile $outFile -HdrFile $hdrFile -Method $Method -Url $Url -PauseMs $PauseMs
}

# Gọi API multipart/form-data. Trường chữ ghi ra tệp UTF-8 rồi gửi bằng -F "tên=<tệp" (đối số dòng lệnh của PowerShell
# 5.1 làm hỏng tiếng Việt). Tệp: @{ Path; Type; FileName }.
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
            if ($f.FileName) { $part += ';filename="' + $f.FileName + '"' }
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

# Kiểm tra mã HTTP và (tùy chọn) điều kiện thêm. Khối điều kiện chạy trong phạm vi của Check nên KHÔNG dùng biến trùng
# tên Scenario, Expected, Response, ExpectedStatus, Extra, ExtraDesc, passed, actual.
function Check([string]$Scenario, [string]$Expected, $Response, [int]$ExpectedStatus, [scriptblock]$Extra = $null, [string]$ExtraDesc = '') {
    $passed = ($Response.Status -eq $ExpectedStatus)
    $actual = "$($Response.Status)"
    $shown = "$($Response.Text)"
    if ($shown.Length -gt 600) { $shown = $shown.Substring(0, 600) + '…' }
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

# SQL chỉ dùng dấu nháy đơn (PowerShell 5.1 làm hỏng dấu nháy kép và tiếng Việt trong đối số dòng lệnh).
function Invoke-Db([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U restaurant_svc -d restaurant_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi: $Sql" }
    return (($out | Out-String).Trim())
}
function Get-DbValue([string]$Sql) {
    try { return (Invoke-Db $Sql) } catch { return "LỖI-DB: $($_.Exception.Message)" }
}
function Check-Db([string]$Scenario, [string]$Want, [string]$Sql) {
    $got = Get-DbValue $Sql
    Add-Result $Scenario $Want $got ($got -ceq $Want)
}

function Section([string]$Block, [string]$Title) {
    $script:block = $Block
    Write-Host ""; Write-Host "== $Block – $Title" -ForegroundColor Cyan
}

function Add-Crash([string]$What, $ErrorRecord) {
    Add-Result "$What chạy hết không lỗi ngoài dự kiến" 'không có ngoại lệ' "$($ErrorRecord.Exception.GetType().Name): $($ErrorRecord.Exception.Message) (dòng $($ErrorRecord.InvocationInfo.ScriptLineNumber))" $false
}

function Login([string]$Email, [string]$Pass) {
    return Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = $Email; password = $Pass })
}

$script:accounts = New-Object System.Collections.Generic.List[object]

function New-TestAccount([string]$Kind, [string]$Role, [string]$Label, [string]$Email) {
    $secret = New-Password
    $r = Invoke-Api -Url "$idGw/auth/register/$Kind" -Body ([ordered]@{ fullName = "Smoke5 $Label"; email = $Email; phone = (New-Phone); password = $secret })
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
    foreach ($acc in @($owner1, $owner2, $ownerPending, $ownerRejected, $ownerNone, $customer, $admin)) {
        $l = Login $acc.Email $acc.Password
        if ($l.Status -ne 200 -or -not $l.Json.accessToken) { throw "Đăng nhập lại $($acc.Email) trả mã $($l.Status): $($l.Text)" }
        $acc.Token = [string]$l.Json.accessToken
    }
}

function ConvertTo-Utc($Value) {
    if ($Value -is [datetime]) { return $Value.ToUniversalTime() }
    return [datetimeoffset]::Parse([string]$Value, [System.Globalization.CultureInfo]::InvariantCulture).UtcDateTime
}

function Get-FileSha([string]$Path) { return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash }

# --- Tệp thử -----------------------------------------------------------------------------------------------------

function New-BinaryFile([string]$Path, [long]$Length, [byte[]]$Head) {
    $bytes = New-Object byte[] $Length
    $Head.CopyTo($bytes, 0)
    [System.IO.File]::WriteAllBytes($Path, $bytes)
}

function New-TestFiles([string]$Dir) {
    $pngHead = [byte[]](0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    $jpgHead = [byte[]](0xFF, 0xD8, 0xFF)
    $f = [ordered]@{}
    $f['Png'] = Join-Path $Dir 'mon.png'
    [System.IO.File]::WriteAllBytes($f['Png'], [System.Convert]::FromBase64String('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=='))
    $f['Jpg'] = Join-Path $Dir 'mon.jpg'
    [System.IO.File]::WriteAllBytes($f['Jpg'], [byte[]](0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0xFF, 0xD9))
    $f['Pdf'] = Join-Path $Dir 'giay.pdf'
    [System.IO.File]::WriteAllText($f['Pdf'], "%PDF-1.4`n1 0 obj<<>>endobj`ntrailer<<>>`n%%EOF", $utf8NoBom)
    $f['FakePng'] = Join-Path $Dir 'gia.png'
    [System.IO.File]::WriteAllText($f['FakePng'], 'day khong phai anh', $utf8NoBom)
    $f['Empty'] = Join-Path $Dir 'rong.png'
    [System.IO.File]::WriteAllBytes($f['Empty'], (New-Object byte[] 0))
    $f['Png5'] = Join-Path $Dir 'dung-5mib.png'
    New-BinaryFile $f['Png5'] (5 * $MiB) $pngHead
    $f['Png5Plus'] = Join-Path $Dir 'qua-5mib.png'
    New-BinaryFile $f['Png5Plus'] (5 * $MiB + 1) $pngHead
    $f['Png7'] = Join-Path $Dir 'bay-mib.png'
    New-BinaryFile $f['Png7'] (7 * $MiB) $pngHead
    $expected = @{ Png5 = 5242880; Png5Plus = 5242881; Png7 = 7340032; Empty = 0 }
    foreach ($k in $expected.Keys) {
        $len = (Get-Item -LiteralPath $f[$k]).Length
        if ($len -ne $expected[$k]) { throw "Tệp thử $k dài $len byte, cần $($expected[$k])." }
    }
    return $f
}

# --- Quán thử (đường của tính năng 004) --------------------------------------------------------------------------

function Submit-Restaurant($Account, [string]$Name) {
    return Invoke-Multipart -Url "$rsGw/restaurants/me" -Account $Account -Fields ([ordered]@{
            name = $Name; phone = '0901 234 567'; street = '12 Nguyen Trai'; ward = 'Phuong Ben Thanh'
            province = 'TP. Ho Chi Minh'; cuisineIds = @('2', '1') }) -Files ([ordered]@{
            businessLicense       = @{ Path = $files['Pdf']; Type = 'application/pdf' }
            foodSafetyCertificate = @{ Path = $files['Png']; Type = 'image/png' } })
}

function Approve-Restaurant($Account, [string]$Label) {
    $r = Submit-Restaurant $Account "Quan Smoke5 $sfx $Label"
    Check "Nền: $Label nộp hồ sơ" '201, PENDING' $r 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
    $rid = [long]$r.Json.id
    foreach ($d in @($r.Json.documents)) {
        $a = Invoke-Api -Url "$rsGw/admin/restaurants/$rid/documents/$($d.id)/approve" -Account $admin
        Check "Nền: Admin duyệt giấy $($d.docType) của $Label" '200, APPROVED' $a 200 { param($x) $x.Json.status -eq 'APPROVED' } 'APPROVED'
    }
    $a = Invoke-Api -Url "$rsGw/admin/restaurants/$rid/approve" -Account $admin
    Check "Nền: Admin duyệt hồ sơ $Label" '200, APPROVED' $a 200 { param($x) $x.Json.approvalStatus -eq 'APPROVED' } 'APPROVED'
    return $rid
}

# --- Món ---------------------------------------------------------------------------------------------------------

$dishes = "$rsGw/restaurants/me/dishes"
$cats = "$rsGw/restaurants/me/menu-categories"
$adminDishes = "$rsGw/admin/dishes"

function New-Dish($Account, [string]$Name, [string]$Image = 'Png', [string]$Mime = 'image/png', $Price = '55000', $CategoryId = $null, $Description = 'Mo ta mon thu') {
    $fields = [ordered]@{}
    if ($null -ne $Name) { $fields['name'] = $Name }
    if ($null -ne $Description) { $fields['description'] = $Description }
    if ($null -ne $Price) { $fields['price'] = $Price }
    if ($null -ne $CategoryId) { $fields['categoryId'] = $CategoryId }
    $parts = $null
    if ($Image) { $parts = [ordered]@{ image = @{ Path = $files[$Image]; Type = $Mime } } }
    return Invoke-Multipart -Url $dishes -Account $Account -Fields $fields -Files $parts
}

function Edit-Dish($Account, $Id, $Version, [string]$Name, $Description, [string]$Image = '', [string]$Mime = 'image/png') {
    $fields = [ordered]@{}
    if ($null -ne $Version) { $fields['version'] = $Version }
    $fields['name'] = $Name
    if ($null -ne $Description) { $fields['description'] = $Description }
    $parts = $null
    if ($Image) { $parts = [ordered]@{ image = @{ Path = $files[$Image]; Type = $Mime } } }
    return Invoke-Multipart -Method PUT -Url "$dishes/$Id" -Account $Account -Fields $fields -Files $parts
}

function Get-Dish($Account, $Id) { return Invoke-Api -Method GET -Url "$dishes/$Id" -Account $Account }
function Set-Price($Account, $Id, $Version, $Price) { return Invoke-Api -Method PUT -Url "$dishes/$Id/price" -Account $Account -Body ([ordered]@{ version = $Version; price = $Price }) }
function Set-DishCategory($Account, $Id, $Version, $CategoryId) { return Invoke-Api -Method PUT -Url "$dishes/$Id/category" -Account $Account -Body ([ordered]@{ version = $Version; categoryId = $CategoryId }) }
function Set-Available($Account, $Id, $Value) { return Invoke-Api -Method PUT -Url "$dishes/$Id/availability" -Account $Account -Body ([ordered]@{ available = $Value }) }
function Remove-Own($Account, $Id) { return Invoke-Api -Method DELETE -Url "$dishes/$Id" -Account $Account }
function Approve-Dish($Id) { return Invoke-Api -Url "$adminDishes/$Id/approve" -Account $admin }
function Reject-Dish($Id, [string]$Reason) { return Invoke-Api -Url "$adminDishes/$Id/reject" -Account $admin -Body ([ordered]@{ reason = $Reason }) }
function Remove-Dish($Id, [string]$Reason) { return Invoke-Api -Url "$adminDishes/$Id/remove" -Account $admin -Body ([ordered]@{ reason = $Reason }) }
function Get-PublicImage($Id, [hashtable]$Headers = @{}, [int]$PauseMs = 130) { return Invoke-Api -Method GET -Url "$rsGw/dishes/$Id/image" -Headers $Headers -PauseMs $PauseMs }

# Dựng món ở trạng thái cho trước qua đúng các đường API; sai thì ném lỗi để dừng khối đang chạy. Trả @{ Id; Version; Name }.
function New-DishIn([string]$State, [string]$Tag, $Account = $null, [string]$Image = 'Png', $CategoryId = $null) {
    if ($null -eq $Account) { $Account = $owner1 }
    $name = "Mon Smoke5 $sfx $Tag"
    $mime = 'image/png'
    if ($Image -eq 'Jpg') { $mime = 'image/jpeg' }
    $r = New-Dish $Account $name -Image $Image -Mime $mime -CategoryId $CategoryId
    if ($r.Status -ne 201) { throw "Dựng món '$Tag': thêm món trả $($r.Status): $($r.Text)" }
    $id = [long]$r.Json.id
    $last = $r
    if ($State -eq 'APPROVED' -or $State -eq 'REMOVED') { $last = Approve-Dish $id }
    if ($State -eq 'REJECTED') { $last = Reject-Dish $id "ly do dung mon $Tag" }
    if ($State -eq 'REMOVED' -and $last.Status -eq 200) { $last = Remove-Dish $id "ly do go mon $Tag" }
    if ($last.Json.approvalStatus -ne $State) { throw "Dựng món '$Tag' ở $State thất bại: $($last.Status) $($last.Text)" }
    return @{ Id = $id; Version = [int]$last.Json.version; Name = $name }
}

# trạng thái|giá|còn món|version|danh mục|gửi lại|đã xóa mềm
function Get-DishRow($Id) {
    return (Get-DbValue "select approval_status || '|' || price::text || '|' || is_available::text || '|' || version::text || '|' || coalesce(category_id::text, 'null') || '|' || resubmitted::text || '|' || (deleted_at is not null)::text from dishes where id = $Id")
}
function Get-ImageKey($Id) { return (Get-DbValue "select image_url from dishes where id = $Id") }
function Get-EventCount($DishId, [string]$Type = '') {
    $where = "aggregate_type = 'Dish' and aggregate_id = '$DishId'"
    if ($Type) { $where += " and event_type = '$Type'" }
    return (Get-DbValue "select count(*) from outbox_events where $where")
}
function Get-MyDishCount { return (Get-DbValue "select count(*) from dishes where restaurant_id in ($($script:myRestaurants -join ','))") }

# Tìm món trong hàng chờ của Admin qua mọi trang. Trả @{ Found; Items; Status }.
function Find-InQueue($DishId) {
    $all = New-Object System.Collections.Generic.List[object]
    $found = $null
    $page = 0
    while ($true) {
        $r = Invoke-Api -Method GET -Url "$adminDishes/pending?page=$page&size=100" -Account $admin
        if ($r.Status -ne 200) { return @{ Found = $null; Items = $all; Status = $r.Status } }
        foreach ($it in @($r.Json.content)) { $all.Add($it); if ($it.id -eq $DishId) { $found = $it } }
        $page++
        if ($page -ge [int]$r.Json.totalPages) { break }
    }
    return @{ Found = $found; Items = $all; Status = 200 }
}
function Test-QueueOrder($Items) {
    $prev = $null
    foreach ($it in $Items) {
        $t = ConvertTo-Utc $it.submittedAt
        if ($null -ne $prev) { if ($t -lt $prev.T -or ($t -eq $prev.T -and $it.id -lt $prev.Id)) { return $false } }
        $prev = @{ T = $t; Id = $it.id }
    }
    return $true
}
function Test-Ascending($Ids) {
    $prev = [long]::MinValue
    foreach ($i in $Ids) { if ([long]$i -le $prev) { return $false }; $prev = [long]$i }
    return $true
}

# --- Kho ảnh -----------------------------------------------------------------------------------------------------

$script:imgDir = $null
$script:imgDirWhy = 'chưa xác định'
$script:dirBaseline = @()

function Get-ImgDirCandidate {
    $raw = $env:RESTAURANT_IMAGES_DIR
    if ([string]::IsNullOrWhiteSpace($raw)) { return (Join-Path $repoRoot 'data/restaurant-images') }
    if (-not [System.IO.Path]::IsPathRooted($raw)) { return (Join-Path $repoRoot $raw) }
    return $raw
}
function Get-DirFileNames([string]$Dir) {
    if (-not (Test-Path -LiteralPath $Dir -PathType Container)) { return @() }
    return @(Get-ChildItem -LiteralPath $Dir -File -Force | ForEach-Object { $_.Name })
}
# Chỉ tin thư mục ứng viên khi nó chứa tệp vừa ghi (khóa đọc từ DB).
function Confirm-ImgDir([string]$Key) {
    $cand = Get-ImgDirCandidate
    if ($Key -and (Test-Path -LiteralPath (Join-Path $cand $Key))) { $script:imgDir = $cand; $script:imgDirWhy = ''; return }
    $script:imgDirWhy = "thư mục '$cand' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác"
}
function Check-File([string]$Scenario, [string]$Key, [bool]$ShouldExist) {
    $want = if ($ShouldExist) { 'tệp có trong kho' } else { 'tệp không còn trong kho' }
    if ($null -eq $script:imgDir) { Add-Skipped $Scenario $want $script:imgDirWhy; return }
    $exists = Test-Path -LiteralPath (Join-Path $script:imgDir $Key)
    Add-Result $Scenario $want "tồn tại: $exists ($Key)" ($exists -eq $ShouldExist)
}
# Tệp mới trong kho (không có trước lượt chạy) mà không là image_url của món nào, gồm cả .part.
function Check-NoOrphans([string]$Case) {
    $scenario = "Sau '$Case': kho ảnh không có tệp mồ côi hay .part mới"
    if ($null -eq $script:imgDir) { Add-Skipped $scenario '0 tệp' $script:imgDirWhy; return }
    $v = Get-DbValue 'select image_url from dishes where image_url is not null'
    if ($v -like 'LỖI-DB*') { Add-Result $scenario '0 tệp' $v $false; return }
    $keys = @($v -split "`r?`n" | Where-Object { $_ })
    $orphans = @(Get-DirFileNames $script:imgDir | Where-Object { ($script:dirBaseline -notcontains $_) -and ($keys -notcontains $_) })
    Add-Result $scenario '0 tệp' "$($orphans.Count) tệp $($orphans -join ', ')" ($orphans.Count -eq 0)
}

# --- curl song song ----------------------------------------------------------------------------------------------

function Start-ParallelCurl([string]$Url, [string]$Token, [string]$Tag, $Body = $null) {
    $bodyOut = (Join-Path $tmpDir "par-$Tag.body").Replace('\', '/')
    $cfg = Join-Path $tmpDir "par-$Tag.cfg"
    $code = Join-Path $tmpDir "par-$Tag.code"
    $lines = @('silent', 'show-error', 'request = "POST"', "url = `"$Url`"", "header = `"Authorization: Bearer $Token`"",
        "output = `"$bodyOut`"", 'write-out = "%{http_code}"')
    if ($null -ne $Body) {
        $f = (Write-TextFile ($Body | ConvertTo-Json -Compress) 'json').Replace('\', '/')
        $lines += @('header = "Content-Type: application/json"', "data-binary = `"@$f`"")
    }
    [System.IO.File]::WriteAllLines($cfg, [string[]]$lines, $utf8NoBom)
    $script:curlCalls++
    $p = Start-Process -FilePath 'curl.exe' -ArgumentList @('--config', ('"' + $cfg + '"')) -RedirectStandardOutput $code -WindowStyle Hidden -PassThru
    $null = $p.Handle
    return @{ Process = $p; Code = $code; Body = $bodyOut.Replace('/', '\') }
}
function Wait-ParallelCurl($Job) {
    $null = $Job.Process.WaitForExit(30000)
    $status = 0
    if (Test-Path -LiteralPath $Job.Code) { [void][int]::TryParse(([System.IO.File]::ReadAllText($Job.Code)).Trim(), [ref]$status) }
    $text = ''
    if (Test-Path -LiteralPath $Job.Body) { $text = [System.IO.File]::ReadAllText($Job.Body, [System.Text.Encoding]::UTF8) }
    $json = $null
    if ($text.Trim().StartsWith('{')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    return @{ Status = $status; Text = $text; Json = $json }
}
function Check-Race([string]$Scenario, $First, $Second) {
    $codes = (@($First.Status, $Second.Status) | Sort-Object) -join ','
    $loser = @($First, $Second) | Where-Object { $_.Status -eq 409 } | Select-Object -First 1
    Add-Result $Scenario 'đúng một 200 và một 409 ALREADY_PROCESSED' "mã $codes; code bên thua $($loser.Json.code)" `
        (($codes -eq '200,409') -and ($loser.Json.code -eq 'ALREADY_PROCESSED'))
}

# --- JWT ---------------------------------------------------------------------------------------------------------

function ConvertFrom-Base64Url([string]$Text) {
    $s = $Text.Replace('-', '+').Replace('_', '/')
    switch ($s.Length % 4) { 2 { $s += '==' } 3 { $s += '=' } }
    return [System.Convert]::FromBase64String($s)
}
function ConvertTo-Base64Url([byte[]]$Bytes) { return [System.Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_') }

# ---------------------------------------------------------------------------------------------------------------
# Tệp thử và điều kiện tiên quyết
# ---------------------------------------------------------------------------------------------------------------
Write-Host "smoke-005: hậu tố dữ liệu thử = $sfx; Gateway = $Gateway" -ForegroundColor Cyan
try {
    $files = New-TestFiles $tmpDir
    $idProbe = Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = 'x@example.com'; password = 'x' }) -PauseMs 0
    if ($idProbe.Status -eq 503 -or $idProbe.Status -eq 0) { throw "Gateway trả $($idProbe.Status) cho identity-service (xem quickstart mục 1). $($idProbe.Error)" }
    $rsProbe = Invoke-Api -Method GET -Url "$rsGw/cuisine-types" -PauseMs 0
    if ($rsProbe.Status -ne 200) { throw "Gateway trả $($rsProbe.Status) cho GET /cuisine-types của restaurant-service. $($rsProbe.Error)" }
    $flyway = Invoke-Db "select string_agg(version, ',' order by installed_rank) from flyway_schema_history where success"
    if ($flyway -ne '1,2,3') { throw "flyway_schema_history của restaurant_db là '$flyway', cần '1,2,3'" }
} catch {
    Write-Host "Không đạt điều kiện tiên quyết: $($_.Exception.Message)" -ForegroundColor Red
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 2
}

$script:myRestaurants = New-Object System.Collections.Generic.List[long]

try {

# ===============================================================================================================
Section 'Nền' 'tài khoản, quán thử, tệp thử'
# ===============================================================================================================
Add-Result 'Nền: flyway_schema_history của restaurant_db' '1,2,3' $flyway ($flyway -eq '1,2,3')
Add-Result 'Nền: tệp thử (PNG, JPEG, PDF, tệp chữ .png, rỗng, 5 MiB, 5 MiB + 1, 7 MiB)' '8 tệp đúng cỡ' "$($files.Count) tệp" ($files.Count -eq 8)

$owner1 = New-TestAccount 'merchant' 'MERCHANT' 'chu quan 1' "smoke5$sfx.o1@example.com"
$owner2 = New-TestAccount 'merchant' 'MERCHANT' 'chu quan 2' "smoke5$sfx.o2@example.com"
$ownerPending = New-TestAccount 'merchant' 'MERCHANT' 'chu quan cho duyet' "smoke5$sfx.op@example.com"
$ownerRejected = New-TestAccount 'merchant' 'MERCHANT' 'chu quan bi tu choi' "smoke5$sfx.or@example.com"
$ownerNone = New-TestAccount 'merchant' 'MERCHANT' 'chu quan chua nop ho so' "smoke5$sfx.on@example.com"
$customer = New-TestAccount 'customer' 'CUSTOMER' 'khach hang' "smoke5$sfx.c1@example.com"

$rAdmin = Login $adminEmail $adminPassword
Check 'Đăng nhập Admin có sẵn' '200, roles=[ADMIN], có accessToken' $rAdmin 200 { param($x) $x.Json.accessToken -and ($x.Json.user.roles[0] -eq 'ADMIN') } 'ADMIN'
$admin = @{ Email = $adminEmail; Password = $adminPassword; Id = $rAdmin.Json.user.id; Token = $rAdmin.Json.accessToken; Ok = [bool]$rAdmin.Json.accessToken }
if (-not ($owner1.Ok -and $owner2.Ok -and $ownerPending.Ok -and $ownerRejected.Ok -and $ownerNone.Ok -and $customer.Ok -and $admin.Ok)) { throw 'Thiếu token: dừng.' }

$rest1 = Approve-Restaurant $owner1 'chu quan 1'
$rest2 = Approve-Restaurant $owner2 'chu quan 2'
$r = Submit-Restaurant $ownerPending "Quan Smoke5 $sfx cho duyet"
Check 'Nền: quán chờ duyệt' '201, PENDING' $r 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
$restPending = [long]$r.Json.id
$r = Submit-Restaurant $ownerRejected "Quan Smoke5 $sfx bi tu choi"
Check 'Nền: quán sẽ bị từ chối nộp hồ sơ' '201, PENDING' $r 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
$restRejected = [long]$r.Json.id
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$restRejected/reject" -Account $admin -Body ([ordered]@{ reason = 'smoke5 tu choi ho so' })
Check 'Nền: Admin từ chối hồ sơ' '200, REJECTED' $r 200 { param($x) $x.Json.approvalStatus -eq 'REJECTED' } 'REJECTED'
foreach ($x in @($rest1, $rest2, $restPending, $restRejected)) { if ($x -gt 0) { $script:myRestaurants.Add($x) } }
if ($script:myRestaurants.Count -ne 4) { throw 'Không dựng đủ quán thử: dừng.' }
$script:dirBaseline = Get-DirFileNames (Get-ImgDirCandidate)

# ===============================================================================================================
Section 'US5' 'danh mục món'
# ===============================================================================================================
try {
function New-Cat($Account, [string]$Name) { return Invoke-Api -Url $cats -Account $Account -Body ([ordered]@{ name = $Name }) }
function Rename-Cat($Account, $Id, [string]$Name) { return Invoke-Api -Method PUT -Url "$cats/$Id" -Account $Account -Body ([ordered]@{ name = $Name }) }
function Sort-Cat($Account, $Ids) { return Invoke-Api -Method PUT -Url "$cats/order" -Account $Account -Body ([ordered]@{ categoryIds = @($Ids) }) }

$r = Invoke-Api -Method GET -Url $cats -Account $owner1
Check 'US5: quán chưa có danh mục' '200 []' $r 200 { param($x) $x.Text.Trim() -eq '[]' } '[]'
$catIds = @{}
$order = 0
foreach ($n in @('Món chính', 'Đồ uống', 'Tráng miệng')) {
    $r = New-Cat $owner1 $n
    Check "US5: tạo '$n'" "201, displayOrder $order, đúng tên" $r 201 { param($x) ($x.Json.displayOrder -eq $order) -and ($x.Json.name -ceq $n) } 'displayOrder, name'
    $catIds[$n] = $r.Json.id
    $order++
}
$r = Invoke-Api -Method GET -Url $cats -Account $owner1
Check 'US5: liệt kê đúng thứ tự' '200, 3 danh mục: Món chính, Đồ uống, Tráng miệng' $r 200 { param($x) (@($x.Json | ForEach-Object { $_.name }) -join ';') -ceq 'Món chính;Đồ uống;Tráng miệng' } 'thứ tự'
Check-Error "US5: tạo 'MÓN CHÍNH' (chữ hoa có dấu)" (New-Cat $owner1 'MÓN CHÍNH') 409 'CATEGORY_NAME_TAKEN' 'name'
Check-Error "US5: tạo 'món chính'" (New-Cat $owner1 'món chính') 409 'CATEGORY_NAME_TAKEN' 'name'
Check-Error "US5: tạo '  Món chính  ' (khoảng trắng hai đầu)" (New-Cat $owner1 '  Món chính  ') 409 'CATEGORY_NAME_TAKEN' 'name'
Check-Error "US5: tạo 'ĐỒ UỐNG' khi đã có 'Đồ uống'" (New-Cat $owner1 'ĐỒ UỐNG') 409 'CATEGORY_NAME_TAKEN' 'name'
$r = New-Cat $owner1 'Ế'
Check "US5: tạo 'Ế'" '201' $r 201
$catE = $r.Json.id
Check-Error "US5: tạo 'ế' khi đã có 'Ế'" (New-Cat $owner1 'ế') 409 'CATEGORY_NAME_TAKEN' 'name'
$nfd = 'Món chính'.Normalize([System.Text.NormalizationForm]::FormD)
Add-Result 'US5: chuỗi NFD thử khác chuỗi NFC về mã điểm' 'dài hơn dạng NFC' "$($nfd.Length) so với $('Món chính'.Length)" ($nfd.Length -gt 'Món chính'.Length)
Check-Error "US5: tạo 'Món chính' dạng tổ hợp (NFD)" (New-Cat $owner1 $nfd) 409 'CATEGORY_NAME_TAKEN' 'name'
$r = New-Cat $owner1 'Mon chinh'
Check "US5: tạo 'Mon chinh' không dấu là tên khác" '201' $r 201
$catPlain = $r.Json.id
$r = New-Cat $owner2 'Món chính'
Check "US5: quán 2 tạo 'Món chính'" '201, displayOrder 0' $r 201 { param($x) $x.Json.displayOrder -eq 0 } 'displayOrder 0'
$cat2 = $r.Json.id
Check-Error 'US5: tên chỉ khoảng trắng' (New-Cat $owner1 '   ') 400 'VALIDATION_ERROR' 'name'
Check-Error 'US5: tên 101 ký tự' (New-Cat $owner1 ('a' * 101)) 400 'VALIDATION_ERROR' 'name'
Check-Db 'US5 DB: quán 1 có đúng 5 danh mục sau các lần tạo lỗi' '5' "select count(*) from menu_categories where restaurant_id = $rest1"
Check-Error "US5: đổi tên 'Tráng miệng' thành tên đã có" (Rename-Cat $owner1 $catIds['Tráng miệng'] 'đồ uống') 409 'CATEGORY_NAME_TAKEN' 'name'
$r = Rename-Cat $owner1 $catIds['Đồ uống'] 'ĐỒ UỐNG'
Check 'US5: đổi chữ hoa thường của chính nó' '200, name ĐỒ UỐNG' $r 200 { param($x) $x.Json.name -ceq 'ĐỒ UỐNG' } 'name'
$full = @($catIds['Món chính'], $catIds['Đồ uống'], $catIds['Tráng miệng'], $catE, $catPlain)
Check-Error 'US5: sắp xếp thiếu mã' (Sort-Cat $owner1 $full[0..3]) 409 'CATEGORY_LIST_CHANGED'
Check-Error 'US5: sắp xếp trùng mã' (Sort-Cat $owner1 @($full[0], $full[0], $full[2], $full[3], $full[4])) 409 'CATEGORY_LIST_CHANGED'
Check-Error 'US5: sắp xếp thừa mã' (Sort-Cat $owner1 ($full + $full[0])) 409 'CATEGORY_LIST_CHANGED'
Check-Error 'US5: sắp xếp có mã lạ (không phải 404)' (Sort-Cat $owner1 @($full[0], $full[1], $full[2], $full[3], 999999999)) 409 'CATEGORY_LIST_CHANGED'
Check-Error 'US5: sắp xếp có mã của quán khác' (Sort-Cat $owner1 @($full[0], $full[1], $full[2], $full[3], $cat2)) 409 'CATEGORY_LIST_CHANGED'
$reversed = @($catPlain, $catE, $catIds['Tráng miệng'], $catIds['Đồ uống'], $catIds['Món chính'])
$wantOrder = $reversed -join ','
$r = Sort-Cat $owner1 $reversed
Check 'US5: sắp xếp danh sách đủ' '200, thứ tự mới, displayOrder 0..4' $r 200 { param($x) ((@($x.Json | ForEach-Object { $_.id }) -join ',') -eq $wantOrder) -and ((@($x.Json | ForEach-Object { $_.displayOrder }) -join ',') -eq '0,1,2,3,4') } 'thứ tự'
$r = Invoke-Api -Method GET -Url $cats -Account $owner1
Check 'US5: liệt kê sau sắp xếp đúng thứ tự mới' '200, thứ tự mới' $r 200 { param($x) (@($x.Json | ForEach-Object { $_.id }) -join ',') -eq $wantOrder } 'thứ tự'
Check-Error 'US5: đổi tên danh mục của quán khác' (Rename-Cat $owner1 $cat2 'Ten Moi') 404 'CATEGORY_NOT_FOUND'
Check-Error 'US5: xóa danh mục của quán khác' (Invoke-Api -Method DELETE -Url "$cats/$cat2" -Account $owner1) 404 'CATEGORY_NOT_FOUND'
Check-Error 'US5: đổi tên danh mục không tồn tại' (Rename-Cat $owner1 999999999 'Ten Moi') 404 'CATEGORY_NOT_FOUND'
Check-Error "US5: xóa danh mục mã 'abc'" (Invoke-Api -Method DELETE -Url "$cats/abc" -Account $owner1) 404 'CATEGORY_NOT_FOUND'
Check-Db 'US5 DB: danh mục của quán 2 không đổi' 't' "select (count(*) = 1) from menu_categories where id = $cat2 and restaurant_id = $rest2"

# Xóa danh mục đang có món (SC-009)
$da = New-DishIn 'APPROVED' 'US5-da-duyet' -CategoryId $catPlain
$dp = New-DishIn 'PENDING' 'US5-cho-duyet' -CategoryId $catPlain
$null = Set-Available $owner1 $da.Id $false
$beforeA = Get-DishRow $da.Id
$beforeP = Get-DishRow $dp.Id
$submittedP = Get-DbValue "select submitted_at from dishes where id = $($dp.Id)"
$r = Invoke-Api -Method DELETE -Url "$cats/$catPlain" -Account $owner1
Check 'US5: xóa danh mục đang có hai món' '204' $r 204
foreach ($pair in @(@('đã duyệt', $da, $beforeA), @('chờ duyệt', $dp, $beforeP))) {
    $was = $pair[2].Split('|')
    $want = "$($was[0])|$($was[1])|$($was[2])|null|$($was[5])|false"
    $now = (Get-DishRow $pair[1].Id).Split('|')
    $got = "$($now[0])|$($now[1])|$($now[2])|$($now[4])|$($now[5])|$($now[6])"
    Add-Result "US5 DB: món $($pair[0]) còn, mất danh mục, trạng thái, giá, còn/hết không đổi (trạng thái|giá|còn|danh mục|gửi lại|xóa)" $want $got ($got -eq $want)
    $g = Get-Dish $owner1 $pair[1].Id
    Check "US5: chủ quán xem món $($pair[0]) sau khi xóa danh mục" '200, categoryId và categoryName null' $g 200 { param($x) ($null -eq $x.Json.categoryId) -and ($null -eq $x.Json.categoryName) } 'null'
}
Check-Db 'US5 DB: submitted_at của món chờ duyệt không đổi khi xóa danh mục' $submittedP "select submitted_at from dishes where id = $($dp.Id)"
Check-Error 'US5: quán chờ duyệt tạo danh mục' (New-Cat $ownerPending 'Mon A') 409 'RESTAURANT_STATE_INVALID'
Check-Error 'US5: quán bị từ chối tạo danh mục' (New-Cat $ownerRejected 'Mon A') 409 'RESTAURANT_STATE_INVALID'
Check-Error 'US5: chủ quán chưa nộp hồ sơ tạo danh mục' (New-Cat $ownerNone 'Mon A') 404 'RESTAURANT_NOT_FOUND'
$script:cat1 = $catIds['Món chính']
$script:cat1b = $catIds['Tráng miệng']
$script:cat2 = $cat2
} catch { Add-Crash 'Khối US5' $_ }

# ===============================================================================================================
Section 'US1' 'thêm món, ảnh, quyền (chủ quán)'
# ===============================================================================================================
try {
Update-Tokens
$vnName = "Bún bò Huế Smoke5 $sfx"
$r = New-Dish $owner1 $vnName -CategoryId $script:cat1 -Description 'Nước dùng đậm, chả cua'
Check 'US1: thêm món hợp lệ có ảnh PNG' '201, PENDING, available, version 0, categoryName Món chính, tên tiếng Việt đúng' $r 201 {
    param($x) $v = $x.Json
    ($v.approvalStatus -eq 'PENDING') -and ($v.available -eq $true) -and ($v.version -eq 0) -and ($v.categoryName -ceq 'Món chính') -and ($v.name -ceq $vnName) -and ($v.description -ceq 'Nước dùng đậm, chả cua') -and ($v.price -eq 55000) -and ($v.restaurantId -eq $rest1) -and ($v.submittedAt -eq $v.createdAt) -and ($null -eq $v.reviewNote) } 'các trường DishView'
if ($r.Status -ne 201) { throw 'Thêm món đầu tiên thất bại' }
$first = [long]$r.Json.id
$script:firstDish = $first
Add-Result 'US1: DishView không lộ URL hay khóa ảnh' 'không có image, imageUrl, .png' $r.Text ($r.Text -notmatch '"image|\.png|\.jpg')
Check-Db 'US1 DB: submitted_at khác NULL, resubmitted false' 'true|false' "select (submitted_at is not null)::text || '|' || resubmitted::text from dishes where id = $first"
$key = Get-ImageKey $first
Add-Result 'US1 DB: image_url dạng <uuid>.png' '<uuid>.png' $key ($key -match '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\.png$')
Confirm-ImgDir $key
Check-File 'US1: kho ảnh có tệp của món vừa thêm' $key $true
if ($null -ne $script:imgDir) {
    Add-Result 'US1: byte trong kho đúng bằng ảnh đã gửi' (Get-FileSha $files['Png']) (Get-FileSha (Join-Path $script:imgDir $key)) ((Get-FileSha (Join-Path $script:imgDir $key)) -eq (Get-FileSha $files['Png']))
} else { Add-Skipped 'US1: byte trong kho đúng bằng ảnh đã gửi' 'cùng SHA-256' $script:imgDirWhy }
$r = New-Dish $owner1 "Mon Smoke5 $sfx JPEG" -Image 'Jpg' -Mime 'image/jpeg'
Check 'US1: thêm món ảnh JPEG, không danh mục' '201, categoryId null' $r 201 { param($x) $null -eq $x.Json.categoryId } 'categoryId null'
$jk = Get-ImageKey $r.Json.id
Add-Result 'US1 DB: image_url của ảnh JPEG dạng <uuid>.jpg' '<uuid>.jpg' $jk ($jk -match '^[0-9a-f-]{36}\.jpg$')
$r = New-Dish $owner1 "Mon Smoke5 $sfx 5MiB" -Image 'Png5'
Check 'US1: ảnh đúng 5 MiB' '201' $r 201

$countBefore = Get-MyDishCount
Check-Error 'US1: ảnh 5 MiB + 1 byte' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Image 'Png5Plus') 413 'PAYLOAD_TOO_LARGE' 'image'
Check-Error 'US1: ảnh 7 MiB bị Gateway chặn (route 6 MiB)' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Image 'Png7') 413 'PAYLOAD_TOO_LARGE'
Check-Error 'US1: thiếu ảnh' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Image '') 400 'VALIDATION_ERROR' 'image'
Check-Error 'US1: ảnh là PDF' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Image 'Pdf' -Mime 'application/pdf') 400 'VALIDATION_ERROR' 'image'
Check-Error 'US1: tệp chữ đặt tên .png' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Image 'FakePng') 400 'VALIDATION_ERROR' 'image'
Check-Error 'US1: ảnh rỗng' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Image 'Empty') 400 'VALIDATION_ERROR' 'image'
Check-Error 'US1: ảnh PNG khai báo image/jpeg (mâu thuẫn nội dung)' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Image 'Png' -Mime 'image/jpeg') 400 'VALIDATION_ERROR' 'image'
foreach ($bad in @('0', '-5', 'abc', '10000001', '1.5', '99999999999999999999')) {
    Check-Error "US1: giá '$bad'" (New-Dish $owner1 "Mon Smoke5 $sfx x" -Price $bad) 400 'VALIDATION_ERROR' 'price'
}
Check-Error 'US1: thiếu giá' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Price $null) 400 'VALIDATION_ERROR' 'price'
Check-Error 'US1: tên rỗng' (New-Dish $owner1 '') 400 'VALIDATION_ERROR' 'name'
Check-Error 'US1: tên 151 ký tự' (New-Dish $owner1 ('a' * 151)) 400 'VALIDATION_ERROR' 'name'
Check-Error 'US1: mô tả 1001 ký tự' (New-Dish $owner1 "Mon Smoke5 $sfx x" -Description ('a' * 1001)) 400 'VALIDATION_ERROR' 'description'
Check-Error 'US1: categoryId của quán khác' (New-Dish $owner1 "Mon Smoke5 $sfx x" -CategoryId $script:cat2) 400 'VALIDATION_ERROR' 'categoryId'
Check-Error 'US1: categoryId không tồn tại' (New-Dish $owner1 "Mon Smoke5 $sfx x" -CategoryId 999999999) 400 'VALIDATION_ERROR' 'categoryId'
Check-Error "US1: categoryId 'abc'" (New-Dish $owner1 "Mon Smoke5 $sfx x" -CategoryId 'abc') 400 'VALIDATION_ERROR' 'categoryId'
Check-Error 'US1: gửi JSON thay vì multipart' (Invoke-Api -Url $dishes -Account $owner1 -Body ([ordered]@{ name = 'x'; price = 1 })) 415 'UNSUPPORTED_MEDIA_TYPE'
$countAfter = Get-MyDishCount
Add-Result 'US1 DB (SC-003): không món mới sau mọi ca lỗi' $countBefore $countAfter ($countAfter -eq $countBefore)
Check-NoOrphans 'các ca thêm món lỗi (SC-003)'

$r = New-Dish $owner1 ('Smoke5 ' + ('a' * 143)) -Price '1'
Check 'US1: tên đúng 150 ký tự, giá 1' '201' $r 201 { param($x) ($x.Json.name.Length -eq 150) -and ($x.Json.price -eq 1) } 'name 150, price 1'
$r = New-Dish $owner1 "Mon Smoke5 $sfx gia tran" -Price '10000000' -Description $null
Check 'US1: giá 10000000, không mô tả' '201' $r 201 { param($x) ($x.Json.price -eq 10000000) -and ($null -eq $x.Json.description) } 'price, description null'

$r = Invoke-Api -Method GET -Url "${dishes}?page=0&size=100" -Account $owner1
Check 'US1: danh sách món (mã tăng dần, có món vừa tạo)' '200, id tăng dần' $r 200 { param($x) (Test-Ascending @($x.Json.content | ForEach-Object { $_.id })) -and (@($x.Json.content | Where-Object { $_.id -eq $first }).Count -eq 1) -and ($x.Json.totalElements -eq @($x.Json.content).Count) } 'thứ tự, có mặt'
$r = Invoke-Api -Method GET -Url $dishes -Account $owner1
Check 'US1: phân trang mặc định' '200, page 0, size 20' $r 200 { param($x) ($x.Json.page -eq 0) -and ($x.Json.size -eq 20) } 'page, size'
Check-Error 'US1: size=101' (Invoke-Api -Method GET -Url "${dishes}?size=101" -Account $owner1) 400 'VALIDATION_ERROR' 'size'
Check-Error 'US1: page=-1' (Invoke-Api -Method GET -Url "${dishes}?page=-1" -Account $owner1) 400 'VALIDATION_ERROR' 'page'
$r = Get-Dish $owner1 $first
Check 'US1: xem một món' '200, đúng mã và tên' $r 200 { param($x) ($x.Json.id -eq $first) -and ($x.Json.name -ceq $vnName) } 'id, name'

$countBefore = Get-MyDishCount
Check-Error 'US1: quán chờ duyệt thêm món' (New-Dish $ownerPending "Mon Smoke5 $sfx x") 409 'RESTAURANT_STATE_INVALID'
Check-Error 'US1: quán bị từ chối thêm món' (New-Dish $ownerRejected "Mon Smoke5 $sfx x") 409 'RESTAURANT_STATE_INVALID'
Check-Error 'US1: chủ quán chưa nộp hồ sơ thêm món' (New-Dish $ownerNone "Mon Smoke5 $sfx x") 404 'RESTAURANT_NOT_FOUND'
Check-Error 'US1: quán chờ duyệt xem danh sách món' (Invoke-Api -Method GET -Url $dishes -Account $ownerPending) 409 'RESTAURANT_STATE_INVALID'
$missing = Get-Dish $owner2 999999999
Check-Error 'US1: xem món không tồn tại' $missing 404 'DISH_NOT_FOUND'
$otherRead = Get-Dish $owner2 $first
Check-Error 'US1: chủ quán 2 đọc món của quán 1' $otherRead 404 'DISH_NOT_FOUND'
Add-Result 'US1: thân lỗi giống hệt mã không tồn tại (code, message, errors)' "$($missing.Json.code)|$($missing.Json.message)|$($missing.Json.errors)" "$($otherRead.Json.code)|$($otherRead.Json.message)|$($otherRead.Json.errors)" (("$($otherRead.Json.code)|$($otherRead.Json.message)|$($otherRead.Json.errors)") -ceq ("$($missing.Json.code)|$($missing.Json.message)|$($missing.Json.errors)"))
Check-Error 'US1: chủ quán 2 sửa món của quán 1' (Edit-Dish $owner2 $first 0 'Chiem mon' 'x') 404 'DISH_NOT_FOUND'
Check-Error 'US1: chủ quán 2 xóa món của quán 1' (Remove-Own $owner2 $first) 404 'DISH_NOT_FOUND'
Check-Error "US1: mã món 'abc' trên đường chủ quán" (Get-Dish $owner1 'abc') 404 'DISH_NOT_FOUND'
Check-Error 'US1: khách hàng gọi đường chủ quán' (Invoke-Api -Method GET -Url $dishes -Account $customer) 403 'FORBIDDEN'
Check-Error 'US1: Admin gọi đường chủ quán' (Invoke-Api -Method GET -Url $dishes -Account $admin) 403 'FORBIDDEN'
Check-Error 'US1: không token' (Invoke-Api -Method GET -Url $dishes) 401 'UNAUTHENTICATED'
$countAfter = Get-MyDishCount
Add-Result 'US1 DB: không món mới sau các ca sai quyền' $countBefore $countAfter ($countAfter -eq $countBefore)
Check-Db 'US1 DB: món của quán 1 không bị quán 2 đổi' "PENDING|0|false" "select approval_status || '|' || version::text || '|' || (deleted_at is not null)::text from dishes where id = $first"
} catch { Add-Crash 'Khối US1' $_ }

# ===============================================================================================================
Section 'US2' 'Admin xem hàng chờ, duyệt, từ chối, sự kiện'
# ===============================================================================================================
try {
Update-Tokens
$a = New-DishIn 'PENDING' 'US2-duyet'
$b = New-DishIn 'PENDING' 'US2-tu-choi'
$q = Find-InQueue $a.Id
Add-Result 'US2: món vừa tạo có trong hàng chờ, requestType NEW, đúng tên quán' "NEW, Quan Smoke5 $sfx chu quan 1" "$($q.Found.requestType), $($q.Found.restaurantName)" (($q.Found.requestType -eq 'NEW') -and ($q.Found.restaurantName -eq "Quan Smoke5 $sfx chu quan 1") -and ($q.Found.restaurantId -eq $rest1))
Add-Result 'US2: hàng chờ sắp theo submittedAt rồi id' 'đúng thứ tự' "$($q.Items.Count) dòng" (Test-QueueOrder $q.Items)
$props = (@($q.Found.PSObject.Properties.Name) | Sort-Object) -join ','
Add-Result 'US2: dòng hàng chờ đúng tập trường PendingDishItem (không số điện thoại, địa chỉ)' 'id,name,price,requestType,restaurantId,restaurantName,submittedAt' $props ($props -eq 'id,name,price,requestType,restaurantId,restaurantName,submittedAt')
$r = Invoke-Api -Method GET -Url "$adminDishes/$($a.Id)" -Account $admin
Check 'US2: chi tiết món cho Admin' '200, đủ thông tin quán, requestType NEW' $r 200 { param($x) $q2 = $x.Json.restaurant
    ($x.Json.requestType -eq 'NEW') -and ($q2.id -eq $rest1) -and ($q2.ownerId -eq $owner1.Id) -and ($q2.phone -eq '0901234567') -and ($q2.street) -and ($q2.ward) -and ($q2.province) -and ($q2.name) -and ($x.Json.approvalStatus -eq 'PENDING') } 'restaurant, requestType'
$r = Invoke-Api -Method GET -Url "$adminDishes/$($a.Id)/image" -Account $admin
Check 'US2: ảnh món cho Admin' '200, image/png, inline, ETag' $r 200 { param($x) ($x.Headers['content-type'] -eq 'image/png') -and ($x.Headers['content-disposition'] -eq 'inline') -and ($x.Headers['etag']) -and ((Get-FileSha $x.BodyFile) -eq (Get-FileSha $files['Png'])) } 'header và byte'
$evTotal = Get-DbValue "select count(*) from outbox_events where aggregate_type = 'Dish'"
$r = Approve-Dish $a.Id
Check 'US2: duyệt món' '200, APPROVED, reviewedBy, reviewedAt, reviewNote null' $r 200 { param($x) ($x.Json.approvalStatus -eq 'APPROVED') -and ($x.Json.reviewedBy -eq $admin.Id) -and ($x.Json.reviewedAt) -and ($null -eq $x.Json.reviewNote) } 'APPROVED'
$q = Find-InQueue $a.Id
Add-Result 'US2: món đã duyệt rời hàng chờ' 'không thấy' "thấy: $($null -ne $q.Found)" (($q.Status -eq 200) -and ($null -eq $q.Found))
Check-Db 'US2 DB: đúng một DishApproved, đúng cột' '1|Dish|DishApproved|restaurant-events|PENDING|0|true|true' "select (count(*) over ())::text || '|' || aggregate_type || '|' || event_type || '|' || topic || '|' || status || '|' || retry_count::text || '|' || (last_error is null)::text || '|' || (sent_at is null)::text from outbox_events where aggregate_type = 'Dish' and aggregate_id = '$($a.Id)'"
$payload = Get-DbValue "select payload::text from outbox_events where aggregate_id = '$($a.Id)' and aggregate_type = 'Dish'"
$pj = $payload | ConvertFrom-Json
$pkeys = (@($pj.PSObject.Properties.Name) | Sort-Object) -join ','
Add-Result 'US2: payload DishApproved đúng tập trường' 'dishId,dishName,eventId,occurredAt,ownerId,restaurantId' $pkeys ($pkeys -eq 'dishId,dishName,eventId,occurredAt,ownerId,restaurantId')
Add-Result 'US2: payload DishApproved đúng giá trị' "$($a.Id)|$rest1|$($owner1.Id)|$($a.Name)" "$($pj.dishId)|$($pj.restaurantId)|$($pj.ownerId)|$($pj.dishName)" (("$($pj.dishId)|$($pj.restaurantId)|$($pj.ownerId)|$($pj.dishName)") -ceq ("$($a.Id)|$rest1|$($owner1.Id)|$($a.Name)"))
Check-Db 'US2 DB: eventId bằng id, occurredAt bằng reviewed_at' 'true|true' "select (e.payload->>'eventId' = e.id::text)::text || '|' || ((e.payload->>'occurredAt')::timestamptz = d.reviewed_at)::text from outbox_events e join dishes d on d.id::text = e.aggregate_id where e.aggregate_type = 'Dish' and e.aggregate_id = '$($a.Id)'"

Check-Error 'US2: từ chối không lý do (không thân)' (Invoke-Api -Url "$adminDishes/$($b.Id)/reject" -Account $admin) 400 'VALIDATION_ERROR' 'reason'
Check-Error 'US2: từ chối lý do rỗng' (Reject-Dish $b.Id '') 400 'VALIDATION_ERROR' 'reason'
Check-Error 'US2: từ chối lý do chỉ khoảng trắng' (Reject-Dish $b.Id '     ') 400 'VALIDATION_ERROR' 'reason'
Check-Error 'US2: từ chối lý do 501 ký tự' (Reject-Dish $b.Id ('a' * 501)) 400 'VALIDATION_ERROR' 'reason'
Check-Db 'US2 DB: món vẫn PENDING sau các lần từ chối lỗi' 'PENDING|0' "select approval_status || '|' || version::text from dishes where id = $($b.Id)"
Add-Result 'US2 DB: không sự kiện cho món chưa được xử lý' '0' (Get-EventCount $b.Id) ((Get-EventCount $b.Id) -eq '0')
$reason = 'Ảnh món không rõ, mô tả sai'
$r = Reject-Dish $b.Id "  $reason  "
Check 'US2: từ chối có lý do (tiếng Việt, có khoảng trắng hai đầu)' '200, REJECTED, reviewNote đã cắt khoảng trắng' $r 200 { param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.reviewNote -ceq $reason) -and ($x.Json.reviewedBy -eq $admin.Id) } 'REJECTED, reviewNote'
$n = Get-EventCount $b.Id; $nr = Get-EventCount $b.Id 'DishRejected'
Add-Result 'US2 DB: đúng một DishRejected và không sự kiện nào khác' '1 và 1' "$nr và $n" (($n -eq '1') -and ($nr -eq '1'))
$pj = (Get-DbValue "select payload::text from outbox_events where aggregate_id = '$($b.Id)' and aggregate_type = 'Dish'") | ConvertFrom-Json
$pkeys = (@($pj.PSObject.Properties.Name) | Sort-Object) -join ','
Add-Result 'US2: payload DishRejected đúng tập trường và lý do' "dishId,dishName,eventId,occurredAt,ownerId,reason,restaurantId; $reason" "$pkeys; $($pj.reason)" (($pkeys -eq 'dishId,dishName,eventId,occurredAt,ownerId,reason,restaurantId') -and ($pj.reason -ceq $reason))
$g = Get-Dish $owner1 $b.Id
Check 'US2: chủ quán thấy REJECTED kèm lý do' '200, REJECTED, reviewNote' $g 200 { param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.reviewNote -ceq $reason) } 'REJECTED'
Check-Error 'US2: duyệt lại món đã duyệt' (Approve-Dish $a.Id) 409 'ALREADY_PROCESSED'
Check-Error 'US2: từ chối món đã duyệt' (Reject-Dish $a.Id 'muon roi') 409 'ALREADY_PROCESSED'
Check-Error 'US2: duyệt món đã từ chối' (Approve-Dish $b.Id) 409 'ALREADY_PROCESSED'
Check-Error 'US2: từ chối lại món đã từ chối' (Reject-Dish $b.Id 'lan hai') 409 'ALREADY_PROCESSED'
$n1 = Get-EventCount $a.Id; $n2 = Get-EventCount $b.Id
Add-Result 'US2 DB: không sự kiện thêm sau các lần ALREADY_PROCESSED' '1 và 1' "$n1 và $n2" (($n1 -eq '1') -and ($n2 -eq '1'))
Check-Db 'US2 DB: cả bài chỉ thêm đúng hai sự kiện món' "$([int]$evTotal + 2)" "select count(*) from outbox_events where aggregate_type = 'Dish'"
Check-Error 'US2: duyệt món không tồn tại' (Approve-Dish 999999999) 404 'DISH_NOT_FOUND'
Check-Error "US2: chi tiết món mã 'abc'" (Invoke-Api -Method GET -Url "$adminDishes/abc" -Account $admin) 404 'DISH_NOT_FOUND'
Check-Error 'US2: chủ quán gọi hàng chờ' (Invoke-Api -Method GET -Url "$adminDishes/pending" -Account $owner1) 403 'FORBIDDEN'
Check-Error 'US2: khách hàng gọi hàng chờ' (Invoke-Api -Method GET -Url "$adminDishes/pending" -Account $customer) 403 'FORBIDDEN'
Check-Error 'US2: không token gọi hàng chờ' (Invoke-Api -Method GET -Url "$adminDishes/pending") 401 'UNAUTHENTICATED'
$r = Invoke-Api -Method GET -Url "$adminDishes/pending?size=1" -Account $admin
Check 'US2: hàng chờ size=1' '200, 1 phần tử' $r 200 { param($x) @($x.Json.content).Count -eq 1 } '1 phần tử'
Check-Error 'US2: hàng chờ size=101' (Invoke-Api -Method GET -Url "$adminDishes/pending?size=101" -Account $admin) 400 'VALIDATION_ERROR' 'size'
Check-Error 'US2: hàng chờ page=-1' (Invoke-Api -Method GET -Url "$adminDishes/pending?page=-1" -Account $admin) 400 'VALIDATION_ERROR' 'page'
} catch { Add-Crash 'Khối US2' $_ }

# ===============================================================================================================
Section 'US3' 'sửa món và gửi lại món bị từ chối'
# ===============================================================================================================
try {
Update-Tokens
$d = New-DishIn 'REJECTED' 'US3-tu-choi'
$later = New-DishIn 'PENDING' 'US3-gui-truoc'
$oldSubmitted = (Get-Dish $owner1 $d.Id).Json.submittedAt
$r = Edit-Dish $owner1 $d.Id $d.Version $d.Name 'Mo ta moi sau khi bi tu choi'
Check 'US3: sửa mô tả món REJECTED' '200, PENDING, reviewNote null, submittedAt mới hơn, version tăng' $r 200 { param($x) ($x.Json.approvalStatus -eq 'PENDING') -and ($null -eq $x.Json.reviewNote) -and ($null -eq $x.Json.reviewedBy) -and ($null -eq $x.Json.reviewedAt) -and ((ConvertTo-Utc $x.Json.submittedAt) -gt (ConvertTo-Utc $oldSubmitted)) -and ($x.Json.version -gt $d.Version) } 'gửi lại'
Check-Db 'US3 DB: resubmitted true' 'true' "select resubmitted::text from dishes where id = $($d.Id)"
$q = Find-InQueue $d.Id
$ids = @($q.Items | ForEach-Object { $_.id })
Add-Result 'US3: món gửi lại ở cuối hàng chờ, requestType RESUBMISSION' "RESUBMISSION, đứng sau món $($later.Id), cuối hàng" "$($q.Found.requestType), cuối hàng là món $($ids[-1]) trong $($ids.Count) dòng" (($q.Found.requestType -eq 'RESUBMISSION') -and ($ids -contains $later.Id) -and ($ids[-1] -eq $d.Id))
$e = New-DishIn 'APPROVED' 'US3-da-duyet'
Check 'US3: ảnh công khai của món APPROVED trước khi sửa' '200' (Get-PublicImage $e.Id) 200
$r = Edit-Dish $owner1 $e.Id $e.Version "$($e.Name) moi" 'Mo ta mon thu'
Check 'US3: sửa tên món APPROVED' '200, PENDING, tên mới' $r 200 { param($x) ($x.Json.approvalStatus -eq 'PENDING') -and ($x.Json.name -eq "$($e.Name) moi") } 'PENDING'
Check-Error 'US3: ảnh công khai sau khi sửa (tạm ẩn)' (Get-PublicImage $e.Id) 404 'DISH_NOT_FOUND'
$f = New-DishIn 'APPROVED' 'US3-doi-anh'
$oldKey = Get-ImageKey $f.Id
$r = Edit-Dish $owner1 $f.Id $f.Version $f.Name 'Mo ta mon thu' -Image 'Jpg' -Mime 'image/jpeg'
Check 'US3: sửa chỉ đổi ảnh món APPROVED' '200, PENDING' $r 200 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
$newKey = Get-ImageKey $f.Id
Add-Result 'US3 DB: image_url đổi sang tệp .jpg mới' '<uuid>.jpg khác khóa cũ' "$oldKey -> $newKey" (($newKey -ne $oldKey) -and ($newKey -match '\.jpg$'))
Check-File 'US3: ảnh cũ đã bị xóa khỏi kho' $oldKey $false
Check-File 'US3: ảnh mới có trong kho' $newKey $true
$r = Edit-Dish $owner1 $f.Id ([int]$r.Json.version) 'Ten khac' 'x'
Check-Error 'US3: sửa món PENDING' $r 409 'DISH_LOCKED'
Check-Db 'US3 DB: món PENDING không đổi' $f.Name "select name from dishes where id = $($f.Id)"
$rm = New-DishIn 'REMOVED' 'US3-bi-go'
Check-Error 'US3: sửa món REMOVED' (Edit-Dish $owner1 $rm.Id $rm.Version 'Ten khac' 'x') 409 'DISH_REMOVED'
foreach ($state in @('APPROVED', 'REJECTED')) {
    $same = New-DishIn $state "US3-y-het-$state"
    $before = Get-DishRow $same.Id
    $r = Edit-Dish $owner1 $same.Id $same.Version $same.Name 'Mo ta mon thu'
    Check "US3: PUT dữ liệu y hệt món $state" "200, vẫn $state, version không đổi" $r 200 { param($x) ($x.Json.approvalStatus -eq $state) -and ($x.Json.version -eq $same.Version) } 'không đổi'
    Check-Db "US3 DB: món $state không đổi sau PUT y hệt" $before "select approval_status || '|' || price::text || '|' || is_available::text || '|' || version::text || '|' || coalesce(category_id::text, 'null') || '|' || resubmitted::text || '|' || (deleted_at is not null)::text from dishes where id = $($same.Id)"
}
$s = New-DishIn 'APPROVED' 'US3-hai-tab'
Check-Error 'US3: version cũ (hai tab)' (Edit-Dish $owner1 $s.Id ($s.Version - 1) 'Ten tab 2' 'x') 409 'STALE_VERSION'
Check-Error 'US3: thiếu version' (Edit-Dish $owner1 $s.Id $null 'Ten' 'x') 400 'VALIDATION_ERROR' 'version'
Check-Error "US3: version 'abc'" (Edit-Dish $owner1 $s.Id 'abc' 'Ten' 'x') 400 'VALIDATION_ERROR' 'version'
$countFiles = Get-DbValue "select image_url from dishes where id = $($s.Id)"
Check-Error 'US3: sửa kèm ảnh 5 MiB + 1 byte' (Edit-Dish $owner1 $s.Id $s.Version 'Ten' 'x' -Image 'Png5Plus') 413 'PAYLOAD_TOO_LARGE' 'image'
Check-Error 'US3: sửa kèm tệp chữ .png' (Edit-Dish $owner1 $s.Id $s.Version 'Ten' 'x' -Image 'FakePng') 400 'VALIDATION_ERROR' 'image'
Check-Db 'US3 DB: món và ảnh không đổi sau các lần sửa lỗi' "APPROVED|$($s.Version)|$countFiles" "select approval_status || '|' || version::text || '|' || image_url from dishes where id = $($s.Id)"
Check-NoOrphans 'các ca sửa món lỗi'
$r = Edit-Dish $owner1 $s.Id $s.Version $s.Name $null
Check 'US3: sửa không gửi description thì xóa mô tả' '200, PENDING, description null' $r 200 { param($x) ($null -eq $x.Json.description) -and ($x.Json.approvalStatus -eq 'PENDING') } 'description null'

# Ba vòng từ chối, sửa, gửi lại (SC-010)
$loop = New-DishIn 'REJECTED' 'US3-ba-vong'
$version = $loop.Version
foreach ($round in 1..3) {
    $r = Edit-Dish $owner1 $loop.Id $version $loop.Name "Mo ta vong $round"
    Check "US3 vòng ${round}: sửa món bị từ chối" '200, PENDING, reviewNote null' $r 200 { param($x) ($x.Json.approvalStatus -eq 'PENDING') -and ($null -eq $x.Json.reviewNote) } 'PENDING'
    $q = Find-InQueue $loop.Id
    Add-Result "US3 vòng ${round}: món xuất hiện lại trong hàng chờ" 'RESUBMISSION' "$($q.Found.requestType)" ($q.Found.requestType -eq 'RESUBMISSION')
    $why = "Ly do vong $round"
    $r = Reject-Dish $loop.Id $why
    Check "US3 vòng ${round}: Admin từ chối" '200, REJECTED, lý do mới' $r 200 { param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.reviewNote -eq $why) } 'REJECTED'
    $version = [int]$r.Json.version
}
Add-Result 'US3 DB: ba vòng cộng lần dựng cho đúng 4 DishRejected' '4' (Get-EventCount $loop.Id 'DishRejected') ((Get-EventCount $loop.Id 'DishRejected') -eq '4')

# Đổi danh mục (đường 11)
$ca = New-DishIn 'APPROVED' 'US3-dm-duyet'
$cr = New-DishIn 'REJECTED' 'US3-dm-tu-choi'
$cp = New-DishIn 'PENDING' 'US3-dm-cho'
$r = Set-DishCategory $owner1 $ca.Id $ca.Version $script:cat1b
Check 'US3: đổi danh mục món APPROVED' '200, giữ APPROVED, categoryName Tráng miệng' $r 200 { param($x) ($x.Json.approvalStatus -eq 'APPROVED') -and ($x.Json.categoryName -ceq 'Tráng miệng') -and ($x.Json.version -gt $ca.Version) } 'APPROVED'
$caVer = [int]$r.Json.version
$r = Set-DishCategory $owner1 $cr.Id $cr.Version $script:cat1b
Check 'US3: đổi danh mục món REJECTED' '200, giữ REJECTED' $r 200 { param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.categoryId -eq $script:cat1b) } 'REJECTED'
Check-Error 'US3: đổi danh mục món PENDING' (Set-DishCategory $owner1 $cp.Id $cp.Version $script:cat1b) 409 'DISH_LOCKED'
Check-Error 'US3: đổi danh mục món REMOVED' (Set-DishCategory $owner1 $rm.Id $rm.Version $script:cat1b) 409 'DISH_REMOVED'
Check-Error 'US3: đổi sang danh mục của quán khác' (Set-DishCategory $owner1 $ca.Id $caVer $script:cat2) 400 'VALIDATION_ERROR' 'categoryId'
Check-Error 'US3: đổi sang danh mục không tồn tại' (Set-DishCategory $owner1 $ca.Id $caVer 999999999) 400 'VALIDATION_ERROR' 'categoryId'
Check-Error "US3: đổi sang categoryId 'abc'" (Set-DishCategory $owner1 $ca.Id $caVer 'abc') 400 'VALIDATION_ERROR' 'categoryId'
Check-Db 'US3 DB: món không đổi sau ba lần đổi danh mục lỗi' "$($script:cat1b)|$caVer" "select category_id::text || '|' || version::text from dishes where id = $($ca.Id)"
$r = Set-DishCategory $owner1 $ca.Id $caVer $null
Check 'US3: bỏ danh mục (categoryId null)' '200, categoryId null' $r 200 { param($x) ($null -eq $x.Json.categoryId) -and ($x.Json.approvalStatus -eq 'APPROVED') } 'null'
} catch { Add-Crash 'Khối US3' $_ }

# ===============================================================================================================
Section 'US4' 'đổi giá, còn/hết món, xóa món'
# ===============================================================================================================
try {
Update-Tokens
$a = New-DishIn 'APPROVED' 'US4-duyet'
$j = New-DishIn 'REJECTED' 'US4-tu-choi'
$p = New-DishIn 'PENDING' 'US4-cho'
$m = New-DishIn 'REMOVED' 'US4-go'
$evA = Get-EventCount $a.Id
$r = Set-Price $owner1 $a.Id $a.Version 60000
Check 'US4: đổi giá món APPROVED' '200, 60000, vẫn APPROVED, version tăng' $r 200 { param($x) ($x.Json.price -eq 60000) -and ($x.Json.approvalStatus -eq 'APPROVED') -and ($x.Json.version -gt $a.Version) } 'giá mới'
$aVer = [int]$r.Json.version
$q = Find-InQueue $a.Id
Add-Result 'US4 (SC-005): món đổi giá không vào hàng chờ' 'không thấy' "thấy: $($null -ne $q.Found)" (($q.Status -eq 200) -and ($null -eq $q.Found))
Add-Result 'US4 DB: đổi giá không ghi sự kiện' $evA (Get-EventCount $a.Id) ((Get-EventCount $a.Id) -eq $evA)
Check 'US4: ảnh công khai vẫn xem được sau đổi giá' '200' (Get-PublicImage $a.Id) 200
$r = Set-Price $owner1 $a.Id $aVer 60000
Check 'US4: đổi đúng giá đang có' '200, version không đổi' $r 200 { param($x) $x.Json.version -eq $aVer } 'version'
Check-Error 'US4: đổi giá với version cũ' (Set-Price $owner1 $a.Id ($aVer - 1) 61000) 409 'STALE_VERSION'
foreach ($bad in @(0, -1, 10000001, 'abc', 1.5)) {
    Check-Error "US4: giá sai '$bad'" (Set-Price $owner1 $a.Id $aVer $bad) 400 'VALIDATION_ERROR' 'price'
}
Check-Error 'US4: đổi giá thiếu version' (Invoke-Api -Method PUT -Url "$dishes/$($a.Id)/price" -Account $owner1 -Body ([ordered]@{ price = 1000 })) 400 'VALIDATION_ERROR' 'version'
Check-Db 'US4 DB: giá và version không đổi sau các lần đổi giá lỗi' "60000|$aVer" "select price::text || '|' || version::text from dishes where id = $($a.Id)"
$r = Set-Price $owner1 $j.Id $j.Version 70000
Check 'US4: đổi giá món REJECTED (gửi lại)' '200, PENDING, 70000, reviewNote null' $r 200 { param($x) ($x.Json.approvalStatus -eq 'PENDING') -and ($x.Json.price -eq 70000) -and ($null -eq $x.Json.reviewNote) } 'PENDING'
$q = Find-InQueue $j.Id
Add-Result 'US4: món đổi giá khi bị từ chối vào hàng chờ loại RESUBMISSION' 'RESUBMISSION' "$($q.Found.requestType)" ($q.Found.requestType -eq 'RESUBMISSION')
Check-Error 'US4: đổi giá món PENDING' (Set-Price $owner1 $p.Id $p.Version 70000) 409 'DISH_LOCKED'
Check-Error 'US4: đổi giá món REMOVED' (Set-Price $owner1 $m.Id $m.Version 70000) 409 'DISH_REMOVED'

$r = Set-Available $owner1 $a.Id $false
Check 'US4: đặt hết món' '200, available false, vẫn APPROVED, version tăng' $r 200 { param($x) ($x.Json.available -eq $false) -and ($x.Json.approvalStatus -eq 'APPROVED') -and ($x.Json.version -gt $aVer) } 'available false'
$offVer = [int]$r.Json.version
$r = Set-Available $owner1 $a.Id $false
Check 'US4: đặt hết món lần nữa' '200, version không đổi' $r 200 { param($x) ($x.Json.version -eq $offVer) -and ($x.Json.available -eq $false) } 'version'
$r = Set-Available $owner1 $a.Id $true
Check 'US4: đặt còn món' '200, available true, version tăng' $r 200 { param($x) ($x.Json.available -eq $true) -and ($x.Json.version -gt $offVer) } 'available true'
$onVer = [int]$r.Json.version
$r = Set-Available $owner1 $a.Id $true
Check 'US4: đặt còn món lần nữa' '200, version không đổi' $r 200 { param($x) $x.Json.version -eq $onVer } 'version'
$j2 = New-DishIn 'REJECTED' 'US4-het-tu-choi'
$r = Set-Available $owner1 $j2.Id $false
Check 'US4: đặt hết món ở món REJECTED' '200, vẫn REJECTED' $r 200 { param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.available -eq $false) } 'REJECTED'
Check-Error 'US4: còn/hết món PENDING' (Set-Available $owner1 $p.Id $false) 409 'DISH_LOCKED'
Check-Error 'US4: còn/hết món REMOVED' (Set-Available $owner1 $m.Id $false) 409 'DISH_REMOVED'
Check-Error 'US4: thiếu available' (Invoke-Api -Method PUT -Url "$dishes/$($a.Id)/availability" -Account $owner1 -RawBody '{}') 400 'VALIDATION_ERROR' 'available'
Check-Error 'US4: available là chuỗi' (Set-Available $owner1 $a.Id 'false') 400 'VALIDATION_ERROR' 'available'

$delA = New-DishIn 'APPROVED' 'US4-xoa-duyet'
$delP = New-DishIn 'PENDING' 'US4-xoa-cho'
$delJ = New-DishIn 'REJECTED' 'US4-xoa-tu-choi'
$delM = New-DishIn 'REMOVED' 'US4-xoa-go'
$delKey = Get-ImageKey $delA.Id
foreach ($pair in @(@('PENDING', $delP), @('APPROVED', $delA), @('REJECTED', $delJ), @('REMOVED', $delM))) {
    $r = Remove-Own $owner1 $pair[1].Id
    Check "US4: xóa món $($pair[0])" '204' $r 204
    Check-Db "US4 DB: món $($pair[0]) còn dòng, deleted_at khác NULL" "true|$($pair[0])" "select (deleted_at is not null)::text || '|' || approval_status from dishes where id = $($pair[1].Id)"
}
$r = Invoke-Api -Method GET -Url "${dishes}?size=100" -Account $owner1
$gone = @($delA.Id, $delP.Id, $delJ.Id, $delM.Id)
$seen = New-Object System.Collections.Generic.List[long]
$pageNo = 0
while ($true) {
    $r = Invoke-Api -Method GET -Url "${dishes}?page=$pageNo&size=100" -Account $owner1
    foreach ($it in @($r.Json.content)) { $seen.Add([long]$it.id) }
    $pageNo++
    if ($r.Status -ne 200 -or $pageNo -ge [int]$r.Json.totalPages) { break }
}
$left = @($gone | Where-Object { $seen -contains $_ })
Add-Result 'US4: bốn món đã xóa vắng trong danh sách của chủ quán' '0 món' "$($left.Count) món (duyệt $($seen.Count) dòng)" (($r.Status -eq 200) -and ($left.Count -eq 0) -and ($seen.Count -gt 0))
$q = Find-InQueue $delP.Id
Add-Result 'US4: món chờ duyệt đã xóa rời hàng chờ' 'không thấy' "thấy: $($null -ne $q.Found)" (($q.Status -eq 200) -and ($null -eq $q.Found))
Check-File 'US4: tệp ảnh của món xóa mềm vẫn được giữ' $delKey $true
$gid = $delA.Id
Check-Error 'US4 sau xóa: chủ quán xem' (Get-Dish $owner1 $gid) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: chủ quán sửa' (Edit-Dish $owner1 $gid ($delA.Version + 1) 'x' 'x') 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: đổi giá' (Set-Price $owner1 $gid ($delA.Version + 1) 1000) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: đổi danh mục' (Set-DishCategory $owner1 $gid ($delA.Version + 1) $null) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: còn/hết món' (Set-Available $owner1 $gid $false) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: xóa lại' (Remove-Own $owner1 $gid) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: chủ quán xem ảnh' (Invoke-Api -Method GET -Url "$dishes/$gid/image" -Account $owner1) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: Admin xem chi tiết' (Invoke-Api -Method GET -Url "$adminDishes/$gid" -Account $admin) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: Admin xem ảnh' (Invoke-Api -Method GET -Url "$adminDishes/$gid/image" -Account $admin) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: Admin duyệt món chờ đã xóa' (Approve-Dish $delP.Id) 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: Admin từ chối món chờ đã xóa' (Reject-Dish $delP.Id 'x') 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: Admin gỡ' (Remove-Dish $gid 'x') 404 'DISH_NOT_FOUND'
Check-Error 'US4 sau xóa: ảnh công khai' (Get-PublicImage $gid) 404 'DISH_NOT_FOUND'
} catch { Add-Crash 'Khối US4' $_ }

# ===============================================================================================================
Section 'US6' 'Admin gỡ món, danh sách món theo quán'
# ===============================================================================================================
try {
Update-Tokens
$a = New-DishIn 'APPROVED' 'US6-go'
$p = New-DishIn 'PENDING' 'US6-cho'
$j = New-DishIn 'REJECTED' 'US6-tu-choi'
$byRest = "$rsGw/admin/restaurants/$rest1/dishes"
$r = Invoke-Api -Method GET -Url "${byRest}?status=APPROVED&size=100" -Account $admin
Check 'US6: danh sách món APPROVED của quán' '200, chỉ APPROVED, id tăng dần, có món vừa duyệt' $r 200 { param($x) (@($x.Json.content | Where-Object { $_.approvalStatus -ne 'APPROVED' }).Count -eq 0) -and (Test-Ascending @($x.Json.content | ForEach-Object { $_.id })) -and (@($x.Json.content | Where-Object { $_.id -eq $a.Id }).Count -eq 1) } 'lọc, thứ tự'
$props = (@($r.Json.content[0].PSObject.Properties.Name) | Sort-Object) -join ','
Add-Result 'US6: đúng tập trường AdminRestaurantDishItem' 'approvalStatus,available,id,name,price,updatedAt' $props ($props -eq 'approvalStatus,available,id,name,price,updatedAt')
$r = Invoke-Api -Method GET -Url "${byRest}?size=100" -Account $admin
$dbCount = Get-DbValue "select count(*) from dishes where restaurant_id = $rest1 and deleted_at is null"
Check 'US6: danh sách không lọc (mọi trạng thái, không món xóa mềm)' "200, totalElements $dbCount" $r 200 { param($x) "$($x.Json.totalElements)" -eq $dbCount } 'totalElements'
foreach ($state in @('PENDING', 'REJECTED', 'REMOVED')) {
    $r = Invoke-Api -Method GET -Url "${byRest}?status=$state&size=100" -Account $admin
    $c = Get-DbValue "select count(*) from dishes where restaurant_id = $rest1 and deleted_at is null and approval_status = '$state'"
    Check "US6: lọc status=$state" "200, totalElements $c, chỉ $state" $r 200 { param($x) ("$($x.Json.totalElements)" -eq $c) -and (@($x.Json.content | Where-Object { $_.approvalStatus -ne $state }).Count -eq 0) } 'lọc'
}
$r = Invoke-Api -Method GET -Url "${byRest}?size=2&page=1" -Account $admin
Check 'US6: phân trang size=2 page=1' '200, 2 phần tử' $r 200 { param($x) (@($x.Json.content).Count -eq 2) -and ($x.Json.page -eq 1) } 'trang'
Check-Error 'US6: size=101' (Invoke-Api -Method GET -Url "${byRest}?size=101" -Account $admin) 400 'VALIDATION_ERROR' 'size'
Check-Error 'US6: page=-1' (Invoke-Api -Method GET -Url "${byRest}?page=-1" -Account $admin) 400 'VALIDATION_ERROR' 'page'
Check-Error 'US6: status=XYZ' (Invoke-Api -Method GET -Url "${byRest}?status=XYZ" -Account $admin) 400 'VALIDATION_ERROR' 'status'
Check-Error 'US6: quán không tồn tại' (Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/999999999/dishes" -Account $admin) 404 'RESTAURANT_NOT_FOUND'
Check-Error "US6: mã quán 'abc'" (Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/abc/dishes" -Account $admin) 404 'RESTAURANT_NOT_FOUND'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$restPending/dishes" -Account $admin
Check 'US6: quán chưa duyệt, chưa có món' '200, trang rỗng' $r 200 { param($x) ($x.Json.totalElements -eq 0) -and (@($x.Json.content).Count -eq 0) } 'rỗng'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest1" -Account $admin
Check 'US6: đường chi tiết hồ sơ của 004 vẫn hoạt động' '200, đúng id' $r 200 { param($x) $x.Json.id -eq $rest1 } 'id'
$r = Invoke-Api -Method GET -Url "$adminDishes/$($a.Id)" -Account $admin
Check 'US6: chi tiết món trước khi gỡ' '200, APPROVED' $r 200 { param($x) $x.Json.approvalStatus -eq 'APPROVED' } 'APPROVED'
Check-Error 'US6: gỡ không lý do' (Invoke-Api -Url "$adminDishes/$($a.Id)/remove" -Account $admin) 400 'VALIDATION_ERROR' 'reason'
Check-Error 'US6: gỡ lý do chỉ khoảng trắng' (Remove-Dish $a.Id '    ') 400 'VALIDATION_ERROR' 'reason'
Check-Error 'US6: gỡ lý do 501 ký tự' (Remove-Dish $a.Id ('a' * 501)) 400 'VALIDATION_ERROR' 'reason'
Check-Db 'US6 DB: món không đổi sau các lần gỡ lỗi' "APPROVED|$($a.Version)" "select approval_status || '|' || version::text from dishes where id = $($a.Id)"
$img = Get-PublicImage $a.Id
Check 'US6: ảnh công khai trước khi gỡ' '200' $img 200
$etagA = $img.Headers['etag']
Check 'US6: ảnh công khai kèm If-None-Match đúng ETag trước khi gỡ' '304' (Get-PublicImage $a.Id @{ 'If-None-Match' = $etagA }) 304
$evBefore = Get-DbValue "select count(*) from outbox_events where aggregate_type = 'Dish'"
$why = 'Món vi phạm quy định về nguồn gốc'
$r = Remove-Dish $a.Id $why
Check 'US6: gỡ món APPROVED kèm lý do' '200, REMOVED, reviewNote, reviewedBy, reviewedAt' $r 200 { param($x) ($x.Json.approvalStatus -eq 'REMOVED') -and ($x.Json.reviewNote -ceq $why) -and ($x.Json.reviewedBy -eq $admin.Id) -and ($x.Json.reviewedAt) } 'REMOVED'
$removedVer = [int]$r.Json.version
Check-Db 'US6 DB: gỡ món không ghi sự kiện' $evBefore "select count(*) from outbox_events where aggregate_type = 'Dish'"
Check-Error 'US6: ảnh công khai ngay sau khi gỡ' (Get-PublicImage $a.Id) 404 'DISH_NOT_FOUND'
Check-Error 'US6: ảnh công khai kèm If-None-Match cũ sau khi gỡ (không bao giờ 304)' (Get-PublicImage $a.Id @{ 'If-None-Match' = $etagA }) 404 'DISH_NOT_FOUND'
$found = $null
$pageNo = 0
while ($true) {
    $r = Invoke-Api -Method GET -Url "${dishes}?page=$pageNo&size=100" -Account $owner1
    foreach ($it in @($r.Json.content)) { if ($it.id -eq $a.Id) { $found = $it } }
    $pageNo++
    if ($r.Status -ne 200 -or $null -ne $found -or $pageNo -ge [int]$r.Json.totalPages) { break }
}
Add-Result 'US6: chủ quán thấy REMOVED kèm lý do ở danh sách' "REMOVED, $why" "$($found.approvalStatus), $($found.reviewNote)" (($found.approvalStatus -eq 'REMOVED') -and ($found.reviewNote -ceq $why))
Check-Error 'US6: gỡ món PENDING' (Remove-Dish $p.Id 'x') 409 'DISH_STATE_INVALID'
Check-Error 'US6: gỡ món REJECTED' (Remove-Dish $j.Id 'x') 409 'DISH_STATE_INVALID'
Check-Error 'US6: gỡ món đã REMOVED' (Remove-Dish $a.Id 'lan hai') 409 'ALREADY_PROCESSED'
Check 'US6: lý do đầu tiên được giữ sau lần gỡ thứ hai' '200, reviewNote và version không đổi' (Invoke-Api -Method GET -Url "$adminDishes/$($a.Id)" -Account $admin) 200 { param($x) ($x.Json.reviewNote -ceq $why) -and ($x.Json.version -eq $removedVer) } 'reviewNote, version'
$race = New-DishIn 'APPROVED' 'US6-hai-admin'
$j1 = Start-ParallelCurl "$adminDishes/$($race.Id)/remove" $admin.Token "rm1-$($race.Id)" ([ordered]@{ reason = 'go song song 1' })
$j2 = Start-ParallelCurl "$adminDishes/$($race.Id)/remove" $admin.Token "rm2-$($race.Id)" ([ordered]@{ reason = 'go song song 2' })
Check-Race 'US6: hai curl.exe song song gỡ cùng một món' (Wait-ParallelCurl $j1) (Wait-ParallelCurl $j2)
Check-Db 'US6 DB: món gỡ song song' "REMOVED|$($race.Version + 1)" "select approval_status || '|' || version::text from dishes where id = $($race.Id)"
Check-Error 'US6: chủ quán sửa món bị gỡ' (Edit-Dish $owner1 $a.Id $removedVer 'Ten moi' 'x') 409 'DISH_REMOVED'
Check-Error 'US6: chủ quán đổi giá món bị gỡ' (Set-Price $owner1 $a.Id $removedVer 1000) 409 'DISH_REMOVED'
Check-Error 'US6: chủ quán đổi danh mục món bị gỡ' (Set-DishCategory $owner1 $a.Id $removedVer $null) 409 'DISH_REMOVED'
Check-Error 'US6: chủ quán đổi còn/hết món bị gỡ' (Set-Available $owner1 $a.Id $false) 409 'DISH_REMOVED'
Check 'US6: chủ quán xóa mềm món bị gỡ' '204' (Remove-Own $owner1 $a.Id) 204
$r = New-Dish $owner1 $a.Name
Check 'US6: bán lại bằng cách tạo món mới' '201, mã mới, PENDING' $r 201 { param($x) ($x.Json.id -ne $a.Id) -and ($x.Json.approvalStatus -eq 'PENDING') } 'mã mới'
Check-Db 'US6 DB: món mới resubmitted false' 'false' "select resubmitted::text from dishes where id = $($r.Json.id)"
Check-Error 'US6: chủ quán gọi danh sách theo quán của Admin' (Invoke-Api -Method GET -Url $byRest -Account $owner1) 403 'FORBIDDEN'
Check-Error 'US6: chủ quán gọi đường gỡ' (Invoke-Api -Url "$adminDishes/$($race.Id)/remove" -Account $owner1 -Body ([ordered]@{ reason = 'x' })) 403 'FORBIDDEN'
Check-Error 'US6: không token gọi đường gỡ' (Invoke-Api -Url "$adminDishes/$($race.Id)/remove" -Body ([ordered]@{ reason = 'x' })) 401 'UNAUTHENTICATED'
} catch { Add-Crash 'Khối US6' $_ }

# ===============================================================================================================
Section 'Ảnh món' 'công khai, chủ quán, Admin, bộ nhớ đệm'
# ===============================================================================================================
try {
Update-Tokens
$ip = New-DishIn 'PENDING' 'anh-cho'
$ia = New-DishIn 'APPROVED' 'anh-duyet'
$ij = New-DishIn 'REJECTED' 'anh-tu-choi'
$im = New-DishIn 'REMOVED' 'anh-go'
$ix = New-DishIn 'APPROVED' 'anh-xoa'
$null = Remove-Own $owner1 $ix.Id
$jp = New-DishIn 'APPROVED' 'anh-jpeg' -Image 'Jpg'
$base = Get-PublicImage 999999999
Check-Error 'Ảnh công khai: món không tồn tại' $base 404 'DISH_NOT_FOUND'
foreach ($pair in @(@('PENDING', $ip), @('REJECTED', $ij), @('REMOVED', $im), @('đã xóa mềm', $ix))) {
    $r = Get-PublicImage $pair[1].Id
    Check "Ảnh công khai: món $($pair[0]), không token" '404 DISH_NOT_FOUND, cùng thân lỗi với mã không tồn tại' $r 404 { param($x) ($x.Json.code -eq $base.Json.code) -and ($x.Json.message -ceq $base.Json.message) -and ("$($x.Json.errors)" -ceq "$($base.Json.errors)") } 'thân lỗi'
}
Check-Error "Ảnh công khai: mã 'abc' (Gateway không coi là đường công khai)" (Get-PublicImage 'abc') 401 'UNAUTHENTICATED'
$r = Get-PublicImage $ia.Id
Check 'Ảnh công khai: món APPROVED không token' '200, byte đúng ảnh đã gửi' $r 200 { param($x) (Get-FileSha $x.BodyFile) -eq (Get-FileSha $files['Png']) } 'byte'
$h = $r.Headers
$etag = $h['etag']
Add-Result 'Ảnh công khai: Content-Type' 'image/png' "$($h['content-type'])" ($h['content-type'] -eq 'image/png')
Add-Result 'Ảnh công khai: Cache-Control' 'public, max-age=60' "$($h['cache-control'])" ($h['cache-control'] -ceq 'public, max-age=60')
Add-Result 'Ảnh công khai: ETag là chuỗi trong nháy' '"<uuid>.png"' "$etag" ($etag -match '^"[0-9a-f-]{36}\.png"$')
Add-Result 'Ảnh công khai: X-Content-Type-Options' 'nosniff' "$($h['x-content-type-options'])" ($h['x-content-type-options'] -eq 'nosniff')
Add-Result 'Ảnh công khai: Content-Security-Policy' "default-src 'none'; sandbox" "$($h['content-security-policy'])" ($h['content-security-policy'] -ceq "default-src 'none'; sandbox")
Add-Result 'Ảnh công khai: Content-Disposition' 'inline' "$($h['content-disposition'])" ($h['content-disposition'] -eq 'inline')
$dups = @()
foreach ($name in @('cache-control', 'content-type', 'x-content-type-options', 'content-security-policy', 'etag', 'content-disposition')) {
    $n = @($r.HeaderLines | Where-Object { $_.ToLowerInvariant().StartsWith("${name}:") }).Count
    if ($n -ne 1) { $dups += "$name x$n" }
}
Add-Result 'Ảnh công khai: mỗi header trên xuất hiện đúng một lần' 'không lặp' $(($dups -join ', ') + '.') ($dups.Count -eq 0)
$r = Get-PublicImage $ia.Id @{ Authorization = 'Bearer rac' }
Check 'Ảnh công khai: token rác' '200' $r 200 { param($x) (Get-FileSha $x.BodyFile) -eq (Get-FileSha $files['Png']) } 'byte'
$r = Get-PublicImage $jp.Id
Check 'Ảnh công khai: ảnh JPEG' '200, image/jpeg' $r 200 { param($x) $x.Headers['content-type'] -eq 'image/jpeg' } 'Content-Type'
$r = Get-PublicImage $ia.Id @{ 'If-None-Match' = $etag }
Check 'Ảnh công khai: If-None-Match đúng ETag' '304, không thân, còn ETag và Cache-Control' $r 304 { param($x) ($x.Text -eq '') -and ($x.Headers['etag'] -ceq $etag) -and ($x.Headers['cache-control'] -ceq 'public, max-age=60') } '304'
$r = Get-PublicImage $ia.Id @{ 'If-None-Match' = '"khac.png"' }
Check 'Ảnh công khai: If-None-Match khác' '200' $r 200
$codes = New-Object System.Collections.Generic.List[int]
$burst = [System.Diagnostics.Stopwatch]::StartNew()
foreach ($i in 1..30) { $codes.Add((Get-PublicImage $ia.Id -PauseMs 0).Status) }
$burst.Stop()
$ok200 = @($codes | Where-Object { $_ -eq 200 }).Count
Add-Result 'Ảnh công khai: 30 yêu cầu liên tiếp không bị giới hạn tần suất' '30 mã 200, 0 mã 429' "$ok200 mã 200, $(@($codes | Where-Object { $_ -eq 429 }).Count) mã 429, trong $($burst.ElapsedMilliseconds) ms" ($ok200 -eq 30)
$measures.Add("30 yêu cầu ảnh công khai liên tiếp: $($burst.ElapsedMilliseconds) ms, $ok200/30 mã 200")
foreach ($pair in @(@('PENDING', $ip), @('APPROVED', $ia), @('REJECTED', $ij), @('REMOVED', $im))) {
    $r = Invoke-Api -Method GET -Url "$dishes/$($pair[1].Id)/image" -Account $owner1
    Check "Ảnh chủ quán: món $($pair[0])" '200, private, no-cache, nosniff, byte đúng' $r 200 { param($x) ($x.Headers['cache-control'] -ceq 'private, no-cache') -and ($x.Headers['x-content-type-options'] -eq 'nosniff') -and ($x.Headers['content-disposition'] -eq 'inline') -and ((Get-FileSha $x.BodyFile) -eq (Get-FileSha $files['Png'])) } 'header, byte'
}
$r = Invoke-Api -Method GET -Url "$dishes/$($ip.Id)/image" -Account $owner1
$own = $r.Headers['etag']
$r = Invoke-Api -Method GET -Url "$dishes/$($ip.Id)/image" -Account $owner1 -Headers @{ 'If-None-Match' = $own }
Check 'Ảnh chủ quán: If-None-Match đúng ETag' '304' $r 304
Check-Error 'Ảnh chủ quán: chủ quán 2' (Invoke-Api -Method GET -Url "$dishes/$($ia.Id)/image" -Account $owner2) 404 'DISH_NOT_FOUND'
Check-Error 'Ảnh chủ quán: món đã xóa mềm' (Invoke-Api -Method GET -Url "$dishes/$($ix.Id)/image" -Account $owner1) 404 'DISH_NOT_FOUND'
Check-Error 'Ảnh chủ quán: khách hàng' (Invoke-Api -Method GET -Url "$dishes/$($ia.Id)/image" -Account $customer) 403 'FORBIDDEN'
Check-Error 'Ảnh chủ quán: không token' (Invoke-Api -Method GET -Url "$dishes/$($ia.Id)/image") 401 'UNAUTHENTICATED'
foreach ($pair in @(@('PENDING', $ip), @('REJECTED', $ij), @('REMOVED', $im))) {
    $r = Invoke-Api -Method GET -Url "$adminDishes/$($pair[1].Id)/image" -Account $admin
    Check "Ảnh Admin: món $($pair[0])" '200, private, no-cache' $r 200 { param($x) $x.Headers['cache-control'] -ceq 'private, no-cache' } 'Cache-Control'
}
Check-Error 'Ảnh Admin: chủ quán gọi' (Invoke-Api -Method GET -Url "$adminDishes/$($ia.Id)/image" -Account $owner1) 403 'FORBIDDEN'
Check-Error 'Ảnh Admin: không token' (Invoke-Api -Method GET -Url "$adminDishes/$($ia.Id)/image") 401 'UNAUTHENTICATED'
foreach ($verb in @('POST', 'PUT', 'DELETE')) {
    Check-Error "Ảnh công khai: $verb không token qua Gateway" (Invoke-Api -Method $verb -Url "$rsGw/dishes/$($ia.Id)/image") 405 'METHOD_NOT_ALLOWED'
}
$script:missingDish = $ia
} catch { Add-Crash 'Khối Ảnh món' $_ }

# ===============================================================================================================
Section 'Bảo mật' 'qua Gateway thật'
# ===============================================================================================================
try {
Update-Tokens
$forged = @{ 'X-User-Roles' = 'ADMIN'; 'X-User-Id' = '1' }
$null = New-DishIn 'PENDING' 'bao-mat-quan-2' -Account $owner2
Check-Error 'Bảo mật: token chủ quán + header giả ADMIN gọi hàng chờ' (Invoke-Api -Method GET -Url "$adminDishes/pending" -Account $owner1 -Headers $forged) 403 'FORBIDDEN'
$r = Invoke-Api -Method GET -Url "${dishes}?size=100" -Account $owner2 -Headers @{ 'X-User-Roles' = 'MERCHANT'; 'X-User-Id' = "$($owner1.Id)" }
$mine = Get-DbValue "select count(*) from dishes where restaurant_id = $rest2 and deleted_at is null"
Check 'Bảo mật: token chủ quán 2 + X-User-Id của chủ quán 1 chỉ thấy món của quán 2' "200, totalElements $mine (lớn hơn 0), mọi món thuộc quán 2" $r 200 { param($x) ("$($x.Json.totalElements)" -eq $mine) -and ($x.Json.totalElements -gt 0) -and (@($x.Json.content | Where-Object { $_.restaurantId -ne $rest2 }).Count -eq 0) } 'quán 2'
$r = Invoke-Api -Method GET -Url "${dishes}?size=100" -Account $owner1 -Headers $forged
Check 'Bảo mật: token chủ quán + header giả gọi danh sách món của mình' '200, mọi món thuộc quán 1' $r 200 { param($x) (@($x.Json.content).Count -gt 0) -and (@($x.Json.content | Where-Object { $_.restaurantId -ne $rest1 }).Count -eq 0) } 'quán 1'
Check-Error 'Bảo mật: không token + header giả ADMIN' (Invoke-Api -Method GET -Url "$adminDishes/pending" -Headers $forged) 401 'UNAUTHENTICATED'
$parts = $owner1.Token.Split('.')
$text = [System.Text.Encoding]::UTF8.GetString((ConvertFrom-Base64Url $parts[1]))
$tampered = $text.Replace('MERCHANT', 'ADMIN')
$forgedToken = $parts[0] + '.' + (ConvertTo-Base64Url ([System.Text.Encoding]::UTF8.GetBytes($tampered))) + '.' + $parts[2]
Add-Result 'Bảo mật: payload JWT đã bị sửa vai trò' 'payload đổi' "đổi: $($tampered -ne $text)" ($tampered -ne $text)
Check-Error 'Bảo mật: JWT sửa payload gọi đường Admin' (Invoke-Api -Method GET -Url "$adminDishes/pending" -Headers @{ Authorization = "Bearer $forgedToken" }) 401 'UNAUTHENTICATED'
Check-Error 'Bảo mật: khách hàng gọi đường chủ quán (thêm món)' (New-Dish $customer "Mon Smoke5 $sfx x") 403 'FORBIDDEN'
Check-Error 'Bảo mật: khách hàng gọi đường Admin (duyệt)' (Invoke-Api -Url "$adminDishes/$($script:firstDish)/approve" -Account $customer) 403 'FORBIDDEN'
Check-Error 'Bảo mật: chủ quán tự duyệt món của mình' (Invoke-Api -Url "$adminDishes/$($script:firstDish)/approve" -Account $owner1) 403 'FORBIDDEN'
Check-Error 'Bảo mật: Admin gọi đường danh mục của chủ quán' (Invoke-Api -Method GET -Url $cats -Account $admin) 403 'FORBIDDEN'
Check-Error 'Bảo mật: không token thêm món' (New-Dish $null "Mon Smoke5 $sfx x") 401 'UNAUTHENTICATED'
Check-Db 'Bảo mật DB: món thử không đổi trạng thái' 'PENDING' "select approval_status from dishes where id = $($script:firstDish)"
} catch { Add-Crash 'Khối Bảo mật' $_ }

# ===============================================================================================================
Section 'Ngoài' 'tạm ngưng nhận đơn, song song, SC-001, SC-002'
# ===============================================================================================================
try {
Update-Tokens
$dishX = New-DishIn 'APPROVED' 'ngoai-tam-ngung'
$r = Invoke-Api -Method PUT -Url "$rsGw/restaurants/me/operating-status" -Account $owner1 -Body ([ordered]@{ status = 'PAUSED' })
Check 'Ngoài: quán tạm ngưng nhận đơn' '200, PAUSED' $r 200 { param($x) $x.Json.operatingStatus -eq 'PAUSED' } 'PAUSED'
Check 'Ngoài (C7): tạm ngưng vẫn thêm món' '201' (New-Dish $owner1 "Mon Smoke5 $sfx tam ngung") 201
Check 'Ngoài (C7): tạm ngưng vẫn đổi giá' '200, giá mới' (Set-Price $owner1 $dishX.Id $dishX.Version 65000) 200 { param($x) $x.Json.price -eq 65000 } 'giá'
Check 'Ngoài (C7): tạm ngưng vẫn tạo danh mục' '201' (Invoke-Api -Url $cats -Account $owner1 -Body ([ordered]@{ name = "Danh muc tam ngung $sfx" })) 201
$race = New-DishIn 'PENDING' 'ngoai-song-song'
$j1 = Start-ParallelCurl "$adminDishes/$($race.Id)/approve" $admin.Token "ap1-$($race.Id)"
$j2 = Start-ParallelCurl "$adminDishes/$($race.Id)/approve" $admin.Token "ap2-$($race.Id)"
Check-Race 'Ngoài: hai curl.exe song song duyệt cùng một món' (Wait-ParallelCurl $j1) (Wait-ParallelCurl $j2)
$n = Get-EventCount $race.Id; $na = Get-EventCount $race.Id 'DishApproved'
Add-Result 'Ngoài DB: đúng một DishApproved sau hai lần duyệt song song' '1 và 1' "$na và $n" (($n -eq '1') -and ($na -eq '1'))

# SC-001: thêm món kèm ảnh 5 MiB, ba lần, mỗi lần dưới 5 giây
$times = @()
foreach ($i in 1..3) {
    $r = New-Dish $owner1 "Mon Smoke5 $sfx SC001-$i" -Image 'Png5'
    $times += $r.Seconds
    Check "Ngoài (SC-001) lần ${i}: thêm món kèm ảnh 5 MiB dưới 5 giây" "201 trong dưới 5 giây (đo $($r.Seconds) giây)" $r 201 { param($x) $x.Seconds -lt 5 } 'thời gian'
}
$measures.Add("SC-001 thêm món kèm ảnh 5 MiB (curl time_total, giây): $($times -join '; ') (ngưỡng 5)")

# SC-002: đúng 3 lời gọi từ hàng chờ tới quyết định
$sc2 = New-DishIn 'PENDING' 'ngoai-SC002'
$total = Invoke-Api -Method GET -Url "$adminDishes/pending?size=100" -Account $admin
$lastPage = [Math]::Max(0, [int]$total.Json.totalPages - 1)
Reset-CurlCount
$clock = [System.Diagnostics.Stopwatch]::StartNew()
$q1 = Invoke-Api -Method GET -Url "$adminDishes/pending?size=100&page=$lastPage" -Account $admin -PauseMs 0
$picked = @($q1.Json.content | Where-Object { $_.id -eq $sc2.Id })[0]
$q2 = Invoke-Api -Method GET -Url "$adminDishes/$($picked.id)" -Account $admin -PauseMs 0
$q3 = Invoke-Api -Url "$adminDishes/$($q2.Json.id)/approve" -Account $admin -PauseMs 0
$clock.Stop()
$calls = $script:curlCalls
Add-Result 'Ngoài (SC-002): hàng chờ, chi tiết, quyết định bằng đúng 3 lời gọi' '3 lời gọi: 200, 200, 200 APPROVED' "$calls lời gọi: $($q1.Status), $($q2.Status), $($q3.Status) $($q3.Json.approvalStatus)" (($calls -eq 3) -and ($q3.Json.approvalStatus -eq 'APPROVED'))
$measures.Add("SC-002: $calls lời gọi từ hàng chờ tới quyết định, tổng $($clock.ElapsedMilliseconds) ms (không kể lời gọi xem ảnh và lời gọi tìm trang cuối trước đó)")
} catch { Add-Crash 'Khối Ngoài' $_ }

# ===============================================================================================================
Section 'Ảnh món' 'tệp mất khỏi kho (CUỐI CÙNG: làm kho thiếu đúng một tệp)'
# ===============================================================================================================
try {
Update-Tokens
$md = $script:missingDish
$mk = Get-ImageKey $md.Id
if ($null -eq $script:imgDir) {
    foreach ($who in @('chủ quán', 'Admin', 'công khai')) { Add-Skipped "Tệp mất: tải qua đường $who" '500 IMAGE_FILE_MISSING, không lộ đường dẫn' $script:imgDirWhy }
} else {
    Check-NoOrphans 'toàn bộ lượt chạy (trước khi xóa tay một tệp)'
    $path = Join-Path $script:imgDir $mk
    $existed = Test-Path -LiteralPath $path
    if ($existed) { Remove-Item -LiteralPath $path -Force }
    Add-Result "Tệp mất: tệp của món $($md.Id) có trong kho rồi bị xóa tay" 'tồn tại rồi biến mất' "tồn tại: $existed; còn: $(Test-Path -LiteralPath $path)" ($existed -and -not (Test-Path -LiteralPath $path))
    $stem = [System.IO.Path]::GetFileNameWithoutExtension($mk)
    $needles = @($script:imgDir, $script:imgDir.Replace('\', '\\'), $script:imgDir.Replace('\', '/'), 'restaurant-images', $mk, $stem, ':\', ':\\', 'Exception', 'java.', 'NoSuchFile', '.part')
    $calls = @(
        @('chủ quán', (Invoke-Api -Method GET -Url "$dishes/$($md.Id)/image" -Account $owner1)),
        @('Admin', (Invoke-Api -Method GET -Url "$adminDishes/$($md.Id)/image" -Account $admin)),
        @('công khai', (Get-PublicImage $md.Id)))
    foreach ($pair in $calls) {
        $resp = $pair[1]
        $bodyNoTrace = [regex]::Replace("$($resp.Text)", '"traceId"\s*:\s*"[^"]*"', '')
        $hits = @($needles | Where-Object { $bodyNoTrace.IndexOf($_, [System.StringComparison]::OrdinalIgnoreCase) -ge 0 })
        Add-Result "Tệp mất: tải qua đường $($pair[0])" '500 IMAGE_FILE_MISSING; thân không chứa đường dẫn, khóa tệp hay tên lớp ngoại lệ' `
            "mã $($resp.Status); code $($resp.Json.code); chuỗi lộ: $(if ($hits.Count -eq 0) { 'không' } else { $hits -join ' | ' }); thân: $($resp.Text)" `
            (($resp.Status -eq 500) -and ($resp.Json.code -eq 'IMAGE_FILE_MISSING') -and ($hits.Count -eq 0))
    }
    Check-Db 'Tệp mất DB: trạng thái món không đổi' 'APPROVED|false' "select approval_status || '|' || (deleted_at is not null)::text from dishes where id = $($md.Id)"
}
} catch { Add-Crash 'Ca tệp mất' $_ }

} catch {
    Add-Crash 'Script' $_
} finally {
    # Theo mẫu smoke-004: hồ sơ quán của lượt này còn chờ duyệt thì Admin từ chối để không tích hồ sơ chờ.
    try {
        if ($null -ne $admin -and $admin.Token -and $script:myRestaurants.Count -gt 0) {
            $admin.Token = [string](Login $adminEmail $adminPassword).Json.accessToken
            $left = Get-DbValue "select id from restaurants where id in ($($script:myRestaurants -join ',')) and approval_status = 'PENDING'"
            foreach ($leftId in @($left -split "`r?`n" | Where-Object { $_ -match '^\d+$' })) {
                $c = Invoke-Api -Url "$rsGw/admin/restaurants/$leftId/reject" -Account $admin -Body ([ordered]@{ reason = 'smoke-005 don dep ho so' })
                Write-Host "  dọn hồ sơ chờ $leftId của lượt chạy: từ chối -> $($c.Status)" -ForegroundColor DarkYellow
            }
        }
    } catch { Write-Host "  không dọn được hồ sơ chờ: $($_.Exception.Message)" -ForegroundColor DarkYellow }
    # Dọn thư mục tạm của lượt chạy (mọi tệp thử, thân và header). Dữ liệu trong cơ sở dữ liệu được giữ lại.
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
$blocks = @('Nền', 'US5', 'US1', 'US2', 'US3', 'US4', 'US6', 'Ảnh món', 'Bảo mật', 'Ngoài')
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
Write-Host "Tài khoản thử đã tạo (giữ lại trong identity_db):" -ForegroundColor Cyan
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
