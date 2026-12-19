# G3 duman testi (PowerShell karşılığı): kök compose ile kalkmış tüm ortamda (docker compose up -d --build)
# çalıştırılır. Beklenen değerler test ortamına özgüdür (Test Ortamı Tasarımı bölüm 4, config/ground-truth.yaml);
# bu yüzden betik testbed'dedir.
#   1) neo4j, platform ve ui healthy olana kadar bekler (healthcheck durumu; en fazla WAIT_SECONDS)
#   2) ilk toplama turu bitene kadar bekler (/ingest/status: lastRunAt dolu, state RUNNING değil)
#   3) arayüz açılıyor (index.html) ve API arayüzün kaynağından (nginx proxy) erişiliyor
#   4) sources: TRACE, STATIC, MANUAL OK; graphReady true
#   5) GET /impact?service=account: 6 kesin etki, risk YUKSEK
#   6) container başına bellek (docker stats --no-stream) ve toplam; ölçümdür, başarısızlık sebebi değildir
# Kullanım:
#   powershell -ExecutionPolicy Bypass -File scripts/setup-env.ps1; docker compose up -d --build
#   powershell -ExecutionPolicy Bypass -File testbed/scripts/verify-stack.ps1

function Get-Setting([string]$name, [string]$default) {
    $v = [Environment]::GetEnvironmentVariable($name)
    if ($v) { return $v } else { return $default }
}
$uiUrl = Get-Setting 'UI_URL' ("http://localhost:" + (Get-Setting 'UI_HOST_PORT' '8088'))
$apiUrl = "$uiUrl/api/v1"
$waitSeconds = [int](Get-Setting 'WAIT_SECONDS' '900')
$expectService = Get-Setting 'EXPECT_SERVICE' 'account'
$expectCertain = [int](Get-Setting 'EXPECT_CERTAIN' '6')
$expectRisk = Get-Setting 'EXPECT_RISK' 'YUKSEK'

$script:failures = 0
function Write-Pass([string]$msg) { Write-Output "  [OK]   $msg" }
function Write-Fail([string]$msg) { Write-Output "  [HATA] $msg"; $script:failures++ }
$deadline = (Get-Date).AddSeconds($waitSeconds)

Write-Output "1) Container sağlığı (en fazla $waitSeconds sn beklenir)"
foreach ($c in @('depmap-neo4j', 'depmap-platform', 'depmap-ui')) {
    while ($true) {
        $state = docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $c 2>$null
        if (-not $state) { $state = 'yok' }
        if ($state -eq 'healthy' -or (Get-Date) -ge $deadline) { break }
        Start-Sleep -Seconds 5
    }
    if ($state -eq 'healthy') { Write-Pass "${c}: healthy" } else { Write-Fail "${c}: $state" }
}

Write-Output '2) İlk toplama turu'
$status = $null
while ($true) {
    try { $status = Invoke-RestMethod -TimeoutSec 30 -Uri "$apiUrl/ingest/status" } catch { $status = $null }
    if ($status -and $status.lastRunAt -and $status.state -ne 'RUNNING') { break }
    if ((Get-Date) -ge $deadline) { break }
    Start-Sleep -Seconds 5
}
if ($status -and $status.lastRunAt) {
    Write-Pass "tur bitti: lastRunAt=$($status.lastRunAt), süre=$($status.lastRunDurationMs) ms"
} else {
    Write-Fail "ilk tur $waitSeconds sn içinde bitmedi"
}

Write-Output '3) Arayüz ve API (aynı kaynak)'
try {
    $page = Invoke-WebRequest -UseBasicParsing -TimeoutSec 30 -Uri "$uiUrl/"
    if ($page.Content -match '<div id="root">') { Write-Pass "arayüz açılıyor: $uiUrl" } else { Write-Fail "arayüz index.html dönmedi: $uiUrl" }
} catch { Write-Fail "arayüz erişilemedi: $uiUrl" }
if ($status) { Write-Pass "API arayüzün kaynağından erişiliyor: $apiUrl" } else { Write-Fail "API erişilemedi: $apiUrl" }

Write-Output '4) Kaynaklar'
foreach ($s in @('TRACE', 'STATIC', 'MANUAL')) {
    $v = if ($status -and $status.sources) { $status.sources.$s } else { $null }
    if ($v -eq 'OK') { Write-Pass "${s}: OK" } else { Write-Fail "${s}: $v" }
}
if ($status -and $status.graphReady) { Write-Pass 'graphReady: true' } else { Write-Fail 'graphReady true değil' }
if ($status -and @($status.warnings).Count -gt 0) { Write-Output ("         warnings: " + (@($status.warnings) -join ' | ')) }

Write-Output "5) Etki: $expectService"
try { $impact = Invoke-RestMethod -TimeoutSec 30 -Uri "$apiUrl/impact?service=$expectService" } catch { $impact = $null }
$certain = if ($impact) { $impact.summary.certainCount } else { $null }
$risk = if ($impact) { $impact.summary.riskLevel } else { $null }
if ($certain -eq $expectCertain) { Write-Pass "kesin etki: $certain" } else { Write-Fail "kesin etki: $certain (beklenen $expectCertain)" }
if ($risk -eq $expectRisk) { Write-Pass "risk: $risk ($($impact.summary.riskScore))" } else { Write-Fail "risk: $risk (beklenen $expectRisk)" }

Write-Output '6) Bellek (docker stats --no-stream)'
$ids = docker ps -q --filter 'name=^depmap-'
$total = 0.0
$rows = docker stats --no-stream --format '{{.Name}} {{.MemUsage}}' $ids | Sort-Object
foreach ($row in $rows) {
    $parts = $row -split ' '
    $raw = $parts[1]
    $num = [double]::Parse(($raw -replace '[A-Za-z]', ''), [Globalization.CultureInfo]::InvariantCulture)
    $mib = if ($raw -like '*GiB') { $num * 1024 } elseif ($raw -like '*MiB') { $num } elseif ($raw -like '*KiB') { $num / 1024 } else { $num / 1048576 }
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
