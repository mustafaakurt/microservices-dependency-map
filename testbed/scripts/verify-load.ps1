# B6 kabul testi (PowerShell karşılığı): yük üreteci en az LOAD_WINDOW_MINUTES (varsayılan 10) dakika çalıştıktan sonra koşulur.
#   1) ground truth #1-#8 ve #10-#13: son penceredeki trace'lerde her kenar en az MIN_CALLS (varsayılan 100) kez
#   2) #9 (transfer -> notification): pencerede hiç yok
# Senkron kenar "istemci span'inin doğrudan çocuğu hedef servisin sunucu span'i" yapısıyla aranır; Feign adındaki
# alias (account-service) veya URL biçimi sonucu etkilemez. Sayım trace sayısıdır; bir yük isteği bir trace
# olduğundan ve her kenar bir istekte en fazla bir kez geçtiğinden çağrı sayısının alt sınırıdır.
# Kullanım:
#   $env:LOAD_RUN_TIME='10m'; docker compose -f testbed/docker-compose.load.yml up -d
#   (10 dakika sonra) powershell -File testbed/scripts/verify-load.ps1

$tempoPort = if ($env:TEMPO_HOST_PORT) { $env:TEMPO_HOST_PORT } else { '3200' }
$tempoUrl = if ($env:TEMPO_URL) { $env:TEMPO_URL } else { "http://localhost:$tempoPort" }
$windowMinutes = if ($env:LOAD_WINDOW_MINUTES) { [int]$env:LOAD_WINDOW_MINUTES } else { 10 }
$minCalls = if ($env:MIN_CALLS) { [int]$env:MIN_CALLS } else { 100 }
# Sayım bu sınırda kesilir; eşikten büyük olduğu sürece sonucu değiştirmez.
$searchLimit = if ($env:SEARCH_LIMIT) { [int]$env:SEARCH_LIMIT } else { 5000 }

$end = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$start = $end - $windowMinutes * 60

$script:failures = 0
function Write-Pass([string]$msg) { Write-Output "  [OK]   $msg" }
function Write-Fail([string]$msg) { Write-Output "  [HATA] $msg"; $script:failures++ }

# Trace sayısını döner; Tempo hatasında -1.
function Get-TraceCount([string]$query) {
    $q = [uri]::EscapeDataString($query)
    try {
        $result = Invoke-RestMethod -TimeoutSec 30 `
            -Uri "$tempoUrl/api/search?q=$q&start=$start&end=$end&limit=$searchLimit&spss=1"
    } catch {
        return -1
    }
    return @($result.traces).Count
}

function Get-CallsQuery([string]$from, [string]$to) {
    return "{resource.service.name=`"$from`" && kind=client} > {resource.service.name=`"$to`" && kind=server}"
}
function Get-MessagingQuery([string]$service, [string]$kind, [string]$name) {
    return "{resource.service.name=`"$service`" && kind=$kind && name=`"$name`"}"
}

# Yokluk kontrolü kaçırmamalı: yapısal sorgu (>) Tempo'da istemci ve sunucu span'i aynı trace parçasında değilse
# eşleşmiyor (B6'da yüksek tutarlı transferde gözlendi). Bu yüzden transfer'in notification adresine giden tek
# istemci span'i de aranır; tek span'lik sorgu bu durumdan etkilenmez.
function Get-HiddenPathQuery {
    return "($(Get-CallsQuery 'transfer' 'notification')) || {resource.service.name=`"transfer`" && kind=client && span.server.address=`"notification`"}"
}

function Test-MinCalls([int]$no, [string]$label, [string]$query) {
    $n = Get-TraceCount $query
    if ($n -lt 0) { Write-Fail "#$no ${label}: Tempo sorgusu başarısız" }
    elseif ($n -ge $minCalls) { Write-Pass "#$no ${label}: $n" }
    else { Write-Fail "#$no ${label}: $n (en az $minCalls bekleniyor)" }
}

$fmt = { param($s) [DateTimeOffset]::FromUnixTimeSeconds($s).ToString('HH:mm:ss') }
Write-Output "Pencere: son $windowMinutes dk ($(& $fmt $start) - $(& $fmt $end) UTC)"
Write-Output "1) Ground truth kenarları (trace sayısı, en az $minCalls)"
Test-MinCalls 1 'channel-api -> customer' (Get-CallsQuery 'channel-api' 'customer')
Test-MinCalls 2 'channel-api -> account' (Get-CallsQuery 'channel-api' 'account')
Test-MinCalls 3 'channel-api -> transfer' (Get-CallsQuery 'channel-api' 'transfer')
Test-MinCalls 4 'transfer -> account' (Get-CallsQuery 'transfer' 'account')
Test-MinCalls 5 'transfer -> fraud' (Get-CallsQuery 'transfer' 'fraud')
Test-MinCalls 6 'fraud -> customer' (Get-CallsQuery 'fraud' 'customer')
Test-MinCalls 7 'account -> customer' (Get-CallsQuery 'account' 'customer')
Test-MinCalls 8 'customer -> account' (Get-CallsQuery 'customer' 'account')
Test-MinCalls 10 'transfer PUBLISHES transfer.completed' (Get-MessagingQuery 'transfer' 'producer' 'transfer.completed publish')
Test-MinCalls 11 'ledger CONSUMES transfer.completed' (Get-MessagingQuery 'ledger' 'consumer' 'transfer.completed process')
Test-MinCalls 12 'ledger PUBLISHES ledger.posted' (Get-MessagingQuery 'ledger' 'producer' 'ledger.posted publish')
Test-MinCalls 13 'notification CONSUMES ledger.posted' (Get-MessagingQuery 'notification' 'consumer' 'ledger.posted process')

Write-Output '2) Gizli yol (#9) tetiklenmedi'
$n = Get-TraceCount (Get-HiddenPathQuery)
if ($n -lt 0) { Write-Fail '#9 transfer -> notification: Tempo sorgusu başarısız' }
elseif ($n -eq 0) { Write-Pass '#9 transfer -> notification: 0' }
else { Write-Fail "#9 transfer -> notification: $n (0 bekleniyor; pencerede yüksek tutarlı transfer gönderildi mi?)" }

Write-Output ''
if ($script:failures -eq 0) {
    Write-Output 'SONUÇ: tüm kontroller geçti'
    exit 0
}
Write-Output "SONUÇ: $($script:failures) kontrol başarısız"
exit 1
