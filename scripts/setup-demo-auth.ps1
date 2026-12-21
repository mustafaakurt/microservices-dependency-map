# Demo sunucusu (G5, PowerShell karşılığı): basic auth parolasını üretir ve bcrypt hash'ini depo kökündeki
# .env'e yazar.
#   - .env yoksa .env.example'dan oluşturur (setup-env ile aynı).
#   - DEMO_PASSWORD_HASH doluysa hiçbir şeyi değiştirmez. Parolayı yenilemek için satır silinip betik yeniden
#     çalıştırılır, sonra caddy yeniden başlatılır.
#   - DEMO_USER boşsa ilk argümanla (varsayılan: demo) doldurulur; doluysa korunur.
#   - Parola kriptografik rastgele 24 karakterdir ve yalnızca bir kez ekrana yazılır; hiçbir dosyaya yazılmaz.
#   - Hash, Caddy imajı içinde parola stdin'den okunarak üretilir (komut satırında görünmez) ve .env'e tek
#     tırnak içinde yazılır: bcrypt hash'i '$' içerir, tırnaksız yazılırsa compose onu değişken sanar.
# Gerekli: docker. Kullanım: powershell -ExecutionPolicy Bypass -File scripts/setup-demo-auth.ps1 [kullanıcı-adı]
param([string]$User = 'demo')
$ErrorActionPreference = 'Stop'

# docker-compose.server.yml'deki caddy imajıyla aynı sürüm.
$caddyImage = 'caddy:2.11.9-alpine'
$passwordLength = 24

$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root '.env'
$example = Join-Path $root '.env.example'
# BOM'suz UTF-8: compose BOM'lu dosyada ilk anahtarı okuyamaz.
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Read-EnvValue([string]$text, [string]$key) {
    $m = [regex]::Matches($text, "(?m)^$key=(.*?)\r?$")
    if ($m.Count -eq 0) { return '' }
    return $m[$m.Count - 1].Groups[1].Value.Trim().Trim("'", '"')
}

# Satırı siler ve sona ekler (sh karşılığıyla aynı davranış).
function Set-EnvValue([string]$text, [string]$key, [string]$value) {
    $text = [regex]::Replace($text, "(?m)^$key=.*(\r?\n|$)", '')
    if ($text -ne '' -and -not $text.EndsWith("`n")) { $text += "`n" }
    return $text + "$key=$value`n"
}

if (-not (Test-Path $envFile)) {
    [System.IO.File]::WriteAllText($envFile, [System.IO.File]::ReadAllText($example, $utf8), $utf8)
    Write-Output ".env oluşturuldu (.env.example'dan)."
}

$text = [System.IO.File]::ReadAllText($envFile, $utf8)
if ((Read-EnvValue $text 'DEMO_PASSWORD_HASH') -ne '') {
    Write-Output 'DEMO_PASSWORD_HASH zaten dolu; değiştirilmedi.'
    exit 0
}

$existingUser = Read-EnvValue $text 'DEMO_USER'
if ($existingUser -ne '') { $User = $existingUser } else { $text = Set-EnvValue $text 'DEMO_USER' $User }

$alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 1
$chars = New-Object System.Collections.Generic.List[char]
while ($chars.Count -lt $passwordLength) {
    $rng.GetBytes($bytes)
    # 248 = 62 x 4: üstündeki değerler atılır ki her karakter eşit olasılıkla seçilsin.
    if ($bytes[0] -lt 248) { $chars.Add($alphabet[$bytes[0] % 62]) }
}
$password = -join $chars

# PowerShell boru hattı satır sonuna CR ekler; konteyner içinde silinir, yoksa CR parolanın parçası olurdu.
$ErrorActionPreference = 'Continue'
$hash = ($password | docker run --rm -i $caddyImage sh -c "tr -d '\r' | caddy hash-password" 2>$null | Select-Object -Last 1)
$ErrorActionPreference = 'Stop'
if ($null -eq $hash -or -not "$hash".StartsWith('$2')) {
    Write-Error "HATA: hash üretilemedi (docker çalışıyor mu? imaj: $caddyImage)."
    exit 1
}
$hash = "$hash".Trim()

$text = Set-EnvValue $text 'DEMO_PASSWORD_HASH' "'$hash'"
[System.IO.File]::WriteAllText($envFile, $text, $utf8)

Write-Output "DEMO_USER=$User ve DEMO_PASSWORD_HASH .env'e yazıldı."
Write-Output 'Parola (yalnızca şimdi gösterilir, hiçbir yere kaydedilmedi; güvenli bir yerde saklayın):'
Write-Output "  $password"
