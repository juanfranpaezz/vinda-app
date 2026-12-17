Write-Output "=== Puertos 8080 / 3000 / 3306 ==="
Get-NetTCPConnection -State Listen | Where-Object { $_.LocalPort -in 8080,3000,3306 } | Select-Object LocalPort,OwningProcess | Format-Table -AutoSize

Write-Output ""
Write-Output "=== Procesos Java ==="
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | ForEach-Object {
  Write-Output ("PID=" + $_.ProcessId)
  Write-Output ("CMD=" + $_.CommandLine.Substring(0, [Math]::Min(200, $_.CommandLine.Length)))
  Write-Output "---"
}

Write-Output ""
Write-Output "=== Procesos Node ==="
Get-CimInstance Win32_Process -Filter "Name='node.exe'" | ForEach-Object {
  Write-Output ("PID=" + $_.ProcessId)
  Write-Output ("CMD=" + $_.CommandLine.Substring(0, [Math]::Min(200, $_.CommandLine.Length)))
  Write-Output "---"
}
