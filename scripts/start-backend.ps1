$ErrorActionPreference = "Stop"
$projectRoot = "c:\Users\pezfr\OneDrive\Escritorio\VINDA"
$backendDir  = Join-Path $projectRoot "backend"
$logsDir     = Join-Path $projectRoot "logs"
$backendLog  = Join-Path $logsDir "backend.log"
$backendErr  = Join-Path $logsDir "backend.err"
$backendPidFile = Join-Path $logsDir "backend.pid"

New-Item -ItemType Directory -Force -Path $logsDir | Out-Null

$apiKey = [Environment]::GetEnvironmentVariable('ANTHROPIC_API_KEY','User')
if ([string]::IsNullOrEmpty($apiKey)) {
  Write-Output "ERROR: ANTHROPIC_API_KEY no esta en User env"
  exit 1
}
Write-Output ("Clave OK (length=" + $apiKey.Length + ")")

# Limpiar logs previos
if (Test-Path $backendLog) { Remove-Item $backendLog -Force }
if (Test-Path $backendErr) { Remove-Item $backendErr -Force }

# Env vars que start-local.sh setea — heredadas por el proceso hijo
$env:SPRING_DATASOURCE_USERNAME = "root"
$env:SPRING_DATASOURCE_PASSWORD = "root1234"
$env:SPRING_DATASOURCE_URL      = "jdbc:mysql://localhost:3306/vinda_db?createDatabaseIfNotExist=true&useSSL=false&serverTimezone=America/Argentina/Buenos_Aires&allowPublicKeyRetrieval=true&characterEncoding=UTF-8&useUnicode=true"
$env:ANTHROPIC_API_KEY          = $apiKey

# JVM args: heap + flag explicito de la clave (mismo patron que sesion anterior PID 2656)
# IMPORTANTE: jvmArguments tiene que ser UN solo string para Maven (split por espacios = error "Unknown lifecycle phase")
# Usamos cmd /c con comillas dobles que protegen el string entero
$jvmArgs = "-Xms256m -Xmx512m -Danthropic.api.key=$apiKey"

# Comando completo como STRING que cmd interpreta una sola vez
$cmdLine = "mvn -f `"$backendDir\pom.xml`" spring-boot:run -Dspring-boot.run.profiles=dev `"-Dspring-boot.run.jvmArguments=$jvmArgs`""

Write-Output "Lanzando mvn (jvmArguments protegido con comillas)..."

$proc = Start-Process -FilePath "cmd.exe" `
  -ArgumentList @("/c", $cmdLine) `
  -WorkingDirectory $backendDir `
  -RedirectStandardOutput $backendLog `
  -RedirectStandardError $backendErr `
  -WindowStyle Hidden `
  -PassThru

$proc.Id | Out-File -FilePath $backendPidFile -Encoding ascii -NoNewline
Write-Output ("Backend wrapper PID=" + $proc.Id)
Write-Output ("Log=" + $backendLog)
