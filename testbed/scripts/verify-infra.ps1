# B1 kabul testi (PowerShell karşılığı): altyapı ayaktayken çalıştırılır.
#   1) Kafka, Tempo, Grafana healthy; Collector health uç noktası cevap veriyor
#   2) transfer.completed ve ledger.posted topic'leri var
#   3) Gönderilen örnek trace Grafana'nın Tempo veri kaynağı üzerinden bulunuyor
#   4) Compose dosyasındaki imajlar sürüm sabitli (latest yok)
# Kullanım: docker compose -f testbed/docker-compose.infra.yml up -d; powershell -File testbed/scripts/verify-infra.ps1

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$composeFile = Join-Path $scriptDir '..\docker-compose.infra.yml'
$grafanaPort = if ($env:GRAFANA_HOST_PORT) { $env:GRAFANA_HOST_PORT } else { '3000' }
$otelHealthPort = if ($env:OTEL_HEALTH_HOST_PORT) { $env:OTEL_HEALTH_HOST_PORT } else { '13133' }
$grafanaUrl = if ($env:GRAFANA_URL) { $env:GRAFANA_URL } else { "http://localhost:$grafanaPort" }
$otelHealthUrl = if ($env:OTEL_HEALTH_URL) { $env:OTEL_HEALTH_URL } else { "http://localhost:$otelHealthPort" }
$traceWaitSeconds = if ($env:TRACE_WAIT_SECONDS) { [int]$env:TRACE_WAIT_SECONDS } else { 60 }

$script:failures = 0
function Write-Pass([string]$msg) { Write-Output "  [OK]   $msg" }
function Write-Fail([string]$msg) { Write-Output "  [HATA] $msg"; $script:failures++ }

function Get-ContainerField([string]$name, [string]$format) {
    $out = docker inspect -f $format $name 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $out) { return 'yok' }
    return "$out".Trim()
}

Write-Output '1) Bileşen sağlığı'
foreach ($c in 'depmap-kafka', 'depmap-tempo', 'depmap-grafana') {
    $status = Get-ContainerField $c '{{.State.Health.Status}}'
    if ($status -eq 'healthy') { Write-Pass "${c}: $status" } else { Write-Fail "${c}: $status" }
}
try {
    Invoke-WebRequest -UseBasicParsing -Uri $otelHealthUrl -TimeoutSec 5 | Out-Null
    Write-Pass 'depmap-otel-collector: health uç noktası cevap verdi'
} catch {
    Write-Fail "depmap-otel-collector: $otelHealthUrl cevap vermedi"
}

Write-Output "2) Kafka topic'leri"
$initExit = Get-ContainerField 'depmap-kafka-init' '{{.State.ExitCode}}'
if ($initExit -eq '0') { Write-Pass 'kafka-init çıkış kodu 0' } else { Write-Fail "kafka-init çıkış kodu: $initExit" }
$topics = @(docker exec depmap-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:29092 --list 2>$null) | ForEach-Object { $_.Trim() }
foreach ($t in 'transfer.completed', 'ledger.posted') {
    if ($topics -contains $t) { Write-Pass "topic var: $t" } else { Write-Fail "topic yok: $t" }
}

Write-Output '3) Örnek trace (Collector -> Tempo -> Grafana)'
$global:LASTEXITCODE = 0
$traceId = & (Join-Path $scriptDir 'send-test-trace.ps1')
if ($LASTEXITCODE -eq 0 -and $traceId) {
    Write-Pass "trace gönderildi: $traceId"
    $found = $false
    $deadline = (Get-Date).AddSeconds($traceWaitSeconds)
    while ((Get-Date) -lt $deadline) {
        try {
            $resp = Invoke-WebRequest -UseBasicParsing -Uri "$grafanaUrl/api/datasources/proxy/uid/tempo/api/traces/$traceId" -TimeoutSec 5
            if ($resp.Content -match 'depmap-smoke-test') { $found = $true; break }
        } catch { }
        Start-Sleep -Seconds 2
    }
    if ($found) {
        Write-Pass 'trace Grafana (Tempo veri kaynağı) üzerinden bulundu'
        Write-Output "         Grafana Explore'da aramak için trace ID: $traceId"
    } else {
        Write-Fail "trace $traceWaitSeconds sn içinde Grafana üzerinden bulunamadı"
    }
} else {
    Write-Fail 'trace gönderilemedi'
}

Write-Output '4) İmaj sürümleri'
$images = Get-Content -Encoding UTF8 $composeFile | Where-Object { $_ -match '^\s*image:\s*(\S+)' } | ForEach-Object { ($_ -split 'image:')[1].Trim() }
foreach ($img in $images) {
    $idx = $img.LastIndexOf(':')
    $tag = if ($idx -ge 0) { $img.Substring($idx + 1) } else { '' }
    if (-not $tag -or $tag -eq 'latest') { Write-Fail "sabitlenmemiş imaj: $img" } else { Write-Pass $img }
}

Write-Output ''
if ($script:failures -eq 0) {
    Write-Output 'SONUÇ: tüm kontroller geçti'
    exit 0
}
Write-Output "SONUÇ: $($script:failures) kontrol başarısız"
exit 1
