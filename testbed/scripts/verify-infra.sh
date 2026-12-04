#!/usr/bin/env bash
# B1 kabul testi: altyapı ayaktayken çalıştırılır.
#   1) Kafka, Tempo, Grafana healthy; Collector health uç noktası cevap veriyor
#   2) transfer.completed ve ledger.posted topic'leri var
#   3) Gönderilen örnek trace Grafana'nın Tempo veri kaynağı üzerinden bulunuyor
#   4) Compose dosyasındaki imajlar sürüm sabitli (latest yok)
# Kullanım: docker compose -f testbed/docker-compose.infra.yml up -d && testbed/scripts/verify-infra.sh
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
COMPOSE_FILE="${SCRIPT_DIR}/../docker-compose.infra.yml"
GRAFANA_URL="${GRAFANA_URL:-http://localhost:${GRAFANA_HOST_PORT:-3000}}"
OTEL_HEALTH_URL="${OTEL_HEALTH_URL:-http://localhost:${OTEL_HEALTH_HOST_PORT:-13133}}"
TRACE_WAIT_SECONDS="${TRACE_WAIT_SECONDS:-60}"

failures=0
pass() { echo "  [OK]   $1"; }
fail() { echo "  [HATA] $1"; failures=$((failures + 1)); }

echo "1) Bileşen sağlığı"
for c in depmap-kafka depmap-tempo depmap-grafana; do
  status=$(docker inspect -f '{{.State.Health.Status}}' "$c" 2>/dev/null || echo "yok")
  [ "$status" = "healthy" ] && pass "$c: $status" || fail "$c: $status"
done
if curl -sf "$OTEL_HEALTH_URL" > /dev/null; then
  pass "depmap-otel-collector: health uç noktası cevap verdi"
else
  fail "depmap-otel-collector: $OTEL_HEALTH_URL cevap vermedi"
fi

echo "2) Kafka topic'leri"
init_exit=$(docker inspect -f '{{.State.ExitCode}}' depmap-kafka-init 2>/dev/null || echo "yok")
[ "$init_exit" = "0" ] && pass "kafka-init çıkış kodu 0" || fail "kafka-init çıkış kodu: $init_exit"
# MSYS_NO_PATHCONV: Git Bash konteyner içi /opt/... yolunu Windows yoluna çevirmesin.
# Yalnızca bu komuta verilir; genel açılırsa curl'ün /dev/null yolu bozulur.
topics=$(MSYS_NO_PATHCONV=1 docker exec depmap-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:29092 --list 2>/dev/null | tr -d '\r')
for t in transfer.completed ledger.posted; do
  echo "$topics" | grep -qx "$t" && pass "topic var: $t" || fail "topic yok: $t"
done

echo "3) Örnek trace (Collector -> Tempo -> Grafana)"
if trace_id=$("${SCRIPT_DIR}/send-test-trace.sh"); then
  pass "trace gönderildi: $trace_id"
  found=""
  deadline=$((SECONDS + TRACE_WAIT_SECONDS))
  while [ $SECONDS -lt $deadline ]; do
    body=$(curl -s "${GRAFANA_URL}/api/datasources/proxy/uid/tempo/api/traces/${trace_id}" || true)
    if echo "$body" | grep -q "depmap-smoke-test"; then found=1; break; fi
    sleep 2
  done
  if [ -n "$found" ]; then
    pass "trace Grafana (Tempo veri kaynağı) üzerinden bulundu"
    echo "         Grafana Explore'da aramak için trace ID: $trace_id"
  else
    fail "trace ${TRACE_WAIT_SECONDS} sn içinde Grafana üzerinden bulunamadı"
  fi
else
  fail "trace gönderilemedi"
fi

echo "4) İmaj sürümleri"
images=$(grep -E '^\s*image:' "$COMPOSE_FILE" | awk '{print $2}')
for img in $images; do
  tag="${img##*:}"
  if [ "$tag" = "$img" ] || [ "$tag" = "latest" ]; then fail "sabitlenmemiş imaj: $img"; else pass "$img"; fi
done

echo
if [ "$failures" -eq 0 ]; then
  echo "SONUÇ: tüm kontroller geçti"
  exit 0
fi
echo "SONUÇ: ${failures} kontrol başarısız"
exit 1
