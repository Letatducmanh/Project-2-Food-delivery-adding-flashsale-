<#
.SYNOPSIS
  Chạy tự động các kịch bản của specs/004-nha-hang/quickstart.md mục 3 qua Gateway thật (T089 đến T092).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, discovery-server), api-gateway (cổng 8080),
  identity-service (cổng 8082) và restaurant-service (cổng 8084) đang chạy và đã đăng ký Eureka (xem quickstart.md
  mục 1). Script KHÔNG tự khởi động service.

  Phần khung và dữ liệu (T089) gồm: tham số, thư mục tạm riêng của lượt chạy, tệp thử, các hàm dùng chung, dữ liệu nền
  (ba chủ quán, một khách hàng, Admin có sẵn) và bảng kết quả. Các kịch bản US1 đến US6 và bảo mật thêm ở T090 đến T092
  tại chỗ đánh dấu "KỊCH BẢN".

  - Dữ liệu thử có hậu tố ngẫu nhiên (email smoke4<hậu tố>...), chạy lặp được. Không xóa dữ liệu của bạn; tài khoản thử
    để lại trong identity_db. Mật khẩu thử được sinh ngẫu nhiên cho mỗi lượt chạy, không in ra màn hình.
  - JSON gửi bằng tệp UTF-8 không BOM + curl.exe --data-binary "@tệp"; tệp tải lên gửi bằng curl.exe -F "tên=@tệp".
    Không truyền JSON hay nội dung tệp qua đối số dòng lệnh.
  - Mọi tệp thử nằm trong một thư mục tạm riêng của lượt chạy, luôn được xóa ở khối finally.
  - Thoát với mã 0 nếu mọi kịch bản đạt, 1 nếu có kịch bản không đạt, 2 nếu điều kiện tiên quyết hoặc tệp thử không đúng.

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

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("smoke-004-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$sfx = Get-Random -Minimum 100000 -Maximum 999999   # hậu tố ngẫu nhiên cho dữ liệu thử
$results = New-Object System.Collections.Generic.List[object]
$measures = New-Object System.Collections.Generic.List[string]
$script:phoneSeq = 0
$script:curlCalls = 0
$script:measureResult = $null

# Kích thước tệp thử (byte). Giới hạn của restaurant-service là 10 MiB = 10 * 1048576 mỗi tệp.
$MiB = 1048576
$sizeOverLimit = 10 * $MiB + 1
$sizeTiming = 5 * $MiB

# Mật khẩu Admin có sẵn (dữ liệu khởi tạo của identity-service, mật khẩu dev). Mật khẩu của các tài khoản thử KHÔNG dùng
# giá trị này mà được sinh ngẫu nhiên ở New-Password.
$adminEmail = 'admin@giaodoan.local'
$adminPassword = 'Admin@123'

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung
# ---------------------------------------------------------------------------------------------------------------

function New-Phone {
    # 10 chữ số bắt đầu bằng 0: "09" + hậu tố 6 số + 2 số thứ tự => duy nhất trong một lần chạy và giữa các lần chạy
    $script:phoneSeq++
    return ('09{0}{1:00}' -f $sfx, $script:phoneSeq)
}

# Mật khẩu thử ngẫu nhiên cho một lượt chạy: chỉ chữ và số, có cả chữ lẫn số, dài 17 ký tự (đúng chính sách của 002).
function New-Password {
    return ('Sm' + [guid]::NewGuid().ToString('N').Substring(0, 14) + '7')
}

function Write-JsonFile([object]$Object) {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.json')
    [System.IO.File]::WriteAllText($path, ($Object | ConvertTo-Json -Compress -Depth 5), $utf8NoBom)
    return $path
}

# --- Đếm lời gọi curl.exe của một lượt (SC-002) -----------------------------------------------------------------
# Mọi lời gọi curl.exe của script đi qua Invoke-Curl nên được đếm ở đó. Lời gọi curl.exe viết riêng (ví dụ chạy song song)
# phải tự gọi Add-CurlCall.
function Reset-CurlCount { $script:curlCalls = 0 }
function Add-CurlCall([int]$Count = 1) { $script:curlCalls += $Count }
function Get-CurlCount { return $script:curlCalls }

# --- Đo mili giây bằng Measure-Command ---------------------------------------------------------------------------
# Chạy khối lệnh một lần, trả về @{ Ms = số mili giây (double); Result = giá trị khối lệnh trả về }.
function Measure-Ms([scriptblock]$Action) {
    $script:measureResult = $null
    $elapsed = Measure-Command { $script:measureResult = & $Action }
    return @{ Ms = [double]$elapsed.TotalMilliseconds; Result = $script:measureResult }
}

# Chạy curl.exe với đối số đã dựng sẵn, đọc tệp thân và tệp header rồi trả @{ Status; Seconds; Text; Json; Headers }.
function Invoke-Curl {
    param(
        [string[]]$CurlArgs,
        [string]$OutFile,
        [string]$HdrFile,
        [string]$Method,
        [string]$Url,
        [int]$PauseMs = 130            # giữ dưới ngưỡng 10 yêu cầu/giây của Gateway
    )
    Add-CurlCall
    $meta = (& curl.exe @CurlArgs)
    if ($LASTEXITCODE -ne 0) { throw "curl.exe lỗi ($LASTEXITCODE) khi gọi $Method $Url" }
    $parts = ([string]$meta).Split('|')
    $text = ''
    if (Test-Path $OutFile) { $text = [System.IO.File]::ReadAllText($OutFile, [System.Text.Encoding]::UTF8) }
    $json = $null
    if ($text.Trim().StartsWith('{')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    $hdrs = @{}
    if (Test-Path $HdrFile) {
        foreach ($line in [System.IO.File]::ReadAllLines($HdrFile)) {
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

# Gọi API JSON bằng curl.exe. Thân gửi bằng tệp UTF-8 không BOM.
function Invoke-Api {
    param(
        [string]$Method = 'POST',
        [string]$Url,
        $Body = $null,                 # hashtable/ordered; $null = không gửi thân
        [string]$RawBody = $null,      # chuỗi JSON thô (dùng cho ca thân sai); ghi ra tệp UTF-8 không BOM
        [hashtable]$Headers = @{},
        [int]$PauseMs = 130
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
    return Invoke-Curl -CurlArgs $curlArgs -OutFile $outFile -HdrFile $hdrFile -Method $Method -Url $Url -PauseMs $PauseMs
}

# Gọi API multipart/form-data bằng curl.exe -F.
#   -Fields: ordered/hashtable tên trường => giá trị chữ (hoặc mảng giá trị cho trường lặp như cuisineIds). Gửi bằng
#            --form-string nên giá trị bắt đầu bằng '@' hay '<' vẫn là chữ thường, không bị curl đọc thành tệp.
#   -Files:  ordered/hashtable tên trường => @{ Path = đường dẫn tệp; Type = 'application/pdf'; FileName = 'tên khai báo' }.
#            Type và FileName tùy chọn. Nội dung tệp do curl.exe đọc từ đĩa, không đi qua đối số dòng lệnh.
function Invoke-Multipart {
    param(
        [string]$Method = 'POST',
        [string]$Url,
        $Fields = $null,
        $Files = $null,
        [hashtable]$Headers = @{},
        [int]$PauseMs = 130
    )
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $hdrFile = Join-Path $tmpDir "$id.hdr"
    $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-D', $hdrFile, '-w', '%{http_code}|%{time_total}')
    if ($null -ne $Fields) {
        foreach ($name in $Fields.Keys) {
            foreach ($value in @($Fields[$name])) { $curlArgs += @('--form-string', ("{0}={1}" -f $name, $value)) }
        }
    }
    if ($null -ne $Files) {
        foreach ($name in $Files.Keys) {
            $f = $Files[$name]
            $part = '{0}=@"{1}"' -f $name, $f.Path      # dấu nháy kép giữ nguyên đường dẫn có dấu cách
            if ($f.Type) { $part += ';type=' + $f.Type }
            if ($f.FileName) { $part += ';filename="' + $f.FileName + '"' }
            $curlArgs += @('-F', $part)
        }
    }
    foreach ($k in $Headers.Keys) { $curlArgs += @('-H', ("{0}: {1}" -f $k, $Headers[$k])) }
    return Invoke-Curl -CurlArgs $curlArgs -OutFile $outFile -HdrFile $hdrFile -Method $Method -Url $Url -PauseMs $PauseMs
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

# Truy vấn restaurant_db qua docker compose (chạy ở thư mục gốc repo). Trả về chuỗi đã cắt khoảng trắng hai đầu.
function Invoke-Db([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U restaurant_svc -d restaurant_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi: $Sql" }
    return (($out | Out-String).Trim())
}

function Section([string]$Title) { Write-Host ""; Write-Host "== $Title" -ForegroundColor Cyan }

function Register-User([string]$Kind, [string]$FullName, [string]$Email, [string]$Phone, [string]$Pass) {
    return Invoke-Api -Url "$idGw/auth/register/$Kind" -Body ([ordered]@{
            fullName = $FullName; email = $Email; phone = $Phone; password = $Pass })
}

function Login([string]$Email, [string]$Pass, [hashtable]$Headers = @{}) {
    return Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = $Email; password = $Pass }) -Headers $Headers
}

# Đăng ký rồi đăng nhập một tài khoản thử; ghi hai kết quả; trả về @{ Email; Password; Id; Token; Ok }.
function New-TestAccount([string]$Kind, [string]$Role, [string]$Label, [string]$Email) {
    $secret = New-Password
    $r = Register-User $Kind "Smoke $Label" $Email (New-Phone) $secret
    Check "Đăng ký $Label ($Kind)" "201, roles=[$Role]" $r 201 {
        param($x) ($x.Json.roles.Count -eq 1) -and ($x.Json.roles[0] -eq $Role) -and ($null -eq $x.Json.accessToken) } "roles=[$Role], không token"
    $acc = @{ Email = $Email; Password = $secret; Id = $r.Json.id; Token = $null; Ok = $false }
    $l = Login $Email $secret
    Check "Đăng nhập $Label" "200, roles=[$Role], có accessToken" $l 200 {
        param($x) $x.Json.accessToken -and ($x.Json.user.roles[0] -eq $Role) } "có accessToken, roles=[$Role]"
    if ($l.Status -eq 200 -and $l.Json.accessToken) { $acc.Token = $l.Json.accessToken; $acc.Ok = $true }
    return $acc
}

# --- Tệp thử -----------------------------------------------------------------------------------------------------

# Khẳng định tệp có đúng độ dài và (tùy chọn) đúng byte đầu; sai thì ném lỗi để dừng lượt chạy ngay.
function Assert-TestFile([string]$Path, [long]$ExpectedLength, [byte[]]$ExpectedHead = $null) {
    $actualLength = (Get-Item -LiteralPath $Path).Length
    if ($actualLength -ne $ExpectedLength) {
        throw "Tệp thử $(Split-Path -Leaf $Path) dài $actualLength byte, cần $ExpectedLength byte."
    }
    if ($null -ne $ExpectedHead) {
        $head = New-Object byte[] $ExpectedHead.Length
        $fs = [System.IO.File]::OpenRead($Path)
        try { $read = $fs.Read($head, 0, $head.Length) } finally { $fs.Dispose() }
        if ($read -ne $head.Length -or [System.Convert]::ToBase64String($head) -ne [System.Convert]::ToBase64String($ExpectedHead)) {
            throw "Tệp thử $(Split-Path -Leaf $Path) không có đúng byte đầu mong đợi."
        }
    }
}

# Tạo tệp PDF dài đúng $Length byte: đầu "%PDF-" rồi lặp byte $Fill (byte khác nhau cho các tệp khác nhau).
function New-PdfOfLength([string]$Path, [long]$Length, [byte]$Fill) {
    $chunk = New-Object byte[] 65536
    for ($i = 0; $i -lt $chunk.Length; $i++) { $chunk[$i] = $Fill }
    $head = [System.Text.Encoding]::ASCII.GetBytes('%PDF-')
    $fs = [System.IO.File]::Create($Path)
    try {
        $remaining = $Length
        $first = $true
        while ($remaining -gt 0) {
            $n = [int][Math]::Min($chunk.Length, $remaining)
            if ($first) { $head.CopyTo($chunk, 0) }
            $fs.Write($chunk, 0, $n)
            if ($first) {
                for ($i = 0; $i -lt $head.Length; $i++) { $chunk[$i] = $Fill }
                $first = $false
            }
            $remaining -= $n
        }
    } finally { $fs.Dispose() }
}

# Tạo tệp thử trong $Dir và kiểm lại độ dài, byte đầu của từng tệp. Trả về hashtable tên => đường dẫn.
function New-TestFiles([string]$Dir) {
    $pdfHead = [System.Text.Encoding]::ASCII.GetBytes('%PDF-')
    $pngHead = [byte[]](0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    $files = [ordered]@{}

    # PDF nhỏ có đầu %PDF-
    $files['SmallPdf'] = Join-Path $Dir 'gpkd.pdf'
    $smallPdf = [System.Text.Encoding]::ASCII.GetBytes("%PDF-1.4`n1 0 obj<<>>endobj`ntrailer<<>>`n%%EOF")
    [System.IO.File]::WriteAllBytes($files['SmallPdf'], $smallPdf)
    Assert-TestFile $files['SmallPdf'] $smallPdf.Length $pdfHead

    # PNG nhỏ (ảnh 1x1)
    $files['SmallPng'] = Join-Path $Dir 'attp.png'
    $png = [System.Convert]::FromBase64String('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==')
    [System.IO.File]::WriteAllBytes($files['SmallPng'], $png)
    Assert-TestFile $files['SmallPng'] $png.Length $pngHead

    # Tệp chữ đặt tên gia.pdf (đuôi .pdf nhưng nội dung không phải PDF)
    $files['FakePdf'] = Join-Path $Dir 'gia.pdf'
    $fakeText = 'day khong phai pdf'
    [System.IO.File]::WriteAllText($files['FakePdf'], $fakeText, $utf8NoBom)
    Assert-TestFile $files['FakePdf'] $fakeText.Length

    # Tệp đúng 10 MiB + 1 byte (vượt giới hạn 10 MiB một byte), đầu %PDF-
    $files['OverLimitPdf'] = Join-Path $Dir 'lon.pdf'
    New-PdfOfLength $files['OverLimitPdf'] $sizeOverLimit 0x20
    Assert-TestFile $files['OverLimitPdf'] (10 * 1048576 + 1) $pdfHead

    # Hai tệp PDF đúng 5 MiB cho bước đo giờ SC-001 (hai tệp, tổng 10 MiB, đều dưới giới hạn mỗi tệp)
    $files['TimingPdfA'] = Join-Path $Dir 'gpkd-5mib.pdf'
    New-PdfOfLength $files['TimingPdfA'] $sizeTiming 0x41
    Assert-TestFile $files['TimingPdfA'] (5 * 1048576) $pdfHead
    $files['TimingPdfB'] = Join-Path $Dir 'attp-5mib.pdf'
    New-PdfOfLength $files['TimingPdfB'] $sizeTiming 0x42
    Assert-TestFile $files['TimingPdfB'] (5 * 1048576) $pdfHead

    return $files
}

# ---------------------------------------------------------------------------------------------------------------
# Tệp thử và điều kiện tiên quyết
# ---------------------------------------------------------------------------------------------------------------
Write-Host "smoke-004: hậu tố dữ liệu thử = $sfx; Gateway = $Gateway" -ForegroundColor Cyan
try {
    $testFiles = New-TestFiles $tmpDir
    foreach ($k in $testFiles.Keys) {
        Write-Host ("  tệp thử {0}: {1} ({2:N0} byte)" -f $k, (Split-Path -Leaf $testFiles[$k]), (Get-Item -LiteralPath $testFiles[$k]).Length)
    }
} catch {
    Write-Host "Tệp thử không đúng: $($_.Exception.Message)" -ForegroundColor Red
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 2
}

try {
    $idProbe = Invoke-Api -Url "$idGw/auth/login" -Body ([ordered]@{ email = 'x@example.com'; password = 'x' }) -PauseMs 0
    if ($idProbe.Status -eq 503 -or $idProbe.Status -eq 0) {
        throw "Gateway trả $($idProbe.Status) cho identity-service: service chưa chạy hoặc chưa đăng ký Eureka (xem quickstart mục 1)."
    }
    $rsProbe = Invoke-Api -Method GET -Url "$rsGw/cuisine-types" -PauseMs 0
    if ($rsProbe.Status -ne 200) {
        throw "Gateway trả $($rsProbe.Status) cho GET /cuisine-types của restaurant-service: service chưa chạy hoặc chưa đăng ký Eureka (xem quickstart mục 1)."
    }
    Invoke-Db 'select 1' | Out-Null
} catch {
    Write-Host "Không đạt điều kiện tiên quyết: $($_.Exception.Message)" -ForegroundColor Red
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
    exit 2
}

try {

# ---------------------------------------------------------------------------------------------------------------
Section 'Dữ liệu nền – ba chủ quán, một khách hàng, Admin có sẵn'
# ---------------------------------------------------------------------------------------------------------------
# Chủ quán 1 và 2 dùng cho các kịch bản chức năng; chủ quán 3 dành riêng cho bước đo giờ SC-001 (T090) để hồ sơ của nó
# chưa từng có giấy nào trước lần đo.
$owner1 = New-TestAccount 'merchant' 'MERCHANT' 'chu quan 1' "smoke4$sfx.o1@example.com"
$owner2 = New-TestAccount 'merchant' 'MERCHANT' 'chu quan 2' "smoke4$sfx.o2@example.com"
$owner3 = New-TestAccount 'merchant' 'MERCHANT' 'chu quan 3 (do gio SC-001)' "smoke4$sfx.o3@example.com"
$customer = New-TestAccount 'customer' 'CUSTOMER' 'khach hang' "smoke4$sfx.c1@example.com"

$rAdmin = Login $adminEmail $adminPassword
Check 'Đăng nhập Admin có sẵn' '200, roles=[ADMIN], có accessToken' $rAdmin 200 {
    param($x) $x.Json.accessToken -and ($x.Json.user.roles[0] -eq 'ADMIN') } 'có accessToken, roles=[ADMIN]'
$admin = @{ Email = $adminEmail; Token = $rAdmin.Json.accessToken; Ok = ($rAdmin.Status -eq 200 -and [bool]$rAdmin.Json.accessToken) }

$baseReady = $owner1.Ok -and $owner2.Ok -and $owner3.Ok -and $customer.Ok -and $admin.Ok
Add-Result 'Dữ liệu nền sẵn sàng (3 chủ quán, 1 khách hàng, Admin đều có token)' 'đủ 5 token' $(if ($baseReady) { 'đủ 5 token' } else { 'thiếu token' }) $baseReady
if (-not $baseReady) { throw 'Dữ liệu nền chưa sẵn sàng: dừng các kịch bản sau.' }

# ---------------------------------------------------------------------------------------------------------------
# KỊCH BẢN: T090 (US6, US1, US2 và số đo SC-001, SC-002, SC-010), T091 (US3, US4, US5), T092 (bảo mật, tệp mất) thêm vào đây.
# Dùng $owner1, $owner2, $owner3, $customer, $admin (Token), $testFiles (đường dẫn tệp thử), Invoke-Api, Invoke-Multipart,
# Measure-Ms, Reset-CurlCount/Get-CurlCount, Check, Add-Result, $measures.
# ---------------------------------------------------------------------------------------------------------------

} catch {
    Add-Result 'Script chạy hết không lỗi ngoài dự kiến' 'không có ngoại lệ' $_.Exception.Message $false
} finally {
    # Dọn thư mục tạm của lượt chạy (mọi tệp thử, thân và header). Tài khoản thử được giữ lại trong identity_db.
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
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
