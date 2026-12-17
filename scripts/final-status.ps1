Write-Output "=== Procesos activos ==="
Get-Process -Name "java","node","cmd" -ErrorAction SilentlyContinue | Where-Object {
  $_.Id -ne 26296
} | Select-Object Id,ProcessName,@{N='RAM_MB';E={[math]::Round($_.WorkingSet64/1MB,0)}} | Format-Table -AutoSize

Write-Output "=== Puertos en uso ==="
Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object {
  $_.LocalPort -in 8080,3000,3306
} | Select-Object LocalPort,OwningProcess | Format-Table -AutoSize

Write-Output "=== Tablas en vinda_db ==="
$mysql = "C:\Program Files\MySQL\MySQL Server 9.0\bin\mysql.exe"
$env:MYSQL_PWD = "root1234"
& $mysql -h localhost -P 3306 -u root -sN -e "SELECT COUNT(*) AS tablas FROM information_schema.tables WHERE table_schema='vinda_db';"
$env:MYSQL_PWD = $null
