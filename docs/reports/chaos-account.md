Çalıştırma: 2026-12-19T17:07:41Z; taban 2026-12-19T17:06:26Z–2026-12-19T17:07:26Z, chaos 2026-12-19T17:07:52Z–2026-12-19T17:08:52Z, dönüş 2026-12-19T17:09:17Z–2026-12-19T17:10:17Z.

### Etki karşılaştırması: `account` (%100 hata)

Eşikler (çalıştırmadan önce sabit): hata oranı artışı ≥ 20.0 puan veya trace hacmi düşüşü ≥ %50.0.
Tempo arama limiti: 5000; pencerelerde görülen en yüksek sonuç sayısı: 120.

| Servis | Tahmin | Taban trace | Taban hatalı | Taban hata oranı | Chaos trace | Chaos hatalı | Chaos hata oranı | Hata artışı (puan) | Hacim değişimi | Hedefin çağırdığı | Gözlenen | Sonuç |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| account | - | 120 | 0 | %0.0 | 120 | 120 | %100.0 | +100.0 | +0.0% | hayır | hata artışı | hedef (enjeksiyon) |
| channel-api | KESIN | 120 | 0 | %0.0 | 120 | 120 | %100.0 | +100.0 | +0.0% | hayır | hata artışı | doğru |
| customer | KESIN | 120 | 0 | %0.0 | 103 | 32 | %31.1 | +31.1 | -14.2% | evet | hata artışı | doğru |
| fraud | KESIN | 55 | 0 | %0.0 | 71 | 0 | %0.0 | +0.0 | +29.1% | hayır | yok | gözlenmedi |
| ledger | KESIN | 55 | 0 | %0.0 | 0 | 0 | %0.0 | +0.0 | -100.0% | hayır | trafik düşüşü | doğru |
| notification | KESIN | 55 | 0 | %0.0 | 0 | 0 | %0.0 | +0.0 | -100.0% | hayır | trafik düşüşü | doğru |
| transfer | KESIN | 55 | 0 | %0.0 | 71 | 71 | %100.0 | +100.0 | +29.1% | hayır | hata artışı | doğru |

| Sınıf | Kesinlik (isabet / tahmin) | Duyarlılık (isabet / gözlenen) |
| --- | --- | --- |
| KESIN | 5/6 (%83) | 5/5 (%100) |
| POTANSIYEL | 0/0 (tanımsız) | 0/5 (%0) |

### Dönüş doğrulaması: `account`

Tolerans: hata oranı tabanın 5.0 puan içinde, hacim tabanın en az %70.0'i. Sıfırlama cevabı: `{"latencyMs": 0, "errorRatePercent": 0}` (OK).

| Servis | Taban trace | Taban hata oranı | Dönüş trace | Dönüş hatalı | Dönüş hata oranı | Health | Sonuç |
| --- | --- | --- | --- | --- | --- | --- | --- |
| account | 120 | %0.0 | 120 | 0 | %0.0 | UP | OK |
| channel-api | 120 | %0.0 | 120 | 0 | %0.0 | UP | OK |
| customer | 120 | %0.0 | 120 | 0 | %0.0 | UP | OK |
| fraud | 55 | %0.0 | 62 | 0 | %0.0 | UP | OK |
| ledger | 55 | %0.0 | 62 | 0 | %0.0 | UP | OK |
| notification | 55 | %0.0 | 62 | 0 | %0.0 | UP | OK |
| transfer | 55 | %0.0 | 62 | 0 | %0.0 | UP | OK |

Ortam eski hâline döndü mü: evet.
