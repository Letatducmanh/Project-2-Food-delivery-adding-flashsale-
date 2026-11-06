<#
.SYNOPSIS
  Kiểm tra hạ tầng dev của docker-compose (US1): 6 database, cách ly tài khoản, cổng mở ra ngoài,
  dữ liệu còn nguyên sau khi tắt/bật.

  Hai chế độ (FR-001): mặc định kỳ vọng 5 cổng (không có api-gateway trong Compose, gateway chạy
  từ máy host); -WithGateway bật profile `gateway` và kỳ vọng 6 cổng, gateway healthy.

.DESCRIPTION
  Chạy từ bất kỳ đâu; script tự chuyển về gốc kho mã và CHỈ thao tác trên compose project của dự án
  này (name: food-delivery trong docker-compose.yml). Không dùng `down -v`, không đụng container khác.
  Phần "dữ liệu còn nguyên" tắt rồi bật lại cả project; thêm -SkipRestart để bỏ qua phần này.
  Dấu thử được ghi vào database `postgres` (không phải database của service) để không làm schema
  của identity_db "không rỗng" trước khi Flyway chạy ở tính năng sau; xóa dấu thử khi xong.

  Mật khẩu dưới đây là mật khẩu dev theo mẫu <tên>_dev_pwd của database/postgres-init.
#>
[CmdletBinding()]
param([switch]$SkipRestart, [switch]$WithGateway)

$ErrorActionPreference = 'Continue'
Set-Location (Split-Path -Parent $PSScriptRoot)

# Profile chỉ áp dụng cho lệnh docker compose của script này (kể cả down/up khi kiểm dữ liệu)
if ($WithGateway) { $env:COMPOSE_PROFILES = 'gateway' } else { Remove-Item Env:COMPOSE_PROFILES -ErrorAction SilentlyContinue }

$script:failures = 0
function Pass([string]$message) { Write-Host "OK:   $message" -ForegroundColor Green }
function Fail([string]$message) { Write-Host "SAI:  $message" -ForegroundColor Red; $script:failures++ }

function Get-EnvValue([string]$name, [string]$default) {
    if (Test-Path '.env') {
        $line = Get-Content '.env' | Where-Object { $_ -match "^\s*$name\s*=" } | Select-Object -Last 1
        if ($line) { return ($line -split '=', 2)[1].Trim() }
    }
    return $default
}

# ---------------------------------------------------------------- 1. Sáu database
$services = @('identity', 'restaurant', 'order', 'payment', 'flashsale', 'notification')
$expectedDbs = $services | ForEach-Object { "${_}_db" } | Sort-Object
$inList = ($expectedDbs | ForEach-Object { "'$_'" }) -join ','
$actualDbs = @(docker compose exec -T postgres psql -U postgres -tAc "SELECT datname FROM pg_database WHERE datname IN ($inList) ORDER BY 1" |
    ForEach-Object { $_.Trim() } | Where-Object { $_ })
if (($actualDbs -join ',') -eq ($expectedDbs -join ',')) {
    Pass "Có đủ 6 database: $($actualDbs -join ', ')"
} else {
    Fail "Database không đúng. Mong đợi: $($expectedDbs -join ', '). Thực tế: $($actualDbs -join ', ')"
}

# ---------------------------------------------------------------- 2. Cách ly tài khoản
function Test-Connect([string]$service, [string]$database) {
    $secret = "${service}_dev_pwd"
    # -h postgres: nối qua mạng Compose (tên dịch vụ) nên máy chủ kiểm mật khẩu; qua 127.0.0.1 trong container thì pg_hba cho vào không cần mật khẩu
    docker compose exec -T -e "PGPASSWORD=$secret" postgres psql -h postgres -U "${service}_svc" -d $database -tAc "SELECT 1" 2>$null | Out-Null
    return ($LASTEXITCODE -eq 0)
}
foreach ($service in $services) {
    if (Test-Connect $service "${service}_db") {
        Pass "${service}_svc kết nối được ${service}_db"
    } else {
        Fail "${service}_svc KHÔNG kết nối được ${service}_db"
    }
    foreach ($other in $services) {
        if ($other -eq $service) { continue }
        if (Test-Connect $service "${other}_db") {
            Fail "${service}_svc kết nối được ${other}_db (phải bị từ chối)"
        }
    }
}
Pass "Đã kiểm 6 tài khoản: chỉ kết nối được database của chính mình"

# ---------------------------------------------------------------- 3. Cổng publish ra máy host
$expectedPorts = @(
    [int](Get-EnvValue 'EUREKA_PORT' '8761'),
    [int](Get-EnvValue 'POSTGRES_PORT' '5434'),
    [int](Get-EnvValue 'REDIS_HOST_PORT' '6380'),
    [int](Get-EnvValue 'KAFKA_PORT' '9094'),
    [int](Get-EnvValue 'KAFKA_UI_PORT' '8089')
)
if ($WithGateway) { $expectedPorts += [int](Get-EnvValue 'GATEWAY_PORT' '8080') }
$expectedPorts = $expectedPorts | Sort-Object
$portCount = $expectedPorts.Count
$published = @()
$nonLoopback = @()
docker ps --filter 'label=com.docker.compose.project=food-delivery' --format '{{.Names}}|{{.Ports}}' | ForEach-Object {
    foreach ($match in [regex]::Matches($_, '(?<ip>\d{1,3}(?:\.\d{1,3}){3}|\[[^\]]*\]):(?<host>\d+)->\d+/tcp')) {
        $published += [int]$match.Groups['host'].Value
        if ($match.Groups['ip'].Value -ne '127.0.0.1') { $nonLoopback += $match.Value }
    }
}
$published = $published | Sort-Object -Unique
if (($published -join ',') -eq ($expectedPorts -join ',')) {
    Pass "Chỉ publish đúng $portCount cổng: $($published -join ', ')"
} else {
    Fail "Cổng publish không đúng. Mong đợi: $($expectedPorts -join ', '). Thực tế: $($published -join ', ')"
}
if ($nonLoopback.Count -eq 0) {
    Pass "Mọi cổng chỉ bind 127.0.0.1"
} else {
    Fail "Có cổng không bind 127.0.0.1: $($nonLoopback -join '; ')"
}
if ($published -contains 8081) { Fail "Cổng quản trị 8081 bị publish ra ngoài" } else { Pass "Cổng quản trị 8081 không publish" }

# Mỗi cổng host phải nối được thật (chỉ nhìn danh sách publish chưa đủ)
foreach ($p in $expectedPorts) {
    $reachable = (Test-NetConnection -ComputerName 127.0.0.1 -Port $p -WarningAction SilentlyContinue -InformationLevel Quiet)
    if ($reachable) { Pass "Cổng host $p nối được" } else { Fail "Cổng host $p KHÔNG nối được" }
}

# ---------------------------------------------------------------- 3b. Bí mật trong container gateway (chỉ ở -WithGateway)
if ($WithGateway) {
    $secrets = @(docker compose exec -T api-gateway ls /run/secrets | ForEach-Object { $_.Trim() } | Where-Object { $_ })
    if (($secrets -join ',') -eq 'jwt-public.pem') {
        Pass "/run/secrets của api-gateway chỉ có jwt-public.pem"
    } else {
        Fail "/run/secrets của api-gateway không đúng. Thực tế: $($secrets -join ', ')"
    }
}

# ---------------------------------------------------------------- 4. Dữ liệu còn nguyên sau khi tắt/bật
if ($SkipRestart) {
    Write-Host "Bỏ qua phần tắt/bật (-SkipRestart)."
} else {
    $marker = [guid]::NewGuid().ToString()
    docker compose exec -T postgres psql -U postgres -d postgres -c "CREATE TABLE IF NOT EXISTS verify_infra_marker(v text)" -c "INSERT INTO verify_infra_marker VALUES ('$marker')" | Out-Null
    docker compose exec -T redis redis-cli SET verify:marker $marker | Out-Null
    docker compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:19092 --create --if-not-exists --topic verify-infra-marker | Out-Null

    Write-Host "Tắt rồi bật lại project food-delivery (không xóa dữ liệu)..."
    docker compose down
    docker compose up -d --wait --wait-timeout 300
    if ($LASTEXITCODE -ne 0) { Fail "docker compose up -d --wait thất bại sau khi bật lại" }

    $pg = (docker compose exec -T postgres psql -U postgres -d postgres -tAc "SELECT v FROM verify_infra_marker WHERE v = '$marker'" | Out-String).Trim()
    if ($pg -eq $marker) { Pass "PostgreSQL còn dữ liệu sau khi tắt/bật" } else { Fail "PostgreSQL mất dữ liệu thử" }

    $redis = (docker compose exec -T redis redis-cli GET verify:marker | Out-String).Trim()
    if ($redis -eq $marker) { Pass "Redis còn dữ liệu sau khi tắt/bật" } else { Fail "Redis mất dữ liệu thử" }

    $topics = (docker compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:19092 --list | Out-String)
    if ($topics -match 'verify-infra-marker') { Pass "Kafka còn topic thử sau khi tắt/bật" } else { Fail "Kafka mất topic thử" }

    # Dọn dấu thử
    docker compose exec -T postgres psql -U postgres -d postgres -c "DROP TABLE IF EXISTS verify_infra_marker" | Out-Null
    docker compose exec -T redis redis-cli DEL verify:marker | Out-Null
    docker compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:19092 --delete --topic verify-infra-marker | Out-Null
}

# ---------------------------------------------------------------- Kết quả
if ($script:failures -eq 0) {
    Write-Host "`nTất cả kiểm tra đạt." -ForegroundColor Green
    exit 0
}
Write-Host "`nCó $($script:failures) kiểm tra SAI." -ForegroundColor Red
exit 1
