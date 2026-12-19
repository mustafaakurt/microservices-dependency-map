# Kurulum (G3, PowerShell karşılığı): depo kökündeki .env dosyasını hazırlar. docker compose up'tan önce bir kez
# çalıştırılır.
#   - .env yoksa .env.example'dan oluşturur.
#   - NEO4J_PASSWORD boşsa kriptografik rastgele 32 karakterlik parola yazar.
#   - Dolu parolayı değiştirmez: Neo4j parolası volume'da saklanır, yeni parola mevcut veriyle açılmaz.
#     Parolayı değiştirmek için önce sıfırlama yapılır (README, "Sıfırlama"), sonra satır boşaltılıp betik
#     yeniden çalıştırılır.
# Kullanım: powershell -ExecutionPolicy Bypass -File scripts/setup-env.ps1
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root '.env'
$example = Join-Path $root '.env.example'
# BOM'suz UTF-8: compose BOM'lu dosyada ilk anahtarı okuyamaz.
$utf8 = New-Object System.Text.UTF8Encoding($false)

if (-not (Test-Path $envFile)) {
    [System.IO.File]::WriteAllText($envFile, [System.IO.File]::ReadAllText($example, $utf8), $utf8)
    Write-Output ".env oluşturuldu (.env.example'dan)."
}

$text = [System.IO.File]::ReadAllText($envFile, $utf8)
$match = [regex]::Match($text, '(?m)^NEO4J_PASSWORD=(.*?)\r?$')
if ($match.Success -and $match.Groups[1].Value.Trim() -ne '') {
    Write-Output 'NEO4J_PASSWORD zaten dolu; değiştirilmedi.'
    exit 0
}

$alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 1
$chars = New-Object System.Collections.Generic.List[char]
while ($chars.Count -lt 32) {
    $rng.GetBytes($bytes)
    # 248 = 62 x 4: üstündeki değerler atılır ki her karakter eşit olasılıkla seçilsin.
    if ($bytes[0] -lt 248) { $chars.Add($alphabet[$bytes[0] % 62]) }
}
$password = -join $chars

if ($match.Success) {
    $text = [regex]::Replace($text, '(?m)^NEO4J_PASSWORD=.*?(\r?)$', "NEO4J_PASSWORD=$password`$1")
} else {
    if ($text -ne '' -and -not $text.EndsWith("`n")) { $text += "`n" }
    $text += "NEO4J_PASSWORD=$password`n"
}
[System.IO.File]::WriteAllText($envFile, $text, $utf8)
Write-Output 'NEO4J_PASSWORD rastgele üretildi ve .env''e yazıldı (değer gösterilmez).'
