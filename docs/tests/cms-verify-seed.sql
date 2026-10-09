-- ============================================================
-- CmsController 启动验证用临时数据（开发库 manzhan_ticket）
-- 用途：验证 API-C-114/115 的四类过滤行为
--   A. 白名单分组返回 / 非白名单分组拦截
--   B. status=DISABLED 不下发
--   C. JSON 型 content 解析为对象
--   D. 协议 effective_time 未来生效不下发
-- 纪律：验证后必须 DELETE 清理（见文件末尾）
-- ============================================================
DELETE FROM cms_config WHERE id >= 9000000000000000001 AND id <= 9000000000000000009;

INSERT INTO cms_config (id, config_key, config_name, config_group, content, content_type, version_no, effective_time, status, created_at, updated_at, version, deleted) VALUES
-- A1. CUSTOMER_SERVICE 组：应返回（TEXT）
(9000000000000000001, 'service.wechatCsrUrl', '企微客服链接', 'CUSTOMER_SERVICE', 'https://work.weixin.qq.com/kfid/kfctest0001', 'TEXT', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
(9000000000000000002, 'service.servicePhone', '客服电话', 'CUSTOMER_SERVICE', '400-000-0000', 'TEXT', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
(9000000000000000003, 'service.officialAccountQrUrl', '公众号二维码', 'CUSTOMER_SERVICE', 'https://cdn.example.com/oa-qr.png', 'TEXT', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
-- B. 同组但 DISABLED：不应返回
(9000000000000000004, 'service.disabledItem', '已停用项', 'CUSTOMER_SERVICE', 'SHOULD-NOT-APPEAR', 'TEXT', NULL, NULL, 'DISABLED', NOW(), NOW(), 0, 0),
-- A2. 非白名单分组：不应返回（PAY 含疑似敏感项）
(9000000000000000005, 'pay.merchantId', '商户号', 'PAY', 'SHOULD-NOT-LEAK', 'TEXT', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
(9000000000000000006, 'audit.rulesDemo', '审核规则', 'AUDIT', '{"defaultAction":"REJECT"}', 'JSON', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
-- C. PAGE 组 JSON：应解析为对象
(9000000000000000007, 'page.homeBanner', '首页Banner', 'PAGE', '{"url":"https://cdn.example.com/b.png","sort":1}', 'JSON', NULL, NULL, 'ENABLED', NOW(), NOW(), 0, 0),
-- D1. 协议已生效：应返回，URL 从 JSON 的 url 字段提取
(9000000000000000008, 'agreement.user', '用户协议', 'AGREEMENT', '{"url":"https://www.manzhan.example.com/agreement/user.html"}', 'JSON', '1.0.0', '2026-01-01 00:00:00', 'ENABLED', NOW(), NOW(), 0, 0),
-- D2. 协议未来生效：不应返回
(9000000000000000009, 'agreement.privacy', '隐私政策', 'AGREEMENT', '{"url":"https://future.invalid/privacy.html"}', 'JSON', '2.0.0', '2099-01-01 00:00:00', 'ENABLED', NOW(), NOW(), 0, 0);
