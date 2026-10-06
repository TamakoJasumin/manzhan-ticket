/**
 * 应用入口（微信原生小程序，无构建、无框架依赖）。
 *
 * 说明：
 * - 环境不再由手工常量决定：`config/env.js` 依据微信宿主的 `envVersion` 自动选 BaseURL，
 *   彻底消除「release 忘改环境开关 → 线上白屏」的事故面（T01-03）；
 * - onLaunch 中做「基础库版本 + 环境」自检，并把环境信息挂到 globalData，
 *   便于页面在调试时定位当前指向的后端地址；
 * - 网络请求统一走 utils/request.js（自动带 token、统一解 R<T> 响应体）；
 * - 页面层一律不得出现 wx.request，调试诊断能力收口在 App 实例（T01-05）。
 */
'use strict'

const env = require('./config/env')
const { API_BASE_URL } = require('./utils/config')

/** 后端自测地址的健康端点（**非契约接口**，见 pingHealth 注释） */
const HEALTH_PATH = '/actuator/health'

/** 自测请求超时时间（毫秒） */
const HEALTH_TIMEOUT = 10000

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

App({
  globalData: {
    /** 后端网关地址（由 config/env.js 按运行环境自动给出） */
    apiBaseUrl: API_BASE_URL,
    /** 当前环境标识：develop / trial / release（微信官方返回） */
    envVersion: env.envVersion,
    /** 是否开发环境（仅此环境允许渲染调试入口） */
    isDevelop: env.isDevelop,
    /** 是否已登录（仅供 UI 粗判，接口以 401 为准） */
    hasToken: false,
  },

  onLaunch() {
    // 基础库版本自检：低于 2.10.0 时不保证 Promise.finally 等 API 可用
    // 取版本号的方式见 getSdkVersion() 注释（getSystemInfoSync 已废弃，做能力探测回落）
    console.log(
      '[manzhan] envVersion=' + env.envVersion,
      'baseURL=' + env.apiBaseUrl,
      'SDK=' + getSdkVersion()
    )

    // 登录态粗判：真正的有效性由服务端 401 + 40001 判定
    this.globalData.hasToken = !!wx.getStorageSync('accessToken')
  },

  onShow() {
    // 回到前台时刷新一次登录态粗判（避免登出后 UI 仍显示登录态）
    this.globalData.hasToken = !!wx.getStorageSync('accessToken')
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
