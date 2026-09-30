-- =====================================================================
-- V7__shrink_ticket_category_to_two_values.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin
--
-- 背景（2026-09-29 裁决）：
--   `ticket_type.ticket_category` 由**四值收为二值**，删除 `PRESS` / `GUEST`。
--
--   原四值 `NORMAL` / `VIP` / `PRESS` / `GUEST` 的存在前提已不成立：
--     · 早期设计里媒体 / 嘉宾通过「0 元票」入场 —— 那时票券是唯一入场凭证
--     · 而 `ticket_category` 的真正职责只有一个：**限购分组**
--       （配合 `uk_ticket_identity` 与 `limit_scope`，决定「同一证件在同一场次
--         最多能买几张票」）
--     · 之后三轮裁决把媒体 / 嘉宾 / 工作人员等全部改走 `pass` 通道
--       （免票 + 实体通行证入场 + 电子证只核验身份 + 不计入场人次），
--       系统不再为其生成票券
--   → `PRESS` / `GUEST` 票种类别成为**第二条并行入场路径**，语义冗余；
--     且与 `pass.type` 的 `PRESS` / `GUEST` **同名词、不同语义**，极易混用。
--
--   收为二值后，`ticket_category` 只承载**可售门票**的限购分组：
--   `NORMAL`（普通票）与 `VIP`（贵宾票）可以并存，即「同一证件不同票种类别各一张」。
--
-- 为什么本迁移只改注释、没有 DDL 结构变更：
--   `ticket_category` 在 ticket_type / order_item / ticket 三张表上均为
--   VARCHAR(32)（非数据库 ENUM），取值由应用层控制（DATA-MODEL §8 约定），
--   因此**删除取值不需要改列类型**，只需同步注释使其自描述。
--
-- 数据安全说明：
--   本项目 `ticket_type` / `ticket` / `order_item` 均为空表（无种子数据），
--   不存在使用 `PRESS` / `GUEST` 的历史行，故本迁移**不做自动数据转换**。
--   刻意不写「UPDATE ... SET ticket_category='NORMAL' WHERE ticket_category IN ('PRESS','GUEST')」——
--   那会把一条真实的媒体票静默改成普通票，篡改其限购分组，比报错更糟。
--   若在别的环境确有此类数据，请先人工核实后再决定如何处理（见文末核对语句）。
-- =====================================================================

-- ---------- 1) ticket_type.ticket_category ----------
ALTER TABLE `ticket_type`
  MODIFY COLUMN `ticket_category` VARCHAR(32) NOT NULL DEFAULT 'NORMAL'
    COMMENT '票种类别（二值，仅可售门票）：NORMAL 普通票 / VIP 贵宾票。媒体/嘉宾/工作人员等持证人走 pass 通道、系统不为其发票，故无 PRESS/GUEST';

-- ---------- 2) order_item.ticket_category（快照）----------
ALTER TABLE `order_item`
  MODIFY COLUMN `ticket_category` VARCHAR(32) NOT NULL DEFAULT 'NORMAL'
    COMMENT '票种类别快照（二值）：NORMAL 普通票 / VIP 贵宾票';

-- ---------- 3) ticket.ticket_category（快照）----------
ALTER TABLE `ticket`
  MODIFY COLUMN `ticket_category` VARCHAR(32) NOT NULL DEFAULT 'NORMAL'
    COMMENT '票种类别快照（二值）：NORMAL 普通票 / VIP 贵宾票';


-- =====================================================================
-- 执行后人工核对：
--
-- ① 三处注释均已更新：
--   SELECT TABLE_NAME, COLUMN_NAME, COLUMN_COMMENT
--   FROM information_schema.COLUMNS
--   WHERE TABLE_SCHEMA='manzhan_ticket'
--     AND COLUMN_NAME='ticket_category';
--   期望三条注释均为「二值」表述。
--
-- ② 确认无遗留的 PRESS / GUEST 数据（期望三张表均为 0）：
--   SELECT
--     (SELECT COUNT(*) FROM manzhan_ticket.ticket_type WHERE ticket_category IN ('PRESS','GUEST'))
--   + (SELECT COUNT(*) FROM manzhan_ticket.ticket      WHERE ticket_category IN ('PRESS','GUEST'))
--   + (SELECT COUNT(*) FROM manzhan_ticket.order_item  WHERE ticket_category IN ('PRESS','GUEST'))
--   AS legacy_rows;
--   若不为 0，说明存在使用旧取值的历史数据，需人工核实后再决定处理方式。
-- =====================================================================
