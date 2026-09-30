-- =====================================================================
-- V8__freeze_business_params.sql
-- ---------------------------------------------------------------------
-- 项目代号 : manzhan_ticket
-- 执行方   : 仅 manzhan-api-admin
--
-- 背景（2026-09-29 全量冻结）：
--   `BUSINESS-RULES.md` §10.1 的 17 项业务参数 + §10.2 的 9 个决策点全部关闭。
--   其中三处落到数据模型，本迁移负责同步：
--
--   ① `ticket_type.session_bind_type`  列默认 `EVENT_WIDE` → **`SINGLE_SESSION`**
--      理由：漫展主流是「按天购票」（单场次），只有 VIP 双日票才是全场通用。
--            原默认值会让不显式指定绑定类型的票种变成跨场次通用票，与产品形态相拧。
--      注意：接口 TT-03 已把 `sessionBindType` 标为**必填**，故本默认值只是兜底。
--
--   ② `ticket_type.refund_rollback_stock` 列默认 `1` → **`0`**
--      理由：本项目为**展会类**活动 —— 票已售出不补，退票不回滚库存
--            （库存只减不增，退款额照退）。驻场类票种由运营逐票种开启。
--      注意：这与「退款后释放限购额度」是**两个独立机制**：
--            限购额度由票券转 `VOIDED`（生成列 `dedup_key` 置 NULL）自动释放，
--            与本开关无关，不要把两者混为一谈。
--
--   ③ `message.intercept_type` 取值 **`INTERCEPT` / `PENDING` → `REJECT` / `REVIEW`**
--      理由：原列取值与业务参数 `message.intercept_action` 的取值（REJECT/REVIEW/REPLACE）
--            不同名，实现时必须写一层映射，易错。现统一为同名。
--            另注：`PENDING` 与 `message.status` 的同名值语义不同，改名为 `REVIEW`
--            后这一处同名歧义也一并消除。
--
-- 关于①②的既有数据：
--   改的是 **DEFAULT**，只影响此后新增的行；已存在的票种**保持其现有取值不动**
--   （那些值可能是运营有意配置的，批量改写会破坏配置）。本项目 `ticket_type` 为空表，
--   实际无影响。
--
-- 关于③的既有数据：
--   取值是**纯改名**（语义完全不变），故必须把已有行一并改过去，否则会留下
--   不在枚举内的非法值。本表为空，实际为空操作，但保留以保证任何已产生数据的库安全升级。
-- =====================================================================

-- ---------- ③ 取值改名（先做数据，避免遗留非法值）----------
UPDATE `message` SET `intercept_type` = 'REJECT' WHERE `intercept_type` = 'INTERCEPT';
UPDATE `message` SET `intercept_type` = 'REVIEW' WHERE `intercept_type` = 'PENDING';

-- ---------- ① 场次绑定类型默认值 ----------
ALTER TABLE `ticket_type`
  MODIFY COLUMN `session_bind_type` VARCHAR(16) NOT NULL DEFAULT 'SINGLE_SESSION'
    COMMENT '场次绑定类型：SINGLE_SESSION 单场次（默认，符合按天购票主流）/ EVENT_WIDE 全场通用（VIP 双日票）；与 session_id 空值语义一致';

-- ---------- ② 退款回滚库存默认值 ----------
ALTER TABLE `ticket_type`
  MODIFY COLUMN `refund_rollback_stock` TINYINT(1) NOT NULL DEFAULT 0
    COMMENT '退款成功后是否回滚库存：0 不回滚（默认，展会类口径）/ 1 回滚（驻场类）（对应 refund_apply.stock_rollback）';

-- ---------- ③ 命中策略列注释 ----------
ALTER TABLE `message`
  MODIFY COLUMN `intercept_type` VARCHAR(16) NOT NULL DEFAULT 'NONE'
    COMMENT '命中处理策略（取值与业务参数 message.intercept_action 同名）：NONE 未命中放行 / REJECT 拦截不展示（仍落库留痕）/ REVIEW 转人工待审 / REPLACE 替换后放行';


-- =====================================================================
-- 执行后人工核对：
--
-- ① 两列默认值：
--   SELECT TABLE_NAME, COLUMN_NAME, COLUMN_DEFAULT, COLUMN_COMMENT
--   FROM information_schema.COLUMNS
--   WHERE TABLE_SCHEMA='manzhan_ticket'
--     AND ((TABLE_NAME='ticket_type' AND COLUMN_NAME IN ('session_bind_type','refund_rollback_stock'))
--       OR (TABLE_NAME='message'     AND COLUMN_NAME='intercept_type'));
--   期望 session_bind_type 默认 SINGLE_SESSION、refund_rollback_stock 默认 0。
--
-- ② 确认无遗留旧取值（期望 0）：
--   SELECT COUNT(*) FROM manzhan_ticket.message
--   WHERE intercept_type IN ('INTERCEPT','PENDING');
-- =====================================================================
