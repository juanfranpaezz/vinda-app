Stop-Process -Id 16892 -Force -ErrorAction SilentlyContinue
$javas = Get-Process -Name "java","mvn" -ErrorAction SilentlyContinue | Where-Object { $_.Id -ne 26296 }
foreach ($p in $javas) {
  Write-Output ("Matando " + $p.ProcessName + " PID " + $p.Id)
  Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue
}
Start-Sleep -Seconds 2
$still = Get-Process -Name "java","mvn" -ErrorAction SilentlyContinue | Where-Object { $_.Id -ne 26296 }
if ($still) {
  Write-Output "Aun vivos:"
  $still | Format-Table Id,ProcessName
} else {
  Write-Output "Backend totalmente limpio"
}
