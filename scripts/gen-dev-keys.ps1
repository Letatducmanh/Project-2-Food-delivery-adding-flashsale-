<#
.SYNOPSIS
  Sinh cặp khóa RSA 2048 cho môi trường dev vào thư mục secrets/ (không vào Git).

.DESCRIPTION
  - secrets/jwt-private.pem : khóa bí mật (PKCS#8). Chỉ identity-service (tính năng 002) đọc để ký token.
  - secrets/jwt-public.pem  : khóa công khai (X.509). api-gateway đọc để kiểm tra chữ ký.
  Dùng openssl của hệ thống nếu có trong PATH, nếu không thì dùng openssl đi kèm Git for Windows.
  KHÔNG ghi đè khóa đã có: muốn tạo lại thì xóa thư mục secrets/ trước.
  Khóa dev khác khóa demo/triển khai; không dùng lại khóa này ngoài máy dev.
#>
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$secretsDir = Join-Path $root 'secrets'
$privateKey = Join-Path $secretsDir 'jwt-private.pem'
$publicKey = Join-Path $secretsDir 'jwt-public.pem'

if ((Test-Path $privateKey) -or (Test-Path $publicKey)) {
    Write-Host "Đã có khóa trong $secretsDir, không ghi đè. Muốn tạo lại thì xóa thư mục secrets/ rồi chạy lại."
    exit 0
}

function Find-OpenSsl {
    $command = Get-Command openssl -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    $candidates = @(
        "$env:ProgramFiles\Git\usr\bin\openssl.exe",
        "$env:ProgramFiles\Git\mingw64\bin\openssl.exe",
        "${env:ProgramFiles(x86)}\Git\usr\bin\openssl.exe"
    )
    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) { return $candidate }
    }
    throw "Không tìm thấy openssl. Cài Git for Windows (kèm openssl) hoặc thêm openssl vào PATH."
}

$openssl = Find-OpenSsl
Write-Host "Dùng openssl: $openssl"

New-Item -ItemType Directory -Force -Path $secretsDir | Out-Null

& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out $privateKey
if ($LASTEXITCODE -ne 0) { throw "openssl genpkey thất bại (mã $LASTEXITCODE)" }

& $openssl pkey -in $privateKey -pubout -out $publicKey
if ($LASTEXITCODE -ne 0) { throw "openssl pkey thất bại (mã $LASTEXITCODE)" }

Write-Host "Đã tạo:"
Write-Host "  $privateKey  (khóa bí mật, KHÔNG chia sẻ)"
Write-Host "  $publicKey   (khóa công khai, api-gateway đọc)"
