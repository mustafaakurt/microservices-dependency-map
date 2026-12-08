# API örnek yanıtları

REST API Sözleşmesi'nin (doküman 5) örnek yanıtlarıdır. Arayüz mock modda bu dosyaları doğrudan okur (`ui/src/api/mock.ts`). Sözleşme testleri de beklenen değer olarak bunları kullanacak.

| Dosya | Uç nokta |
| --- | --- |
| `graph.json` | `GET /api/v1/graph` (`view=dependencies`) |
| `impact.json` | `GET /api/v1/impact?service=account` |
| `criticality.json` | `GET /api/v1/criticality` |
| `ingest-status.json` | `GET /api/v1/ingest/status` |
| `error.json` | Hata biçimi (404 `SERVICE_NOT_FOUND`) |

## Değerler nereden geliyor

**Türetilmiş değerler.** Bunlar `config/ground-truth.yaml`, `config/services.yaml` ve Analiz Kuralları'ndan (doküman 4, bölüm 1-6) türetildi. Bu değerler doğru olmalıdır.

- `graph.json` içindeki 8 servis ve 12 `DEPENDS_ON` kenarı. Kafka ilişkilerinde yön tüketiciden üreticiye doğrudur (`ledger -> transfer`, `notification -> ledger`) ve topic adı `via` alanında verilir.
- Kenar kaynakları ve güven sınıfları. #9 `transfer -> notification` yalnızca `STATIC` kaynaklı, güveni 3, sınıfı `POTANSIYEL`. #14 `ledger -> core-banking` yalnızca `MANUAL` kaynaklı, güveni 7. Trace kaynağı olan kenarlarda güven, sıklık bonusu sayılarak 9 alındı. Kafka kenarlarında güven `min(PUBLISHES, CONSUMES)` = 8.
- `inCycle`: `{account, customer}` ve `{transfer, notification, ledger}` döngüleri.
- `spofCandidate`: account ve customer. İkisinin de kesin etkisi 6, eşik ise 0,7 × 7 = 4,9.
- `external`: core-banking.
- `impact.json`: 6 kesin etki, mesafeler ground-truth ile aynı. `strength` ve `path` değerleri yukarıdaki güvenlerden en zayıf halka kuralıyla hesaplandı. Ekip ve iletişim bilgileri `services.yaml`'dan alındı.
- `criticality.json`: `certainImpact`, `potentialImpact`, `fanIn`, `fanOut`, `inCycle`, `spofCandidate`, `team` ve `tier`. Ground-truth'ta etki listesi olmayan channel-api, fraud ve core-banking için etkiler aynı graf üzerinden türetildi.
- Risk faktörlerinden E (etki alanı), T (tier) ve F (fan-in).

**Örnek değerler (ölçüm değil).** Bunlar yalnızca biçimi göstermek için yazıldı:

- `betweenness`, `callVolume`, kenarlardaki `callCount`, `errorRate`, `p95Ms` ve `lastSeen`.
- `riskScore` ve buna bağlı `riskLevel` ile `rank`. Risk skoru, doküman 4 bölüm 5'teki formülle hesaplandı: türetilmiş E, T ve F değerleri ile yukarıdaki örnek B ve V değerleri kullanıldı. Bu yüzden graph, impact ve criticality dosyaları kendi aralarında tutarlıdır, ama gerçek skor ölçümle değişecek.
- `ingest-status.json` ve `error.json` sözleşmedeki örneklerin aynısıdır.

## Sözleşmede açık olan ve burada varsayılan biçimler

- Trace verisi olmayan kenarlarda (yalnızca `STATIC` veya `MANUAL` kaynaklı) `callCount`, `errorRate`, `p95Ms` ve `lastSeen` alanları `null`.
- Kafka kenarlarının `type` değeri `CONSUMES`, senkron çağrılarınki `CALLS`.
- `GET /criticality` yanıtı, sarmalayıcı nesne olmadan düz bir dizidir.
