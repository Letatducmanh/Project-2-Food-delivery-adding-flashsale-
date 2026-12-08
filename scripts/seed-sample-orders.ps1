<#
.SYNOPSIS
  Tạo 12 đơn COD mẫu ở mọi trạng thái cho khách mau.khach01@example.com, để chụp ảnh duyệt giao diện tính năng 009
  (specs/009-giao-dien-dat-hang-cod/research.md D121, quickstart.md mục 3, task T019).

.DESCRIPTION
  Điều kiện: hạ tầng Docker Compose đang chạy; api-gateway (cổng 8080), identity-service, restaurant-service và
  order-service đang chạy và đã đăng ký Eureka; dữ liệu mẫu của scripts/seed-sample-data.ps1 đã nạp (chủ quán
  mau.quan01, mau.quan02; quán mẫu số 1 "Cơm Niêu Hương Sen", số 2 "Phở Bát Đá Ông Tư"). Script KHÔNG tự khởi động
  service.

  Các bước:
    - Đăng nhập khách mau.khach01@example.com; chưa có tài khoản thì đăng ký rồi đăng nhập lại.
    - Đăng nhập chủ quán mau.quan01, mau.quan02; lấy mã quán bằng GET /restaurants/me (không dùng mã cố định).
    - Đọc thực đơn công khai của hai quán; chỉ lấy món available = true, tìm theo tên:
        quán 1: "Cơm niêu cá kho tộ", "Canh chua cá lóc", "Trà tắc mật ong";
        quán 2: "Phở bò tái nạm", "Bún bò Huế giò heo".
      Thiếu món nào thì in tên món thiếu và thoát mã 1.
    - Tạo 12 đơn COD (mỗi đơn: xóa giỏ, thêm món, đặt hàng với Idempotency-Key mới), rồi đưa đơn tới:
        2 PENDING_CONFIRMATION, 1 CONFIRMED, 1 PREPARING, 2 DELIVERING, 3 COMPLETED,
        2 CANCELLED do quán từ chối (có lý do), 1 CANCELLED do khách hủy (có lý do).
      Đơn tạo sau cùng ở quán 1 có món "Cơm niêu cá kho tộ" kèm ghi chú món dài (dưới 200 ký tự) và ghi chú giao hàng
      dài (dưới 255 ký tự).

  - Chỉ gọi API qua Gateway, không INSERT. Nghỉ khoảng 150 ms sau mỗi lời gọi (Gateway giới hạn khoảng 10 yêu cầu/giây).
  - Chạy lại: thêm 12 đơn mới, không xóa đơn cũ. Cuối script IN lệnh SQL xóa đơn của khách mẫu, KHÔNG tự chạy.
  - Hai đơn chờ xác nhận hết hạn 7 phút sau khi tạo: chụp ảnh đếm ngược ngay sau khi chạy.
  - Mật khẩu không in ra và không ghi vào tệp: đăng nhập, đăng ký gửi thân từ bộ nhớ (Invoke-SecretPost); các lời gọi
    khác (không chứa mật khẩu) dùng curl.exe với tệp tạm trong thư mục tạm của script, xóa khi kết thúc.
  - Thoát với mã 0 nếu mọi bước đạt, 1 nếu có bước không đạt hoặc thiếu món, 2 nếu điều kiện tiên quyết không đúng.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER SeedPassword
  Mật khẩu dữ liệu mẫu (chủ quán mẫu và khách mẫu, như scripts/seed-sample-data.ps1). Mặc định biến môi trường
  SEED_PASSWORD. Không in ra.
#>
[CmdletBinding()]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$SeedPassword = $env:SEED_PASSWORD
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
$fmt = [System.Globalization.CultureInfo]::InvariantCulture

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$osGw = "$Gateway/api/order-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("seed-orders-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

$CustomerEmail = 'mau.khach01@example.com'
$CustomerName = 'Trần Minh Khang'
$CustomerPhone = '0900300001'   # khách mẫu: 0900 3xx xxx (quán 0900 1xx xxx, chủ quán 0900 2xx xxx)

$results = New-Object System.Collections.Generic.List[object]
$script:orderIds = New-Object System.Collections.Generic.List[long]
$script:finalStatus = @{}
$customer = $null

# ---------------------------------------------------------------------------------------------------------------
# Hàm dùng chung (theo mẫu smoke-008.ps1)
# ---------------------------------------------------------------------------------------------------------------

function New-Key { return [guid]::NewGuid().ToString() }

function Write-TextFile([string]$Text, [string]$Ext = 'txt') {
    $path = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.' + $Ext)
    [System.IO.File]::WriteAllText($path, $Text, $utf8NoBom)
    return $path
}

# Gọi API bằng curl.exe, trả @{ Status; Text; Json; Error }. Thân là đối tượng (đổi sang JSON) hoặc chuỗi JSON.
# Nghỉ 150 ms sau mỗi lời gọi (D121).
function Invoke-Api {
    param([string]$Method = 'POST', [string]$Url, $Body = $null, $Account = $null, [hashtable]$Headers = @{})
    $id = [guid]::NewGuid().ToString('N')
    $outFile = Join-Path $tmpDir "$id.body"
    $curlArgs = @('-s', '-S', '-X', $Method, $Url, '-o', $outFile, '-w', '%{http_code}')
    if ($null -ne $Body) {
        $json = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Compress -Depth 6 }
        $curlArgs += @('-H', 'Content-Type: application/json', '--data-binary', ('@' + (Write-TextFile $json 'json')))
    }
    if ($null -ne $Account) { $curlArgs += @('-H', "Authorization: Bearer $($Account.Token)") }
    foreach ($k in $Headers.Keys) { $curlArgs += @('-H', ('@' + (Write-TextFile ("{0}: {1}" -f $k, $Headers[$k])))) }
    $meta = (& curl.exe @curlArgs)
    $curlExit = $LASTEXITCODE
    Start-Sleep -Milliseconds 150
    if ($curlExit -ne 0) {
        return @{ Status = 0; Text = ''; Json = $null; Error = "curl.exe thoát mã $curlExit khi gọi $Method $Url" }
    }
    $text = ''
    if (Test-Path -LiteralPath $outFile) { $text = [System.IO.File]::ReadAllText($outFile, [System.Text.Encoding]::UTF8) }
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{') -or $trimmed.StartsWith('[')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = [int]([string]$meta).Trim(); Text = $text; Json = $parsed; Error = $null }
}

function Add-Result([string]$Step, [bool]$Ok, [string]$Detail = '') {
    $results.Add([pscustomobject]@{ Step = $Step; Ok = $Ok; Detail = $Detail }) | Out-Null
    $mark = if ($Ok) { 'ĐẠT' } else { 'TRƯỢT' }
    $color = if ($Ok) { 'Green' } else { 'Red' }
    $line = "  [$mark] $Step"
    if ($Detail) { $line += "  ($Detail)" }
    Write-Host $line -ForegroundColor $color
}

function Describe($Response) {
    if ($Response.Error) { return $Response.Error }
    $code = if ($Response.Json -and $Response.Json.code) { " $($Response.Json.code)" } else { '' }
    return "mã $($Response.Status)$code"
}

function Stop-Run([int]$Code, [string]$Message) {
    Write-Host $Message -ForegroundColor Red
    Remove-Item -LiteralPath $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    exit $Code
}

# POST có mật khẩu (đăng nhập, đăng ký): thân chỉ nằm trong bộ nhớ, KHÔNG ghi ra tệp tạm như Invoke-Api.
# Trả cùng dạng @{ Status; Text; Json; Error }. Chạy được trên PowerShell 5.1 và 7.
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
            Start-Sleep -Milliseconds 150
            return @{ Status = 0; Text = ''; Json = $null; Error = "không gọi được POST ${Url}: $($_.Exception.Message)" }
        }
        $status = [int]$_.Exception.Response.StatusCode
        if ($_.ErrorDetails) { $text = [string]$_.ErrorDetails.Message }
        # PowerShell 5.1: ErrorDetails có thể rỗng; đọc thân lỗi từ luồng phản hồi.
        if (-not $text -and $_.Exception.Response.PSObject.Methods['GetResponseStream']) {
            try {
                $text = (New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream(), [System.Text.Encoding]::UTF8)).ReadToEnd()
            } catch { $text = '' }
        }
    }
    Start-Sleep -Milliseconds 150
    $parsed = $null
    $trimmed = $text.Trim()
    if ($trimmed.StartsWith('{')) { try { $parsed = $text | ConvertFrom-Json } catch { $parsed = $null } }
    return @{ Status = $status; Text = $text; Json = $parsed; Error = $null }
}

function Login([string]$Email, [string]$Pass) {
    return Invoke-SecretPost "$idGw/auth/login" ([ordered]@{ email = $Email; password = $Pass })
}

# Tìm món còn bán theo tên trong thực đơn công khai. Trả @{ Found = @{ tên = món }; Missing = @(tên) }.
function Find-Dishes([long]$RestaurantId, [string[]]$Names) {
    $menu = Invoke-Api -Method GET -Url "$rsGw/restaurants/$RestaurantId/menu"
    $found = @{}
    $missing = New-Object System.Collections.Generic.List[string]
    if ($menu.Status -ne 200) {
        foreach ($n in $Names) { $missing.Add("$n (không đọc được thực đơn: $(Describe $menu))") }
        return @{ Found = $found; Missing = $missing }
    }
    foreach ($n in $Names) {
        $hit = $null
        foreach ($group in @($menu.Json.categories)) {
            foreach ($dish in @($group.dishes)) {
                if (([string]$dish.name).Trim() -eq $n -and $dish.available -eq $true) { $hit = $dish; break }
            }
            if ($hit) { break }
        }
        if ($hit) { $found[$n] = $hit } else { $missing.Add($n) }
    }
    return @{ Found = $found; Missing = $missing }
}

# Một đơn: xóa giỏ, thêm từng dòng, đọc tổng, đặt hàng COD với Idempotency-Key mới. Trả id đơn hoặc $null.
function New-SampleOrder([string]$Label, $Lines, [string]$DeliveryNote) {
    $clear = Invoke-Api -Method DELETE -Url "$osGw/cart" -Account $customer
    if ($clear.Status -ne 200 -and $clear.Status -ne 204) { Add-Result "$Label – xóa giỏ" $false (Describe $clear); return $null }
    foreach ($line in $Lines) {
        $body = [ordered]@{ dishId = [long]$line.Dish.id; quantity = [int]$line.Quantity }
        if ($line.Note) { $body.note = $line.Note }
        $add = Invoke-Api -Url "$osGw/cart/items" -Body $body -Account $customer
        if ($add.Status -ne 200) { Add-Result "$Label – thêm $($line.Dish.name)" $false (Describe $add); return $null }
    }
    $cart = Invoke-Api -Method GET -Url "$osGw/cart" -Account $customer
    if ($cart.Status -ne 200) { Add-Result "$Label – đọc giỏ" $false (Describe $cart); return $null }
    $body = [ordered]@{
        paymentMethod = 'COD'; expectedTotal = [long]$cart.Json.total
        recipientName = $CustomerName; recipientPhone = '0900 300 001'
        deliveryStreet = '18 Nguyễn Thị Minh Khai'; deliveryWard = 'Phường Đa Kao'; deliveryProvince = 'TP. Hồ Chí Minh'
    }
    if ($DeliveryNote) { $body.deliveryNote = $DeliveryNote }
    $placed = Invoke-Api -Url "$osGw/orders" -Body $body -Account $customer -Headers @{ 'Idempotency-Key' = (New-Key) }
    if ($placed.Status -ne 201) { Add-Result "$Label – đặt hàng" $false (Describe $placed); return $null }
    $orderId = [long]$placed.Json.id
    $script:orderIds.Add($orderId)
    $script:finalStatus[$orderId] = [string]$placed.Json.status
    Add-Result "$Label – đặt đơn $($placed.Json.orderCode) (id $orderId)" ($placed.Json.status -eq 'PENDING_CONFIRMATION') "tổng $($placed.Json.totalAmount) đồng"
    return $orderId
}

# Đưa đơn đi tiếp theo danh sách bước của quán; dừng ở bước đầu tiên lỗi.
function Move-Order($Owner, [long]$OrderId, [string[]]$Actions, [string]$RejectReason = '') {
    foreach ($action in $Actions) {
        $body = if ($action -eq 'reject') { [ordered]@{ reason = $RejectReason } } else { $null }
        $r = Invoke-Api -Url "$osGw/merchant/orders/$OrderId/$action" -Body $body -Account $Owner
        if ($r.Status -ne 200) { Add-Result "Đơn id $OrderId – $action" $false (Describe $r); return }
        $script:finalStatus[$OrderId] = [string]$r.Json.status
    }
    Add-Result "Đơn id $OrderId – $($Actions -join ' → ')" $true $script:finalStatus[$OrderId]
}

function Cancel-ByCustomer([long]$OrderId, [string]$Reason) {
    $r = Invoke-Api -Url "$osGw/orders/$OrderId/cancel" -Body ([ordered]@{ reason = $Reason }) -Account $customer
    if ($r.Status -ne 200) { Add-Result "Đơn id $OrderId – khách hủy" $false (Describe $r); return }
    $script:finalStatus[$OrderId] = [string]$r.Json.status
    Add-Result "Đơn id $OrderId – khách hủy" ($r.Json.status -eq 'CANCELLED') "$($r.Json.status), $($r.Json.cancelReason)"
}

# ---------------------------------------------------------------------------------------------------------------
# Điều kiện tiên quyết
# ---------------------------------------------------------------------------------------------------------------
Write-Host '== Điều kiện, tài khoản, quán và món' -ForegroundColor Cyan
if ([string]::IsNullOrEmpty($SeedPassword)) { Stop-Run 2 'Thiếu mật khẩu dữ liệu mẫu: đặt SEED_PASSWORD hoặc -SeedPassword.' }
$health = Invoke-Api -Method GET -Url "$rsGw/restaurants?size=1"
if ($health.Status -ne 200) {
    Stop-Run 2 "Gateway $Gateway hoặc restaurant-service không trả lời danh sách quán công khai ($(Describe $health)). Dừng."
}

# Khách mẫu: đăng nhập; chưa có tài khoản (401) thì đăng ký rồi đăng nhập lại.
$login = Login $CustomerEmail $SeedPassword
if ($login.Status -eq 401) {
    $reg = Invoke-SecretPost "$idGw/auth/register/customer" ([ordered]@{ fullName = $CustomerName; email = $CustomerEmail; phone = $CustomerPhone; password = $SeedPassword })
    if ($reg.Status -ne 201) { Stop-Run 2 "Không đăng ký được $CustomerEmail ($(Describe $reg)). Nếu tài khoản đã có với mật khẩu khác, đặt lại SEED_PASSWORD đúng." }
    Add-Result "Đăng ký $CustomerEmail" $true "id $($reg.Json.id)"
    $login = Login $CustomerEmail $SeedPassword
}
if ($login.Status -ne 200 -or -not $login.Json.accessToken) { Stop-Run 2 "Không đăng nhập được $CustomerEmail ($(Describe $login))." }
if (-not (@($login.Json.user.roles) -contains 'CUSTOMER')) { Stop-Run 2 "$CustomerEmail không có vai trò CUSTOMER." }
$customer = @{ Email = $CustomerEmail; Id = [long]$login.Json.user.id; Token = [string]$login.Json.accessToken }
Add-Result "Đăng nhập $CustomerEmail" $true "id $($customer.Id)"

$owner1 = @{ Email = 'mau.quan01@example.com' }
$owner2 = @{ Email = 'mau.quan02@example.com' }
foreach ($acc in @($owner1, $owner2)) {
    $l = Login $acc.Email $SeedPassword
    if ($l.Status -ne 200 -or -not $l.Json.accessToken) { Stop-Run 2 "Không đăng nhập được $($acc.Email) ($(Describe $l)). Đã chạy scripts/seed-sample-data.ps1 chưa?" }
    $acc.Token = [string]$l.Json.accessToken
    $me = Invoke-Api -Method GET -Url "$rsGw/restaurants/me" -Account $acc
    if ($me.Status -ne 200 -or -not $me.Json.id) { Stop-Run 2 "Không đọc được quán của $($acc.Email) ($(Describe $me))." }
    $acc.RestaurantId = [long]$me.Json.id
    $acc.RestaurantName = [string]$me.Json.name
    Add-Result "Quán của $($acc.Email)" $true "id $($acc.RestaurantId), $($acc.RestaurantName)"
}

$menu1 = Find-Dishes $owner1.RestaurantId @('Cơm niêu cá kho tộ', 'Canh chua cá lóc', 'Trà tắc mật ong')
$menu2 = Find-Dishes $owner2.RestaurantId @('Phở bò tái nạm', 'Bún bò Huế giò heo')
$missing = @($menu1.Missing) + @($menu2.Missing)
if ($missing.Count -gt 0) {
    Write-Host 'Thiếu món còn bán (available = true) theo tên:' -ForegroundColor Red
    foreach ($m in $missing) { Write-Host "  - $m" -ForegroundColor Red }
    Remove-Item -LiteralPath $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    exit 1
}
$comNieu = $menu1.Found['Cơm niêu cá kho tộ']
$canhChua = $menu1.Found['Canh chua cá lóc']
$traTac = $menu1.Found['Trà tắc mật ong']
$pho = $menu2.Found['Phở bò tái nạm']
$bunBo = $menu2.Found['Bún bò Huế giò heo']
Add-Result 'Đủ 5 món còn bán' $true ((@($comNieu, $canhChua, $traTac, $pho, $bunBo) | ForEach-Object { "$($_.name) #$($_.id)" }) -join '; ')

# Ghi chú dài cho một đơn ở quán 1 (giới hạn: ghi chú món 200, ghi chú giao hàng 255).
$LongItemNote = 'Cho mình ít cay, nước kho để riêng ra hộp nhỏ giúp mình nhé. Cơm niêu đừng cạo phần cháy vì mình thích ăn cháy giòn. Nếu hết cá basa thì đổi sang cá lóc cũng được, cảm ơn quán nhiều.'
$LongDeliveryNote = 'Giao tới cổng sau của tòa nhà, gọi trước 5 phút để mình xuống lấy. Bảo vệ không cho xe máy vào sân nên anh tài xế vui lòng đứng chờ ở trạm xe buýt đối diện. Nếu không gọi được thì gửi lễ tân tầng trệt giúp mình.'
if ($LongItemNote.Length -ge 200 -or $LongDeliveryNote.Length -ge 255) {
    Stop-Run 2 "Ghi chú mẫu quá dài (món $($LongItemNote.Length)/200, giao hàng $($LongDeliveryNote.Length)/255)."
}

# ---------------------------------------------------------------------------------------------------------------
# 12 đơn. Tạo theo thứ tự cũ → mới: đơn hoàn tất trước, đơn chờ xác nhận sau cùng (đứng đầu danh sách "Đơn của tôi").
# ---------------------------------------------------------------------------------------------------------------
$flow = @{
    Completed  = @('confirm', 'start-preparing', 'start-delivering', 'complete')
    Delivering = @('confirm', 'start-preparing', 'start-delivering')
    Preparing  = @('confirm', 'start-preparing')
    Confirmed  = @('confirm')
}
function L($Dish, [int]$Quantity, [string]$Note = '') { return @{ Dish = $Dish; Quantity = $Quantity; Note = $Note } }

Write-Host ''
Write-Host '== Tạo và đưa đơn tới trạng thái' -ForegroundColor Cyan
try {
    $id = New-SampleOrder 'Đơn 1 (quán 1, hoàn tất)' @((L $comNieu 2), (L $traTac 2 'ít đá')) ''
    if ($id) { Move-Order $owner1 $id $flow.Completed }
    $id = New-SampleOrder 'Đơn 2 (quán 2, hoàn tất)' @((L $pho 1 'không hành'), (L $bunBo 1)) 'Gọi trước khi tới'
    if ($id) { Move-Order $owner2 $id $flow.Completed }
    $id = New-SampleOrder 'Đơn 3 (quán 1, hoàn tất)' @((L $canhChua 1), (L $comNieu 1)) ''
    if ($id) { Move-Order $owner1 $id $flow.Completed }
    $id = New-SampleOrder 'Đơn 4 (quán 2, quán từ chối)' @((L $bunBo 2)) ''
    if ($id) { Move-Order $owner2 $id @('reject') 'Quán hết giò heo cho hôm nay, mong bạn thông cảm' }
    $id = New-SampleOrder 'Đơn 5 (quán 1, quán từ chối)' @((L $comNieu 3)) ''
    if ($id) { Move-Order $owner1 $id @('reject') 'Quán sắp đóng cửa, không kịp chuẩn bị đơn' }
    $id = New-SampleOrder 'Đơn 6 (quán 1, khách hủy)' @((L $traTac 1)) ''
    if ($id) { Cancel-ByCustomer $id 'Mình đặt nhầm địa chỉ giao hàng' }
    $id = New-SampleOrder 'Đơn 7 (quán 2, đang giao)' @((L $pho 2)) ''
    if ($id) { Move-Order $owner2 $id $flow.Delivering }
    $id = New-SampleOrder 'Đơn 8 (quán 1, đang giao)' @((L $comNieu 1), (L $canhChua 1)) 'Để ở quầy lễ tân'
    if ($id) { Move-Order $owner1 $id $flow.Delivering }
    $id = New-SampleOrder 'Đơn 9 (quán 2, đang chuẩn bị)' @((L $bunBo 1 'thêm rau sống'), (L $pho 1)) ''
    if ($id) { Move-Order $owner2 $id $flow.Preparing }
    $id = New-SampleOrder 'Đơn 10 (quán 1, quán đã xác nhận)' @((L $canhChua 2)) ''
    if ($id) { Move-Order $owner1 $id $flow.Confirmed }
    $id = New-SampleOrder 'Đơn 11 (quán 2, chờ xác nhận)' @((L $pho 1)) ''
    $id = New-SampleOrder 'Đơn 12 (quán 1, chờ xác nhận, ghi chú dài)' @((L $comNieu 1 $LongItemNote), (L $traTac 2)) $LongDeliveryNote
} catch {
    Add-Result 'Chạy hết không lỗi ngoài dự kiến' $false "$($_.Exception.GetType().Name): $($_.Exception.Message) (dòng $($_.InvocationInfo.ScriptLineNumber))"
}

# ---------------------------------------------------------------------------------------------------------------
# Kết quả
# ---------------------------------------------------------------------------------------------------------------
Remove-Item -LiteralPath $tmpDir -Recurse -Force -ErrorAction SilentlyContinue

$expected = [ordered]@{ PENDING_CONFIRMATION = 2; CONFIRMED = 1; PREPARING = 1; DELIVERING = 2; COMPLETED = 3; CANCELLED = 3 }
$counts = [ordered]@{}
foreach ($k in $expected.Keys) { $counts[$k] = @($script:finalStatus.Values | Where-Object { $_ -eq $k }).Count }

Write-Host ''
Write-Host '================ KẾT QUẢ ================' -ForegroundColor Cyan
Write-Host "Khách mẫu: $($customer.Email) (id $($customer.Id)); đơn tạo lần này: $($script:orderIds.Count)/12"
foreach ($k in $expected.Keys) {
    $ok = $counts[$k] -eq $expected[$k]
    Write-Host ("  {0,-21} {1} (mong đợi {2})" -f $k, $counts[$k], $expected[$k]) -ForegroundColor $(if ($ok) { 'Green' } else { 'Red' })
    if (-not $ok) { Add-Result "Số đơn $k" $false "$($counts[$k]) thay vì $($expected[$k])" }
}
if ($script:orderIds.Count -gt 0) { Write-Host "Mã đơn: $($script:orderIds -join ', ')" }

Write-Host ''
Write-Host 'Lệnh xóa MỌI đơn của khách mẫu (KHÔNG tự chạy; order_items và order_status_history xóa theo ON DELETE CASCADE):' -ForegroundColor Cyan
Write-Host ("  docker compose exec -T postgres psql -U order_svc -d order_db -c `"DELETE FROM outbox_events WHERE aggregate_type = 'Order' AND aggregate_id IN (SELECT id::text FROM orders WHERE customer_id = {0}); DELETE FROM orders WHERE customer_id = {0};`"" -f $customer.Id)

$fail = @($results | Where-Object { -not $_.Ok }).Count
Write-Host ''
Write-Host ("TỔNG KẾT: {0} bước, {1} trượt" -f $results.Count, $fail) -ForegroundColor $(if ($fail -eq 0) { 'Green' } else { 'Red' })
if ($fail -gt 0) { exit 1 }
exit 0
