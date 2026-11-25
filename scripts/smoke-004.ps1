<#
.SYNOPSIS
  Chạy tự động các kịch bản của specs/004-nha-hang/quickstart.md mục 3 qua Gateway thật (T089 đến T092).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy (postgres, redis, discovery-server), api-gateway (cổng 8080),
  identity-service (cổng 8082) và restaurant-service (cổng 8084) đang chạy và đã đăng ký Eureka (xem quickstart.md
  mục 1). Script KHÔNG tự khởi động service.

  Phần khung và dữ liệu (T089) gồm: tham số, thư mục tạm riêng của lượt chạy, tệp thử, các hàm dùng chung, dữ liệu nền
  (ba chủ quán, một khách hàng, Admin có sẵn; chủ quán 4 và 5 được tạo thêm ở phần US3 và phần T092) và bảng kết quả.
  Các kịch bản (T090 đến T092): US6, US1, US2, SC-001, SC-002 và SC-010 (đo thời gian),
  US3, US4, US5, bảo mật qua Gateway thật (header giả, payload JWT bị sửa, sai vai trò, không token), hai curl.exe song
  song duyệt cùng một hồ sơ, và tệp mất khỏi kho (đặt cuối cùng). Khi kho tệp của restaurant-service nằm trong volume
  Docker chứ không phải thư mục của máy host, các kịch bản kiểm kho tệp ghi "không kiểm được" thay vì đạt hoặc không đạt.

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

# Chạy curl.exe với đối số đã dựng sẵn, đọc tệp thân và tệp header rồi trả
# @{ Status; Seconds; Text; Json; Headers; BodyFile; Error }.
#   - curl.exe thoát khác 0 (không nối được, hết thời gian, ...) thì KHÔNG ném lỗi: Status = 0, Text rỗng, Error ghi mã thoát
#     cùng Method và Url, để Check ghi một kịch bản không đạt rồi script chạy tiếp. Lời gọi thành công có Error = $null.
#   - BodyFile là đường dẫn tệp thân phản hồi, giữ nguyên trong thư mục tạm của lượt chạy cho tới khi khối finally dọn
#     (dùng để so byte tệp tải về bằng Get-FileHash -Algorithm SHA256).
#   - Json được dựng khi thân là đối tượng JSON ({) hoặc mảng JSON ([).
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
    $exit = $LASTEXITCODE
    if ($exit -ne 0) {
        if ($PauseMs -gt 0) { Start-Sleep -Milliseconds $PauseMs }
        return @{
            Status   = 0
            Seconds  = 0.0
            Text     = ''
            Json     = $null
            Headers  = @{}
            BodyFile = $OutFile
            Error    = "curl.exe thoát mã $exit khi gọi $Method $Url"
        }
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
    return @{
        Status   = [int]$parts[0]
        Seconds  = [double]::Parse($parts[1], [System.Globalization.CultureInfo]::InvariantCulture)
        Text     = $text
        Json     = $json
        Headers  = $hdrs
        BodyFile = $OutFile
        Error    = $null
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
    $results.Add([pscustomobject]@{ Scenario = $Scenario; Expected = $Expected; Actual = $Actual; Ok = $Ok; Skipped = $false }) | Out-Null
    $mark = if ($Ok) { 'đạt' } else { 'KHÔNG ĐẠT' }
    $color = if ($Ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  (mong đợi {2}, thực tế {3})" -f $mark, $Scenario, $Expected, $Actual) -ForegroundColor $color
}

# Ghi một kiểm tra KHÔNG làm được (ví dụ không xác định được thư mục kho tệp) kèm lý do. Không tính là đạt hay không đạt;
# bảng kết quả ghi "không kiểm được" và tổng kết đếm riêng.
function Add-Skipped([string]$Scenario, [string]$Expected, [string]$Reason) {
    $results.Add([pscustomobject]@{ Scenario = $Scenario; Expected = $Expected; Actual = "không kiểm được: $Reason"; Ok = $true; Skipped = $true }) | Out-Null
    Write-Host ("  [không kiểm được] {0}  (mong đợi {1}; lý do: {2})" -f $Scenario, $Expected, $Reason) -ForegroundColor Yellow
}

# Kiểm tra mã HTTP và (tùy chọn) điều kiện thêm; điều kiện thêm sai thì ghi vào cột thực tế.
function Check([string]$Scenario, [string]$Expected, $Response, [int]$ExpectedStatus, [scriptblock]$Extra = $null, [string]$ExtraDesc = '', [string]$Suffix = '') {
    $ok = ($Response.Status -eq $ExpectedStatus)
    $actual = "$($Response.Status)"
    if ($ok -and $null -ne $Extra) {
        $extraOk = $false
        try { $extraOk = [bool](& $Extra $Response) } catch { $extraOk = $false }
        if (-not $extraOk) { $ok = $false; $actual = "$($Response.Status), sai: $ExtraDesc; thân: $($Response.Text)" }
    } elseif (-not $ok) {
        $actual = "$($Response.Status); thân: $($Response.Text)"
    }
    if (-not $ok -and $Response.Error) { $actual = "$($Response.Status); $($Response.Error)" }
    Add-Result $Scenario $Expected ($actual + $Suffix) $ok
}

# Truy vấn restaurant_db qua docker compose (chạy ở thư mục gốc repo). Trả về chuỗi đã cắt khoảng trắng hai đầu.
# CHỈ DÙNG VỚI SQL CÓ DẤU NHÁY ĐƠN: PowerShell 5.1 làm hỏng dấu nháy kép khi truyền đối số cho chương trình ngoài, nên
# KHÔNG đặt dấu nháy kép trong SQL (chuỗi SQL dùng nháy đơn; muốn ký tự đặc biệt thì dùng chr(92) cho dấu gạch chéo ngược).
function Invoke-Db([string]$Sql) {
    $out = & docker compose exec -T postgres psql -U restaurant_svc -d restaurant_db -t -A -c $Sql
    if ($LASTEXITCODE -ne 0) { throw "psql lỗi: $Sql" }
    return (($out | Out-String).Trim())
}

# Như Invoke-Db nhưng không ném lỗi: lỗi psql trả về chuỗi bắt đầu bằng "LỖI-DB:" để kịch bản đang chạy ghi không đạt
# và các kịch bản sau vẫn chạy.
function Get-DbValue([string]$Sql) {
    try { return (Invoke-Db $Sql) } catch { return "LỖI-DB: $($_.Exception.Message)" }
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

# --- Hàm hỗ trợ kịch bản (T090) -------------------------------------------------------------------------------------
# Lưu ý khi viết khối kiểm thêm cho Check: khối chạy trong phạm vi của Check nên KHÔNG đặt tên biến trùng với biến của
# Check (Scenario, Expected, Response, ExpectedStatus, Extra, ExtraDesc, ok, actual, extraOk).

$myIds = New-Object System.Collections.Generic.List[long]   # mã các hồ sơ do lượt chạy này tạo (mọi kiểm DB đếm theo danh sách này)
$script:docsDir = $null            # thư mục kho tệp đã xác nhận (chứa tệp vừa nộp); $null = không xác định được
$script:docsDirWhy = 'chưa xác định'
$script:dirBaseline = @()          # tên tệp đã có trong kho trước lần nộp hợp lệ đầu tiên của lượt chạy

function Get-AuthHeader($Account) { return @{ Authorization = "Bearer $($Account.Token)" } }
function Test-Code($Resp, [string]$Code) { return ($Resp.Json.code -eq $Code) }
function Test-FieldError($Resp, [string]$Field) { return (@($Resp.Json.errors | Where-Object { $_.field -eq $Field }).Count -ge 1) }

# Trường chữ và tệp hợp lệ của một lần nộp hồ sơ (ASCII: tên quán và địa chỉ đi qua đối số dòng lệnh của curl.exe).
function New-ValidFields([string]$Name, [string]$Phone = '0901 234 567', [string[]]$CuisineIds = @('2', '1')) {
    return [ordered]@{ name = $Name; phone = $Phone; street = '12 Nguyen Trai'; ward = 'Phuong Ben Thanh'
        province = 'TP. Ho Chi Minh'; cuisineIds = $CuisineIds }
}
function New-ValidFiles {
    return [ordered]@{
        businessLicense       = @{ Path = $testFiles['SmallPdf']; Type = 'application/pdf' }
        foodSafetyCertificate = @{ Path = $testFiles['SmallPng']; Type = 'image/png' }
    }
}
function Submit-Restaurant($Account, $Fields, $Files) {
    $h = @{}
    if ($null -ne $Account) { $h = Get-AuthHeader $Account }
    return Invoke-Multipart -Url "$rsGw/restaurants/me" -Fields $Fields -Files $Files -Headers $h
}

function ConvertTo-Utc($Value) {
    if ($Value -is [datetime]) { return $Value.ToUniversalTime() }
    return [datetimeoffset]::Parse([string]$Value, [System.Globalization.CultureInfo]::InvariantCulture).UtcDateTime
}

# Hàng chờ sắp theo submittedAt tăng dần rồi id tăng dần.
function Test-QueueOrder($Items) {
    $prev = $null
    foreach ($it in $Items) {
        $t = ConvertTo-Utc $it.submittedAt
        if ($null -ne $prev) {
            if ($t -lt $prev.T -or ($t -eq $prev.T -and $it.id -lt $prev.Id)) { return $false }
        }
        $prev = @{ T = $t; Id = $it.id }
    }
    return $true
}

# Tìm hồ sơ theo id trong hàng chờ của Admin, duyệt từng trang (không giả định nằm ở trang đầu) cho tới khi thấy hoặc hết
# trang. Trả về @{ Found; Pages; Items; Status; Text }; Status khác 200 nghĩa là một trang trả lỗi.
function Find-InQueue([long]$RestaurantId, [int]$Size = 100, [string]$Kind = 'pending') {
    $all = New-Object System.Collections.Generic.List[object]
    $found = $null
    $page = 0
    $pages = 0
    while ($true) {
        $r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/${Kind}?page=$page&size=$Size" -Headers (Get-AuthHeader $admin)
        if ($r.Status -ne 200) { return @{ Found = $null; Pages = $pages; Items = $all; Status = $r.Status; Text = "$($r.Text) $($r.Error)" } }
        foreach ($it in @($r.Json.content)) {
            $all.Add($it)
            if ($it.id -eq $RestaurantId) { $found = $it }
        }
        $pages++
        $page++
        if ($null -ne $found -or $page -ge [int]$r.Json.totalPages) { break }
    }
    return @{ Found = $found; Pages = $pages; Items = $all; Status = 200; Text = '' }
}

# Mô tả kết quả tìm trong hàng chờ để ghi vào cột thực tế. Viết thành hàm (không dùng $(if ...) làm đối số lệnh vì
# PowerShell 5.1 báo ArgumentException "Argument types do not match" ở dạng đó).
function Format-QueueResult($Q) {
    $summary = "$($Q.Items.Count) hồ sơ qua $($Q.Pages) trang"
    if ($Q.Status -ne 200) { return "trang hàng chờ trả mã $($Q.Status): $($Q.Text)" }
    if ($null -eq $Q.Found) { return "không thấy ($summary)" }
    if ($null -ne $Q.Found.pendingDocuments) { return "thấy ($summary); $(@($Q.Found.pendingDocuments).Count) giấy chờ" }
    $c = $Q.Found.documentCounts
    return "thấy ($summary); pending=$($c.pending) approved=$($c.approved) rejected=$($c.rejected)"
}

# --- Hàm hỗ trợ US3 (sửa và gửi lại hồ sơ bị từ chối) ---------------------------------------------------------------------

function Get-Me($Account) { return (Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers (Get-AuthHeader $Account)) }

# Dấu hiệu dừng nhánh đang chạy (đã ghi MỘT kịch bản không đạt); khối try bao nhánh bắt đúng chuỗi này và bỏ qua.
$script:AbortBranch = 'SMOKE4-BRANCH-ABORT'

# Lấy version từ một phản hồi RestaurantView, CHỈ khi mã HTTP đúng ($OkStatus, mặc định 200) và version là số nguyên.
# Nếu không (429, 503, Status 0, thân lạ, ...): ghi MỘT kịch bản không đạt nêu mã, Error, thân và dòng gọi, rồi ném dấu hiệu
# dừng nhánh. KHÔNG bao giờ trả 0 hay giá trị mặc định: version 0 hợp lệ chỉ khi DB thật sự trả 0.
function Get-MeVersion($Resp, [string]$What, [int]$OkStatus = 200) {
    $raw = $null
    if ($null -ne $Resp.Json) { $raw = $Resp.Json.version }
    $n = 0
    if (($Resp.Status -eq $OkStatus) -and ($null -ne $raw) -and [int]::TryParse("$raw", [ref]$n)) { return $n }
    $line = (Get-PSCallStack)[1].ScriptLineNumber
    $desc = "mã $($Resp.Status), version '$raw'"
    if ($Resp.Error) { $desc += "; Error: $($Resp.Error)" }
    $desc += "; thân: $($Resp.Text); dòng gọi $line"
    Add-Result "Đọc version hồ sơ ($What) thất bại: bỏ nhánh đang chạy" "mã $OkStatus và version là số" $desc $false
    throw $script:AbortBranch
}

# GET /restaurants/me đã kiểm: trả phản hồi chỉ khi 200 và có version là số (xem Get-MeVersion), nếu không thì dừng nhánh.
function Get-MeChecked($Account, [string]$What) {
    $me = Get-Me $Account
    $null = Get-MeVersion $me $What
    return $me
}

# Như Check nhưng ghi thêm vào cột thực tế version ĐÃ GỬI và version trong DB ngay sau lời gọi (một lần truy vấn), để nhìn là
# biết lỗi do client gửi sai hay do service. Dùng cho mọi lời gọi gửi version (PUT, gửi lại).
function Confirm-Versioned([string]$Scenario, [string]$Expected, $Response, [int]$ExpectedStatus, $SentVersion, [long]$RestId, [scriptblock]$Extra = $null, [string]$ExtraDesc = '') {
    $dbNow = Get-DbValue "select version from restaurants where id = $RestId"
    Check $Scenario $Expected $Response $ExpectedStatus $Extra $ExtraDesc -Suffix " [version đã gửi $SentVersion; version DB ngay sau: $dbNow]"
}

# Giấy đang hiển thị (không SUPERSEDED) của một loại trong RestaurantView.
function Get-DocOf($View, [string]$Type) { return @($View.documents | Where-Object { $_.docType -eq $Type })[0] }

# PUT /restaurants/me: thay toàn bộ thông tin và loại hình (JSON; cuisineIds là mảng số).
# $DeliveryFee không truyền (hoặc $null) thì không đưa trường deliveryFee vào thân (FR-022: vắng = giữ nguyên); truyền giá trị
# bất kỳ (số, số thập phân, chuỗi) thì gửi nguyên giá trị đó.
function Update-Restaurant($Account, [int]$Version, [string]$Name, [int[]]$Cuisines, [string]$Street = '12 Nguyen Trai', $DeliveryFee = $null) {
    $body = [ordered]@{
        version = $Version; name = $Name; phone = '0933 111 222'; street = $Street; ward = 'Phuong Ben Thanh'
        province = 'TP. Ho Chi Minh'; cuisineIds = $Cuisines }
    if ($null -ne $DeliveryFee) { $body['deliveryFee'] = $DeliveryFee }
    return Invoke-Api -Method PUT -Url "$rsGw/restaurants/me" -Headers (Get-AuthHeader $Account) -Body $body
}

function Send-OperatingStatus($Account, $Body) {
    return Invoke-Api -Method PUT -Url "$rsGw/restaurants/me/operating-status" -Headers (Get-AuthHeader $Account) -Body $Body
}

function Send-Resubmit($Account, [int]$Version) {
    return Invoke-Api -Url "$rsGw/restaurants/me/resubmit" -Headers (Get-AuthHeader $Account) -Body ([ordered]@{ version = $Version })
}

function Send-Document($Account, [string]$Type, [string]$Path, [string]$MediaType) {
    return Invoke-Multipart -Url "$rsGw/restaurants/me/documents/$Type" -Headers (Get-AuthHeader $Account) `
        -Files ([ordered]@{ file = @{ Path = $Path; Type = $MediaType } })
}

# Ảnh chụp trạng thái một hồ sơ trong DB: trạng thái|version|tên|số giấy (mọi trạng thái)|số sự kiện outbox.
function Get-RestSnapshot([long]$Id) {
    return (Get-DbValue "select r.approval_status || '|' || r.version || '|' || r.name || '|' || (select count(*) from restaurant_documents d where d.restaurant_id = r.id) || '|' || (select count(*) from outbox_events e where e.aggregate_id = r.id::text) from restaurants r where r.id = $Id")
}

# Số giấy theo trạng thái của một loại, ví dụ PENDING:1,SUPERSEDED:2 (xếp theo tên trạng thái).
function Get-DocSummary([long]$Id, [string]$Type) {
    return (Get-DbValue "select string_agg(status || ':' || c, ',' order by status) from (select status, count(*) c from restaurant_documents where restaurant_id = $Id and doc_type = '$Type' group by status) s")
}

# Thứ tự loại hình trong DB theo position, ví dụ 6,5.
function Get-CuisineOrder([long]$Id) {
    return (Get-DbValue "select string_agg(cuisine_type_id::text, ',' order by position) from restaurant_cuisines where restaurant_id = $Id")
}

function Test-NoOrphanFiles([string]$Case) {
    if ($null -eq $script:docsDir) {
        Add-Skipped "Sau ca '$Case': kho tệp không có tệp mồ côi hay .part mới" '0 tệp' $script:docsDirWhy
        return
    }
    $orphans = Get-OrphanFiles
    if ($null -eq $orphans) {
        Add-Result "Sau ca '$Case': kho tệp không có tệp mồ côi hay .part mới" '0 tệp' 'không đọc được DB' $false
    } else {
        Add-Result "Sau ca '$Case': kho tệp không có tệp mồ côi hay .part mới" '0 tệp' "$(@($orphans).Count) tệp: $(@($orphans) -join ', ')" (@($orphans).Count -eq 0)
    }
}

# Sau một ca lỗi: hồ sơ không đổi gì so với ảnh chụp trước ca đó và kho tệp không có tệp mồ côi.
function Test-Unchanged([string]$Case, [long]$Id, [string]$Before) {
    $after = Get-RestSnapshot $Id
    Add-Result "Sau ca lỗi '$Case': hồ sơ $Id không đổi (trạng thái|version|tên|số giấy|số sự kiện)" $Before $after ($after -eq $Before)
    Test-NoOrphanFiles $Case
}

# Admin duyệt hoặc từ chối một giấy ($Action = approve hoặc reject).
function Invoke-AdminDoc([string]$Label, [long]$RestId, $Doc, [string]$Action, [string]$Reason = '') {
    $body = $null
    if ($Action -eq 'reject') { $body = [ordered]@{ reason = $Reason } }
    $want = 'APPROVED'
    if ($Action -eq 'reject') { $want = 'REJECTED' }
    $r = Invoke-Api -Url "$rsGw/admin/restaurants/$RestId/documents/$($Doc.id)/$Action" -Body $body -Headers (Get-AuthHeader $admin)
    Check "${Label}: Admin $Action giấy $($Doc.docType)" "200, giấy $want" $r 200 {
        param($x) ($x.Json.status -eq $want) } "status=$want"
}

# Admin từ chối hồ sơ; kiểm hồ sơ REJECTED kèm lý do, đúng $Round sự kiện RestaurantRejected (và không sự kiện nào khác),
# version tăng, và chủ quán thấy đúng lý do này (lý do cũ đã bị xóa khi gửi lại).
function Invoke-AdminReject([string]$Label, $Account, [long]$Id, [string]$Reason, [int]$Round) {
    $vBefore = [int](Get-DbValue "select version from restaurants where id = $Id")
    $r = Invoke-Api -Url "$rsGw/admin/restaurants/$Id/reject" -Body ([ordered]@{ reason = $Reason }) -Headers (Get-AuthHeader $admin)
    Check "US3 ${Label}: Admin từ chối hồ sơ" '200, REJECTED, reviewNote là lý do, reviewedBy có giá trị' $r 200 {
        param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.reviewNote -eq $Reason) -and ($null -ne $x.Json.reviewedBy) -and ($x.Json.version -gt $vBefore) } 'REJECTED, reviewNote, reviewedBy, version tăng'
    $ev = Get-EventCount $Id 'RestaurantRejected'
    $evAll = Get-EventCount $Id
    Add-Result "DB ${Label}: hồ sơ $Id có đúng $Round RestaurantRejected (mỗi lần Admin từ chối một lần) và không sự kiện nào khác" "$Round và $Round" "$ev và $evAll" (($ev -eq "$Round") -and ($evAll -eq "$Round"))
    $me = Get-Me $Account
    Check "US3 ${Label}: chủ quán xem hồ sơ bị từ chối" '200, REJECTED, reviewNote là lý do mới nhất' $me 200 {
        param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.reviewNote -eq $Reason) } 'REJECTED, reviewNote'
}

# Chủ quán gửi lại với version hiện tại: về PENDING, reviewNote, reviewedBy, reviewedAt đều null, version tăng đúng 1, hồ sơ
# xuất hiện lại trong hàng chờ của Admin (tìm theo id qua các trang).
function Invoke-OwnerResubmit([string]$Label, $Account, [long]$Id) {
    $me = Get-MeChecked $Account "US3 ${Label}"
    $verOld = Get-MeVersion $me "US3 ${Label}"
    # Chẩn đoán lỗi ngắt quãng: version đọc từ GET /restaurants/me phải bằng version trong DB ngay trước khi gửi lại
    $dbVerBefore = Get-DbValue "select version from restaurants where id = $Id"
    $readDesc = "GET /restaurants/me trả mã $($me.Status), version $($me.Json.version); DB $dbVerBefore"
    if ($me.Error) { $readDesc += "; $($me.Error)" }
    Add-Result "US3 ${Label}: version đọc từ GET /restaurants/me khớp DB trước khi gửi lại" "mã 200, version $dbVerBefore" $readDesc (($me.Status -eq 200) -and ("$($me.Json.version)" -eq "$dbVerBefore"))
    $r = Send-Resubmit $Account $verOld
    Confirm-Versioned "US3 ${Label}: chủ quán gửi lại hồ sơ" '200, PENDING, reviewNote, reviewedBy, reviewedAt đều null, version tăng 1' $r 200 $verOld $Id {
        param($x) ($x.Json.approvalStatus -eq 'PENDING') -and ($null -eq $x.Json.reviewNote) -and ($null -eq $x.Json.reviewedBy) `
            -and ($null -eq $x.Json.reviewedAt) -and ($x.Json.version -eq ($verOld + 1)) } 'PENDING, ba trường null, version +1'
    $want = "PENDING|null|null|$($verOld + 1)"
    $got = Get-DbValue "select approval_status || '|' || coalesce(review_note, 'null') || '|' || coalesce(reviewed_by::text, 'null') || '|' || version from restaurants where id = $Id"
    Add-Result "DB ${Label}: hồ sơ $Id sau khi gửi lại" $want $got ($got -eq $want)
    $q = Find-InQueue $Id
    Add-Result "US3 ${Label}: hồ sơ $Id xuất hiện lại trong hàng chờ của Admin" 'thấy' (Format-QueueResult $q) ($null -ne $q.Found)
}

# --- Hàm hỗ trợ US4 và US5 (quán đã duyệt) ---------------------------------------------------------------------------------

# Danh sách pending-documents sắp theo oldestPendingAt tăng dần rồi id tăng dần.
function Test-PendingDocsOrder($Items) {
    $prev = $null
    foreach ($it in $Items) {
        $t = ConvertTo-Utc $it.oldestPendingAt
        if ($null -ne $prev) {
            if ($t -lt $prev.T -or ($t -eq $prev.T -and $it.id -lt $prev.Id)) { return $false }
        }
        $prev = @{ T = $t; Id = $it.id }
    }
    return $true
}

# PUT /restaurants/me với phí giao $Fee (quán đã duyệt). Hợp lệ: 200, deliveryFee đúng, version +1, DB đúng. Không hợp lệ:
# 400 lỗi tại deliveryFee, phí giao trong DB và cả hồ sơ không đổi.
function Test-FeeCase([string]$Label, $Account, [long]$Id, [string]$Name, $Fee, [bool]$Valid) {
    $me = Get-MeChecked $Account "US4 phí giao $Label"
    $v = Get-MeVersion $me "US4 phí giao $Label"
    $feeBefore = Get-DbValue "select delivery_fee from restaurants where id = $Id"
    $snap = Get-RestSnapshot $Id
    $r = Update-Restaurant $Account $v $Name @(1, 3) -Street '99 Le Loi' -DeliveryFee $Fee
    if ($Valid) {
        Confirm-Versioned "US4 phí giao ${Label}" "200, deliveryFee $Fee, version +1" $r 200 $v $Id {
            param($x) ($x.Json.deliveryFee -eq $Fee) -and ($x.Json.version -eq ($v + 1)) -and ($x.Json.approvalStatus -eq 'APPROVED') } 'deliveryFee, version +1, APPROVED'
        $db = Get-DbValue "select delivery_fee from restaurants where id = $Id"
        Add-Result "DB: phí giao của hồ sơ $Id sau ca '$Label'" "$Fee" $db ($db -eq "$Fee")
    } else {
        Confirm-Versioned "US4 phí giao ${Label}" '400 VALIDATION_ERROR, lỗi tại deliveryFee' $r 400 $v $Id {
            param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'deliveryFee') } 'code=VALIDATION_ERROR, field=deliveryFee'
        $db = Get-DbValue "select delivery_fee from restaurants where id = $Id"
        Add-Result "DB: phí giao của hồ sơ $Id không đổi sau ca '$Label'" $feeBefore $db ($db -eq $feeBefore)
        Test-Unchanged "phí giao $Label" $Id $snap
    }
}

# PUT operating-status: 200, operatingStatus đúng, version tăng $Delta (1 khi trạng thái thật sự đổi, 0 khi lặp lại), DB khớp.
function Test-OperatingStatus([string]$Label, $Account, [long]$Id, [string]$Status, [int]$Delta) {
    $me = Get-MeChecked $Account "US4 nhận đơn $Label"
    $v = Get-MeVersion $me "US4 nhận đơn $Label"
    $r = Send-OperatingStatus $Account ([ordered]@{ status = $Status })
    Confirm-Versioned "US4 nhận đơn ${Label}" "200, operatingStatus $Status, version +$Delta, vẫn APPROVED" $r 200 $v $Id {
        param($x) ($x.Json.operatingStatus -eq $Status) -and ($x.Json.version -eq ($v + $Delta)) -and ($x.Json.approvalStatus -eq 'APPROVED') } "operatingStatus=$Status, version +$Delta"
    $want = "APPROVED|$Status|$($v + $Delta)"
    $st = Get-RestaurantState $Id
    Add-Result "DB: hồ sơ $Id sau ca nhận đơn '$Label'" $want $st ($st -eq $want)
}

# --- Hàm hỗ trợ T092 (bảo mật, JWT, curl song song) ------------------------------------------------------------------------

# base64url đúng chuẩn (RFC 7515): giải mã thay - thành + và _ thành /, đệm = cho đủ bội số 4; mã hóa bỏ đệm =, đổi + thành - và / thành _.
function ConvertFrom-Base64Url([string]$Text) {
    $s = $Text.Replace('-', '+').Replace('_', '/')
    switch ($s.Length % 4) {
        0 { }
        2 { $s += '==' }
        3 { $s += '=' }
        default { throw 'base64url không hợp lệ (độ dài chia 4 dư 1)' }
    }
    return [System.Convert]::FromBase64String($s)
}

function ConvertTo-Base64Url([byte[]]$Bytes) {
    return [System.Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

# Đăng nhập lại để có access token còn hạn dài (15 phút) ngay trước khi dùng.
function Get-FreshToken($Account) {
    $l = Login $Account.Email $Account.Password
    if ($l.Status -ne 200 -or -not $l.Json.accessToken) { throw "Đăng nhập lại $($Account.Email) trả mã $($l.Status): $($l.Text)" }
    return [string]$l.Json.accessToken
}

# Tách JWT thành ba phần; trả @{ Header; Payload; Signature; PayloadText } (PayloadText là JSON của phần payload).
function Split-Jwt([string]$Jwt) {
    $parts = $Jwt.Split('.')
    if ($parts.Count -ne 3) { throw "JWT không có đúng ba phần ($($parts.Count))" }
    return @{ Header = $parts[0]; Payload = $parts[1]; Signature = $parts[2]
        PayloadText = [System.Text.Encoding]::UTF8.GetString((ConvertFrom-Base64Url $parts[1])) }
}

# Khởi động MỘT curl.exe duyệt hồ sơ (POST /admin/restaurants/{id}/approve) và trả ngay, không chờ. Cấu hình (URL, header có
# token, tệp thân, write-out mã HTTP) ghi ra tệp --config trong thư mục tạm nên không phải nhồi gì qua đối số dòng lệnh.
# Lời gọi này không qua Invoke-Curl nên tự gọi Add-CurlCall.
function Start-ApproveCurl([long]$RestId, [string]$Token, [string]$Tag) {
    $body = (Join-Path $tmpDir "par-$Tag.body").Replace('\', '/')
    $cfg = Join-Path $tmpDir "par-$Tag.cfg"
    $code = Join-Path $tmpDir "par-$Tag.code"
    $lines = @('silent', 'show-error', 'request = "POST"', "url = `"$rsGw/admin/restaurants/$RestId/approve`"",
        "header = `"Authorization: Bearer $Token`"", "output = `"$body`"", 'write-out = "%{http_code}"')
    [System.IO.File]::WriteAllLines($cfg, $lines, $utf8NoBom)
    Add-CurlCall
    $p = Start-Process -FilePath 'curl.exe' -ArgumentList @('--config', ('"' + $cfg + '"')) -RedirectStandardOutput $code -WindowStyle Hidden -PassThru
    $null = $p.Handle   # nắm handle ngay để ExitCode còn đọc được dù tiến trình xong rất nhanh
    return @{ Process = $p; Code = $code; Body = $body.Replace('/', '\') }
}

# Chờ curl.exe song song xong rồi đọc mã HTTP và thân: @{ Status; Text; Json; Exit }.
function Wait-ApproveCurl($Job) {
    $done = $Job.Process.WaitForExit(30000)
    $status = 0
    $codeText = ''
    if (Test-Path -LiteralPath $Job.Code) { $codeText = ([System.IO.File]::ReadAllText($Job.Code)).Trim() }
    [void][int]::TryParse($codeText, [ref]$status)
    $text = ''
    if (Test-Path -LiteralPath $Job.Body) { $text = [System.IO.File]::ReadAllText($Job.Body, [System.Text.Encoding]::UTF8) }
    $json = $null
    if ($text.Trim().StartsWith('{')) { try { $json = $text | ConvertFrom-Json } catch { $json = $null } }
    $exit = if ($done) { $Job.Process.ExitCode } else { 'hết 30 giây' }
    return @{ Status = $status; Text = $text; Json = $json; Exit = $exit }
}

# --- Kiểm DB (chỉ theo mã hồ sơ hoặc chủ quán của lượt chạy này, không đếm toàn bảng) -----------------------------------

function Get-EventCount([long]$RestaurantId, [string]$Type = '') {
    $where = "aggregate_type = 'Restaurant' and aggregate_id = '$RestaurantId'"
    if ($Type) { $where += " and event_type = '$Type'" }
    return (Get-DbValue "select count(*) from outbox_events where $where")
}

function Get-RestaurantState([long]$RestaurantId) {
    return (Get-DbValue "select approval_status || '|' || operating_status || '|' || version from restaurants where id = $RestaurantId")
}

# Kiểm các hàng restaurant_documents của một hồ sơ theo danh sách đặc tả (xếp theo doc_type). Mỗi đặc tả:
# @{ Type; Status; FileName; ContentType; Size; Ext }. Trả về @{ Ok; Detail; Urls }. file_url phải là <uuid>.<đuôi>,
# không chứa tên gốc hay dấu phân cách đường dẫn.
function Test-StoredDocuments([long]$RestaurantId, [object[]]$Specs) {
    $v = Get-DbValue "select doc_type || '|' || status || '|' || file_name || '|' || file_url || '|' || content_type || '|' || file_size_bytes from restaurant_documents where restaurant_id = $RestaurantId order by doc_type"
    $rows = @($v -split "`r?`n" | Where-Object { $_ })
    $urls = @()
    $problems = @()
    if ($rows.Count -ne $Specs.Count) { $problems += "có $($rows.Count) hàng, cần $($Specs.Count): $v" }
    for ($i = 0; $i -lt [Math]::Min($rows.Count, $Specs.Count); $i++) {
        $c = $rows[$i].Split('|')
        $s = $Specs[$i]
        if ($c.Count -ne 6) { $problems += "hàng $i không đủ 6 cột: $($rows[$i])"; continue }
        $urls += $c[3]
        if ($c[0] -ne $s.Type) { $problems += "doc_type $($c[0]) khác $($s.Type)" }
        if ($c[1] -ne $s.Status) { $problems += "status $($c[1]) khác $($s.Status)" }
        if ($c[2] -ne $s.FileName) { $problems += "file_name $($c[2]) khác $($s.FileName)" }
        if ($c[4] -ne $s.ContentType) { $problems += "content_type $($c[4]) khác $($s.ContentType)" }
        if ([string]$c[5] -ne [string]$s.Size) { $problems += "file_size_bytes $($c[5]) khác $($s.Size)" }
        if ($c[3] -notmatch ('^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\.' + $s.Ext + '$')) { $problems += "file_url không có dạng <uuid>.$($s.Ext): $($c[3])" }
        $stem = [System.IO.Path]::GetFileNameWithoutExtension($s.FileName)
        if ($c[3].Contains($s.FileName) -or $c[3].Contains($stem) -or $c[3].Contains('/') -or $c[3].Contains('\')) { $problems += "file_url chứa tên gốc hoặc dấu phân cách: $($c[3])" }
    }
    $detail = if ($problems.Count -eq 0) { "$($rows.Count) hàng đúng" } else { $problems -join '; ' }
    return @{ Ok = ($problems.Count -eq 0); Detail = $detail; Urls = $urls }
}

# --- Kho tệp -------------------------------------------------------------------------------------------------------

# Thư mục kho tệp theo quickstart: biến RESTAURANT_DOCUMENTS_DIR của phiên chạy script, không có thì ./data/restaurant-documents.
function Get-DocsDirCandidate {
    $raw = $env:RESTAURANT_DOCUMENTS_DIR
    if ([string]::IsNullOrWhiteSpace($raw)) { return (Join-Path $repoRoot 'data/restaurant-documents') }
    if (-not [System.IO.Path]::IsPathRooted($raw)) { return (Join-Path $repoRoot $raw) }
    return $raw
}

function Get-DirFileNames([string]$Dir) {
    if (-not (Test-Path -LiteralPath $Dir -PathType Container)) { return @() }
    return @(Get-ChildItem -LiteralPath $Dir -File -Force | ForEach-Object { $_.Name })
}

# Sau lần nộp hợp lệ đầu tiên: thư mục ứng viên chỉ được tin khi chứa đủ các tệp có tên đúng file_url vừa ghi vào DB.
# Không thì mọi kiểm tra kho tệp ghi "không kiểm được" kèm lý do thay vì đoán.
function Confirm-DocsDir([string[]]$Urls) {
    $cand = Get-DocsDirCandidate
    $missing = @($Urls | Where-Object { -not (Test-Path -LiteralPath (Join-Path $cand $_)) })
    if ($Urls.Count -gt 0 -and $missing.Count -eq 0) { $script:docsDir = $cand; $script:docsDirWhy = ''; return }
    $script:docsDir = $null
    $script:docsDirWhy = "thư mục '$cand' (từ RESTAURANT_DOCUMENTS_DIR hoặc mặc định của quickstart) không chứa tệp vừa nộp; service có thể dùng thư mục khác hoặc chạy trong Docker"
}

# file_url của mọi giấy thuộc các hồ sơ của lượt chạy; $null nếu không truy vấn được DB.
function Get-MyFileUrls {
    if ($myIds.Count -eq 0) { return , @() }
    $v = Get-DbValue "select file_url from restaurant_documents where restaurant_id in ($($myIds -join ','))"
    if ($v -like 'LỖI-DB*') { return $null }
    return , @($v -split "`r?`n" | Where-Object { $_ })
}

# Tệp mồ côi: tệp mới trong kho (không có từ trước lần nộp đầu) mà không là file_url của giấy nào của lượt chạy này.
# Gồm cả tệp .part còn sót. Trả về $null nếu không đọc được DB.
function Get-OrphanFiles {
    $mine = Get-MyFileUrls
    if ($null -eq $mine) { return $null }
    $now = Get-DirFileNames $script:docsDir
    # dấu phẩy đầu: giữ mảng rỗng là mảng rỗng (không có thì PowerShell trả $null và bị hiểu nhầm là "không đọc được DB")
    return , @($now | Where-Object { ($script:dirBaseline -notcontains $_) -and ($mine -notcontains $_) })
}

# Sau một ca lỗi (SC-003): hàng của chủ quán trong restaurants | restaurant_documents | outbox_events đúng như mong đợi
# (ca lỗi của chủ quán chưa có hồ sơ: 0|0|0) và kho tệp không có tệp mồ côi hay .part mới.
function Test-NoSideEffects([string]$CaseName, $OwnerId, [string]$Rows = '0|0|0') {
    $q = "select (select count(*) from restaurants where owner_id = $OwnerId) || '|' || (select count(*) from restaurant_documents d join restaurants r on r.id = d.restaurant_id where r.owner_id = $OwnerId) || '|' || (select count(*) from outbox_events e join restaurants r on e.aggregate_id = r.id::text where r.owner_id = $OwnerId)"
    $v = Get-DbValue $q
    Add-Result "SC-003 sau ca lỗi '$CaseName': số hàng restaurants|restaurant_documents|outbox_events của chủ quán không đổi" $Rows $v ($v -eq $Rows)
    if ($null -ne $script:docsDir) {
        $orphans = Get-OrphanFiles
        if ($null -eq $orphans) {
            Add-Result "SC-003 sau ca lỗi '$CaseName': kho tệp không có tệp mồ côi hay .part mới" '0 tệp' 'không đọc được DB' $false
        } else {
            Add-Result "SC-003 sau ca lỗi '$CaseName': kho tệp không có tệp mồ côi hay .part mới" '0 tệp' "$(@($orphans).Count) tệp: $(@($orphans) -join ', ')" (@($orphans).Count -eq 0)
        }
    } else {
        Add-Skipped "SC-003 sau ca lỗi '$CaseName': kho tệp không có tệp mồ côi hay .part mới" '0 tệp' $script:docsDirWhy
    }
}

# Kết thúc chạy: hồ sơ của lượt này còn PENDING (kịch bản dừng giữa chừng) thì Admin từ chối để không tích hồ sơ chờ.
function Close-MyPendingRestaurants {
    if ($null -eq $script:admin -or -not $script:admin.Token -or $myIds.Count -eq 0) { return }
    $left = Get-DbValue "select id from restaurants where id in ($($myIds -join ',')) and approval_status = 'PENDING'"
    foreach ($leftId in @($left -split "`r?`n" | Where-Object { $_ -match '^\d+$' })) {
        $c = Invoke-Api -Url "$rsGw/admin/restaurants/$leftId/reject" -Body ([ordered]@{ reason = 'smoke-004 don dep ho so' }) -Headers (Get-AuthHeader $script:admin)
        Write-Host "  dọn hồ sơ chờ $leftId của lượt chạy: từ chối -> $($c.Status)" -ForegroundColor DarkYellow
    }
    # Giấy mới còn chờ của quán đã duyệt (US5 dừng giữa chừng): Admin từ chối để không còn trong pending-documents
    $docs = Get-DbValue "select d.restaurant_id || ':' || d.id from restaurant_documents d join restaurants r on r.id = d.restaurant_id where d.restaurant_id in ($($myIds -join ',')) and d.status = 'PENDING' and r.approval_status = 'APPROVED'"
    foreach ($pair in @($docs -split "`r?`n" | Where-Object { $_ -match '^\d+:\d+$' })) {
        $rid, $did = $pair.Split(':')
        $c = Invoke-Api -Url "$rsGw/admin/restaurants/$rid/documents/$did/reject" -Body ([ordered]@{ reason = 'smoke-004 don dep giay cho' }) -Headers (Get-AuthHeader $script:admin)
        Write-Host "  dọn giấy chờ $did của hồ sơ ${rid}: từ chối -> $($c.Status)" -ForegroundColor DarkYellow
    }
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
        throw "Gateway trả $($idProbe.Status) cho identity-service: service chưa chạy hoặc chưa đăng ký Eureka (xem quickstart mục 1). $($idProbe.Error)"
    }
    $rsProbe = Invoke-Api -Method GET -Url "$rsGw/cuisine-types" -PauseMs 0
    if ($rsProbe.Status -ne 200) {
        throw "Gateway trả $($rsProbe.Status) cho GET /cuisine-types của restaurant-service: service chưa chạy hoặc chưa đăng ký Eureka (xem quickstart mục 1). $($rsProbe.Error)"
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
Section 'US6 – Danh sách loại hình (công khai)'
# ---------------------------------------------------------------------------------------------------------------
$r = Invoke-Api -Method GET -Url "$rsGw/cuisine-types"
Check 'US6: GET /cuisine-types không token' '200, 12 phần tử, displayOrder 1 đến 12 theo thứ tự' $r 200 {
    param($x) (@($x.Json).Count -eq 12) `
        -and ((@($x.Json | ForEach-Object { [int]$_.displayOrder }) -join ',') -eq '1,2,3,4,5,6,7,8,9,10,11,12') `
        -and (@($x.Json | Where-Object { $_.id -and $_.name -and $_.slug -and $_.icon }).Count -eq 12) } '12 phần tử có id, name, slug, icon; displayOrder 1..12'
$r = Invoke-Api -Method GET -Url "$rsGw/cuisine-types" -Headers @{ Authorization = 'Bearer rac' }
Check 'US6: GET /cuisine-types kèm token rác (Bearer rac)' '200, 12 phần tử (Gateway bỏ qua token ở đường công khai)' $r 200 {
    param($x) @($x.Json).Count -eq 12 } '12 phần tử'
$r = Invoke-Api -Method POST -Url "$rsGw/cuisine-types"
Check 'US6: POST /cuisine-types' '405 METHOD_NOT_ALLOWED' $r 405 { param($x) Test-Code $x 'METHOD_NOT_ALLOWED' } 'code=METHOD_NOT_ALLOWED'

# ---------------------------------------------------------------------------------------------------------------
Section 'US1 – Nộp hồ sơ và xem trạng thái (chủ quán 1)'
# ---------------------------------------------------------------------------------------------------------------
$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers (Get-AuthHeader $owner1)
Check 'US1: chủ quán 1 xem hồ sơ khi chưa nộp' '404 RESTAURANT_NOT_FOUND' $r 404 { param($x) Test-Code $x 'RESTAURANT_NOT_FOUND' } 'code=RESTAURANT_NOT_FOUND'

# Tên tệp trong kho trước lần nộp hợp lệ đầu tiên (thư mục chưa có thì coi là rỗng; service tạo thư mục ở lần ghi đầu)
$script:dirBaseline = Get-DirFileNames (Get-DocsDirCandidate)

$name1 = "Quan Smoke4 $sfx A"
$r1 = Submit-Restaurant $owner1 (New-ValidFields $name1) (New-ValidFiles)
Check 'US1: nộp hồ sơ hợp lệ (chủ quán 1, SĐT có dấu cách, cuisineIds 2 rồi 1)' '201, PENDING, PAUSED, phone 0901234567, cuisines [2 position 1, 1 position 2], hai giấy PENDING, ownerId đúng' $r1 201 {
    param($x) $v = $x.Json
    ($v.approvalStatus -eq 'PENDING') -and ($v.operatingStatus -eq 'PAUSED') -and ($v.phone -eq '0901234567') -and ($v.name -eq $name1) `
        -and ($v.ownerId -eq $owner1.Id) -and ($v.version -ge 0) `
        -and (@($v.cuisines).Count -eq 2) -and ($v.cuisines[0].id -eq 2) -and ($v.cuisines[0].position -eq 1) `
        -and ($v.cuisines[1].id -eq 1) -and ($v.cuisines[1].position -eq 2) `
        -and (@($v.documents).Count -eq 2) -and (@($v.documents | Where-Object { $_.status -eq 'PENDING' }).Count -eq 2) `
        -and ((@($v.documents | ForEach-Object { $_.docType } | Sort-Object) -join ',') -eq 'BUSINESS_LICENSE,FOOD_SAFETY_CERTIFICATE') `
        -and ($x.Text -notmatch 'fileUrl|file_url') } 'trạng thái, phone chuẩn hóa, cuisines theo thứ tự, hai giấy PENDING, không lộ đường dẫn tệp'
if ($r1.Status -ne 201) { throw 'Chủ quán 1 nộp hồ sơ không thành công: dừng các kịch bản phụ thuộc (US2).' }
$rest1Id = [long]$r1.Json.id
$myIds.Add($rest1Id)
$docBL1 = @($r1.Json.documents | Where-Object { $_.docType -eq 'BUSINESS_LICENSE' })[0]
$docFS1 = @($r1.Json.documents | Where-Object { $_.docType -eq 'FOOD_SAFETY_CERTIFICATE' })[0]

$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers (Get-AuthHeader $owner1)
Check 'US1: chủ quán 1 xem hồ sơ sau khi nộp' '200, đúng id, PENDING' $r 200 {
    param($x) ($x.Json.id -eq $rest1Id) -and ($x.Json.approvalStatus -eq 'PENDING') -and ($x.Json.ownerId -eq $owner1.Id) } 'id, PENDING, ownerId'

$specs1 = @(
    @{ Type = 'BUSINESS_LICENSE'; Status = 'PENDING'; FileName = 'gpkd.pdf'; ContentType = 'application/pdf'; Size = (Get-Item -LiteralPath $testFiles['SmallPdf']).Length; Ext = 'pdf' },
    @{ Type = 'FOOD_SAFETY_CERTIFICATE'; Status = 'PENDING'; FileName = 'attp.png'; ContentType = 'image/png'; Size = (Get-Item -LiteralPath $testFiles['SmallPng']).Length; Ext = 'png' })
$sd = Test-StoredDocuments $rest1Id $specs1
Add-Result "DB: restaurant_documents của hồ sơ $rest1Id (file_url dạng <uuid>.pdf/.png, không chứa tên gốc hay đường dẫn)" 'hai hàng PENDING đúng loại, tên, cỡ, file_url' $sd.Detail $sd.Ok
$st = Get-RestaurantState $rest1Id
$stSubmitted = $st
Add-Result "DB: restaurants của hồ sơ $rest1Id sau khi nộp" 'PENDING|PAUSED|<version>' $st ($st -like 'PENDING|PAUSED|*')
$ev = Get-EventCount $rest1Id
Add-Result "DB: outbox_events của hồ sơ $rest1Id sau khi nộp" '0 (nộp hồ sơ không ghi sự kiện)' $ev ($ev -eq '0')

Confirm-DocsDir $sd.Urls
if ($null -ne $script:docsDir) {
    $newNames = @((Get-DirFileNames $script:docsDir) | Where-Object { $script:dirBaseline -notcontains $_ } | Sort-Object)
    $wantNames = @($sd.Urls | Sort-Object)
    Add-Result 'US1: kho tệp có đúng hai tệp mới, tên bằng file_url trong DB' ($wantNames -join ', ') ($newNames -join ', ') (($newNames -join ',') -eq ($wantNames -join ','))
} else {
    Add-Skipped 'US1: kho tệp có đúng hai tệp mới, tên bằng file_url trong DB' 'đúng hai tệp tương ứng' $script:docsDirWhy
}

$r = Submit-Restaurant $owner1 (New-ValidFields $name1) (New-ValidFiles)
Check 'US1: chủ quán 1 nộp lần hai' '409 RESTAURANT_ALREADY_EXISTS' $r 409 { param($x) Test-Code $x 'RESTAURANT_ALREADY_EXISTS' } 'code=RESTAURANT_ALREADY_EXISTS'
Test-NoSideEffects 'nộp lần hai' $owner1.Id '1|2|0'

# --- ca lỗi của chủ quán 2 (chưa có hồ sơ): mỗi ca không để lại hàng DB hay tệp (SC-003) ---
$bad = New-ValidFiles
$bad.Remove('foodSafetyCertificate')
$r = Submit-Restaurant $owner2 (New-ValidFields "Quan Smoke4 $sfx B") $bad
Check 'US1: thiếu foodSafetyCertificate' '400 VALIDATION_ERROR, lỗi tại foodSafetyCertificate' $r 400 {
    param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'foodSafetyCertificate') } 'code=VALIDATION_ERROR, field=foodSafetyCertificate'
Test-NoSideEffects 'thiếu foodSafetyCertificate' $owner2.Id

$f = New-ValidFields '' '090123'
$f.Remove('cuisineIds')
$r = Submit-Restaurant $owner2 $f (New-ValidFiles)
Check 'US1: name rỗng, phone=090123, không có cuisineIds' '400 VALIDATION_ERROR, lỗi tại name, phone, cuisineIds' $r 400 {
    param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'name') -and (Test-FieldError $x 'phone') -and (Test-FieldError $x 'cuisineIds') } 'lỗi tại name, phone, cuisineIds'
Test-NoSideEffects 'name rỗng, phone sai, không cuisineIds' $owner2.Id

$cuisineCases = [ordered]@{ 'cuisineIds ba mã (1, 2, 3)' = @('1', '2', '3'); 'cuisineIds trùng mã (1, 1)' = @('1', '1'); 'cuisineIds mã 999 không tồn tại' = @('999') }
foreach ($caseName in $cuisineCases.Keys) {
    $r = Submit-Restaurant $owner2 (New-ValidFields "Quan Smoke4 $sfx B" '0901 234 567' ([string[]]$cuisineCases[$caseName])) (New-ValidFiles)
    Check "US1: $caseName" '400 VALIDATION_ERROR, lỗi tại cuisineIds' $r 400 {
        param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'cuisineIds') } 'code=VALIDATION_ERROR, field=cuisineIds'
    Test-NoSideEffects $caseName $owner2.Id
}

$badFiles = New-ValidFiles
$badFiles['businessLicense'] = @{ Path = $testFiles['FakePdf']; Type = 'application/pdf' }
$r = Submit-Restaurant $owner2 (New-ValidFields "Quan Smoke4 $sfx B") $badFiles
Check 'US1: businessLicense là gia.pdf (đuôi pdf, nội dung chữ)' '400 VALIDATION_ERROR, lỗi tại businessLicense (kiểm theo nội dung)' $r 400 {
    param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'businessLicense') } 'code=VALIDATION_ERROR, field=businessLicense'
Test-NoSideEffects 'businessLicense là gia.pdf' $owner2.Id

$badFiles = New-ValidFiles
$badFiles['businessLicense'] = @{ Path = $testFiles['SmallPdf']; Type = 'image/png' }
$r = Submit-Restaurant $owner2 (New-ValidFields "Quan Smoke4 $sfx B") $badFiles
Check 'US1: businessLicense là PDF thật nhưng khai báo image/png' '400 VALIDATION_ERROR, lỗi tại businessLicense (khai báo mâu thuẫn nội dung)' $r 400 {
    param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'businessLicense') } 'code=VALIDATION_ERROR, field=businessLicense'
Test-NoSideEffects 'businessLicense khai báo sai loại' $owner2.Id

$badFiles = New-ValidFiles
$badFiles['businessLicense'] = @{ Path = $testFiles['OverLimitPdf']; Type = 'application/pdf' }
$r = Submit-Restaurant $owner2 (New-ValidFields "Quan Smoke4 $sfx B") $badFiles
Check 'US1: businessLicense là lon.pdf (10 MiB + 1 byte, đầu %PDF-)' '413 PAYLOAD_TOO_LARGE, lỗi tại businessLicense' $r 413 {
    param($x) (Test-Code $x 'PAYLOAD_TOO_LARGE') -and (Test-FieldError $x 'businessLicense') } 'code=PAYLOAD_TOO_LARGE, field=businessLicense'
Test-NoSideEffects 'businessLicense 10 MiB + 1 byte' $owner2.Id

# --- quyền ở Gateway ---
$r = Submit-Restaurant $customer (New-ValidFields "Quan Smoke4 $sfx B") (New-ValidFiles)
Check 'US1: token khách hàng gọi POST /restaurants/me' '403 FORBIDDEN' $r 403 { param($x) Test-Code $x 'FORBIDDEN' } 'code=FORBIDDEN'
$r = Submit-Restaurant $admin (New-ValidFields "Quan Smoke4 $sfx B") (New-ValidFiles)
Check 'US1: token Admin gọi POST /restaurants/me' '403 FORBIDDEN' $r 403 { param($x) Test-Code $x 'FORBIDDEN' } 'code=FORBIDDEN'
$r = Submit-Restaurant $null (New-ValidFields "Quan Smoke4 $sfx B") (New-ValidFiles)
Check 'US1: không token gọi POST /restaurants/me' '401 UNAUTHENTICATED' $r 401 { param($x) Test-Code $x 'UNAUTHENTICATED' } 'code=UNAUTHENTICATED'

# --- chủ quán 2 nộp hồ sơ hợp lệ (để Admin từ chối ở US2): một loại hình, SĐT có dấu chấm, hai tệp đổi chỗ ---
$name2 = "Quan Smoke4 $sfx B"
$files2 = [ordered]@{
    businessLicense       = @{ Path = $testFiles['SmallPng']; Type = 'image/png' }
    foodSafetyCertificate = @{ Path = $testFiles['SmallPdf']; Type = 'application/pdf' }
}
$r2 = Submit-Restaurant $owner2 (New-ValidFields $name2 '0987.654.321' ([string[]]@('3'))) $files2
Check 'US1: nộp hồ sơ hợp lệ (chủ quán 2, SĐT dấu chấm, một loại hình, PNG làm giấy phép, PDF làm giấy ATTP)' '201, PENDING, phone 0987654321, một loại hình id 3 position 1, hai giấy PENDING' $r2 201 {
    param($x) $v = $x.Json
    ($v.approvalStatus -eq 'PENDING') -and ($v.phone -eq '0987654321') -and ($v.ownerId -eq $owner2.Id) `
        -and (@($v.cuisines).Count -eq 1) -and ($v.cuisines[0].id -eq 3) -and ($v.cuisines[0].position -eq 1) `
        -and (@($v.documents).Count -eq 2) -and (@($v.documents | Where-Object { $_.status -eq 'PENDING' }).Count -eq 2) `
        -and (@($v.documents | Where-Object { $_.docType -eq 'BUSINESS_LICENSE' -and $_.contentType -eq 'image/png' }).Count -eq 1) `
        -and (@($v.documents | Where-Object { $_.docType -eq 'FOOD_SAFETY_CERTIFICATE' -and $_.contentType -eq 'application/pdf' }).Count -eq 1) } 'phone chuẩn hóa, một loại hình, loại tệp theo nội dung'
if ($r2.Status -ne 201) { throw 'Chủ quán 2 nộp hồ sơ không thành công: dừng các kịch bản phụ thuộc (US2).' }
$rest2Id = [long]$r2.Json.id
$myIds.Add($rest2Id)
$docBL2 = @($r2.Json.documents | Where-Object { $_.docType -eq 'BUSINESS_LICENSE' })[0]
$docFS2 = @($r2.Json.documents | Where-Object { $_.docType -eq 'FOOD_SAFETY_CERTIFICATE' })[0]

# ---------------------------------------------------------------------------------------------------------------
Section 'US2 – Admin: hàng chờ, chi tiết, tải tệp, duyệt giấy, duyệt và từ chối hồ sơ'
# ---------------------------------------------------------------------------------------------------------------
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/pending" -Headers (Get-AuthHeader $owner1)
Check 'US2: token chủ quán gọi GET /admin/restaurants/pending' '403 FORBIDDEN' $r 403 { param($x) Test-Code $x 'FORBIDDEN' } 'code=FORBIDDEN'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/pending" -Headers (Get-AuthHeader $customer)
Check 'US2: token khách hàng gọi GET /admin/restaurants/pending' '403 FORBIDDEN' $r 403 { param($x) Test-Code $x 'FORBIDDEN' } 'code=FORBIDDEN'
$r = Invoke-Api -Method POST -Url "$rsGw/admin/restaurants/$rest1Id/approve" -Headers (Get-AuthHeader $owner1)
Check 'US2: token chủ quán gọi POST /admin/restaurants/{id}/approve' '403 FORBIDDEN' $r 403 { param($x) Test-Code $x 'FORBIDDEN' } 'code=FORBIDDEN'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/pending?page=0&size=101" -Headers (Get-AuthHeader $admin)
Check 'US2: hàng chờ với size=101' '400 VALIDATION_ERROR' $r 400 { param($x) Test-Code $x 'VALIDATION_ERROR' } 'code=VALIDATION_ERROR'

# Hàng chờ dùng chung toàn DB: tìm hồ sơ của lượt này theo id, duyệt từng trang cho tới khi thấy
$q = Find-InQueue $rest1Id
$qDesc = "$($q.Items.Count) hồ sơ qua $($q.Pages) trang"
Add-Result "US2: hồ sơ $rest1Id có trong hàng chờ (tìm theo id qua các trang), tên, ownerId, documentCounts đúng" 'thấy; name, ownerId đúng; pending=2, approved=0, rejected=0' `
    (Format-QueueResult $q) `
    (($null -ne $q.Found) -and ($q.Found.name -eq $name1) -and ($q.Found.ownerId -eq $owner1.Id) -and ($q.Found.documentCounts.pending -eq 2) -and ($q.Found.documentCounts.approved -eq 0) -and ($q.Found.documentCounts.rejected -eq 0))
Add-Result 'US2: hàng chờ sắp theo submittedAt tăng dần (rồi id) trên các trang đã duyệt' 'đúng thứ tự' "$qDesc" (Test-QueueOrder $q.Items)
$q2 = Find-InQueue $rest2Id
Add-Result "US2: hồ sơ $rest2Id có trong hàng chờ" 'thấy' (Format-QueueResult $q2) ($null -ne $q2.Found)

$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest1Id" -Headers (Get-AuthHeader $admin)
Check 'US2: Admin xem chi tiết hồ sơ chủ quán 1' '200, đúng id, PENDING, hai giấy, ownerId đúng' $r 200 {
    param($x) ($x.Json.id -eq $rest1Id) -and ($x.Json.approvalStatus -eq 'PENDING') -and ($x.Json.ownerId -eq $owner1.Id) -and (@($x.Json.documents).Count -eq 2) } 'id, PENDING, ownerId, hai giấy'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/999999999" -Headers (Get-AuthHeader $admin)
Check 'US2: Admin xem chi tiết hồ sơ không tồn tại' '404 RESTAURANT_NOT_FOUND' $r 404 { param($x) Test-Code $x 'RESTAURANT_NOT_FOUND' } 'code=RESTAURANT_NOT_FOUND'

# Tải tệp (Admin): header an toàn và byte khớp tệp đã nộp
$downloads = @(
    @{ Doc = $docBL1; Src = $testFiles['SmallPdf']; MediaType = 'application/pdf'; Name = 'gpkd.pdf' },
    @{ Doc = $docFS1; Src = $testFiles['SmallPng']; MediaType = 'image/png'; Name = 'attp.png' })
foreach ($dl in $downloads) {
    $r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest1Id/documents/$($dl.Doc.id)/file" -Headers (Get-AuthHeader $admin)
    Check "US2: Admin tải tệp $($dl.Name)" '200, Content-Type đúng, Content-Disposition attachment filename*, nosniff, Cache-Control private no-store, SHA-256 khớp tệp đã nộp' $r 200 {
        param($x)
        ([string]$x.Headers['content-type']).StartsWith($dl.MediaType) `
            -and ([string]$x.Headers['content-disposition']).StartsWith("attachment; filename*=UTF-8''$($dl.Name)") `
            -and ($x.Headers['x-content-type-options'] -eq 'nosniff') `
            -and ($x.Headers['cache-control'] -eq 'private, no-store') `
            -and ([string]$x.Headers['content-security-policy']).StartsWith("default-src 'none'") `
            -and ((Get-FileHash -LiteralPath $x.BodyFile -Algorithm SHA256).Hash -eq (Get-FileHash -LiteralPath $dl.Src -Algorithm SHA256).Hash) } 'header an toàn hoặc SHA-256 lệch'
}
$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me/documents/$($docBL1.id)/file" -Headers (Get-AuthHeader $owner1)
Check 'US2: chủ quán 1 tải lại giấy phép của mình' '200, SHA-256 khớp tệp đã nộp' $r 200 {
    param($x) (Get-FileHash -LiteralPath $x.BodyFile -Algorithm SHA256).Hash -eq (Get-FileHash -LiteralPath $testFiles['SmallPdf'] -Algorithm SHA256).Hash } 'SHA-256 lệch'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest1Id/documents/999999999/file" -Headers (Get-AuthHeader $admin)
Check 'US2: Admin tải giấy không tồn tại' '404 DOCUMENT_NOT_FOUND' $r 404 { param($x) Test-Code $x 'DOCUMENT_NOT_FOUND' } 'code=DOCUMENT_NOT_FOUND'

# Duyệt hồ sơ khi giấy còn PENDING: không đổi gì, không sự kiện
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/approve" -Headers (Get-AuthHeader $admin)
Check 'US2: duyệt hồ sơ khi cả hai giấy còn PENDING' '409 DOCUMENTS_NOT_APPROVED, errors[] nêu loại giấy chưa đạt' $r 409 {
    param($x) (Test-Code $x 'DOCUMENTS_NOT_APPROVED') -and (@($x.Json.errors).Count -ge 1) } 'code=DOCUMENTS_NOT_APPROVED, có errors[]'
$st = Get-RestaurantState $rest1Id
$ev = Get-EventCount $rest1Id
Add-Result "DB: sau duyệt bị chặn, hồ sơ $rest1Id không đổi (trạng thái và version như lúc nộp) và không có sự kiện" "$stSubmitted và 0 sự kiện" "$st và $ev sự kiện" (($st -eq $stSubmitted) -and ($ev -eq '0'))

# Từ chối giấy với lý do sai (không đổi trạng thái giấy)
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/documents/$($docFS1.id)/reject" -Body ([ordered]@{ reason = '' }) -Headers (Get-AuthHeader $admin)
Check 'US2: từ chối giấy với reason trống' '400 VALIDATION_ERROR, lỗi tại reason' $r 400 {
    param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'reason') } 'code=VALIDATION_ERROR, field=reason'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/documents/$($docFS1.id)/reject" -Body ([ordered]@{ reason = ('x' * 501) }) -Headers (Get-AuthHeader $admin)
Check 'US2: từ chối giấy với reason 501 ký tự' '400 VALIDATION_ERROR, lỗi tại reason' $r 400 {
    param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'reason') } 'code=VALIDATION_ERROR, field=reason'
$ds = Get-DbValue "select status from restaurant_documents where id = $($docFS1.id)"
Add-Result "DB: giấy $($docFS1.id) vẫn PENDING sau hai lần từ chối sai" 'PENDING' $ds ($ds -eq 'PENDING')

# Chủ quán 1: duyệt hai giấy rồi duyệt hồ sơ
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/documents/$($docBL1.id)/approve" -Headers (Get-AuthHeader $admin)
Check 'US2: duyệt giấy phép kinh doanh (chủ quán 1)' '200, DocumentView APPROVED, reviewedBy có giá trị' $r 200 {
    param($x) ($x.Json.id -eq $docBL1.id) -and ($x.Json.status -eq 'APPROVED') -and ($null -ne $x.Json.reviewedBy) -and ($null -ne $x.Json.reviewedAt) } 'APPROVED, reviewedBy, reviewedAt'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/documents/$($docFS1.id)/approve" -Headers (Get-AuthHeader $admin)
Check 'US2: duyệt giấy ATTP (chủ quán 1)' '200, DocumentView APPROVED' $r 200 {
    param($x) ($x.Json.id -eq $docFS1.id) -and ($x.Json.status -eq 'APPROVED') } 'APPROVED'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/documents/$($docBL1.id)/approve" -Headers (Get-AuthHeader $admin)
Check 'US2: duyệt lại giấy đã duyệt' '409 ALREADY_PROCESSED' $r 409 { param($x) Test-Code $x 'ALREADY_PROCESSED' } 'code=ALREADY_PROCESSED'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/documents/$($docBL1.id)/reject" -Body ([ordered]@{ reason = 'Da duyet roi' }) -Headers (Get-AuthHeader $admin)
Check 'US2: từ chối giấy đã duyệt' '409 ALREADY_PROCESSED' $r 409 { param($x) Test-Code $x 'ALREADY_PROCESSED' } 'code=ALREADY_PROCESSED'
$ev = Get-EventCount $rest1Id
Add-Result "DB: xử lý giấy không ghi sự kiện (hồ sơ $rest1Id)" '0 sự kiện' $ev ($ev -eq '0')

$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/approve" -Headers (Get-AuthHeader $admin)
Check 'US2: duyệt hồ sơ chủ quán 1 khi cả hai giấy đã APPROVED' '200, APPROVED, reviewedBy có giá trị, reviewNote null, operatingStatus PAUSED' $r 200 {
    param($x) $v = $x.Json
    ($v.id -eq $rest1Id) -and ($v.approvalStatus -eq 'APPROVED') -and ($null -ne $v.reviewedBy) -and ($null -ne $v.reviewedAt) -and ($null -eq $v.reviewNote) `
        -and ($v.operatingStatus -eq 'PAUSED') -and (@($v.documents | Where-Object { $_.status -eq 'APPROVED' }).Count -eq 2) } 'APPROVED, reviewedBy, reviewNote null, PAUSED, hai giấy APPROVED'
$ev = Get-EventCount $rest1Id 'RestaurantApproved'
$evAll = Get-EventCount $rest1Id
Add-Result "DB: hồ sơ $rest1Id có đúng một RestaurantApproved và không sự kiện nào khác" '1 và 1' "$ev và $evAll" (($ev -eq '1') -and ($evAll -eq '1'))
$evRow = Get-DbValue "select status || '|' || topic || '|' || aggregate_type || '|' || (payload->>'restaurantId') || '|' || (payload->>'ownerId') || '|' || (case when payload->>'eventId' = id::text then 'eventId-ok' else 'eventId-sai' end) from outbox_events where aggregate_id = '$rest1Id' and event_type = 'RestaurantApproved'"
$wantRow = "PENDING|restaurant-events|Restaurant|$rest1Id|$($owner1.Id)|eventId-ok"
Add-Result "DB: RestaurantApproved của hồ sơ $rest1Id có status, topic, aggregate_type, payload đúng hợp đồng" $wantRow $evRow ($evRow -eq $wantRow)
$leak = Get-DbValue "select count(*) from outbox_events where aggregate_id = '$rest1Id' and (payload::text like '%0901234567%' or payload::text like '%gpkd%' or payload::text like '%attp%')"
Add-Result 'DB: payload RestaurantApproved không chứa số điện thoại hay tên tệp' '0' $leak ($leak -eq '0')

$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/approve" -Headers (Get-AuthHeader $admin)
Check 'US2: duyệt lại hồ sơ đã duyệt' '409 ALREADY_PROCESSED' $r 409 { param($x) Test-Code $x 'ALREADY_PROCESSED' } 'code=ALREADY_PROCESSED'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest1Id/reject" -Body ([ordered]@{ reason = 'Da duyet roi' }) -Headers (Get-AuthHeader $admin)
Check 'US2: từ chối hồ sơ đã duyệt' '409 ALREADY_PROCESSED' $r 409 { param($x) Test-Code $x 'ALREADY_PROCESSED' } 'code=ALREADY_PROCESSED'
$ev = Get-EventCount $rest1Id
Add-Result "DB: sau các lần duyệt hoặc từ chối bị chặn, hồ sơ $rest1Id vẫn đúng một sự kiện" '1' $ev ($ev -eq '1')
$st = Get-RestaurantState $rest1Id
Add-Result "DB: restaurants của hồ sơ $rest1Id sau khi duyệt" 'APPROVED|PAUSED|' $st ($st -like 'APPROVED|PAUSED|*')

$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers (Get-AuthHeader $owner1)
Check 'US2: chủ quán 1 xem hồ sơ sau khi được duyệt' '200, APPROVED, PAUSED, hai giấy APPROVED' $r 200 {
    param($x) ($x.Json.approvalStatus -eq 'APPROVED') -and ($x.Json.operatingStatus -eq 'PAUSED') -and (@($x.Json.documents | Where-Object { $_.status -eq 'APPROVED' }).Count -eq 2) } 'APPROVED, PAUSED, hai giấy APPROVED'
$q = Find-InQueue $rest1Id
Add-Result "US2: hồ sơ $rest1Id đã duyệt không còn trong hàng chờ" 'không thấy' (Format-QueueResult $q) (($q.Status -eq 200) -and ($null -eq $q.Found))

# Chủ quán 2: từ chối một giấy (hồ sơ vẫn PENDING, không sự kiện) rồi từ chối cả hồ sơ
$reasonDoc = 'Anh mo khong doc duoc'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest2Id/documents/$($docFS2.id)/reject" -Body ([ordered]@{ reason = $reasonDoc }) -Headers (Get-AuthHeader $admin)
Check 'US2: từ chối giấy ATTP hợp lệ (chủ quán 2)' '200, DocumentView REJECTED kèm lý do' $r 200 {
    param($x) ($x.Json.id -eq $docFS2.id) -and ($x.Json.status -eq 'REJECTED') -and ($x.Json.reviewNote -eq $reasonDoc) -and ($null -ne $x.Json.reviewedBy) } 'REJECTED, reviewNote, reviewedBy'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest2Id" -Headers (Get-AuthHeader $admin)
Check 'US2: chi tiết hồ sơ chủ quán 2 sau khi từ chối một giấy' '200, hồ sơ vẫn PENDING, giấy ATTP REJECTED' $r 200 {
    param($x) ($x.Json.approvalStatus -eq 'PENDING') -and (@($x.Json.documents | Where-Object { $_.docType -eq 'FOOD_SAFETY_CERTIFICATE' -and $_.status -eq 'REJECTED' }).Count -eq 1) } 'PENDING, giấy ATTP REJECTED'
$ev = Get-EventCount $rest2Id
Add-Result "DB: từ chối giấy không ghi sự kiện (hồ sơ $rest2Id)" '0 sự kiện' $ev ($ev -eq '0')

$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest2Id/reject" -Body ([ordered]@{ reason = '' }) -Headers (Get-AuthHeader $admin)
Check 'US2: từ chối hồ sơ với reason trống' '400 VALIDATION_ERROR, lỗi tại reason' $r 400 {
    param($x) (Test-Code $x 'VALIDATION_ERROR') -and (Test-FieldError $x 'reason') } 'code=VALIDATION_ERROR, field=reason'
$reasonRest = 'Dia chi khong khop giay phep'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest2Id/reject" -Body ([ordered]@{ reason = $reasonRest }) -Headers (Get-AuthHeader $admin)
Check 'US2: từ chối hồ sơ chủ quán 2 kèm lý do' '200, REJECTED, reviewNote là lý do, reviewedBy có giá trị' $r 200 {
    param($x) ($x.Json.id -eq $rest2Id) -and ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.reviewNote -eq $reasonRest) -and ($null -ne $x.Json.reviewedBy) -and ($null -ne $x.Json.reviewedAt) } 'REJECTED, reviewNote, reviewedBy'
$ev = Get-EventCount $rest2Id 'RestaurantRejected'
$evAll = Get-EventCount $rest2Id
Add-Result "DB: hồ sơ $rest2Id có đúng một RestaurantRejected và không sự kiện nào khác" '1 và 1' "$ev và $evAll" (($ev -eq '1') -and ($evAll -eq '1'))
$evRow = Get-DbValue "select status || '|' || topic || '|' || (payload->>'restaurantId') || '|' || (payload->>'ownerId') || '|' || (payload->>'reason') from outbox_events where aggregate_id = '$rest2Id' and event_type = 'RestaurantRejected'"
$wantRow = "PENDING|restaurant-events|$rest2Id|$($owner2.Id)|$reasonRest"
Add-Result "DB: RestaurantRejected của hồ sơ $rest2Id có payload đúng hợp đồng (kèm reason)" $wantRow $evRow ($evRow -eq $wantRow)

$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest2Id/reject" -Body ([ordered]@{ reason = 'Lan hai' }) -Headers (Get-AuthHeader $admin)
Check 'US2: từ chối lại hồ sơ đã từ chối' '409 ALREADY_PROCESSED' $r 409 { param($x) Test-Code $x 'ALREADY_PROCESSED' } 'code=ALREADY_PROCESSED'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest2Id/approve" -Headers (Get-AuthHeader $admin)
Check 'US2: duyệt hồ sơ đã bị từ chối' '409 ALREADY_PROCESSED' $r 409 { param($x) Test-Code $x 'ALREADY_PROCESSED' } 'code=ALREADY_PROCESSED'
$ev = Get-EventCount $rest2Id
Add-Result "DB: sau các thao tác bị chặn, hồ sơ $rest2Id vẫn đúng một sự kiện" '1' $ev ($ev -eq '1')

$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers (Get-AuthHeader $owner2)
Check 'US2: chủ quán 2 xem hồ sơ sau khi bị từ chối' '200, REJECTED, reviewNote là lý do' $r 200 {
    param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.reviewNote -eq $reasonRest) } 'REJECTED, reviewNote'
$q = Find-InQueue $rest2Id
Add-Result "US2: hồ sơ $rest2Id đã từ chối không còn trong hàng chờ" 'không thấy' (Format-QueueResult $q) (($q.Status -eq 200) -and ($null -eq $q.Found))

# --- Kiểm DB cuối: tên tệp gốc và kho tệp sau toàn bộ các ca, kể cả ca lỗi ---
$sd2 = Test-StoredDocuments $rest2Id @(
    @{ Type = 'BUSINESS_LICENSE'; Status = 'PENDING'; FileName = 'attp.png'; ContentType = 'image/png'; Size = (Get-Item -LiteralPath $testFiles['SmallPng']).Length; Ext = 'png' },
    @{ Type = 'FOOD_SAFETY_CERTIFICATE'; Status = 'REJECTED'; FileName = 'gpkd.pdf'; ContentType = 'application/pdf'; Size = (Get-Item -LiteralPath $testFiles['SmallPdf']).Length; Ext = 'pdf' })
Add-Result "DB: restaurant_documents của hồ sơ $rest2Id (file_url dạng <uuid>.png/.pdf, không chứa tên gốc)" 'hai hàng đúng, giấy ATTP REJECTED' $sd2.Detail $sd2.Ok
$sd1 = Test-StoredDocuments $rest1Id @(
    @{ Type = 'BUSINESS_LICENSE'; Status = 'APPROVED'; FileName = 'gpkd.pdf'; ContentType = 'application/pdf'; Size = (Get-Item -LiteralPath $testFiles['SmallPdf']).Length; Ext = 'pdf' },
    @{ Type = 'FOOD_SAFETY_CERTIFICATE'; Status = 'APPROVED'; FileName = 'attp.png'; ContentType = 'image/png'; Size = (Get-Item -LiteralPath $testFiles['SmallPng']).Length; Ext = 'png' })
Add-Result "DB: restaurant_documents của hồ sơ $rest1Id sau khi duyệt (file_url không đổi, không chứa tên gốc)" 'hai hàng APPROVED đúng' $sd1.Detail $sd1.Ok
if ($null -ne $script:docsDir) {
    $orphans = Get-OrphanFiles
    if ($null -eq $orphans) {
        Add-Result 'Kho tệp sau toàn bộ US1 và US2: không có tệp mồ côi hay .part mới' '0 tệp' 'không đọc được DB' $false
    } else {
        Add-Result 'Kho tệp sau toàn bộ US1 và US2: không có tệp mồ côi hay .part mới (mọi tệp mới đều là file_url của hồ sơ trong lượt này)' '0 tệp' "$(@($orphans).Count) tệp: $(@($orphans) -join ', ')" (@($orphans).Count -eq 0)
    }
} else {
    Add-Skipped 'Kho tệp sau toàn bộ US1 và US2: không có tệp mồ côi hay .part mới' '0 tệp' $script:docsDirWhy
}

# ---------------------------------------------------------------------------------------------------------------
Section 'Số đo giờ (SC-001, SC-010) và đếm lời gọi (SC-002) – hồ sơ của chủ quán 3'
# ---------------------------------------------------------------------------------------------------------------
# Điều kiện đo (ghi vào bảng kết quả và -MarkdownOut): máy phát triển, PostgreSQL và Redis cục bộ; các service đã làm nóng
# (đã nhận thành công các lần nộp hợp lệ của chủ quán 1 và 2 ở US1, và một lần GET /cuisine-types làm nóng cho SC-010);
# mỗi phép đo chạy MỘT lần; lời gọi trong phép đo dùng -PauseMs 0 để Start-Sleep không cộng vào số đo. Vượt ngưỡng thì
# kịch bản không đạt, ghi số đo thật, không nâng ngưỡng.
$measureConditions = 'máy phát triển, PostgreSQL và Redis cục bộ, service đã làm nóng, đo một lần'
$sc001Limit = 5000
$sc010Limit = 1000

# --- SC-001: chủ quán 3 nộp hồ sơ với hai tệp PDF 5 MiB (chưa từng có giấy; không làm nóng riêng cho chủ quán 3) ---
$name3 = "Quan Smoke4 $sfx C"
$fields3 = New-ValidFields $name3 '0912 345 678' ([string[]]@('4'))
$files3 = [ordered]@{
    businessLicense       = @{ Path = $testFiles['TimingPdfA']; Type = 'application/pdf' }
    foodSafetyCertificate = @{ Path = $testFiles['TimingPdfB']; Type = 'application/pdf' }
}
$t1 = Measure-Ms { Invoke-Multipart -Url "$rsGw/restaurants/me" -Fields $fields3 -Files $files3 -Headers (Get-AuthHeader $owner3) -PauseMs 0 }
$resp3 = $t1.Result
$ms1 = [math]::Round($t1.Ms)
$curlMs1 = [math]::Round($resp3.Seconds * 1000)
$payloadOk1 = ($resp3.Status -eq 201) -and ($resp3.Json.approvalStatus -eq 'PENDING') -and ($resp3.Json.ownerId -eq $owner3.Id) -and (@($resp3.Json.documents).Count -eq 2)
$detail1 = "mã $($resp3.Status); Measure-Command $ms1 ms; curl time_total $curlMs1 ms; ngưỡng dưới $sc001Limit ms"
if ($resp3.Error) { $detail1 += "; $($resp3.Error)" }
if ($resp3.Status -ne 201) { $detail1 += "; thân: $($resp3.Text)" }
$measures.Add("SC-001 chủ quán 3 nộp hồ sơ với hai tệp PDF 5 MiB (curl.exe -F, qua Gateway): Measure-Command $ms1 ms, curl time_total $curlMs1 ms; ngưỡng dưới $sc001Limit ms; điều kiện đo: $measureConditions")
Add-Result 'SC-001 nộp hồ sơ hai tệp PDF 5 MiB (chủ quán 3) dưới 5 giây' "201 và dưới $sc001Limit ms" $detail1 ($payloadOk1 -and ($t1.Ms -lt $sc001Limit))
$rest3Id = $null
if ($resp3.Status -eq 201) {
    $rest3Id = [long]$resp3.Json.id
    $myIds.Add($rest3Id)
    $docBL3 = @($resp3.Json.documents | Where-Object { $_.docType -eq 'BUSINESS_LICENSE' })[0]
    $docFS3 = @($resp3.Json.documents | Where-Object { $_.docType -eq 'FOOD_SAFETY_CERTIFICATE' })[0]
}

# --- SC-010: GET /cuisine-types không token, một lần làm nóng (bỏ kết quả) rồi đo một lần ---
$null = Invoke-Api -Method GET -Url "$rsGw/cuisine-types"
$t2 = Measure-Ms { Invoke-Api -Method GET -Url "$rsGw/cuisine-types" -PauseMs 0 }
$resp10 = $t2.Result
$ms2 = [math]::Round($t2.Ms)
$curlMs2 = [math]::Round($resp10.Seconds * 1000)
$detail2 = "mã $($resp10.Status); $(@($resp10.Json).Count) phần tử; Measure-Command $ms2 ms; curl time_total $curlMs2 ms; ngưỡng dưới $sc010Limit ms"
if ($resp10.Error) { $detail2 += "; $($resp10.Error)" }
$measures.Add("SC-010 GET /cuisine-types không token (qua Gateway): Measure-Command $ms2 ms, curl time_total $curlMs2 ms; ngưỡng dưới $sc010Limit ms; điều kiện đo: $measureConditions (một lần làm nóng trước, bỏ kết quả)")
Add-Result 'SC-010 GET /cuisine-types (12 phần tử) dưới 1 giây' "200, 12 phần tử, dưới $sc010Limit ms" $detail2 (($resp10.Status -eq 200) -and (@($resp10.Json).Count -eq 12) -and ($t2.Ms -lt $sc010Limit))

# --- SC-002: một lượt Admin trên hồ sơ của chủ quán 3, đúng 7 lời gọi curl.exe ---
# Thứ tự: hàng chờ (một trang), chi tiết, tải hai tệp, duyệt hai giấy, duyệt hồ sơ. Kiểm DB sau lượt, không bằng lời gọi thứ tám.
if ($null -eq $rest3Id) {
    Add-Result 'SC-002 lượt Admin 7 lời gọi trên hồ sơ chủ quán 3' '7 lời gọi, quán APPROVED' 'không chạy được vì hồ sơ chủ quán 3 chưa nộp được (SC-001)' $false
} else {
    Reset-CurlCount
    $adminAuth = Get-AuthHeader $admin
    $page = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/pending?page=0&size=100" -Headers $adminAuth
    $inPage = $null
    if ($page.Status -eq 200) { $inPage = @($page.Json.content | Where-Object { $_.id -eq $rest3Id })[0] }
    if ($null -eq $inPage) {
        $why = "hồ sơ $rest3Id không thấy ở trang đầu của hàng chờ (mã $($page.Status), $($page.Json.totalElements) phần tử); không gọi thêm"
        Add-Result 'SC-002 lời gọi 1/7: hàng chờ (một trang) có hồ sơ chủ quán 3' 'thấy hồ sơ ở trang đầu' $why $false
    } else {
        Add-Result 'SC-002 lời gọi 1/7: hàng chờ (một trang) có hồ sơ chủ quán 3' 'thấy hồ sơ ở trang đầu' "thấy; pending=$($inPage.documentCounts.pending)" ($inPage.documentCounts.pending -eq 2)
        $detail = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest3Id" -Headers $adminAuth
        Check 'SC-002 lời gọi 2/7: chi tiết hồ sơ chủ quán 3' '200, PENDING, hai giấy' $detail 200 {
            param($x) ($x.Json.id -eq $rest3Id) -and ($x.Json.approvalStatus -eq 'PENDING') -and (@($x.Json.documents).Count -eq 2) } 'id, PENDING, hai giấy'
        $dl3 = @(
            @{ Doc = $docBL3; Src = $testFiles['TimingPdfA']; N = 3 },
            @{ Doc = $docFS3; Src = $testFiles['TimingPdfB']; N = 4 })
        foreach ($d in $dl3) {
            $g = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest3Id/documents/$($d.Doc.id)/file" -Headers $adminAuth
            Check "SC-002 lời gọi $($d.N)/7: tải tệp giấy $($d.Doc.docType) (5 MiB)" '200, SHA-256 khớp tệp 5 MiB đã nộp' $g 200 {
                param($x) (Get-FileHash -LiteralPath $x.BodyFile -Algorithm SHA256).Hash -eq (Get-FileHash -LiteralPath $d.Src -Algorithm SHA256).Hash } 'SHA-256 lệch'
        }
        $n = 5
        foreach ($d in @($docBL3, $docFS3)) {
            $a = Invoke-Api -Url "$rsGw/admin/restaurants/$rest3Id/documents/$($d.id)/approve" -Headers $adminAuth
            Check "SC-002 lời gọi $n/7: duyệt giấy $($d.docType)" '200, APPROVED' $a 200 { param($x) $x.Json.status -eq 'APPROVED' } 'status=APPROVED'
            $n++
        }
        $ap = Invoke-Api -Url "$rsGw/admin/restaurants/$rest3Id/approve" -Headers $adminAuth
        Check 'SC-002 lời gọi 7/7: duyệt hồ sơ chủ quán 3' '200, APPROVED' $ap 200 { param($x) $x.Json.approvalStatus -eq 'APPROVED' } 'approvalStatus=APPROVED'
    }
    $calls = Get-CurlCount
    $st3 = Get-RestaurantState $rest3Id
    $ev3 = Get-EventCount $rest3Id 'RestaurantApproved'
    $evAll3 = Get-EventCount $rest3Id
    $measures.Add("SC-002 lượt Admin trên hồ sơ chủ quán 3: $calls lời gọi curl.exe (mong đợi 7: hàng chờ, chi tiết, hai lần tải, hai lần duyệt giấy, duyệt hồ sơ); trạng thái cuối trong DB: $st3")
    Add-Result 'SC-002 số lời gọi curl.exe của lượt Admin' '7' "$calls" ($calls -eq 7)
    Add-Result "SC-002 hồ sơ $rest3Id cuối lượt ở trạng thái APPROVED (kiểm DB, không bằng lời gọi thứ tám)" 'APPROVED|PAUSED|<version>' $st3 ($st3 -like 'APPROVED|PAUSED|*')
    Add-Result "DB: hồ sơ $rest3Id có đúng một RestaurantApproved và không sự kiện nào khác" '1 và 1' "$ev3 và $evAll3" (($ev3 -eq '1') -and ($evAll3 -eq '1'))
    $leak3 = Get-DbValue "select count(*) from outbox_events where aggregate_id = '$rest3Id' and (payload::text like '%0912345678%' or payload::text like '%5mib%' or payload::text like '%gpkd%' or payload::text like '%attp%')"
    Add-Result 'DB: payload RestaurantApproved của chủ quán 3 không chứa số điện thoại hay tên tệp' '0' $leak3 ($leak3 -eq '0')
    $sd3 = Test-StoredDocuments $rest3Id @(
        @{ Type = 'BUSINESS_LICENSE'; Status = 'APPROVED'; FileName = 'gpkd-5mib.pdf'; ContentType = 'application/pdf'; Size = (Get-Item -LiteralPath $testFiles['TimingPdfA']).Length; Ext = 'pdf' },
        @{ Type = 'FOOD_SAFETY_CERTIFICATE'; Status = 'APPROVED'; FileName = 'attp-5mib.pdf'; ContentType = 'application/pdf'; Size = (Get-Item -LiteralPath $testFiles['TimingPdfB']).Length; Ext = 'pdf' })
    Add-Result "DB: restaurant_documents của hồ sơ $rest3Id (file_url dạng <uuid>.pdf, không chứa tên gốc)" 'hai hàng APPROVED đúng cỡ 5 MiB' $sd3.Detail $sd3.Ok
}
if ($null -ne $script:docsDir) {
    $orphans = Get-OrphanFiles
    if ($null -eq $orphans) {
        Add-Result 'Kho tệp sau phần đo giờ: không có tệp mồ côi hay .part mới' '0 tệp' 'không đọc được DB' $false
    } else {
        Add-Result 'Kho tệp sau phần đo giờ: không có tệp mồ côi hay .part mới' '0 tệp' "$(@($orphans).Count) tệp: $(@($orphans) -join ', ')" (@($orphans).Count -eq 0)
    }
} else {
    Add-Skipped 'Kho tệp sau phần đo giờ: không có tệp mồ côi hay .part mới' '0 tệp' $script:docsDirWhy
}

# ---------------------------------------------------------------------------------------------------------------
Section 'US3 – Sửa và gửi lại hồ sơ bị từ chối (ba vòng), STALE_VERSION, RESTAURANT_LOCKED, DOCUMENT_LOCKED'
# ---------------------------------------------------------------------------------------------------------------
# Chủ quán 4 là tài khoản MỚI chỉ dành cho US3: chủ quán 1 (APPROVED), 2 (REJECTED) và 3 (APPROVED) đã dùng cho các kịch bản
# và số đo trước, không đổi trạng thái của họ. Hồ sơ của chủ quán 4 kết thúc ở APPROVED (đã xử lý) nên không để hồ sơ chờ.
$owner4 = New-TestAccount 'merchant' 'MERCHANT' 'chu quan 4 (US3)' "smoke4$sfx.o4@example.com"
if (-not $owner4.Ok) { throw 'Chủ quán 4 không có token: dừng US3.' }
# Khối try riêng cho nhánh US3: lần đọc hồ sơ hỏng (Get-MeVersion, Get-MeChecked) đã ghi MỘT kịch bản không đạt rồi ném dấu hiệu
# dừng nhánh; bắt ở cuối nhánh để phần còn lại của script vẫn chạy.
try {
$name4 = "Quan Smoke4 $sfx D"
$r4 = Submit-Restaurant $owner4 (New-ValidFields $name4 '0933 111 222' ([string[]]@('5', '6'))) (New-ValidFiles)
Check 'US3: chủ quán 4 nộp hồ sơ hợp lệ (loại hình 5 rồi 6)' '201, PENDING, ownerId đúng' $r4 201 {
    param($x) ($x.Json.approvalStatus -eq 'PENDING') -and ($x.Json.ownerId -eq $owner4.Id) } 'PENDING, ownerId'
if ($r4.Status -ne 201) { throw 'Chủ quán 4 nộp hồ sơ không thành công: dừng US3.' }
$rest4Id = [long]$r4.Json.id
$myIds.Add($rest4Id)

# --- Hồ sơ PENDING bị khóa hoàn toàn (FR-025): sửa, tải giấy → RESTAURANT_LOCKED; gửi lại → RESTAURANT_STATE_INVALID ---
$snap = Get-RestSnapshot $rest4Id
$verSub = Get-MeVersion $r4 'US3 nộp hồ sơ' 201
$r = Update-Restaurant $owner4 $verSub "$name4 sua khi cho" @(6, 5)
Confirm-Versioned 'US3 khóa: PUT /restaurants/me khi hồ sơ PENDING' '409 RESTAURANT_LOCKED' $r 409 $verSub $rest4Id { param($x) Test-Code $x 'RESTAURANT_LOCKED' } 'code=RESTAURANT_LOCKED'
Test-Unchanged 'PUT khi PENDING' $rest4Id $snap
$r = Send-Document $owner4 'BUSINESS_LICENSE' $testFiles['SmallPdf'] 'application/pdf'
Check 'US3 khóa: tải giấy khi hồ sơ PENDING' '409 RESTAURANT_LOCKED' $r 409 { param($x) Test-Code $x 'RESTAURANT_LOCKED' } 'code=RESTAURANT_LOCKED'
Test-Unchanged 'tải giấy khi PENDING' $rest4Id $snap
$r = Send-Resubmit $owner4 $verSub
Confirm-Versioned 'US3 khóa: gửi lại khi hồ sơ PENDING (hợp đồng mục 5 và quickstart US3)' '409 RESTAURANT_STATE_INVALID' $r 409 $verSub $rest4Id { param($x) Test-Code $x 'RESTAURANT_STATE_INVALID' } 'code=RESTAURANT_STATE_INVALID'
Test-Unchanged 'gửi lại khi PENDING' $rest4Id $snap

# --- Vòng 1: Admin duyệt giấy ATTP, từ chối giấy phép, từ chối hồ sơ ---
$me = Get-MeChecked $owner4 'US3'
$bl = Get-DocOf $me.Json 'BUSINESS_LICENSE'
$fs = Get-DocOf $me.Json 'FOOD_SAFETY_CERTIFICATE'
Invoke-AdminDoc 'US3 vòng 1' $rest4Id $fs 'approve'
Invoke-AdminDoc 'US3 vòng 1' $rest4Id $bl 'reject' 'Giay phep mo khong doc duoc (vong 1)'
Invoke-AdminReject 'vòng 1' $owner4 $rest4Id 'Dia chi khong khop (vong 1)' 1
$me = Get-MeChecked $owner4 'US3'
Check 'US3 vòng 1: mỗi giấy hiện đúng trạng thái và ghi chú' '200, giấy phép REJECTED kèm ghi chú, giấy ATTP APPROVED' $me 200 {
    param($x) $b = Get-DocOf $x.Json 'BUSINESS_LICENSE'; $f = Get-DocOf $x.Json 'FOOD_SAFETY_CERTIFICATE'
    ($b.status -eq 'REJECTED') -and ($b.reviewNote -eq 'Giay phep mo khong doc duoc (vong 1)') -and ($f.status -eq 'APPROVED') -and (@($x.Json.documents).Count -eq 2) } 'BL REJECTED + ghi chú, FSC APPROVED'

# gửi lại bị chặn vì giấy phép còn REJECTED (FR-019)
$snap = Get-RestSnapshot $rest4Id
$verCur = Get-MeVersion $me 'US3'
$r = Send-Resubmit $owner4 $verCur
Confirm-Versioned 'US3 vòng 1: gửi lại khi giấy phép còn REJECTED' '409 DOCUMENTS_REJECTED, errors[] nêu BUSINESS_LICENSE' $r 409 $verCur $rest4Id {
    param($x) (Test-Code $x 'DOCUMENTS_REJECTED') -and (Test-FieldError $x 'BUSINESS_LICENSE') } 'code=DOCUMENTS_REJECTED, field=BUSINESS_LICENSE'
Test-Unchanged 'gửi lại khi giấy REJECTED' $rest4Id $snap
# service kiểm version TRƯỚC giấy tờ: version lệch trong lúc giấy phép còn REJECTED phải ra STALE_VERSION, không phải DOCUMENTS_REJECTED
$verSkew = $verCur - 1
$r = Send-Resubmit $owner4 $verSkew
Confirm-Versioned 'US3 vòng 1: gửi lại với version lệch khi giấy phép còn REJECTED' '409 STALE_VERSION (không phải DOCUMENTS_REJECTED)' $r 409 $verSkew $rest4Id {
    param($x) Test-Code $x 'STALE_VERSION' } 'code=STALE_VERSION (kiểm version trước giấy tờ)'
Test-Unchanged 'gửi lại với version lệch khi giấy REJECTED' $rest4Id $snap
# giấy ATTP đã APPROVED bị khóa khi hồ sơ REJECTED
$r = Send-Document $owner4 'FOOD_SAFETY_CERTIFICATE' $testFiles['SmallPng'] 'image/png'
Check 'US3 vòng 1: thay giấy ATTP đã APPROVED khi hồ sơ REJECTED' '409 DOCUMENT_LOCKED' $r 409 { param($x) Test-Code $x 'DOCUMENT_LOCKED' } 'code=DOCUMENT_LOCKED'
Test-Unchanged 'thay giấy đã APPROVED' $rest4Id $snap

# sửa thông tin và đổi thứ tự loại hình (6 rồi 5); version tăng đúng 1
$verStale = Get-MeVersion $me 'US3'
$r = Update-Restaurant $owner4 $verStale "$name4 sua 1" @(6, 5)
Confirm-Versioned 'US3 vòng 1: sửa thông tin và đổi thứ tự loại hình (6 rồi 5)' '200, vẫn REJECTED, version tăng 1, loại hình [6 position 1, 5 position 2]' $r 200 $verStale $rest4Id {
    param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.name -eq "$name4 sua 1") -and ($x.Json.version -eq ($verStale + 1)) `
        -and ($x.Json.cuisines[0].id -eq 6) -and ($x.Json.cuisines[0].position -eq 1) -and ($x.Json.cuisines[1].id -eq 5) -and ($x.Json.cuisines[1].position -eq 2) } 'REJECTED, tên mới, version +1, thứ tự loại hình'
$co = Get-CuisineOrder $rest4Id
Add-Result "DB: restaurant_cuisines của hồ sơ $rest4Id theo position" '6,5' $co ($co -eq '6,5')

# STALE_VERSION: PUT với version cũ (hai tab); không đổi gì
$snap = Get-RestSnapshot $rest4Id
$r = Update-Restaurant $owner4 $verStale "$name4 tab cu" @(5, 6)
Confirm-Versioned 'US3 STALE_VERSION: PUT với version cũ' '409 STALE_VERSION' $r 409 $verStale $rest4Id { param($x) Test-Code $x 'STALE_VERSION' } 'code=STALE_VERSION'
Test-Unchanged 'PUT với version cũ' $rest4Id $snap

# thay giấy phép REJECTED: giấy mới PENDING, giấy cũ SUPERSEDED nhưng tệp cũ vẫn nằm trong kho
$oldUrl = Get-DbValue "select file_url from restaurant_documents where restaurant_id = $rest4Id and doc_type = 'BUSINESS_LICENSE' and status = 'REJECTED'"
$r = Send-Document $owner4 'BUSINESS_LICENSE' $testFiles['SmallPdf'] 'application/pdf'
Check 'US3 vòng 1: thay giấy phép REJECTED bằng tệp mới' '201, DocumentView PENDING loại BUSINESS_LICENSE' $r 201 {
    param($x) ($x.Json.status -eq 'PENDING') -and ($x.Json.docType -eq 'BUSINESS_LICENSE') } 'PENDING, BUSINESS_LICENSE'
$sum = Get-DocSummary $rest4Id 'BUSINESS_LICENSE'
Add-Result "DB: giấy phép của hồ sơ $rest4Id sau khi thay (giấy cũ SUPERSEDED, giấy mới PENDING)" 'PENDING:1,SUPERSEDED:1' $sum ($sum -eq 'PENDING:1,SUPERSEDED:1')
if ($null -ne $script:docsDir) {
    $oldKept = Test-Path -LiteralPath (Join-Path $script:docsDir $oldUrl)
    Add-Result 'US3 vòng 1: tệp của giấy cũ vẫn nằm trong kho sau khi bị thay' 'còn tệp' "còn tệp: $oldKept" $oldKept
} else {
    Add-Skipped 'US3 vòng 1: tệp của giấy cũ vẫn nằm trong kho sau khi bị thay' 'còn tệp' $script:docsDirWhy
}
$me = Get-MeChecked $owner4 'US3'
Check 'US3 vòng 1: chủ quán không còn thấy giấy SUPERSEDED' '200, đúng hai giấy hiển thị, giấy phép PENDING' $me 200 {
    param($x) (@($x.Json.documents).Count -eq 2) -and ((Get-DocOf $x.Json 'BUSINESS_LICENSE').status -eq 'PENDING') } 'hai giấy, BL PENDING'

# STALE_VERSION ở gửi lại: version cũ sau khi PUT đã tăng; không đổi gì
$snap = Get-RestSnapshot $rest4Id
$r = Send-Resubmit $owner4 $verStale
Confirm-Versioned 'US3 STALE_VERSION: gửi lại với version cũ' '409 STALE_VERSION' $r 409 $verStale $rest4Id { param($x) Test-Code $x 'STALE_VERSION' } 'code=STALE_VERSION'
Test-Unchanged 'gửi lại với version cũ' $rest4Id $snap

Invoke-OwnerResubmit 'vòng 1' $owner4 $rest4Id

# hồ sơ lại PENDING: khóa lại hoàn toàn
$me = Get-MeChecked $owner4 'US3'
$snap = Get-RestSnapshot $rest4Id
$verLk = Get-MeVersion $me 'US3'
$r = Update-Restaurant $owner4 $verLk "$name4 sua khi cho lan 2" @(5, 6)
Confirm-Versioned 'US3 khóa: PUT sau khi gửi lại (hồ sơ PENDING)' '409 RESTAURANT_LOCKED' $r 409 $verLk $rest4Id { param($x) Test-Code $x 'RESTAURANT_LOCKED' } 'code=RESTAURANT_LOCKED'
$r = Send-Document $owner4 'BUSINESS_LICENSE' $testFiles['SmallPng'] 'image/png'
Check 'US3 khóa: tải giấy sau khi gửi lại (hồ sơ PENDING)' '409 RESTAURANT_LOCKED' $r 409 { param($x) Test-Code $x 'RESTAURANT_LOCKED' } 'code=RESTAURANT_LOCKED'
Test-Unchanged 'khóa sau khi gửi lại' $rest4Id $snap

# --- Vòng 2: Admin từ chối hồ sơ (giấy phép PENDING, giấy ATTP APPROVED); chủ quán sửa, thay giấy PENDING, gửi lại ---
Invoke-AdminReject 'vòng 2' $owner4 $rest4Id 'Dia chi khong khop (vong 2)' 2
$me = Get-MeChecked $owner4 'US3'
$verOld = Get-MeVersion $me 'US3'
$r = Update-Restaurant $owner4 $verOld "$name4 sua 2" @(7, 5)
Confirm-Versioned 'US3 vòng 2: sửa thông tin và loại hình (7 rồi 5)' '200, vẫn REJECTED, version tăng 1, loại hình [7, 5]' $r 200 $verOld $rest4Id {
    param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.name -eq "$name4 sua 2") -and ($x.Json.version -eq ($verOld + 1)) `
        -and ($x.Json.cuisines[0].id -eq 7) -and ($x.Json.cuisines[1].id -eq 5) } 'REJECTED, tên mới, version +1, loại hình [7, 5]'
$co = Get-CuisineOrder $rest4Id
Add-Result "DB: restaurant_cuisines của hồ sơ $rest4Id theo position (vòng 2)" '7,5' $co ($co -eq '7,5')
$r = Send-Document $owner4 'BUSINESS_LICENSE' $testFiles['SmallPng'] 'image/png'
Check 'US3 vòng 2: thay giấy phép đang PENDING bằng tệp PNG mới (hồ sơ REJECTED)' '201, PENDING' $r 201 {
    param($x) ($x.Json.status -eq 'PENDING') -and ($x.Json.contentType -eq 'image/png') } 'PENDING, image/png'
$sum = Get-DocSummary $rest4Id 'BUSINESS_LICENSE'
Add-Result "DB: giấy phép của hồ sơ $rest4Id sau vòng 2 (hai giấy cũ SUPERSEDED, giấy mới PENDING)" 'PENDING:1,SUPERSEDED:2' $sum ($sum -eq 'PENDING:1,SUPERSEDED:2')
Invoke-OwnerResubmit 'vòng 2' $owner4 $rest4Id

# --- Vòng 3: Admin từ chối giấy phép rồi từ chối hồ sơ; chủ quán thay giấy, sửa, gửi lại ---
$me = Get-MeChecked $owner4 'US3'
$bl = Get-DocOf $me.Json 'BUSINESS_LICENSE'
Invoke-AdminDoc 'US3 vòng 3' $rest4Id $bl 'reject' 'Anh giay phep bi mo (vong 3)'
Invoke-AdminReject 'vòng 3' $owner4 $rest4Id 'Dia chi khong khop (vong 3)' 3
$me = Get-MeChecked $owner4 'US3'
$snap = Get-RestSnapshot $rest4Id
$verCur = Get-MeVersion $me 'US3'
$r = Send-Resubmit $owner4 $verCur
Confirm-Versioned 'US3 vòng 3: gửi lại khi giấy phép còn REJECTED' '409 DOCUMENTS_REJECTED, errors[] nêu BUSINESS_LICENSE' $r 409 $verCur $rest4Id {
    param($x) (Test-Code $x 'DOCUMENTS_REJECTED') -and (Test-FieldError $x 'BUSINESS_LICENSE') } 'code=DOCUMENTS_REJECTED, field=BUSINESS_LICENSE'
Test-Unchanged 'vòng 3: gửi lại khi giấy REJECTED' $rest4Id $snap
$verOld = Get-MeVersion $me 'US3'
$r = Update-Restaurant $owner4 $verOld "$name4 sua 3" @(5, 6)
Confirm-Versioned 'US3 vòng 3: sửa thông tin và loại hình (5 rồi 6)' '200, vẫn REJECTED, version tăng 1' $r 200 $verOld $rest4Id {
    param($x) ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.name -eq "$name4 sua 3") -and ($x.Json.version -eq ($verOld + 1)) } 'REJECTED, tên mới, version +1'
$r = Send-Document $owner4 'BUSINESS_LICENSE' $testFiles['SmallPdf'] 'application/pdf'
Check 'US3 vòng 3: thay giấy phép REJECTED bằng tệp mới' '201, PENDING' $r 201 { param($x) $x.Json.status -eq 'PENDING' } 'PENDING'
$sum = Get-DocSummary $rest4Id 'BUSINESS_LICENSE'
Add-Result "DB: giấy phép của hồ sơ $rest4Id sau vòng 3 (ba giấy cũ SUPERSEDED, giấy mới PENDING)" 'PENDING:1,SUPERSEDED:3' $sum ($sum -eq 'PENDING:1,SUPERSEDED:3')
Invoke-OwnerResubmit 'vòng 3' $owner4 $rest4Id

# --- Kết thúc: Admin duyệt giấy phép rồi duyệt hồ sơ (hồ sơ thử ở trạng thái đã xử lý) ---
$me = Get-MeChecked $owner4 'US3'
$bl = Get-DocOf $me.Json 'BUSINESS_LICENSE'
Invoke-AdminDoc 'US3 kết thúc' $rest4Id $bl 'approve'
$r = Invoke-Api -Url "$rsGw/admin/restaurants/$rest4Id/approve" -Headers (Get-AuthHeader $admin)
Check 'US3 kết thúc: Admin duyệt hồ sơ chủ quán 4 sau ba vòng' '200, APPROVED' $r 200 { param($x) $x.Json.approvalStatus -eq 'APPROVED' } 'approvalStatus=APPROVED'
$evR = Get-EventCount $rest4Id 'RestaurantRejected'
$evA = Get-EventCount $rest4Id 'RestaurantApproved'
$evAll = Get-EventCount $rest4Id
Add-Result "DB: hồ sơ $rest4Id có 3 RestaurantRejected, 1 RestaurantApproved, tổng 4 sự kiện" '3, 1, 4' "$evR, $evA, $evAll" (($evR -eq '3') -and ($evA -eq '1') -and ($evAll -eq '4'))
$q = Find-InQueue $rest4Id
Add-Result "US3: hồ sơ $rest4Id đã duyệt không còn trong hàng chờ" 'không thấy' (Format-QueueResult $q) (($q.Status -eq 200) -and ($null -eq $q.Found))
$leak4 = Get-DbValue "select count(*) from restaurant_documents where restaurant_id = $rest4Id and (file_url like '%gpkd%' or file_url like '%attp%' or position('/' in file_url) > 0 or position(chr(92) in file_url) > 0)"
Add-Result "DB: file_url của mọi giấy hồ sơ $rest4Id (kể cả SUPERSEDED) không chứa tên gốc hay dấu phân cách" '0' $leak4 ($leak4 -eq '0')
Test-NoOrphanFiles 'sau toàn bộ US3'
} catch {
    if ($_.Exception.Message -ne $script:AbortBranch) { throw }
    Write-Host '  nhánh US3 dừng vì lần đọc hồ sơ không hợp lệ (đã ghi kịch bản không đạt ở trên)' -ForegroundColor Red
}

# ---------------------------------------------------------------------------------------------------------------
Section 'US4 – Quán đã duyệt: sửa thông tin, phí giao, bật hoặc tạm ngưng nhận đơn'
# ---------------------------------------------------------------------------------------------------------------
# Tài khoản dùng: chủ quán 1 (APPROVED, PAUSED sau US2) cho sửa thông tin, phí giao, nhận đơn, STALE_VERSION; kết thúc ở OPEN để làm
# quán OPEN của US5. Chủ quán 2 (REJECTED) cho ca quán chưa duyệt. Không tạo tài khoản mới.
try {
$me = Get-MeChecked $owner1 'US4'
$ver = Get-MeVersion $me 'US4'
$name1b = "$name1 sua"
$ev1Start = Get-EventCount $rest1Id
$r = Update-Restaurant $owner1 $ver $name1b @(1, 3) -Street '99 Le Loi' -DeliveryFee 15000
Confirm-Versioned 'US4: quán đã duyệt sửa tên, địa chỉ, phí giao 15000 và loại hình (1 rồi 3)' '200, vẫn APPROVED, operatingStatus không đổi, version +1, phí giao 15000, loại hình [1, 3]' $r 200 $ver $rest1Id {
    param($x) ($x.Json.approvalStatus -eq 'APPROVED') -and ($x.Json.operatingStatus -eq 'PAUSED') -and ($x.Json.version -eq ($ver + 1)) `
        -and ($x.Json.name -eq $name1b) -and ($x.Json.street -eq '99 Le Loi') -and ($x.Json.deliveryFee -eq 15000) `
        -and ($x.Json.cuisines[0].id -eq 1) -and ($x.Json.cuisines[0].position -eq 1) -and ($x.Json.cuisines[1].id -eq 3) -and ($x.Json.cuisines[1].position -eq 2) } 'APPROVED, PAUSED, version +1, tên, địa chỉ, phí giao, loại hình'
$row = Get-DbValue "select approval_status || '|' || operating_status || '|' || delivery_fee || '|' || street || '|' || name from restaurants where id = $rest1Id"
$wantRow = "APPROVED|PAUSED|15000|99 Le Loi|$name1b"
Add-Result "DB: hồ sơ $rest1Id sau khi quán đã duyệt sửa thông tin (hiệu lực ngay)" $wantRow $row ($row -eq $wantRow)
$co = Get-CuisineOrder $rest1Id
Add-Result "DB: restaurant_cuisines của hồ sơ $rest1Id theo position" '1,3' $co ($co -eq '1,3')
$evNow = Get-EventCount $rest1Id
Add-Result "DB: sửa thông tin quán đã duyệt không ghi sự kiện mới (hồ sơ $rest1Id)" "$ev1Start sự kiện" "$evNow sự kiện" ($evNow -eq $ev1Start)
$q = Find-InQueue $rest1Id
Add-Result "US4: hồ sơ $rest1Id sau khi sửa không vào hàng chờ" 'không thấy' (Format-QueueResult $q) (($q.Status -eq 200) -and ($null -eq $q.Found))

# phí giao: biên hợp lệ và không hợp lệ
Test-FeeCase 'biên 0' $owner1 $rest1Id $name1b 0 $true
Test-FeeCase 'biên 1000000' $owner1 $rest1Id $name1b 1000000 $true
Test-FeeCase '1000001' $owner1 $rest1Id $name1b 1000001 $false
Test-FeeCase '-1' $owner1 $rest1Id $name1b (-1) $false
Test-FeeCase '1.5' $owner1 $rest1Id $name1b 1.5 $false
Test-FeeCase 'chuỗi abc' $owner1 $rest1Id $name1b 'abc' $false
# vắng deliveryFee thì giữ nguyên giá trị đang có (FR-022)
$me = Get-MeChecked $owner1 'US4'
$ver = Get-MeVersion $me 'US4 vắng phí giao'
$r = Update-Restaurant $owner1 $ver $name1b @(1, 3) -Street '99 Le Loi'
Confirm-Versioned 'US4 phí giao: PUT không gửi deliveryFee giữ nguyên phí đang có' '200, deliveryFee vẫn 1000000, version +1' $r 200 $ver $rest1Id {
    param($x) ($x.Json.deliveryFee -eq 1000000) -and ($x.Json.version -eq ($ver + 1)) } 'deliveryFee=1000000, version +1'

# nhận đơn: STALE_VERSION do đổi trạng thái nhận đơn làm tăng version; tab cũ gửi PUT sau đó phải bị từ chối
$me = Get-MeChecked $owner1 'US4'
$verTab = Get-MeVersion $me 'US4 tab cũ'
Test-OperatingStatus 'PAUSED sang OPEN' $owner1 $rest1Id 'OPEN' 1
$snap = Get-RestSnapshot $rest1Id
$r = Update-Restaurant $owner1 $verTab $name1b @(1, 3) -Street '99 Le Loi'
Confirm-Versioned 'US4 STALE_VERSION: tab cũ gửi PUT thông tin sau khi bật nhận đơn (hệ quả đã biết, version đã tăng)' '409 STALE_VERSION' $r 409 $verTab $rest1Id {
    param($x) Test-Code $x 'STALE_VERSION' } 'code=STALE_VERSION'
Test-Unchanged 'tab cũ sau khi bật nhận đơn' $rest1Id $snap
Test-OperatingStatus 'lặp lại OPEN (giữ nguyên, version không đổi)' $owner1 $rest1Id 'OPEN' 0
Test-OperatingStatus 'OPEN sang PAUSED' $owner1 $rest1Id 'PAUSED' 1
Test-OperatingStatus 'lặp lại PAUSED (giữ nguyên, version không đổi)' $owner1 $rest1Id 'PAUSED' 0

# status sai hoặc thiếu: 400, không đổi gì
$snap = Get-RestSnapshot $rest1Id
$r = Send-OperatingStatus $owner1 ([ordered]@{ status = 'CLOSED' })
Check 'US4 nhận đơn: status ngoài OPEN và PAUSED (CLOSED)' '400 VALIDATION_ERROR' $r 400 { param($x) Test-Code $x 'VALIDATION_ERROR' } 'code=VALIDATION_ERROR'
$r = Send-OperatingStatus $owner1 ([ordered]@{})
Check 'US4 nhận đơn: thiếu status' '400 VALIDATION_ERROR' $r 400 { param($x) Test-Code $x 'VALIDATION_ERROR' } 'code=VALIDATION_ERROR'
Test-Unchanged 'status sai hoặc thiếu' $rest1Id $snap

# quán chưa duyệt (chủ quán 2, REJECTED): OPEN bị từ chối, PAUSED vẫn 200 và giữ nguyên
$me2 = Get-MeChecked $owner2 'US4 chủ quán 2'
$ver2 = Get-MeVersion $me2 'US4 chủ quán 2'
$snap2 = Get-RestSnapshot $rest2Id
$r = Send-OperatingStatus $owner2 ([ordered]@{ status = 'OPEN' })
Confirm-Versioned 'US4 nhận đơn: quán REJECTED (chủ quán 2) gửi OPEN' '409 RESTAURANT_STATE_INVALID' $r 409 $ver2 $rest2Id {
    param($x) Test-Code $x 'RESTAURANT_STATE_INVALID' } 'code=RESTAURANT_STATE_INVALID'
Test-Unchanged 'quán REJECTED gửi OPEN' $rest2Id $snap2
$r = Send-OperatingStatus $owner2 ([ordered]@{ status = 'PAUSED' })
Confirm-Versioned 'US4 nhận đơn: quán REJECTED (chủ quán 2) gửi PAUSED' '200, vẫn PAUSED và REJECTED, version không đổi' $r 200 $ver2 $rest2Id {
    param($x) ($x.Json.operatingStatus -eq 'PAUSED') -and ($x.Json.approvalStatus -eq 'REJECTED') -and ($x.Json.version -eq $ver2) } 'PAUSED, REJECTED, version không đổi'
Test-Unchanged 'quán REJECTED gửi PAUSED' $rest2Id $snap2

# --- Kết thúc US4: chủ quán 1 về OPEN để làm quán đang nhận đơn của US5 ---
Test-OperatingStatus 'chủ quán 1 về OPEN cho US5' $owner1 $rest1Id 'OPEN' 1
} catch {
    if ($_.Exception.Message -ne $script:AbortBranch) { throw }
    Write-Host '  nhánh US4 dừng vì lần đọc hồ sơ không hợp lệ (đã ghi kịch bản không đạt ở trên)' -ForegroundColor Red
}

# ---------------------------------------------------------------------------------------------------------------
Section 'US5 – Quán đã duyệt nộp giấy mới, Admin xử lý (pending-documents), IDOR'
# ---------------------------------------------------------------------------------------------------------------
# Tài khoản dùng: chủ quán 1 (APPROVED, OPEN) nộp hai giấy giấy phép liên tiếp rồi Admin DUYỆT; chủ quán 3 (APPROVED, đưa lên OPEN
# ở đây) nộp một giấy ATTP rồi Admin TỪ CHỐI; chủ quán 4 (APPROVED) là chủ giấy để chủ quán 1 "đoán documentId". Không tạo tài khoản mới.
try {
Test-OperatingStatus 'chủ quán 3 PAUSED sang OPEN cho US5' $owner3 $rest3Id 'OPEN' 1
$pre1 = Get-DbValue "select approval_status || '|' || operating_status || '|' || version || '|' || updated_at::text from restaurants where id = $rest1Id"
$pre3 = Get-DbValue "select approval_status || '|' || operating_status || '|' || version || '|' || updated_at::text from restaurants where id = $rest3Id"
$ev1Pre = Get-EventCount $rest1Id
$ev3Pre = Get-EventCount $rest3Id

# chủ quán 3 nộp giấy ATTP mới (PDF) trước, chủ quán 1 sau: giấy chờ của quán 3 cũ hơn
$r = Send-Document $owner3 'FOOD_SAFETY_CERTIFICATE' $testFiles['SmallPdf'] 'application/pdf'
Check 'US5: quán APPROVED và OPEN (chủ quán 3) nộp giấy ATTP mới' '201, DocumentView PENDING loại FOOD_SAFETY_CERTIFICATE' $r 201 {
    param($x) ($x.Json.status -eq 'PENDING') -and ($x.Json.docType -eq 'FOOD_SAFETY_CERTIFICATE') } 'PENDING, FOOD_SAFETY_CERTIFICATE'
if ($r.Status -ne 201) { throw 'Chủ quán 3 nộp giấy mới không thành công: dừng US5.' }
$docNew3 = $r.Json
Start-Sleep -Milliseconds 1100   # để oldestPendingAt của hai quán khác nhau rõ ràng khi kiểm thứ tự

$r = Send-Document $owner1 'BUSINESS_LICENSE' $testFiles['SmallPng'] 'image/png'
Check 'US5: quán APPROVED và OPEN (chủ quán 1) nộp giấy phép mới lần 1 (PNG)' '201, PENDING' $r 201 { param($x) $x.Json.status -eq 'PENDING' } 'PENDING'
$docNew1A = $r.Json
$r = Send-Document $owner1 'BUSINESS_LICENSE' $testFiles['SmallPdf'] 'application/pdf'
Check 'US5: chủ quán 1 nộp tiếp giấy phép mới lần 2 (PDF)' '201, PENDING' $r 201 { param($x) $x.Json.status -eq 'PENDING' } 'PENDING'
if ($r.Status -ne 201) { throw 'Chủ quán 1 nộp giấy mới không thành công: dừng US5.' }
$docNew1B = $r.Json

$sum1 = Get-DocSummary $rest1Id 'BUSINESS_LICENSE'
Add-Result "DB: giấy phép của hồ sơ $rest1Id sau hai lần nộp mới (giấy cũ vẫn APPROVED, giấy chờ trước SUPERSEDED, chỉ một PENDING)" 'APPROVED:1,PENDING:1,SUPERSEDED:1' $sum1 ($sum1 -eq 'APPROVED:1,PENDING:1,SUPERSEDED:1')
$sum3 = Get-DocSummary $rest3Id 'FOOD_SAFETY_CERTIFICATE'
Add-Result "DB: giấy ATTP của hồ sơ $rest3Id sau khi nộp mới (giấy cũ vẫn APPROVED, giấy mới PENDING)" 'APPROVED:1,PENDING:1' $sum3 ($sum3 -eq 'APPROVED:1,PENDING:1')
$post1 = Get-DbValue "select approval_status || '|' || operating_status || '|' || version || '|' || updated_at::text from restaurants where id = $rest1Id"
$post3 = Get-DbValue "select approval_status || '|' || operating_status || '|' || version || '|' || updated_at::text from restaurants where id = $rest3Id"
Add-Result "SC-009 hồ sơ ${rest1Id}: sau khi nộp giấy mới vẫn APPROVED và OPEN, version và updated_at của hàng restaurants không đổi" $pre1 $post1 ($post1 -eq $pre1)
Add-Result "SC-009 hồ sơ ${rest3Id}: sau khi nộp giấy mới vẫn APPROVED và OPEN, version và updated_at của hàng restaurants không đổi" $pre3 $post3 ($post3 -eq $pre3)
$me = Get-MeChecked $owner1 'US5'
Check 'US5: chủ quán 1 xem hồ sơ: APPROVED, OPEN, giấy phép cũ APPROVED và giấy mới PENDING cùng hiển thị' '200, hai giấy phép hiển thị (APPROVED, PENDING), không SUPERSEDED' $me 200 {
    param($x) ($x.Json.approvalStatus -eq 'APPROVED') -and ($x.Json.operatingStatus -eq 'OPEN') `
        -and ((@($x.Json.documents | Where-Object { $_.docType -eq 'BUSINESS_LICENSE' } | ForEach-Object { $_.status } | Sort-Object) -join ',') -eq 'APPROVED,PENDING') `
        -and (@($x.Json.documents | Where-Object { $_.status -eq 'SUPERSEDED' }).Count -eq 0) } 'APPROVED, OPEN, BL [APPROVED, PENDING]'

# Admin: danh sách quán đã duyệt có giấy mới chờ xem (tìm theo id qua các trang)
$pd1 = Find-InQueue $rest1Id 100 'pending-documents'
Add-Result "US5: pending-documents có hồ sơ $rest1Id với đúng một giấy chờ (giấy phép lần 2)" 'thấy, 1 giấy PENDING, đúng giấy lần 2' (Format-QueueResult $pd1) `
    (($null -ne $pd1.Found) -and ($pd1.Found.name -eq $name1b) -and ($pd1.Found.ownerId -eq $owner1.Id) -and (@($pd1.Found.pendingDocuments).Count -eq 1) `
        -and ($pd1.Found.pendingDocuments[0].id -eq $docNew1B.id) -and ($pd1.Found.pendingDocuments[0].status -eq 'PENDING'))
$pd3 = Find-InQueue $rest3Id 100 'pending-documents'
Add-Result "US5: pending-documents có hồ sơ $rest3Id với đúng một giấy chờ (ATTP)" 'thấy, 1 giấy PENDING' (Format-QueueResult $pd3) `
    (($null -ne $pd3.Found) -and ($pd3.Found.name -eq $name3) -and (@($pd3.Found.pendingDocuments).Count -eq 1) -and ($pd3.Found.pendingDocuments[0].id -eq $docNew3.id))
$idxs = @{}
$k = 0
foreach ($it in $pd1.Items) { $idxs[[string]$it.id] = $k; $k++ }
$order13 = $idxs.ContainsKey([string]$rest3Id) -and $idxs.ContainsKey([string]$rest1Id) -and ($idxs[[string]$rest3Id] -lt $idxs[[string]$rest1Id])
Add-Result "US5: pending-documents sắp theo oldestPendingAt tăng dần rồi id; quán $rest3Id (giấy chờ cũ hơn) đứng trước quán $rest1Id" 'đúng thứ tự' "$($pd1.Items.Count) quán trên $($pd1.Pages) trang; quán $rest3Id trước quán ${rest1Id}: $order13" ((Test-PendingDocsOrder $pd1.Items) -and $order13)
$q = Find-InQueue $rest1Id
Add-Result "US5: hồ sơ $rest1Id (đã duyệt) không xuất hiện ở hàng chờ hồ sơ (pending)" 'không thấy' (Format-QueueResult $q) (($q.Status -eq 200) -and ($null -eq $q.Found))

# Admin DUYỆT giấy mới của quán 1
Invoke-AdminDoc 'US5 quán 1' $rest1Id $docNew1B 'approve'
$sum1 = Get-DocSummary $rest1Id 'BUSINESS_LICENSE'
Add-Result "DB: giấy phép của hồ sơ $rest1Id sau khi Admin duyệt giấy mới (giấy mới APPROVED, giấy cũ SUPERSEDED)" 'APPROVED:1,SUPERSEDED:2' $sum1 ($sum1 -eq 'APPROVED:1,SUPERSEDED:2')
$cur1 = Get-DbValue "select id from restaurant_documents where restaurant_id = $rest1Id and doc_type = 'BUSINESS_LICENSE' and status = 'APPROVED'"
Add-Result "DB: giấy phép APPROVED của hồ sơ $rest1Id là giấy mới" "$($docNew1B.id)" $cur1 ($cur1 -eq "$($docNew1B.id)")
$pd1 = Find-InQueue $rest1Id 100 'pending-documents'
Add-Result "US5: hồ sơ $rest1Id không còn trong pending-documents sau khi duyệt giấy mới" 'không thấy' (Format-QueueResult $pd1) (($pd1.Status -eq 200) -and ($null -eq $pd1.Found))

# Admin TỪ CHỐI giấy mới của quán 3
$reason5 = 'Giay ATTP het han'
Invoke-AdminDoc 'US5 quán 3' $rest3Id $docNew3 'reject' $reason5
$sum3 = Get-DocSummary $rest3Id 'FOOD_SAFETY_CERTIFICATE'
Add-Result "DB: giấy ATTP của hồ sơ $rest3Id sau khi Admin từ chối giấy mới (giấy mới REJECTED, giấy cũ vẫn APPROVED)" 'APPROVED:1,REJECTED:1' $sum3 ($sum3 -eq 'APPROVED:1,REJECTED:1')
$pd3 = Find-InQueue $rest3Id 100 'pending-documents'
Add-Result "US5: hồ sơ $rest3Id không còn trong pending-documents sau khi từ chối giấy mới" 'không thấy' (Format-QueueResult $pd3) (($pd3.Status -eq 200) -and ($null -eq $pd3.Found))
$me3 = Get-MeChecked $owner3 'US5 chủ quán 3'
Check 'US5: chủ quán 3 thấy lý do từ chối ở documents; quán vẫn APPROVED và OPEN; giấy ATTP cũ vẫn APPROVED' '200, ATTP [APPROVED, REJECTED kèm lý do], APPROVED, OPEN' $me3 200 {
    param($x) ($x.Json.approvalStatus -eq 'APPROVED') -and ($x.Json.operatingStatus -eq 'OPEN') `
        -and ((@($x.Json.documents | Where-Object { $_.docType -eq 'FOOD_SAFETY_CERTIFICATE' } | ForEach-Object { $_.status } | Sort-Object) -join ',') -eq 'APPROVED,REJECTED') `
        -and (@($x.Json.documents | Where-Object { $_.status -eq 'REJECTED' -and $_.reviewNote -eq $reason5 }).Count -eq 1) } 'ATTP [APPROVED, REJECTED + reviewNote], APPROVED, OPEN'

# sự kiện outbox không tăng; quán không đổi
$ev1Post = Get-EventCount $rest1Id
$ev3Post = Get-EventCount $rest3Id
Add-Result "DB: nộp, duyệt và từ chối giấy mới không ghi sự kiện (hồ sơ $rest1Id và $rest3Id)" "$ev1Pre và $ev3Pre sự kiện" "$ev1Post và $ev3Post sự kiện" (($ev1Post -eq $ev1Pre) -and ($ev3Post -eq $ev3Pre))
$post1 = Get-DbValue "select approval_status || '|' || operating_status || '|' || version || '|' || updated_at::text from restaurants where id = $rest1Id"
$post3 = Get-DbValue "select approval_status || '|' || operating_status || '|' || version || '|' || updated_at::text from restaurants where id = $rest3Id"
Add-Result "SC-009 hồ sơ $rest1Id và $rest3Id sau khi Admin xử lý giấy: vẫn APPROVED và OPEN, hàng restaurants không đổi" "$pre1 và $pre3" "$post1 và $post3" (($post1 -eq $pre1) -and ($post3 -eq $pre3))
Test-NoOrphanFiles 'sau US5'
if ($null -ne $script:docsDir) {
    $urlsOld = @((Get-DbValue "select file_url from restaurant_documents where restaurant_id = $rest1Id and status = 'SUPERSEDED'") -split "`r?`n" | Where-Object { $_ })
    $gone = @($urlsOld | Where-Object { -not (Test-Path -LiteralPath (Join-Path $script:docsDir $_)) })
    Add-Result "US5: tệp của các giấy SUPERSEDED của hồ sơ $rest1Id vẫn còn trong kho (theo thiết kế)" "$($urlsOld.Count) tệp còn" "$($urlsOld.Count - $gone.Count) tệp còn" (($urlsOld.Count -ge 1) -and ($gone.Count -eq 0))
} else {
    Add-Skipped "US5: tệp của các giấy SUPERSEDED của hồ sơ $rest1Id vẫn còn trong kho" 'còn tệp' $script:docsDirWhy
}

# --- IDOR: chủ quán 1 đoán documentId của chủ quán 4; thân lỗi phải giống hệt thân của documentId không tồn tại ---
$me4 = Get-MeChecked $owner4 'US5 chủ quán 4'
$doc4 = Get-DocOf $me4.Json 'BUSINESS_LICENSE'
$own = Invoke-Api -Method GET -Url "$rsGw/restaurants/me/documents/$($doc4.id)/file" -Headers (Get-AuthHeader $owner4)
Check 'US5 IDOR (đối chứng): chủ quán 4 tải giấy của chính mình' '200' $own 200
$guess = Invoke-Api -Method GET -Url "$rsGw/restaurants/me/documents/$($doc4.id)/file" -Headers (Get-AuthHeader $owner1)
Check 'US5 IDOR: chủ quán 1 tải giấy của chủ quán 4 theo documentId đoán được' '404 DOCUMENT_NOT_FOUND' $guess 404 { param($x) Test-Code $x 'DOCUMENT_NOT_FOUND' } 'code=DOCUMENT_NOT_FOUND'
$none = Invoke-Api -Method GET -Url "$rsGw/restaurants/me/documents/999999999/file" -Headers (Get-AuthHeader $owner1)
Check 'US5 IDOR (đối chứng): chủ quán 1 tải documentId không tồn tại' '404 DOCUMENT_NOT_FOUND' $none 404 { param($x) Test-Code $x 'DOCUMENT_NOT_FOUND' } 'code=DOCUMENT_NOT_FOUND'
Add-Result 'US5 IDOR: thân lỗi của documentId của người khác giống hệt thân của documentId không tồn tại (cùng code và message; chỉ timestamp và traceId được khác)' 'code và message trùng' `
    "đoán: $($guess.Json.code) / $($guess.Json.message); không tồn tại: $($none.Json.code) / $($none.Json.message)" `
    (($null -ne $guess.Json.code) -and ($guess.Json.code -eq $none.Json.code) -and ($guess.Json.message -eq $none.Json.message) -and (-not $guess.Json.errors) -and (-not $none.Json.errors))
$adminGuess = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest1Id/documents/$($doc4.id)/file" -Headers (Get-AuthHeader $admin)
$adminNone = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest1Id/documents/999999999/file" -Headers (Get-AuthHeader $admin)
Add-Result "US5 IDOR (đường Admin): documentId của quán $rest4Id gọi qua quán $rest1Id cho cùng thân lỗi với documentId không tồn tại" '404 DOCUMENT_NOT_FOUND, code và message trùng' `
    "$($adminGuess.Status) $($adminGuess.Json.code) / $($adminNone.Status) $($adminNone.Json.code)" `
    (($adminGuess.Status -eq 404) -and ($adminNone.Status -eq 404) -and ($adminGuess.Json.code -eq 'DOCUMENT_NOT_FOUND') -and ($adminGuess.Json.code -eq $adminNone.Json.code) -and ($adminGuess.Json.message -eq $adminNone.Json.message))
# Hợp đồng không có đường nộp hoặc thay giấy theo documentId (nộp theo docType, mục 6): không có ca "thay giấy bằng documentId lạ".
Test-NoOrphanFiles 'sau các ca IDOR'

# cuối US5: không còn giấy chờ nào của lượt này; không còn hồ sơ chờ
$pendingLeft = Get-DbValue "select count(*) from restaurant_documents where restaurant_id in ($($myIds -join ',')) and status = 'PENDING' and restaurant_id in (select id from restaurants where approval_status = 'APPROVED')"
Add-Result 'US5: không còn giấy chờ của quán đã duyệt nào do lượt này tạo (mọi giấy chờ đã được Admin duyệt hoặc từ chối)' '0' $pendingLeft ($pendingLeft -eq '0')
} catch {
    if ($_.Exception.Message -ne $script:AbortBranch) { throw }
    Write-Host '  nhánh US5 dừng vì lần đọc hồ sơ không hợp lệ (đã ghi kịch bản không đạt ở trên)' -ForegroundColor Red
}

# ---------------------------------------------------------------------------------------------------------------
Section 'T092 – Bảo mật qua Gateway thật (D13): header giả, token sửa payload, sai vai trò, không token'
# ---------------------------------------------------------------------------------------------------------------
# Token được đăng nhập lại ngay trước khi dùng (access token sống 15 phút, script chạy vài phút). Tài khoản: chủ quán 1 (quán
# APPROVED của lượt này) cho (a) và (b); khách hàng cho (c).
try {
$tokOwner = Get-FreshToken $owner1

# (a) header giả: Gateway xóa X-User-* do client gửi rồi đặt lại từ JWT
$fakeHdr = @{ Authorization = "Bearer $tokOwner"; 'X-User-Roles' = 'ADMIN'; 'X-User-Id' = '1' }
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/pending" -Headers $fakeHdr
Check 'T092 (a): token chủ quán kèm header giả X-User-Roles: ADMIN và X-User-Id: 1 gọi /admin/restaurants/pending' '403 FORBIDDEN (vai trò lấy từ token, header giả bị bỏ)' $r 403 {
    param($x) Test-Code $x 'FORBIDDEN' } 'code=FORBIDDEN'
$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers $fakeHdr
Check 'T092 (a): GET /restaurants/me với cùng token và header giả' '200, đúng quán của chủ quán 1 (ownerId bằng id thật trong token, không phải 1)' $r 200 {
    param($x) ($x.Json.id -eq $rest1Id) -and ($x.Json.ownerId -eq $owner1.Id) -and ($x.Json.ownerId -ne 1) } 'id và ownerId của chủ quán 1, ownerId khác 1'

# (b) token sửa payload, giữ nguyên header và chữ ký
$jwt = Split-Jwt $tokOwner
$claimNames = (@(($jwt.PayloadText | ConvertFrom-Json).PSObject.Properties.Name) | Sort-Object) -join ','
$hasRoles = ($jwt.PayloadText -match '"roles"\s*:\s*\[\s*"MERCHANT"\s*\]')
Add-Result 'T092 (b): payload thật của token chủ quán có claim roles = ["MERCHANT"]' 'có claim roles chứa MERCHANT' "các claim: $claimNames; payload: $($jwt.PayloadText)" $hasRoles
# đối chứng dương: giải mã base64url rồi mã hóa lại KHÔNG đổi gì
$tokRound = "$($jwt.Header).$(ConvertTo-Base64Url ([System.Text.Encoding]::UTF8.GetBytes($jwt.PayloadText))).$($jwt.Signature)"
$sameToken = ($tokRound -ceq $tokOwner)
$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers @{ Authorization = "Bearer $tokRound" }
Add-Result 'T092 (b) đối chứng dương: token giải mã rồi mã hóa lại base64url KHÔNG đổi gì vẫn gọi được đường chủ quán' '200, đúng quán chủ quán 1, token mã hóa lại giống nguyên bản' `
    "mã $($r.Status); ownerId $($r.Json.ownerId); token mã hóa lại giống nguyên bản: $sameToken" (($r.Status -eq 200) -and ($r.Json.ownerId -eq $owner1.Id) -and $sameToken)
# ca sửa: roles thành ["ADMIN"]
$forgedText = [regex]::Replace($jwt.PayloadText, '"roles"\s*:\s*\[[^\]]*\]', '"roles":["ADMIN"]')
$forgedParts = @{ Header = $jwt.Header; Payload = (ConvertTo-Base64Url ([System.Text.Encoding]::UTF8.GetBytes($forgedText))); Signature = $jwt.Signature }
$forgedTok = "$($forgedParts.Header).$($forgedParts.Payload).$($forgedParts.Signature)"
$decodedForged = [System.Text.Encoding]::UTF8.GetString((ConvertFrom-Base64Url $forgedParts.Payload))
Add-Result 'T092 (b): token sửa có roles ["ADMIN"], payload khác bản gốc, header và chữ ký giữ nguyên' 'roles ADMIN; chỉ payload đổi' "payload sau khi sửa: $decodedForged" `
    (($decodedForged -match '"roles"\s*:\s*\[\s*"ADMIN"\s*\]') -and ($forgedText -cne $jwt.PayloadText) -and ($forgedParts.Header -ceq $jwt.Header) -and ($forgedParts.Signature -ceq $jwt.Signature))
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/pending" -Headers @{ Authorization = "Bearer $forgedTok" }
Check 'T092 (b): token sửa payload (roles thành ADMIN, giữ chữ ký) gọi /admin/restaurants/pending' '401 UNAUTHENTICATED (chữ ký không khớp)' $r 401 { param($x) Test-Code $x 'UNAUTHENTICATED' } 'code=UNAUTHENTICATED'
$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers @{ Authorization = "Bearer $forgedTok" }
Check 'T092 (b): token sửa payload gọi cả đường chủ quán /restaurants/me' '401 UNAUTHENTICATED' $r 401 { param($x) Test-Code $x 'UNAUTHENTICATED' } 'code=UNAUTHENTICATED'

# (c) sai vai trò và không token
$tokCust = Get-FreshToken $customer
$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Headers @{ Authorization = "Bearer $tokCust" }
Check 'T092 (c): token khách hàng gọi đường Merchant GET /restaurants/me' '403 FORBIDDEN' $r 403 { param($x) Test-Code $x 'FORBIDDEN' } 'code=FORBIDDEN'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/pending" -Headers @{ Authorization = "Bearer $tokCust" }
Check 'T092 (c): token khách hàng gọi đường Admin GET /admin/restaurants/pending' '403 FORBIDDEN' $r 403 { param($x) Test-Code $x 'FORBIDDEN' } 'code=FORBIDDEN'
$r = Invoke-Api -Method GET -Url "$rsGw/restaurants/me"
Check 'T092 (c): không token gọi đường Merchant GET /restaurants/me' '401 UNAUTHENTICATED' $r 401 { param($x) Test-Code $x 'UNAUTHENTICATED' } 'code=UNAUTHENTICATED'
$r = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/pending"
Check 'T092 (c): không token gọi đường Admin GET /admin/restaurants/pending' '401 UNAUTHENTICATED' $r 401 { param($x) Test-Code $x 'UNAUTHENTICATED' } 'code=UNAUTHENTICATED'
} catch {
    Add-Result 'T092 (a)(b)(c): nhánh bảo mật chạy hết không lỗi ngoài dự kiến' 'không có ngoại lệ' "$($_.Exception.GetType().Name): $($_.Exception.Message) (dòng $($_.InvocationInfo.ScriptLineNumber))" $false
}

# ---------------------------------------------------------------------------------------------------------------
Section 'T092 (e) – Hai curl.exe song song duyệt cùng một hồ sơ (kiểm nhanh một lần)'
# ---------------------------------------------------------------------------------------------------------------
# Tài khoản MỚI chỉ cho ca này (chủ quán 5): cần một hồ sơ PENDING có hai giấy đã duyệt mà chưa ai duyệt hồ sơ; kết thúc ở APPROVED.
try {
$owner5 = New-TestAccount 'merchant' 'MERCHANT' 'chu quan 5 (T092 song song)' "smoke4$sfx.o5@example.com"
if (-not $owner5.Ok) { throw 'Chủ quán 5 không có token: bỏ ca song song.' }
$r5 = Submit-Restaurant $owner5 (New-ValidFields "Quan Smoke4 $sfx E" '0944 555 666' ([string[]]@('8'))) (New-ValidFiles)
Check 'T092 (e): chủ quán 5 nộp hồ sơ hợp lệ' '201, PENDING' $r5 201 { param($x) $x.Json.approvalStatus -eq 'PENDING' } 'PENDING'
if ($r5.Status -ne 201) { throw 'Chủ quán 5 nộp hồ sơ không thành công: bỏ ca song song.' }
$rest5Id = [long]$r5.Json.id
$myIds.Add($rest5Id)
$tokAdmin = Get-FreshToken @{ Email = $adminEmail; Password = $adminPassword }
$admin.Token = $tokAdmin
foreach ($d in @($r5.Json.documents)) { Invoke-AdminDoc 'T092 (e)' $rest5Id $d 'approve' }
$evBefore5 = Get-EventCount $rest5Id
# hai tiến trình curl.exe khởi động liên tiếp rồi cùng chờ
$j1 = Start-ApproveCurl $rest5Id $tokAdmin 'a'
$j2 = Start-ApproveCurl $rest5Id $tokAdmin 'b'
$o1 = Wait-ApproveCurl $j1
$o2 = Wait-ApproveCurl $j2
$codes = (@($o1.Status, $o2.Status) | Sort-Object) -join ','
$loser = @($o1, $o2) | Where-Object { $_.Status -eq 409 } | Select-Object -First 1
$cut = { param($t) $s = "$t"; if ($s.Length -gt 400) { $s.Substring(0, 400) + '…' } else { $s } }
$both = "curl 1: mã $($o1.Status), thoát $($o1.Exit), thân: $(& $cut $o1.Text) || curl 2: mã $($o2.Status), thoát $($o2.Exit), thân: $(& $cut $o2.Text)"
Add-Result 'T092 (e): hai curl.exe song song duyệt cùng một hồ sơ (kiểm nhanh một lần; kiểm kỹ ở ConcurrentReviewTest)' 'đúng một 200 và một 409 ALREADY_PROCESSED, không 5xx' $both `
    (($codes -eq '200,409') -and ($null -ne $loser) -and ($loser.Json.code -eq 'ALREADY_PROCESSED'))
$evA = Get-EventCount $rest5Id 'RestaurantApproved'
$evAll5 = Get-EventCount $rest5Id
Add-Result "DB: hồ sơ $rest5Id có đúng một RestaurantApproved (và không sự kiện nào khác) sau hai lần duyệt song song" '1 và 1' "$evA và $evAll5 (trước đó $evBefore5)" (($evA -eq '1') -and ($evAll5 -eq '1'))
$st5 = Get-RestaurantState $rest5Id
Add-Result "DB: hồ sơ $rest5Id sau hai lần duyệt song song" 'APPROVED|PAUSED|<version>' $st5 ($st5 -like 'APPROVED|PAUSED|*')
$q5 = Find-InQueue $rest5Id
Add-Result "T092 (e): hồ sơ $rest5Id đã duyệt không còn trong hàng chờ" 'không thấy' (Format-QueueResult $q5) (($q5.Status -eq 200) -and ($null -eq $q5.Found))
Test-NoOrphanFiles 'sau ca duyệt song song'
} catch {
    Add-Result 'T092 (e): ca duyệt song song chạy hết không lỗi ngoài dự kiến' 'không có ngoại lệ' "$($_.Exception.GetType().Name): $($_.Exception.Message) (dòng $($_.InvocationInfo.ScriptLineNumber))" $false
}

# ---------------------------------------------------------------------------------------------------------------
Section 'T092 (d) – Tệp mất khỏi kho (CUỐI CÙNG: ca này làm kho thiếu đúng một tệp)'
# ---------------------------------------------------------------------------------------------------------------
# Đặt sau mọi kiểm "không có tệp mồ côi". Giấy dùng: giấy phép của hồ sơ chủ quán 2 (do script tạo, hồ sơ đã REJECTED).
try {
$docMiss = $docBL2
$urlMiss = Get-DbValue "select file_url from restaurant_documents where id = $($docMiss.id) and restaurant_id = $rest2Id"
$statusBefore = Get-DbValue "select status from restaurant_documents where id = $($docMiss.id)"
if ($null -eq $script:docsDir) {
    Add-Skipped 'T092 (d): xóa tay tệp của một giấy rồi tải qua đường chủ quán và đường Admin' '500 DOCUMENT_FILE_MISSING, thân không lộ đường dẫn' $script:docsDirWhy
} else {
    $fileMiss = Join-Path $script:docsDir $urlMiss
    $existed = Test-Path -LiteralPath $fileMiss
    if ($existed) { Remove-Item -LiteralPath $fileMiss -Force }
    $gone = -not (Test-Path -LiteralPath $fileMiss)
    Add-Result "T092 (d): tệp của giấy $($docMiss.id) (hồ sơ $rest2Id) có trong kho rồi đã bị xóa tay" 'tồn tại rồi biến mất' "tồn tại: $existed; sau khi xóa còn: $(-not $gone)" ($existed -and $gone)
    $owner2.Token = Get-FreshToken $owner2
    $admin.Token = Get-FreshToken @{ Email = $adminEmail; Password = $adminPassword }
    $viaOwner = Invoke-Api -Method GET -Url "$rsGw/restaurants/me/documents/$($docMiss.id)/file" -Headers (Get-AuthHeader $owner2)
    $viaAdmin = Invoke-Api -Method GET -Url "$rsGw/admin/restaurants/$rest2Id/documents/$($docMiss.id)/file" -Headers (Get-AuthHeader $admin)
    $stem = [System.IO.Path]::GetFileNameWithoutExtension($urlMiss)
    $needles = @($script:docsDir, $script:docsDir.Replace('\', '\\'), $script:docsDir.Replace('\', '/'), 'restaurant-documents', $urlMiss, $stem, ':\', ':\\', 'Exception', 'java.', 'NoSuchFile', '.part')
    foreach ($pair in @(@('chủ quán', $viaOwner), @('Admin', $viaAdmin))) {
        $who = $pair[0]
        $resp = $pair[1]
        $bodyNoTrace = [regex]::Replace("$($resp.Text)", '"traceId"\s*:\s*"[^"]*"', '')
        $hits = @($needles | Where-Object { $bodyNoTrace.IndexOf($_, [System.StringComparison]::OrdinalIgnoreCase) -ge 0 })
        Add-Result "T092 (d): tải giấy đã mất tệp qua đường $who" '500 DOCUMENT_FILE_MISSING; thân không chứa đường dẫn kho, tên tệp lưu, ổ đĩa hay tên lớp ngoại lệ' `
            "mã $($resp.Status); code $($resp.Json.code); chuỗi lộ: $(if ($hits.Count -eq 0) { 'không' } else { $hits -join ' | ' }); thân: $($resp.Text)" `
            (($resp.Status -eq 500) -and ($resp.Json.code -eq 'DOCUMENT_FILE_MISSING') -and ($hits.Count -eq 0))
    }
    $statusAfter = Get-DbValue "select status from restaurant_documents where id = $($docMiss.id)"
    Add-Result "DB: trạng thái giấy $($docMiss.id) không đổi sau hai lần tải thất bại" $statusBefore $statusAfter ($statusAfter -eq $statusBefore)
}
} catch {
    Add-Result 'T092 (d): ca tệp mất chạy hết không lỗi ngoài dự kiến' 'không có ngoại lệ' "$($_.Exception.GetType().Name): $($_.Exception.Message) (dòng $($_.InvocationInfo.ScriptLineNumber))" $false
}

} catch {
    Add-Result 'Script chạy hết không lỗi ngoài dự kiến' 'không có ngoại lệ' "$($_.Exception.GetType().Name): $($_.Exception.Message) (dòng $($_.InvocationInfo.ScriptLineNumber); $(($_.ScriptStackTrace -split "`n")[0]); .NET: $((("$($_.Exception.StackTrace)" -split "`n") | Select-Object -First 3) -join ' | '))" $false
} finally {
    # Hồ sơ của lượt này còn chờ (script dừng giữa chừng) thì Admin từ chối để không tích hồ sơ chờ
    try { Close-MyPendingRestaurants } catch { Write-Host "  không dọn được hồ sơ chờ: $($_.Exception.Message)" -ForegroundColor DarkYellow }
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
        'Kết quả'         = $(if ($_.Skipped) { 'không kiểm được' } elseif ($_.Ok) { 'đạt' } else { 'KHÔNG ĐẠT' })
    }
} | Format-Table -AutoSize -Wrap

Write-Host "Số đo:" -ForegroundColor Cyan
$measures | ForEach-Object { Write-Host "  $_" }

$skipped = @($results | Where-Object { $_.Skipped }).Count
$pass = @($results | Where-Object { $_.Ok -and -not $_.Skipped }).Count
$fail = @($results | Where-Object { -not $_.Ok }).Count
Write-Host ""
$summary = "TỔNG KẾT: $($results.Count) kịch bản, $pass đạt, $fail không đạt, $skipped không kiểm được"
Write-Host $summary -ForegroundColor $(if ($fail -eq 0) { 'Green' } else { 'Red' })

if ($MarkdownOut) {
    $md = New-Object System.Collections.Generic.List[string]
    $md.Add("| Kịch bản | Mã HTTP mong đợi | Thực tế | Kết quả |")
    $md.Add("|----------|------------------|---------|---------|")
    foreach ($x in $results) {
        $cells = @($x.Scenario, $x.Expected, $x.Actual) | ForEach-Object { ([string]$_).Replace('|', '\|').Replace("`r", ' ').Replace("`n", ' ') }
        $verdict = if ($x.Skipped) { 'không kiểm được' } elseif ($x.Ok) { 'đạt' } else { '**KHÔNG ĐẠT**' }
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
