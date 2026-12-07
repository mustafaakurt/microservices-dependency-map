# B8 test ortamı kabul testi (PowerShell karşılığı). Birleşik compose ile kalkmış ortamda çalıştırılır:
#   1) altyapı ve yedi servis ayakta (healthcheck'i olan healthy, olmayan running); example-service kalkmamış
#   2) Tempo'da tam olarak yedi servis: her ad tek tek aranır, fazlası da hatadır
#   3) Kafka zinciri (transfer -> ledger -> notification aynı trace): verify-kafka-chain.ps1
#   4) Son LOAD_WINDOW_MINUTES dakikalık yükte ground truth kenarları: verify-load.ps1 (SKIP_LOAD_CHECK=1 ile atlanır)
#   5) Container başına bellek (docker stats --no-stream) ve toplam; ölçümdür, başarısızlık sebebi değildir
# Kullanım:
#   docker compose -f testbed/docker-compose.yml up -d --build --wait
#   $env:LOAD_RUN_TIME='10m'; docker compose -f testbed/docker-compose.load.yml up -d
#   (10 dakika sonra) powershell -File testbed/scripts/verify-testbed.ps1

$tempoPort = if ($env:TEMPO_HOST_PORT) { $env:TEMPO_HOST_PORT } else { '3200' }
$tempoUrl = if ($env:TEMPO_URL) { $env:TEMPO_URL } else { "http://localhost:$tempoPort" }
$env:TEMPO_URL = $tempoUrl
$services = @('channel-api', 'customer', 'account', 'transfer', 'fraud', 'ledger', 'notification')
$infra = @('depmap-kafka', 'depmap-tempo', 'depmap-otel-collector', 'depmap-grafana')

$script:failures = 0
function Write-Pass([string]$msg) { Write-Output "  [OK]   $msg" }
function Write-Fail([string]$msg) { Write-Output "  [HATA] $msg"; $script:failures++ }

Write-Output '1) Container durumu'
foreach ($c in $infra + ($services | ForEach-Object { "depmap-$_" })) {
    $state = docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $c 2>$null
    if (-not $state) { $state = 'yok' }
    if ($state -eq 'healthy' -or $state -eq 'running') { Write-Pass "${c}: $state" } else { Write-Fail "${c}: $state" }
}
if (docker ps -q --filter 'name=^depmap-example-service$') {
    Write-Fail 'depmap-example-service çalışıyor (varsayılan olarak kalkmamalı; profile: example)'
} else {
    Write-Pass 'depmap-example-service çalışmıyor'
}

Write-Output "2) Tempo'da servisler"
try {
    $names = @((Invoke-RestMethod -TimeoutSec 30 -Uri "$tempoUrl/api/search/tag/service.name/values").tagValues)
    foreach ($s in $services) {
        if ($names -contains $s) { Write-Pass "$s Tempo'da" } else { Write-Fail "$s Tempo'da yok" }
    }
    $extra = @($names | Where-Object { $services -notcontains $_ })
    if ($extra.Count -eq 0) { Write-Pass "fazladan servis yok (toplam $($names.Count))" }
    else { Write-Fail "fazladan servis: $($extra -join ' ')" }
} catch {
    Write-Fail "Tempo tag değerleri okunamadı ($tempoUrl)"
}

function Invoke-Check([string]$script) {
    $out = & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot $script)
    if ($LASTEXITCODE -eq 0) { Write-Pass "$script geçti" }
    else { Write-Fail "$script başarısız:"; $out | ForEach-Object { Write-Output "         $_" } }
}

Write-Output '3) Kafka zinciri'
Invoke-Check 'verify-kafka-chain.ps1'

Write-Output '4) Yük altında ground truth kenarları'
if ($env:SKIP_LOAD_CHECK -eq '1') { Write-Output '  [ATLANDI] SKIP_LOAD_CHECK=1' } else { Invoke-Check 'verify-load.ps1' }

Write-Output '5) Bellek (docker stats --no-stream)'
$ids = docker ps -q --filter 'name=^depmap-'
$total = 0.0
docker stats --no-stream --format '{{.Name}} {{.MemUsage}}' $ids | Sort-Object | ForEach-Object {
    $parts = $_ -split '\s+'
    $v = $parts[1]
    $num = [double]::Parse(($v -replace '[A-Za-z]+$', ''), [Globalization.CultureInfo]::InvariantCulture)
    $mib = switch -Regex ($v) { 'GiB$' { $num * 1024 } 'MiB$' { $num } 'KiB$' { $num / 1024 } default { $num / 1048576 } }
    $total += $mib
    Write-Output ('  {0,-24} {1,8:N1} MiB' -f $parts[0], $mib)
}
Write-Output ('  {0,-24} {1,8:N1} MiB ({2:N2} GiB)' -f 'TOPLAM', $total, ($total / 1024))

Write-Output ''
if ($script:failures -eq 0) {
    Write-Output 'SONUÇ: tüm kontroller geçti'
    exit 0
}
Write-Output "SONUÇ: $($script:failures) kontrol başarısız"
exit 1
