# Telegram Bot'u başlatmadan önce eski instance'ları durdur

Write-Host "========================================" -ForegroundColor Cyan
Write-Host "Telegram Bot Başlatılıyor" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan
Write-Host ""

# Çalışan Java process'lerini kontrol et
$javaProcesses = Get-Process | Where-Object {$_.ProcessName -eq "java"}

if ($javaProcesses.Count -gt 0) {
    Write-Host "⚠️  Çalışan Java process'leri bulundu:" -ForegroundColor Yellow
    $javaProcesses | Format-Table Id, ProcessName, StartTime -AutoSize
    Write-Host ""
    Write-Host "Eski instance'lar durduruluyor..." -ForegroundColor Yellow
    
    $javaProcesses | ForEach-Object {
        try {
            Stop-Process -Id $_.Id -Force
            Write-Host "✓ Process $($_.Id) durduruldu" -ForegroundColor Green
        } catch {
            Write-Host "✗ Process $($_.Id) durdurulamadı: $_" -ForegroundColor Red
        }
    }
    
    Write-Host ""
    Write-Host "2 saniye bekleniyor..." -ForegroundColor Cyan
    Start-Sleep -Seconds 2
} else {
    Write-Host "✓ Çalışan Java process bulunamadı." -ForegroundColor Green
}

Write-Host ""
Write-Host "Bot başlatılıyor..." -ForegroundColor Cyan
Write-Host ""

# Maven ile uygulamayı başlat
mvn spring-boot:run
