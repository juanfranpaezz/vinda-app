$ErrorActionPreference = "Stop"
$projectRoot = "c:\Users\pezfr\OneDrive\Escritorio\VINDA"
$frontendDir = Join-Path $projectRoot "frontend"
$logsDir     = Join-Path $projectRoot "logs"
$frontendLog = Join-Path $logsDir "frontend.log"
$frontendPid = Join-Path $logsDir "frontend.pid"

New-Item -ItemType Directory -Force -Path $logsDir | Out-Null
if (Test-Path $frontendLog) { Remove-Item $frontendLog -Force }

$proc = Start-Process -FilePath "cmd.exe" `
  -ArgumentList @("/c","npm","run","dev") `
  -WorkingDirectory $frontendDir `
  -RedirectStandardOutput $frontendLog `
  -RedirectStandardError (Join-Path $logsDir "frontend.err") `
  -WindowStyle Hidden `
  -PassThru

$proc.Id | Out-File -FilePath $frontendPid -Encoding ascii -NoNewline
Write-Output ("Frontend PID=" + $proc.Id)
Write-Output ("Log=" + $frontendLog)
