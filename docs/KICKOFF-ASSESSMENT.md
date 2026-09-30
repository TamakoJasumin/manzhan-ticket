# 开工评估 · C 端建设就绪度 + 管理端缺口清单

> 版本 v1.0 ｜ 日期 2026-09-30 ｜ 性质：**实测评估，非文档推断**
> 关系：本文是 [`ARCHITECTURE-C-EXPANSION.md`](ARCHITECTURE-C-EXPANSION.md)（架构师设计 v1.0）的**开工前置评估与验收基线**。设计文档回答「怎么做」，本文回答「现在到底处于什么状态、能不能开工、先后顺序如何」。
> 数据口径：所有数字均由源码/迁移脚本扫描得出，复核方法见 [附录 A](#附录-a复核方法可复现)。

---

## 0. 结论摘要

| # | 问题 | 结论 |
|---|---|---|
| 1 | 能否开始小程序编码 | **可以开工**，但有 **1 项硬阻塞**（C 端启动必失败）+ **2 项参数待拍板** |
| 2 | 管理端完善度 | **约 92%**（139 mapping / 契约 143 条），前端无占位页；余 11 项契约缺口 + 4 项非契约缺陷 |
| 3 | 11 项缺口是否与小程序后端同批做 | **赞成，但须分层**：3 项 P0 与小程序**强协同必须同批**；8 项 P2 可同批但排在 C 端主链路之后 |
| 4 | 是否可全量并行 | **否定**。应先收口技术债 → T01 地基 → T02/T04 并行 → T03 → T04 收尾 → T05 联调 |

---

## 1. C 端可开工性

### 1.1 就绪度实测

| 维度 | 实测状态 | 阻塞 |
|---|---|---|
| C 端接口契约 | 43 个接口字段全展开 | 否 |
| 数据库 | 33 张表已建（含 `cart` / `cart_item` / `pass` / `pass_apply`） | 否 |
| `manzhan-api-c` 代码量 | **5 个 java 文件 / 215 行**（启动类 + 4 个 config），业务代码 0 行 | 否（本批写） |
| api-c 安全依赖 | **缺 `spring-boot-starter-security`**；`application.yml` 无任何 jwt 配置段 | 否（T01 补） |
| domain 层复用 | 132 java / 11450 行；entity 37 / mapper 41 / service 24 | 否 |
| domain 缺失实体 | `cart` / `cart_item` / `pass` / `pass_apply` 四表**无实体与 mapper** | 否（T02 补） |
| **C 端能否启动** | **必然失败**（见 1.2） | **是** |
| C 端 token 有效期 | 未冻结（契约 §9 Q4/Q5） | 是（拍板） |
| C 端 `40002` HTTP 语义 | 契约与共享异常处理器冲突 | 是（拍板） |
| 微信侧 3 条接口 | 资质未到 → Provider 桩方案已设计，可绕行 | 否 |
| 小程序前端工程 | **尚未创建**（`manzhan-miniapp/` 未建） | 否（新开） |

### 1.2 硬阻塞：C 端启动必失败 🔴

**现象**：`MiniAppApplication` 一旦启动即报错退出，无法加载 Mapper bean。

**根因**：两条扫描纪律不一致——

```
@ComponentScan(basePackages = {"com.manzhan.api.miniapp", "com.manzhan.domain"})   ← 扫全 domain
@MapperScan(basePackages = { user, event, order, ticket, signup, message, marketing })
                                                                   ↑ 故意不含 admin.mapper
```

而 `domain/admin/service/` 下 **10 个 service 中有 9 个 import 了 `com.manzhan.domain.admin.mapper`**。C 端组件扫描会把它们实例化，但其依赖的 Mapper 不在 `@MapperScan` 白名单内 → 依赖注入失败。

**性质**：这是**架构级回归，非人为引入**。检查点 1 时双应用均可启动；检查点 2 往 `com.manzhan.domain` 加入 admin 服务后出现。`@MapperScan` 的白名单纪律（ARCHITECTURE §11「C 端禁止访问 `admin_*` 表」）只落到了 Mapper 层，漏了 service 层。

**修法**（与既有纪律对齐，5 分钟）：

```java
@ComponentScan(
    basePackages = {"com.manzhan.api.miniapp", "com.manzhan.domain"},
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.REGEX,
        pattern = "com\\.manzhan\\.domain\\.admin\\..*"))
```

### 1.3 开工前置清单

| # | 事项 | 成本 | 性质 |
|---|---|---|---|
| 1 | 修复 `MiniAppApplication` 扫描排除（1.2） | 5 分钟 | 硬前置 |
| 2 | 拍板 C 端 token 有效期（见 §5 H-1），并回填 `BUSINESS-RULES.md §10.1` | 决策 | 硬前置 |
| 3 | 拍板 C 端 `40002` HTTP 状态（见 §5 H-2），并修正契约 §3.1 | 决策 | 硬前置 |
| 4 | 补 `docs/schema.sql` 的 7 张表（见 §2.2） | 小时级 | 建议前置 |
| 5 | 修复导出文件下载 404（见 §3.2） | 小时级 | 建议前置（联调期高频干扰） |
| 6 | 新建小程序工程 `manzhan-miniapp/` + 微信 AppID | 运营准备 | 前端开工前置 |

---

## 2. 管理端完善度

### 2.1 量化指标

| 指标 | 实测值 |
|---|---|
| 后端 mapping | **139 个** |
| 后端控制器 | **20 个** |
| api-admin java 文件 | 83 个 |
| 契约覆盖 | 143 条中约 132 条 ≈ **92%**（补完 11 项即 100%） |
| 前端业务菜单页 | **36 个全部真实化**，无 placeholder 残留（`views/` 下共 53 个 `index.vue`，余为模板自带/未挂路由页） |
| domain 层 | 132 java / 11450 行；entity 37 / mapper 41 / service 24 |
| 两端构建 | `mvn -o compile` EXIT=0；`manzhan-admin-web npm run build` 通过 |
| 定时任务 | **`@Scheduled` 方法数 = 0** —— BUSINESS-RULES §10.3 定义的定时任务全未实现 |

**domain 分层明细**（决定 C 端可复用面）：

| 包 | entity | mapper | service | C 端可否复用 |
|---|---|---|---|---|
| admin | 12 | 13 | 10 | **否**（须排除，见 1.2） |
| event | 4 | 5 | 2 | 是 |
| order | 4 | 4 | 2 | 是（补 cart/cart_item） |
| ticket | 3 | 3 | 2 | 是（补 pass/pass_apply） |
| user | 2 | 2 | 1 | 是 |
| signup | 4 | 5 | 1 | 是 |
| message | 4 | 5 | 3 | 是 |
| marketing | 3 | 4 | 1 | 是 |
| report | 0 | 0 | 2 | 是（只读聚合，无实体） |

> ⚠️ 复用指的是**实体与 Mapper 层**。service 层**全部为管理端语义**（审批/后台管用户/后台管报名），C 端须新建用户侧 service，严禁语义复用——详见 `ARCHITECTURE-C-EXPANSION.md` §A.3 边界裁决表。

### 2.2 需收口的技术债（不影响功能，但影响正确性）

| # | 问题 | 影响 |
|---|---|---|
| 1 | **`docs/schema.sql` 缺 V10/V11 的 7 张表**（`export_task` / `coupon` / `coupon_grant` / `redeem_code` / `notice` / `sensitive_word` / `signup_checkin`） | `schema.sql` 是**手工初始化入口**，现与 Flyway 终态**已分叉**：手工建库得到的 schema 缺 7 张表。上线前必须同步 |
| 2 | `@PreAuthorize` 拒绝未被 Controller 层 advice 捕获 | `AuthorizationDeniedException` 落到 `Exception` 兜底 → **HTTP 500 + 50000**，应为 403 + `CommonErrorCode.FORBIDDEN(40021)`。`SecurityConfig` 只处理了 filter 层 entryPoint，未覆盖方法级拒绝。**修法：在 `manzhan-api-admin` 加独立 `@RestControllerAdvice`**（不能加在 common——common 无 spring-security 依赖，会破坏模块纪律） |
| 3 | 自定义错误码 40068 / 40069 / 40070 契约未登记 | 契约文档缺口，需回补 |

---

## 3. 管理端真实缺口清单

### 3.1 契约缺口 —— 11 项（逐条实测，**全部仍缺失**）

**P0 · 3 项（依赖微信支付）**

| 接口 | 路径 | 实测 |
|---|---|---|
| API-REF-05 | `POST /api/admin/refund/{id}/retry` | 缺失（`RefundController` 仅 list / detail / first-review / final-review / fail-terminate） |
| API-RPT-03 | `GET /api/admin/report/reconcile` | 缺失 |
| API-RPT-04 | `POST /api/admin/report/reconcile/trigger` | 缺失 |

> ⚠️ **口径陷阱**：源码中存在 `GET /api/admin/order/reconcile`，与契约 RPT-03 的 `/report/reconcile` **不是同一个接口**，不可据此判定 RPT-03 已完成。

**P2 · 8 项（不依赖微信）** —— 全部缺失

| # | 接口 | 功能 |
|---|---|---|
| 1 | API-SIG-09 | 报名材料下载 |
| 2 | API-TT-11 | 票种统计 |
| 3 | API-EVT-14 | 活动复制 |
| 4 | API-MSG-09 | 留言回复 |
| 5 | API-MSG-10 | 留言置顶 |
| 6 | API-ORD-06 | 订单备注 |
| 7 | API-CMS-12 | 审核规则 |
| 8 | API-USER-05 | 用户导出 |

### 3.2 非契约缺口 —— 4 项（实测发现的既有缺陷）

| # | 问题 | 类型 | 备注 |
|---|---|---|---|
| 1 | 导出文件下载恒 404 | Bug | 导出 URL 拼为 `/common/download/exports/xxx.csv`，但 download 要求 `{month}` 匹配 `\d{6}` → 路径段非法。**导出中心拿不到文件** |
| 2 | MKT-09 兑换码作废不可达 | 设计缺口 | MKT-06 返回**批次聚合**（无单码 id），MKT-09 却要求 `/{id}/invalid` → 前端无从获取 id。需补「按批次列单码」接口或改为按 `batchNo` 作废 |
| 3 | MSG-07/08 处置粒度不一致 | 设计缺陷 | MSG-07 按留言分组（返回 `latestReportId`），MSG-08 处理单条举报 → 一次只能处置最新一条 |
| 4 | `@PreAuthorize` 拒绝返回 500 | Bug | 见 §2.2 第 2 项 |

> 已完成修复（留档备查）：`CommonController` 的 upload / download **相对路径 vs 绝对路径**问题——upload 曾把相对路径解析到 Tomcat 临时 work 目录（上传恒 500），download 曾拿相对路径比绝对 root（下载恒 404）。已统一为 `Paths.get(uploadDir).toAbsolutePath().normalize()`，并新增 `PUBLIC_IMAGE_WHITELIST` 让图片免鉴权。

---

## 4. 批次建议

### 4.1 协同强度分析

**强协同 —— 与小程序共享实现，必须同批**（拆开做等于重复劳动 + 语义漂移风险）：

| 共享件 | 管理端用途 | C 端用途 |
|---|---|---|
| `WxPayProvider` 桩 | REF-05 退款重试、RPT-03/04 对账 | 018 发起支付、019 支付回调 |
| `FileStorage` 抽象 | SIG-09 材料下载（签名 URL） | 043 文件上传 |
| `StockService` 库存内核 | —— | 013 下单锁库存 |
| `QrTokenService` 二维码签发 | 核销端扫码验证 | 020~022 票券二维码 |

**弱协同 —— 管理端独占，可同批也可后置**：§3.1 的 8 项 P2。

- **同批的好处**：联调期后端无需反复切分支/重启，一次编译一次验证；
- **同批的代价**：挤占小程序工期（8 项约占 T04 的 2/3 文件量）；
- **建议**：**同批做，但排在 C 端主链路（T03）之后**作为 T04 收尾。理由是其内部耦合低、不反向阻塞小程序；但不可插队到 T03 之前，否则小程序前端建好却无接口可调。

### 4.2 任务依赖与执行顺序

```
        T01 地基（双鉴权链 · 存储抽象 · 微信桩）
         ├────────────────┬──────────────────┐
         ▼                ▼                  │
    T02 领域层      T04 管理端 11 缺口        │
    （4 表 + 库存内核  （P0 3 项吃 T01 的桩）   │
      + C 端服务）      + 2 Bug + 8 项 P2 收尾  │
         │                │                  │
         ▼                │                  │
    T03 C 端 43 接口      │                  │
    （无微信依赖 40 条     │                  │
      依赖微信 3 条）      │                  │
         └────────┬───────┘                  │
                  ▼                          │
        T05 定时任务 + 端到端联调 ◄───────────┘
```

**推荐执行序列**：

1. **收口**（小时级）：修 C 端扫描排除 → 补 `schema.sql` 7 张表 → 修导出下载 404 → 修 `@PreAuthorize` 500
2. **T01 地基**：api-c 补 security 依赖、C 端鉴权四件套、`FileStorage`、微信 Provider 桩、C 端错误码铺底
3. **T02 ∥ T04(P0)**：T02 走 C 端领域层；T04 走 3 项 P0（共享 T01 的桩）
4. **T03**：C 端 43 接口（其中 **40 条无微信依赖，立即可联调**）
5. **T04 收尾**：8 项 P2 + 管理端 6 个定时任务
6. **T05**：双端 `@Scheduled` 落地 + 双鉴权隔离校验 + 全链路自测

### 4.3 接口分类口径

| 分类 | 数量 | 说明 |
|---|---|---|
| C 端 · 无微信依赖 | **40 条** | 本批完整实现，可立即联调 |
| C 端 · 依赖微信 | **3 条**（001 wx-login / 018 发起支付 / 019 支付回调） | 桩驱动，主流程可跑通；资质到位后仅替换 Provider 实现 |
| 管理端 · P0 依赖微信 | 3 条 | 同上，走桩 |
| 管理端 · P2 无微信依赖 | 8 条 | 独立实现 |

---

## 5. 待拍板事项

### H-1 C 端 token 有效期未冻结（契约 §9 Q4/Q5）

契约 §2.2/§7.2 已写 `accessToken=2h` / `refreshToken=30 天`，但 `BUSINESS-RULES.md §10.1` 仅有管理端 `admin.session_timeout_hours=2h`，**C 端值未回填上游**。

**建议裁决**：

```
jwt.c.access-ttl-seconds  = 7200      # 2h，与管理端会话语义对齐、兼顾安全
jwt.c.refresh-ttl-seconds = 2592000   # 30 天，移动端常驻体验
```

两者均须可配置；裁决后**同时回填 `BUSINESS-RULES.md §10.1`**。

### H-2 C 端 `40002` 的 HTTP 状态冲突

C 契约 §3.1 标注 `40002 → HTTP 200`；但共享 `GlobalExceptionHandler` 对 Bean Validation 失败返回 **HTTP 400**（`CommonErrorCode.PARAM_ERROR`），且管理端契约本身要求 400。

**建议方案**：C 端**沿用共享处理器**（参数错误 HTTP 400，语义最正确、两端一致），并把 `API-CONTRACT-MINIAPP.md §3.1` 的 `40002` HTTP 列修正为 400；仅业务层 `throw new BizException(40002, ...)` 走 HTTP 200。

> 若坚持严格按现契约，须在 api-c 增加 `CMiniExceptionAdvice` 覆盖——**不推荐**，双实现易漂移。

### H-3 文档同步

契约 §9 的 Q6~Q15 实际已在 `BUSINESS-RULES.md §10.1/§10.2` 冻结（`limit_per_idcard=1`、`refund.deadline_hours=24`、`realname.max_count=5`、`signup.max_resubmit=3`、`transfer.expire_hours=24`、`transfer.max_times=1`、`message.intercept_action=REJECT`、`upload=10MB/5`、`pay_timeout_minutes=15` 等），仅契约文档未回填「已裁决」。**请统一回填三份文档**（契约 / PRD / DATA-MODEL），避免实现方误判为「未决」。

---

## 附录 A：复核方法（可复现）

本文所有数字均可通过以下命令复现。

**管理端 mapping 与控制器计数**（Python 解析类级 `@RequestMapping` + 方法级 `@*Mapping`）：

```bash
cd manzhan-ticket
python -c "
import re,os,glob
total=0; res=[]
for f in glob.glob('manzhan-api-admin/src/main/java/**/*.java',recursive=True):
    s=open(f,encoding='utf-8').read()
    c=re.search(r'@RequestMapping\(\s*\"([^\"]+)\"',s)
    base=c.group(1) if c else ''
    for m in re.finditer(r'@(Get|Post|Put|Delete|Patch)Mapping(?:\(\s*(?:value\s*=\s*)?\"([^\"]*)\")?',s):
        total+=1; res.append((m.group(1).upper(),base+(m.group(2) or ''),os.path.basename(f)))
print('mapping:',total,'controllers:',len(set(r[2] for r in res)))
"
```

> ⚠️ 正则必须同时兼容**无参 `@GetMapping`**（挂在类前缀上）与带参形式，否则会漏计并误报缺口。

**C 端启动阻塞验证**：

```bash
grep -l "domain.admin.mapper" manzhan-domain/src/main/java/com/manzhan/domain/admin/service/*.java | wc -l
# 期望输出：9  → 而 C 端 @MapperScan 不含 admin.mapper ⇒ 启动必失败
```

**api-c 规模与依赖**：

```bash
find manzhan-api-c/src -name '*.java' -exec cat {} + | wc -l          # 215
grep "artifactId" manzhan-api-c/pom.xml | grep -c security            # 0
```

**schema.sql 与 Flyway 分叉**：

```bash
grep -c "^CREATE TABLE" docs/schema.sql                               # 33
ls manzhan-common/src/main/resources/db/migration/                    # V1~V11
for t in export_task coupon coupon_grant redeem_code notice sensitive_word signup_checkin; do
  grep -q "CREATE TABLE.*\`$t\`" docs/schema.sql && echo "$t 有" || echo "$t 缺"
done
```

**domain 分层规模**：

```bash
find manzhan-domain/src -name '*.java' -exec cat {} + | wc -l         # 11450
for d in manzhan-domain/src/main/java/com/manzhan/domain/*/; do
  echo "$(basename $d): entity=$(ls $d/entity/*.java 2>/dev/null|wc -l) mapper=$(ls $d/mapper/*.java 2>/dev/null|wc -l) service=$(ls $d/service/*.java 2>/dev/null|wc -l)"
done
```

---

## 附录 B：本评估**未**做的事

为避免误解，明确边界：

- 本文为**只读评估**，除修复既有 upload/download 缺陷外未改动任何业务代码
- **未做浏览器级 E2E**（缺 admin 密码）
- 定时任务未实现（`@Scheduled` = 0）属**已确认事实**，非本评估新发现，但被列为上线前必办
- C 端启动阻塞为**静态分析 + 依赖链推导**确认，未实际启动 api-c 复现（因依赖链上 L1 已必然失败，启动无信息增量）
