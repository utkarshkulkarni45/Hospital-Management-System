# Creates the hms schema and a least-privilege app user on a local MySQL 8 server,
# then writes .env next to pom.xml (git-ignored) so the app and CI-less local runs
# can use prod config.
#
# Works from any directory, in cmd or PowerShell - the path is absolute:
#   powershell -NoProfile -ExecutionPolicy Bypass -File "D:\Java Projects\Hospital Management System\scripts\mysql-provision.ps1"
#
# The admin password is typed into a hidden prompt: it never appears on screen, in
# this chat, in a file, or in shell history. The script touches hms.* only - it
# creates the schema, the app user and its grants, and if an hms user already
# exists it resets that user's password to the generated one. No other database,
# user or grant is read or changed.

$ErrorActionPreference = 'Stop'

# .env belongs next to the project, not in whatever directory the shell happened to be in.
$repoRoot = Split-Path -Parent $PSScriptRoot
if (-not (Test-Path (Join-Path $repoRoot 'pom.xml'))) {
    throw "Expected pom.xml in $repoRoot, so this is not the project root. Refusing to write credentials elsewhere."
}
$envFile = Join-Path $repoRoot '.env'
$runCmd = Join-Path $repoRoot 'scripts\run-mysql.cmd'

$mysqlClient = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
if (-not (Test-Path $mysqlClient)) {
    $mysqlClient = (Get-Command mysql -ErrorAction SilentlyContinue).Source
    if (-not $mysqlClient) { throw 'mysql.exe not found. Install the MySQL 8 client or fix the path at the top of this script.' }
}

$adminUser = Read-Host 'MySQL admin user [root]'
if ([string]::IsNullOrWhiteSpace($adminUser)) { $adminUser = 'root' }
$adminPass = Read-Host "Password for $adminUser" -AsSecureString

$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($adminPass)
$adminPlain = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)

function New-Secret {
    param([int]$MinLength = 32)
    do {
        $value = [Convert]::ToBase64String([byte[]] (1..64 | ForEach-Object { Get-Random -Maximum 256 }))
        $value = $value -replace '[^A-Za-z0-9]', ''
    } while ($value.Length -lt $MinLength)
    return $value
}

$schema = 'hms'
$appUser = 'hms'
$appPass = New-Secret -MinLength 24
$jwtSecret = New-Secret -MinLength 40

$sql = @"
CREATE DATABASE IF NOT EXISTS $schema CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS '$appUser'@'localhost' IDENTIFIED BY '$appPass';
CREATE USER IF NOT EXISTS '$appUser'@'127.0.0.1' IDENTIFIED BY '$appPass';
ALTER USER '$appUser'@'localhost' IDENTIFIED BY '$appPass';
ALTER USER '$appUser'@'127.0.0.1' IDENTIFIED BY '$appPass';
GRANT ALL PRIVILEGES ON $schema.* TO '$appUser'@'localhost';
GRANT ALL PRIVILEGES ON $schema.* TO '$appUser'@'127.0.0.1';
FLUSH PRIVILEGES;
"@

$env:MYSQL_PWD = $adminPlain
try {
    Write-Host 'Creating schema and app user...'
    & $mysqlClient --host=127.0.0.1 --port=3306 --user=$adminUser --execute=$sql
    if ($LASTEXITCODE -ne 0) { throw "mysql exited with code $LASTEXITCODE (1045 means the password was wrong)" }

    Write-Host 'Checking the new account can connect...'
    $env:MYSQL_PWD = $appPass
    & $mysqlClient --host=127.0.0.1 --port=3306 --user=$appUser --database=$schema --execute='select 1 as app_user_can_connect;'
    if ($LASTEXITCODE -ne 0) { throw "the hms account cannot reach the schema (exit $LASTEXITCODE)" }
}
finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
}

@"
# Written by scripts/mysql-provision.ps1. Git-ignored: never commit this file.
DB_URL=jdbc:mysql://localhost:3306/$schema
DB_USERNAME=$appUser
DB_PASSWORD=$appPass
JWT_SECRET=$jwtSecret
APP_ZONE_ID=Asia/Kolkata
PORT=8080
"@ | Set-Content -Path $envFile -Encoding ascii

Write-Host ''
Write-Host "Done. Schema '$schema' and user '$appUser' ready; credentials written to $envFile."
Write-Host "JWT_SECRET is $($jwtSecret.Length) characters (HS256 needs at least 32)."
Write-Host "To start the app on MySQL:  `"$runCmd`""
