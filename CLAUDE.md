@AGENTS.md

## Claude Code'a özel notlar

- Bir issue bir oturumdur. İş bitince oturumu temizle (`/clear`); sonraki issue yeni bağlamla başlasın. Bağlam şişerse maliyet ve hata artar.
- `size:L` issue'larda ve belirsiz işlerde önce plan iste: yaklaşımı, dosya listesini ve test listesini yaz, onay bekle, sonra kodla.
- Dokümanları tamamen okuma; issue'nun "Referans dokümanlar" bölümündeki dosya ve bölümlere git (örn. `docs/4. Analiz Kuralları Etki, Güven ve Risk.md` bölüm 2).
- Terminal çıktısından yalnızca ilgili kısmı işle; uzun log dökme.
- Her yeni issue'da işe başlamadan önce `git branch --show-current` ve `git status` çalıştır; hangi dalda olduğunu ve çalışma ağacının temiz olduğunu söyle. Dal, commit ve PR kuralları `AGENTS.md` içindeki "Git ve branch stratejisi" bölümündedir: feature dalı, `[ID]` commit'i, PR base `develop`, PR'ı sen merge etme.
- Bir şeyi çalıştırmadan "çalışıyor" deme. Çalıştıramıyorsan (Docker kapalı, Tempo yok gibi) bunu açıkça söyle ve ne yapılması gerektiğini yaz.
