Çalıştırma: 2026-12-19T17:10:45Z; taban 2026-12-19T17:09:30Z–2026-12-19T17:10:30Z, chaos 2026-12-19T17:10:56Z–2026-12-19T17:11:56Z, dönüş 2026-12-19T17:12:21Z–2026-12-19T17:13:21Z.

### Etki karşılaştırması: `notification` (%100 hata)

Eşikler (çalıştırmadan önce sabit): hata oranı artışı ≥ 20.0 puan veya trace hacmi düşüşü ≥ %50.0.
Tempo arama limiti: 5000; pencerelerde görülen en yüksek sonuç sayısı: 121.

| Servis | Tahmin | Taban trace | Taban hatalı | Taban hata oranı | Chaos trace | Chaos hatalı | Chaos hata oranı | Hata artışı (puan) | Hacim değişimi | Hedefin çağırdığı | Gözlenen | Sonuç |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| account | - | 120 | 0 | %0.0 | 121 | 0 | %0.0 | +0.0 | +0.8% | hayır | yok | doğru negatif |
| channel-api | KESIN | 120 | 0 | %0.0 | 120 | 0 | %0.0 | +0.0 | +0.0% | hayır | yok | gözlenmedi |
| customer | - | 120 | 0 | %0.0 | 121 | 0 | %0.0 | +0.0 | +0.8% | hayır | yok | doğru negatif |
| fraud | - | 54 | 0 | %0.0 | 66 | 0 | %0.0 | +0.0 | +22.2% | hayır | yok | doğru negatif |
| ledger | KESIN | 54 | 0 | %0.0 | 66 | 0 | %0.0 | +0.0 | +22.2% | hayır | yok | gözlenmedi |
| notification | - | 54 | 0 | %0.0 | 15 | 15 | %100.0 | +100.0 | -72.2% | hayır | hata artışı + trafik düşüşü | hedef (enjeksiyon) |
| transfer | KESIN | 54 | 0 | %0.0 | 66 | 0 | %0.0 | +0.0 | +22.2% | hayır | yok | gözlenmedi |

| Sınıf | Kesinlik (isabet / tahmin) | Duyarlılık (isabet / gözlenen) |
| --- | --- | --- |
| KESIN | 0/3 (%0) | 0/0 (tanımsız) |
| POTANSIYEL | 0/0 (tanımsız) | 0/0 (tanımsız) |

### Dönüş doğrulaması: `notification`

Tolerans: hata oranı tabanın 5.0 puan içinde, hacim tabanın en az %70.0'i. Sıfırlama cevabı: `{"latencyMs": 0, "errorRatePercent": 0}` (OK).

| Servis | Taban trace | Taban hata oranı | Dönüş trace | Dönüş hatalı | Dönüş hata oranı | Health | Sonuç |
| --- | --- | --- | --- | --- | --- | --- | --- |
| account | 120 | %0.0 | 120 | 0 | %0.0 | UP | OK |
| channel-api | 120 | %0.0 | 120 | 0 | %0.0 | UP | OK |
| customer | 120 | %0.0 | 120 | 0 | %0.0 | UP | OK |
| fraud | 54 | %0.0 | 72 | 0 | %0.0 | UP | OK |
| ledger | 54 | %0.0 | 72 | 0 | %0.0 | UP | OK |
| notification | 54 | %0.0 | 72 | 0 | %0.0 | UP | OK |
| transfer | 54 | %0.0 | 72 | 0 | %0.0 | UP | OK |

Ortam eski hâline döndü mü: evet.

### #9 yolunun pencerede çalışma sayısı (sonradan eklendi)

`transfer → notification` senkron çağrısı (#9) yalnızca yüksek tutarlı transferde çalışır. Tempo'dan bu çalıştırmanın pencerelerinde iki sorguyla sayıldı (limit 5000):

- transfer client span: `{resource.service.name="transfer" && kind=client && span.server.address="notification"}`
- notification server span: `{resource.service.name="notification" && kind=server && span.http.route="/notifications"}`

| Pencere | transfer → notification client span | notification `/notifications` server span |
| --- | --- | --- |
| Taban 17:09:30–17:10:30 | 0 | 0 |
| Chaos 17:10:56–17:11:56 | 0 | 0 |
| Pozitif kontrol 15:25–15:35 (bilinen S3 transferleri) | 3 | 3 |
