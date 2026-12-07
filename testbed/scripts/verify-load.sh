#!/usr/bin/env bash
# B6 kabul testi: yük üreteci en az LOAD_WINDOW_MINUTES (varsayılan 10) dakika çalıştıktan sonra koşulur.
#   1) ground truth #1-#8 ve #10-#13: son penceredeki trace'lerde her kenar en az MIN_CALLS (varsayılan 100) kez
#   2) #9 (transfer -> notification): pencerede hiç yok
# Senkron kenar "istemci span'inin doğrudan çocuğu hedef servisin sunucu span'i" yapısıyla aranır; Feign adındaki
# alias (account-service) veya URL biçimi sonucu etkilemez. Sayım trace sayısıdır; bir yük isteği bir trace
# olduğundan ve her kenar bir istekte en fazla bir kez geçtiğinden çağrı sayısının alt sınırıdır.
# Kullanım:
#   LOAD_RUN_TIME=10m docker compose -f testbed/docker-compose.load.yml up -d
#   (10 dakika sonra) testbed/scripts/verify-load.sh
set -uo pipefail

TEMPO_URL="${TEMPO_URL:-http://localhost:${TEMPO_HOST_PORT:-3200}}"
LOAD_WINDOW_MINUTES="${LOAD_WINDOW_MINUTES:-10}"
MIN_CALLS="${MIN_CALLS:-100}"
# Sayım bu sınırda kesilir; eşikten büyük olduğu sürece sonucu değiştirmez.
SEARCH_LIMIT="${SEARCH_LIMIT:-5000}"

end=$(date +%s)
start=$((end - LOAD_WINDOW_MINUTES * 60))
failures=0
pass() { echo "  [OK]   $1"; }
fail() { echo "  [HATA] $1"; failures=$((failures + 1)); }

count_traces() {  # $1 TraceQL; trace sayısını basar, Tempo hatasında -1
  local body
  body=$(curl -s -f -G "${TEMPO_URL}/api/search" --data-urlencode "q=$1" \
    --data-urlencode "start=$start" --data-urlencode "end=$end" \
    --data-urlencode "limit=$SEARCH_LIMIT" --data-urlencode "spss=1") || { echo -1; return; }
  echo "$body" | grep -o '"traceID"' | wc -l | tr -d ' '
}

calls() { echo "{resource.service.name=\"$1\" && kind=client} > {resource.service.name=\"$2\" && kind=server}"; }
messaging() { echo "{resource.service.name=\"$1\" && kind=$2 && name=\"$3\"}"; }
# Yokluk kontrolü kaçırmamalı: yapısal sorgu (>) Tempo'da istemci ve sunucu span'i aynı trace parçasında değilse
# eşleşmiyor (B6'da yüksek tutarlı transferde gözlendi). Bu yüzden transfer'in notification adresine giden tek
# istemci span'i de aranır; tek span'lik sorgu bu durumdan etkilenmez.
hidden_path() { echo "($(calls transfer notification)) || {resource.service.name=\"transfer\" && kind=client && span.server.address=\"notification\"}"; }

check_min() {  # $1 no, $2 açıklama, $3 TraceQL
  local n
  n=$(count_traces "$3")
  if [ "$n" -lt 0 ]; then fail "#$1 $2: Tempo sorgusu başarısız"
  elif [ "$n" -ge "$MIN_CALLS" ]; then pass "#$1 $2: $n"
  else fail "#$1 $2: $n (en az $MIN_CALLS bekleniyor)"
  fi
}

echo "Pencere: son ${LOAD_WINDOW_MINUTES} dk ($(date -u -d "@$start" +%H:%M:%S 2>/dev/null || echo "$start") - $(date -u -d "@$end" +%H:%M:%S 2>/dev/null || echo "$end") UTC)"
echo "1) Ground truth kenarları (trace sayısı, en az $MIN_CALLS)"
check_min 1 "channel-api -> customer" "$(calls channel-api customer)"
check_min 2 "channel-api -> account" "$(calls channel-api account)"
check_min 3 "channel-api -> transfer" "$(calls channel-api transfer)"
check_min 4 "transfer -> account" "$(calls transfer account)"
check_min 5 "transfer -> fraud" "$(calls transfer fraud)"
check_min 6 "fraud -> customer" "$(calls fraud customer)"
check_min 7 "account -> customer" "$(calls account customer)"
check_min 8 "customer -> account" "$(calls customer account)"
check_min 10 "transfer PUBLISHES transfer.completed" "$(messaging transfer producer "transfer.completed publish")"
check_min 11 "ledger CONSUMES transfer.completed" "$(messaging ledger consumer "transfer.completed process")"
check_min 12 "ledger PUBLISHES ledger.posted" "$(messaging ledger producer "ledger.posted publish")"
check_min 13 "notification CONSUMES ledger.posted" "$(messaging notification consumer "ledger.posted process")"

echo "2) Gizli yol (#9) tetiklenmedi"
n=$(count_traces "$(hidden_path)")
if [ "$n" -lt 0 ]; then fail "#9 transfer -> notification: Tempo sorgusu başarısız"
elif [ "$n" -eq 0 ]; then pass "#9 transfer -> notification: 0"
else fail "#9 transfer -> notification: $n (0 bekleniyor; pencerede yüksek tutarlı transfer gönderildi mi?)"
fi

echo
if [ "$failures" -eq 0 ]; then
  echo "SONUÇ: tüm kontroller geçti"
  exit 0
fi
echo "SONUÇ: ${failures} kontrol başarısız"
exit 1
