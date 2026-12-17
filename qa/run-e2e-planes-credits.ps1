#Requires -Version 5.1
# E2E solo para Planes (owner) y Créditos/Clases fijas (cliente).
# Misma lógica de verificación de servicios que run-e2e.ps1; luego corre solo los dos specs.
$ErrorActionPreference = 'Stop'
$ProjectRoot = Split-Path -Parent $PSScriptRoot
Set-Location $ProjectRoot

Write-Host "=== VINDA E2E - Planes + Creditos/Clases fijas ===" -ForegroundColor Cyan
Write-Host "Para tests owner: backend con perfil dev. En PowerShell: mvn spring-boot:run `"-Dspring-boot.run.profiles=dev`"" -ForegroundColor Gray
Write-Host "Si 8080 esta en uso, cerrar el otro proceso y levantar solo uno con perfil dev." -ForegroundColor Gray
Write-Host ""

$backendUrl = if ($env:E2E_API_URL) { "$env:E2E_API_URL/auth/login" } else { "http://localhost:8080/api/auth/login" }
$backendOk = $false
for ($i = 1; $i -le 30; $i++) {
    try {
        $null = Invoke-WebRequest -Uri $backendUrl -Method GET -UseBasicParsing -ErrorAction Stop
        $backendOk = $true; break
    } catch {
        $statusCode = $_.Exception.Response.StatusCode.value__
        if ($statusCode -and $statusCode -ge 400) { $backendOk = $true; break }
        Write-Host "  Esperando backend... ($i/30)"
        Start-Sleep -Seconds 1
    }
}
if (-not $backendOk) {
    Write-Error "Backend no responde en $backendUrl (30s timeout)"
    exit 1
}
Write-Host "  Backend: OK" -ForegroundColor Green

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

Write-Host "Corriendo Playwright (client-credits-fixedclasses + owner-planes-fixedclasses)..." -ForegroundColor Yellow
Set-Location "$ProjectRoot\e2e"
npx playwright test client-credits-fixedclasses.spec.ts owner-planes-fixedclasses.spec.ts --reporter=list
$exitCode = $LASTEXITCODE
Set-Location $ProjectRoot

$ts = Get-Date -Format "yyyyMMdd-HHmmss"
$latestDir = "artifacts\e2e\latest"
$tsDir = "artifacts\e2e\$ts"
if (Test-Path $latestDir) {
    Copy-Item -Path $latestDir -Destination $tsDir -Recurse -Force
    Write-Host ""
    Write-Host "Artifacts: $tsDir\" -ForegroundColor Cyan
}
Write-Host ""
if ($exitCode -eq 0) {
    Write-Host "Resultado: TODOS LOS TESTS PASARON" -ForegroundColor Green
} else {
    Write-Host ("Resultado: HAY FALLOS (exit code " + $exitCode + ")") -ForegroundColor Red
    Write-Host "Si los fallos son 401 (owner/prof): crear usuario en la DB o setear E2E_OWNER_EMAIL / E2E_OWNER_PASSWORD." -ForegroundColor Yellow
}
exit $exitCode
