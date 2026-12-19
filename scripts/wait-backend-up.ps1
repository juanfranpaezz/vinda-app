# Espera hasta que el backend reporte startup completo o falle
$logFile = Join-Path (Split-Path -Parent $PSScriptRoot) "logs\backend.log"
$errFile = Join-Path (Split-Path -Parent $PSScriptRoot) "logs\backend-err.log"
$maxWaitSec = 360  # 6 min cap (vs 3-4 min esperado)
$start = Get-Date
$found = $false
$lastSize = 0
$stuckCount = 0

while ($true) {
  $elapsed = (Get-Date) - $start
  if ($elapsed.TotalSeconds -gt $maxWaitSec) {
    Write-Host "TIMEOUT a los $maxWaitSec segundos sin ver startup"
    break
  }

  if (Test-Path $logFile) {
    $size = (Get-Item $logFile).Length
    if ($size -eq $lastSize) {
      $stuckCount++
    } else {
      $stuckCount = 0
      $lastSize = $size
    }
    $content = Get-Content $logFile -Raw -ErrorAction SilentlyContinue
    if ($content -match 'Started VindaApplication in' -or $content -match 'VINDA BACKEND INICIADO') {
      $sec = [int]$elapsed.TotalSeconds
      Write-Host "STARTUP OK en $sec segundos. Size: $size bytes"
      $found = $true
      break
    }
    if ($content -match 'APPLICATION FAILED TO START' -or $content -match 'BUILD FAILURE') {
      $sec = [int]$elapsed.TotalSeconds
      Write-Host "FALLA detectada en $sec segundos. Size: $size bytes"
      break
    }
  }

  Start-Sleep -Seconds 5
}

# Healthchecks finales
if ($found) {
  Write-Host "---"
  Write-Host "Health check 1: /actuator/health"
  try {
    $h = Invoke-WebRequest -Uri 'http://localhost:8080/actuator/health' -UseBasicParsing -TimeoutSec 10
    Write-Host "  Status: $($h.StatusCode)"
    Write-Host "  Body: $($h.Content)"
  } catch {
    Write-Host "  ERROR: $($_.Exception.Message)"
  }

  Write-Host "Health check 2: /api/auth/me sin auth (esperado 401 o 403)"
  try {
    $h = Invoke-WebRequest -Uri 'http://localhost:8080/api/auth/me' -UseBasicParsing -TimeoutSec 10
    Write-Host "  Status: $($h.StatusCode)"
  } catch {
    Write-Host "  Status (exception): $($_.Exception.Response.StatusCode.value__)"
  }
}
