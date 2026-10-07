/**
 * 登录与令牌服务（T02-02，契约 API-C-001 / API-C-002）。
 *
 * 职责边界：
 * - `wxLogin(code)`：wx.login 的 code 换 JWT，写 tokens + session 快照；
 * - `refresh(refreshToken)`：**内部单飞**——并发调用共享同一个进行中的刷新请求，
 *   只发一次 /auth/refresh（页面禁止直接调用；`utils/request.js` 的 401 分支会调它）；
 * - `ensureToken()`：返回可用 accessToken，缺失时内部触发 refresh；
 * - `logout()`：清 storage + emit('auth:logout')；
 * - `getSession()`：本地会话快照（非网络请求）。
 *
 * 401 静默续期链路（页面无感）：业务请求 401 → request.js 调 refresh()（单飞）
 * → 成功后各挂起请求换新 token 各重放一次；refresh 真失败（40014 等）→
 * **本文件 refresh() 的单飞失败回调**清态（tokens + session）+ emit('auth:expired')
 * （单飞 rejection handler 天然恰好执行一次，并发 N 个挂起请求也只广播 1 次），
 * app.js 全局出口负责提示与记录 redirectUrl。
 */
'use strict'

const request = require('../utils/request')
const emitter = require('../utils/emitter')
const { STORAGE_KEYS } = require('../utils/config')
const codes = require('../constants/codes')
const env = require('../config/env')
const mock = require('./mock')

/** 进行中的刷新 Promise（单飞核心：非空即表示已有一次刷新在途） */
let refreshInFlight = null

// ==================== 会话快照（本地） ====================

/**
 * 把登录响应写入本地会话快照。
 *
 * @param {object} data API-C-001/002 响应 data
 * @param {object} [data.userInfo] 用户概要（refresh 响应无此字段，保留旧值）
 * @param {boolean} [data.realnameVerified] 是否已实名（refresh 响应无此字段，保留旧值）
 * @returns {void}
 * @private
 */
function saveSession(data) {
  const prev = wx.getStorageSync(STORAGE_KEYS.SESSION) || {}
  const userInfo = data.userInfo || prev.userInfo || {}
  const session = {
    userId: userInfo.userId || prev.userId || '',
    userNo: userInfo.userNo || prev.userNo || '',
    nickname: userInfo.nickname || prev.nickname || '',
    avatarUrl: userInfo.avatarUrl || prev.avatarUrl || '',
    realnameVerified:
      typeof data.realnameVerified === 'boolean' ? data.realnameVerified : !!prev.realnameVerified,
    loginAt: prev.loginAt || new Date().toISOString(),
  }
  wx.setStorageSync(STORAGE_KEYS.SESSION, session)
}

/**
 * 清除本地会话快照（不动 tokens，tokens 由 request.clearTokens 负责）。
 *
 * @returns {void}
 * @private
 */
function clearSessionStorage() {
  wx.removeStorageSync(STORAGE_KEYS.SESSION)
}

/**
 * 读本地会话快照（非网络请求）。
 *
 * @returns {{userId: string, userNo: string, hasToken: boolean, realnameVerified: boolean, nickname: string, avatarUrl: string}} 会话快照
 */
function getSession() {
  const raw = wx.getStorageSync(STORAGE_KEYS.SESSION) || {}
  return {
    userId: raw.userId || '',
    userNo: raw.userNo || '',
    nickname: raw.nickname || '',
    avatarUrl: raw.avatarUrl || '',
    hasToken: !!request.getAccessToken(),
    realnameVerified: !!raw.realnameVerified,
  }
}

// ==================== 契约接口 ====================

/**
 * 微信登录：code 换登录态（API-C-001，POST /auth/wx-login，skipAuth）。
 *
 * 成功后写入双 token（storage）与 session 快照。isNewUser 由调用方消费
 * （引导完善资料，T04 使用）。
 *
 * @param {string} code `wx.login()` 取得的临时登录凭证（5 分钟有效、一次性）
 * @returns {Promise<object>} 登录响应 data（含 isNewUser / realnameVerified / userInfo）
 */
function wxLogin(code) {
  // T03 接线补齐：fixtures/auth.js#wxLogin 在 T02 已注册，但本函数缺少 mock 分支
  // （其它 13 组 services 均有），导致 useMock=true 时登录仍打真实网络。
  // mock 走同一成功链路（setTokens + saveSession），对页面/组件无感。
  if (env.useMock) return mock.resolve('auth.wxLogin', env.mockScene, { code: code })

  return request
    .request({ url: '/auth/wx-login', method: 'POST', data: { code: code }, skipAuth: true })
    .then(function (data) {
      request.setTokens(data.accessToken, data.refreshToken)
      saveSession(data)
      return data
    })
}

/**
 * 刷新令牌（API-C-002，POST /auth/refresh，skipAuth）。
 *
 * **内部单飞**：并发调用共享同一个在途 Promise，`/auth/refresh` 只会出现一次；
 * 成功后轮换写回双 token（后端旧 refreshToken 立即失效）。
 * 刷新成功后清空在途标记，下次过期可再次刷新。
 *
 * ⚠️ 页面禁止直接调用 —— 401 续期由 `utils/request.js` 统一编排。
 *
 * @param {string} [refreshToken] 刷新令牌；不传则取 storage 中的 refreshToken
 * @returns {Promise<object>} 刷新响应 data（新双 token + expiresIn）
 */
function refresh(refreshToken) {
  if (refreshInFlight) return refreshInFlight

  const token = refreshToken || wx.getStorageSync(STORAGE_KEYS.REFRESH_TOKEN) || ''
  if (!token) {
    return Promise.reject(
      new request.ApiError(
        codes.CODE_REFRESH_INVALID,
        codes.messageOf(codes.CODE_REFRESH_INVALID, ''),
        ''
      )
    )
  }

  refreshInFlight = request
    .request({
      url: '/auth/refresh',
      method: 'POST',
      data: { refreshToken: token },
      skipAuth: true,
      toastOnError: false,
    })
    .then(
      function (data) {
        // 轮换写回：新 accessToken + 新 refreshToken（旧 refreshToken 已失效）
        request.setTokens(data.accessToken, data.refreshToken)
        saveSession(data)
        refreshInFlight = null
        return data
      },
      function (error) {
        // 🟠-1 根因修复：失败副作用收口在这里——单飞 Promise 的 rejection handler
        // 天然**只执行一次**，无论并发多少个挂起请求方。清态 + auth:expired 广播
        // 都在此完成；utils/request.js 的 per-caller 回调只 rethrow、无副作用。
        refreshInFlight = null
        request.clearTokens()
        clearSessionStorage()
        emitter.emit('auth:expired', {
          traceId: (error && error.traceId) || '',
          url: '/auth/refresh',
        })
        throw error
      }
    )

  return refreshInFlight
}

/**
 * 确保存在可用 accessToken。
 *
 * - 已有 accessToken：直接返回；
 * - 无 accessToken 但有 refreshToken：触发一次 refresh（单飞）后返回新 accessToken；
 * - 两者皆无：reject（调用方应引导登录，T04 的 auth-sheet 负责）。
 *
 * @returns {Promise<string>} 可用的 accessToken
 */
function ensureToken() {
  const accessToken = request.getAccessToken()
  if (accessToken) return Promise.resolve(accessToken)

  if (!wx.getStorageSync(STORAGE_KEYS.REFRESH_TOKEN)) {
    return Promise.reject(
      new request.ApiError(codes.CODE_UNAUTHORIZED, codes.messageOf(codes.CODE_UNAUTHORIZED, ''), '')
    )
  }
  return refresh().then(function () {
    return request.getAccessToken()
  })
}

/**
 * 登出：清 tokens + session 快照 + 广播 auth:logout。
 *
 * @returns {void}
 */
function logout() {
  request.clearTokens()
  clearSessionStorage()
  const app = getApp()
  if (app && app.globalData && app.globalData.session) {
    app.globalData.session = getSession()
  }
  emitter.emit('auth:logout', {})
}

module.exports = {
  wxLogin,
  refresh,
  ensureToken,
  logout,
  getSession,
}
