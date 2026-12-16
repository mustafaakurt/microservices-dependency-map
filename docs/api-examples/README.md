# API örnek yanıtları

REST API Sözleşmesi'nin (doküman 5) örnek yanıtlarıdır. Arayüz mock modda bu dosyaları doğrudan okur (`ui/src/api/mock.ts`). Sözleşme testleri de beklenen değer olarak bunları kullanacak.

| Dosya | Uç nokta |
| --- | --- |
| `graph.json` | `GET /api/v1/graph` (`view=dependencies`) |
| `impact.json` | `GET /api/v1/impact?service=account` |
| `impact-endpoint.json` | `GET /api/v1/impact?service=account&endpoint=GET /accounts/{id}/balance` (endpoint seviyesi; customer yok) |
| `services.json` | `GET /api/v1/services` |
| `service-detail.json` | `GET /api/v1/services/account` |
| `criticality.json` | `GET /api/v1/criticality` |
| `cycles.json` | `GET /api/v1/cycles` |
| `teams.json` | `GET /api/v1/teams` |
| `config.json` | `GET /api/v1/config` |
| `ingest-status.json` | `GET /api/v1/ingest/status` (istek üzerine başlatılan ilk turdan sonra) |
| `ingest-status-initial.json` | `GET /api/v1/ingest/status` (uygulama kalktığında, ilk turdan önce) |
| `error.json` | `GET /api/v1/impact?service=acount`: 404 `SERVICE_NOT_FOUND` |
| `error-endpoint-not-found.json` | `GET /api/v1/impact?service=account&endpoint=GET /accounts/{id}`: 404 `ENDPOINT_NOT_FOUND` |
| `error-invalid-parameter.json` | `GET /api/v1/impact?service=account&depth=99`: 400 `INVALID_PARAMETER` |
| `error-graph-not-ready.json` | Boş grafta `GET /api/v1/impact?service=account`: 503 `GRAPH_NOT_READY` |

Gerçek durumu gösteren OpenAPI çıktısı uygulamadan alınır: `/v3/api-docs` (JSON) ve `/swagger-ui.html` (tarayıcıda deneme).

## Değerler nereden geliyor

**Gerçek uç yanıtları (E1, E2, E3, E4).** Hiçbir dosya elle yazılmadı. `ingest-status` ve `error` dosyaları dışındakiler gerçek uçların (`MergeEngine`, `GraphWriter`, Neo4j, `GraphReader`, analiz çekirdeği) cevabıdır. Girdi, D3 testleriyle aynı veridir: `docs/reports/hafta2-kontrol.md`, "DEPENDS_ON kenarları ve ground truth" tablosunun tur 1 ölçümü. Bu tabloda kenar başına TRACE `callCount` var, MANUAL kenarlar ise `config/dependencies.yaml`'dan geliyor. STATIC kayıtları gerçek `StaticAdapter`'ın test ortamının yedi servis klasörünü taramasından gelir (C6). Rapor `errorRate` ve `p95` ölçmediği için bu alanlar `null`'dır. Ölçümde endpoint verisi yoktur; `service-detail.json`'daki `endpoints` STATIC taramanın bulduğu çağrılardır (Feign `CALLS_ENDPOINT` ve account'un `EXPOSES` kayıtları). Güven ve sınıflar gerçek kurallarla hesaplandı: TRACE 7 + sıklık bonusu = 8, raporla aynı; STATIC de doğruladığı için +1 = 9 (Analiz Kuralları bölüm 2). Sınıflar değişmediğinden (zaten `KESIN`) risk skorları da değişmez. Değişmemesi gerekenler ground-truth'tan gelir: 8 servis ve 12 `DEPENDS_ON` kenarı, account için 6 kesin etki ve mesafeleri, ekipler, iki döngü, SPOF ve döngü işaretleri. Örneğin `account` risk skoru 71,3'tür.

**#9 yalnızca STATIC'tir.** `transfer -> notification` (#9) trace'te görünmez; kenarı gerçek StaticAdapter transfer'deki Feign istemcisinden bulur. Güveni (3, `POTANSIYEL`) `ConfidenceScorer` hesaplar. E2'de elle eklenen ham kayıt C6'da kaldırıldı.

**Hata yanıtları (E4).** Üç `error` dosyası da `ApiIT`'in gerçek uçlara yaptığı çağrının cevabıdır. 503 boş grafta, 404 ve 400 ise hafta 2 ölçümüyle kurulan grafta alınır. Tüm hatalar aynı dört alanı taşır: `status`, `code`, `message`, `hint` (sözleşme bölüm 1).

**Zamanlar (E4).** Tüm zaman alanları (`lastSeen`, `generatedAt`, `lastRunAt`) saniye hassasiyetinde ISO 8601 UTC yazılır, örn. `2026-12-03T20:10:00Z`. Kırpma tek yerde yapılır: `InstantJsonSerializer`.

**Toplama durumu (E3).** `ingest-status-initial.json` uygulama kalktığındaki, `ingest-status.json` `POST /ingest/refresh` ile başlatılan gerçek turun ardından gelen cevaptır. Bu turda `IngestService` gerçek adapter'larla çalışır: TRACE kayıtlı Tempo yanıtlarını (`platform/src/test/resources/tempo/load`) test içindeki sahte bir Tempo'dan okur, MANUAL `config/` YAML'larını, STATIC ise `STATIC_SCAN_ROOTS` ile verilen yedi testbed servis klasörünü okur. Sayılar ground truth'la aynıdır: 14 kenar ve 12 `DEPENDS_ON`. `lastRunAt` ve `lastRunDurationMs` zamana bağlıdır, `ApiIT` bunları karşılaştırmaz. `IngestApiTest` alan adlarını ve tiplerini iki dosyayla karşılaştırır.

Dosyaları `platform` dizininde `mvn verify -Dit.test=ApiIT -Ddepmap.examples.write=true` yeniden üretir. Bayrak verilmezse `ApiIT`, dosyaların uç cevabıyla aynı olduğunu doğrular (`generatedAt` hariç). Hata dosyaları dahil hepsi bu bayrakla yeniden üretilir. Web katmanı sözleşme testleri (`ImpactApiTest`, `ServiceApiTest`, `GraphApiTest`, `CriticalityApiTest`, `CycleApiTest`, `TeamApiTest`, `ConfigApiTest`) bu dosyalarla alan adlarını ve JSON tiplerini karşılaştırır. Aynı veriden üretildikleri için bir servisin skoru `impact`, `graph`, `services` ve `criticality` dosyalarında aynıdır; `ui/src/api/examples.test.ts` bunu doğrular.

**Yuvarlama.** Skor ve puanlar 1, ham değerler (faktör ham değerleri ve `betweenness`) 3 ondalıkla gösterilir (Analiz Kuralları bölüm 5).

**Ölçüme bağlı değerler.** `callCount`, `callVolume`, `betweenness`, `lastSeen` ve risk skorları yukarıdaki tek ölçümden gelir; canlı ortamda farklı çıkar.

## Sözleşmede açık olan ve burada varsayılan biçimler

- Trace verisi olmayan kenarlarda (yalnızca `STATIC` veya `MANUAL` kaynaklı) `callCount`, `errorRate`, `p95Ms` ve `lastSeen` alanları `null`. `CONSUMES` kenarında bu dört alan her zaman `null`'dır (sözleşme bölüm 3).
- Kafka kenarlarının `type` değeri `CONSUMES`, senkron çağrılarınki `CALLS`.
- `GET /criticality` yanıtı, sarmalayıcı nesne olmadan düz bir dizidir.
- `GET /services` yanıtı da düz bir dizidir ve ada göre sıralıdır.
- `GET /services/{name}` içinde `dependsOn` ve `dependents` elemanları `service`, `type`, `confidence`, `class`, `sources` ve `via` alanlarını taşır. `endpoints` elemanları `method`, `path` ve `callers` alanlarını taşır. `topics` bir nesnedir: `publishes` ve `consumes` dizileri. `metrics` de bir nesnedir; alanları trace yoksa `null` olur.
