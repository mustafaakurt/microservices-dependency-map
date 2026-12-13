# API örnek yanıtları

REST API Sözleşmesi'nin (doküman 5) örnek yanıtlarıdır. Arayüz mock modda bu dosyaları doğrudan okur (`ui/src/api/mock.ts`). Sözleşme testleri de beklenen değer olarak bunları kullanacak.

| Dosya | Uç nokta |
| --- | --- |
| `graph.json` | `GET /api/v1/graph` (`view=dependencies`) |
| `impact.json` | `GET /api/v1/impact?service=account` |
| `services.json` | `GET /api/v1/services` |
| `service-detail.json` | `GET /api/v1/services/account` |
| `criticality.json` | `GET /api/v1/criticality` |
| `cycles.json` | `GET /api/v1/cycles` |
| `teams.json` | `GET /api/v1/teams` |
| `config.json` | `GET /api/v1/config` |
| `ingest-status.json` | `GET /api/v1/ingest/status` (istek üzerine başlatılan ilk turdan sonra) |
| `ingest-status-initial.json` | `GET /api/v1/ingest/status` (uygulama kalktığında, ilk turdan önce) |
| `error.json` | Hata biçimi (404 `SERVICE_NOT_FOUND`) |

## Değerler nereden geliyor

**Gerçek uç yanıtları (E1, E2, E3).** `error.json` ve iki `ingest-status` dosyası dışındaki tüm dosyalar elle yazılmadı. Bunlar gerçek uçların (`MergeEngine`, `GraphWriter`, Neo4j, `GraphReader`, analiz çekirdeği) cevabıdır. Girdi, D3 testleriyle aynı veridir: `docs/reports/hafta2-kontrol.md`, "DEPENDS_ON kenarları ve ground truth" tablosunun tur 1 ölçümü. Bu tabloda kenar başına TRACE `callCount` var, MANUAL kenarlar ise `config/dependencies.yaml`'dan geliyor. Rapor `errorRate` ve `p95` ölçmediği için bu alanlar `null`'dır. Endpoint verisi de olmadığından `endpoints` boştur. Güven ve sınıflar gerçek kurallarla hesaplandı: TRACE 7 + sıklık bonusu = 8, raporla aynı. Değişmemesi gerekenler ground-truth'tan gelir: 8 servis ve 12 `DEPENDS_ON` kenarı, account için 6 kesin etki ve mesafeleri, ekipler, iki döngü, SPOF ve döngü işaretleri. Örneğin `account` risk skoru 71,3'tür.

**#9 ölçüm değildir.** `transfer -> notification` (#9) yalnızca STATIC kaynaklıdır ve StaticAdapter (C6, #21) henüz yok. C6 bitene kadar `ApiIT` bu kenarı ground-truth #9'dan tek bir ham STATIC kaydı olarak `MergeEngine`'e verir (StaticAdapter'ın üreteceği kayıtla aynı biçim); güvenini (3, `POTANSIYEL`) `ConfidenceScorer` hesaplar, Neo4j'ye doğrudan yazılmaz. C6'nın kabul kriteri: bu elle eklenen kayıt kaldırılır, gerçek StaticAdapter testbed'i tarar ve yeniden üretilen dosyalar mevcutlarla birebir aynı çıkar.

**Toplama durumu (E3).** `ingest-status-initial.json` uygulama kalktığındaki, `ingest-status.json` `POST /ingest/refresh` ile başlatılan gerçek turun ardından gelen cevaptır. Bu turda `IngestService` gerçek adapter'larla çalışır: TRACE kayıtlı Tempo yanıtlarını (`platform/src/test/resources/tempo/load`) test içindeki sahte bir Tempo'dan okur, MANUAL ise `config/` YAML'larını okur. StaticAdapter (C6) henüz olmadığı için `sources` içinde `STATIC` yoktur. Aynı sebeple sayılar ground truth'un bir eksiğidir: 13 kenar ve 11 `DEPENDS_ON` (#9 eksik). `lastRunAt` ve `lastRunDurationMs` zamana bağlıdır, `ApiIT` bunları karşılaştırmaz. `IngestApiTest` alan adlarını ve tiplerini iki dosyayla karşılaştırır.

Dosyaları `platform` dizininde `mvn verify -Dit.test=ApiIT -Ddepmap.examples.write=true` yeniden üretir. Bayrak verilmezse `ApiIT`, dosyaların uç cevabıyla aynı olduğunu doğrular (`generatedAt` hariç). Web katmanı sözleşme testleri (`ImpactApiTest`, `ServiceApiTest`, `GraphApiTest`, `CriticalityApiTest`, `CycleApiTest`, `TeamApiTest`, `ConfigApiTest`) bu dosyalarla alan adlarını ve JSON tiplerini karşılaştırır. Aynı veriden üretildikleri için bir servisin skoru `impact`, `graph`, `services` ve `criticality` dosyalarında aynıdır; `ui/src/api/examples.test.ts` bunu doğrular.

**Yuvarlama.** Skor ve puanlar 1, ham değerler (faktör ham değerleri ve `betweenness`) 3 ondalıkla gösterilir (Analiz Kuralları bölüm 5).

**Ölçüme bağlı değerler.** `callCount`, `callVolume`, `betweenness`, `lastSeen` ve risk skorları yukarıdaki tek ölçümden gelir; canlı ortamda farklı çıkar. `error.json` sözleşmedeki örneğin aynısıdır.

## Sözleşmede açık olan ve burada varsayılan biçimler

- Trace verisi olmayan kenarlarda (yalnızca `STATIC` veya `MANUAL` kaynaklı) `callCount`, `errorRate`, `p95Ms` ve `lastSeen` alanları `null`. `CONSUMES` kenarında bu dört alan her zaman `null`'dır (sözleşme bölüm 3).
- Kafka kenarlarının `type` değeri `CONSUMES`, senkron çağrılarınki `CALLS`.
- `GET /criticality` yanıtı, sarmalayıcı nesne olmadan düz bir dizidir.
- `GET /services` yanıtı da düz bir dizidir ve ada göre sıralıdır.
- `GET /services/{name}` içinde `dependsOn` ve `dependents` elemanları `service`, `type`, `confidence`, `class`, `sources` ve `via` alanlarını taşır. `endpoints` elemanları `method`, `path` ve `callers` alanlarını taşır. `topics` bir nesnedir: `publishes` ve `consumes` dizileri. `metrics` de bir nesnedir; alanları trace yoksa `null` olur.
