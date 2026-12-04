# Claude Code İş Akışı

Kurallar `AGENTS.md`'dedir; burası işleyiş ve prompt şablonlarıdır. Uzun anlatımlı rehber ayrı bir dokümandadır (Claude Docs: "Claude Code ile Geliştirme Rehberi"). Dal, PR ve release ayrıntısı: `docs/git-stratejisi.md`.

## Bir issue'nun yaşam döngüsü

1. GitHub Project'te issue'yu **Yapılıyor**'a al.
2. Repo klasöründe yeni oturum aç (`claude`) veya mevcut oturumda `/clear`.
3. **Başlatma prompt'unu** ver. Claude Code dalı açar (`feature/<id>-<ad>`, `develop`'tan) ve plan sunar. Planı oku, eksik veya fazla varsa düzelttir, onayla.
4. "Önce test" yazan issue'larda testlerin **kırmızı** çalıştığını gör, sonra uygulamaya izin ver.
5. İş bitince **doğrulama prompt'unu** ver; çıktıyı oku, kabul kriterlerini kendin kontrol et.
6. **Savunma notunu** ürettir (`docs/notes/<ID>.md`).
7. **PR prompt'unu** ver: Claude Code push eder ve `develop`'a PR açar. **Merge etmez.**
8. PR'ı sen incele ve **Squash and merge** yap. Issue otomatik kapanır (`Closes #<NO>`), Project'te **Bitti** olur.
9. `/clear`. Sıradaki issue.

## Prompt şablonları

**Başlatma**

```
GitHub issue #<NO>'yu `gh issue view <NO> --json number,title,state,labels,body` ile oku. AGENTS.md kurallarına uy.
Önce `git branch --show-current` ve `git status` çalıştır; hangi dalda olduğunu ve ağacın temiz olduğunu söyle. Sorun varsa dur.
Sonra `git switch develop`, `git pull` ve `git switch -c feature/<id-küçük-harf>-<kısa-ad>` ile dalı aç.
Yalnızca issue'daki "Referans dokümanlar" bölümünde yazan dosyaları oku.
Kapsamı genişletme; yalnızca <ID> issue'su.
Önce kısa bir plan yaz: hangi dosyaları oluşturacaksın veya değiştireceksin, hangi testleri yazacaksın.
Planı onayımdan önce uygulama.
```

**Önce test (algoritma issue'ları: C2, C3, C4, C6, D1-D4)**

```
Önce testleri yaz, kodu yazma. Beklenen değerleri docs/4. Analiz Kuralları Etki, Güven ve Risk.md bölüm 8 ve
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

**PR (iş doğrulandıktan sonra)**

```
Değişiklikleri incele ve [<ID>] ile başlayan commit'lerle commit et (çalışma ağacında başka bir şey kalmasın).
Sonra `git push -u origin HEAD` yap ve `gh pr create --base develop --title "[<ID>] <issue başlığı>"` ile PR aç.
Gövde .github/pull_request_template.md başlıklarını izlesin: `Closes #<NO>`, ne yapıldı, her kabul kriteri için kanıt, doğrulama çıktısı özeti, kapsam dışı eksikler.
PR'ı merge etme. PR bağlantısını ver.
```

**Release hazırlığı (hafta sonu kontrolleri geçtiyse; yalnızca sen isteyince)**

```
Hafta <N> release'ini hazırla. Önce `git switch develop`, `git pull` yap; bu haftanın issue'larının hepsinin develop'ta olduğunu ve kapalı olduğunu `gh issue list --milestone "<milestone adı>" --state all` ile kontrol et.
mvn -q verify ve (varsa) npm test, npm run build çalıştır; sonuçları göster.
Hepsi yeşilse `gh pr create --base main --head develop --title "Release v0.<N>.0: <özet>"` ile PR aç; gövdede bu haftanın kapanan issue'larını listele.
Merge etme, etiket atma.
```

**Release etiketi (release PR'ını merge ettikten sonra; sen isteyince)**

```
Release PR'ı merge edildi. `git switch main`, `git pull` yap; main'in son commit'inin release merge commit'i olduğunu doğrula.
`git tag -a v0.<N>.0 -m "<özet>"` ile anotasyonlu etiket oluştur, `git push origin v0.<N>.0` yap
ve `gh release create v0.<N>.0 --verify-tag --generate-notes` çalıştır. Başka hiçbir şeye dokunma.
```

**Hotfix (yalnızca main'de acil hata varsa; sen isteyince)**

```
main'de şu hata var: <açıklama>. `git switch main`, `git pull`, `git switch -c hotfix/<kısa-ad>` ile dal aç.
Hatayı en küçük değişiklikle düzelt ve test et. `gh pr create --base main` ile PR aç; merge etme.
Ben merge ettikten sonra aynı düzeltmeyi develop'a taşıyacak ikinci bir PR (`--base develop`) hazırla.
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
| `docs/1. Proje Çerçeve Dokümanı Servis Bağımlılık Haritası ve Etki Analizi Platformu.md` | Proje Çerçeve Dokümanı |
| `docs/2. Mimari ve Graf Modeli Servis Bağımlılık Haritası Platformu.md` | Mimari ve Graf Modeli |
| `docs/3. Test Ortamı Tasarımı Para Transferi Akışı.md` | Test Ortamı Tasarımı |
| `docs/4. Analiz Kuralları Etki, Güven ve Risk.md` | Analiz Kuralları |
| `docs/5. REST API Sözleşmesi.md` | REST API Sözleşmesi |
| `docs/Fikir Havuzu ve Dönem Sonrası Backlog.md` | Fikir Havuzu ve Dönem Sonrası Backlog |
| `docs/git-stratejisi.md` | Git ve Branch Stratejisi (bu pakette) |

Kaynak dokümanlar Claude Docs'ta durur. Bir doküman değişirse önce kaynağı güncelle, sonra repodaki markdown'ı yenile; iki yerde farklı sürüm kalmasın.
