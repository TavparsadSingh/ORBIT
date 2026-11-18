# ============================================================
#  stop-orbit.ps1  —  Stop all ORBIT background jobs
# ============================================================

Write-Host "Stopping ORBIT services..." -ForegroundColor Cyan

@("orbit-ai", "orbit-backend", "orbit-frontend") | ForEach-Object {
    $job = Get-Job -Name $_ -ErrorAction SilentlyContinue
    if ($job) {
        Stop-Job  -Name $_
        Remove-Job -Name $_
        Write-Host "✓  Stopped: $_" -ForegroundColor Green
    } else {
        Write-Host "   Not running: $_" -ForegroundColor DarkGray
    }
}

Write-Host ""
Write-Host "All ORBIT services stopped." -ForegroundColor Yellow
