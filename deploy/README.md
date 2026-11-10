# 上线部署包（1Panel 路线）

> 📌 另一条路线是**微信云托管 + GitHub Actions 流水线**（镜像由 CI 构建，云托管只负责部署）：
> 见 [`WXCLOUD.md`](WXCLOUD.md)，环境变量模板见 [`wxcloud.env.example`](wxcloud.env.example)。
> 两条路线互不影响，共用同一套 Dockerfile / 环境变量语义。

本目录三件套：两个 Dockerfile + 一份 compose + 环境变量模板。对外 TLS 由 1Panel（OpenResty + Let's Encrypt）终止，
容器端口只发布到 `127.0.0.1`——与 `docs/ARCHITECTURE.md` §3「Nginx 是唯一对外入口」保持一致。

## 1. 面板准备（一次性的）

1. 官网脚本装 1Panel；**面板设置里改默认端口 + 复杂密码**，安全组只放 80 / 443 / 面板端口。
2. 应用商店装 MySQL 8 与 Redis（或直接用云数据库 RDS）。
   - ⚠️ MySQL 自建且没开 SSL 的话，`application-prod.yml` 的数据串写着 `requireSSL=true`，会启动即连不上——
     给库配 SSL 证书，或把那两个参数去掉。
3. 建库 `manzhan_ticket` + 专用账号（不要用 root 跑应用）。

## 2. 代码与配置

```bash
# 服务器上任意位置，如 /opt/manzhan
git clone <仓库地址> manzhan && cd manzhan
cp deploy/.env.example deploy/.env
# 编辑 deploy/.env：DB/Redis 用 host.docker.internal（同主机容器）或 RDS 地址；
# JWT 两把密钥、WX_APP_ID/SECRET 必填；支付档位先填 demo 冒烟，有商户号了再 real
```

## 3. 建站（面板「网站」菜单，每个站点做三件事）

**站点 A：`api.你的域名`（小程序端，图片也走这里）**
- 类型：反向代理 → 目标 `http://127.0.0.1:8080`
- 证书：申请 Let's Encrypt（HTTP 验证，需 80 端口通 + 域名已解析到本机）→ **勾选自动续期** → 开启强制 HTTPS
- 自定义配置加一行：`client_max_body_size 10m;`（头像/封面上传默认只有 1~2M，会 413）

**站点 B：`admin.你的域名`（管理端）**
- 类型：静态网站 → 根目录放 `manzhan-admin-web` 的 `npm run build` 产物（dist）
- 同一站点下加一条反向代理规则：`/api/` → `http://127.0.0.1:8081`（Vite 代理同构，前端零改动）
- 证书同上；建议再叠 IP 白名单或基础认证，管理端不裸奔公网
- 伪静态：OpenResty 站点默认 try_files 规则即可支撑 history 模式

> `/api/public/file/**`（封面/头像/Banner）天然在站点 A 的 `/api/` 前缀下，**不需要单独开静态目录**。
> 库里存的是站内相对路径，小程序 `resolveImage` 会拼成 `https://api.你的域名/api/public/file/...`——这就是图片正常显示的全部机制。

## 4. 启动应用

面板「终端」或 SSH：

```bash
cd /opt/manzhan/deploy
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml logs -f api-admin   # 先看 Flyway 建表日志
```

- Flyway **只由 api-admin 执行**（V1 baseline），compose 已用 `depends_on` 保证 C 端后启动；
- 首次 build 要拉 Maven 依赖，约几分钟；之后推代码重建只编改动模块。

## 5. 演示配图灌进卷（首上线必做，否则种子 banner/封面裂图）

库里 `banner.image_url` / `event.cover_url` 存的是 `/api/public/file/{banner|cover}/202610/demo-*.png`，
这些 PNG **不在镜像里**（`uploads/` 已被 gitignore），服务器上是空的 → 首页轮播与活动封面全裂。

```bash
# 交付目录在仓库里：scripts/images/{banner,cover}/202610/（由 scripts/gen_demo_png.py 生成）
docker cp scripts/images/banner/202610/. manzhan-api-c:/data/uploads/banner/202610/
docker cp scripts/images/cover/202610/. manzhan-api-c:/data/uploads/cover/202610/
# 验证：应返回 200 + image/png
curl -I https://api.你的域名/api/public/file/cover/202610/demo-summer.png
```

正式运营前把真实封面/轮播图在管理端重新上传一遍，即可彻底不依赖演示图。

## 6. 发版与备份

- 发版：`git pull && docker compose -f deploy/docker-compose.prod.yml up -d --build`
- 回滚：compose 里镜像 tag 改成上一个 tag，`up -d` 即可（容器化比 jar 覆盖式部署强在这）
- 备份（面板「计划任务」）：`manzhan-uploads` 卷（图片）+ MySQL 库，目标本地 + OSS/COS 双份
- 🔴 uploads 卷和库必须一起备份：库里只有 `/api/public/file/...` 相对路径，文件丢了就是全站裂图

## 7. 上线后验收

1. `curl https://api.你的域名/actuator/health` → 200
2. `curl https://api.你的域名/api/public/file/cover/202610/demo-summer.png` → `200 / image/png` ← **图片链路专项**
3. 管理端登录 → 上传封面 → 小程序端看到（验 `STORAGE_DIR` 两端共卷）
4. 小程序后台 → 开发管理 → 服务器域名：**request / uploadFile / downloadFile** 三类都填 `https://api.你的域名`
   （不支持 IP/localhost，必须已备案；每月限改 50 次，别当调试手段）
5. 支付回调白名单确认 `https://api.你的域名/api/pay/notify` 可达；把 `MANZHAN_WX_PROVIDER` 切 `real` 并填四项凭据后重新 `up -d`

## 已知与后续

- 支付私钥：`deploy/secrets/` 挂载（compose 里默认注释，需要时取消），`.env` 与 secrets 均已被 gitignore
- 水平扩容前必须先把 `manzhan.storage.type` 切 OSS/MinIO：local 卷只属于单机，多实例各写各的盘必裂图
