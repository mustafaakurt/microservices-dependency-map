# Claude Code İş Akışı

Kurallar `AGENTS.md`'dedir; burası işleyiş ve prompt şablonlarıdır. Uzun anlatımlı rehber ayrı bir dokümandadır (Claude Docs: "Claude Code ile Geliştirme Rehberi").

## Bir issue'nun yaşam döngüsü

1. GitHub Project'te issue'yu **Yapılıyor**'a al.
2. Repo klasöründe yeni oturum aç (`claude`) veya mevcut oturumda `/clear`.
3. **Başlatma prompt'unu** ver. Planı oku, eksik veya fazla varsa düzelttir, onayla.
4. "Önce test" yazan issue'larda testlerin **kırmızı** çalıştığını gör, sonra uygulamaya izin ver.
5. İş bitince **doğrulama prompt'unu** ver; çıktıyı oku, kabul kriterlerini issue'da kendin işaretle.
6. **Savunma notunu** ürettir (`docs/notes/<ID>.md`).
7. Commit (`[ID] ...`), issue'yu **Bitti**'ye al, `/clear`.

## Prompt şablonları

**Başlatma**

```
GitHub issue #<NO>'yu `gh issue view <NO>` ile oku. AGENTS.md kurallarına uy.
Yalnızca issue'daki "Referans dokümanlar" bölümünde yazan dosyaları oku.
Kapsamı genişletme; yalnızca <ID> issue'su.
Önce kısa bir plan yaz: hangi dosyaları oluşturacaksın veya değiştireceksin, hangi testleri yazacaksın.
Planı onayımdan önce uygulama.
```

**Önce test (algoritma issue'ları: C2, C3, C4, C6, D1-D4)**

```
Önce testleri yaz, kodu yazma. Beklenen değerleri docs/04-analiz-kurallari.md bölüm 8 ve
config/ground-truth.yaml içinden al. Testleri çalıştır ve kırmızı olduklarını göster.
Sonra kodu yaz ve testler yeşil olana kadar ilerle. Beklenen bir değeri koda uydurmak için değiştirme;
yanlış görünüyorsa dur ve bana söyle.
```

**Doğrulama**

```
Issue #<NO>'nun kabul kriterlerini tek tek kontrol et. Her kriter için: hangi test veya komutla
doğrulandı, sonucu ne. Çalıştırmadığın veya doğrulayamadığın kriteri "doğrulanmadı" yaz.
Kapsam dışı fark ettiğin eksikleri ayrı liste olarak ver. mvn -q verify (veya npm test) çıktısını göster.
```

**Savunma notu**

```
<ID> işinde yazdığın kodu, sunumda savunabilmem için 5-10 cümleyle anlat:
ne yapıyor, neden böyle tasarlandı, hangi alternatifler elendi, sınırlılığı ne.
docs/notes/<ID>.md olarak kaydet. Kod parçası yapıştırma, mantığı anlat.
```

## Maliyeti ve hatayı düşük tutma

- İş bitince `/clear`. Uzun oturum, aynı bağlamı tekrar tekrar ödemek ve eski kararlara takılmak demektir.
- "Tüm depoyu oku" yerine dosya ve bölüm ver.
- Hata mesajı yapıştırırken ilgili 20-30 satırı ver.
- Aynı hata iki denemede çözülmediyse dur: hatayı, denediklerini ve beklediğini kısaca yaz, `/clear` ile yeni oturumda başla.
- "Bitti" demek kanıt değildir; testlerin çıktısını kendin gör.

## Dokümanların repodaki yeri

| Dosya | Doküman |
|---|---|
| `docs/01-cerceve.md` | Proje Çerçeve Dokümanı |
| `docs/02-mimari.md` | Mimari ve Graf Modeli |
| `docs/03-test-ortami.md` | Test Ortamı Tasarımı |
| `docs/04-analiz-kurallari.md` | Analiz Kuralları |
| `docs/05-api.md` | REST API Sözleşmesi |
| `docs/06-fikir-havuzu.md` | Fikir Havuzu ve Dönem Sonrası Backlog |

Kaynak dokümanlar Claude Docs'ta durur. Bir doküman değişirse önce kaynağı güncelle, sonra repodaki markdown'ı yenile; iki yerde farklı sürüm kalmasın.
