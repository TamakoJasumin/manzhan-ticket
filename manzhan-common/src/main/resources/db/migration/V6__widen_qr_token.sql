-- =====================================================================
-- V6：加宽 qr_token 列宽（128 → 160）
--
-- 背景（见 working memory 2026-10-13 核销链路遗留问题核实）：
--   ticket.qr_token / pass.qr_token 在 V1 基线为 VARCHAR(128)。
--   新格式票号 = "TK" + 13 位时间戳 + 6 位随机 = 21 字符，
--   生成的签名串 = base64url(payload 63B)=84 + "." + base64url(HMAC-SHA256)=43
--   = 正好 128 字符，零余量。票号再长 1 字符 / qr_version 到两位数 /
--   payload 加字段，任一发生即溢出（MySQL 严格模式 → Data too long → 500）。
--   ticket_no 自身是 VARCHAR(32)，schema 层面允许 143 字符的 token。
--
-- 处置：拓宽到 VARCHAR(160) 给足余量。qr_token 两表均无索引，
--   MODIFY COLUMN 为纯元数据变更，代价极低。
--
-- 纪律：V1~V5 均已执行且严禁改动，本变更单独成迁移。
-- =====================================================================
ALTER TABLE `ticket`
  MODIFY COLUMN `qr_token` VARCHAR(160) NOT NULL
  COMMENT '二维码签名串（含签名 / HMAC，防伪造）';

ALTER TABLE `pass`
  MODIFY COLUMN `qr_token` VARCHAR(160) NOT NULL
  COMMENT '二维码签名串';
