# API örnek yanıtları

REST API Sözleşmesi'nin (doküman 5) örnek yanıtlarıdır. Arayüz mock modda bu dosyaları doğrudan okur (`ui/src/api/mock.ts`). Sözleşme testleri de beklenen değer olarak bunları kullanacak.

| Dosya | Uç nokta |
| --- | --- |
| `graph.json` | `GET /api/v1/graph` (`view=dependencies`) |
| `impact.json` | `GET /api/v1/impact?service=account` |
| `services.json` | `GET /api/v1/services` |
| `service-detail.json` | `GET /api/v1/services/account` |
| `criticality.json` | `GET /api/v1/criticality` |
| `ingest-status.json` | `GET /api/v1/ingest/status` |
| `error.json` | Hata biçimi (404 `SERVICE_NOT_FOUND`) |

## Değerler nereden geliyor

**Gerçek uç yanıtları (E1).** `impact.json`, `services.json` ve `service-detail.json` elle yazılmadı. Bunlar gerçek uçların (`MergeEngine`, `GraphWriter`, Neo4j, `GraphReader`, analiz çekirdeği) cevabıdır. Girdi, D3 testleriyle aynı veridir: `docs/reports/hafta2-kontrol.md`, "DEPENDS_ON kenarları ve ground truth" tablosunun tur 1 ölçümü. Bu tabloda kenar başına TRACE `callCount` var, MANUAL kenarlar ise `config/dependencies.yaml`'dan geliyor. Rapor `errorRate` ve `p95` ölçmediği için `service-detail.json` içindeki bu alanlar `null`'dır. Endpoint verisi de olmadığından `endpoints` boştur. Güven ve sınıflar gerçek kurallarla hesaplandı: TRACE 7 + sıklık bonusu = 8, raporla aynı. Örneğin `account` risk skoru 71,3'tür. Değişmemesi gerekenler ground-truth'tan gelir: 6 kesin etki ve mesafeleri, ekipler, SPOF ve döngü işaretleri. `impacted` listesi önce `distance`'a, sonra servis adına göre sıralıdır.

Dosyaları `platform` dizininde `mvn verify -Dit.test=ApiIT -Ddepmap.examples.write=true` yeniden üretir. Bayrak verilmezse `ApiIT`, dosyaların uç cevabıyla aynı olduğunu doğrular (`generatedAt` hariç). Web katmanı sözleşme testleri (`ImpactApiTest`, `ServiceApiTest`) bu dosyalarla alan adlarını ve JSON tiplerini karşılaştırır.

Aşağıdaki türetme notları, bu üç dosya dışındaki örnekler içindir.

**Türetilmiş değerler.** Bunlar `config/ground-truth.yaml`, `config/services.yaml` ve Analiz Kuralları'ndan (doküman 4, bölüm 1-6) türetildi. Bu değerler doğru olmalıdır.

- `graph.json` içindeki 8 servis ve 12 `DEPENDS_ON` kenarı. Kafka ilişkilerinde yön tüketiciden üreticiye doğrudur (`ledger -> transfer`, `notification -> ledger`) ve topic adı `via` alanında verilir.
- Kenar kaynakları ve güven sınıfları. #9 `transfer -> notification` yalnızca `STATIC` kaynaklı, güveni 3, sınıfı `POTANSIYEL`. #14 `ledger -> core-banking` yalnızca `MANUAL` kaynaklı, güveni 7. Trace kaynağı olan kenarlarda güven, sıklık bonusu sayılarak 9 alındı. Kafka kenarlarında güven `min(PUBLISHES, CONSUMES)` = 8.
- `inCycle`: `{account, customer}` ve `{transfer, notification, ledger}` döngüleri.
- `spofCandidate`: account ve customer. İkisinin de kesin etkisi 6, eşik ise 0,7 × 7 = 4,9.
- `external`: core-banking.
- `criticality.json`: `certainImpact`, `potentialImpact`, `fanIn`, `fanOut`, `inCycle`, `spofCandidate`, `team` ve `tier`. Ground-truth'ta etki listesi olmayan channel-api, fraud ve core-banking için etkiler aynı graf üzerinden türetildi.
- Risk faktörlerinden E (etki alanı), T (tier) ve F (fan-in).

**Örnek değerler (ölçüm değil).** Bunlar yalnızca biçimi göstermek için yazıldı:

- `betweenness`, `callVolume`, kenarlardaki `callCount`, `errorRate`, `p95Ms` ve `lastSeen`.
- `riskScore` ve buna bağlı `riskLevel` ile `rank`. Risk skoru, doküman 4 bölüm 5'teki formülle hesaplandı: türetilmiş E, T ve F değerleri ile yukarıdaki örnek B ve V değerleri kullanıldı. Bu yüzden graph ve criticality dosyaları kendi aralarında tutarlıdır, ama gerçek skor ölçümle değişecek.
- `ingest-status.json` ve `error.json` sözleşmedeki örneklerin aynısıdır.

## Sözleşmede açık olan ve burada varsayılan biçimler

- Trace verisi olmayan kenarlarda (yalnızca `STATIC` veya `MANUAL` kaynaklı) `callCount`, `errorRate`, `p95Ms` ve `lastSeen` alanları `null`.
- Kafka kenarlarının `type` değeri `CONSUMES`, senkron çağrılarınki `CALLS`.
- `GET /criticality` yanıtı, sarmalayıcı nesne olmadan düz bir dizidir.
- `GET /services` yanıtı da düz bir dizidir ve ada göre sıralıdır.
- `GET /services/{name}` içinde `dependsOn` ve `dependents` elemanları `service`, `type`, `confidence`, `class`, `sources` ve `via` alanlarını taşır. `endpoints` elemanları `method`, `path` ve `callers` alanlarını taşır. `topics` bir nesnedir: `publishes` ve `consumes` dizileri. `metrics` de bir nesnedir; alanları trace yoksa `null` olur.
