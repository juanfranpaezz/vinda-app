$ErrorActionPreference = "SilentlyContinue"
$maxAttempts = 60   # 60 * 2s = 120s total
$attempt = 0

Write-Output "=== Esperando backend en http://localhost:8080/actuator/health ==="
$backendUp = $false
while ($attempt -lt $maxAttempts -and -not $backendUp) {
  $attempt++
  try {
    $r = Invoke-WebRequest -Uri "http://localhost:8080/actuator/health" -UseBasicParsing -TimeoutSec 3
    if ($r.StatusCode -eq 200 -and $r.Content -match '"status"\s*:\s*"UP"') {
      $backendUp = $true
      Write-Output ("Backend UP tras " + ($attempt * 2) + "s")
      Write-Output ("Respuesta: " + $r.Content.Substring(0, [Math]::Min(120, $r.Content.Length)))
    } else {
      Start-Sleep -Seconds 2
    }
  } catch {
    Start-Sleep -Seconds 2
  }
}
if (-not $backendUp) {
  Write-Output "TIMEOUT: backend NO arranco tras 120s"
}

Write-Output ""
Write-Output "=== Esperando frontend en http://localhost:3000 ==="
$attempt = 0
$frontendUp = $false
while ($attempt -lt 30 -and -not $frontendUp) {
  $attempt++
  try {
    $r = Invoke-WebRequest -Uri "http://localhost:3000" -UseBasicParsing -TimeoutSec 3
    if ($r.StatusCode -eq 200) {
      $frontendUp = $true
      Write-Output ("Frontend UP tras " + ($attempt * 2) + "s (HTML " + $r.Content.Length + " bytes)")
    } else {
      Start-Sleep -Seconds 2
    }
  } catch {
    Start-Sleep -Seconds 2
  }
}
if (-not $frontendUp) {
  Write-Output "TIMEOUT: frontend NO arranco tras 60s"
}

Write-Output ""
Write-Output "=== Test /api/auth/me sin auth (esperado 401) ==="
try {
  $r = Invoke-WebRequest -Uri "http://localhost:8080/api/auth/me" -UseBasicParsing -TimeoutSec 5
  Write-Output ("Status inesperado: " + $r.StatusCode)
} catch {
  $status = $_.Exception.Response.StatusCode.value__
  Write-Output ("Status: " + $status + " (401 = OK, esperado)")
}
