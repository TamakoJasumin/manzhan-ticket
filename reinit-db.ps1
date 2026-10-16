# =====================================================================
# Rebuild manzhan_ticket database from the single initialization file
#   manzhan-common/src/main/resources/db/migration/V1__baseline.sql
#
# 2026-10-15: 项目再次收敛为**唯一 SQL 初始化文件**。压缩后新增的
#   V2__volunteer / V3__file_object / V4__dict_seed /
#   V5__dict_seed_volunteer / V6__widen_qr_token / V7__perf_indexes /
#   V8__refund_ticket_ids 已全部按原执行顺序并入 V1__baseline.sql
#   （43 张表 = 原 40 张 + 志愿者 2 张 + 文件台账 1 张）。
#   更早的历史：2026-10-13 收敛时删除 docs/schema.sql 与
#   V14__c_demo_seed_banner / V15__c_demo_seed_cover / V16__normalize_image_url。
#
# 为什么仍然需要本脚本:
#   V1__baseline.sql 是 Flyway 迁移脚本，已按约定剥离 DB 级语句
#   (CREATE DATABASE / USE / SET NAMES / SET FOREIGN_KEY_CHECKS)，
#   因此本脚本负责 DROP -> CREATE DATABASE -> 指定库执行 V1。
#
# Flyway 不会重复建表:
#   重建后库非空且无 flyway 历史 -> baseline-on-migrate=true +
#   baseline-version=1 自动记为「V1 已应用」并跳过。
#   重建后请重启 AdminApplication。
#
# Password via env var DB_REINIT_PASSWORD (or interactive); never on cmdline/file.
# =====================================================================

$ErrorActionPreference = 'Stop'

$DbName    = 'manzhan_ticket'
$BaselineSql = Join-Path $PSScriptRoot `
    'manzhan-common\src\main\resources\db\migration\V1__baseline.sql'

# Auto-locate the MariaDB client (path moved 11.8 -> 12.1 across installs).
$Mariadb = (Get-ChildItem 'C:\Program Files\MariaDB *\bin\mariadb.exe' -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending | Select-Object -First 1).FullName
if (-not $Mariadb) { $Mariadb = (Get-Command mariadb -ErrorAction SilentlyContinue).Source }

if (-not $Mariadb)             { throw "MariaDB client not found (expected under 'C:\Program Files\MariaDB *\bin\mariadb.exe')" }
if (-not (Test-Path $BaselineSql)) { throw "V1__baseline.sql not found: $BaselineSql" }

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

    Write-Host '[1/5] Test connection ...'
    & $Mariadb @common -N -B -e "SELECT VERSION()"
    if ($LASTEXITCODE -ne 0) { throw "Connection failed, check password/service" }

    Write-Host "[2/5] DROP DATABASE $DbName ..."
    & $Mariadb @common -e "DROP DATABASE IF EXISTS $DbName"
    if ($LASTEXITCODE -ne 0) { throw "DROP failed" }

    # V1 is a Flyway script and carries no CREATE DATABASE / USE, so create the
    # schema here with the same charset the baseline declares.
    Write-Host "[3/5] CREATE DATABASE $DbName (utf8mb4) ..."
    & $Mariadb @common -e "CREATE DATABASE $DbName DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
    if ($LASTEXITCODE -ne 0) { throw "CREATE DATABASE failed" }

    Write-Host '[4/5] Run V1__baseline.sql ...'
    $srcPath = ($BaselineSql -replace '\\','/')
    & $Mariadb @common "--default-character-set=utf8mb4" $DbName -e "source $srcPath"
    if ($LASTEXITCODE -ne 0) { throw "V1__baseline.sql execution failed" }

    Write-Host '[5/5] Verify ...'
    $tbl  = & $Mariadb @common -N -B -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DbName'"
    $fwy  = & $Mariadb @common -N -B -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DbName' AND table_name='flyway_schema_history'"
    $ban  = & $Mariadb @common -N -B -e "SELECT COUNT(*) FROM $DbName.banner WHERE id BETWEEN 9006000000000000001 AND 9006000000000000004"
    Write-Host "  table count = $tbl (expect 43)"
    Write-Host "  flyway_schema_history exists = $fwy (expect 0; Flyway will baseline on next start)"
    Write-Host "  demo banner rows = $ban (expect 4; folded-in V14 section)"

    Write-Host ''
    Write-Host 'Rebuild done. Restart AdminApplication now.'
}
finally {
    Remove-Item $defaults -Force -ErrorAction SilentlyContinue
    $plain = $null
}