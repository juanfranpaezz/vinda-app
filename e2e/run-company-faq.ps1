#Requires -Version 5.1
<#
.SYNOPSIS
  Ejecuta solo los E2E de FAQ presets, sin adivinar el puerto del frontend.

  - Se ubica solo en la carpeta e2e (no hace falta hacer cd manual bien).
  - Detecta frontend en 5173/3000 (localhost primero, luego 127.0.0.1).
  - Normaliza E2E_BASE_URL a http://localhost:PUERTO si hace falta (CORS del backend
    solo incluye localhost:5173/3000, no 127.0.0.1 — los tests UI fallan si el browser
    abre 127.0.0.1:5173).
  - Verifica que el API responda en GET .../public/companies.

Uso (PowerShell):
  .\run-company-faq.ps1

Desde la raíz del repo VINDA:
  .\e2e\run-company-faq.ps1
#>
$ErrorActionPreference = 'Stop'
$E2eRoot = $PSScriptRoot
Set-Location $E2eRoot
Write-Host "Carpeta E2E: $E2eRoot" -ForegroundColor Cyan

if (-not (Test-Path "$E2eRoot\node_modules\@playwright\test")) {
    Write-Host "Instalando dependencias npm en e2e..." -ForegroundColor Yellow
    npm install
}

$apiRoot = if ($env:E2E_API_URL) { $env:E2E_API_URL.TrimEnd('/') } else { 'http://127.0.0.1:8080/api' }
$publicUrl = "$apiRoot/public/companies"
Write-Host "Comprobando API: $publicUrl" -ForegroundColor Gray
try {
    $null = Invoke-WebRequest -Uri $publicUrl -UseBasicParsing -TimeoutSec 8 -ErrorAction Stop
} catch {
    Write-Host ""
    Write-Host "ERROR: El backend no responde en $publicUrl" -ForegroundColor Red
    Write-Host "Levantá el API desde la carpeta backend, por ejemplo:" -ForegroundColor Yellow
    Write-Host '  cd ..\backend' -ForegroundColor White
    Write-Host '  mvn spring-boot:run "-Dspring-boot.run.profiles=dev"' -ForegroundColor White
    exit 1
}
Write-Host "  API: OK" -ForegroundColor Green

# localhost primero: mismo host que CORS del backend (evita "Failed to fetch" en UI E2E).
$candidates = @(
    'http://localhost:5173',
    'http://localhost:3000',
    'http://127.0.0.1:5173',
    'http://127.0.0.1:3000'
)
$base = $null
foreach ($url in $candidates) {
    try {
        $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3 -ErrorAction Stop
        if ($r.StatusCode -ge 200 -and $r.StatusCode -lt 500) {
            $base = $url
            break
        }
    } catch { }
}

if (-not $base) {
    Write-Host ""
    Write-Host "ERROR: No hay frontend en ninguno de estos:" -ForegroundColor Red
    $candidates | ForEach-Object { Write-Host "  $_" }
    Write-Host "Levantá Vite desde frontend, por ejemplo:" -ForegroundColor Yellow
    Write-Host '  cd ..\frontend' -ForegroundColor White
    Write-Host '  npm run dev' -ForegroundColor White
    Write-Host "(Vite suele usar el puerto 5173; si te pide otro, exportá manualmente E2E_BASE_URL y corré npm run test:company-faq)" -ForegroundColor Gray
    exit 1
}

# Si solo respondió 127.0.0.1, usar localhost mismo puerto (origen permitido por CORS).
if ($base -match '^http://127\.0\.0\.1:(\d+)$') {
    $port = $Matches[1]
    $normalized = "http://localhost:$port"
    Write-Host "CORS: normalizando $base -> $normalized (backend permite localhost, no 127.0.0.1 como origin)" -ForegroundColor DarkYellow
    $base = $normalized
}

$env:E2E_BASE_URL = $base
if (-not $env:E2E_API_URL) {
    $env:E2E_API_URL = 'http://127.0.0.1:8080/api'
}
Write-Host "Frontend detectado: $env:E2E_BASE_URL" -ForegroundColor Green
Write-Host "Corriendo Playwright (company-faq-presets)..." -ForegroundColor Yellow
npx playwright test tests/company-faq-presets.spec.ts --project=chromium
$code = $LASTEXITCODE
Set-Location $E2eRoot
if ($code -ne 0) {
    Write-Host ""
    Write-Host "Falló algún test. Reporte: ..\artifacts\e2e\latest\playwright-report\index.html" -ForegroundColor Yellow
}
exit $code
