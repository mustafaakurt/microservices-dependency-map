#!/usr/bin/env bash
# G3 duman testi: kök compose ile kalkmış tüm ortamda (docker compose up -d --build) çalıştırılır.
# Beklenen değerler test ortamına özgüdür (Test Ortamı Tasarımı bölüm 4, config/ground-truth.yaml);
# bu yüzden betik testbed'dedir.
#   1) neo4j, platform ve ui healthy olana kadar bekler (healthcheck durumu; en fazla WAIT_SECONDS)
#   2) ilk toplama turu bitene kadar bekler (/ingest/status: lastRunAt dolu, state RUNNING değil)
#   3) arayüz açılıyor (index.html) ve API arayüzün kaynağından (nginx proxy) erişiliyor
#   4) sources: TRACE, STATIC, MANUAL OK; graphReady true
#   5) GET /impact?service=account: 6 kesin etki, risk YUKSEK
#   6) container başına bellek (docker stats --no-stream) ve toplam; ölçümdür, başarısızlık sebebi değildir
# Kullanım:
#   scripts/setup-env.sh && docker compose up -d --build
#   testbed/scripts/verify-stack.sh
set -uo pipefail

UI_URL="${UI_URL:-http://localhost:${UI_HOST_PORT:-8088}}"
API_URL="${UI_URL}/api/v1"
WAIT_SECONDS="${WAIT_SECONDS:-900}"
EXPECT_SERVICE="${EXPECT_SERVICE:-account}"
EXPECT_CERTAIN="${EXPECT_CERTAIN:-6}"
EXPECT_RISK="${EXPECT_RISK:-YUKSEK}"

failures=0
pass() { echo "  [OK]   $1"; }
fail() { echo "  [HATA] $1"; failures=$((failures + 1)); }
deadline=$(( $(date +%s) + WAIT_SECONDS ))

echo "1) Container sağlığı (en fazla ${WAIT_SECONDS} sn beklenir)"
for c in depmap-neo4j depmap-platform depmap-ui; do
  while :; do
    state=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$c" 2>/dev/null || echo "yok")
    [ "$state" = "healthy" ] && break
    [ "$(date +%s)" -ge "$deadline" ] && break
    sleep 5
  done
  [ "$state" = "healthy" ] && pass "$c: healthy" || fail "$c: $state"
done

echo "2) İlk toplama turu"
status=""
while :; do
  status=$(curl -s -f "${API_URL}/ingest/status" || true)
  if echo "$status" | grep -q '"lastRunAt" *: *"' && ! echo "$status" | grep -q '"state" *: *"RUNNING"'; then
    break
  fi
  [ "$(date +%s)" -ge "$deadline" ] && break
  sleep 5
done
if echo "$status" | grep -q '"lastRunAt" *: *"'; then
  last=$(echo "$status" | grep -o '"lastRunAt" *: *"[^"]*"' | cut -d'"' -f4)
  dur=$(echo "$status" | grep -o '"lastRunDurationMs" *: *[0-9]*' | grep -o '[0-9]*$')
  pass "tur bitti: lastRunAt=${last}, süre=${dur} ms"
else
  fail "ilk tur ${WAIT_SECONDS} sn içinde bitmedi (yanıt: ${status:-yok})"
fi

echo "3) Arayüz ve API (aynı kaynak)"
curl -s -f "${UI_URL}/" | grep -q '<div id="root">' && pass "arayüz açılıyor: ${UI_URL}" \
  || fail "arayüz index.html dönmedi: ${UI_URL}"
[ -n "$status" ] && pass "API arayüzün kaynağından erişiliyor: ${API_URL}" || fail "API erişilemedi: ${API_URL}"

echo "4) Kaynaklar"
for s in TRACE STATIC MANUAL; do
  echo "$status" | grep -q "\"$s\" *: *\"OK\"" && pass "$s: OK" \
    || fail "$s: $(echo "$status" | grep -o "\"$s\" *: *\"[A-Z_]*\"" | cut -d'"' -f4)"
done
echo "$status" | grep -q '"graphReady" *: *true' && pass "graphReady: true" || fail "graphReady true değil"
warnings=$(echo "$status" | grep -o '"warnings" *: *\[[^]]*\]')
[ -n "$warnings" ] && echo "         $warnings"

echo "5) Etki: ${EXPECT_SERVICE}"
impact=$(curl -s -f "${API_URL}/impact?service=${EXPECT_SERVICE}" || true)
certain=$(echo "$impact" | grep -o '"certainCount" *: *[0-9]*' | grep -o '[0-9]*$')
risk=$(echo "$impact" | grep -o '"riskLevel" *: *"[A-Z]*"' | cut -d'"' -f4)
score=$(echo "$impact" | grep -o '"riskScore" *: *[0-9.]*' | grep -o '[0-9.]*$')
[ "$certain" = "$EXPECT_CERTAIN" ] && pass "kesin etki: $certain" || fail "kesin etki: ${certain:-yok} (beklenen $EXPECT_CERTAIN)"
[ "$risk" = "$EXPECT_RISK" ] && pass "risk: $risk ($score)" || fail "risk: ${risk:-yok} (beklenen $EXPECT_RISK)"

echo "6) Bellek (docker stats --no-stream)"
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
