#!/usr/bin/env bash
# Kurulum (G3): depo kökündeki .env dosyasını hazırlar. docker compose up'tan önce bir kez çalıştırılır.
#   - .env yoksa .env.example'dan oluşturur.
#   - NEO4J_PASSWORD boşsa kriptografik rastgele 32 karakterlik parola yazar.
#   - Dolu parolayı değiştirmez: Neo4j parolası volume'da saklanır, yeni parola mevcut veriyle açılmaz.
#     Parolayı değiştirmek için önce sıfırlama yapılır (README, "Sıfırlama"), sonra satır boşaltılıp betik
#     yeniden çalıştırılır.
# Kullanım (depo kökünden ya da herhangi bir yerden): scripts/setup-env.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="$ROOT/.env"
EXAMPLE="$ROOT/.env.example"

if [ ! -f "$ENV_FILE" ]; then
  cp "$EXAMPLE" "$ENV_FILE"
  echo ".env oluşturuldu (.env.example'dan)."
fi

current=$(grep -E '^NEO4J_PASSWORD=' "$ENV_FILE" | tail -n 1 | cut -d= -f2- | tr -d '\r' || true)
if [ -n "$current" ]; then
  echo "NEO4J_PASSWORD zaten dolu; değiştirilmedi."
  exit 0
fi

# /dev/urandom çekirdeğin kriptografik üretecidir; openssl kurulu olmasa da çalışır.
password=$(LC_ALL=C tr -dc 'A-Za-z0-9' < /dev/urandom | head -c 32 || true)
if [ "${#password}" -ne 32 ]; then
  echo "HATA: rastgele parola üretilemedi." >&2
  exit 1
fi

if grep -qE '^NEO4J_PASSWORD=' "$ENV_FILE"; then
  tmp="$ENV_FILE.tmp"
  sed "s/^NEO4J_PASSWORD=.*/NEO4J_PASSWORD=$password/" "$ENV_FILE" > "$tmp"
  mv "$tmp" "$ENV_FILE"
else
  printf 'NEO4J_PASSWORD=%s\n' "$password" >> "$ENV_FILE"
fi
chmod 600 "$ENV_FILE" 2>/dev/null || true
echo "NEO4J_PASSWORD rastgele üretildi ve .env'e yazıldı (değer gösterilmez)."
