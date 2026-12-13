# Hafta 3 Sonu Kontrolü

**Tarih:** 14 Aralık 2026 (ölçümler 13 Aralık 22:05–22:15 UTC) · **Dal:** `develop` (1b3e531) · **Kod değişikliği:** yok

**Durum: beklenen değerlerin hepsi tuttu.** Üç kaynak da (TRACE, STATIC, MANUAL) OK. Graf ground truth ile birebir: 8 servis, 14 temel kenar, 12 `DEPENDS_ON`. `account` için 6 kesin etki, `ledger` için 1 kesin ve 2 potansiyel etki, iki döngü (SCC) ve `transfer → notification` kenarının yalnızca STATIC kaynaklı potansiyel bir kenar olması beklendiği gibi. S3 provasında 100.000 TL'lik tek bir transfer ve arayüzdeki Yenile düğmesiyle bu kenar TRACE+STATIC, güven 8, KESIN oldu. `ledger` değiştiğinde `transfer` ve `channel-api` kesin etkilenenler arasına geçti. Harita, sayfa yenilenmeden güncellendi. Bulgular bölümündeki maddelerin hiçbiri ölçümü bozmuyor. En önemlisi: Tempo araması her turda 500 trace sınırına dayanıyor ve bu uyarı yalnızca logda görünüyor.

## Ortam

| Bileşen | Durum |
| --- | --- |
| Neo4j | Kök compose (`depmap-platform`), sağlıklı. Oturum başında 24 saattir açıktı; `up -d --wait` ile doğrulandı |
| Test ortamı | `testbed/docker-compose.yml`, 11 container sağlıklı. Oturum başında 25 saattir açıktı; `up -d --wait` ile doğrulandı, yeniden kurulmadı |
| Yük | Locust, `LOAD_RUN_TIME` yok (süresiz, log: "No run time limit set"), 2 kullanıcı; 22:06:00 UTC'de başladı |
| Platform | `java -jar platform/target/platform-0.1.0-SNAPSHOT.jar` (develop 1b3e531'den derlendi), port 8080; 22:11:10 UTC'de, beş dakikadan fazla yük aktıktan sonra açıldı |
| Platform ayarları | `.env.example`'daki `STATIC_SCAN_ROOTS` (yedi servis tek tek) ve `CORS_ALLOWED_ORIGINS=http://localhost:5173`; diğerleri varsayılan (`INGEST_INITIAL_DELAY` 15 sn, `INGEST_INTERVAL` 5 dk, `TEMPO_LOOKBACK` 15 dk) |
| Arayüz | `npm run dev` (Vite 6.4.6), `http://localhost:5173`, gerçek API modu (`ui/.env.development` yok, üst çubukta mock rozeti yok) |
| Makine | Windows 10, 15,8 GB RAM; Docker'a ayrılan bellek 7,65 GiB |

**Bellek:**

| Zaman (UTC) | Durum | Boş fiziksel bellek |
| --- | --- | --- |
| 22:05:26 | Platform başlamadan önce (testbed ve Neo4j açık, yük yok) | 0,9 GB |
| 22:14:28 | Platform, Vite, yük ve S3 sonrası | 1,01 GB |

22:14:28'de platform JVM'i 256 MB, Neo4j 582 MiB (sınır 1 GiB), Tempo 1,33 GiB kullanıyordu. Tempo oturum başında 790 MiB'tı. Bellek darlığı nedeniyle kapanan bileşen olmadı.

İlk tur 22:11:45 UTC'de başladı ve 20,7 sn sürdü. S3 turu 22:13:21 UTC'de başladı ve 21,0 sn sürdü.

## Ölçümler (S3 öncesi, ilk tur)

### `GET /ingest/status`

| Alan | Beklenen | Ölçülen |
| --- | --- | --- |
| `sources.TRACE` | OK | OK |
| `sources.STATIC` | OK | OK |
| `sources.MANUAL` | OK | OK |
| `counts.services` | 8 | 8 |
| `counts.edges` | 14 | 14 |
| `counts.dependsOn` | 12 | 12 |
| `warnings` | — | `[]` (boş) |
| `graphReady` | true | true |

### `GET /impact?service=account`

| Alan | Beklenen | Ölçülen |
| --- | --- | --- |
| `certainCount` | 6 | 6 |
| `potentialCount` | 0 | 0 |
| Etkilenenler | channel-api, customer, transfer (1); fraud, ledger (2); notification (3) | Aynı; hepsi KESIN, güç 9 |
| Risk | — | 71,3 YUKSEK, SPOF adayı, döngüde |

### `GET /impact?service=ledger`

| Servis | Beklenen | Ölçülen | Uzaklık | Güç | Yol |
| --- | --- | --- | --- | --- | --- |
| notification | KESIN | KESIN | 1 | 9 | notification → ledger |
| transfer | POTANSIYEL | POTANSIYEL | 2 | 3 | transfer → notification → ledger |
| channel-api | POTANSIYEL | POTANSIYEL | 3 | 3 | channel-api → transfer → notification → ledger |

Özet: `certainCount` 1, `potentialCount` 2, risk 37,9 DUSUK.

### `GET /criticality` (ilk üç satır)

| Sıra | Beklenen | Ölçülen | Skor | Seviye |
| --- | --- | --- | --- | --- |
| 1 | account, YUKSEK | account | 71,3 | YUKSEK |
| 2 | customer | customer | 63,6 | ORTA |
| 3 | transfer | transfer | 62,6 | ORTA |

### `GET /cycles`

| # | Beklenen | Ölçülen |
| --- | --- | --- |
| 1 | {account, customer} | {account, customer} |
| 2 | {transfer, notification, ledger} | {ledger, notification, transfer} |

### `GET /graph`: `transfer → notification` kenarı

| Alan | Beklenen | Ölçülen |
| --- | --- | --- |
| `sources` | `["STATIC"]` | `["STATIC"]` |
| `confidence` | 3 | 3 |
| `class` | POTANSIYEL | POTANSIYEL |
| `callCount`, `lastSeen` | — | `null`, `null` |

Grafın kendisi: 8 düğüm, 12 kenar (`DEPENDS_ON` görünümü).

### Swagger ve arayüz

- `/swagger-ui.html`, `/swagger-ui/index.html`'e yönlendiriyor ve 10 uç listeliyor: `POST /api/v1/ingest/refresh`, `GET /api/v1/ingest/status`, `/teams`, `/services`, `/services/{name}`, `/impact`, `/graph`, `/cycles`, `/criticality`, `/config`. Uç listesi sayfanın DOM'undan okundu, görüntü yalnızca üst kısmı gösteriyor.
- Arayüz gerçek API ile açıldı: üst çubukta `HAZIR`, "Son tur" saati ve Yenile düğmesi görünüyor. Harita 8 servis ve 12 bağımlılık çiziyor. core-banking altıgen (dış sistem), Kafka kenarları topic etiketli. Döngü üyeleri turkuaz çerçeveli.

![S3 öncesi canlı harita](img/hafta3/01-harita-once.jpg)

![Swagger UI](img/hafta3/03-swagger.jpg)

## S3 provası

**Adımlar:**

1. 22:13:11 UTC: `docker compose -f testbed/docker-compose.load.yml run --rm high-amount-transfer` (varsayılan `HIGH_AMOUNT=100000`). Yanıt HTTP 200, `status: COMPLETED`, `amount: 100000.0`, `highAmount: true`. Trace kimliği `e132e71eeadb60904e663d3504ba608b`.
2. 22:13:20 UTC civarı: arayüzde Yenile düğmesine basıldı. Tur 22:13:21'de başladı, 21,0 sn sürdü.
3. Tur bitince API yeniden ölçüldü ve ekran görüntüsü alındı. Sayfanın `performance.timeOrigin` değeri 22:12:46 UTC. Bu, sayfanın Yenile'den önce yüklendiğini ve sonra yeniden yüklenmediğini gösterir.

### `transfer → notification` kenarı

| Alan | Önce | Sonra | Beklenen (sonra) |
| --- | --- | --- | --- |
| `sources` | STATIC | TRACE, STATIC | TRACE+STATIC |
| `confidence` | 3 | 8 | 8 |
| `class` | POTANSIYEL | KESIN | KESIN |
| `callCount` | null | 1 | — |
| `p95Ms` | null | 1717,6 | — |
| `lastSeen` | null | 2026-12-13T22:13:14Z | — |

Güven, Analiz Kuralları §2'ye göre en yüksek kaynak (TRACE 7) + diğer kaynak (STATIC +1) = 8. `callCount` 1 < 100 olduğu için sıklık bonusu yok. Diğer TRACE+STATIC kenarlar sıklık bonusuyla 9.

### `GET /impact?service=ledger`

| Servis | Önce | Sonra | Beklenen (sonra) |
| --- | --- | --- | --- |
| notification | KESIN (uzaklık 1, güç 9) | KESIN (1, 9) | KESIN |
| transfer | POTANSIYEL (2, güç 3) | KESIN (2, güç 8) | KESIN |
| channel-api | POTANSIYEL (3, güç 3) | KESIN (3, güç 8) | KESIN |
| **Özet** | kesin 1, potansiyel 2, risk 37,9 DUSUK | kesin 3, potansiyel 0, risk 41,7 ORTA | — |

`account` etki kümesi değişmedi (kesin 6, potansiyel 0). Döngüler değişmedi (aynı iki SCC). Sayılar aynı kaldı: services 8, edges 14, dependsOn 12.

### `GET /criticality`: önce ve sonra

| Servis | Önce sıra | Önce skor | Önce seviye | Sonra sıra | Sonra skor | Sonra seviye | Fark |
| --- | --- | --- | --- | --- | --- | --- | --- |
| account | 1 | 71,3 | YUKSEK | 1 | 70,1 | YUKSEK | −1,2 |
| customer | 2 | 63,6 | ORTA | 2 | 62,8 | ORTA | −0,8 |
| transfer | 3 | 62,6 | ORTA | 3 | 62,7 | ORTA | +0,1 |
| core-banking | 5 | 42,1 | ORTA | 4 | 47,1 | ORTA | +5,0 |
| fraud | 4 | 43,7 | ORTA | 5 | 42,6 | ORTA | −1,1 |
| ledger | 6 | 37,9 | DUSUK | 6 | 41,7 | ORTA | +3,8 |
| notification | 8 | 15,0 | DUSUK | 7 | 30,1 | DUSUK | +15,1 |
| channel-api | 7 | 25,0 | DUSUK | 8 | 25,0 | DUSUK | 0 |

Değişimin nedenleri (API yanıtlarındaki ham değerlerden):

- **notification:** fan-in 0 → 1, kesin etki 0 → 3, betweenness 0 → 4. En büyük artış.
- **ledger ve core-banking:** kesin etki kümeleri büyüdü (ledger 1 → 3, core-banking 2 → 4; potansiyeller kesine döndü). ledger DUSUK'tan ORTA'ya çıktı.
- **transfer:** fan-out 2 → 3, betweenness 7 → 11. Skor neredeyse aynı kaldı.
- **account, customer, fraud:** kendi kenarları değişmedi. Skorlar, normalize edilen faktörler yüzünden düştü. account için betweenness ham değeri 0,214 → 0,136 (en büyük betweenness 7'den 11'e çıktı) ve çağrı hacmi ham değeri 0,668 → 0,659. Etki alanı, tier ve fan-in puanları aynı.

İlk üç sıra değişmedi. Ancak customer (62,8) ile transfer (62,7) arasında yalnızca 0,1 puan kaldı.

### Harita

S3 sonrası haritada `transfer → notification` kenarı düz gri ok olarak görünüyor. ledger düğümü yeşilden turuncuya döndü (DUSUK → ORTA). "Son tur" saati 01:11:45'ten 01:13:21'e (yerel saat) değişti. Sayfa yeniden yüklenmedi.

![S3 sonrası harita, sayfa yenilenmeden](img/hafta3/02-harita-s3-sonrasi.jpg)

### Demoyu tekrarlamak: grafı sıfırlama (G4 için)

S3'ten sonra #9 kenarı Neo4j'de TRACE kaynağını korur. Analiz Kuralları §2'ye göre TRACE gözlemi 7 gün boyunca tam puan (7) alır ve kenar KESIN (8) kalır. Sonra TRACE bayatlar (4) ve kenar 4 + 1 = 5, POTANSIYEL olur; demodaki başlangıç durumuna (yalnızca STATIC, 3) kendiliğinden dönmez. Bu yüzden demoyu baştan göstermek için iki şey sıfırlanmalı:

1. **Neo4j verisi:** kök compose projesindeki `neo4j-data` volume'u (Docker adı `depmap-platform_neo4j-data`).
2. **Tempo'daki yüksek tutarlı trace:** `TEMPO_LOOKBACK` (15 dk) penceresinin içindeyse ilk tur #9'u yeniden TRACE ile bulur. Ya 15 dakikadan fazla beklenir ya da Tempo volume'u (`depmap_tempo-data`) da silinir.

```
# 1. Platformu durdur.
# 2. Neo4j'yi verisiyle birlikte sil ve yeniden kaldır (yalnızca depmap-platform_neo4j-data silinir):
docker compose down -v
docker compose up -d --wait
# 3a. Yüksek tutarlı transferin üzerinden 15 dakikadan fazla geçtiyse doğrudan 4'e geç.
# 3b. Geçmediyse Tempo'yu da sıfırla (testbed'in tüm volume'ları silinir; şu an yalnızca tempo-data var):
docker compose -f testbed/docker-compose.yml down -v
docker compose -f testbed/docker-compose.yml up -d --build --wait
docker compose -f testbed/docker-compose.load.yml up -d
# 4. 5 dakika yük aksın, sonra platformu başlat. İlk turda #9 yine STATIC, güven 3, POTANSIYEL olmalı.
```

Bu sıfırlama adımları bu oturumda **denenmedi**. Ortam kapatılırken volume'lar korundu, yani Neo4j'de #9 şu an TRACE+STATIC olarak duruyor. G4'te demodan önce yukarıdaki adımlar uygulanıp ilk turun sonucu kontrol edilmeli.

## Bulgular ve takip

| # | Bulgu | Takip | Sahip |
| --- | --- | --- | --- |
| 1 | Her iki turda da TraceAdapter logu "Tempo araması limite dayandı (500 trace, TEMPO_SEARCH_LIMIT=500)" uyarısını yazdı. İlişkiler 15 dakikalık pencerenin bir örneğinden çıkıyor; nadir yollar kaçabilir ve `callCount` gerçek hacmi göstermez. S3'teki tek trace bu oturumda yakalandı. Uyarı `/ingest/status` içindeki `warnings` dizisine yansımıyor (dizi boş). | Yeni issue: uyarının API'ye taşınması ve demo için limit/pencere ayarı | C8 (#94) |
| 2 | `lastRunAt` turun bitiş değil, başlangıç zamanı (ilk tur: platform 22:11:30'da açıldı, 15 sn gecikme, `lastRunAt` 22:11:45, süre 20,7 sn). Arayüzdeki "Son tur" saati de başlangıcı gösteriyor. Sözleşmedeki anlamla karşılaştırılmalı. | E3 notu / REST API Sözleşmesi kontrolü | F3 (#26) |
| 3 | Haritada transfer, notification ve ledger neredeyse aynı doğru üzerinde. `transfer.completed` ve `ledger.posted` etiketleri üst üste biniyor. S3 öncesi potansiyel `transfer → notification` kenarı (güven 3, ince) bu çakışma yüzünden ekran görüntüsünde ayırt edilemiyor. | Harita cilası (F issue'su) | F3 (#26) |
| 4 | Arayüzde servis seçimi, yan panel ve kritiklik tablosu henüz bağlı değil: haritada düğüme tıklamak paneli doldurmuyor, tablo alanı "8 servis sıralandı. Tablo bu alanda gösterilecek." yazıyor. Bu yüzden etki boyamasının ekran görüntüsü alınamadı. Bu bileşenler sonraki F issue'larının kapsamında. | Sonraki F issue'ları | F3 (#26) panel, F4 (#27) tablo |
| 5 | Boş fiziksel bellek, platform başlamadan önce 0,9 GB, tüm bileşenler açıkken 1,01 GB. Kapanma olmadı ama pay dar. Tempo, oturum boyunca 790 MiB'tan 1,33 GiB'a çıktı. | G4 demo makinesi hazırlığı | G4 (#33) |
| 6 | S3 sonrası customer (62,8) ile transfer (62,7) arasında 0,1 puan var. Çağrı hacmindeki küçük oynamalar 2. ve 3. sırayı yer değiştirebilir. | Bilgi; demo anlatımında belirtilmeli | G4 (#33) |
| 7 | `notification` çağrısının p95'i 1717,6 ms (tek örnek). notification ilk kez çağrıldığı için soğuk başlangıçtan gelmesi muhtemel; ölçülmedi. | Bilgi | G2 (#31) |
| 8 | `high-amount-transfer` çalıştırılınca compose "a network with name depmap-testbed exists but was not created for project depmap-load" uyarısını veriyor. Transfer etkilenmedi. | B notu (kozmetik) | G4 (#33) |

Her maddeye ilgili issue'da "Danışman notu (Hafta 3 kontrolü)" yorumu eklendi. Graf sıfırlamanın denenmesi de G4 (#33) notunda.

## Kapanış

Platform ve Vite durduruldu. Yük, test ortamı ve kök compose projeleri `down` ile kapatıldı. Volume'lar korundu (Neo4j'de #9 artık TRACE+STATIC). Çalışma ağacında yalnızca bu rapor ve görüntüleri var.
