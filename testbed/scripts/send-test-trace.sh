#!/usr/bin/env bash
# Collector'a OTLP/HTTP ile iki span'lık örnek bir trace gönderir ve trace ID'yi stdout'a yazar.
# Kullanım: testbed/scripts/send-test-trace.sh
# Ortam: OTLP_HTTP_URL (varsayılan http://localhost:4318)
set -euo pipefail

OTLP_HTTP_URL="${OTLP_HTTP_URL:-http://localhost:4318}"

hex() { od -An -N"$1" -tx1 /dev/urandom | tr -d ' \n'; }

trace_id="$(hex 16)"
root_span_id="$(hex 8)"
child_span_id="$(hex 8)"
start_ns="$(date +%s%N)"
child_start_ns=$((start_ns + 10000000))
child_end_ns=$((start_ns + 60000000))
end_ns=$((start_ns + 80000000))

payload=$(cat <<EOF
{
  "resourceSpans": [{
    "resource": { "attributes": [ { "key": "service.name", "value": { "stringValue": "depmap-smoke-test" } } ] },
    "scopeSpans": [{
      "scope": { "name": "depmap-smoke-test" },
      "spans": [
        {
          "traceId": "${trace_id}", "spanId": "${root_span_id}",
          "name": "smoke-root", "kind": 2,
          "startTimeUnixNano": "${start_ns}", "endTimeUnixNano": "${end_ns}",
          "attributes": [ { "key": "depmap.smoke", "value": { "boolValue": true } } ]
        },
        {
          "traceId": "${trace_id}", "spanId": "${child_span_id}", "parentSpanId": "${root_span_id}",
          "name": "smoke-child", "kind": 3,
          "startTimeUnixNano": "${child_start_ns}", "endTimeUnixNano": "${child_end_ns}"
        }
      ]
    }]
  }]
}
EOF
)

http_code=$(curl -s -o /dev/null -w '%{http_code}' -X POST \
  -H 'Content-Type: application/json' \
  --data "$payload" \
  "${OTLP_HTTP_URL}/v1/traces")

if [ "$http_code" != "200" ]; then
  echo "HATA: collector trace'i kabul etmedi (HTTP ${http_code}, ${OTLP_HTTP_URL})" >&2
  exit 1
fi

echo "$trace_id"
