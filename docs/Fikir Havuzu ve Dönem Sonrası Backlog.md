# Fikir Havuzu ve Dönem Sonrası Backlog

3 Ara 2026 · @Mustafa Kurt

Bu doküman MVP dışında kalan, platformun kuruma değer katabilecek fikirlerini toplar; Çerçeve ve Mimari dokümanlarını **değiştirmez**. Bir fikir MVP'ye alınacaksa önce burada karar verilir, sonra ana dokümanlar güncellenir. GitHub backlog'una (6. adım) bu tablodaki "Kurum Fazı" ve "Sonraki" maddeler ayrı epic olarak aktarılacaktır.

## 1. Fikirler

Değer ve efor, dönem projesi motoru tamamlandı varsayımıyla kıyaslı tahmindir (Düşük / Orta / Yüksek).

| # | Fikir | Neden değerli | Değer | Efor | Faz |
| --- | --- | --- | --- | --- | --- |
| 1 | Git diff'ten endpoint bazlı etki analizi | PR'da değişen endpoint'i kimlerin çağırdığını gösterir; servis seviyesinden çok daha isabetli | Yüksek | Orta | Kurum Fazı |
| 2 | Bitbucket PR yorumu ve Bamboo adımı | Etki raporu geliştiricinin önüne kendiliğinden gelir; benimsenmenin en kısa yolu | Yüksek | Orta | Kurum Fazı |
| 3 | Risk eşiği (gate) | Yüksek riskli değişiklikte uyarı veya ek onay iste | Yüksek | Düşük | Kurum Fazı |
| 4 | Etkilenen ekiplere bildirim | Slack/Teams/e-posta ile ilgili ekiplere otomatik haber | Yüksek | Düşük | Kurum Fazı |
| 5 | OpenAPI breaking change tespiti | Sözleşme diff'i ile etkilenen tüketicileri listeler | Yüksek | Orta | Kurum Fazı |
| 6 | Tempo/Prometheus gerçek veri adapter'ı ve uzun gözlem penceresi | Kurum verisiyle pilot; 7-30 günlük veri nadir yolları yakalar | Yüksek | Düşük | Kurum Fazı |
| 7 | EventHub adapter'ı | Kurumun kendi mesajlaşma altyapısının bilinmesi olmadan harita eksik kalır | Yüksek | Orta | Kurum Fazı |
| 8 | K8s manifest ve ConfigMap taraması | Statik keşfin ikinci kaynağı; servis adlarını doğrular | Orta | Orta | Kurum Fazı |
| 9 | Zaman boyutu: snapshot ve mimari drift | "Geçen haftaya göre hangi bağımlılık eklendi/kalktı" görünümü (PostgreSQL ile snapshot) | Orta | Orta | Sonraki |
| 10 | `Database` düğümü ve paylaşılan veritabanı tespiti | İki servisin aynı DB'yi kullanması gizli bağımlılığın tipik örneği | Orta | Orta | Sonraki |
| 11 | Ölü bağımlılık tespiti | Kodda var ama trace'te hiç görülmeyen çağrılar temizlik listesine düşer | Orta | Düşük | Sonraki |
| 12 | Domain sınırı ihlali ve topluluk analizi | Domain'ler arası aşırı bağlantıyı gösterir (community detection) | Orta | Orta | Sonraki |
| 13 | Jira entegrasyonu | Değişiklik ticket'ına etki raporu ve etkilenen ekip bağlantıları | Orta | Orta | Sonraki |
| 14 | Grafana alarm ve hata oranı entegrasyonu | Canlı hata durumunu haritaya ve risk skoruna yansıtır | Orta | Yüksek | Sonraki |
| 15 | Tahmin doğrulama otomasyonu | Hata enjeksiyonunda tahmin/gerçek karşılaştırmasını precision/recall olarak raporlar | Orta | Düşük | Sonraki |
| 16 | Servis kritiklik envanteri | Tier sihirbazı ve ekip/domain verisiyle kurum için tek kritiklik kaynağı | Orta | Düşük | Sonraki |
| 17 | OTel Demo ikinci trace kaynağı | Aletin Spring dışı dillerde çalıştığını gösterir | Düşük | Düşük | MVP bonusu |
| 18 | Kaynaktan kalkan ilişkiyi pasifleştirme | Silme olmadığı için dependencies.yaml'dan veya koddan kalkan MANUAL/STATIC ilişki depoda kalıyor; son görülme turuna göre pasif işaretlenip haritada soluk gösterilir | Orta | Düşük | Sonraki |
| 19 | CI'da servis başına statik tarama | Kurumda her servis ayrı repoda; tarayıcı çekirdeği her servisin Bamboo hattında çalışır ve sonucunu (JSON) platforma gönderir; platform tarafında bunu alan yeni bir adapter yeter | Yüksek | Orta | Kurum Fazı |
| 20 | RestTemplate, WebClient, RestClient ve yml adres dedektörleri | Kurumda servisler arası çağrılar yalnızca Feign ile yapılmıyor; tarayıcının dedektör arayüzüne yeni dedektörler eklenir. Hangilerinin gerektiği kurum kod tabanına bakılarak seçilir; dinamik adreslerde bulgular kısmi olabilir. Yml adres dedektörü, dış adreslerden hayalet servis üretmemek için yalnızca katalogda veya alias tablosunda bilinen adlara eşleşen kayıt üretmeli | Yüksek | Orta | Kurum Fazı |
| 21 | Servis bazlı Tempo araması | Yüksek trafikte tek global arama sınıra dayanır ve nadir çağrılar kaçar (C8 ölçümü). Her servis için ayrı ve sınırlı arama, düşük trafikli servislerin çağrılarını da görünür kılar | Yüksek | Orta | Kurum Fazı |
| 22 | Toplanmış servis grafı kaynağı (servicegraph / spanmetrics) | Fikir, karar değil. Trace’leri tek tek indirmek yerine gözlemlenebilirlik hattının (OTel Collector connector’ları veya Tempo metrics-generator) sürekli saydığı ilişki ve çağrı sayılarını Prometheus’tan okuyan yeni bir adapter. Maliyet trafiğe değil ilişki sayısına bağlı olur; sayım örneklemeden önce yapılıyorsa saklanmayan isteklerin ilişkileri de görünür. Çekirdek değişmez; sıklık bonusu eşiği gerçek trafikte yeniden ayarlanmalı. Uygulanabilirliği kurumdaki altyapıya bağlı (bölüm 4) | Yüksek | Orta | Kurum Fazı |

## 2. Üretim Hazırlığı (Kurum Fazı Zorunluları)

Kurumda canlıya almak için fikirlerden bağımsız yapılması gerekenler:

- Kimlik doğrulama ve yetkilendirme (API ve arayüz)
- Fortify taraması ve bağımlılık güvenliği
- Kubernetes dağıtımı (Deployment, ConfigMap, healthcheck)
- Neo4j için kurumsal işletim kararları (lisans, yedekleme, erişim)
- Kurum içinde yeniden yazma kararları: IP ve izin süreçleri

## 3. Önerilen Sonraki Sıra

1. 6 numara (gerçek veriyle pilot) ve 1 numara (endpoint bazlı diff analizi) birlikte yapılırsa platformun kurum içinde ilk kez "işe yaradığı" an oluşur.
2. Ardından 2 ve 3 numara: PR'a rapor ve eşik. Bu, benimsenmeyi belirleyen adımdır.
3. Sonra 4, 5 ve 7 numara: bildirim, sözleşme uyumu ve EventHub kapsamı.
4. 9 ve sonrası, platform kullanıldıkça gelen talepler görüldükten sonra sıralanır.

## 4. Kurumda sorulacak açık sorular

Kurum fazında trace verisinin nasıl toplanacağı henüz kararlaştırılmadı (#6, #21, #22 seçeneklerdir). Karar bu soruların cevaplarına göre verilir; cevaplar gelince Mimari belgesine karar olarak yazılır.

1. Kurumdaki Tempo ve OpenTelemetry Collector sürümleri ne? Servis grafı (servicegraph connector veya Tempo metrics-generator) ve span metrikleri (spanmetrics) açık mı; açık değilse açılması mümkün mü?
2. Örnekleme nasıl yapılıyor: oran ne, head sampling mi tail sampling mi? Saklanan trace’ler toplam trafiğin ne kadarı?
3. Trace’ler ne kadar süre saklanıyor ve Tempo’ya API ile arama yapmak için kota veya sınır var mı?
4. Kafka ve EventHub span’leri hangi etiketlerle üretiliyor (messaging semantic conventions)? Üretici ve tüketici span’leri birbirine bağlanıyor mu?
5. Tempo ve Prometheus’a okuma erişimi için hangi ekipten, hangi onaylarla izin alınıyor?
6. Servis adları (service.name) kurumda tutarlı mı, CMDB veya katalogdaki adlarla eşleşiyor mu?
