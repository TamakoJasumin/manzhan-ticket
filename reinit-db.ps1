# =====================================================================
# Rebuild manzhan_ticket database using docs/schema.sql as the source.
# Flyway V1 failed halfway -> leftover half schema + success=0 history row.
# schema.sql is CREATE ... IF NOT EXISTS, it cannot clear leftovers,
# so we DROP DATABASE first, then rebuild.
# Password via env var DB_REINIT_PASSWORD (or interactive); never on cmdline/file.
# After success, restart AdminApplication: non-empty DB + no flyway history
# => baseline-on-migrate=true, baseline-version=1 auto-baselines V1 and skips it.
# =====================================================================

$ErrorActionPreference = 'Stop'

$Mariadb   = 'C:\Program Files\MariaDB 11.8\bin\mariadb.exe'
$DbName    = 'manzhan_ticket'
$SchemaSql = Join-Path $PSScriptRoot 'docs\schema.sql'

if (-not (Test-Path $Mariadb))   { throw "MariaDB client not found: $Mariadb" }
if (-not (Test-Path $SchemaSql)) { throw "schema.sql not found: $SchemaSql" }

if ($env:DB_REINIT_PASSWORD) {
    $plain = $env:DB_REINIT_PASSWORD
} else {
    $secure = Read-Host 'Enter MariaDB root password' -AsSecureString
    $BSTR   = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    $plain  = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($BSTR)
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($BSTR)
}

$defaults = Join-Path $env:TEMP ("manzhan_db_" + [guid]::NewGuid().ToString('N') + ".cnf")
@"
[client]
user=root
password=$plain
"@ | Set-Content -Path $defaults -Encoding ASCII

try {
    $common = @("--defaults-extra-file=$defaults", "--host=127.0.0.1", "--port=3306", "--skip-ssl", "--protocol=TCP")

    Write-Host '[1/4] Test connection ...'
    & $Mariadb @common -N -B -e "SELECT VERSION()"
    if ($LASTEXITCODE -ne 0) { throw "Connection failed, check password/service" }

    Write-Host "[2/4] DROP DATABASE $DbName ..."
    & $Mariadb @common -e "DROP DATABASE IF EXISTS $DbName"
    if ($LASTEXITCODE -ne 0) { throw "DROP failed" }

    Write-Host '[3/4] Run docs/schema.sql ...'
    $srcPath = ($SchemaSql -replace '\\','/')
    & $Mariadb @common "--default-character-set=utf8mb4" -e "source $srcPath"
    if ($LASTEXITCODE -ne 0) { throw "schema.sql execution failed" }

    Write-Host '[4/4] Verify ...'
    $tbl = & $Mariadb @common -N -B -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DbName'"
    $fwy = & $Mariadb @common -N -B -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DbName' AND table_name='flyway_schema_history'"
    Write-Host "  table count = $tbl (expect 40)"
    Write-Host "  flyway_schema_history exists = $fwy (expect 0; Flyway will baseline on next start)"

    Write-Host ''
    Write-Host 'Rebuild done. Restart AdminApplication now.'
}
finally {
    Remove-Item $defaults -Force -ErrorAction SilentlyContinue
    $plain = $null
}
