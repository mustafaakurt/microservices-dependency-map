# Mikroservis Bağımlılık Haritası ve Etki Analizi Platformu

Mikroservis ekosisteminde "bu servise dokunursam kimler etkilenir ve ne kadar riskli?" sorusuna cevap veren platform.

## Dizin yapısı

```
platform/   backend (Java 17, Spring Boot 3.5.x): adapter, merge, graph, analysis, api
testbed/    örnek Spring Boot servisleri ve altyapı compose dosyaları
ui/         React uygulaması
config/     services.yaml, dependencies.yaml, ground-truth.yaml
docs/       referans dokümanlar
```

Java ve Spring Boot sürümleri yalnızca kökteki `pom.xml` içinde tanımlıdır.

## Hızlı başlangıç (tüm ortam Docker'da)

Gereksinim: Docker Engine 25+ ve Docker Compose v2.24+ (Docker Desktop yeterlidir), Git. JDK, Maven veya Node gerekmez; her şey imajların içinde derlenir. Bellek ve disk gereksinimi aşağıdadır.

```
git clone https://github.com/mustafaakurt/microservices-dependency-map.git
cd microservices-dependency-map
scripts/setup-env.sh            # yalnızca ilk kez; Windows PowerShell: powershell -ExecutionPolicy Bypass -File scripts/setup-env.ps1
docker compose up -d --build
```

- `setup-env` depo kökünde `.env` dosyasını oluşturur ve Neo4j parolasını rastgele üretir. Repoda parola yoktur; dolu bir parolayı betik değiştirmez.
- `docker compose up` test ortamını (Kafka, OTel Collector, Tempo, Grafana, yedi servis, yük üreteci), Neo4j'yi, platformu ve arayüzü kaldırır. İlk derleme birkaç dakika sürer.
- Platform, servisler sağlıklı olup yük üreteci başladıktan sonra açılır. İlk toplama turu otomatik başlar; tur bitince harita dolar.
- Arayüz: <http://localhost:8088>. API arayüzle aynı adresten (`/api/v1`) erişilir; doğrudan erişim için platform: <http://localhost:8080/api/v1>, Swagger: <http://localhost:8080/swagger-ui.html>. Grafana: <http://localhost:3000>.
- Ortamın doğru kalktığını kontrol etmek için duman testi: `testbed/scripts/verify-stack.sh` (Windows: `powershell -ExecutionPolicy Bypass -File testbed/scripts/verify-stack.ps1`). Betik platform ve arayüz sağlıklı olana ve ilk tur bitene kadar bekler. Ardından TRACE, STATIC ve MANUAL kaynaklarının `OK` olduğunu ve `account` için 6 kesin etki ile `YUKSEK` riskini kontrol eder, container başına belleği yazar.
- S3 (gizli bağımlılık) için yüksek tutarlı tek transfer: `docker compose run --rm high-amount-transfer`, ardından arayüzde "Yenile".

Portlar host'ta değiştirilebilir (`.env`): `UI_HOST_PORT` (8088), `PLATFORM_HOST_PORT` (8080), `NEO4J_HTTP_HOST_PORT` / `NEO4J_BOLT_HOST_PORT` (7474/7687). Test ortamı portları `testbed/docker-compose.*.yml` dosyalarının başında yazılıdır.

### Sıfırlama

Demo başlangıç durumuna (boş Neo4j ve Tempo) dönmek için tek yöntem budur:

```
docker compose stop load-generator    # önce yük üreteci durur
docker compose down -v                # tüm container'lar, ağ ve volume'lar (Neo4j verisi, Tempo trace'leri) silinir
docker compose up -d --build
```

`.env` silinmez ve parola aynı kalır; yeni Neo4j volume'u bu parolayla açılır.

G3'ten önce Neo4j ayrı bir compose projesindeydi (`depmap-platform`). O projeden kalan volume artık kullanılmaz ve şöyle silinir: `docker volume rm depmap-platform_neo4j-data`. Eski proje hâlâ çalışıyorsa önce `docker compose -p depmap-platform down` ile durdurulur, aksi halde container adları çakışır.

### Bellek ve disk

Ölçüm temiz klon testinden sonra yazılacak (G3).

## Derleme

Gereksinim: JDK 17, Maven 3.9+.

```
mvn -q verify
```

## Dokümanlar

Tüm referans dokümanlar [`docs/`](docs/) dizinindedir:

- [Proje Çerçeve Dokümanı](<docs/1. Proje Çerçeve Dokümanı Servis Bağımlılık Haritası ve Etki Analizi Platformu.md>)
- [Mimari ve Graf Modeli](<docs/2. Mimari ve Graf Modeli Servis Bağımlılık Haritası Platformu.md>)
- [Test Ortamı Tasarımı](<docs/3. Test Ortamı Tasarımı Para Transferi Akışı.md>)
- [Analiz Kuralları](<docs/4. Analiz Kuralları Etki, Güven ve Risk.md>)
- [REST API Sözleşmesi](<docs/5. REST API Sözleşmesi.md>)
- [Fikir Havuzu ve Dönem Sonrası Backlog](<docs/Fikir Havuzu ve Dönem Sonrası Backlog.md>)
- [Git ve Branch Stratejisi](docs/git-stratejisi.md)
- [Yapay Zeka ile Çalışma Akışı](docs/ai-workflow.md)

Yapay zeka aracı için çalışma kuralları: [`AGENTS.md`](AGENTS.md).
