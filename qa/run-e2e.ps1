#Requires -Version 5.1
$ErrorActionPreference = 'Stop'
$ProjectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $ProjectRoot

Write-Host "=== VINDA E2E Runner ===" -ForegroundColor Cyan
Write-Host ""

# --- Verificar backend ---
# API listo: GET público (200). No usar solo /actuator/health (puede ser 503 si un indicador falla).
$apiRoot = if ($env:E2E_API_URL) { $env:E2E_API_URL.TrimEnd('/') } else { "http://127.0.0.1:8080/api" }
$backendUrl = "$apiRoot/public/companies"
$backendOk = $false
for ($i = 1; $i -le 60; $i++) {
    try {
        $r = Invoke-WebRequest -Uri $backendUrl -Method GET -UseBasicParsing -TimeoutSec 5 -ErrorAction Stop
        if ($r.StatusCode -ge 200 -and $r.StatusCode -lt 500) { $backendOk = $true; break }
    } catch {
        Write-Host "  Esperando backend... ($i/60) $backendUrl"
        Start-Sleep -Seconds 2
    }
}
if (-not $backendOk) {
    Write-Error "Backend no responde en $backendUrl (30s timeout)"
    exit 1
}
Write-Host "  Backend: OK" -ForegroundColor Green

# --- Verificar frontend ---
$frontendUrl = if ($env:E2E_BASE_URL) { $env:E2E_BASE_URL } else { "http://localhost:3000" }
$frontendOk = $false
for ($i = 1; $i -le 30; $i++) {
    try {
        $null = Invoke-WebRequest -Uri $frontendUrl -Method GET -UseBasicParsing -ErrorAction Stop
        $frontendOk = $true; break
    } catch {
        $statusCode = $_.Exception.Response.StatusCode.value__
        if ($statusCode -and $statusCode -ge 200 -and $statusCode -lt 500) { $frontendOk = $true; break }
        Write-Host "  Esperando frontend... ($i/30)"
        Start-Sleep -Seconds 1
    }
}
if (-not $frontendOk) {
    Write-Error "Frontend no responde en $frontendUrl (30s timeout)"
    exit 1
}
Write-Host "  Frontend: OK" -ForegroundColor Green
Write-Host ""

# --- Correr Playwright ---
Write-Host "Corriendo Playwright..." -ForegroundColor Yellow
Set-Location "$ProjectRoot\e2e"
npx playwright test
$exitCode = $LASTEXITCODE
Set-Location $ProjectRoot

# --- Timestamped copy ---
$ts = Get-Date -Format "yyyyMMdd-HHmmss"
$latestDir = "artifacts\e2e\latest"
$tsDir = "artifacts\e2e\$ts"

if (Test-Path $latestDir) {
    Copy-Item -Path $latestDir -Destination $tsDir -Recurse -Force
    Write-Host ""
    Write-Host "=== Artifacts guardados en: $tsDir\ ===" -ForegroundColor Cyan
    Write-Host "  - HTML Report:  $tsDir\playwright-report\index.html"
    Write-Host "  - JSON Results: $tsDir\results.json"
    Write-Host "  - Walkthrough:  $tsDir\walkthrough.md"
} else {
    Write-Host ""
    Write-Host "Advertencia: $latestDir no encontrado (la corrida pudo haber fallado antes de generar artifacts)" -ForegroundColor Yellow
}

Write-Host ""
if ($exitCode -eq 0) {
    Write-Host "Resultado: TODOS LOS TESTS PASARON" -ForegroundColor Green
} else {
    Write-Host "Resultado: HAY FALLOS (exit code $exitCode)" -ForegroundColor Red
}

exit $exitCode
