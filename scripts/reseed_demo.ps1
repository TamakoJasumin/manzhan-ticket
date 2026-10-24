#requires -Version 5.1
<#
.SYNOPSIS
  Rebuild the local demo dataset (Oct-Nov 2026, ~10k users) for the manzhan ticket system.

.DESCRIPTION
  1. Backup the current manzhan_ticket database to .verify-tmp\
  2. Generate + import the dataset (scripts/gen_demo_dataset.py --reset --apply),
     which also runs the 42 consistency checks and exits non-zero on failure
  3. Flush Redis stock / user-summary caches

  Everything is reproducible: same --seed + same --anchor => same data.
  See docs/tests/DEMO-DATASET.md for the dataset manual.

.EXAMPLE
  powershell -File scripts/reseed_demo.ps1

.EXAMPLE
  powershell -File scripts/reseed_demo.ps1 -Scale 1000 -SkipBackup

.NOTES
  Local DB is MariaDB on 127.0.0.1:3306, root/root, database manzhan_ticket.
  --reset wipes business tables but keeps admin/operator/verifier, the two real
  WeChat accounts, dicts, menus, roles, sensitive words and the file ledger.
#>
param(
    [int]$Scale = 10000,
    [string]$Anchor = '',
    [switch]$SkipBackup,
    [switch]$SkipRedis
)

$ErrorActionPreference = 'Stop'
$Repo = Split-Path -Parent $PSScriptRoot
Set-Location $Repo

function Find-Exe([string]$Pattern) {
    $hit = Get-ChildItem $Pattern -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1
    if ($hit) { return $hit.FullName }
    return $null
}

$Python = 'C:\Users\Admin\.workbuddy\binaries\python\envs\default\Scripts\python.exe'
if (-not (Test-Path $Python)) {
    $cmd = Get-Command python -ErrorAction SilentlyContinue
    if (-not $cmd) { throw 'python not found' }
    $Python = $cmd.Source
}

$Dump = Find-Exe 'C:\Program Files\MariaDB *\bin\mariadb-dump.exe'
if (-not $Dump) { $Dump = Find-Exe 'C:\Program Files\MySQL\*\bin\mysqldump.exe' }
$Redis = Find-Exe 'C:\Program Files\Redis\redis-cli.exe'

Write-Host ' '
Write-Host '=== manzhan demo dataset rebuild ===' -ForegroundColor Cyan
Write-Host "  scale  : $Scale"
if ($Anchor) { Write-Host "  anchor : $Anchor" } else { Write-Host '  anchor : today' }
Write-Host ' '

# ---------------------------------------------------------------- 1. backup
if ($SkipBackup) {
    Write-Host '[1/3] backup skipped'
} elseif (-not $Dump) {
    Write-Warning 'mariadb-dump not found, skipping backup'
} else {
    New-Item -ItemType Directory -Force -Path '.verify-tmp' | Out-Null
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
    $out = ".verify-tmp\backup-before-reseed-$stamp.sql"
    Write-Host "[1/3] backup -> $out"
    # 用 --result-file 让 mariadb-dump 自己写文件：PowerShell 的 > / Out-File
    # 在 5.1 下会写成 UTF-16 或带 BOM 的 UTF-8，回滚导入会报语法错。
    $dumpArgs = @(
        '--host=127.0.0.1', '--port=3306', '--user=root', '--password=root',
        '--skip-ssl', '--protocol=TCP', '--default-character-set=utf8mb4',
        '--single-transaction', '--routines', '--events',
        "--result-file=$out", 'manzhan_ticket'
    )
    & $Dump @dumpArgs
    if ($LASTEXITCODE -ne 0) { throw "backup failed with exit code $LASTEXITCODE" }
    Write-Host ('       {0:N1} MB' -f ((Get-Item $out).Length / 1MB))
}

# ------------------------------------------- 2. generate + import + self-check
Write-Host '[2/3] generating + importing (takes about 1 minute at scale 10000) ...'
$genArgs = @('scripts/gen_demo_dataset.py', '--reset', '--scale', $Scale, '--apply')
if ($Anchor) { $genArgs += @('--anchor', $Anchor) }
& $Python @genArgs
if ($LASTEXITCODE -ne 0) {
    Write-Warning '=== FAILED: generator or consistency checks reported errors (see above) ==='
    exit 1
}

# ----------------------------------------------------------------- 3. redis
if ($SkipRedis) {
    Write-Host '[3/3] redis flush skipped'
} elseif (-not $Redis) {
    Write-Warning 'redis-cli not found, skipping cache flush'
} else {
    Write-Host '[3/3] flushing redis caches'
    foreach ($pattern in @('biz:stock:ticket_type:*', 'c:cache:order:summary:*',
                           'c:cache:ticket:summary:*', 'biz:report:*')) {
        $keys = & $Redis --scan --pattern $pattern 2>$null
        if ($keys) {
            $keys | ForEach-Object { & $Redis del $_ | Out-Null }
            Write-Host ('       {0} -> {1} keys' -f $pattern, @($keys).Count)
        } else {
            Write-Host ('       {0} -> 0 keys' -f $pattern)
        }
    }
}

Write-Host ' '
Write-Host '=== DONE: dataset rebuilt, all checks passed ===' -ForegroundColor Green
Write-Host 'Next:'
Write-Host '  seed-me : python scripts/gen_demo_dataset.py --seed-me <nickname>'
Write-Host '  manual  : docs/tests/DEMO-DATASET.md'
