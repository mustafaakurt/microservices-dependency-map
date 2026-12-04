# Git ve Branch Stratejisi

İki ortam, iki kalıcı dal: **`develop` = test**, **`main` = prod**. İşler kısa ömürlü `feature/*` dallarında yapılır, `develop`'a PR ile girer; haftalık kontrol noktasını geçen sürüm `main`'e taşınır ve etiketlenir. Tek geliştirici, 4 hafta ve yapay zeka destekli çalışma için bilerek hafif tutuldu: Gitflow'un `release/*` dalları yok.

## 1. Ortamlar ve dallar

| Ortam | Dal | Dönem projesinde anlamı | Kurum fazında anlamı | Ne zaman değişir |
|---|---|---|---|---|
| Geliştirme | `feature/*`, `fix/*` | Tek bir issue'nun çalışma alanı (kendi makinen) | Aynı | Sürekli |
| **Test** | `develop` | Entegrasyon dalı; tüm bitmiş issue'lar burada birleşir, haftalık kontroller burada yapılır | Kurum test ortamına dağıtılan dal | Her PR merge'ünde |
| **Prod** | `main` + `vX.Y.Z` etiketi | Hocaya gösterilen ve teslim edilen kararlı sürüm; demo yedeği | Kurum canlı ortamına dağıtılan sürüm | Yalnızca release (haftalık kontrol noktası) |

**Neden böyle?** `main` her zaman "son kontrol noktasını geçmiş çalışan sürüm"dür. Hafta 4'te `develop` bozulsa bile demo için bilinen iyi bir sürümün vardır. `develop` ise serbest entegrasyon alanıdır; yarım kalan iş orada görünebilir, `main`'de görünmez.

**Aynı kod terfi eder.** Test ile prod arasındaki fark yalnızca ortam değişkenleridir; ortama göre ayrı kod veya `application-prod.yml` gibi ayrı konfigürasyon dosyası yazılmaz. `develop`'ta çalışan şey `main`'de de aynen çalışır.

## 2. Dal türleri ve adlandırma

| Dal | Nereden açılır | Nereye döner | Ömrü |
|---|---|---|---|
| `feature/<id>-<kısa-ad>` | `develop` | `develop` (PR, squash) | Bir issue |
| `fix/<id>-<kısa-ad>` | `develop` | `develop` (PR, squash) | Test'te bulunan bir hata |
| `hotfix/<kısa-ad>` | `main` | `main` (PR), sonra `develop`'a geri | Yalnızca prod'daki acil hata |

Adlandırma: küçük harf, ASCII, Türkçe karakter yok, issue ID'si küçük harfle başta. Örnekler: `feature/b1-compose-altyapi`, `feature/c4-guven-skoru`, `fix/d1-dongu-sonsuz`.

## 3. Bir issue'nun dal akışı

```
develop  ──●────────────────●──────────────●──►   (test)
            \              /  squash       /
             feature/b1 ──●──●──●  PR     /
                                         /
main     ─────────────────────────────────●──►   (prod, haftalık)  v0.1.0
```

1. `git switch develop` ve `git pull`
2. `git switch -c feature/b1-compose-altyapi`
3. Çalış; küçük commit'ler: `[B1] kafka servisi eklendi`
4. `git push -u origin HEAD`
5. `gh pr create --base develop --title "[B1] Docker Compose altyapısı"` ve gövdede `Closes #<NO>`
6. PR'da kabul kriterlerini ve doğrulama çıktısını göster; sen kontrol et
7. **Squash and merge** (dal otomatik silinir). Squash'ta tek commit kalır: başlığı `[B1] ...`
8. `develop` varsayılan dal olduğu için `Closes #<NO>` issue'yu otomatik kapatır; GitHub Project'te **Bitti** olur

**Neden squash?** Her issue `develop` geçmişinde tek bir `[ID] ...` commit'idir; geçmiş okunur, bir issue geri alınacaksa tek commit geri alınır.

**Bağımlı issue'lar:** Üst üste dal yığma (B3 dalından B4 açmak). Önce önceki PR'ı merge et, sonra `develop`'tan yeni dal aç. Sıra `docs` rehberindeki iş sırasıdır.

**`develop` ilerlediyse** (nadir, tek geliştirici): feature dalında `git fetch` ve `git merge origin/develop`. Rebase ve force push yok.

## 4. Release: `develop` → `main` (haftalık)

Her haftanın sonunda, o haftanın kontrol soruları (rehber, bölüm 4) geçtiyse:

| Sürüm | Hafta | Anlamı |
|---|---|---|
| `v0.1.0` | 1 | Test ortamı ayakta |
| `v0.2.0` | 2 | Veri girişi ve graf |
| `v0.3.0` | 3 | Analiz ve API |
| `v0.4.0` | 4 | Demo adayı |
| `v1.0.0` | teslim | Hocaya teslim edilen sürüm |

**Release öncesi liste (develop üzerinde):**
- [ ] O haftanın tüm `must` issue'ları merge edilmiş
- [ ] `mvn -q verify` ve (varsa) `npm test` ve `npm run build` temiz klonda yeşil
- [ ] `docker compose up` temiz klonda çalışıyor (hafta 1'den itibaren ilgili kapsam)
- [ ] Haftalık kontrol soruları geçti

**Komutlar:**

```
gh pr create --base main --head develop --title "Release v0.1.0: Hafta 1 test ortamı" --body "Kapanan issue'lar: #1, #2, ..."
```

PR'ı **Create a merge commit** ile merge et (squash değil). Squash `develop` ve `main`'i birbirinden ayırır, sonraki release PR'ında sahte çakışma çıkar. Sonra:

```
git switch main
git pull
git tag -a v0.1.0 -m "Hafta 1: test ortami"
git push origin v0.1.0
gh release create v0.1.0 --verify-tag --generate-notes
```

Release merge'ünden sonra `develop`, `main`'in "birkaç commit gerisinde" görünebilir; zararsızdır, bir sonraki release PR'ı sorunsuz çalışır.

## 5. Hotfix (yalnızca prod'daki acil hata)

Demo günü gibi, `main`'de bir hata görünür ve `develop` henüz yayınlanamayacak durumdaysa:

1. `git switch main`, `git pull`, `git switch -c hotfix/kisa-ad`
2. Hatayı en küçük değişiklikle düzelt, `[HOTFIX] ...` commit'iyle
3. `gh pr create --base main` ve merge; etiket: `v0.4.1` (yama sürümü)
4. **Düzeltmeyi `develop`'a geri taşı:** `gh pr create --base develop --head main` ile PR aç (ya da ilgili commit'i `git cherry-pick`); aksi halde bir sonraki release hatayı geri getirir

Çoğu durumda hotfix gerekmez: `develop` kararlıysa hatayı `develop`'ta `fix/*` ile düzeltip erken bir release yapmak yeterlidir.

## 6. Bir kerelik repo ayarları

Repo klasöründe, `develop` dalı remote'a gönderildikten sonra (adımlar rehberde):

```
gh repo edit mustafaakurt/microservices-dependency-map --default-branch develop --enable-squash-merge --squash-merge-commit-message pr-title --enable-merge-commit --enable-rebase-merge=false --delete-branch-on-merge
```

- **Varsayılan dal `develop`:** yanlışlıkla açılan bir PR prod'a değil test'e gider; `Closes #NO` ifadeleri `develop`'a merge'de issue'yu kapatır.
- **Squash başlığı = PR başlığı:** `[ID] ...` biçimi korunur.
- **Rebase merge kapalı:** tek yol squash (feature) veya merge commit (release).

**Dal koruması (GitHub: Settings, Rules veya Branches):** `develop` ve `main` için "PR olmadan merge yok", "force push yok", "silme yok". Onay (approval) zorunlu **yapma**: tek geliştiricisin ve kendi PR'ını onaylayamazsın. Özel (private) repoda ücretsiz planda bu ayarlar kullanılamayabilir; Settings'te göremiyorsan sorun değil, kurallar `AGENTS.md`'de yazılı ve Claude Code onlara uyar.

**GitHub Project:** Workflows bölümünde "Item closed, Status: Done" otomasyonunun açık olduğunu kontrol et.

## 7. Kurum fazına taşırken

Mantık aynı kalır: `develop` test ortamına, `main` ve etiket prod'a gider. Bitbucket ve Bamboo tarafında tipik karşılığı: `develop` dalındaki derleme test ortamına otomatik dağıtır, `main` veya sürüm etiketi prod'a **manuel onayla** dağıtır. Kurumun kendi branch ve release kuralı varsa (örneğin zorunlu `release/*` dalları, PR onayı, değişiklik kaydı) bu doküman ona göre uyarlanır; kurum kuralı önceliklidir.

## 8. Yapay zeka (Claude Code) için kurallar

Bağlayıcı kurallar `AGENTS.md` içindeki "Git ve branch stratejisi" bölümündedir. Özet: doğrudan `develop` veya `main`'e commit yok; bir issue bir dal bir PR; PR base her zaman `develop`; PR'ı proje sahibi merge eder; release, etiket ve hotfix yalnızca açıkça istenirse hazırlanır; force push ve geçmiş yeniden yazma yok.
