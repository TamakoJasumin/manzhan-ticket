/**
 * 统一网络层（微信原生 wx.request Promise 封装）。
 *
 * 对齐后端契约 docs/API-CONTRACT-MINIAPP.md §2：
 * - 统一 base URL（config/env.js）+ 契约前缀 /api（调用时只写契约路径，如 /events）；
 * - 自动携带 Authorization: Bearer <accessToken>（storage key = accessToken）；
 * - 契约头（T02-01）：X-Request-Id（36 位 UUID）、X-Client-Version、X-Channel: MINIAPP、
 *   content-type: application/json;charset=UTF-8；X-Trace-Id 优先取响应头存储；
 * - 需要幂等时传 X-Idempotency-Key（键的生成/持有统一走 utils/idgen.js）；
 * - 统一处理 R<T> = { code, message, data, traceId }：code=0 才 resolve(data)；
 * - HTTP 401 / code=40001 → **先静默续期再重放一次**（T02-02 单飞队列，页面无感）；
 *   续期真失败（40014 等）→ 清态 + emit('auth:expired')，由 app.js 全局出口提示；
 * - HTTP 429 / code=40004 → emit('rate:limited')，由 app.js 限流节流 toast（防连击轰炸）；
 * - code=40110 → emit('auth:need-realname')，由 app.js 记录 redirectUrl 供实名页回跳；
 * - 失败 reject ApiError（含 code / message / traceId / httpStatus），便于页面按码分支。
 *
 * 向后兼容承诺（T02-01）：`request / get / post / put / del / setTokens / clearTokens /
 * getAccessToken / ApiError` 导出名与 `post(url, body, idempotencyKey)` 三参签名均不变。
 */
'use strict'

const { API_BASE_URL, STORAGE_KEYS } = require('./config')
const env = require('../config/env')
const { ApiError, NETWORK_ERROR_CODE } = require('./api-error')
const codes = require('../constants/codes')
const emitter = require('./emitter')
const idgen = require('./idgen')

/** 契约前缀：C 端所有业务接口都在 /api 下 */
const API_PREFIX = '/api'

/** 单请求超时（毫秒），契约 §2.2 弱网兜底（T02-01） */
const REQUEST_TIMEOUT = 15000

/** 错误 toast 节流窗口（毫秒）：弱网下并发请求同时失败只弹一次（T02-01） */
const TOAST_THROTTLE_MS = 2000

/** 最近一次错误 toast 时间戳（节流用） */
let lastErrorToastAt = 0

/**
 * auth:expired 广播去重窗口（毫秒）。
 *
 * 根因修复：续期链路（401 → refresh 失败）的清态+广播已下沉到 services/auth.js
 * 的 refresh() 单飞失败回调（单飞 Promise 的 rejection handler 天然只执行一次）。
 * 本窗口只为「业务请求直连 401/40014」这类不经过 refresh 的路径兜底——
 * 并发 N 个请求同时收到直连 401/40014 时，同波只广播一次。
 */
const EXPIRED_EMIT_DEDUP_MS = 800

/** 最近一次 auth:expired 广播时间戳（去重用） */
let lastExpiredEmitAt = 0

/** 最近一次响应携带的 X-Trace-Id（响应头优先，便于排障对账） */
let lastTraceId = ''

// ==================== 登录态存取 ====================

/**
 * 取 accessToken。
 *
 * @returns {string} 空串表示无 token
 */
function getAccessToken() {
  return wx.getStorageSync(STORAGE_KEYS.ACCESS_TOKEN) || ''
}

/**
 * 取 refreshToken（内部用）。
 *
 * @returns {string} 空串表示无 refreshToken
 */
function getRefreshToken() {
  return wx.getStorageSync(STORAGE_KEYS.REFRESH_TOKEN) || ''
}

/**
 * 写入双 token（登录 / 刷新成功后由 services/auth.js 调用）。
 *
 * @param {string} accessToken 访问令牌
 * @param {string} refreshToken 刷新令牌
 * @returns {void}
 */
function setTokens(accessToken, refreshToken) {
  wx.setStorageSync(STORAGE_KEYS.ACCESS_TOKEN, accessToken)
  wx.setStorageSync(STORAGE_KEYS.REFRESH_TOKEN, refreshToken)
}

/**
 * 清除双 token（登出 / 续期失败）。
 *
 * @returns {void}
 */
function clearTokens() {
  wx.removeStorageSync(STORAGE_KEYS.ACCESS_TOKEN)
  wx.removeStorageSync(STORAGE_KEYS.REFRESH_TOKEN)
}

// ==================== 内部工具 ====================

/**
 * 统一失败提示（带节流：TOAST_THROTTLE_MS 窗口内只弹一次，防弱网连击轰炸）。
 *
 * @param {string} message 提示文案
 * @returns {void}
 */
function toastErrorThrottled(message) {
  const now = Date.now()
  if (now - lastErrorToastAt < TOAST_THROTTLE_MS) return
  lastErrorToastAt = now
  wx.showToast({ title: message || '请求失败，请稍后重试', icon: 'none' })
}

/**
 * 广播 auth:expired（带同波去重）。
 *
 * ⚠️ 续期链路（401 → refresh 失败）不要走这里——该场景的清态+广播
 * 收口在 services/auth.js#refresh() 的单飞失败回调（天然恰好一次）。
 *
 * @param {object} payload 事件载荷 { traceId, url }
 * @returns {void}
 */
function emitAuthExpiredOnce(payload) {
  const now = Date.now()
  if (now - lastExpiredEmitAt < EXPIRED_EMIT_DEDUP_MS) return
  lastExpiredEmitAt = now
  emitter.emit('auth:expired', payload)
}

/**
 * 从响应头取 X-Trace-Id（微信返回的 header 键大小写不保证，做不区分大小写查找）。
 *
 * @param {object} header 响应头对象
 * @returns {string} traceId（可空串）
 */
function pickTraceIdFromHeader(header) {
  if (!header) return ''
  const keys = Object.keys(header)
  for (let i = 0; i < keys.length; i++) {
    if (keys[i].toLowerCase() === 'x-trace-id') {
      const value = header[keys[i]]
      return typeof value === 'string' ? value : ''
    }
  }
  return ''
}

/**
 * 规整请求参数（补默认值，统一出口）。
 *
 * @param {object} options 调用方传入的选项
 * @returns {object} 规整后的选项
 */
function normalizeOptions(options) {
  const opts = options || {}
  return {
    url: opts.url,
    method: opts.method || 'GET',
    data: opts.data,
    idempotencyKey: opts.idempotencyKey,
    toastOnError: opts.toastOnError !== false,
    skipAuth: !!opts.skipAuth,
    /** 来源动作（可选）：40110 实名门槛时随事件透出，供 redirectUrl 记录「来源动作」 */
    action: opts.action || '',
  }
}

// ==================== 核心请求（单次 HTTP 交换 + 状态分类） ====================

/**
 * 发起一次 HTTP 交换并对响应做状态分类。
 *
 * @param {object} opts 规整后的请求选项
 * @param {boolean} isRetry 是否为 401 续期后的重放
 * @returns {Promise<any>} 业务数据（R<T> 的 data 字段）
 * @private
 */
function attempt(opts, isRetry) {
  return new Promise((resolve, reject) => {
    const header = {
      'content-type': 'application/json;charset=UTF-8',
      'X-Request-Id': idgen.uuid(),
      'X-Client-Version': env.CLIENT_VERSION,
      'X-Channel': 'MINIAPP',
    }
    const token = getAccessToken()
    if (!opts.skipAuth && token) {
      header.Authorization = 'Bearer ' + token
    }
    if (opts.idempotencyKey) {
      header['X-Idempotency-Key'] = opts.idempotencyKey
    }

    wx.request({
      url: API_BASE_URL + API_PREFIX + opts.url,
      method: opts.method,
      data: opts.data,
      header,
      timeout: REQUEST_TIMEOUT,
      success(res) {
        const statusCode = res.statusCode
        // X-Trace-Id 优先取响应头并存储（T02-01），响应体内 traceId 兜底
        const headerTraceId = pickTraceIdFromHeader(res.header)
        if (headerTraceId) lastTraceId = headerTraceId
        const body = res.data && typeof res.data === 'object' ? res.data : {}
        const traceId = (typeof body.traceId === 'string' && body.traceId) || headerTraceId
        const hasBizCode = typeof body.code === 'number'
        // 响应体无业务码时按 HTTP 通道补码：401→40001、429→40004，其余归 -2（响应格式异常）；
        // 不再复用 -1（网络不通），保证「空体 401」能被 isExpired() 识别（T01 缺陷 D-4R 修复）
        const code = hasBizCode
          ? body.code
          : statusCode === 401
            ? codes.CODE_UNAUTHORIZED
            : statusCode === 429
              ? codes.CODE_RATE_LIMITED
              : codes.CODE_RESPONSE_FORMAT

        // ---- 刷新令牌已失效（40014）：终局，不再尝试续期 ----
        // skipAuth 请求（登录/刷新本身）不在此广播；非 skipAuth 的清态+广播走
        // emitAuthExpiredOnce（同波并发去重）。续期链路的失败广播在 services/auth.js
        // 的 refresh() 单飞失败回调中（天然只执行一次），本分支不与之重复。
        if (code === codes.CODE_REFRESH_INVALID) {
          if (!opts.skipAuth) {
            clearTokens()
            emitAuthExpiredOnce({ traceId, url: opts.url })
          }
          reject(
            new ApiError(
              codes.CODE_REFRESH_INVALID,
              codes.messageOf(codes.CODE_REFRESH_INVALID, body.message),
              traceId,
              statusCode
            )
          )
          return
        }

        // ---- 未认证（HTTP 401 或 40001）：进入静默续期 + 重放一次 ----
        if (statusCode === 401 || code === codes.CODE_UNAUTHORIZED) {
          const error = new ApiError(
            codes.CODE_UNAUTHORIZED,
            codes.messageOf(codes.CODE_UNAUTHORIZED, body.message),
            traceId,
            statusCode
          )
          if (!opts.skipAuth && !isRetry && getRefreshToken()) {
            // 标记「可续期重试」，交给 request() 外层统一走单飞续期
            error.__authRetryable = true
            reject(error)
            return
          }
          // 无法续期（未登录 / 已重放过 / skipAuth）：清态 + 广播（去重），由 app.js 全局出口处理
          if (!opts.skipAuth) {
            clearTokens()
            emitAuthExpiredOnce({ traceId, url: opts.url })
          }
          reject(error)
          return
        }

        // ---- 限流（HTTP 429 或 40004）：只广播，toast 由 app.js 节流出口统一弹 ----
        if (statusCode === 429 || code === codes.CODE_RATE_LIMITED) {
          const message = codes.messageOf(codes.CODE_RATE_LIMITED, body.message)
          emitter.emit('rate:limited', { message, traceId, url: opts.url })
          reject(new ApiError(code, message, traceId, statusCode))
          return
        }

        // ---- 其他非 2xx：统一文案，不向用户暴露内部细节 ----
        if (statusCode < 200 || statusCode >= 300) {
          // 响应体非契约 R<T>（网关改写 HTML 等）：用 -2 专用兜底文案；
          // 其余按状态段给笼统文案
          const message =
            code === codes.CODE_RESPONSE_FORMAT
              ? codes.messageOf(codes.CODE_RESPONSE_FORMAT, '')
              : statusCode >= 500
                ? '系统繁忙，请稍后重试'
                : '请求失败，请稍后重试'
          if (opts.toastOnError) toastErrorThrottled(message)
          reject(new ApiError(code, message, traceId, statusCode))
          return
        }

        // ---- 业务失败（HTTP 200 但 code != 0）----
        if (code !== codes.CODE_SUCCESS) {
          const message = codes.messageOf(code, body.message)
          if (opts.toastOnError) toastErrorThrottled(message)
          // 未实名门槛（40110）：额外广播事件，app.js 记录 redirectUrl 供实名页回跳重放
          if (code === codes.CODE_NEED_REALNAME) {
            emitter.emit('auth:need-realname', {
              message,
              traceId,
              url: opts.url,
              action: opts.action,
            })
          }
          reject(new ApiError(code, message, traceId, statusCode))
          return
        }

        resolve(body.data)
      },
      fail() {
        // 网络不通（超时 / 断网 / DNS）：-1，与「响应格式异常」(-2) 严格区分
        const message = '网络异常，请检查网络后重试'
        if (opts.toastOnError) toastErrorThrottled(message)
        reject(new ApiError(NETWORK_ERROR_CODE, message, ''))
      },
    })
  })
}

// ==================== 对外主入口（含 401 单飞续期 + 重放） ====================

/**
 * 发起契约请求（T02-02：401 先静默续期再重放一次，页面无感）。
 *
 * 续期单飞由 services/auth.js#refresh() 保证：并发 401 中只有首个触发一次
 * /auth/refresh，其余挂起等待；成功后各业务请求换新 token 各重放一次（原 promise
 * 直接 resolve，页面侧零感知）；失败则清态 + emit('auth:expired') 走全局出口。
 *
 * @param {object} options 请求选项
 * @param {string} options.url 契约路径（如 /events，不要自带 /api）
 * @param {string} [options.method] GET / POST / PUT / DELETE / PATCH，默认 GET
 * @param {object} [options.data] 查询参数或请求体
 * @param {string} [options.idempotencyKey] 幂等键（下单 24h / 留言 1h / 报名 10min）
 * @param {boolean} [options.toastOnError=true] 失败是否由本层弹 toast
 * @param {boolean} [options.skipAuth] 跳过 token 自动携带（如登录接口）
 * @param {string} [options.action] 来源动作（可选，40110 事件透出用）
 * @returns {Promise<any>} 业务数据（R<T> 的 data 字段）
 */
function request(options) {
  const opts = normalizeOptions(options)

  return attempt(opts, false).then(
    undefined,
    function (error) {
      // 仅「可续期的 401」进入续期重放；其余错误原样上抛
      if (!(error && error.__authRetryable)) {
        throw error
      }
      // 惰性 require 打破 request → auth → request 的模块环（运行时两者均已加载）
      const auth = require('../services/auth')
      return auth.refresh().then(
        function () {
          // 重放一次：换新 token（attempt 内部重新读 storage），isRetry=true 保证不再二次续期
          return attempt(Object.assign({}, opts), true)
        },
        function (refreshError) {
          // 续期真失败（40014 等）：清态 + auth:expired 广播**已下沉**到
          // services/auth.js#refresh() 的单飞失败回调——单飞 Promise 的 rejection
          // handler 天然只执行一次，本 per-caller 回调只做语义转译与原样上抛，
          // 绝不再产生副作用（否则并发 N 个挂起请求会广播 N 次，🟠-1 缺陷根因）。
          if (refreshError && refreshError instanceof ApiError) {
            throw refreshError
          }
          throw new ApiError(
            codes.CODE_REFRESH_INVALID,
            codes.messageOf(codes.CODE_REFRESH_INVALID, ''),
            ''
          )
        }
      )
    }
  )
}

// ==================== 便捷封装 ====================

/**
 * GET（查询参数走 data）。
 *
 * @param {string} url 契约路径
 * @param {object} [params] 查询参数
 * @returns {Promise<any>} 业务数据
 */
function get(url, params) {
  return request({ url, method: 'GET', data: params })
}

/**
 * POST（需要幂等时传 idempotencyKey）。
 *
 * @param {string} url 契约路径
 * @param {object} [body] 请求体
 * @param {string} [idempotencyKey] 幂等键（X-Idempotency-Key）
 * @returns {Promise<any>} 业务数据
 */
function post(url, body, idempotencyKey) {
  return request({ url, method: 'POST', data: body, idempotencyKey })
}

/**
 * PUT。
 *
 * @param {string} url 契约路径
 * @param {object} [body] 请求体
 * @returns {Promise<any>} 业务数据
 */
function put(url, body) {
  return request({ url, method: 'PUT', data: body })
}

/**
 * DELETE。
 *
 * @param {string} url 契约路径
 * @returns {Promise<any>} 业务数据
 */
function del(url) {
  return request({ url, method: 'DELETE' })
}

/**
 * 取最近一次响应的 X-Trace-Id（响应头优先存储，排障对账用）。
 *
 * @returns {string} traceId（可空串）
 */
function getLastTraceId() {
  return lastTraceId
}

// ApiError 定义见 utils/api-error.js（T01-04 抽出，本文件不重复定义，仅转发导出）

module.exports = {
  request,
  get,
  post,
  put,
  del,
  setTokens,
  clearTokens,
  getAccessToken,
  getLastTraceId,
  ApiError,
}
