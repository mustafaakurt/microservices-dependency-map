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
