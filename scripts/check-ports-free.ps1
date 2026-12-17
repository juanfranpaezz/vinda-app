$ports = Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $_.LocalPort -eq 8080 -or $_.LocalPort -eq 3000 }
if ($ports) {
  Write-Output "OCUPADO:"
  $ports | Format-Table LocalPort,OwningProcess
} else {
  Write-Output "OK: puertos 8080 y 3000 libres"
}
