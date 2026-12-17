$mysql = 'C:\Program Files\MySQL\MySQL Server 9.0\bin\mysql.exe'
$result = & $mysql -u root -proot1234 vinda_db -e 'SHOW TABLES;' 2>&1
$tables = $result | Where-Object { $_ -notmatch 'Warning' -and $_ -notmatch 'Tables_in_' }
$count = ($tables | Measure-Object).Count
Write-Host "Tables in vinda_db: $count"
if ($count -gt 0 -and $count -le 20) {
  Write-Host "---"
  $tables | ForEach-Object { Write-Host $_ }
}
