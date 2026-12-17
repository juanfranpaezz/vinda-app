# Levanta backend, frontend y ejecuta E2E cuando estén listos.
# Uso: .\run-e2e-with-services.ps1

$ErrorActionPreference = "Stop"
$backendDir = Join-Path $PSScriptRoot "..\backend"
$frontendDir = Join-Path $PSScriptRoot "..\frontend"
$e2eDir = Join-Path $PSScriptRoot "..\e2e"

function Wait-ForUrl {
    param([string]$Url, [int]$MaxSeconds = 300)
    $deadline = (Get-Date).AddSeconds($MaxSeconds)
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 5
            if ($r.StatusCode -lt 500) { return $true }
        } catch {}
        Start-Sleep -Seconds 5
    }
    return $false
}

Write-Host "Iniciando backend en segundo plano..."
Start-Process powershell -ArgumentList "-NoProfile -Command", "cd '$backendDir'; mvn spring-boot:run '-Dspring-boot.run.profiles=dev'" -WindowStyle Hidden

Write-Host "Esperando backend en http://127.0.0.1:8080 (hasta 5 min)..."
if (-not (Wait-ForUrl -Url "http://127.0.0.1:8080/actuator/health" -MaxSeconds 300)) {
    Write-Host "Backend no respondio a tiempo." -ForegroundColor Red
    exit 1
}
Write-Host "Backend listo." -ForegroundColor Green

Write-Host "Iniciando frontend en segundo plano..."
Start-Process powershell -ArgumentList "-NoProfile -Command", "cd '$frontendDir'; npm run dev" -WindowStyle Hidden

Write-Host "Esperando frontend en http://127.0.0.1:3000 (o 3001) (hasta 60 s)..."
$frontUp = $false
foreach ($port in 3000, 3001, 3002) {
    if (Wait-ForUrl -Url "http://127.0.0.1:$port/" -MaxSeconds 25) {
        $env:E2E_BASE_URL = "http://127.0.0.1:$port"
        $frontUp = $true
        break
    }
}
if (-not $frontUp) {
    Write-Host "Frontend no respondio a tiempo." -ForegroundColor Red
    exit 1
}
Write-Host "Frontend listo en $env:E2E_BASE_URL" -ForegroundColor Green

$env:E2E_API_URL = "http://127.0.0.1:8080/api"
Push-Location $e2eDir
try {
    npx playwright test absences.spec.ts space-rental.spec.ts ui-verification.spec.ts --reporter=list
} finally {
    Pop-Location
}
