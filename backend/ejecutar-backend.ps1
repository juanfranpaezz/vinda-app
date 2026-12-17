# Script para ejecutar el backend
Write-Host "Iniciando Backend VINDA..." -ForegroundColor Green
Write-Host ""

# Cambiar al directorio backend
$scriptPath = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $scriptPath

# Configurar JWT_SECRET si no está configurado
if (-not $env:JWT_SECRET -or $env:JWT_SECRET.Length -lt 32) {
    Write-Host "JWT_SECRET no configurado o muy corto. Generando uno nuevo..." -ForegroundColor Yellow
    
    # Generar secret de 32 bytes (256 bits)
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes)
    $secret = [Convert]::ToBase64String($bytes)
    
    $env:JWT_SECRET = $secret
    Write-Host "JWT_SECRET configurado temporalmente para esta sesión" -ForegroundColor Green
    Write-Host "Para hacerlo permanente, ejecuta:" -ForegroundColor Cyan
    Write-Host "  `$env:JWT_SECRET = `"$secret`"" -ForegroundColor White
    Write-Host ""
}

# Agregar Maven al PATH si esta instalado en la ubicacion conocida
if (Test-Path "C:\apache-maven-3.9.5\bin\mvn.cmd") {
    $env:Path += ";C:\apache-maven-3.9.5\bin"
    Write-Host "Maven agregado al PATH" -ForegroundColor Green
}

# Verificar si Maven esta disponible
$mvnPath = Get-Command mvn -ErrorAction SilentlyContinue

if ($mvnPath) {
    Write-Host "Maven encontrado, ejecutando..." -ForegroundColor Green
    Write-Host "Puerto: 8080" -ForegroundColor Cyan
    Write-Host "URL: http://localhost:8080" -ForegroundColor Cyan
    Write-Host ""
    mvn spring-boot:run
} else {
    Write-Host "Maven no esta instalado o no esta en el PATH" -ForegroundColor Red
    Write-Host ""
    Write-Host "Opciones:" -ForegroundColor Yellow
    Write-Host "1. Instalar Maven y agregarlo al PATH"
    Write-Host "2. Usar un IDE como NetBeans o IntelliJ IDEA"
    Write-Host "3. Ejecutar desde el IDE directamente"
    Write-Host ""
    Write-Host "Para instalar Maven:" -ForegroundColor Cyan
    Write-Host "  1. Descarga desde: https://maven.apache.org/download.cgi"
    Write-Host "  2. Extrae en C:\apache-maven"
    Write-Host "  3. Agrega C:\apache-maven\bin al PATH del sistema"
    Write-Host ""
    Write-Host "O ejecuta desde NetBeans: Click derecho en el proyecto -> Run" -ForegroundColor Yellow
}
