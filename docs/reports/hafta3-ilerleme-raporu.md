# Hafta 3 İlerleme Raporu

**Tarih:** 14 Aralık 2026 · **Dal:** `develop` · **Sürüm:** v0.3.0

## Özet

Hafta 3 sonunda platform, toplanan bağımlılık grafı üzerinde analiz yapıyor ve sonucu canlı arayüzde gösteriyor. Bir servis değişirse kimin etkileneceğini kesin ve potansiyel olarak ayırıyor. Her servise 0-100 arası, faktör faktör açıklanan bir risk skoru veriyor. Döngüleri ve SPOF adaylarını buluyor. Sonuçları belgelenmiş bir REST API ve Swagger arayüzüyle sunuyor. Kaynak kodu da tarıyor: Feign istemcileri, Kafka topic'leri ve sunulan uçlar artık STATIC kaynağı olarak grafa giriyor. Arayüz varsayılan olarak gerçek API'ye bağlı ve yeni toplama turunu sayfa yenilenmeden haritaya yansıtıyor. En güçlü kanıt S3 provası: kodda görünen ama trafikte hiç görülmemiş `transfer → notification` bağımlılığı, 100.000 TL'lik tek bir transferle potansiyelden (güven 3) kesine (güven 8) geçti ve harita sayfa yenilenmeden güncellendi.

## 1. Bu hafta yapılanlar

Analiz çekirdeği, REST API, kod tarayıcı ve arayüz bağlantısı tamamlandı; hepsi `develop`'a birleşti ve v0.3.0 olarak etiketlendi.

| ID | İş | Çıktı | PR |
| --- | --- | --- | --- |
| D1 | Etki analizi algoritması | `ImpactAnalyzer`: ters yönde, derinlik sınırlı, katmanlı en güçlü yol. Her etkilenen için uzaklık, güç, sınıf (KESIN/POTANSIYEL) ve yol | #82 |
| D2 | Graf ölçümleri | `GraphMetricsCalculator`: fan-in, fan-out, yönlü betweenness, çağrı hacmi, SCC (döngü), SPOF adaylığı | #83 |
| D3 | Risk skoru ve açıklama | `RiskScorer`: `R = 35E + 25T + 15F + 15B + 10V`, faktör faktör `riskBreakdown`; ağırlık ve eşikler ayardan | #84 |
| A2 | Genellik denetimi | Üretim kodunda test ortamına özgü ad arandı; AGENTS.md'ye "Genellik kuralı" eklendi; iki bulgu C6 ve arayüz işine taşındı | #85 |
| E1 | `/impact`, `/services`, `/services/{name}` | Neo4j'den okuyup analiz çekirdeğine veren `GraphReader` ve `AnalysisService`; 400, 404 (benzer ad önerisiyle), 503 hataları | #87 |
| E2 | `/graph`, `/criticality`, `/cycles`, `/teams`, `/config` | Harita, kritiklik tablosu ve döngü uçları; kenarsız servis için de risk skoru | #88 |
| E3 | `/ingest/refresh`, `/ingest/status`, zamanlayıcı | Tur arka planda başlar (202), çakışan istek 409 `INGEST_RUNNING`; kaynak bazında OK/FAILED | #89 |
| C6 | StaticAdapter | Servis başına kod tarama (JavaParser); Feign, Kafka ve sunulan uç dedektörleri; `STATIC_SCAN_ROOTS` ayarı | #90 |
| E4 | Hata biçimi, OpenAPI, örnek yanıtlar | Tüm `/api/v1` hataları `status, code, message, hint`; Swagger UI; `docs/api-examples/` gerçek uç cevaplarından | #91 |
| F6 | Arayüzü gerçek API'ye bağlama | Varsayılan gerçek API; durum çubuğu, Yenile düğmesi; yeni tur haritaya sayfa yenilenmeden yansır | #92 |
| A2 | Hafta 3 kontrolü | Canlı ölçümler ve S3 provası (`docs/reports/hafta3-kontrol.md`) | #93 |

Bu hafta eklenen bağımlılıklar (onaylı, sürümler parent POM'da): JGraphT 1.5.2 (D2), JavaParser 3.28.2 (C6), springdoc-openapi 2.8.17 (E4).

## 2. Teknoloji ve tasarım kararları

Kararların ortak noktası şu: her sonuç açıklanabilir olmalı ve kod yalnızca test ortamında değil, kurumdaki gerçek servislerde de çalışmalı.

| Karar | Neden | Elenen alternatif |
| --- | --- | --- |
| Etki analizi elle yazılmış, derinlik sınırlı, katmanlı "en zayıf halkası en güçlü yol" algoritmasıdır (D1) | JGraphT'nin hazır algoritmaları ya en kısa yolu (BFS, Dijkstra) ya da sınırsız en geniş yolu bulur. Hiçbiri derinlik sınırını ve en zayıf halka ölçütünü birlikte uygulamaz. Elle yazılan hesap tek sınıftır ve her adımı açıklanabilir | JGraphT algoritmasının sonucunu sonradan yamamak |
| Merkeziyet ve döngü tespiti JGraphT ile yapılır (D2) | Bu ölçümler için kütüphanede doğru ve test edilmiş hazır algoritmalar var (`BetweennessCentrality`, Kosaraju SCC) | Bunları da elle yazmak; Neo4j GDS (proje kısıtı gereği kullanılmıyor) |
| Fan-in, fan-out ve betweenness yalnızca kesin kenarlarla; SCC tüm kenarlarla hesaplanır | Potansiyel kenarlar risk skoruna etki alanı faktöründe 0,5 ağırlıkla zaten giriyor; ölçümlerde de sayılsa iki kez sayılırdı. Döngüde ise potansiyel kenarla kapanan döngü de bir risk işaretidir | Tüm ölçümleri aynı kenar kümesiyle hesaplamak |
| Risk skoru beş faktörün ağırlıklı toplamıdır ve her faktörün ham değeri ile puanı yanıtta listelenir | "Bu skor neden yüksek?" sorusu her zaman cevaplanabilir; puanların toplamı skora tam eşittir | PageRank gibi açıklaması zor ölçümler (yalnızca bilgi olarak gösterilebilir, skora girmez) |
| Ağırlıklar ve eşikler ayardan gelir, test ortamı sonucuna uydurulmaz | Ağırlık değişikliği önce Analiz Kuralları dokümanında kararla yapılır; ölçüm sonrası doğrulanacak (Analiz Kuralları §9). D3'te değiştirilmedi | Ağırlıkları testbed'de "beklenen" sırayı verecek şekilde ayarlamak |
| API sözleşmesi tek doğruluk kaynağıdır; `docs/api-examples/` dosyaları gerçek uç cevaplarından üretilir | Örnek ile kod ayrışamaz: `ApiIT` dosyaları her test koşusunda uç cevabıyla karşılaştırır. Arayüzün TypeScript tipleri ve mock verisi aynı dosyalara dayanır | Elle yazılmış örnek JSON (D3'te elle yazılmış `impact.json`'daki E puanının sözleşmeyle uyuşmadığı görüldü; E1'de gerçek cevapla değiştirildi) |
| Statik tarama servis başına yapılır; monorepo varsayılmaz | Kurumda her servis kendi reposunda (polyrepo) ve Bamboo hattında. Aynı tarayıcı çekirdeği orada tek repo üzerinde çalışacak; servis kimliği klasör adından değil `spring.application.name`'den gelir | Tek bir kök klasörü (monorepo) tarayan tarayıcı |
| Her istemci teknolojisi ortak `Detector` arayüzünü uygulayan ayrı bir dedektördür; Java kodu JavaParser ile sözdizimi ağacı olarak okunur | Yeni teknoloji (ör. RestTemplate) tarayıcıya dokunmadan eklenir. Sözdizimi ağacı, yorum satırındaki `@FeignClient`'ı saymaz ve çok satırlı anotasyonları okur | Metin araması (regex) |
| Bağımsız yml adres dedektörü kurum fazına ertelendi | Adresten servis adı çıkarmak, dış adreslerden "hayalet" servis düğümü üretme riski taşır | MVP'de yml'deki her adresi servis saymak |
| Genellik kuralı: üretim kodu test ortamına özgü servis, topic adı veya ölçülen sayı bilmez | Platform kurumdaki gerçek servisler için yazılıyor. Ayarı boş kaynak devre dışı kalır ve uyarı verir; testbed yolu yalnızca compose ve `.env.example`'da verilir | `testbed` yolunu varsayılan yapmak (A2 denetiminde bulundu, C6'da kaldırıldı) |
| Arayüzün varsayılan modu gerçek API'dir; mock yalnızca geliştirme sunucusunda açıkça seçilir | Production derlemesinde mock dalı ve örnek veri tamamen atılır; `dist/` içinde örnek servis adı bulunmadı (F6) | Mock'u varsayılan bırakmak; `.env.development` dosyasını commit etmek |

## 3. Risk skoru nasıl hesaplanıyor

Risk skoru beş faktörün ağırlıklı toplamıdır ve `account` 71,3 ile YÜKSEK eşiğini (70) geçen tek servistir.

```
R = 35·E + 25·T + 15·F + 15·B + 10·V
```

Her faktör 0-1 arasına normalize edilir (Analiz Kuralları §5). N toplam servis sayısıdır (test ortamında 8).

| Faktör | Normalizasyon | account ham değeri | Ağırlık | Puan |
| --- | --- | --- | --- | --- |
| E: Etki alanı | (kesin + 0,5 × potansiyel) / (N − 1) | 0,857 (6 kesin / 7) | 35 | 30,0 |
| T: Tier | Tier 1 = 1,0; Tier 2 = 0,6; Tier 3 = 0,3 | 1,0 | 25 | 25,0 |
| F: Fan-in | doğrudan kesin bağımlı sayısı / (N − 1) | 0,429 (3 / 7) | 15 | 6,4 |
| B: Betweenness | servisin değeri / en yüksek değer | 0,214 | 15 | 3,2 |
| V: Çağrı hacmi | gelen çağrı / en yüksek gelen çağrı | 0,668 (499 / 747) | 10 | 6,7 |
| **Toplam** | | | **100** | **71,3 (YÜKSEK)** |

Seviyeler: 70 ve üzeri YÜKSEK, 40-69 ORTA, 40 altı DÜŞÜK. Seviye yuvarlanmamış skordan belirlenir. Çağrı hacmi Hafta 2 kontrolündeki ölçümden gelir (servise gelen CALLS toplamı, Kafka hariç). Çağrı hacmi olmasa (V = 0) account 64,6 ile ORTA'ya düşerdi ve transfer (59,3) customer'ın (53,6) önüne geçerdi. Yani grafın yapısı tek başına gerçek kullanım yoğunluğunu göremez; V faktörü bu yüzden var.

Çizim: `docs/diagrams/risk-skoru-account.drawio`

## 4. Doğrulama

Beklenen değerlerin hepsi hem otomatik testlerde hem canlı ortamda tuttu.

**Otomatik testler** (son ilgili PR'lardaki koşulardan):

| Kapsam | Sonuç | Kaynak |
| --- | --- | --- |
| Platform (birim + Neo4j Testcontainers entegrasyon) | 405 test, 0 hata | E4, #91 (`mvn -q clean verify`) |
| Test ortamı servisleri | 98 test, 0 hata | C6, #90 |
| Arayüz (Vitest) | 8 dosya, 84 test, yeşil; `npm run build` başarılı | F6, #92 |

Algoritmik işlerde (D1, D2) testler önce yazıldı ve kırmızı görüldü; beklenen değerler `config/ground-truth.yaml` ve Analiz Kuralları'ndan alındı.

**Hafta 3 canlı kontrolü** (13 Aralık, test ortamı + yük + platform; ayrıntı: `docs/reports/hafta3-kontrol.md`):

| Kontrol | Beklenen | Ölçülen |
| --- | --- | --- |
| Kaynaklar (TRACE, STATIC, MANUAL) | OK | OK, OK, OK |
| Servis / temel kenar / `DEPENDS_ON` | 8 / 14 / 12 | 8 / 14 / 12 |
| `account` kesin etki | 6 | 6 |
| `ledger` etkisi | notification kesin; transfer, channel-api potansiyel | Aynı |
| Kritiklik ilk üç | account (YÜKSEK), customer, transfer | account 71,3 YÜKSEK, customer 63,6, transfer 62,6 |
| Döngüler | {account, customer}, {transfer, notification, ledger} | Aynı |
| `transfer → notification` | yalnızca STATIC, güven 3, POTANSIYEL | Aynı |
| Swagger UI | uçlar listelenir | 10 uç |

![S3 öncesi canlı harita](img/hafta3/01-harita-once.jpg)

![Swagger UI](img/hafta3/03-swagger.jpg)

**S3 provası:** 100.000 TL'lik tek transfer gönderildi, arayüzde Yenile'ye basıldı (tur 21,0 sn sürdü).

| Ölçüm | Önce | Sonra |
| --- | --- | --- |
| `transfer → notification` kaynakları | STATIC | TRACE, STATIC |
| `transfer → notification` güveni ve sınıfı | 3, POTANSIYEL | 8, KESIN |
| `ledger` değişirse: kesin / potansiyel | 1 / 2 | 3 / 0 |
| `ledger` riski | 37,9 DÜŞÜK | 41,7 ORTA |
| `notification` riski | 15,0 DÜŞÜK | 30,1 DÜŞÜK |
| Kritiklik ilk üç | account 71,3, customer 63,6, transfer 62,6 | account 70,1, customer 62,8, transfer 62,7 |

Güven 8, Analiz Kuralları §2'ye göre en yüksek kaynak (TRACE 7) + ikinci kaynak (STATIC +1) olarak hesaplandı. Sayfanın yüklenme zamanı (`performance.timeOrigin`) Yenile'den önceydi; harita sayfa yenilenmeden güncellendi.

![S3 sonrası harita, sayfa yenilenmeden](img/hafta3/02-harita-s3-sonrasi.jpg)

## 5. Karşılaşılan sorunlar ve çözümleri

Sorunların çoğu "test ortamına göre doğru ama kurumda yanlış olurdu" türündendi ve genellik denetimiyle yakalandı.

| Sorun | Etkisi | Çözüm |
| --- | --- | --- |
| StaticAdapter ilk tasarımda tek bir kök klasör (monorepo) taramayı varsayıyordu; `STATIC_REPO_ROOT` varsayılanı `testbed` idi | Kurumda her servis ayrı repoda; ayar verilmeyen bir kurum kurulumunda tarama sessizce boş dönerdi | Servis başına tarama (Mimari §10). `STATIC_SCAN_ROOTS` ayarının varsayılanı yok: boşsa kaynak devre dışı ve uyarı, yol yoksa FAILED (C6) |
| `testbed/` üst klasör olarak verilseydi `example-service` de bir servis olarak taranırdı | Grafa test ortamına ait olmayan bir servis girerdi | Test ortamında yedi servis klasörü tek tek verilir (compose ve `.env.example`) |
| Gizli bağımlılık #9 (`transfer → notification`) StaticAdapter bitene kadar örnek verilerde yoktu | E2'de örnek dosyalar ve testler #9 olmadan eksik kalıyordu | Geçici olarak `ground-truth.yaml`'dan tek bir STATIC ham kaydı verildi; C6'da bu kayıt kaldırıldı ve örnekler gerçek tarayıcıyla yeniden üretildi (14 kenar, 12 `DEPENDS_ON`) |
| Arayüzdeki `IngestStatus` tipi sözleşmeden sapmıştı | Arayüz, sözleşmedeki `graphReady` ve `counts.dependsOn` alanlarını ve ilk tur öncesi boş (`null`) dönen alanları tanımıyordu | Tip sözleşmeyle hizalandı: `graphReady`, `counts.dependsOn`, boş olabilen alanlar (E3) |
| Arayüzün varsayılan modu mock'tu ve örnek veri production derlemesine giriyordu | Canlı ortamda yanlışlıkla örnek veri gösterilebilirdi | Varsayılan gerçek API; mock dalı derlemede atılıyor (F6) |
| Hiç kenarı olmayan servisin risk skoru `null` dönüyordu | Kritiklik tablosunda boş satır, `/impact`'te 500 hatası | Metrikler katalogdaki tüm servisler için hesaplanıyor; kenarsız servis yalnızca tier puanı alıyor (E2) |
| Tempo araması her turda 500 trace sınırına dayanıyor | İlişkiler 15 dakikalık pencerenin bir örneğinden çıkıyor; nadir yollar kaçabilir, `callCount` gerçek hacmi göstermez. Uyarı yalnızca logda | Henüz çözülmedi: uyarının API'ye taşınması ve limit ayarı için C8 (#94) açıldı |

## 6. Sınırlılıklar

Bilinen sınırlılıkların hiçbiri Hafta 3 ölçümlerini bozmadı, ama kurumda ve demoda dikkat gerektiriyor.

- **Başka sınıftaki sabitler:** Tarayıcı sabitleri yalnızca aynı tipte çözer; başka sınıftaki bir sabitle yazılmış yol veya topic uyarıya düşer.
- **Profil dosyaları:** `application-<profil>.yml` okunmaz, çünkü hangi profilin çalıştığı repodan bilinemez. Config server, Helm değerleri ve ortam değişkenleri de görülmez.
- **Ortak kütüphane uçları:** Paylaşılan bir kütüphanenin sunduğu uçlar (test ortamında `service-common` içindeki `/admin/chaos`) servislerin uç listesine girmez; kurum için karar gerekiyor.
- **`view=full` yok:** `/graph` yalnızca `DEPENDS_ON` görünümünü verir; tam görünüm istenirse 400 döner.
- **Sıralama farkları ince:** account YÜKSEK eşiğini yalnızca ~1,3 puan farkla geçiyor. S3 sonrasında customer (62,8) ile transfer (62,7) arasında 0,1 puan kaldı; çağrı hacmindeki küçük oynamalar 2. ve 3. sırayı değiştirebilir.
- **Tempo arama sınırı:** 500 trace sınırı nedeniyle çağrı sayıları örneklemdir (C8).
- **Bellek:** Tüm bileşenler açıkken boş fiziksel bellek 1,01 GB idi (15,8 GB RAM'li makinede). Tempo oturum boyunca 790 MiB'tan 1,33 GiB'a çıktı. Kapanma olmadı ama demo makinesi için pay dar.
- **Arayüz eksikleri:** Servis seçimi, etki boyama, yan panel ve kritiklik tablosu henüz bağlı değil. Haritada transfer, notification ve ledger aynı doğruda duruyor; Kafka etiketleri çakışıyor.

## 7. Hafta 4 planı

Hafta 4'ün hedefi arayüzü tamamlamak ve demoyu tek komutla, temiz bir makinede tekrarlanabilir hâle getirmek.

| ID | İş |
| --- | --- |
| F3 | Etki boyama ve yan panel |
| F4 | Kritiklik tablosu, SPOF ve döngü işaretleri |
| G1 | Hata enjeksiyonu demo betiği |
| G2 | Uçtan uca doğrulama ve precision/recall |
| G3 | Tek komutla tüm ortam |
| G4 | Demo akışı, Playwright testi ve prova (grafı sıfırlama adımlarının denenmesi dahil) |
| H1 | README ve mimari çizim |
| H2 | Proje raporu |
| H3 | Sunum |
| C8 | Tempo arama sınırı uyarısı |
| D4 | Endpoint seviyesinde etki analizi |
| F5 | Ekipler paneli ve ingest durum çubuğu (zaman kalırsa) |

**Hafta 4 sonu beklentisi:** temiz bir makinede `docker compose up` ile her şey ayağa kalkar (G3) ve demo 10 dakikayı geçmeden baştan sona gösterilir (G4).

Veri akışı çizimi: `docs/diagrams/veri-akisi-hafta3.drawio`

## Doğrulanamayanlar

- Hafta 2 ilerleme raporu ve Hafta 2 veri akışı çizimi depoda yok. Bu raporun yapısı ve "Hafta 2 çiziminde StaticAdapter ile REST API kesikliydi" bilgisi istemden alındı, dosyadan doğrulanmadı.
- Grafı sıfırlama adımları (demoyu baştan göstermek için) `hafta3-kontrol.md`'de yazılı ama denenmedi; G4'te denenecek.
- account için ham betweenness değeri kaynaklarda yalnızca normalize hâliyle (0,214) var; ham sayı yazılmadı.
- Ground truth grafı için sayısal betweenness değerleri teste yazılmadı ve ölçülmedi.
- SPOF hesabının her servis için etki analizi çalıştırmasının 50 düğümdeki süresi ölçülmedi.
- S3'teki `notification` p95 değerinin (1717,6 ms, tek örnek) soğuk başlangıçtan gelip gelmediği ölçülmedi.
