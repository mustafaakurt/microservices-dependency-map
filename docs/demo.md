# Demo akışı

Canlı demonun adım adım akışı. Ana akış 10 dakikanın altındadır (9:45). "Zaman kalırsa" sahneleri ayrı işaretlidir; süre yetmezse atlanır. Her sahnede tahmini süre, yapılacak iş, ekranda beklenen ve söylenecek olan yazılıdır. Sayılar 21.12.2026 dizüstü provasından (sıfırlanmış ortam) ve `docs/notes/` altındaki ölçümlerden gelir.

Adres: dizüstünde <http://localhost:8088>, sunucuda `https://<DEMO_DOMAIN>` (basic auth). Senaryo ve Playwright testi iki ortamda da aynıdır; yalnızca adres ve parola değişir.

## 1. Hazırlık (demo başlamadan, süreye dahil değil, ~15 dk)

**Bellek.** Gereksiz uygulamaları kapat (tarayıcıda yalnızca demo sekmesi, IDE ve sohbet uygulamaları kapalı). Boş fiziksel belleği yığın kapalıyken ölç (PowerShell):

```powershell
$os = Get-CimInstance Win32_OperatingSystem; "{0:N2} GB boş" -f ($os.FreePhysicalMemory / 1MB)
```

Yığın ilk turdan hemen sonra 4.784,3 MiB, S3'ten sonra 5.621,8 MiB kullandı (Tempo 133 → 671 MiB büyüdü). Provada (15,79 GB'lık dizüstü) yığın kapalıyken 4,17 GB boştu; ilk turdan hemen sonra 0,32 GB'a indi, S3'ten sonra 1,23 GB'tı. Akış bu bellekle sorunsuz çalıştı, JVM sınırı gerekmedi. Boş bellek yığın kapalıyken 4 GB'ın altındaysa önce başka uygulamalar kapatılır. Sunucu 16 GB, orada bu sınır yok.

**Sıfırlama (zorunlu).** Sıfırlanmamış ortamda #9 (`transfer → notification`) son S3'ten beri 7 gün KESIN kalır ve S3 sahnesinde görünür bir değişiklik olmaz. Sıra önemlidir: yük üreteci önce durur.

Dizüstü (depo kökünde):

```
docker compose stop load-generator
docker compose down -v
docker compose up -d --build
```

Sunucu (SSH ile, depo kökünde):

```
docker compose -f docker-compose.yml -f deploy/server/docker-compose.server.yml stop load-generator
docker compose -f docker-compose.yml -f deploy/server/docker-compose.server.yml down -v
docker compose -f docker-compose.yml -f deploy/server/docker-compose.server.yml up -d --build
```

Sunucuda `down -v`, Caddy'nin sertifikasını tutan `caddy-data` volume'unu da siler; her sıfırlamada yeni sertifika istenir (Let's Encrypt oran sınırı, `docs/notes/G5.md`). Sunucuda sıfırlama demodan önce bir kez yapılır.

**Bekleme.** Provada `up` 4 dk 56 sn'de döndü (imajlar ve derleme önbelleği hazırdı), ilk tur 1 dk 13 sn sonra bitti. İlk turdan sonra JVM'lerin ısınması için en az 5 dakika daha beklenir: G2'de açılıştan 1 dk sonraki turda `channel-api → transfer` p95'i 5058,9 ms, sonraki turda 2844,1 ms çıktı.

**Kontroller.**

```
powershell -ExecutionPolicy Bypass -File testbed/scripts/verify-stack.ps1     # Linux/sunucu: testbed/scripts/verify-stack.sh
cd testbed/e2e && npm test                                                   # Playwright duman testi
```

- `verify-stack`: TRACE, STATIC, MANUAL `OK`; account için 6 kesin etki ve `YUKSEK`.
- Playwright: "account seçilince 6 servis kesin etkilenen olarak boyanır" geçer. Sunucu için `DEMO_BASE_URL=https://<DEMO_DOMAIN>`, `DEMO_USER`, `DEMO_PASSWORD` ortam değişkenleri verilir (ayrıntı: bölüm 6).
- Arayüzde notification seçilince "0 kesin, 3 potansiyel" görünmeli. Görünmüyorsa ortam sıfırlanmamıştır.

**Ekran.** Tarayıcı tam ekran (F11). Ekran ölçeği %100 ya da tarayıcı yakınlaştırması %90. Alt panel (kritiklik tablosu) kapalı başlar; yalnızca 4. sahnede açılır ve sonra kapatılır. Ekran %125 ölçek ve 682 px yükseklikteyken alt panel açılınca harita ~200 px'e iniyor (F4 notu).

**Açık tutulacak pencereler.** Tarayıcıda arayüz; terminal depo kökünde (dizüstü) ya da sunucuya SSH ile bağlı; `docs/reports/chaos-account.md` ve `docs/notes/G1.md` (5. sahne) bir düzenleyicide.

## 2. Ana akış (toplam 9:45)

| # | Sahne | Tahmini süre | Birikimli |
| --- | --- | --- | --- |
| 1 | Problem ve harita | 1:15 | 1:15 |
| 2 | account etki boyaması ve endpoint seviyesi | 2:00 | 3:15 |
| 3 | Gizli bağımlılık (S3) | 3:00 | 6:15 |
| 4 | Kritiklik tablosu | 1:15 | 7:30 |
| 5 | Hata enjeksiyonu karşılaştırması (kayıtlı sonuç) | 1:30 | 9:00 |
| 6 | Doğruluk ve kapanış | 0:45 | 9:45 |

### Sahne 1: Problem ve harita (1:15)

**Yap:** Arayüzü aç; seçim yok, alt panel kapalı.

**Ekranda beklenen:** Başlıkta "8 servis, 12 bağımlılık". Düğümler risk rengiyle dolu. Oklar bağımlı olandan bağımlı olunana doğru. Kenar kalınlığı güveni gösterir. Kafka ilişkileri topic adıyla etiketli. `core-banking` altıgen (dış sistem). Üstte veri toplama durumu (son tur zamanı).

**Söyle:** "Bu servise dokunursam kimler etkilenir ve ne kadar riskli?" Bağımlılıklar üç kaynaktan çıkarılır: çalışan trafiğin trace'leri (Tempo), kaynak kod taraması (Feign ve `application.yml`) ve elle tanımlanan dış sistemler (YAML). Ok yönü etki yönünün tersidir: A, B'yi çağırıyorsa B'deki değişiklik A'yı etkiler. Test ortamında 7 servis ve bir dış sistem var; ilişkileri biz tasarladık, bu yüzden doğruluğu ölçebiliyoruz.

### Sahne 2: account etki boyaması ve endpoint seviyesi (2:00)

**Yap:** Haritada `account` düğümüne tıkla.

**Ekranda beklenen:**
- Yan panel: "Yüksek risk", risk skoru ~70 / 100 (provada 71,5, S3 turundan sonra 70,3), "6 kesin, 0 potansiyel etkilenen servis; 6 ekip", "SPOF adayı" ve "Döngü" rozetleri.
- Etkilenen servisler: Doğrudan channel-api, transfer, customer; Dolaylı fraud, ledger, notification.
- Haritada account mor (değişen), doğrudan etkilenenler kırmızı, dolaylılar turuncu; yol üzerindeki kenarlar vurgulu, geri kalan soluk.

**Söyle:** account'u değiştirirsem 6 servis etkilenir; 3'ü onu doğrudan çağırıyor, 3'ü zincirden geliyor. ledger ve notification account'u hiç çağırmıyor, transfer'in Kafka mesajlarını dinledikleri için etkileniyorlar (S4, asenkron zincir). account ile customer birbirini çağırıyor; döngü işaretli ve analiz sonsuza girmiyor (S2).

**Yap:** Yan paneldeki "Endpoint'ler" listesinde `GET /accounts/{id}/balance` satırına tıkla.

**Ekranda beklenen:** Başlıkta "Endpoint: GET /accounts/{id}/balance" ve "Servis seviyesine dön". "4 kesin" etkilenen: channel-api, transfer (doğrudan), ledger, notification (dolaylı). customer ve fraud soluk.

**Söyle:** Servisin tamamı değil yalnızca bakiye ucu değişiyorsa etki 6'dan 4'e iner. customer account'un başka bir ucunu (`GET /accounts/summary`) çağırıyor, onunla birlikte fraud da düşüyor (D4). Sonra "Servis seviyesine dön".

### Sahne 3: Gizli bağımlılık, S3 (3:00)

**Yap:** `Esc` ile seçimi kaldır, `notification`'a tıkla.

**Ekranda beklenen:** "Düşük risk", "0 kesin, 3 potansiyel etkilenen servis". transfer, channel-api, ledger "Potansiyel" rozetli; haritada koyu sarı dolgulu ve kesikli kenarlı. transfer → notification kenarı kesikli çizgi.

**Söyle:** transfer, notification'ı yalnızca 50.000 TL üstü transferde senkron çağırır. Normal trafik bu yolu hiç tetiklemiyor; trace'te yok, yalnızca kod taramasında var. Bu yüzden güven 3 ve sınıf "potansiyel". Statik tarama olmasaydı bu bağımlılık hiç görünmezdi.

**Yap:** Terminalde yüksek tutarlı tek transferi gönder:

- Dizüstü (depo kökünde):

  ```
  docker compose run --rm high-amount-transfer
  ```

- Sunucu (SSH ile, depo kökünde):

  ```
  docker compose -f docker-compose.yml -f deploy/server/docker-compose.server.yml run --rm high-amount-transfer
  ```

  Sunucuda yalnızca Caddy dışarı açık; test servislerinin portları kapalı. Transferi tarayıcıdan ya da dizüstünden göndermenin yolu yok, tek yol sunucuda bu komut.

**Ekranda beklenen (terminal):** Provada komut 9,0 sn'de döndü. Çıktı iki satırdır:

```
HTTP 200: {"transferId":"…","status":"COMPLETED","fromAccountId":"A1","toAccountId":"A3","amount":100000.0,"currency":"TRY","highAmount":true}
trace id: …
```

**Yap:** Arayüzde "Yenile"ye bas.

**Bekleme ve dolgu (~40 sn planla):** Provada Yenile'den turun bitmesine kadar 30,4 sn geçti (tur 28,1 sn). O sırada ortam 6 dakikalıktı ve Tempo arama sınırı (1000) dolmamıştı. Ortam 15 dakikayı geçince sınır dolar ve tur konteynerde 36-42 sn sürer (G3); demoda bu süre esas alınır. Tur sürerken üstte "TOPLANIYOR" rozeti görünür, Yenile pasif olur. Bu sürede şunlar anlatılır:
- Güven nasıl hesaplanıyor: kaynakların ağırlığı toplanır. Kod taraması 3; trace 5 eklenince 8 olur ve kenar "kesin" sınıfına geçer.
- Bayatlık kuralı: trace'te bir kez görülen kenar 7 gün kesin kalır, sonra 5'e (potansiyel) iner. Kendiliğinden 3'e dönmez. Bu yüzden demo öncesi ortam sıfırlandı.
- Toplama turu: platform son 15 dakikanın en yeni 1000 trace'ini okur. Tur periyodik çalışır (5 dk); "Yenile" turu hemen başlatır.

**Ekranda beklenen (tur bitince):** Rozet "HAZIR" olur. notification seçiliyken panel "3 kesin, 0 potansiyel etkilenen servis" gösterir: transfer Doğrudan (güç 8), channel-api ve ledger Dolaylı. Risk skoru 15,0'dan 30,1'e çıkar, seviye Düşük kalır. Haritada transfer → notification kenarı kalınlaşır ve düz çizgi olur. Arayüz yeni tur bitince harita ve paneli kendiliğinden yeniler; provada sonuç Playwright ile yeni yüklenen sayfada görüldü, canlı yenilenmenin elle denenmesi anlatımlı provada yapılır.

**Söyle:** Aynı kenar şimdi trace ve kod taramasının ikisinde de var; güven 3'ten 8'e çıktı (G2 ölçüm 2: TRACE + STATIC, güven 8, KESIN).

### Sahne 4: Kritiklik tablosu (1:15)

**Yap:** `Esc`, "Kritiklik tablosu" düğmesi. Gösterdikten sonra "Alt paneli kapat".

**Ekranda beklenen:** Satırlar risk skoruna göre sıralı. Provada (S3 sonrası): account 70,3 YÜKSEK; customer 62,8 ve transfer 62,5 ORTA; core-banking 47,1; fraud 42,4; ledger 41,7; notification 30,1; channel-api 25,0. account ve customer "SPOF adayı" rozetli, core-banking "Dış sistem" rozetli.

**Söyle:** Risk skoru beş faktörün ağırlıklı toplamıdır: etki alanı (35), tier (25), fan-in (15), betweenness (15), çağrı hacmi (10). Ağırlıklar konfigürasyondan gelir. Sıra yerine skor ve gerekçe anlatılır: customer ile transfer arasındaki fark çok küçük (Hafta 3'te 0,1, provada 0,3 puan); turdan tura 2. ve 3. sıra yer değiştirebilir. Bir satıra tıklayınca o servisin etkisi haritada boyanır.

### Sahne 5: Hata enjeksiyonu karşılaştırması, kayıtlı sonuç (1:30)

**Yap:** `docs/reports/chaos-account.md` tablosunu göster (ya da `docs/notes/G1.md` "Ölçüm: account" ve "Hedefli deney").

**Ekranda beklenen:** account'a %100 hata verildiğinde 7 satırlık tablo: channel-api, customer, transfer hata artışı; ledger ve notification trafik düşüşü (-%100); fraud "gözlenmedi". KESIN kesinliği 5/6, duyarlılığı 5/5.

**Söyle:**
- Platform 6 servisi tahmin etti; 5'inde etki gerçekten gözlendi. Gözlenen 5 servisin hepsi tahmin edilmişti; kaçırılan yok.
- fraud hata görmedi: account'a customer üzerinden bağlı; o pencerede fraud'a hata hiç ulaşmadı.
- Asenkron etki hata olarak görünmüyor: ledger ve notification'a mesaj hiç gelmedi, trafik düştü.
- notification hatadayken yüksek tutarlı transfer yine 200 döndü, ama bildirim gitmedi. transfer hatayı yuttu.
- Çerçeve: **etki analizi kimin kontrol edilmesi gerektiğini söyler; hatanın yayılıp yayılmadığı çağıranın hata yönetimine bağlıdır.**

Canlı çalıştırma yaklaşık 4 dakika sürüyor ve S3 ile aynı anda yapılamıyor: account bozukken yüksek tutarlı transfer notification çağrısına varmadan düşer. Bu yüzden ana akışta kayıtlı sonuç gösterilir; canlısı "zaman kalırsa" A sahnesidir.

### Sahne 6: Doğruluk ve kapanış (0:45)

**Söyle:**
- Sıfırlanmış ortamda platformun bulduğu ilişkiler tasarladığımız 14 ilişkiyle karşılaştırıldı (G2). Sonuçlar: kenar 14/14, ilişki-kaynak çifti 26/26, trace'ten bulunması beklenen 12 ilişkinin 12'si.
- S3'ten sonra #9 TRACE + STATIC oldu, güven 3'ten 8'e çıktı.
- Sınırlılık: bu, bizim tasarladığımız tek bir test ortamında yapılan tek bir ölçüm. Genel doğruluk iddiası değil; kurum verisiyle ölçüm sonraki fazın işi.
- Motor CI/CD'ye girecek biçimde tasarlandı: aynı soru bir değişiklik isteğinde otomatik sorulabilir.

## 3. Zaman kalırsa

| Sahne | Tahmini süre | Not |
| --- | --- | --- |
| A. Canlı hata enjeksiyonu | ~5:00 | Yalnızca dizüstünde, S3'ten sonra |
| B. Ekipler sekmesi | 1:00 | |
| C. Dış sistem ve alias | 1:00 | |
| D. Derinlik seçici ve tema | 1:00 | |

**A. Canlı hata enjeksiyonu (~5:00, yalnızca dizüstü).** S3 bittikten sonra çalıştırılır; ikisi aynı anda çalışmaz.

```
python testbed/scripts/chaos_impact.py --service account --out docs/reports/chaos-account-demo.md
```

Betik account'a %100 hata verir, 60'ar saniyelik üç pencerede Tempo'yu okur ve sonunda chaos'u kapatıp ortamın döndüğünü doğrular (~4 dk). Beklenen: tahmin ve gözlem tablosu 5. sahnedekine benzer. Satırlar ölçüme göre değişebilir; sonuç olduğu gibi yorumlanır. Bekleme sırasında 5. sahnenin çerçevesi anlatılır. Betik testbed portlarına (Tempo 3200, servisler 8081-8087) bağlandığı için sunucuda dışarıdan çalışmaz; sunucuda yalnızca SSH içinden, Python kuruluysa çalışır. Bu G6'dan sonra denenecek.

**B. Ekipler sekmesi (1:00).** "Kritiklik tablosu" → "Ekipler" sekmesi. Bir ekip satırına tıkla; ekibin servisleri haritada vurgulanır. account ve ledger aynı ekibe ait ("Hesap Ekibi"): bir ekibin birden çok servisi.

**C. Dış sistem ve alias (1:00).** `ledger` seç; `core-banking` altıgen düğümüne giden kenar yalnızca MANUAL kaynaklı (S5, güven 7, KESIN). transfer'deki Feign istemcisi `account-service` adını kullanıyor; alias eşlemesi sayesinde haritada tek `account` düğümü var (S6).

**D. Derinlik seçici ve tema (1:00).** account seçiliyken "Derinlik" 1 yapılınca yalnızca doğrudan etkilenenler kalır ve "Derinlik sınırına ulaşıldı" rozeti çıkar. Sağ üstten koyu ve açık tema: kesin ve potansiyel etki renkten bağımsız olarak çizgi stiliyle de ayrılır.

## 4. Bilinen ekran notları

- **Compose uyarısı:** Hafta 3'te `high-amount-transfer` "network depmap-testbed exists but was not created for project depmap-load" uyarısı veriyordu. G3'ten sonra tek compose projesi olduğu için provada görülmedi. Eski ayrı projelerle kalkmış bir ortamda görünürse zararsızdır.
- **Kritiklik sırası:** 2. ve 3. sıra turdan tura yer değiştirebilir; anlatım skora dayanır.
- **Periyodik tur:** Zamanlayıcı her 5 dakikada bir tur başlatır. O anda Yenile pasiftir ve "TOPLANIYOR" görünür; tur bitince Yenile'ye basılır. Bir tur zaten sürerken Yenile isteği gelirse "Toplama sürüyor" yazar; bu zararsızdır.
- **Risk skoru:** Çağrı hacmi faktörü yüzünden turdan tura birkaç onda bir oynar (account için gözlenen değerler 70,3; 71,1; 71,5); seviye YÜKSEK kalır.

## 5. Yedek plan

1. **Sunucu çalışmazsa dizüstündeki yerel yığına geç:** demo öncesi dizüstünde de sıfırlanmış ve ısınmış yığın hazır tutulur, adres <http://localhost:8088> olur ve akış aynen sürer.
2. **Dizüstü de çalışmazsa kayıtlı görüntü ve yanıtlarla anlat:** `docs/demo/img/` altındaki ekran görüntüleri sahne sırasıyla gösterilir, sayılar `docs/demo/yanitlar/` altındaki kayıtlı JSON'lardan okunur.

| Sahne | Ekran görüntüsü | Kayıtlı yanıt |
| --- | --- | --- |
| 1 | `img/01-harita.png` | `yanitlar/01-ingest-status-s3-oncesi.json`, `yanitlar/02-graph-s3-oncesi.json` |
| 2 | `img/02-account.png`, `img/03-account-balance-ucu.png` | `yanitlar/03-impact-account.json`, `yanitlar/04-impact-account-balance.json` |
| 3 | `img/04-notification-s3-oncesi.png`, `img/05-notification-s3-sonrasi.png` | `yanitlar/05-impact-notification-s3-oncesi.json`, `yanitlar/06-ingest-status-s3-sonrasi.json`, `yanitlar/07-graph-s3-sonrasi.json`, `yanitlar/08-impact-notification-s3-sonrasi.json` |
| 4 | `img/06-kritiklik-tablosu.png` | `yanitlar/09-criticality.json` |
| 5 | (tablo) `reports/chaos-account.md` | — |
| B | `img/07-ekipler.png` | — |

Görüntü ve yanıtlar Playwright ile yeniden üretilir (sıfırlanmış, ısınmış ortamda; bölüm 6). Dosyalarda yalnızca yanıt gövdeleri var; başlık ve parola yok.

## 6. Playwright

Test testbed'e özgü değerler doğruladığı için ürünün (`ui/`) bağımlılığı değildir; `testbed/e2e/` altında kendi `package.json`'ıyla durur. Kurulum (bir kez): `cd testbed/e2e && npm ci && npx playwright install chromium`.

| Komut | Ne yapar |
| --- | --- |
| `npm test` | Duman testi: account seçilir; panelde 6 kesin, 0 potansiyel, 3 Doğrudan + 3 Dolaylı rozeti ve "Yüksek risk" doğrulanır; haritanın ekran görüntüsü rapora eklenir. S3'ten önce de sonra da geçer. |
| `YEDEK_ASAMA=once npm run yedek` | S3'ten önce: sahne 1-3 ekran görüntüleri ve yanıtları |
| `YEDEK_ASAMA=sonra npm run yedek` | S3 ve Yenile'den sonra: notification, kritiklik, ekipler |

Ortam değişkenleri: `DEMO_BASE_URL` (varsayılan `http://localhost:8088`), isteğe bağlı `DEMO_USER` ve `DEMO_PASSWORD` (ikisi birlikte verilirse basic auth). Parola komut satırına yazılmaz, kabuk ortamına okunarak verilir:

```bash
export DEMO_BASE_URL=https://<DEMO_DOMAIN> DEMO_USER=demo
read -rs DEMO_PASSWORD && export DEMO_PASSWORD
npm test
```

```powershell
$env:DEMO_BASE_URL = 'https://<DEMO_DOMAIN>'; $env:DEMO_USER = 'demo'
$env:DEMO_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host -AsSecureString 'Parola')).Password
npm test
```

Trace, video ve HAR kapalı; rapor (`playwright-report/`) ve `test-results/` git dışında. Rapor: `npx playwright show-report`.

## 7. Prova kaydı

Anlatımlı prova süresi (ölçülen süreyi sunucu provasında doldur):

| Sahne | Tahmini süre | Ölçülen süre |
| --- | --- | --- |
| 1. Problem ve harita | 1:15 | |
| 2. account ve endpoint | 2:00 | |
| 3. Gizli bağımlılık (S3) | 3:00 | |
| 4. Kritiklik tablosu | 1:15 | |
| 5. Hata enjeksiyonu (kayıtlı) | 1:30 | |
| 6. Doğruluk ve kapanış | 0:45 | |
| **Toplam** | **9:45** | |

Teknik prova (dizüstü, 21.12.2026, Windows 10, Docker Desktop, Compose 2.24.5; komutlar ve beklemeler ölçüldü, anlatım yok). Saatler UTC.

| Adım | Saat | Süre / sonuç |
| --- | --- | --- |
| Smoke testi, yığın kapalı (kırmızı beklenir) | 19:59 | başarısız, `net::ERR_CONNECTION_REFUSED`, çıkış 1 |
| `stop load-generator` + `down -v` | 19:59:36 bitti | Neo4j ve Tempo volume'ları silindi |
| `up -d --build` | 19:59:49 – 20:04:45 | 4 dk 56 sn |
| İlk tur | 20:05:38 başladı | 20,0 sn; `verify-stack` tüm kontroller geçti |
| #9 sıfırlanmış durum | 20:06 | yalnızca STATIC, güven 3, POTANSIYEL; notification 0 kesin, 3 potansiyel |
| Smoke testi, temiz ortam | 20:06:27 | geçti (4,8 sn) |
| Yedek, S3 öncesi | 20:09:43 | geçti; görüntü 01-04, yanıt 01-05 |
| `high-amount-transfer` | 20:10:35 | 9,0 sn, HTTP 200, `highAmount: true` |
| Yenile → tur bitti | 20:10:52 | 30,4 sn (tur 28,1 sn, sınır dolmadı) |
| #9 S3 sonrası | 20:11 | TRACE + STATIC, güven 8, KESIN; notification 3 kesin, 0 potansiyel |
| Yedek, S3 sonrası | 20:11 | geçti; görüntü 05-07, yanıt 06-09 |
| Smoke testi, S3 sonrası | 20:12:33 | geçti (4,3 sn) |

Bu prova, ana akışın komut ve bekleme kısmının (S3: ~9 sn transfer + ~30-40 sn tur) 3:00'lık sahneye sığdığını gösterir. Anlatımlı sürenin 10 dakikanın altında kaldığı yukarıdaki tabloyla ölçülecek.
