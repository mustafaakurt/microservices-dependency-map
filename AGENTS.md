# AGENTS.md: Mikroservis Bağımlılık Haritası ve Etki Analizi Platformu

Bu dosya, bu depoda çalışan yapay zeka aracının (Claude Code) kural kaynağıdır. Kısa tutulmuştur; ayrıntı `docs/` altındadır.

## Proje nedir

Mikroservis ekosisteminde "bu servise dokunursam kimler etkilenir ve ne kadar riskli?" sorusuna cevap veren platform. Bağımlılıklar üç kaynaktan çıkarılır: `TRACE` (Tempo), `STATIC` (Feign ve application.yml taraması), `MANUAL` (YAML). Graf Neo4j'de saklanır, analiz JGraphT ile bellekte yapılır, REST API ve React arayüzü ile sunulur. Dönem projesidir; uzun vadede kurum içinde CI/CD'ye (Bitbucket, Bamboo) girecek bir motor olarak tasarlanmıştır.

## Doğruluk kaynakları (çelişki halinde bu sıra geçerlidir)

1. İlgili GitHub issue'su (kabul kriterleri bağlayıcıdır)
2. `docs/4. Analiz Kuralları Etki, Güven ve Risk.md`: formüller, eşikler, test vakaları
3. `docs/2. Mimari ve Graf Modeli Servis Bağımlılık Haritası Platformu.md`: graf modeli, bileşenler, adapter sözleşmesi
4. `docs/5. REST API Sözleşmesi.md`: uç noktalar ve JSON biçimleri
5. `docs/3. Test Ortamı Tasarımı Para Transferi Akışı.md` ve `config/ground-truth.yaml`: test ortamı ve beklenen sonuçlar
6. `docs/1. Proje Çerçeve Dokümanı Servis Bağımlılık Haritası ve Etki Analizi Platformu.md`: kapsam. Burada yazmayan şey kapsam dışıdır.

Dokümanlar çelişiyorsa veya bir issue dokümanla uyuşmuyorsa **dur ve sor**; sessizce birini seçme.

## Teknoloji kısıtları (değiştirme)

- **Backend:** Java 17, Spring Boot 3.5.x, Maven. Sürümler yalnızca parent POM'da tanımlanır. Java 18+ özellikleri (pattern matching switch, virtual thread) kullanılmaz.
- **Mimari:** Modüler monolit (`platform/`). Mikroservise bölme yok.
- **Graf deposu:** Neo4j, `spring-boot-starter-data-neo4j` ile yalnızca `Neo4jClient` ve elle yazılmış Cypher. Entity eşleme (`@Node`) kullanılmaz.
- **Graf analizi:** JGraphT. Neo4j GDS kullanılmaz.
- **Trace kaynağı:** Tempo (arama ve trace okuma API'si). Jaeger yok.
- **Test servisleri:** Java 17, Spring Boot 3.5.x, OpenFeign, Spring Kafka, OTel Java agent. Veritabanı yok, in-memory veri.
- **Frontend (arayüz ürünün yarısıdır, hocanın ve kurumun göreceği şey budur; kalitesi proje gereksinimidir):**
  - React + TypeScript (strict) + Vite
  - Harita: Cytoscape.js, kendi ince React sarmalayıcımız (eski `react-cytoscapejs` kullanılmaz); yerleşim için `cytoscape-dagre` (bağımlılık yönünü gösteren hiyerarşik varsayılan) ve gerekirse `cytoscape-fcose`
  - Sunucu verisi: TanStack Query (önbellek, yükleniyor/hata durumları, ingest durumu için polling)
  - Arayüz bileşenleri: Mantine (tablo, panel, rozet, sekme, bildirim, koyu/açık tema hazır gelir; özel CSS yalnızca harita stilleri için)
  - Tablo: TanStack Table (sıralama, filtreleme)
  - Test: Vitest + React Testing Library; demo güvenilirliği için bir Playwright uçtan uca duman testi (servis seç, etkilenenlerin boyandığını doğrula)
  - Yukarıdaki liste **önceden onaylıdır**; sürümler `package.json`'da sabitlenir. Listede olmayan paket için onay al.
- **Test (backend):** JUnit 5, AssertJ, Neo4j için Testcontainers.
- **Paketleme:** Docker ve Docker Compose. Imaj sürümleri sabitlenir (`latest` yok). Kubernetes MVP'de yok.
- **PostgreSQL, Database düğümü, EventHub, bildirim, kimlik doğrulama:** kapsam dışı. Ekleme.
- **Yeni bağımlılık (Maven veya npm):** eklemeden önce nedenini söyle ve onay al.

## Dizin yapısı

```
platform/   backend: adapter, merge, graph, analysis, api paketleri
testbed/    7 örnek Spring Boot servisi ve altyapı compose dosyaları
ui/         React uygulaması
config/     services.yaml, dependencies.yaml, ground-truth.yaml
docs/       referans dokümanlar, api-examples/, demo.md
```

Java kök paketi: `com.depmap` (alt paketler: `adapter`, `merge`, `graph`, `analysis`, `api`).

## Çalışma kuralları

1. **Önce issue'yu oku** (`gh issue view <no> --json number,title,state,labels,body`), sonra yalnızca issue'nun "Referans dokümanlar" bölümünde yazan dosyaları oku. Tüm depoyu veya tüm dokümanları okuma.
2. **Kapsamı genişletme.** Issue'da olmayan özellik, refactor veya "iyileştirme" ekleme. Fark ettiğin eksikleri iş sonunda liste olarak bildir.
3. **Algoritmik işlerde önce test.** Issue'da "önce test" yazıyorsa: testleri yaz, çalıştır ve kırmızı olduğunu göster, sonra kodu yaz. Beklenen değerleri koddan değil `docs/4. Analiz Kuralları Etki, Güven ve Risk.md` ve `config/ground-truth.yaml` içinden al.
4. **Sayı veya sonuç uydurma.** Betweenness, çağrı hacmi, bellek kullanımı gibi ölçüme bağlı değerleri tahmin etme; ölçülmediyse "ölçülmedi" yaz.
5. **Her issue sonunda** kabul kriterlerini tek tek işaretle: hangi kriter hangi testle veya komutla doğrulandı, yaz. Doğrulanamayan kriteri açıkça belirt.
6. **Çalıştır, sonra bitti de.** Backend için `mvn -q verify`, frontend için `npm test` ve `npm run build`, compose için `docker compose config` ve gerçek ayağa kaldırma. Çalıştırmadığın şey için "çalışıyor" deme.
7. **Küçük commit'ler, doğru dalda.** Mesaj biçimi: `[ID] kısa açıklama` (örn. `[C4] güven skoru hesaplaması`). Bir commit bir iş. Dal ve PR kuralları aşağıdaki "Git ve branch stratejisi" bölümündedir.
8. **Gizli bilgi yok.** Parola, token, kurum adresi veya gerçek müşteri verisi koda, testlere veya örnek dosyalara girmez. Tüm ayar ortam değişkeniyle verilir.

## Kod standartları

- Katmanlar: `adapter` kaynağı okur ve ham kayıt üretir; çekirdek (`merge`, `analysis`) hiçbir kaynağı bilmez. Çekirdek içinde Tempo, dosya veya Neo4j detayı bulunmaz.
- Analiz kodu (`analysis`) saf fonksiyon olmalı: Neo4j'ye değil, verilen graf yapısına bağlıdır. Böylece birim testi bellekte yazılır.
- Tüm eşikler ve ağırlıklar konfigürasyondan gelir (`docs/4. Analiz Kuralları Etki, Güven ve Risk.md` bölüm 7); kodda sabit yok.
- Neo4j yazımı idempotenttir (`MERGE`). Aynı veriyi iki kez yazmak sonucu değiştirmez.
- Bir kaynak başarısız olursa diğerleri çalışmaya devam eder; hata yutulmaz, durum `FAILED` olarak raporlanır.
- API hataları tek biçimdedir: `status`, `code`, `message`, `hint`.
- JSON alanları `camelCase`, zamanlar ISO 8601 UTC. Sınıf değerleri: `KESIN`, `POTANSIYEL`; risk seviyeleri: `YUKSEK`, `ORTA`, `DUSUK` (Türkçe karakter yok).
- Sınıf, metot ve değişken adları İngilizce; yorumlar ve kullanıcıya görünen metinler Türkçe olabilir. Yorum yalnızca "neden" için yazılır.
- Etki yönü: A, B'yi çağırıyorsa A, B'ye bağımlıdır ve B'deki değişiklik A'yı etkiler. Kafka'da tüketici, üreticiye bağımlıdır. Analiz yalnızca türetilmiş `DEPENDS_ON` kenarı üzerinden yapılır.

## Frontend kuralları

- **Renk tek başına anlam taşımaz.** Kesin ve potansiyel etki, rengin yanında çizgi stiliyle de ayrılır (düz ve kesikli); dış sistem ve asenkron ilişki şekil veya etiketle ayrılır. Koyu ve açık temada okunur kalmalı.
- **Anlam sözlüğü sabit:** doğrudan etki, dolaylı etki, potansiyel etki, değişen servis, döngü üyesi, SPOF adayı için bir renk ve bir rozet tanımı vardır (`ui/src/theme/semantics.ts`); bileşenler renk kodunu doğrudan yazmaz.
- **Dört durum her veri bileşeninde ele alınır:** yükleniyor, hata (API hata biçimi: `code`, `message`, `hint` gösterilir), boş veri, normal. Hata durumunda sayfa çökmez.
- **API tipleri sözleşmeden gelir:** `docs/5. REST API Sözleşmesi.md` ve `docs/api-examples/` ile birebir TypeScript tipleri (`ui/src/api/types.ts`); alan uydurulmaz. Mock ve gerçek API aynı tipleri kullanır.
- **Harita:** yönlü oklar, kenar kalınlığı güvene göre, seçili servis ve etkilenenler vurgulanır, diğerleri soluklaşır. 50 düğüme kadar akıcı olmalı.
- **Erişilebilirlik temeli:** klavye ile seçilebilir tablo satırları, anlamlı `aria-label`, yeterli kontrast.
- **Demo odaklı:** arayüz tek ekran ve üç alandır (harita, yan panel, kritiklik tablosu). Yeni ekran veya sayfa eklenmez; gelişmiş özellik yerine bu üç alanın cilası öncelikli.

## Genellik kuralı

Platform yalnızca test ortamı için değil, kurumdaki gerçek servisler için yazılır.

- Üretim kodu (platform/src/main, ui/src) test ortamına özgü servis adı, topic adı, tutar eşiği veya ölçülen sayı içermez. Bunlar yalnızca testlerde, mock verisinde, docs/api-examples ve config/ örneklerinde bulunur. Yorumlardaki açıklayıcı örnekler serbesttir.
- application.yml'deki varsayılanlar genel olmalıdır. Yalnızca test ortamında anlamlı bir değer (ör. testbed yolu) varsayılan yapılmaz; compose dosyası ve .env.example üzerinden verilir.
- Bir veri kaynağının ayarı boşsa o kaynak devre dışı kalır ve uyarı verilir; açılış durmaz. Geçersiz değer (aralık dışı, çelişkili ayar) ise açılışı durdurur.
- Arayüzün varsayılan modu gerçek API'dir; mock yalnızca geliştirmede açıkça seçilir.
- Ağırlıklar ve eşikler test ortamı sonucuna uydurulmaz; değişiklik önce Analiz Kuralları dokümanında kararla yapılır.
- Bir issue bu kurala dokunuyorsa plan bunu belirtir.

## Git ve branch stratejisi

Ayrıntı, komutlar ve release akışı: `docs/git-stratejisi.md`. **Bağlayıcı kurallar:**

- **İki ortam, iki kalıcı dal:** `develop` = **test** (entegrasyon, varsayılan dal), `main` = **prod** (kararlı sürüm, `vX.Y.Z` etiketli). Aynı kod test'ten prod'a terfi eder; ortam farkı yalnızca ortam değişkenleridir. Ortama özel kod veya `application-prod.yml` gibi ayrı konfigürasyon dosyası yazma.
- **`develop` ve `main`'e doğrudan commit veya push yok.** Her iş `develop`'tan açılan `feature/<id>-<kısa-ad>` dalında yapılır (örn. `feature/b1-compose-altyapi`; küçük harf, ASCII, Türkçe karakter yok). Test'te bulunan hata için `fix/<id>-<kısa-ad>`. Bir issue = bir dal = bir PR.
- **Başlamadan:** `git branch --show-current` ve `git status` ile nerede olduğunu doğrula. Çalışma ağacı kirliyse veya yanlış daldaysan dur ve sor. Sonra `git switch develop`, `git pull`, `git switch -c feature/...`.
- **Commit:** `[ID] kısa açıklama`, küçük ve sık. Commit'ler feature dalındadır; merge'de squash edilir.
- **Bitince:** `git push -u origin HEAD`, sonra `gh pr create --base develop --title "[ID] ..."`. **Base her zaman `develop`**; `--base develop` ifadesini açıkça yaz. Gövde `.github/pull_request_template.md` başlıklarını izler ve `Closes #<NO>` içerir.
- **PR'ı sen merge etme.** Merge'ü proje sahibi yapar (feature için squash). Başka bir issue'ya geçmeden önceki PR'ın merge edilmesini bekle; dalları üst üste yığma.
- **Release (`develop` → `main`), etiket, GitHub release ve hotfix** yalnızca proje sahibi açıkça isterse hazırlanır. İstenince: release PR'ını aç (`--base main --head develop`), merge etme, etiket atma; etiket yalnızca "release merge edildi" bilgisi geldikten sonra atılır.
- **`develop` ilerlediyse** feature dalına `git merge origin/develop` ile al. Rebase ve force push yok.
- **İzin almadan yapma:** `git push --force` (ve `--force-with-lease`), `git reset --hard`, `git clean -fd`, `--no-verify`, yayınlanmış geçmişi yeniden yazmak, dal veya etiket silmek, `main`'e doğrudan push etmek.
- Satır sonları `.gitattributes` ile LF'ye sabitlenmiştir; bu dosyayı değiştirme.

## Bitirme kontrol listesi (her issue)

- [ ] Kabul kriterlerinin hepsi işaretli ve her biri için kanıt var
- [ ] Testler yazıldı ve yeşil; kırılan başka test yok
- [ ] Kapsam dışı ek özellik yok; fark edilen eksikler ayrı listelendi
- [ ] Yeni bağımlılık varsa onaylandı
- [ ] "Nasıl çalışıyor" notu: 5-10 cümle, sunumda savunmak için (örn. `docs/notes/<ID>.md`)
- [ ] Commit mesajları `[ID] ...` biçiminde
- [ ] Dal `feature/<id>-...`, PR base `develop`, gövdede `Closes #<NO>`; PR merge edilmedi (sahibi eder)

İş akışı ayrıntısı ve prompt şablonları: `docs/ai-workflow.md`.
