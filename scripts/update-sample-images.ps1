<#
.SYNOPSIS
  Thay ảnh món, logo và ảnh bìa của quán mẫu 1–11 ngay tại chỗ, đi qua API của Gateway.

.DESCRIPTION
  Dùng sau khi thêm hoặc đổi ảnh trong scripts/seed/anh/ mà dữ liệu mẫu đã có sẵn. Script chỉ sửa món và quán đang có: mã quán, mã
  món, đơn hàng cũ và phiên Flash Sale giữ nguyên. KHÔNG xóa rồi tạo lại, KHÔNG ghi thẳng vào database.

  Phạm vi: tài khoản mau.quan01@example.com … mau.quan11@example.com; chỉ món có tên khớp mảng $Restaurants của
  seed-sample-data.ps1 VÀ có ảnh thật trên đĩa. Món khác, món đã bị gỡ (REMOVED) và món thiếu ảnh được bỏ qua.

  Danh sách quán và các hàm gọi API được đọc thẳng từ seed-sample-data.ps1 (phân tích cú pháp, không chạy tệp đó) nên chỉ có một
  nguồn dữ liệu mẫu.

  Sửa ảnh món luôn đưa món về PENDING, nên script đưa món trở lại trạng thái duyệt cũ:
    APPROVED  chủ quán đổi ảnh, Admin duyệt lại;
    REJECTED  chủ quán đổi ảnh, Admin từ chối lại với đúng lý do cũ;
    PENDING   món đang khóa sửa: Admin tạm từ chối, chủ quán đổi ảnh, món về lại PENDING.
  Tên và mô tả đang có được gửi lại nguyên văn. Trong vài giây chờ duyệt lại, món không hiện với khách.
  KHÔNG chạy khi có phiên Flash Sale đang mở hoặc sắp mở trong khoảng 10 phút tới: lúc nạp phiên, món chưa duyệt bị bỏ qua.

  Chạy lại được nhiều lần: ảnh đang dùng giống từng byte với tệp trên đĩa thì bỏ qua. Nếu lần trước dừng giữa chừng thì chạy lại sẽ
  làm nốt, và món đang dở được đưa về trạng thái ghi trong $Restaurants.

  Cuối mỗi quán, script so tên, mô tả, giá, danh mục, còn/hết món và trạng thái duyệt của mọi món trước và sau khi chạy. Có khác biệt
  hoặc có lỗi thì in ra và thoát mã 1.

  Điều kiện: hạ tầng và ba service (api-gateway, identity-service, restaurant-service) đang chạy. Script KHÔNG tự khởi động service.

  Chế độ -WhatIf: chỉ in kế hoạch từ dữ liệu trên đĩa; không gọi API, không ghi gì, không cần mật khẩu.

.PARAMETER Gateway
  Địa chỉ Gateway. Mặc định http://localhost:8080.

.PARAMETER SeedPassword
  Mật khẩu chung của các tài khoản chủ quán mẫu. Mặc định biến môi trường SEED_PASSWORD. Không được in ra.

.PARAMETER AdminPassword
  Mật khẩu của Admin có sẵn (admin@giaodoan.local). Mặc định biến môi trường SMOKE_ADMIN_PASSWORD. Không được in ra.

.EXAMPLE
  .\scripts\update-sample-images.ps1 -WhatIf
  .\scripts\update-sample-images.ps1
#>
[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [string]$Gateway = 'http://localhost:8080',
    [string]$SeedPassword = $env:SEED_PASSWORD,
    [string]$AdminPassword = $env:SMOKE_ADMIN_PASSWORD
)

$isPlan = [bool]$WhatIfPreference
$WhatIfPreference = $false            # để New-Item, Remove-Item bên dưới vẫn chạy thật; chế độ xem kế hoạch tự xử lý bằng $isPlan
$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $repoRoot
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = New-Object System.Text.UTF8Encoding($false)

$idGw = "$Gateway/api/identity-service"
$rsGw = "$Gateway/api/restaurant-service"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$seedImgDir = Join-Path $PSScriptRoot 'seed/anh'
$adminEmail = 'admin@giaodoan.local'
$MiB = 1048576

# Lý do khi Admin tạm từ chối món PENDING để mở khóa sửa. Chuỗi này cũng là dấu nhận biết: lần chạy sau gặp món REJECTED mang đúng
# lý do này thì biết đó là món dở dang của script, không phải món bị từ chối thật.
$unlockReason = 'Tạm từ chối để thay ảnh món mẫu (update-sample-images.ps1)'

# ---------------------------------------------------------------------------------------------------------------
# Lấy dữ liệu mẫu và hàm dùng chung từ seed-sample-data.ps1
# ---------------------------------------------------------------------------------------------------------------

# Trả mã nguồn của các biến và hàm được nêu tên (chỉ ở cấp ngoài cùng của tệp); thiếu mục nào thì dừng.
function Get-SeedSource([string[]]$Variables, [string[]]$Functions) {
    $path = Join-Path $PSScriptRoot 'seed-sample-data.ps1'
    $tokens = $null; $parseErrors = $null
    $ast = [System.Management.Automation.Language.Parser]::ParseFile($path, [ref]$tokens, [ref]$parseErrors)
    if ($parseErrors.Count -gt 0) { throw "seed-sample-data.ps1 có lỗi cú pháp: $($parseErrors[0].Message)" }
    $statements = $ast.EndBlock.Statements
    $parts = New-Object System.Collections.Generic.List[string]
    foreach ($v in $Variables) {
        $hit = @($statements | Where-Object { $_ -is [System.Management.Automation.Language.AssignmentStatementAst] -and $_.Left.Extent.Text -eq ('$' + $v) })
        if ($hit.Count -ne 1) { throw "Không tìm thấy đúng một phép gán `$$v trong seed-sample-data.ps1 (có $($hit.Count))." }
        $parts.Add($hit[0].Extent.Text)
    }
    foreach ($f in $Functions) {
        $hit = @($statements | Where-Object { $_ -is [System.Management.Automation.Language.FunctionDefinitionAst] -and $_.Name -eq $f })
        if ($hit.Count -ne 1) { throw "Không tìm thấy đúng một hàm $f trong seed-sample-data.ps1 (có $($hit.Count))." }
        $parts.Add($hit[0].Extent.Text)
    }
    return ($parts -join "`n`n")
}

. ([scriptblock]::Create((Get-SeedSource -Variables @('longDishName', 'Restaurants') -Functions @(
                'Get-DishSpec', 'ConvertTo-Slug', 'Get-RealImagePath', 'Write-Grid', 'Write-TextFile', 'Invoke-Curl', 'Invoke-Api',
                'Invoke-Multipart', 'Assert-Status', 'Get-Login', 'Get-MyRestaurant', 'Get-OwnDishes'))))

# ---------------------------------------------------------------------------------------------------------------
# Ảnh trên đĩa
# ---------------------------------------------------------------------------------------------------------------

# Trả @{ Path; Type } nếu tệp là JPEG hoặc PNG theo nội dung và không quá 5 MiB; ngược lại cảnh báo và trả $null.
function Get-ImageFile([string]$FullPath) {
    $bytes = [System.IO.File]::ReadAllBytes($FullPath)
    $type = $null
    if ($bytes.Length -ge 3 -and $bytes[0] -eq 0xFF -and $bytes[1] -eq 0xD8 -and $bytes[2] -eq 0xFF) { $type = 'image/jpeg' }
    elseif ($bytes.Length -ge 8 -and $bytes[0] -eq 0x89 -and $bytes[1] -eq 0x50 -and $bytes[2] -eq 0x4E -and $bytes[3] -eq 0x47) { $type = 'image/png' }
    if (-not $type -or $bytes.Length -gt (5 * $MiB)) {
        Write-Host "    ! Ảnh '$FullPath' không phải JPEG/PNG hợp lệ hoặc quá 5 MiB; bỏ qua." -ForegroundColor DarkYellow
        return $null
    }
    return @{ Path = $FullPath; Type = $type }
}

# Việc cần làm của một quán, tính từ $Restaurants và ảnh trên đĩa. Dishes: tên món -> @{ Spec; Image }.
function Get-RestaurantWork($R) {
    $work = @{ N = [int]$R.N; Name = $R.Name; Email = ('mau.quan{0:00}@example.com' -f $R.N); Label = "quán $($R.N) ($($R.Name))"
        Dishes = @{}; Order = @(); NoImage = @(); Excluded = @(); Media = @() }
    foreach ($d in $R.Dishes) {
        $spec = Get-DishSpec $d
        if ($spec.Delete) { $work.Excluded += "$($spec.Name) (đã xóa mềm)"; continue }
        if ($spec.State -eq 'REMOVED') { $work.Excluded += "$($spec.Name) (đã bị gỡ)"; continue }
        $path = Get-RealImagePath $spec.Name
        $image = $(if ($path) { Get-ImageFile $path } else { $null })
        if ($null -eq $image) { $work.NoImage += $spec.Name; continue }
        $work.Dishes[$spec.Name] = @{ Spec = $spec; Image = $image }
        $work.Order += $spec.Name
    }
    foreach ($m in @(@{ Slot = 'logo'; File = 'logo'; Flag = 'hasLogo'; Text = 'logo' }, @{ Slot = 'cover'; File = 'bia'; Flag = 'hasCover'; Text = 'ảnh bìa' })) {
        $path = Join-Path $seedImgDir ('quan/quan-{0:00}-{1}.jpg' -f $R.N, $m.File)
        if (-not (Test-Path -LiteralPath $path)) { continue }
        $image = Get-ImageFile $path
        if ($image) { $work.Media += @{ Slot = $m.Slot; Flag = $m.Flag; Text = $m.Text; Image = $image } }
    }
    return $work
}

$works = @($Restaurants | Where-Object { $_.N -ge 1 -and $_.N -le 11 -and -not $_.PendingOnly } | ForEach-Object { Get-RestaurantWork $_ })

# ---------------------------------------------------------------------------------------------------------------
# Kế hoạch (-WhatIf)
# ---------------------------------------------------------------------------------------------------------------

function Write-Plan {
    Write-Host ''
    Write-Host '== KẾ HOẠCH (-WhatIf): không gọi API, không đổi gì ==' -ForegroundColor Yellow
    $rows = foreach ($w in $works) {
        $states = @($w.Order | ForEach-Object { $w.Dishes[$_].Spec.State })
        [pscustomobject]@{
            So = $w.N; Quan = $w.Name; TaiKhoan = $w.Email; DoiAnh = $states.Count
            DuyetLai = @($states | Where-Object { $_ -eq 'APPROVED' }).Count
            TuChoiLai = @($states | Where-Object { $_ -eq 'REJECTED' }).Count
            VeChoDuyet = @($states | Where-Object { $_ -eq 'PENDING' }).Count
            ThieuAnh = $w.NoImage.Count; NgoaiPhamVi = $w.Excluded.Count
            AnhQuan = $(if ($w.Media.Count -gt 0) { ($w.Media | ForEach-Object { $_.Text }) -join ' + ' } else { 'không có' })
        }
    }
    Write-Grid $rows @('So', 'Quan', 'TaiKhoan', 'DoiAnh', 'DuyetLai', 'TuChoiLai', 'VeChoDuyet', 'ThieuAnh', 'NgoaiPhamVi', 'AnhQuan')
    $sum = @{}
    foreach ($c in @('DoiAnh', 'DuyetLai', 'TuChoiLai', 'VeChoDuyet', 'ThieuAnh', 'NgoaiPhamVi')) { $sum[$c] = ($rows | Measure-Object $c -Sum).Sum }
    $mediaCount = 0
    foreach ($w in $works) { $mediaCount += $w.Media.Count }
    Write-Host ''
    Write-Host ("Tổng: tối đa {0} ảnh món ({1} duyệt lại, {2} từ chối lại, {3} về chờ duyệt) và {4} ảnh quán." -f $sum.DoiAnh, $sum.DuyetLai, $sum.TuChoiLai, $sum.VeChoDuyet, $mediaCount)
    Write-Host 'Trạng thái ở trên lấy từ $Restaurants. Khi chạy thật, script đọc trạng thái đang có và bỏ qua ảnh đã giống từng byte.'
    foreach ($w in $works) {
        $special = @($w.Order | Where-Object { $w.Dishes[$_].Spec.State -eq 'REJECTED' })
        foreach ($name in $special) { Write-Host ("  Quán {0:00}: từ chối lại '{1}', lý do: {2}" -f $w.N, $name, $w.Dishes[$name].Spec.Reason) }
    }
    if ($sum.ThieuAnh -gt 0) {
        Write-Host ''
        Write-Host 'Món bỏ qua vì chưa có ảnh trên đĩa (giữ ảnh đang dùng):'
        foreach ($w in $works) { foreach ($name in $w.NoImage) { Write-Host ("  Quán {0:00}: {1}" -f $w.N, $name) } }
    }
    if ($sum.NgoaiPhamVi -gt 0) {
        Write-Host 'Món ngoài phạm vi:'
        foreach ($w in $works) { foreach ($name in $w.Excluded) { Write-Host ("  Quán {0:00}: {1}" -f $w.N, $name) } }
    }
    Write-Host ''
    Write-Host ("Mật khẩu: SEED_PASSWORD/-SeedPassword {0}; SMOKE_ADMIN_PASSWORD/-AdminPassword {1} (không hiển thị giá trị). Khi chạy thật thiếu một trong hai là dừng." -f $(if ($SeedPassword) { 'đã có' } else { 'CHƯA CÓ' }), $(if ($AdminPassword) { 'đã có' } else { 'CHƯA CÓ' }))
}

if ($isPlan) {
    Write-Plan
    Write-Host '(-WhatIf: chưa đổi gì)' -ForegroundColor Green
    exit 0
}

# ---------------------------------------------------------------------------------------------------------------
# Từ đây là chạy thật
# ---------------------------------------------------------------------------------------------------------------

if ([string]::IsNullOrEmpty($SeedPassword)) { Write-Host 'Thiếu mật khẩu chủ quán mẫu: đặt biến môi trường SEED_PASSWORD hoặc truyền -SeedPassword.' -ForegroundColor Red; exit 2 }
if ([string]::IsNullOrEmpty($AdminPassword)) { Write-Host 'Thiếu mật khẩu Admin: đặt biến môi trường SMOKE_ADMIN_PASSWORD hoặc truyền -AdminPassword.' -ForegroundColor Red; exit 2 }

$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("update-images-" + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmpDir | Out-Null

# Đăng nhập; sai thì ném lỗi (script này không bao giờ tạo tài khoản).
function Get-Session([string]$Email, [string]$Pass) {
    $l = Get-Login $Email $Pass
    if ($l.Error) { throw "Đăng nhập ${Email}: $($l.Error)" }
    if ($l.Status -ne 200 -or -not $l.Json.accessToken) { throw "Không đăng nhập được $Email (mã $($l.Status)); kiểm tra mật khẩu và dữ liệu mẫu đã tạo chưa." }
    return @{ Email = $Email; Token = [string]$l.Json.accessToken }
}

# Tải ảnh đang dùng rồi so từng byte với tệp trên đĩa. Tệp ảnh đã mất trong kho (500 IMAGE_FILE_MISSING) được coi là khác.
function Test-SameImage($Account, [string]$Url, [string]$LocalPath, [string]$What) {
    for ($attempt = 1; $attempt -le 5; $attempt++) {
        $outFile = Join-Path $tmpDir ([guid]::NewGuid().ToString('N') + '.img')
        $status = [string](& curl.exe -s -S -o $outFile -w '%{http_code}' -H "Authorization: Bearer $($Account.Token)" $Url)
        $exit = $LASTEXITCODE
        Start-Sleep -Milliseconds 130
        if ($exit -ne 0) { throw "Tải ảnh đang dùng của ${What}: curl.exe thoát mã $exit" }
        if ($status -ne '429') { break }
        Start-Sleep -Seconds (2 * $attempt)
    }
    try {
        if ($status -eq '200') { return (Get-FileHash -LiteralPath $outFile -Algorithm SHA256).Hash -eq (Get-FileHash -LiteralPath $LocalPath -Algorithm SHA256).Hash }
        if ($status -eq '500' -and [System.IO.File]::ReadAllText($outFile).Contains('IMAGE_FILE_MISSING')) { return $false }
        throw "Tải ảnh đang dùng của ${What}: mã $status"
    }
    finally { Remove-Item -LiteralPath $outFile -Force -ErrorAction SilentlyContinue }
}

function Get-OwnDish($Account, [long]$Id) {
    return (Assert-Status (Invoke-Api -Method GET -Url "$rsGw/restaurants/me/dishes/$Id" -Account $Account) @(200) "Xem món $Id").Json
}

function Deny-Dish($Admin, [long]$Id, [string]$Reason, [string]$What) {
    Assert-Status (Invoke-Api -Url "$rsGw/admin/dishes/$Id/reject" -Account $Admin -Body ([ordered]@{ reason = $Reason })) @(200) "Từ chối $What" | Out-Null
}

# Trạng thái cuối cần đạt của một món: @{ State; Reason }, hoặc $null nếu không được đụng tới (REMOVED).
# Món PENDING và món mang lý do tạm từ chối có thể là phần dở của lần chạy trước nên lấy theo $Restaurants; còn lại giữ như đang có.
function Get-TargetState($Dish, $Spec) {
    switch ([string]$Dish.approvalStatus) {
        'APPROVED' { return @{ State = 'APPROVED'; Reason = '' } }
        'PENDING' { return @{ State = $Spec.State; Reason = $Spec.Reason } }
        'REJECTED' {
            if ([string]$Dish.reviewNote -ceq $unlockReason) { return @{ State = $Spec.State; Reason = $Spec.Reason } }
            return @{ State = 'REJECTED'; Reason = [string]$Dish.reviewNote }
        }
        default { return $null }
    }
}

# Đổi ảnh một món rồi đưa về trạng thái $Target. Trả 'đổi ảnh', 'khôi phục trạng thái' hoặc 'đã giống'.
function Update-DishImage($Admin, $Owner, [long]$Id, $Image, $Target) {
    $dish = Get-OwnDish $Owner $Id
    $what = "món '$($dish.name)'"
    $status = [string]$dish.approvalStatus
    $same = Test-SameImage $Owner "$rsGw/restaurants/me/dishes/$Id/image" $Image.Path $what
    $result = 'đã giống'

    # Món đang REJECTED mà đích không phải REJECTED: chỉ có gửi lại mới đưa món về PENDING, kể cả khi ảnh đã giống.
    if (-not $same -or ($status -eq 'REJECTED' -and $Target.State -ne 'REJECTED')) {
        if ($status -eq 'PENDING') { Deny-Dish $Admin $Id $unlockReason "tạm $what" }
        $dish = Get-OwnDish $Owner $Id           # đọc lại để lấy version, tên và mô tả ngay trước khi ghi
        $fields = [ordered]@{ version = [string]$dish.version; name = [string]$dish.name }
        if ($null -ne $dish.description) { $fields['description'] = [string]$dish.description }
        $put = Invoke-Multipart -Method PUT -Url "$rsGw/restaurants/me/dishes/$Id" -Fields $fields -Files ([ordered]@{ image = @{ Path = $Image.Path; Type = $Image.Type } }) -Account $Owner
        $status = [string](Assert-Status $put @(200) "Đổi ảnh $what").Json.approvalStatus
        $result = 'đổi ảnh'
    }
    if ($status -eq 'PENDING' -and $Target.State -ne 'PENDING') {
        if ($Target.State -eq 'APPROVED') { Assert-Status (Invoke-Api -Url "$rsGw/admin/dishes/$Id/approve" -Account $Admin) @(200) "Duyệt lại $what" | Out-Null }
        else { Deny-Dish $Admin $Id $Target.Reason $what }
        if ($result -eq 'đã giống') { $result = 'khôi phục trạng thái' }
    }
    return $result
}

# Đặt logo và ảnh bìa nếu khác tệp trên đĩa. Trả danh sách ảnh đã đổi.
function Update-RestaurantMedia($Owner, $Work) {
    $done = New-Object System.Collections.Generic.List[string]
    foreach ($m in $Work.Media) {
        $url = "$rsGw/restaurants/me/$($m.Slot)"
        $rest = Get-MyRestaurant $Owner
        if ($rest.($m.Flag) -and (Test-SameImage $Owner $url $m.Image.Path "$($m.Text) $($Work.Label)")) { continue }
        $rest = Get-MyRestaurant $Owner          # đọc lại để lấy version ngay trước khi ghi
        $put = Invoke-Multipart -Method PUT -Url $url -Fields ([ordered]@{ version = [string]$rest.version }) -Files ([ordered]@{ image = @{ Path = $m.Image.Path; Type = $m.Image.Type } }) -Account $Owner
        Assert-Status $put @(200) "Đặt $($m.Text) của $($Work.Label)" | Out-Null
        $done.Add($m.Text)
    }
    return ,$done.ToArray()
}

# So danh sách món trước và sau. $Targets: mã món -> trạng thái cần đạt; món không có trong đó phải giữ nguyên trạng thái cũ.
function Compare-Dishes($Before, $After, $Targets) {
    $diff = New-Object System.Collections.Generic.List[string]
    $afterById = @{}
    foreach ($d in $After) { $afterById[[long]$d.id] = $d }
    foreach ($b in $Before) {
        $id = [long]$b.id
        $tag = "món $id '$($b.name)'"
        if (-not $afterById.ContainsKey($id)) { $diff.Add("${tag}: không còn trong danh sách"); continue }
        $a = $afterById[$id]
        $afterById.Remove($id)
        foreach ($p in @('name', 'description', 'price', 'categoryId', 'available')) {
            if ([string]$b.$p -cne [string]$a.$p) { $diff.Add("${tag}: $p trước '$($b.$p)', sau '$($a.$p)'") }
        }
        $state = [string]$b.approvalStatus; $note = [string]$b.reviewNote
        if ($Targets.ContainsKey($id)) { $state = $Targets[$id].State; $note = $Targets[$id].Reason }
        if ([string]$a.approvalStatus -cne $state) { $diff.Add("${tag}: trạng thái duyệt cần $state, đang $($a.approvalStatus)") }
        elseif ([string]$a.reviewNote -cne $note) { $diff.Add("${tag}: lý do cần '$note', đang '$($a.reviewNote)'") }
    }
    foreach ($id in $afterById.Keys) { $diff.Add("món $id '$($afterById[$id].name)': mới xuất hiện trong lúc chạy") }
    return ,$diff.ToArray()
}

# Làm trọn một quán. Thêm lỗi và khác biệt vào $Problems, trả một dòng tóm tắt.
function Update-SampleRestaurant($Work, $Problems) {
    $row = [ordered]@{ So = $Work.N; Quan = $Work.Name; DoiAnh = 0; KhoiPhuc = 0; DaGiong = 0; BoQua = 0; AnhQuan = ''; Loi = 0; SoSanh = 'chưa so' }
    $before = $null; $targets = @{}
    $problemsAtStart = $Problems.Count
    try {
        # Đăng nhập lại Admin mỗi quán: access token chỉ sống 15 phút
        $admin = Get-Session $adminEmail $AdminPassword
        $owner = Get-Session $Work.Email $SeedPassword
        $rest = Get-MyRestaurant $owner
        if ($null -eq $rest) { throw 'tài khoản chưa có quán; chạy seed-sample-data.ps1 trước.' }
        if ($rest.approvalStatus -ne 'APPROVED') { throw "quán đang $($rest.approvalStatus), không sửa ảnh được." }
        $before = Get-OwnDishes $owner           # không bọc @(): hàm đã trả nguyên mảng

        $media = Update-RestaurantMedia $owner $Work
        $row.AnhQuan = $(if ($media.Count -gt 0) { 'đổi ' + ($media -join ', ') } elseif ($Work.Media.Count -gt 0) { 'đã giống' } else { 'không có tệp' })

        foreach ($d in $before) {
            $key = ([string]$d.name).Normalize()
            $target = $null
            if ($Work.Dishes.ContainsKey($key)) { $target = Get-TargetState $d $Work.Dishes[$key].Spec }
            if ($null -eq $target) { $row.BoQua++; continue }
            $targets[[long]$d.id] = $target
            try {
                switch (Update-DishImage $admin $owner ([long]$d.id) $Work.Dishes[$key].Image $target) {
                    'đổi ảnh' { $row.DoiAnh++ }
                    'khôi phục trạng thái' { $row.KhoiPhuc++ }
                    default { $row.DaGiong++ }
                }
            }
            catch {
                $Problems.Add("$($Work.Label): $($_.Exception.Message)")
                Write-Host "   LỖI: $($_.Exception.Message)" -ForegroundColor Red
            }
        }
        $have = @($before | ForEach-Object { ([string]$_.name).Normalize() })
        foreach ($name in $Work.Order) { if ($have -cnotcontains $name) { Write-Host "    ! Quán không có món '$name'; bỏ qua." -ForegroundColor DarkYellow } }
    }
    catch {
        $Problems.Add("$($Work.Label): $($_.Exception.Message)")
        Write-Host "   LỖI: $($_.Exception.Message)" -ForegroundColor Red
    }
    $row.Loi = $Problems.Count - $problemsAtStart

    if ($null -ne $before) {
        try {
            $diff = Compare-Dishes $before (Get-OwnDishes $owner) $targets
            $row.SoSanh = $(if ($diff.Count -eq 0) { 'khớp' } else { "$($diff.Count) khác biệt" })
            foreach ($line in $diff) {
                $Problems.Add("$($Work.Label): $line")
                Write-Host "   KHÁC: $line" -ForegroundColor Red
            }
        }
        catch {
            $Problems.Add("$($Work.Label): không so được trước và sau: $($_.Exception.Message)")
            Write-Host "   LỖI: không so được trước và sau: $($_.Exception.Message)" -ForegroundColor Red
        }
    }
    return [pscustomobject]$row
}

# --- Chạy -------------------------------------------------------------------------------------------------------

$summary = New-Object System.Collections.Generic.List[object]
$problems = New-Object System.Collections.Generic.List[string]
$clock = [System.Diagnostics.Stopwatch]::StartNew()

try {
    Write-Host '== update-sample-images.ps1: thay ảnh quán mẫu qua Gateway ==' -ForegroundColor Yellow
    # Dừng ngay nếu Admin không đăng nhập được, trước khi đổi bất cứ thứ gì
    try { Get-Session $adminEmail $AdminPassword | Out-Null }
    catch { Write-Host "$($_.Exception.Message) Chưa đổi gì." -ForegroundColor Red; exit 2 }

    foreach ($w in $works) {
        Write-Host ''
        Write-Host "-- $($w.Label)" -ForegroundColor Cyan
        $row = Update-SampleRestaurant $w $problems
        Write-Host ("   ảnh món: đổi {0}, khôi phục trạng thái {1}, đã giống {2}, bỏ qua {3}; ảnh quán: {4}; trước và sau: {5}" -f $row.DoiAnh, $row.KhoiPhuc, $row.DaGiong, $row.BoQua, $row.AnhQuan, $row.SoSanh)
        $summary.Add($row)
    }
}
finally {
    Remove-Item -LiteralPath $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
}

Write-Host ''
Write-Host '== TÓM TẮT ==' -ForegroundColor Yellow
Write-Grid $summary.ToArray() @('So', 'Quan', 'DoiAnh', 'KhoiPhuc', 'DaGiong', 'BoQua', 'AnhQuan', 'Loi', 'SoSanh')
Write-Host ("Thời gian: {0:N0} giây" -f $clock.Elapsed.TotalSeconds)
if ($problems.Count -gt 0) {
    Write-Host ''
    Write-Host "CÓ $($problems.Count) LỖI HOẶC KHÁC BIỆT (chạy lại script để làm nốt phần dở):" -ForegroundColor Red
    $problems | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
    exit 1
}
Write-Host 'Xong: mọi món giữ nguyên tên, mô tả, giá, danh mục, còn/hết món và trạng thái duyệt. Chạy lại là an toàn.' -ForegroundColor Green
exit 0
