# Telegram Bot'u JAR dosyası ile başlat (native access uyarısı olmadan)

Write-Host "========================================" -ForegroundColor Cyan
Write-Host "Telegram Bot Başlatılıyor" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan
Write-Host ""

# JAR dosyasını bul
$jarFile = Get-ChildItem -Path "." -Filter "*.jar" -Recurse | Where-Object { $_.Name -like "*telegram-trendyol-bot*" -and $_.Name -notlike "*sources*" -and $_.Name -notlike "*javadoc*" } | Select-Object -First 1

if ($null -eq $jarFile) {
    Write-Host "❌ JAR dosyası bulunamadı. Önce 'mvn clean package' komutu ile projeyi derleyin." -ForegroundColor Red
    exit 1
}

Write-Host "✓ JAR dosyası bulundu: $($jarFile.FullName)" -ForegroundColor Green
Write-Host ""

# Java ile JAR'ı çalıştır (native access uyarısı olmadan)
java --enable-native-access=ALL-UNNAMED -jar $jarFile.FullName
