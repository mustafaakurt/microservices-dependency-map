@AGENTS.md

## Claude Code'a özel notlar

- Bir issue bir oturumdur. İş bitince oturumu temizle (`/clear`); sonraki issue yeni bağlamla başlasın. Bağlam şişerse maliyet ve hata artar.
- `size:L` issue'larda ve belirsiz işlerde önce plan iste: yaklaşımı, dosya listesini ve test listesini yaz, onay bekle, sonra kodla.
- Dokümanları tamamen okuma; issue'nun "Referans dokümanlar" bölümündeki dosya ve bölümlere git (örn. `docs/04-analiz-kurallari.md` bölüm 2).
- Terminal çıktısından yalnızca ilgili kısmı işle; uzun log dökme.
- Commit atarken `[ID] kısa açıklama` biçimini kullan; birden fazla issue'yu tek commit'e karıştırma.
- Bir şeyi çalıştırmadan "çalışıyor" deme. Çalıştıramıyorsan (Docker kapalı, Tempo yok gibi) bunu açıkça söyle ve ne yapılması gerektiğini yaz.
