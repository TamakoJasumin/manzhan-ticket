-- =====================================================================
-- V16：图片列口径统一（2026-10-10）
--
-- 背景（一次故障，三条成因）：
--   同一个图片列先后被三条互不兼容的链路写过值，于是同一列里混着三种形状：
--     1. 'demo://banner/summer'                —— V14/V15 演示种子
--     2. '/api/admin/common/download/202610/u.png' —— 管理端 POST /common/upload 产物
--     3. 'avatar/202610/u.jpg'（裸 objectKey）  —— C 端 POST /api/files/upload 产物
--   小程序有 utils/demo-image.js 能解析形状 1，管理端没有 → 同一个 banner
--   小程序显示正常、管理端裂图；形状 3 则两端都裂（C 端从未把 objectKey 变成可加载地址）。
--   服务端一行日志都没有：失败发生在浏览器的 <img> 里。
--
-- 本次处置：
--   - 形状 1 刷成 '/demo/{family}/{key}.svg'（manzhan-common 的 static/demo/**，
--     两个应用共用同一 jar、同一路径，C 端 :8080 与管理端 :8081 都能出）。
--   - 形状 2 刷成 '/api/public/file/{yyyyMM}/{name}'（同上，换到与端口无关的入口）。
--   - 形状 3 刷成 '/api/public/file/{objectKey}'，但**只刷公开 bizType**
--     （avatar/cover/banner）。signup（身份证件）、pass_apply（通行证材料）与
--     common（FileController#normalizeBizType 的兜底目录，用户上传的证件照可能落这里）
--     保持原样 —— 它们的访问路径是 LocalFileController 下发的短时效签名 URL，
--     把地址写进图片列等于开了个匿名读证件的洞。
--
-- 前缀为何是 /api/public/file 而非 /api/admin/...：小程序连 C 端 :8080、
-- 管理端连 :8081，两个前端连的不是同一个进程。前缀挂在 admin 下时，
-- 小程序拼出的地址会指向一个不存在该路由的端口 —— 404，且日志在另一个进程里。
-- PublicFileController 注册在两个应用里，同一路径两端都能出。
--
-- 前向兼容：
--   新的写入在服务端就已转换（ImageUrlResolver），本迁移只负责历史行。
--   转换是幂等的（已是 '/' 开头的值原样透传），重复执行不会二次加前缀。
--   小程序侧的 utils/demo-image.js 保留为兜底：库若被手工改回 demo:// 标记，
--   小程序仍能渲染，管理端则显示占位图 —— 降级而非崩溃。
-- =====================================================================

-- ---- 1) 形状 1：demo://{family}/{key} → /demo/{family}/{key}.svg ----------------
-- 用法说明：
--   `demo://` 在 SQL 里不是普通字符串字面量风险点，但 CONCAT 的分隔符必须与
--   ImageUrlResolver#demoPath 保持一致（'/' 分隔、'.svg' 后缀）。
UPDATE `banner`
SET `image_url` = CONCAT('/demo/', SUBSTRING(`image_url`, 8), '.svg')
WHERE `image_url` LIKE 'demo://%';

UPDATE `event`
SET `cover_url` = CONCAT('/demo/', SUBSTRING(`cover_url`, 8), '.svg')
WHERE `cover_url` LIKE 'demo://%';

-- ---- 2) 形状 3：裸 objectKey → 站内路径（仅公开 bizType）------------------------
-- SUBSTRING_INDEX(..., '/', 2) 取前两段，SUBSTRING_INDEX(..., '/', -2) 取后两段，
-- 等价于把 'avatar/202610/u.jpg' 重写为 '/api/public/file/avatar/202610/u.jpg'。
-- CONCAT 前缀与 StorageProperties#publicUrlPrefix 默认值一致；
-- 运营若改了该配置，需同步改这里（迁移是历史数据的一次性归一，不读配置）。
UPDATE `user`
SET `avatar_url` = CONCAT('/api/public/file/', `avatar_url`)
WHERE `avatar_url` REGEXP '^(avatar|cover|banner)/[0-9]{6}/[A-Za-z0-9._-]+$';

UPDATE `event`
SET `cover_url` = CONCAT('/api/public/file/', `cover_url`)
WHERE `cover_url` REGEXP '^(avatar|cover|banner)/[0-9]{6}/[A-Za-z0-9._-]+$';

UPDATE `banner`
SET `image_url` = CONCAT('/api/public/file/', `image_url`)
WHERE `image_url` REGEXP '^(avatar|cover|banner)/[0-9]{6}/[A-Za-z0-9._-]+$';

-- signup_item.cover_url（项目封面）同理：
UPDATE `signup_item`
SET `cover_url` = CONCAT('/api/public/file/', `cover_url`)
WHERE `cover_url` REGEXP '^(avatar|cover|banner)/[0-9]{6}/[A-Za-z0-9._-]+$';

-- ---- 4) 形状 2：管理端自上传的两段地址 → 同样挪到 /api/public/file ----------------
-- 旧值 '/api/admin/common/download/202610/u.png' 只在管理端 :8081 上有路由；
-- 小程序连的是 C 端 :8080，用旧值必然裂图。统一改写到两个应用都提供的公开端点。
-- 注：这批文件本来就是匿名可读的（/api/admin/common/download/*.jpg 早已在
-- SecurityConfig 白名单里），改写只是换入口，不扩大匿名可读范围。
-- 只改图片扩展名：pdf / csv 仍需登录下载，路径语义不同，不能一并挪走。
UPDATE `banner`
SET `image_url` = REPLACE(`image_url`, '/api/admin/common/download/', '/api/public/file/')
WHERE `image_url` REGEXP '^/api/admin/common/download/[0-9]{6}/[A-Za-z0-9._-]+\\.(jpg|jpeg|png|gif|webp)$';

UPDATE `event`
SET `cover_url` = REPLACE(`cover_url`, '/api/admin/common/download/', '/api/public/file/')
WHERE `cover_url` REGEXP '^/api/admin/common/download/[0-9]{6}/[A-Za-z0-9._-]+\\.(jpg|jpeg|png|gif|webp)$';

UPDATE `user`
SET `avatar_url` = REPLACE(`avatar_url`, '/api/admin/common/download/', '/api/public/file/')
WHERE `avatar_url` REGEXP '^/api/admin/common/download/[0-9]{6}/[A-Za-z0-9._-]+\\.(jpg|jpeg|png|gif|webp)$';

UPDATE `signup_item`
SET `cover_url` = REPLACE(`cover_url`, '/api/admin/common/download/', '/api/public/file/')
WHERE `cover_url` REGEXP '^/api/admin/common/download/[0-9]{6}/[A-Za-z0-9._-]+\\.(jpg|jpeg|png|gif|webp)$';

-- ---- 3) 留痕：把改了几行写进 Flyway 历史之外的说明，便于排查残留 --------------
-- 预期改后仍为 'demo://' 前缀的行数为 0。若不为 0，多半是有人手工写过
-- 非常规形状（例如 'demo://x'、'demo://a/b/c'），**不要**用宽松 LIKE 兜底刷，
-- 那会把拼错的标记洗成一个永远 404 的路径，缺陷从此不可见。