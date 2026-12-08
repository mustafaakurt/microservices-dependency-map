# Hafta 2 Sonu Kontrolü

**Tarih:** 8 Aralık 2026 · **Dal:** `develop` (95d8488) · **Kod değişikliği:** yok

Canlı test ortamında grafın yapısı ground truth ile birebir tutuyor: 8 servis, 13 temel kenar ve 11 `DEPENDS_ON` kenarı var. Art arda iki turda sonuç aynı çıktı. `account`, `customer` ve `transfer` için kesin etki kümeleri Analiz Kuralları §8 ile aynı. Trace'ten bulunması beklenen 12 ilişkinin (#1–8, #10–13) hepsi otomatik bulundu; bu, Çerçeve dokümanındaki 2. başarı kriterini karşılıyor.

## Ortam

| Bileşen | Durum |
| --- | --- |
| Neo4j | Kök compose ile çalıştı, sağlıklı |
| Test ortamı | `testbed/docker-compose.yml` ile çalıştı, tüm container'lar sağlıklı |
| Platform | `java -jar`, port 8089 (8080 başka bir süreçte açıktı) |
| Toplama ayarları | `INGEST_INITIAL_DELAY` 15 sn, `INGEST_INTERVAL` 5 dk (varsayılan) |
| Yük | Locust, yaklaşık 2 istek/sn, `LOAD_RUN_TIME=60m` |
| Çalışan kaynaklar | TRACE ve MANUAL (ikisi de OK); STATIC (C6) henüz yok |

Yük 19:42:44 UTC'de başladı. Platform, beş dakikadan fazla yük aktıktan sonra açıldı. Raporlanan ilk tur 19:48:46 UTC'de, ikinci tur 19:53:59 UTC'de bitti.

## Sayılar

| Ölçüm | Ölçülen | Beklenen |
| --- | --- | --- |
| Service düğümü | 8 (account, channel-api, core-banking, customer, fraud, ledger, notification, transfer) | 7 servis ve core-banking |
| CALLS + PUBLISHES + CONSUMES | 9 + 2 + 2 = 13 | 13 (#9 olmadan) |
| DEPENDS_ON | 11 | 11 (#9 olmadan) |

## DEPENDS_ON kenarları ve ground truth

| Kenar | sources | Güven | Sınıf | callCount (tur 1) | GT # | GT beklenen kaynaklar |
| --- | --- | --- | --- | --- | --- | --- |
| channel-api → customer | TRACE | 8 | KESIN | 129 | 1 | TRACE, STATIC |
| channel-api → account | TRACE | 8 | KESIN | 122 | 2 | TRACE, STATIC |
| channel-api → transfer | TRACE | 8 | KESIN | 249 | 3 | TRACE, STATIC |
| transfer → account | TRACE | 8 | KESIN | 248 | 4 | TRACE, STATIC |
| transfer → fraud | TRACE | 8 | KESIN | 248 | 5 | TRACE, STATIC |
| fraud → customer | TRACE | 8 | KESIN | 248 | 6 | TRACE, STATIC |
| account → customer | TRACE | 8 | KESIN | 370 | 7 | TRACE, STATIC |
| customer → account | TRACE | 8 | KESIN | 129 | 8 | TRACE, STATIC |
| ledger → transfer (via `kafka:transfer.completed`) | TRACE | 8 | KESIN | 248 / 246 | 10, 11 | TRACE, STATIC |
| notification → ledger (via `kafka:ledger.posted`) | TRACE | 8 | KESIN | 246 / 247 | 12, 13 | TRACE, STATIC |
| ledger → core-banking | MANUAL | 7 | KESIN | — | 14 | MANUAL |
| transfer → notification | — | — | — | — | 9 | STATIC (C6 ile gelecek) |

- Kafka satırlarındaki iki sayı sırasıyla PUBLISHES ve CONSUMES kenarlarının `callCount` değeridir.
- `DEPENDS_ON` kenarları depoda `callCount` taşımaz; tablodaki değerler alttaki temel kenarlardan okundu. Sınıf bilgisi depoda `edgeClass` özelliğinde tutulur.
- Ground truth ile tek fark STATIC kaynağının henüz olmaması: #1–8 ve #10–13 şimdilik yalnızca TRACE kaynaklı, #9 yok.

## Sıklık bonusu

Bonus eşiği `callCount ≥ 100`.

- **Bonusu alan:** TRACE kaynaklı 10 kenarın hepsi (güven 7 + 1 = 8). En düşük değer 122 (channel-api → account).
- **Bonusu almayan:** ledger → core-banking. Kenar MANUAL kaynaklı, çağrı sayısı ölçülmüyor; güveni 7.
- Bonus düşse bile güven 7'ye iner ve sınıf KESIN kalır. Etki analizi değişmez.

## Tekrarlanabilirlik

İkinci tur sonrası:

- Sayılar aynı kaldı: services 8, edges 13, dependsOn 11.
- 11 `DEPENDS_ON` kenarının `sources`, güven ve sınıf değerleri birebir aynı.
- Yalnızca `callCount` oynadı (ör. account → customer 370'ten 368'e). Bu, 15 dakikalık Tempo penceresinin kaymasından gelen beklenen bir oynama. Hiçbir kenar bonus eşiğinin altına düşmedi ya da üstüne çıkmadı.

## Kesin etki kümeleri (Analiz Kuralları §8)

Güveni 7 ve üzeri `DEPENDS_ON` kenarlarında ters gezinmeyle elle çıkarıldı:

| Değişen servis | Uzaklık 1 | Uzaklık 2 | Uzaklık 3 | Uzaklık 4 | Toplam | Beklenen |
| --- | --- | --- | --- | --- | --- | --- |
| account | channel-api, transfer, customer | fraud, ledger | notification | — | 6 | 6 |
| customer | channel-api, fraud, account | transfer | ledger | notification | 6 | 6 |
| transfer | channel-api, ledger | notification | — | — | 3 | 3 |

`transfer` kümesindeki `notification`'a #9 üzerinden değil, Kafka zinciri üzerinden ulaşılıyor (notification → ledger → transfer). #9 eklendiğinde bu üç küme değişmeyecek.

#9 olmadığı için şimdilik gözlenmeyenler:

- transfer, notification ve ledger arasındaki döngü (şu an yalnızca account ve customer döngüsü var).
- ledger ve notification değiştiğinde beklenen potansiyel etkiler (transfer, channel-api).

## Bulgular ve takip

| # | Bulgu | Takip |
| --- | --- | --- |
| 1 | `LOAD_RUN_TIME` verilmediğinde compose `LOCUST_RUN_TIME=""` gönderiyor ve Locust 2.48 başlarken çöküyor. "Varsayılan yük sürekli çalışır" açıklaması bu yüzden doğru değil. | B11 |
| 2 | Yük yokken TRACE kaynağı OK dönüyor ama hiç kenar getirmiyor; durumda bir uyarı yok. | E3 notu |
| 3 | Depoda sınıf `edgeClass` özelliğinde, `DEPENDS_ON` kenarlarında `callCount` yok. API eşlemesi REST API Sözleşmesi §3'e göre yapılacak. | E2 notu |
| 4 | 8080 portunda C7 öncesinden kalma bir platform süreci açıktı. | Ortam temizliği |

## Kapanış

Platform durduruldu. Yük, test ortamı ve kök compose projeleri `down` ile kapatıldı. Volume'lar korundu; çalışan container kalmadı ve çalışma ağacı temiz.
