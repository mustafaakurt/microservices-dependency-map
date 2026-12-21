#!/usr/bin/env bash
# Demo sunucusu (G5): basic auth parolasını üretir ve bcrypt hash'ini depo kökündeki .env'e yazar.
#   - .env yoksa .env.example'dan oluşturur (setup-env ile aynı).
#   - DEMO_PASSWORD_HASH doluysa hiçbir şeyi değiştirmez. Parolayı yenilemek için satır silinip betik yeniden
#     çalıştırılır, sonra caddy yeniden başlatılır.
#   - DEMO_USER boşsa ilk argümanla (varsayılan: demo) doldurulur; doluysa korunur.
#   - Parola kriptografik rastgele 24 karakterdir ve yalnızca bir kez ekrana yazılır; hiçbir dosyaya yazılmaz.
#   - Hash, Caddy imajı içinde parola stdin'den okunarak üretilir (komut satırında görünmez) ve .env'e tek
#     tırnak içinde yazılır: bcrypt hash'i '$' içerir, tırnaksız yazılırsa compose onu değişken sanar.
# Gerekli: docker. Kullanım: scripts/setup-demo-auth.sh [kullanıcı-adı]
set -euo pipefail

# docker-compose.server.yml'deki caddy imajıyla aynı sürüm.
CADDY_IMAGE="caddy:2.11.9-alpine"
PASSWORD_LENGTH=24

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="$ROOT/.env"
EXAMPLE="$ROOT/.env.example"

read_value() {
  grep -E "^$1=" "$ENV_FILE" | tail -n 1 | cut -d= -f2- | tr -d "\r'\"" || true
}

# Satırı siler ve sona ekler: hash '/' içerdiği için sed ile değiştirmek güvenli değil.
set_value() {
  local tmp="$ENV_FILE.tmp"
  grep -vE "^$1=" "$ENV_FILE" > "$tmp" || true
  if [ -s "$tmp" ] && [ -n "$(tail -c 1 "$tmp")" ]; then echo >> "$tmp"; fi
  printf '%s=%s\n' "$1" "$2" >> "$tmp"
  mv "$tmp" "$ENV_FILE"
}

if [ ! -f "$ENV_FILE" ]; then
  cp "$EXAMPLE" "$ENV_FILE"
  echo ".env oluşturuldu (.env.example'dan)."
fi

if [ -n "$(read_value DEMO_PASSWORD_HASH)" ]; then
  echo "DEMO_PASSWORD_HASH zaten dolu; değiştirilmedi."
  exit 0
fi

user="$(read_value DEMO_USER)"
if [ -z "$user" ]; then
  user="${1:-demo}"
  set_value DEMO_USER "$user"
fi

password=$(LC_ALL=C tr -dc 'A-Za-z0-9' < /dev/urandom | head -c "$PASSWORD_LENGTH" || true)
if [ "${#password}" -ne "$PASSWORD_LENGTH" ]; then
  echo "HATA: rastgele parola üretilemedi." >&2
  exit 1
fi

hash=$(printf '%s\n' "$password" | docker run --rm -i "$CADDY_IMAGE" sh -c "tr -d '\r' | caddy hash-password" 2>/dev/null | tail -n 1 | tr -d '\r')
case "$hash" in
  '$2'*) ;;
  *) echo "HATA: hash üretilemedi (docker çalışıyor mu? imaj: $CADDY_IMAGE)." >&2; exit 1 ;;
esac

set_value DEMO_PASSWORD_HASH "'$hash'"
chmod 600 "$ENV_FILE" 2>/dev/null || true

echo "DEMO_USER=$user ve DEMO_PASSWORD_HASH .env'e yazıldı."
echo "Parola (yalnızca şimdi gösterilir, hiçbir yere kaydedilmedi; güvenli bir yerde saklayın):"
echo "  $password"
