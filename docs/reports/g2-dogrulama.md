## Uçtan uca doğrulama: ground truth karşılaştırması (G2)

Çalıştırma: 2026-12-21T18:23:58Z (UTC), API `http://localhost:8088/api/v1`.

### Beklentiler (ölçümden önce sabit)

Kaynak: `config/ground-truth.yaml` (Test Ortamı Tasarımı bölüm 2). Ölçüm 2'de yalnızca #9 değişir: S3'teki yüksek tutarlı transfer bu yolu bir kez çağırır, TRACE eklenmesi beklenir.

| # | İlişki | Tip | Ölçüm 1 beklentisi | Ölçüm 2 beklentisi |
| --- | --- | --- | --- | --- |
| 1 | `channel-api` → `customer` | CALLS | TRACE + STATIC | TRACE + STATIC |
| 2 | `channel-api` → `account` | CALLS | TRACE + STATIC | TRACE + STATIC |
| 3 | `channel-api` → `transfer` | CALLS | TRACE + STATIC | TRACE + STATIC |
| 4 | `transfer` → `account` | CALLS | TRACE + STATIC | TRACE + STATIC |
| 5 | `transfer` → `fraud` | CALLS | TRACE + STATIC | TRACE + STATIC |
| 6 | `fraud` → `customer` | CALLS | TRACE + STATIC | TRACE + STATIC |
| 7 | `account` → `customer` | CALLS | TRACE + STATIC | TRACE + STATIC |
| 8 | `customer` → `account` | CALLS | TRACE + STATIC | TRACE + STATIC |
| 9 | `transfer` → `notification` | CALLS | STATIC | TRACE + STATIC |
| 10 | `transfer` PUBLISHES `transfer.completed` | PUBLISHES | TRACE + STATIC | TRACE + STATIC |
| 11 | `ledger` CONSUMES `transfer.completed` | CONSUMES | TRACE + STATIC | TRACE + STATIC |
| 12 | `ledger` PUBLISHES `ledger.posted` | PUBLISHES | TRACE + STATIC | TRACE + STATIC |
| 13 | `notification` CONSUMES `ledger.posted` | CONSUMES | TRACE + STATIC | TRACE + STATIC |
| 14 | `ledger` → `core-banking` | CALLS (dış) | MANUAL | MANUAL |

Ölçüm 1: 14 ilişki, 26 (ilişki, kaynak) çifti.

Ölçüm 2: 14 ilişki, 27 (ilişki, kaynak) çifti.

### Ölçüm 1: temiz ortam (sıfırlama ve ilk tur sonrası)

p95 yalnızca CALLS kenarlarında; `callCount` < 20 ise "az örnek" işaretlenir (eşik ölçümden önce sabit).

| # | İlişki | Beklenen | Bulunan | Eksik | Fazla | Durum | callCount | p95 (ms) | Güven | Sınıf |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | `channel-api` → `customer` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 40 | 101,5 | 8 | KESIN |
| 2 | `channel-api` → `account` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 35 | 35,4 | 8 | KESIN |
| 3 | `channel-api` → `transfer` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 72 | 5058,9 | 8 | KESIN |
| 4 | `transfer` → `account` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 72 | 31,0 | 8 | KESIN |
| 5 | `transfer` → `fraud` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 72 | 41,3 | 8 | KESIN |
| 6 | `fraud` → `customer` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 72 | 20,2 | 8 | KESIN |
| 7 | `account` → `customer` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 107 | 11,9 | 9 | KESIN |
| 8 | `customer` → `account` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 40 | 67,7 | 8 | KESIN |
| 9 | `transfer` → `notification` | STATIC | STATIC | - | - | tam | - | - | 3 | POTANSIYEL |
| 10 | `transfer` PUBLISHES `transfer.completed` | TRACE + STATIC | TRACE + STATIC | - | - | tam | - | - | - | - |
| 11 | `ledger` CONSUMES `transfer.completed` | TRACE + STATIC | TRACE + STATIC | - | - | tam | - | - | - | - |
| 12 | `ledger` PUBLISHES `ledger.posted` | TRACE + STATIC | TRACE + STATIC | - | - | tam | - | - | - | - |
| 13 | `notification` CONSUMES `ledger.posted` | TRACE + STATIC | TRACE + STATIC | - | - | tam | - | - | - | - |
| 14 | `ledger` → `core-banking` | MANUAL | MANUAL | - | - | tam | - | - | 7 | KESIN |

Ground truth dışında bulunan kenar yok.

| Ölçü | Değer |
| --- | --- |
| Kenar precision (eşleşen / bulunan) | 14/14 (1,00) |
| Kenar recall (eşleşen / beklenen) | 14/14 (1,00) |
| Kaynak precision (doğru çift / bulunan çift) | 26/26 (1,00) |
| Kaynak recall (doğru çift / beklenen çift) | 26/26 (1,00) |
| Başarı ölçüsü: TRACE bekleyen ilişkilerden trace'ten bulunan | 12/12 (1,00) |

Sayı tutarlılığı (8 servis, 14 kenar, 12 bağımlılık): tuttu.

### Ölçüm 2: yüksek tutarlı transfer (S3) ve Yenile sonrası

p95 yalnızca CALLS kenarlarında; `callCount` < 20 ise "az örnek" işaretlenir (eşik ölçümden önce sabit).

| # | İlişki | Beklenen | Bulunan | Eksik | Fazla | Durum | callCount | p95 (ms) | Güven | Sınıf |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | `channel-api` → `customer` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 62 | 56,6 | 8 | KESIN |
| 2 | `channel-api` → `account` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 53 | 35,1 | 8 | KESIN |
| 3 | `channel-api` → `transfer` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 113 | 2844,1 | 9 | KESIN |
| 4 | `transfer` → `account` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 113 | 31,0 | 9 | KESIN |
| 5 | `transfer` → `fraud` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 113 | 35,3 | 9 | KESIN |
| 6 | `fraud` → `customer` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 113 | 16,3 | 9 | KESIN |
| 7 | `account` → `customer` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 166 | 16,2 | 9 | KESIN |
| 8 | `customer` → `account` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 62 | 18,7 | 8 | KESIN |
| 9 | `transfer` → `notification` | TRACE + STATIC | TRACE + STATIC | - | - | tam | 1 | 156,2 (az örnek: 1 < 20) | 8 | KESIN |
| 10 | `transfer` PUBLISHES `transfer.completed` | TRACE + STATIC | TRACE + STATIC | - | - | tam | - | - | - | - |
| 11 | `ledger` CONSUMES `transfer.completed` | TRACE + STATIC | TRACE + STATIC | - | - | tam | - | - | - | - |
| 12 | `ledger` PUBLISHES `ledger.posted` | TRACE + STATIC | TRACE + STATIC | - | - | tam | - | - | - | - |
| 13 | `notification` CONSUMES `ledger.posted` | TRACE + STATIC | TRACE + STATIC | - | - | tam | - | - | - | - |
| 14 | `ledger` → `core-banking` | MANUAL | MANUAL | - | - | tam | - | - | 7 | KESIN |

Ground truth dışında bulunan kenar yok.

| Ölçü | Değer |
| --- | --- |
| Kenar precision (eşleşen / bulunan) | 14/14 (1,00) |
| Kenar recall (eşleşen / beklenen) | 14/14 (1,00) |
| Kaynak precision (doğru çift / bulunan çift) | 27/27 (1,00) |
| Kaynak recall (doğru çift / beklenen çift) | 27/27 (1,00) |
| Başarı ölçüsü: TRACE bekleyen ilişkilerden trace'ten bulunan | 12/12 (1,00) |

Sayı tutarlılığı (8 servis, 14 kenar, 12 bağımlılık): tuttu.
