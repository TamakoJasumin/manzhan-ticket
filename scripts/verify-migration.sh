#!/usr/bin/env bash
# =====================================================================
# 迁移校验库：建一个空库，把 V1 + 全部增量迁移灌进去
# ---------------------------------------------------------------------
# 用途有两个：
#   1. 验证新迁移能干净执行（不用碰开发库，也不用等 api-admin 重启）；
#   2. 给 manzhan-api-admin 的领域测试提供隔离库
#      （FieldEventServiceTest 通过 spring.datasource.url 指过来，并关掉 Flyway）。
#
# ⚠️ 为什么不是「直接在开发库上手动执行迁移」：
#    手动执行不会写 flyway_schema_history，下次 api-admin 启动时 Flyway 会再跑一遍
#    V2，撞上「表已存在」直接启动失败；而手工伪造 history 行又要算对 checksum，
#    比重新灌库风险大得多。
#
# 用法：
#   bash scripts/verify-migration.sh            # 默认库名 manzhan_ticket_verify
#   DB=xxx bash scripts/verify-migration.sh
# =====================================================================
set -euo pipefail

MARIADB="${MARIADB:-C:/Program Files/MariaDB 12.1/bin/mariadb.exe}"
DB="${DB:-manzhan_ticket_verify}"
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_USER="${DB_USER:-root}"
DB_PWD="${DB_PWD:-root}"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MIG_DIR="$ROOT/manzhan-common/src/main/resources/db/migration"

run_sql() {
  "$MARIADB" -h"$DB_HOST" -P"$DB_PORT" -u"$DB_USER" -p"$DB_PWD" \
    --skip-ssl --protocol=TCP --default-character-set=utf8mb4 "$@"
}

echo "==> 重建库 $DB"
run_sql -e "DROP DATABASE IF EXISTS \`$DB\`;
            CREATE DATABASE \`$DB\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"

# 按文件名排序执行（V1__ / V2__ / …），与 Flyway 的版本序一致
for f in $(ls "$MIG_DIR"/*.sql | sort); do
  echo "==> 执行 $(basename "$f")"
  run_sql -D "$DB" < "$f"
done

echo "==> 校验"
run_sql -N -B -D "$DB" -e "
  SELECT 'tables', COUNT(*) FROM information_schema.tables
   WHERE table_schema = '$DB' AND table_name IN ('field_area','field_event','field_event_log');
  SELECT 'perm_buttons', COUNT(*) FROM admin_menu WHERE perm_code LIKE 'adm:field:%';
  SELECT 'max_menu_id', MAX(id) FROM admin_menu;"

echo "==> 完成：$DB"
