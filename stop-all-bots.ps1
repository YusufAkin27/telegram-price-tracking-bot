# Tüm Telegram Bot instance'larını durdur
# Dikkat: Bu script tüm Java process'lerini durdurur!

Write-Host "========================================" -ForegroundColor Yellow
Write-Host "Telegram Bot Instance'larını Durdurma" -ForegroundColor Yellow
Write-Host "========================================" -ForegroundColor Yellow
Write-Host ""

# Çalışan Java process'lerini listele
$javaProcesses = Get-Process | Where-Object {$_.ProcessName -eq "java"}

if ($javaProcesses.Count -eq 0) {
    Write-Host "Çalışan Java process bulunamadı." -ForegroundColor Green
    exit
}

Write-Host "Bulunan Java process'ler:" -ForegroundColor Cyan
$javaProcesses | Format-Table Id, ProcessName, StartTime -AutoSize

Write-Host ""
$confirm = Read-Host "Tüm Java process'lerini durdurmak istiyor musunuz? (E/H)"

if ($confirm -eq "E" -or $confirm -eq "e") {
    Write-Host ""
    Write-Host "Java process'leri durduruluyor..." -ForegroundColor Yellow
    
    $javaProcesses | ForEach-Object {
        try {
            Stop-Process -Id $_.Id -Force
            Write-Host "Process $($_.Id) durduruldu" -ForegroundColor Green
        } catch {
            Write-Host "Process $($_.Id) durdurulamadı: $_" -ForegroundColor Red
        }
    }
    
    Write-Host ""
    Write-Host "Tüm process'ler durduruldu!" -ForegroundColor Green
    Write-Host "Şimdi uygulamayı tekrar başlatabilirsiniz." -ForegroundColor Cyan
} else {
    Write-Host "İşlem iptal edildi." -ForegroundColor Yellow
}
