/**
 * 统一网络层（微信原生 wx.request Promise 封装）。
 *
 * 对齐后端契约 docs/API-CONTRACT-MINIAPP.md §2：
 * - 统一 base URL（utils/config.js）+ 契约前缀 /api（调用时只写契约路径，如 /events）；
 * - 自动携带 Authorization: Bearer <accessToken>（storage key = accessToken）；
 * - 每次请求透传 X-Request-Id；需要幂等时传 X-Idempotency-Key；
 * - 统一处理 R<T> = { code, message, data, traceId }：code=0 才 resolve(data)；
 * - HTTP 401 或 code ∈ {40001, 40014} → 清登录态 + 提示（登录页待 T03 批次落地）；
 * - HTTP 429 或 code=40004 → 限流提示；
 * - 失败 reject ApiError（含 code / message / traceId），便于页面按码分支。
 */
const { API_BASE_URL, STORAGE_KEYS } = require('./config')
// T01-04：ApiError 已抽到 utils/api-error.js（全站唯一定义），此处仅做转发，保持导出名不变
const { ApiError, NETWORK_ERROR_CODE } = require('./api-error')

/** 契约前缀：C 端所有业务接口都在 /api 下 */
const API_PREFIX = '/api'

/** 业务码：成功 */
const CODE_SUCCESS = 0
/** 业务码：登录过期 */
const CODE_UNAUTHORIZED = 40001
/** 业务码：刷新令牌失效 */
const CODE_REFRESH_INVALID = 40014
/** 业务码：限流 */
const CODE_RATE_LIMITED = 40004

/**
 * 登录过期后的落地页。
 *
 * ⚠️ 现阶段登录页尚未落地，跳到不存在的 /pages/login/index 会报错，
 *    因此先跳首页 tab；登录页在 T03 批次落地后改为 '/pages/login/index'，
 *    并把下方跳转方式由 switchTab 改为 reLaunch。
 */
const LOGIN_FALLBACK_PAGE = '/pages/index/index'

// ==================== 登录态存取 ====================

function getAccessToken() {
  return wx.getStorageSync(STORAGE_KEYS.ACCESS_TOKEN) || ''
}

function setTokens(accessToken, refreshToken) {
  wx.setStorageSync(STORAGE_KEYS.ACCESS_TOKEN, accessToken)
  wx.setStorageSync(STORAGE_KEYS.REFRESH_TOKEN, refreshToken)
}

function clearTokens() {
  wx.removeStorageSync(STORAGE_KEYS.ACCESS_TOKEN)
  wx.removeStorageSync(STORAGE_KEYS.REFRESH_TOKEN)
}

// ==================== 内部工具 ====================

/** 客户端链路 ID：时间戳 + 随机段，够排查对账用即可 */
function newRequestId() {
  return (
    Date.now().toString(36) +
    Math.random().toString(36).slice(2, 10)
  )
}

/** 统一失败提示 */
function toastError(message) {
  wx.showToast({ title: message || '请求失败，请稍后重试', icon: 'none' })
}

/** 登录过期统一出口：清态 + 提示 + 回首页 tab */
function handleUnauthorized(traceId) {
  clearTokens()
  const app = getApp()
  if (app && app.globalData) {
    app.globalData.hasToken = false
  }
  wx.showToast({ title: '登录已过期，请重新登录', icon: 'none' })
  // 登录页落地后：改为 wx.reLaunch({ url: '/pages/login/index' })
  wx.switchTab({ url: LOGIN_FALLBACK_PAGE })
}

// ApiError 定义见 utils/api-error.js（T01-04 抽出，本文件不重复定义）

// ==================== 核心请求方法 ====================

/**
 * 发起契约请求。
 *
 * @param {object} options 请求选项
 * @param {string} options.url 契约路径（如 /events，不要自带 /api）
 * @param {string} [options.method] GET / POST / PUT / DELETE / PATCH，默认 GET
 * @param {object} [options.data] 查询参数或请求体
 * @param {string} [options.idempotencyKey] 幂等键（下单 24h / 留言 1h / 报名 10min）
 * @param {boolean} [options.toastOnError=true] 失败是否由本层弹 toast
 * @param {boolean} [options.skipAuth] 跳过 token 自动携带（如登录接口）
 * @returns {Promise<any>} 业务数据（R<T> 的 data 字段）
 */
function request(options) {
  const {
    url,
    method = 'GET',
    data,
    idempotencyKey,
    toastOnError = true,
    skipAuth = false,
  } = options || {}

  const header = {
    'content-type': 'application/json',
    'X-Request-Id': newRequestId(),
  }
  const token = getAccessToken()
  if (!skipAuth && token) {
    header.Authorization = 'Bearer ' + token
  }
  if (idempotencyKey) {
    header['X-Idempotency-Key'] = idempotencyKey
  }

  return new Promise((resolve, reject) => {
    wx.request({
      url: API_BASE_URL + API_PREFIX + url,
      method,
      data,
      header,
      success(res) {
        const statusCode = res.statusCode
        const body = res.data || {}
        const traceId = body.traceId || ''
        const code = typeof body.code === 'number' ? body.code : -1

        // 未认证：HTTP 401 或业务码 40001 / 40014
        if (statusCode === 401 || code === CODE_UNAUTHORIZED || code === CODE_REFRESH_INVALID) {
          handleUnauthorized(traceId)
          reject(new ApiError(code, body.message || '登录已过期，请重新登录', traceId))
          return
        }

        // 限流：HTTP 429 或业务码 40004
        if (statusCode === 429 || code === CODE_RATE_LIMITED) {
          if (toastOnError) toastError(body.message || '操作过于频繁，请稍后再试')
          reject(new ApiError(code, body.message || '操作过于频繁，请稍后再试', traceId))
          return
        }

        // 非 2xx：统一文案，不向用户暴露内部细节
        if (statusCode < 200 || statusCode >= 300) {
          const message = statusCode >= 500 ? '系统繁忙，请稍后重试' : '请求失败，请稍后重试'
          if (toastOnError) toastError(message)
          reject(new ApiError(code, message, traceId))
          return
        }

        // 业务失败（HTTP 200 但 code != 0）
        if (code !== CODE_SUCCESS) {
          if (toastOnError) toastError(body.message)
          reject(new ApiError(code, body.message, traceId))
          return
        }

        resolve(body.data)
      },
      fail() {
        const message = '网络异常，请检查网络后重试'
        if (toastOnError) toastError(message)
        reject(new ApiError(NETWORK_ERROR_CODE, message, ''))
      },
    })
  })
}

// ==================== 便捷封装 ====================

/** GET（查询参数走 data） */
function get(url, params) {
  return request({ url, method: 'GET', data: params })
}

/** POST（需要幂等时传 idempotencyKey） */
function post(url, body, idempotencyKey) {
  return request({ url, method: 'POST', data: body, idempotencyKey })
}

/** PUT */
function put(url, body) {
  return request({ url, method: 'PUT', data: body })
}

/** DELETE */
function del(url) {
  return request({ url, method: 'DELETE' })
}

module.exports = {
  request,
  get,
  post,
  put,
  del,
  setTokens,
  clearTokens,
  getAccessToken,
  ApiError,
}
