# VINDA Autopilot Loop — Auto-continuation for Cursor (FALLBACK)
#
# ⚠️ RECOMENDADO: Usá qa/autopilot-loop.ahk (AutoHotKey) en su lugar.
#    AHK puede mandar "sigue" SIN necesitar que Cursor esté en primer plano.
#    Este script PowerShell requiere Cursor visible y en foco.
#
# QUE HACE: Detecta cuando el agente terminó de responder y manda "sigue"
# automáticamente para que siga trabajando sin que estés vos.
#
# COMO USARLO:
#   1. Abrí un chat nuevo en Cursor (modo auto)
#   2. Escribí "autopilot" y mandalo
#   3. Abrí una terminal PowerShell APARTE y corré:
#      .\qa\autopilot-loop.ps1
#   4. Andate. El script manda "sigue" cada vez que el agente termina.
#   5. Para frenar: volvé y apretá Ctrl+C en la terminal del script.
#
# COMO FUNCIONA:
#   Usa SendKeys para simular que vos escribís "sigue" + Enter en la
#   ventana de Cursor. Chequea cada 90 segundos si pasó suficiente tiempo
#   desde la última vez que mandó (para no interrumpir al agente mientras
#   trabaja).
#
# REQUISITOS:
#   - Cursor tiene que estar abierto y visible (no minimizado)
#   - El chat tiene que estar activo (con el cursor en el input)
#   - Windows (usa Win32 API via SendKeys)
#
# LIMITACIONES:
#   - Si Cursor pierde el foco (abrís otra ventana), el "sigue" va a parar
#     a otra app. Dejá Cursor en primer plano.
#   - No detecta si el agente realmente terminó; usa un timer fijo.
#     Si el agente tarda más de lo esperado, el script puede mandar "sigue"
#     mientras trabaja (Cursor lo ignora porque no es su turno).
#
# CONFIGURACIÓN:
$CHECK_INTERVAL_SEC = 90     # Cada cuántos segundos chequea
$MIN_WAIT_BETWEEN_SEC = 120  # Mínimo entre envíos (no spamear)
$MAX_HOURS = 9               # Después de N horas, para solo
$CURSOR_WINDOW_TITLE = "VINDA"  # Parte del título de la ventana Cursor

Write-Host "=== VINDA Autopilot Loop ===" -ForegroundColor Cyan
Write-Host "Intervalo: ${CHECK_INTERVAL_SEC}s | Min entre envios: ${MIN_WAIT_BETWEEN_SEC}s | Max: ${MAX_HOURS}h"
Write-Host "Buscando ventana con titulo que contenga: '$CURSOR_WINDOW_TITLE'"
Write-Host "Ctrl+C para frenar.`n"

Add-Type -AssemblyName System.Windows.Forms

$startTime = Get-Date
$lastSentTime = Get-Date
$sendCount = 0

while ($true) {
    $elapsed = (Get-Date) - $startTime
    if ($elapsed.TotalHours -ge $MAX_HOURS) {
        Write-Host "`n[$(Get-Date -Format 'HH:mm:ss')] Limite de ${MAX_HOURS}h alcanzado. Parando." -ForegroundColor Yellow
        break
    }

    $sinceLastSend = ((Get-Date) - $lastSentTime).TotalSeconds
    if ($sinceLastSend -lt $MIN_WAIT_BETWEEN_SEC) {
        $remaining = [math]::Ceiling($MIN_WAIT_BETWEEN_SEC - $sinceLastSend)
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] Esperando ${remaining}s antes del proximo envio..." -ForegroundColor DarkGray
        Start-Sleep -Seconds $CHECK_INTERVAL_SEC
        continue
    }

    # Buscar ventana de Cursor
    $cursorProc = Get-Process | Where-Object { $_.MainWindowTitle -like "*$CURSOR_WINDOW_TITLE*" } | Select-Object -First 1

    if (-not $cursorProc) {
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] No encuentro ventana Cursor con '$CURSOR_WINDOW_TITLE'. Reintentando..." -ForegroundColor Red
        Start-Sleep -Seconds $CHECK_INTERVAL_SEC
        continue
    }

    # Traer ventana al frente
    $hwnd = $cursorProc.MainWindowHandle
    Add-Type @"
    using System;
    using System.Runtime.InteropServices;
    public class Win32 {
        [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr hWnd);
    }
"@
    [Win32]::SetForegroundWindow($hwnd) | Out-Null
    Start-Sleep -Milliseconds 500

    # Mandar "sigue" + Enter
    [System.Windows.Forms.SendKeys]::SendWait("sigue")
    Start-Sleep -Milliseconds 200
    [System.Windows.Forms.SendKeys]::SendWait("{ENTER}")

    $sendCount++
    $lastSentTime = Get-Date
    $hoursLeft = [math]::Round($MAX_HOURS - $elapsed.TotalHours, 1)

    Write-Host "[$(Get-Date -Format 'HH:mm:ss')] Enviado 'sigue' (#$sendCount) | Tiempo restante: ${hoursLeft}h" -ForegroundColor Green

    Start-Sleep -Seconds $CHECK_INTERVAL_SEC
}

Write-Host "`n=== Autopilot Loop terminado ===" -ForegroundColor Cyan
Write-Host "Total envios: $sendCount | Duración: $([math]::Round($elapsed.TotalHours, 1))h"
