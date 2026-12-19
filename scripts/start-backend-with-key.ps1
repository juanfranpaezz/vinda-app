# Lanza backend con ANTHROPIC_API_KEY del registro de Windows
# NO loguea el contenido de la clave, solo su largo
$ErrorActionPreference = 'Stop'

$key = [Environment]::GetEnvironmentVariable('ANTHROPIC_API_KEY', 'User')
if (-not $key) {
  Write-Host "ERROR: ANTHROPIC_API_KEY no encontrada en User env"
  exit 1
}
Write-Host "ANTHROPIC_API_KEY length: $($key.Length)"

# Confirmar puerto 8080 libre
$busy = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($busy) {
  Write-Host "ERROR: puerto 8080 ocupado por PID $($busy.OwningProcess). Abortar."
  exit 1
}
Write-Host "Puerto 8080: libre"

# Confirmar logs dir
$logDir = Join-Path (Split-Path -Parent $PSScriptRoot) "logs"
if (-not (Test-Path $logDir)) {
  New-Item -ItemType Directory -Path $logDir | Out-Null
}
$logFile = "$logDir\backend.log"

# Mover log viejo si existe
if (Test-Path $logFile) {
  $stamp = Get-Date -Format "yyyyMMdd-HHmmss"
  Move-Item -Path $logFile -Destination "$logDir\backend-$stamp.log" -Force
  Write-Host "Log anterior renombrado: backend-$stamp.log"
}

# Lanzar mvn spring-boot:run en backend dir, con la clave inyectada como -D
$backendDir = Join-Path (Split-Path -Parent $PSScriptRoot) "backend"
$jvmArgs = "-Xms256m -Xmx512m -Danthropic.api.key=$key"
$mvnCmd = "mvn spring-boot:run -Dspring-boot.run.profiles=dev `"-Dspring-boot.run.jvmArguments=$jvmArgs`""

Write-Host "Lanzando backend en $backendDir..."
Write-Host "Log: $logFile"

# Start-Process con redireccion a archivo
$proc = Start-Process -FilePath "cmd.exe" `
  -ArgumentList "/c", $mvnCmd `
  -WorkingDirectory $backendDir `
  -RedirectStandardOutput $logFile `
  -RedirectStandardError "$logDir\backend-err.log" `
  -PassThru `
  -WindowStyle Hidden

Start-Sleep -Seconds 2
Write-Host "Backend lanzado. PID cmd wrapper: $($proc.Id)"
Write-Host "Iniciar tail: Get-Content '$logFile' -Wait -Tail 30"
