# VINDA Keep Awake — Evita que Windows suspenda la PC durante autopilot
#
# Simula una tecla cada 4 minutos para que Windows no entre en suspensión.
# Correr en una terminal aparte mientras el autopilot trabaja.
# Ctrl+C para frenar.

param(
    [int]$MaxHours = 10
)

Write-Host "=== VINDA Keep Awake ===" -ForegroundColor Cyan
Write-Host "Simulando actividad cada 4 min por hasta ${MaxHours}h."
Write-Host "Ctrl+C para frenar.`n"

Add-Type -AssemblyName System.Windows.Forms
$start = Get-Date

while (((Get-Date) - $start).TotalHours -lt $MaxHours) {
    [System.Windows.Forms.SendKeys]::SendWait("{SCROLLLOCK}")
    Start-Sleep -Milliseconds 100
    [System.Windows.Forms.SendKeys]::SendWait("{SCROLLLOCK}")
    $elapsed = [math]::Round(((Get-Date) - $start).TotalHours, 1)
    Write-Host "[$(Get-Date -Format 'HH:mm')] Activo (${elapsed}h)" -ForegroundColor DarkGray
    Start-Sleep -Seconds 240
}

Write-Host "`nLimite alcanzado. PC puede dormirse ahora." -ForegroundColor Yellow
