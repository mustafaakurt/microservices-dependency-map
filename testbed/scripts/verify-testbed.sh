#!/usr/bin/env bash
# B8 test ortamı kabul testi. Birleşik compose ile kalkmış ortamda çalıştırılır:
#   1) altyapı ve yedi servis ayakta (healthcheck'i olan healthy, olmayan running); example-service kalkmamış
#   2) Tempo'da tam olarak yedi servis: her ad tek tek aranır, fazlası da hatadır
#   3) Kafka zinciri (transfer -> ledger -> notification aynı trace): verify-kafka-chain.sh
#   4) Son LOAD_WINDOW_MINUTES dakikalık yükte ground truth kenarları: verify-load.sh (SKIP_LOAD_CHECK=1 ile atlanır)
#   5) Container başına bellek (docker stats --no-stream) ve toplam; ölçümdür, başarısızlık sebebi değildir
# Kullanım:
#   docker compose -f testbed/docker-compose.yml up -d --build --wait
#   LOAD_RUN_TIME=10m docker compose -f testbed/docker-compose.load.yml up -d
#   (10 dakika sonra) testbed/scripts/verify-testbed.sh
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
TEMPO_URL="${TEMPO_URL:-http://localhost:${TEMPO_HOST_PORT:-3200}}"
export TEMPO_URL
SERVICES="channel-api customer account transfer fraud ledger notification"
INFRA="depmap-kafka depmap-tempo depmap-otel-collector depmap-grafana"

failures=0
pass() { echo "  [OK]   $1"; }
fail() { echo "  [HATA] $1"; failures=$((failures + 1)); }

echo "1) Container durumu"
for c in $INFRA $(for s in $SERVICES; do echo "depmap-$s"; done); do
  state=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$c" 2>/dev/null || echo "yok")
  case "$state" in
    healthy|running) pass "$c: $state" ;;
    *) fail "$c: $state" ;;
  esac
done
if [ -n "$(docker ps -q --filter name=^depmap-example-service$)" ]; then
  fail "depmap-example-service çalışıyor (varsayılan olarak kalkmamalı; profile: example)"
else
  pass "depmap-example-service çalışmıyor"
fi

echo "2) Tempo'da servisler"
values=$(curl -s -f "${TEMPO_URL}/api/search/tag/service.name/values") || values=""
if [ -z "$values" ]; then
  fail "Tempo tag değerleri okunamadı (${TEMPO_URL})"
else
  names=$(echo "$values" | grep -o '"tagValues":\[[^]]*\]' | sed 's/.*\[//; s/\]$//' | tr ',' '\n' | tr -d '"' | sed '/^$/d')
  for s in $SERVICES; do
    echo "$names" | grep -qx "$s" && pass "$s Tempo'da" || fail "$s Tempo'da yok"
  done
  extra=$(echo "$names" | grep -vxE "$(echo "$SERVICES" | tr ' ' '|')" || true)
  [ -z "$extra" ] && pass "fazladan servis yok (toplam $(echo "$names" | grep -c .))" \
    || fail "fazladan servis: $(echo "$extra" | tr '\n' ' ')"
fi

echo "3) Kafka zinciri"
out=$(mktemp)
if bash "$SCRIPT_DIR/verify-kafka-chain.sh" > "$out" 2>&1; then
  pass "verify-kafka-chain.sh geçti"
else
  fail "verify-kafka-chain.sh başarısız:"; sed 's/^/         /' "$out"
fi

echo "4) Yük altında ground truth kenarları"
if [ "${SKIP_LOAD_CHECK:-0}" = "1" ]; then
  echo "  [ATLANDI] SKIP_LOAD_CHECK=1"
elif bash "$SCRIPT_DIR/verify-load.sh" > "$out" 2>&1; then
  pass "verify-load.sh geçti"
else
  fail "verify-load.sh başarısız:"; sed 's/^/         /' "$out"
fi
rm -f "$out"

echo "5) Bellek (docker stats --no-stream)"
docker stats --no-stream --format '{{.Name}} {{.MemUsage}}' $(docker ps -q --filter name=^depmap-) | sort | awk '
  function mib(v) {
    if (v ~ /GiB$/) return v * 1024; if (v ~ /MiB$/) return v + 0; if (v ~ /KiB$/) return v / 1024
    if (v ~ /B$/) return v / 1048576; return v + 0
  }
  { m = mib($2); total += m; printf "  %-24s %8.1f MiB\n", $1, m }
  END { printf "  %-24s %8.1f MiB (%.2f GiB)\n", "TOPLAM", total, total / 1024 }'

echo
if [ "$failures" -eq 0 ]; then
  echo "SONUÇ: tüm kontroller geçti"
  exit 0
fi
echo "SONUÇ: ${failures} kontrol başarısız"
exit 1
