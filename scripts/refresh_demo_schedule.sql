-- =====================================================================
-- 演示数据档期刷新（以执行当天为锚点，可重复执行）
-- ---------------------------------------------------------------------
-- 解决什么问题
--   V1__baseline.sql 里的种子活动/场次/票种写死了 2026-10~12 的绝对日期，
--   时间一过就会出现「活动 status 仍 ON_SALE 但 end_time 已过、票种 onSale=false」，
--   首页看得到却买不了（下单报 41004）。local 档 manzhan.job.enabled=false，
--   EventFinishJob 不会自动把过期活动置 FINISHED，演示数据会一直烂下去。
--
-- 为什么写独立 SQL 而不改 V1__baseline.sql
--   Flyway 会校验已应用迁移的 checksum；改动 V1 会让所有已有库启动即失败。
--   本脚本只改「演示数据的时间与状态」，属于建库后的数据准备步骤，不碰 DDL。
--
-- 幂等性
--   全部以 CURDATE() 重算绝对日期；场次按「相对本活动首日的天数偏移」重算，
--   每次执行结果一致，可随时重跑（换季、演示前刷新一次即可）。
--
-- 边界（刻意不做什么）
--   · 只 UPDATE event / event_session / ticket_type 三张表；
--   · 不改 order / ticket / payment_record 等交易流水，避免篡改历史交易时间；
--   · 不改 DDL、不改种子行数量、不改库存数量。
--
-- 执行方式（本机）
--   mysql -h127.0.0.1 -uroot -proot --default-character-set=utf8mb4 \
--         manzhan_ticket < scripts/refresh_demo_schedule.sql
-- 生产/联调环境请换成对应账号与库名；正式运营数据不要执行本脚本。
-- =====================================================================

SET @T = CURDATE();
SET @PUB = DATE_ADD(DATE_ADD(@T, INTERVAL -14 DAY), INTERVAL 9 HOUR);

-- ---------------------------------------------------------------------
-- 1) 活动：全部平移到最近半个月（T-14 ~ T+13），状态与时间自洽
--    ON_SALE 的 end_time 一律在未来；已结束的一律 FINISHED / OFF_SHELF
-- ---------------------------------------------------------------------
UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL -2 DAY),  INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL  1 DAY),  INTERVAL 18 HOUR),
                 publish_time = @PUB, status = 'ON_SALE'
WHERE id = 3003000000000000001;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL -6 DAY),  INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL -5 DAY),  INTERVAL 18 HOUR),
                 publish_time = @PUB, status = 'FINISHED'
WHERE id = 3003000000000000002;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL  1 DAY),  INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL  2 DAY),  INTERVAL 18 HOUR),
                 publish_time = @PUB, status = 'ON_SALE'
WHERE id = 3003000000000000003;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL  7 DAY),  INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL  8 DAY),  INTERVAL 18 HOUR),
                 publish_time = @PUB, status = 'ON_SALE'
WHERE id = 3003000000000000004;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL -12 DAY), INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL -11 DAY), INTERVAL 18 HOUR),
                 publish_time = @PUB, status = 'FINISHED'
WHERE id = 3003000000000000005;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL -14 DAY), INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL -12 DAY), INTERVAL 18 HOUR),
                 publish_time = @PUB, status = 'FINISHED'
WHERE id = 3003000000000000006;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL -9 DAY),  INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL -8 DAY),  INTERVAL 18 HOUR),
                 publish_time = @PUB, status = 'FINISHED'
WHERE id = 3003000000000000007;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL 12 DAY), INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL 13 DAY), INTERVAL 18 HOUR),
                 publish_time = NULL, status = 'PENDING_REVIEW'
WHERE id = 3003000000000000008;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL  3 DAY),  INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL  4 DAY),  INTERVAL 18 HOUR),
                 publish_time = NULL, status = 'DRAFT'
WHERE id = 3003000000000000009;

UPDATE event SET start_time = DATE_ADD(DATE_ADD(@T, INTERVAL -7 DAY),  INTERVAL 9 HOUR),
                 end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL -6 DAY),  INTERVAL 18 HOUR),
                 publish_time = @PUB, status = 'OFF_SHELF'
WHERE id = 3003000000000000010;

-- ---------------------------------------------------------------------
-- 2) 场次：先冻结「相对首日的天偏移 + 原始时分」，再按活动新档期重算
--    session_date / start_time / end_time / checkin_start_time / checkin_end_time
--    status（ENABLED / DISABLED）保持不变
-- ---------------------------------------------------------------------
DROP TEMPORARY TABLE IF EXISTS _demo_session_offset;
CREATE TEMPORARY TABLE _demo_session_offset AS
SELECT s.id,
       DATEDIFF(s.session_date, b.base_date) AS day_offset,
       TIME(s.start_time)          AS st,
       TIME(s.end_time)            AS et,
       TIME(s.checkin_start_time)  AS cs,
       TIME(s.checkin_end_time)   AS ce
FROM event_session s
JOIN (SELECT event_id, MIN(session_date) AS base_date
      FROM event_session GROUP BY event_id) b ON b.event_id = s.event_id;

UPDATE event_session s
JOIN _demo_session_offset o ON o.id = s.id
JOIN event e ON e.id = s.event_id
SET s.session_date        = DATE_ADD(DATE(e.start_time), INTERVAL o.day_offset DAY),
    s.start_time          = TIMESTAMP(DATE_ADD(DATE(e.start_time), INTERVAL o.day_offset DAY), o.st),
    s.end_time             = TIMESTAMP(DATE_ADD(DATE(e.start_time), INTERVAL o.day_offset DAY), o.et),
    s.checkin_start_time  = TIMESTAMP(DATE_ADD(DATE(e.start_time), INTERVAL o.day_offset DAY), o.cs),
    s.checkin_end_time    = TIMESTAMP(DATE_ADD(DATE(e.start_time), INTERVAL o.day_offset DAY), o.ce);

DROP TEMPORARY TABLE _demo_session_offset;

-- ---------------------------------------------------------------------
-- 3) 票种：销售窗口跟随活动，保留「待开售 / 售罄 / 已停售」三类演示态
-- ---------------------------------------------------------------------
UPDATE ticket_type t JOIN event e ON e.id = t.event_id
SET t.sale_start_time = @PUB,
    t.sale_end_time   = e.end_time
WHERE t.id NOT IN (3005000000000000010, 3005000000000000019, 3005000000000000020);

-- 看台加座票：刻意仍未开售（活动 3 第二天才开卖）
UPDATE ticket_type SET
  sale_start_time = DATE_ADD(DATE_ADD(@T, INTERVAL 2 DAY), INTERVAL 10 HOUR),
  sale_end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL 2 DAY), INTERVAL 18 HOUR)
WHERE id = 3005000000000000010;

-- 待审活动的预售票档：开售日跟随活动 8 的档期
UPDATE ticket_type SET
  sale_start_time = DATE_ADD(DATE_ADD(@T, INTERVAL 10 DAY), INTERVAL 9 HOUR),
  sale_end_time   = DATE_ADD(DATE_ADD(@T, INTERVAL 13 DAY), INTERVAL 18 HOUR)
WHERE id IN (3005000000000000019, 3005000000000000020);

-- 已结束活动（2）的两个票种不再挂 ON_SHELF
UPDATE ticket_type SET status = 'OFF_SHELF'
WHERE id IN (3005000000000000005, 3005000000000000006);

-- ---------------------------------------------------------------------
-- 4) 执行后自检输出：全部 10 个活动应落在最近半个月且状态自洽
-- ---------------------------------------------------------------------
SELECT id, title, status, start_time, end_time,
       DATEDIFF(start_time, @T) AS d_from_today
FROM event ORDER BY id;
