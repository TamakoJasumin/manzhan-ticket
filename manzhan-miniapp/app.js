/**
 * 应用入口（微信原生小程序，无构建、无框架依赖）。
 *
 * 说明：
 * - 环境不再由手工常量决定：`config/env.js` 依据微信宿主的 `envVersion` 自动选 BaseURL，
 *   彻底消除「release 忘改环境开关 → 线上白屏」的事故面（T01-03）；
 * - globalData 收敛为三个字段（T02-03）：`env`（环境快照）/ `session`（登录会话快照）/
 *   `redirectUrl`（实名/过期出口的来源页回跳记录，T06 实名页落地后消费）；
 * - 订阅事件总线（T02-03）：`auth:expired` / `auth:need-realname` / `rate:limited` /
 *   `auth:logout` 四个全局出口事件在此统一分类处理，页面侧零感知；
 * - 网络请求统一走 services/*（内部经 utils/request.js）；页面层不得出现 wx.request；
 * - mock 总开关在 `config/env.js#useMock`（T02-04）。
 */
'use strict'

const env = require('./config/env')
const emitter = require('./utils/emitter')
const auth = require('./services/auth')
const codes = require('./constants/codes')

/** 后端自测地址的健康端点（**非契约接口**，见 pingHealth 注释） */
const HEALTH_PATH = '/actuator/health'

/** 自测请求超时时间（毫秒） */
const HEALTH_TIMEOUT = 10000

/** 限流 toast 节流窗口（毫秒）：连击轰炸防护，窗口内只弹一次（T02-03） */
const RATE_TOAST_THROTTLE_MS = 3000

/** 最近一次限流 toast 时间戳 */
let lastRateToastAt = 0

/**
 * 取基础库版本号（仅用于启动自检打印）。
 *
 * 兼容评估（D-8）：`wx.getSystemInfoSync()` 自基础库 **2.20.1** 起被官方标记废弃，
 * 拆分为 `getAppBaseInfo` / `getDeviceInfo` / `getSystemSetting`。
 * 但本工程的兼容基线低于 2.20.1（下方自检注释已声明 2.10.0 起才保证 `Promise.finally`），
 * **直接替换为新 API 会把最低基础库要求抬到 2.20.1**，属于 T01 不该承担的兼容风险。
 * 因此采用**能力探测**：新 API 存在时用新 API（同时消除废弃告警），
 * 不存在时回落到旧 API；待后续基础库基线抬升后删掉回落分支即可。
 *
 * @returns {string} 基础库版本号，取不到时返回空串
 */
function getSdkVersion() {
  if (typeof wx.getAppBaseInfo === 'function') {
    const baseInfo = wx.getAppBaseInfo() || {}
    return baseInfo.SDKVersion || ''
  }
  if (typeof wx.getSystemInfoSync === 'function') {
    const systemInfo = wx.getSystemInfoSync() || {}
    return systemInfo.SDKVersion || ''
  }
  return ''
}

/**
 * 取当前页全路径（含参数），供 redirectUrl 记录与 T06 回跳重放。
 *
 * @returns {string} 如 '/pages/event/detail?id=188001...'；无页面栈时返回空串
 */
function getCurrentFullPath() {
  const pages = getCurrentPages()
  if (!pages || !pages.length) return ''
  const current = pages[pages.length - 1]
  const route = current.route || ''
  const options = current.options || {}
  const pairs = Object.keys(options).map(function (key) {
    return key + '=' + options[key]
  })
  return '/' + route + (pairs.length ? '?' + pairs.join('&') : '')
}

/**
 * 刷新 globalData.session（以本地会话快照为准）。
 *
 * @returns {void}
 */
function refreshSession() {
  this.globalData.session = auth.getSession()
}

App({
  globalData: {
    /** 环境快照（T02-03 收敛：环境相关字段统一挂 env 子对象） */
    env: {
      envVersion: env.envVersion,
      apiBaseUrl: env.apiBaseUrl,
      isDevelop: env.isDevelop,
      isTrial: env.isTrial,
      isRelease: env.isRelease,
      useMock: env.useMock,
      mockScene: env.mockScene,
    },
    /** 登录会话快照（auth.getSession 的镜像，onLaunch / onShow / 登录态变化时刷新） */
    session: { userId: '', userNo: '', nickname: '', avatarUrl: '', hasToken: false, realnameVerified: false },
    /**
     * 来源页回跳记录（T02-03 / D-4R 闭环前置埋点）。
     * 形态：{ path: '/pages/event/detail?id=x', action: '购买' }
     * - `auth:expired` / `auth:need-realname` 出口时记录**当前页全路径（含参数）+ 来源动作**；
     * - 实名页（T06）落地后消费：完成实名 → 回跳 path 并重放 action。
     */
    redirectUrl: null,
  },

  onLaunch() {
    // 基础库版本自检：低于 2.10.0 时不保证 Promise.finally 等 API 可用
    console.log(
      '[manzhan] envVersion=' + env.envVersion,
      'baseURL=' + env.apiBaseUrl,
      'useMock=' + env.useMock,
      'SDK=' + getSdkVersion()
    )

    this.refreshSession()
    this.setupGlobalExits()
  },

  onShow() {
    // 回到前台时刷新登录态粗判（避免登出后 UI 仍显示登录态）
    this.refreshSession()
  },

  /**
   * 挂载全局出口事件订阅（T02-03）。
   *
   * 事件 → 出口动作：
   * - `auth:expired`（401 静默续期真失败）：清态已在 request 层完成 → 这里记录
   *   redirectUrl + 刷新 session + 提示 + 回首页 tab（登录页 T04 落地后改 reLaunch 登录页）；
   * - `auth:need-realname`（40110 未实名门槛）：记录 redirectUrl（当前页全路径 + 来源动作），
   *   实名页落地前先 Console 告警 + toast 兜底（T03-04 / T06 接通回跳重放）；
   * - `rate:limited`（429 / 40004）：仅一次限流 toast（3s 节流，防连击轰炸）；
   * - `auth:logout`：刷新 session 镜像。
   *
   * @returns {void}
   */
  setupGlobalExits() {
    const self = this

    emitter.on('auth:expired', function () {
      self.globalData.redirectUrl = { path: getCurrentFullPath(), action: '' }
      self.refreshSession()
      wx.showToast({ title: codes.messageOf(codes.CODE_REFRESH_INVALID, ''), icon: 'none' })
      // 登录页 T04 落地后改为：wx.reLaunch({ url: '/pages/auth/login' }) 并回放 redirectUrl
      wx.switchTab({ url: '/pages/index/index' })
    })

    emitter.on('auth:need-realname', function (payload) {
      const action = (payload && payload.action) || ''
      self.globalData.redirectUrl = { path: getCurrentFullPath(), action: action }
      // 实名页 T06 落地前的兜底：Console 告警 + toast（页面/组件层不再重复处理 40110 跳转）
      console.warn('[manzhan] auth:need-realname', self.globalData.redirectUrl, payload)
      wx.showToast({ title: codes.messageOf(codes.CODE_NEED_REALNAME, ''), icon: 'none' })
    })

    emitter.on('rate:limited', function (payload) {
      const now = Date.now()
      if (now - lastRateToastAt < RATE_TOAST_THROTTLE_MS) return
      lastRateToastAt = now
      wx.showToast({
        title: (payload && payload.message) || codes.messageOf(codes.CODE_RATE_LIMITED, ''),
        icon: 'none',
      })
    })

    emitter.on('auth:logout', function () {
      self.refreshSession()
    })
  },

  /**
   * 开发环境后端连通性自检（**dev-only**）。
   *
   * 为什么收口在 App 实例而不是写在页面里：
   * - 页面层直连 wx.request 会绕过网络层，T02 统一治理超时 / 重试 / 埋点头 / 错误兜底时必然返工，
   *   故约定「页面看不到 wx.request」，诊断能力由 App 提供、页面只负责触发与展示；
   * - 为什么不能塞进 utils/request.js：该层固定拼 `/api` 契约前缀，
   *   而 `/actuator/health` **不属于契约接口**，且**生产 Nginx 只分流 `/api/`，
   *   此端点在生产环境不可达**，放进网络层等于给生产留一个永远失败的口子。
   *
   * @returns {Promise<{ok: boolean, statusCode: number}>} 自检结果
   */
  pingHealth() {
    if (!env.isDevelop) {
      return Promise.reject(new Error('[manzhan] pingHealth 仅开发环境可用'))
    }

    return new Promise((resolve, reject) => {
      wx.request({
        url: env.apiBaseUrl + HEALTH_PATH,
        method: 'GET',
        timeout: HEALTH_TIMEOUT,
        success(res) {
          // 健康端点返回 HTTP 200 即视为连通（不强制解析 UP 字段，兼容 show-details 配置差异）
          resolve({ ok: res.statusCode === 200, statusCode: res.statusCode })
        },
        fail(error) {
          reject(error || new Error('network error'))
        },
      })
    })
  },
})
