$mysql = "C:\Program Files\MySQL\MySQL Server 9.0\bin\mysql.exe"
$env:MYSQL_PWD = "root1234"

Write-Output "=== Verificando conexión ==="
& $mysql -h localhost -P 3306 -u root -e "SELECT VERSION();"
if ($LASTEXITCODE -ne 0) {
  Write-Output "ERROR: no se pudo conectar a MySQL local"
  exit 1
}

Write-Output ""
Write-Output "=== Tablas antes del drop ==="
& $mysql -h localhost -P 3306 -u root -sN -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='vinda_db';"

Write-Output ""
Write-Output "=== Drop + create vinda_db ==="
$sql = @"
SET FOREIGN_KEY_CHECKS = 0;
DROP DATABASE IF EXISTS vinda_db;
CREATE DATABASE vinda_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
SET FOREIGN_KEY_CHECKS = 1;
"@

& $mysql -h localhost -P 3306 -u root -e $sql
if ($LASTEXITCODE -ne 0) {
  Write-Output "ERROR: drop/create fallo"
  exit 1
}

Write-Output ""
Write-Output "=== Tablas después del drop ==="
& $mysql -h localhost -P 3306 -u root -sN -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='vinda_db';"

Write-Output ""
Write-Output "OK: vinda_db dropeada y recreada vacía"
$env:MYSQL_PWD = $null
