# 微信云托管上线（后端）· GitHub Actions 流水线

> 目标：`git tag deploy-v20261105 && git push origin deploy-v20261105`（或在 Actions 页面点一下）
> → 自动 Maven 打包 → 打镜像 → 推到云托管镜像仓库 → 创建版本并全量发布到线上。
>
> 前置：云托管环境、MySQL、Redis、COS、两个服务已在控制台建好（本文第 1~2 节是一次性准备）。
>
> 相关文件：
> - 流水线：`.github/workflows/wxcloud-deploy.yml`
> - 运行时镜像：`deploy/Dockerfile.runtime`（CI 专用，只装 JRE + jar）
> - 环境变量模板：`deploy/wxcloud.env.example`
> - 云托管控制台流水线用的完整 Dockerfile：`deploy/Dockerfile.api-admin` / `deploy/Dockerfile.api-c`（保持不动）

---

## 0. 为什么不在云托管控制台建「构建流水线」

| 方案 | 构建在哪 | 本工程实测 | 结论 |
|---|---|---|---|
| 控制台流水线（绑定 GitHub 仓库） | 云托管构建机（国内） | 冷构建 Maven 依赖 + 4 模块，**10:00 整 `create_failed`**（2026-11-03，见 `deploy/maven-settings.xml` 文件头） | ❌ 后端不可用 |
| GitHub Actions 构建镜像 + CLI 发版 | GitHub Runner（有 Maven/镜像缓存） | 首次约 8~12 分钟（依赖下载 + 首次推镜像），之后约 3~5 分钟 | ✅ 本文方案 |

> 云托管控制台流水线本身没有「自定义构建步骤」能力，只能拉仓库跑 Dockerfile，
> 10 分钟上限绕不过去。所以后端改成「镜像拉取」模式：**构建留在 GitHub，云托管只负责部署**。

---

## 1. 一次性准备：云托管侧

### 1.1 环境与服务

控制台：<https://cloud.weixin.qq.com/cloudrun>（用小程序管理员扫码登录）。

| 服务名（默认） | 端口 | 公网访问 | 内网访问 | 说明 |
|---|---|---|---|---|
| `manzhan-api-admin` | 8081 | 关闭（推荐） | **必须开启** | 管理端 API；Flyway 唯一执行方；被前端 Nginx 反代调用 |
| `manzhan-api-c` | 8080 | **开启** | 可选 | 小程序 C 端 API + 公开图片 |
| `manzhan-admin-web`（另一个仓库） | 80 | **开启** | 不需要 | 管理端前端 Nginx，反代 `/api/` 到 api-admin 内网域名 |

- 服务名可在 GitHub Variables 里改（`WXCLOUD_SERVICE_API_ADMIN` / `WXCLOUD_SERVICE_API_C`），
  但必须与控制台完全一致。
- 规格建议：Java 服务 1 核 2G 起；副本数最小 0~1 视成本决定（最小 0 会冷启动约 20~40 秒）。
- **内网访问**：api-admin「服务设置 → 基础信息 → 内网访问」开启；开启后会触发一次发布，
  完成后复制它的**内网域名**（形如 `http://xxxx.manzhan-api-admin.xxxx.ie54110f.com:8081`），
  交给 `manzhan-admin-web` 服务的 `API_ADMIN_UPSTREAM` 使用。
- 自定义域名（api-c、admin-web）：服务 → 自定义域名 → 绑定已备案域名，开启 HTTPS。
  > 小程序 `request/uploadFile/downloadFile` 合法域名必须是已备案的 HTTPS 域名；
  > 云托管默认域名 `*.run.tcloudbase.com` 不能直接填进小程序后台。

### 1.2 MySQL / Redis / COS

| 依赖 | 建议 | 必须做的事 |
|---|---|---|
| MySQL 8 | 腾讯云 CDB（与云托管同一 VPC，用内网地址） | 建库 `manzhan_ticket` + 专用账号；Flyway 由 api-admin 首次启动自动建表 |
| Redis | 腾讯云 Redis（同 VPC） | 设密码；prod 档 `REDIS_PASSWORD` 必填 |
| COS | 腾讯云对象存储桶 | 建桶；给 api-admin / api-c 用的密钥需有该桶读写权限；**云托管容器无持久磁盘，图片必须进 COS** |

在服务「服务设置 → 私有网络设置」里选择与 CDB/Redis 相同的 VPC 和子网，再用内网 IP 连接。

### 1.3 CLI 密钥（GitHub Actions 用）

控制台 → 设置 → **CLI 密钥 → 生成密钥**（需要管理员扫码）。
保存三样东西（**只显示一次**）：

- `AppID`
- `CLI 密钥`（私钥字符串）
- `环境 ID`（EnvId，形如 `prod-xxxx`）

### 1.4 镜像仓库（推送目标）

每个服务自带一个隔离的镜像仓库（不支持自定义绑定）。

1. 进入服务 → 服务设置 → 点击「镜像仓库」链接，跳到腾讯云容器服务；
2. 首次使用先 **重置密码**（用户名固定为 `root` 之外的规则见下）；
3. 在「仓库信息」里复制 **仓库地址**。
   - 形如 `ccr.ccs.tencentyun.com/tcb-1a2b3c4d5e6f/manzhan-api-c`；
   - GitHub Variables 里 `WXCLOUD_CCR_REPO_API_C` 只需要 `tcb-1a2b3c4d5e6f/manzhan-api-c` 这一段（**不带域名**）；
   - 域名部分（默认 `ccr.ccs.tencentyun.com`）放 `WXCLOUD_CCR_HOST`。如果控制台给的地址是
     `hkccr.ccs.tencentyun.com` 这类别的域名，必须改成与之完全一致，否则 `docker push` 会 404/401；
   - 登录用户名 = 控制台镜像仓库指引给出的用户名（通常是 `tcb-` 后面那串数字）。

> 两个服务各自重置一次密码（通常同一个 TCR 实例共用一套账号密码，但按控制台实际为准）。

### 1.5 GitHub 配置（仓库 Settings → Secrets and variables → Actions）

**Secrets（加密，不会在日志里显示）：**

| 名称 | 值 |
|---|---|
| `WXCLOUD_APPID` | 1.3 的 AppID |
| `WXCLOUD_CLI_SECRET` | 1.3 的 CLI 私钥 |
| `WXCLOUD_ENVID` | 1.3 的环境 ID |
| `WXCLOUD_CCR_USERNAME` | 镜像仓库用户名（`tcb-` 后 12 位数字） |
| `WXCLOUD_CCR_PASSWORD` | 1.4 重置的镜像仓库密码 |

**Variables（明文，流水线可见）：**

| 名称 | 示例 | 说明 |
|---|---|---|
| `WXCLOUD_REGION` | `ap-shanghai` | 环境所在地域：`ap-shanghai` / `ap-guangzhou` / `ap-beijing` |
| `WXCLOUD_CCR_HOST` | `ccr.ccs.tencentyun.com` | 可选，默认即此值；控制台仓库地址的域名不同时改这里 |
| `WXCLOUD_CCR_REPO_API_ADMIN` | `tcb-1a2b3c4d5e6f/manzhan-api-admin` | api-admin 的仓库地址（不含域名） |
| `WXCLOUD_CCR_REPO_API_C` | `tcb-1a2b3c4d5e6f/manzhan-api-c` | api-c 的仓库地址（不含域名） |
| `WXCLOUD_SERVICE_API_ADMIN` | `manzhan-api-admin` | 可省略，默认即此值 |
| `WXCLOUD_SERVICE_API_C` | `manzhan-api-c` | 可省略，默认即此值 |

---

## 2. 一次性准备：服务环境变量

在控制台逐个服务配置「服务设置 → 基础信息 → 环境变量」。
完整模板见 [`deploy/wxcloud.env.example`](wxcloud.env.example)，这里只圈重点：

### 2.1 两个服务都要配

- `JAVA_OPTS=-Duser.timezone=Asia/Shanghai -XX:MaxRAMPercentage=70`
- `MANZHAN_STORAGE_TYPE=cos` + `MANZHAN_STORAGE_COS_BUCKET/REGION/SECRETID/SECRETKEY`
  + `MANZHAN_STORAGE_SIGNKEY` + `STORAGE_DIR`
  （`STORAGE_DIR` 是 yml 占位符，切 COS 后不落盘，但必须能解析）
- 加密三把密钥（两端必须**同一套**，否则 A 端加密 B 端解不开）

> ⚠️ **环境变量命名陷阱（实测复核）**：Spring Boot 把 `@ConfigurationProperties`
> 的 kebab-case 属性映射成环境变量时，**点变下划线、连字符直接删掉**：
> `manzhan.storage.sign-key` → `MANZHAN_STORAGE_SIGNKEY`、
> `manzhan.storage.cos.secret-id` → `MANZHAN_STORAGE_COS_SECRETID`、
> `manzhan.crypto.aes-key` → `MANZHAN_CRYPTO_AESKEY`。
> 写错不报错：crypto 会静默沿用代码里的本地默认密钥；sign-key 则会在 prod 启动校验处失败
> （错误文案里写的 `STORAGE_SIGN_KEY` 是旧名字，实际不生效）。
> 例外：`demo` 档的 `application-demo.yml` 用 `${MANZHAN_CRYPTO_AES_KEY}` 这类**显式占位符**，
> 名字由 yml 决定，所以 demo 档用带下划线的写法（模板第三节已区分）。

### 2.2 api-admin（`SPRING_PROFILES_ACTIVE=prod`）

`DB_HOST/DB_PORT/DB_NAME/DB_USERNAME/DB_PASSWORD/DB_SSL`、`REDIS_HOST/REDIS_PORT/REDIS_PASSWORD`、
`JWT_ADMIN_SECRET`。

### 2.3 api-c：先 demo，后 prod

- **demo 档（现在就能上线预览）**：`SPRING_PROFILES_ACTIVE=demo` + `DEMO_DB_*`（独立演示库）
  + `MANZHAN_DEMO_QR_SIGN_SECRET`（必须与生产盐不同）+ `WX_APP_ID/WX_APP_SECRET`。
  下单→模拟支付→出票整条链路可跑，不需要商户号。
  > demo 档设计上使用**独立演示库**（会真实扣库存/出票），不要指向生产库。
  > 演示库建表：本地用 admin 的 `SPRING_PROFILES_ACTIVE=demo` 连演示库启动一次，Flyway 会建表。
- **prod 档（真实支付）**：还需要 `WX_MCH_ID` / `WX_API_V3_KEY` / `WX_API_V3_SERIAL_NO` / `WX_PRIVATE_KEY_PATH` / `WX_NOTIFY_URL`。
  ⚠️ 云托管目前没有文件挂载入口，`WX_PRIVATE_KEY_PATH` 指向的 pem 放不进容器 —— 见第 5 节。

---

## 3. 首次部署

1. 控制台确认两个服务已创建（服务名、端口与 1.1 一致）；
   > 如果控制台要求「服务必须先发一个首版本」才能保存配置：先用任意占位镜像
   > （例如 `nginx:latest`）或代码包发一次，之后再用流水线发正式版本即可。
2. 配好环境变量（第 2 节）；
3. 本地推一个 tag（或手动触发）：

   ```bash
   git tag deploy-v20261105
   git push origin deploy-v20261105
   ```

   或在 GitHub → Actions → 「微信云托管部署·后端」→ Run workflow → `all`。
4. 流水线顺序：编译 → 推镜像 → 装 CLI → **先 api-admin（跑 Flyway）** → 再 api-c；
   `all` 模式下 CLI 会等前一个版本部署完成再发下一个。
5. 验证：

   ```bash
   # 服务与版本状态
   wxcloud service:list --envId <EnvId> --region ap-shanghai --json
   wxcloud version:list --envId <EnvId> --serviceName manzhan-api-admin --json

   # 健康检查（api-c 公网域名）
   curl -s https://<api-c 自定义域名>/actuator/health     # {"status":"UP"}
   ```

   控制台「服务 → 日志」里应能看到 Spring Boot 启动日志；首次 api-admin 还会打印 Flyway 建表日志。

---

## 4. 日常发版 / 回滚

| 操作 | 做法 |
|---|---|
| 只发后端某个服务 | Actions → Run workflow → 选 `api-admin` 或 `api-c` |
| 两个都发 | 推 `deploy-v*` tag，或 Run workflow 选 `all` |
| 回滚 | 控制台 → 服务 → 版本列表 → 选中旧版本「回退」；或 `wxcloud run:rollback -e <EnvId> -s <服务名> -v <版本号> --region ap-shanghai` |
| 镜像清理 | 镜像仓库只存 100 个镜像，满了之后在腾讯云容器服务里删旧 tag |

> CLI 的 `--noConfirm` 会强制 FULL（全量）发布；灰度发布请在控制台操作。

---

## 5. 已知限制与排障

| 现象 | 原因 | 处理 |
|---|---|---|
| `create_failed`，构建正好 10 分钟 | 控制台流水线/代码包构建走云托管构建机，超平台上限 | 用本仓库的 Actions 流水线（构建在 GitHub）；不要在控制台走「代码包/仓库构建」 |
| `镜像不存在` | 镜像还没推到该服务的仓库，或打错了服务/仓库域名 | 确认 Variables 的仓库地址与 `WXCLOUD_CCR_HOST` 与「仓库信息」完全一致；确认 push 步骤成功 |
| `当前已有部署发布任务运行中` | 同一服务有未结束的发布单 | 等控制台发布单结束；本流水线已用 `concurrency` 防并发 |
| 启动失败：缺 `DB_HOST` / `JWT_*` / `REDIS_PASSWORD` | prod 档刻意 fail-fast，环境变量漏配 | 按 `wxcloud.env.example` 补齐 |
| 启动失败：`PKIX path building failed` | JRE 未信任系统 CA | api-c 镜像已内置 CA 同步（`INSTALL_CA=true`）；若自建镜像需照抄 |
| 图片发布后丢失/裂图 | `manzhan.storage.type=local` 落到了容器临时盘 | 切 `cos`（第 2.1 节）；历史演示图也要上传到 COS |
| CDB 未开 SSL：`requireSSL` 连接失败 | prod 档默认强制 SSL（CDB 多数实例默认未开，以控制台为准） | api-admin 设 `DB_SSL=false`；api-c 用 `SPRING_DATASOURCE_URL` 整串覆盖（模板里有注释） |
| **真实支付无法启用** | `WX_PRIVATE_KEY_PATH` 需要挂载文件，当前云托管控制台未见挂载入口（以实际为准） | 方案见下 |

### 真实支付的三个可选方案（按优先级）

1. **开通文件存储 CFS 挂载**（腾讯云 CloudBase Run 已支持 CFS，微信云托管控制台是否开放以实际为准）：
   把 `apiclient_key.pem` 放到 CFS，挂载到 `/secrets`，`WX_PRIVATE_KEY_PATH=/secrets/apiclient_key.pem`；
2. **改造代码支持「PEM 内容走环境变量」**（`manzhan.wx.private-key`）：
   云托管环境变量是加密存储的，但会扩大密钥暴露面（进程环境、日志误打印），需要安全评审；
3. 支付材料/挂载能力就绪前，C 端先用 **demo 档**上线，真实支付等改造完成再切 prod。

---

## 6. 备选：控制台流水线（只建议前端用）

如果坚持用云托管控制台流水线：

服务 → 服务设置 → 流水线 → 代码源选 GitHub 仓库 → 分支 `main` →
目标目录 `.` → Dockerfile `deploy/Dockerfile.api-c`（admin 用 `.api-admin`）→ 端口 8080/8081 →
勾选「推送触发」。

⚠️ 后端请勿使用：冷构建必然撞 10 分钟上限。
前端（另一个仓库）可以用，但前端仓库的 `deploy/README.md` 里也给了 GitHub Actions 方案，两者选一。

---

## 7. 与 1Panel 路线的关系

`deploy/docker-compose.prod.yml` + `deploy/README.md` 是「一台服务器 + 1Panel + Nginx」路线，与本流水线**互不影响**：

- 云托管路线：镜像由 GitHub Actions 构建，服务间用内网域名；
- 1Panel 路线：本地 `docker compose up -d --build`，Nginx 终止 TLS。

两条路线共用同一套 Dockerfile 源码与环境变量语义（`SERVER_PORT`、`STORAGE_*`、`JWT_*` 等）。
上传目录的差异只有一处：1Panel 用 `manzhan-uploads` 卷，云托管必须用 COS。
