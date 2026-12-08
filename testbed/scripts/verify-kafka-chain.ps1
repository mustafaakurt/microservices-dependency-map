# B5 kabul testi (PowerShell karşılığı): altyapı ve servisler ayaktayken çalıştırılır.
#   1) kafka, transfer, ledger, notification healthy
#   2) channel-api'ye bilinen trace id ile (W3C traceparent) bir transfer gönderilir
#   3) Tempo'dan o trace okunur; ground truth #10-#13 span'leri doğru serviste ve aynı trace içinde olmalı
#   4) ledger'ın trace'te dışarı giden HTTP (CLIENT) span'i yok: #14 yalnızca MANUAL kalır
# Kullanım:
#   docker compose -f testbed/docker-compose.infra.yml up -d
#   docker compose -f testbed/docker-compose.services.yml up -d --build
#   powershell -File testbed/scripts/verify-kafka-chain.ps1

$tempoPort = if ($env:TEMPO_HOST_PORT) { $env:TEMPO_HOST_PORT } else { '3200' }
$channelPort = if ($env:CHANNEL_API_HOST_PORT) { $env:CHANNEL_API_HOST_PORT } else { '8081' }
$tempoUrl = if ($env:TEMPO_URL) { $env:TEMPO_URL } else { "http://localhost:$tempoPort" }
$channelApiUrl = if ($env:CHANNEL_API_URL) { $env:CHANNEL_API_URL } else { "http://localhost:$channelPort" }
$traceWaitSeconds = if ($env:TRACE_WAIT_SECONDS) { [int]$env:TRACE_WAIT_SECONDS } else { 60 }

$script:failures = 0
function Write-Pass([string]$msg) { Write-Output "  [OK]   $msg" }
function Write-Fail([string]$msg) { Write-Output "  [HATA] $msg"; $script:failures++ }

function Get-ContainerField([string]$name, [string]$format) {
    $out = docker inspect -f $format $name 2>$null
    if ($LASTEXITCODE -ne 0 -or -not $out) { return 'yok' }
    return "$out".Trim()
}

# Tempo yanıtındaki her batch bir servisin span'leridir; "servis|span-adı|tür" listesi çıkarılır.
function Get-TraceSpans([string]$traceId) {
    try {
        $trace = Invoke-RestMethod -Uri "$tempoUrl/api/traces/$traceId" -TimeoutSec 10
    } catch {
        return @()
    }
    $result = @()
    foreach ($batch in @($trace.batches)) {
        $svcAttr = @($batch.resource.attributes) | Where-Object { $_.key -eq 'service.name' } | Select-Object -First 1
        if (-not $svcAttr) { continue }
        $svc = $svcAttr.value.stringValue
        foreach ($scope in @($batch.scopeSpans)) {
            foreach ($span in @($scope.spans)) {
                $kind = "$($span.kind)" -replace '^SPAN_KIND_', ''
                $result += "$svc|$($span.name)|$kind"
            }
        }
    }
    return $result
}

Write-Output '1) Bileşen sağlığı'
foreach ($c in 'depmap-kafka', 'depmap-channel-api', 'depmap-transfer', 'depmap-ledger', 'depmap-notification') {
    $status = Get-ContainerField $c '{{.State.Health.Status}}'
    if ($status -eq 'healthy') { Write-Pass "${c}: $status" } else { Write-Fail "${c}: $status" }
}

Write-Output '2) Transfer (channel-api -> transfer)'
$traceId = [guid]::NewGuid().ToString('N')
$parentId = [guid]::NewGuid().ToString('N').Substring(0, 16)
# Eşik altı tutar: #9 (yüksek tutar bildirimi) tetiklenmez, notification'a yalnızca Kafka üzerinden ulaşılır.
$body = '{"customerId":"C1","fromAccountId":"A1","toAccountId":"A3","amount":1250}'
try {
    Invoke-RestMethod -Method Post -Uri "$channelApiUrl/api/transfers" -ContentType 'application/json' `
        -Headers @{ traceparent = "00-$traceId-$parentId-01" } -Body $body -TimeoutSec 30 | Out-Null
    Write-Pass "transfer tamamlandı, trace id: $traceId"
} catch {
    Write-Fail "transfer başarısız: $($_.Exception.Message)"
}

Write-Output "3) Tempo'da Kafka zinciri (aynı trace)"
$expected = @(
    @{ No = 10; Key = 'transfer|transfer.completed publish|PRODUCER' },
    @{ No = 11; Key = 'ledger|transfer.completed process|CONSUMER' },
    @{ No = 12; Key = 'ledger|ledger.posted publish|PRODUCER' },
    @{ No = 13; Key = 'notification|ledger.posted process|CONSUMER' }
)
$spans = @()
$deadline = (Get-Date).AddSeconds($traceWaitSeconds)
while ((Get-Date) -lt $deadline) {
    $spans = @(Get-TraceSpans $traceId)
    # Servisler span'leri ayrı ayrı yollar; son halkanın gelmesi öncekilerin geldiği anlamına gelmez.
    $missing = @($expected | Where-Object { $spans -notcontains $_.Key })
    if ($missing.Count -eq 0) { break }
    Start-Sleep -Seconds 3
}
foreach ($e in $expected) {
    $parts = $e.Key -split '\|'
    if ($spans -contains $e.Key) {
        Write-Pass "#$($e.No) $($parts[0]): $($parts[2]) span'i '$($parts[1])'"
    } else {
        Write-Fail "#$($e.No) $($parts[0]): $($parts[2]) span'i '$($parts[1])' trace'te yok"
    }
}

Write-Output '4) ledger dışarı çağrı yapmıyor (#14 yalnızca MANUAL)'
$ledgerClient = @($spans | Where-Object { $_ -like 'ledger|*|CLIENT' })
if ($spans.Count -eq 0) {
    Write-Fail "trace $traceWaitSeconds sn içinde Tempo'da bulunamadı"
} elseif ($ledgerClient.Count -gt 0) {
    Write-Fail "ledger'ın CLIENT span'i var: $($ledgerClient[0])"
} else {
    Write-Pass "ledger'ın trace'te CLIENT span'i yok"
}

Write-Output ''
Write-Output "Grafana Explore'da aramak için trace id: $traceId"
if ($script:failures -eq 0) {
    Write-Output 'SONUÇ: tüm kontroller geçti'
    exit 0
}
Write-Output "SONUÇ: $($script:failures) kontrol başarısız"
exit 1
