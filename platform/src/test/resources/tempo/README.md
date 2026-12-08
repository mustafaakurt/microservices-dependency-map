# Tempo fixture'ları (C3)

`TraceAdapter` testleri bu klasördeki **gerçek** Tempo yanıtlarını sahte bir Tempo'dan (`MockRestServiceServer`)
sunar. Dosyalar elle düzenlenmez; aşağıdaki komutlarla yeniden kaydedilir.

| Klasör | İçerik | Kullanan test |
| --- | --- | --- |
| `load/` | Normal yük altında 30 trace | `TraceAdapterTest` (ground truth #1-#8 ve #10-#13 bulunur; #9 ve #14 bulunmaz), `OtlpTraceParserTest` |
| `high-amount/` | Tek bir 100.000 TL transferin trace'i (notification çalışıyorken) | `TraceAdapterTest.singleHighAmountTransferMakesHiddenCallVisibleFromTrace` (#9 TRACE kaynaklı bulunur) |

Her klasörde `search.json` (Tempo `/api/search` yanıtı) ve `traces/<traceId>.json` (`/api/v2/traces/<traceId>`
yanıtı) bulunur. Arama sorgusu `TraceAdapter.SEARCH_QUERY` ile aynıdır:
`{ kind = client || kind = producer || kind = consumer }`. Bu sorgu health check trace'lerini eler.

## Kayıt koşulları (2026-12-07)

- Tempo `grafana/tempo:2.8.1` (buildinfo `v2.8.1`), OTel Collector `0.129.1`, testbed'in 7 servisi, %100 örnekleme.
- `load/`: Locust varsayılan profili (`LOAD_USERS=2`, kullanıcı başına 1 istek/sn, tutar 10-5000 TL, eşik
  50.000 TL), 3 dakika (`LOAD_RUN_TIME=3m`). Yük bittikten sonra son 150 sn, pencere sonu 30 sn geriden
  alınarak kaydedildi; böylece yarım trace kaydedilmez. Kaydedilen trace'lerde 5xx veya yanıtsız çağrı yok, tüm kenarlarda `errorRate` 0.
  Hata oranı hesabı `SpanRelationExtractorTest` içinde el yapımı span'lerle sınanır.
- `high-amount/`: Yük kapalıyken tek `high-amount-transfer` (100.000 TL) gönderildi, 30 sn beklendi, son 60 sn
  kaydedildi. Pencerede yalnızca bu trace vardı.
- Bazı `search.json` kayıtlarında `rootTraceName` alanı yok. Tempo bunları aramaya, kök span indekslenmeden
  önce döndürmüştür; trace dosyalarının hepsi tamdır. Adapter bu alana dayanmaz.

## Yeniden kayıt

Repo kökünden, testbed ayaktayken:

```bash
docker compose -f testbed/docker-compose.infra.yml up -d
docker compose -f testbed/docker-compose.services.yml up -d --build

# load/
LOAD_RUN_TIME=3m docker compose -f testbed/docker-compose.load.yml up -d load-generator
# Yük bitince (docker ps -a: depmap-load-generator Exited):
python platform/scripts/capture-tempo-fixtures.py --out platform/src/test/resources/tempo/load \
  --limit 30 --window-seconds 150 --settle-seconds 30

# high-amount/ (yük kapalıyken)
docker compose -f testbed/docker-compose.load.yml run --rm high-amount-transfer
sleep 30
python platform/scripts/capture-tempo-fixtures.py --out platform/src/test/resources/tempo/high-amount \
  --limit 30 --window-seconds 60 --settle-seconds 5
```

Yeniden kayıttan önce eski `traces/` klasörünü elle silin; betik var olan dosyaları silmez.
