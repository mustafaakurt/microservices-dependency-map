# Collector'a OTLP/HTTP ile iki span'lık örnek bir trace gönderir ve trace ID'yi döndürür.
# Kullanım: powershell -File testbed/scripts/send-test-trace.ps1
# Ortam: OTLP_HTTP_URL (varsayılan http://localhost:4318)
$ErrorActionPreference = 'Stop'

$otlpUrl = if ($env:OTLP_HTTP_URL) { $env:OTLP_HTTP_URL } else { 'http://localhost:4318' }

function New-HexId([int]$bytes) {
    $buf = New-Object byte[] $bytes
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buf)
    return (($buf | ForEach-Object { $_.ToString('x2') }) -join '')
}

$traceId = New-HexId 16
$rootSpanId = New-HexId 8
$childSpanId = New-HexId 8
$startNs = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() * 1000000
$childStartNs = $startNs + 10000000
$childEndNs = $startNs + 60000000
$endNs = $startNs + 80000000

$payload = @"
{
  "resourceSpans": [{
    "resource": { "attributes": [ { "key": "service.name", "value": { "stringValue": "depmap-smoke-test" } } ] },
    "scopeSpans": [{
      "scope": { "name": "depmap-smoke-test" },
      "spans": [
        {
          "traceId": "$traceId", "spanId": "$rootSpanId",
          "name": "smoke-root", "kind": 2,
          "startTimeUnixNano": "$startNs", "endTimeUnixNano": "$endNs",
          "attributes": [ { "key": "depmap.smoke", "value": { "boolValue": true } } ]
        },
        {
          "traceId": "$traceId", "spanId": "$childSpanId", "parentSpanId": "$rootSpanId",
          "name": "smoke-child", "kind": 3,
          "startTimeUnixNano": "$childStartNs", "endTimeUnixNano": "$childEndNs"
        }
      ]
    }]
  }]
}
"@

try {
    Invoke-RestMethod -Method Post -Uri "$otlpUrl/v1/traces" -ContentType 'application/json' -Body $payload | Out-Null
} catch {
    Write-Error "HATA: collector trace'i kabul etmedi ($otlpUrl): $($_.Exception.Message)"
    exit 1
}

Write-Output $traceId
