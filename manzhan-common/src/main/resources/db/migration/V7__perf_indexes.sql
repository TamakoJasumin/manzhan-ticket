-- =====================================================================
-- V7：读路径性能索引（2026-10-14，批次 2「读路径与容量基线」）
-- =====================================================================
-- 背景：报表已从「全量取数 + 内存分组」改造为 SQL 聚合
--       （GROUP BY / COUNT(DISTINCT) / SUM(CASE WHEN ...)）。
--       这些查询的 where 组合与既有索引的**前导列不匹配**，会退化为
--       「前缀扫描 + 回表过滤」，在 10 万级数据下依然慢。
--       本迁移补齐与真实查询形态匹配的索引。
--
-- 加索引原则：**只加「有明确查询形态支撑」的索引**，不加「将来可能有用」的。
--             每条索引上方注明它服务于哪个查询。
--
-- 生产环境提示：MySQL 8 加二级索引默认走 ONLINE DDL（INPLACE、不锁表）。
--             若届时表已很大，可先手动确认再执行。
--             本脚本**刻意不写** ALGORITHM / LOCK 子句 ——
--             保证在 MariaDB（本地开发）与 MySQL（生产）各版本上都能执行。
--
-- ⚠️ V1~V6 已执行，严禁改动；本文件是唯一的写入点。
-- =====================================================================

-- 1) 管理端订单列表：按「活动 + 状态 + 下单时间」筛选与排序
--    既有 idx_order_event_pay_time(event_id, pay_time, status) 的第二列是 pay_time，
--    无法支撑按 created_at 的排序，此处补一条匹配列序。
ALTER TABLE `order`
    ADD INDEX idx_order_event_status_created (event_id, status, created_at);

-- 2) 管理端订单列表 / 对账：按「支付方式 + 时间」筛选
--    （支付方式为空的是未支付订单，筛选时通常带具体值，故选择性可接受）
ALTER TABLE `order`
    ADD INDEX idx_order_pay_type_created (pay_type, created_at);

-- 3) 核销报表 / 场次报表：按「活动 + 核销时间范围」聚合
--    既有 idx_verify_event_session(event_id, session_id, verify_time) 必须带 session_id
--    才能用到第三列；不带场次筛选的报表查询用不上它，会退化成按 event_id 扫全部记录。
ALTER TABLE verify_record
    ADD INDEX idx_verify_event_time (event_id, verify_time);

-- 4) 票种维度统计（RPT-07 ticketTypeStats）：按「票种 + 票券状态」聚合
ALTER TABLE ticket
    ADD INDEX idx_ticket_type_status (ticket_type_id, status);
