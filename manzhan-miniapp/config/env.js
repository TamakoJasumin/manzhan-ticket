/**
 * 环境自动感知（T01-03）。
 *
 * 为什么单独抽出这个文件：
 * - 原方案在 utils/config.js 里放一个**手工切换**的 `ENV` 常量，release 发版时一旦忘改，
 *   线上小程序会把请求打到本机 127.0.0.1 而白屏，且这种故障**只有发版之后才会暴露**；
 * - 微信原生提供了 `wx.getAccountInfoSync().miniProgram.envVersion`，取值固定为
 *   `develop` / `trial` / `release`，由**微信小程序宿主从真机运行环境注入**，
 *   业务代码既无法伪造也无需维护 —— 把「选哪个 BaseURL」这件事交给运行时自动完成，
 *   是从根子上消掉「手工开关忘改」这一类事故的唯一办法。
 *
 * 取值口径：
 *
 * | envVersion | 场景                                   | BaseURL                        |
 * |------------|----------------------------------------|--------------------------------|
 * | `develop`  | 开发者工具 / 预览（与工具建立调试会话） | `http://127.0.0.1:8080`        |
 * | `trial`    | 体验版                                 | HTTPS 测试环境（部署后填真域名）|
 * | `release`  | 正式版                                 | HTTPS 生产环境（部署后填真域名）|
 *
 * 说明：
 * - `develop` 用 http 明文 + 本机回环地址，必须在开发者工具「详情 → 本地设置」勾选
 *   **「不校验合法域名、web-view、TLS 版本」**（project.config.json 的 `urlCheck` 已置 false）；
 * - `trial` / `release` 跑在真机上，小程序强制 HTTPS 且必须先在
 *   **微信公众平台 → 开发 → 开发管理 → 服务器域名**配置 request 合法域名；
 * - 真机无论如何都访问不到开发机的 127.0.0.1，故 trial 不可复用 develop 的地址
 *   （这与 `docs/MINIAPP-IMPLEMENTATION-PLAN.md` §3.1 T01-03 验收标准 ②「trial 环境
 *   Console 显示 HTTPS BaseURL 且不含 127.0.0.1」一致）。
 */
'use strict'

/** 环境取值：开发者工具 / 预览 */
const ENV_DEVELOP = 'develop'
/** 环境取值：体验版 */
const ENV_TRIAL = 'trial'
/** 环境取值：正式版 */
const ENV_RELEASE = 'release'

/** 本地后端（manzhan-api-c，端口 8080） */
const DEV_BASE_URL = 'http://127.0.0.1:8080'
/** 测试环境后端（HTTPS；部署阶段替换为真实域名并配置合法域名） */
const TEST_BASE_URL = 'https://test-api.example-manzhan.cn'
/** 生产后端（HTTPS；部署阶段替换为真实域名并配置合法域名） */
const PROD_BASE_URL = 'https://api.example-manzhan.cn'

/** envVersion → BaseURL 映射（换地址只改这里一处） */
const BASE_URL_TABLE = {
  develop: DEV_BASE_URL,
  trial: TEST_BASE_URL,
  release: PROD_BASE_URL,
}

/**
 * 客户端版本号（T02-01：契约头 `X-Client-Version` 的取值来源，契约 §2.7）。
 * 发版时与 `project.config.json` 的版本号同步维护。
 */
const CLIENT_VERSION = '1.0.0'

/**
 * 读取微信小程序宿主的 envVersion。
 *
 * 容错策略：
 * - 基础库 < 2.2.2 无 `wx.getAccountInfoSync`，或宿主调用异常时，
 *   一律按 `develop` 处理 —— 拿不到确定性环境时宁可指向本机调试后端，
 *   也不要把 debug 流量打到生产；且开发者工具内必定是真机/工具调试场景。
 *
 * @returns {'develop'|'trial'|'release'} 当前运行环境
 */
function getEnvVersion() {
  try {
    if (typeof wx !== 'undefined' && typeof wx.getAccountInfoSync === 'function') {
      const accountInfo = wx.getAccountInfoSync() || {}
      const miniProgram = accountInfo.miniProgram || {}
      const version = miniProgram.envVersion
      if (version === ENV_TRIAL || version === ENV_RELEASE || version === ENV_DEVELOP) {
        return version
      }
    }
  } catch (error) {
    // 宿主 API 不可用：落到下方默认值
  }
  return ENV_DEVELOP
}

/** 当前环境版本号（develop / trial / release） */
const envVersion = getEnvVersion()

/** 当前环境对应的后端网关地址 */
const apiBaseUrl = BASE_URL_TABLE[envVersion] || DEV_BASE_URL

/** 是否开发环境（开发者工具 / 预览） */
const isDevelop = envVersion === ENV_DEVELOP

/** 是否体验版 */
const isTrial = envVersion === ENV_TRIAL

/** 是否正式版 */
const isRelease = envVersion === ENV_RELEASE

/**
 * 是否启用 mock 数据（T02-04，评审 X-1 的解药）。
 *
 * - `true`：14 个 services 全部走 `services/mock` 本地 fixture，**不发真实网络请求**，
 *   前端可完全脱离后端进度独立推进页面开发；
 * - `false`：services 透传到 `utils/request.js` 走真实后端。
 * - 切换纪律：**后端某一组接口就绪并通过契约联调后，只需把本值置 false，页面零改动**。
 *   ⚠️ release 发版前必须确认为 false（正式包不吃 mock 数据）。
 */
const useMock = true

/**
 * mock 场景（仅 `useMock = true` 时生效），取值 `ok / empty / error / loading`：
 * - `ok`：返回 fixtures 的正常数据；
 * - `empty`：返回空列表 / 空对象（验证空态组件）；
 * - `error`：reject 携带业务码的 ApiError（验证错误出口与重试）；
 * - `loading`：延迟约 800ms 后再返回正常数据（验证骨架屏）。
 */
const mockScene = 'ok'

module.exports = {
  ENV_DEVELOP,
  ENV_TRIAL,
  ENV_RELEASE,
  DEV_BASE_URL,
  TEST_BASE_URL,
  PROD_BASE_URL,
  BASE_URL_TABLE,
  CLIENT_VERSION,
  getEnvVersion,
  envVersion,
  apiBaseUrl,
  isDevelop,
  isTrial,
  isRelease,
  useMock,
  mockScene,
}
