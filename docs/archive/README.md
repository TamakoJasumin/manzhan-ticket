# 历史归档（archive/）

> 归档日期：**2026-10-12** ｜ 归档原因：本文结论**已被后续实测证伪或过期**
> ⚠️ **本目录内所有文档不可作为现状引用。** 保留仅为追溯决策依据（当时为何那么判断）。

---

## 归档原则

1. **用 `git mv` 归档，不删除** —— 全部历史可通过 git 追溯。
2. **归档不等于否定** —— 这些文档当时的问题判断是有依据的，只是被后续进展推翻。
3. **归档时必须写明"被什么推翻"** —— 否则归档文档仍会误导人。

## 归档清单

| 文档 | 快照日 | 归档原因（被什么推翻） |
|---|---|---|
| [`KICKOFF-ASSESSMENT.md`](KICKOFF-ASSESSMENT.md) | 2026-10-01 | 写「C 端未开工、仅 215 行骨架、当前无法启动」→ **2026-10-12 实测：api-c 有 17 Controller / 48 端点** |
| [`IMPLEMENTATION-GAP-AUDIT.md`](IMPLEMENTATION-GAP-AUDIT.md) | 2026-10-01 | 写「契约 43 条零 mapping、零 Controller、零 DTO」→ **实测：P0 43 条全部落地** |
| [`ARCH-PROGRESS-AUDIT-2026-10-08.md`](ARCH-PROGRESS-AUDIT-2026-10-08.md) | 2026-10-08 | 进度盘点已被 2026-10-12 全面取代；其结论表锚`5d5e552`，实际 HEAD `7f6a31a` |
| [`MINIAPP-FRONTEND-AUDIT.md`](MINIAPP-FRONTEND-AUDIT.md) | 2026-10-01 | 写「16 个文件 / 2 页注册 / 490 行」→ **实测：170 文件 / 19 页 / 24923 行** |
| [`MINIAPP-ARCHITECTURE-REVIEW.md`](MINIAPP-ARCHITECTURE-REVIEW.md) | 2026-10-01 | 写「后端 0 mapping，43 条接口全部未实现」→ **实测：48 端点** |
| [`MINIAPP-T01-VERIFICATION.md`](MINIAPP-T01-VERIFICATION.md) | 2026-10-08 | T01 批次复验记录，批次已完成并提交（`a6dad87`） |
| [`MINIAPP-T02-VERIFICATION.md`](MINIAPP-T02-VERIFICATION.md) | 2026-10-08 | T02 批次复验记录，批次已完成并提交 |
| [`MINIAPP-T03-VERIFICATION.md`](MINIAPP-T03-VERIFICATION.md) | 2026-10-08 | T03 批次复验记录，批次已完成并提交 |
| [`QA-DOC-VERIFY-2026-10-08.md`](QA-DOC-VERIFY-2026-10-08.md) | 2026-10-08 | 文档治理复验，已并入 2026-10-12 审计 |
| [`QA-ADMIN-RESIDUAL-VERIFY-2026-10-08.md`](QA-ADMIN-RESIDUAL-VERIFY-2026-10-08.md) | 2026-10-08 | 管理端清尾复验；其"缺口已补齐"结论被 2026-10-12 实测修正（仍有 14 条功能缺口） |
| [`WECHAT-PAY-OPTIONS-ASSESSMENT.md`](WECHAT-PAY-OPTIONS-ASSESSMENT.md) | 2026-10-08 | 支付选型评估；结论「必须接入普通支付」**已于 2026-10-14 执行**（SDK 接入 + Real 四方法落地，真实验签待商户号）。仍有效的《营业性演出许可证》发现已补入 `../EXTERNAL-COMPLIANCE-ITEMS.md` F 项 |

---

## 📌 为什么会发生「过期快照冒充现状」

2026-10-12 之前，本目录内容与设计基线**平铺在同一层**（都在 `docs/` 下），且：

- 过期文档**没有归档标记** —— 文件名与最新文档无法区分
- 部分快照**没有"性质"标注** —— 读者无法判断是设计还是现状
- 唯一的"活文档"（`MINIAPP-PROGRESS-STATUS.md`）**自身也滞后 5 个提交**

结果就是：**「小程序 98% vs 实测 62%」这类偏差，肉眼完全无法发现。**

因此本次归档的核心价值不是"清掉旧文件"，而是**在磁盘上建立可识别的状态分层**——
详见 [`../README.md`](../README.md) 的「两类文档必须分开」。

---

## 引用规则

| 场景 | 能否引用 archive/ |
|---|---|
| 追溯某个历史决策的判断依据 | ✅ 可以 |
| 了解"当时为什么这么设计/判断" | ✅ 可以 |
| 判断当前代码状态 | ❌ **绝对不可以** |
| 对外汇报完成度 | ❌ **绝对不可以** |

替代来源：
- **现状** → [`../PROJECT-COMPLETENESS-AUDIT-2026-10-12.md`](../PROJECT-COMPLETENESS-AUDIT-2026-10-12.md)
- **小程序现状** → [`../MINIAPP-PROGRESS-STATUS.md`](../MINIAPP-PROGRESS-STATUS.md) v3.1
- **需求与契约** → `../` 下的 7 份设计基线（🔴 均带现状速查头）
