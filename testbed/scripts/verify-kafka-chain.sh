#!/usr/bin/env bash
# B5 kabul testi: altyapı ve servisler ayaktayken çalıştırılır.
#   1) kafka, transfer, ledger, notification healthy
#   2) channel-api'ye bilinen trace id ile (W3C traceparent) bir transfer gönderilir
#   3) Tempo'dan o trace okunur; ground truth #10-#13 span'leri doğru serviste ve aynı trace içinde olmalı
#   4) ledger'ın trace'te dışarı giden HTTP (CLIENT) span'i yok: #14 yalnızca MANUAL kalır
# Kullanım:
#   docker compose -f testbed/docker-compose.infra.yml up -d
#   docker compose -f testbed/docker-compose.services.yml up -d --build
#   testbed/scripts/verify-kafka-chain.sh
set -uo pipefail

TEMPO_URL="${TEMPO_URL:-http://localhost:${TEMPO_HOST_PORT:-3200}}"
CHANNEL_API_URL="${CHANNEL_API_URL:-http://localhost:${CHANNEL_API_HOST_PORT:-8081}}"
TRACE_WAIT_SECONDS="${TRACE_WAIT_SECONDS:-60}"

failures=0
pass() { echo "  [OK]   $1"; }
fail() { echo "  [HATA] $1"; failures=$((failures + 1)); }

echo "1) Bileşen sağlığı"
for c in depmap-kafka depmap-channel-api depmap-transfer depmap-ledger depmap-notification; do
  status=$(docker inspect -f '{{.State.Health.Status}}' "$c" 2>/dev/null || echo "yok")
  [ "$status" = "healthy" ] && pass "$c: $status" || fail "$c: $status"
done

echo "2) Transfer (channel-api -> transfer)"
trace_id=$(od -An -tx1 -N16 /dev/urandom | tr -d ' \n')
parent_id=$(od -An -tx1 -N8 /dev/urandom | tr -d ' \n')
# Eşik altı tutar: #9 (yüksek tutar bildirimi) tetiklenmez, notification'a yalnızca Kafka üzerinden ulaşılır.
code=$(curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' \
  -H "traceparent: 00-${trace_id}-${parent_id}-01" \
  -d '{"customerId":"C1","fromAccountId":"A1","toAccountId":"A3","amount":1250}' \
  "${CHANNEL_API_URL}/api/transfers" || echo "000")
[ "$code" = "200" ] && pass "transfer tamamlandı (HTTP 200), trace id: $trace_id" || fail "transfer HTTP $code"

echo "3) Tempo'da Kafka zinciri (aynı trace)"
# Tempo yanıtında her "resource" bloğu bir servisin span'leridir; satırlara bölüp "servis span-adı tür" listesi çıkarılır.
spans_of_trace() {
  sed 's/"resource":/\n&/g' | while IFS= read -r line || [ -n "$line" ]; do
    svc=$(echo "$line" | grep -o '"key":"service.name","value":{"stringValue":"[^"]*"' | head -1 \
      | sed 's/.*"stringValue":"//; s/"$//')
    [ -n "$svc" ] || continue
    echo "$line" | grep -o '"name":"[^"]*","kind":"SPAN_KIND_[A-Z]*"' \
      | sed "s/\"name\":\"\\([^\"]*\\)\",\"kind\":\"SPAN_KIND_\\([A-Z]*\\)\"/${svc}|\\1|\\2/"
  done
}

EXPECTED='transfer|transfer.completed publish|PRODUCER
ledger|transfer.completed process|CONSUMER
ledger|ledger.posted publish|PRODUCER
notification|ledger.posted process|CONSUMER'

all_expected_present() {
  while IFS= read -r want; do
    echo "$spans" | grep -qxF "$want" || return 1
  done <<< "$EXPECTED"
}

spans=""
deadline=$((SECONDS + TRACE_WAIT_SECONDS))
while [ $SECONDS -lt $deadline ]; do
  body=$(curl -s "${TEMPO_URL}/api/traces/${trace_id}" || true)
  spans=$(echo "$body" | spans_of_trace)
  # Servisler span'leri ayrı ayrı yollar; son halkanın gelmesi öncekilerin geldiği anlamına gelmez.
  all_expected_present && break
  sleep 3
done

check() {  # $1 ground truth no, $2 servis, $3 span adı, $4 tür
  if echo "$spans" | grep -qx "$2|$3|$4"; then
    pass "#$1 $2: $4 span'i '$3'"
  else
    fail "#$1 $2: $4 span'i '$3' trace'te yok"
  fi
}
check 10 transfer "transfer.completed publish" PRODUCER
check 11 ledger "transfer.completed process" CONSUMER
check 12 ledger "ledger.posted publish" PRODUCER
check 13 notification "ledger.posted process" CONSUMER

echo "4) ledger dışarı çağrı yapmıyor (#14 yalnızca MANUAL)"
if [ -z "$spans" ]; then
  fail "trace ${TRACE_WAIT_SECONDS} sn içinde Tempo'da bulunamadı"
elif echo "$spans" | grep -q '^ledger|.*|CLIENT$'; then
  fail "ledger'ın CLIENT span'i var: $(echo "$spans" | grep '^ledger|.*|CLIENT$' | head -1)"
else
  pass "ledger'ın trace'te CLIENT span'i yok"
fi

echo
echo "Grafana Explore'da aramak için trace id: $trace_id"
if [ "$failures" -eq 0 ]; then
  echo "SONUÇ: tüm kontroller geçti"
  exit 0
fi
echo "SONUÇ: ${failures} kontrol başarısız"
exit 1
