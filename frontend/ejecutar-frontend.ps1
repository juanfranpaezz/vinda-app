# Script para ejecutar el frontend
Write-Host "Iniciando Frontend VINDA..." -ForegroundColor Green
Write-Host ""

# Cambiar al directorio frontend
$scriptPath = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $scriptPath

# Verificar si Node.js está instalado
$nodePath = Get-Command node -ErrorAction SilentlyContinue

if (-not $nodePath) {
    Write-Host "Node.js no está instalado o no está en el PATH" -ForegroundColor Red
    Write-Host ""
    Write-Host "Instala Node.js desde: https://nodejs.org/" -ForegroundColor Yellow
    exit 1
}

# Verificar si npm está instalado
$npmPath = Get-Command npm -ErrorAction SilentlyContinue

if (-not $npmPath) {
    Write-Host "npm no está instalado o no está en el PATH" -ForegroundColor Red
    exit 1
}

# Verificar si node_modules existe, si no, instalar dependencias
if (-not (Test-Path "node_modules")) {
    Write-Host "Instalando dependencias..." -ForegroundColor Yellow
    npm install
    Write-Host ""
}

Write-Host "Iniciando servidor de desarrollo..." -ForegroundColor Green
Write-Host "URL: http://localhost:5173" -ForegroundColor Cyan
Write-Host ""
npm run dev
