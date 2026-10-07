/**
 * 统一错误对象（T01-04，T01 缺陷修复 D-4 补充状态判定）。
 *
 * 从 `utils/request.js` 抽出的原因：错误对象的形状会被 services / behaviors / 页面共同依赖，
 * 放在网络层内部会迫使各层反过来 require 网络层，形成不必要的耦合；
 * 抽出后 `ApiError` 成为全站唯一的业务错误契约。
 *
 * 约定：
 * - `code`：业务码（来自契约第 3 章错误码总表）；**网络层失败统一为 -1**（服务端未参与，无业务码）；
 * - `message`：可直接 toast 的用户可见文案（后端漏传时由 `constants/codes.js` 兜底）；
 * - `traceId`：服务端链路 ID，排障时提供给客服；
 * - `httpStatus`：HTTP 状态码（**可选**，由 T02-01 的 `request.js` 透传进来）。
 *   之所以要带 HTTP 状态：契约里「鉴权失败」「限流」是**双通道**表达的
 *   —— 既可能是 HTTP 401 / 429，也可能是 HTTP 200 + 业务码 40001 / 40004，
 *   只认其中一个通道都会漏判。
 *
 * 状态判定（`isExpired` / `isRealnameRequired` / `isRateLimited`）**只在本类上提供**，
 * `constants/codes.js` 只保留码常量 —— 判定口径唯一，避免两处漂移。
 * 这三个方法直接对应 T02-03 要订阅的三个全局事件：
 *
 * | 方法                    | 对应事件              | 命中条件                          |
 * |-------------------------|-----------------------|-----------------------------------|
 * | `isExpired()`           | `auth:expired`        | 40001 / 40014 或 HTTP 401         |
 * | `isRealnameRequired()`  | `auth:need-realname`  | 40110                             |
 * | `isRateLimited()`       | `rate:limited`        | 40004 或 HTTP 429                 |
 */
'use strict'

const codes = require('../constants/codes')

/** 网络层失败专用业务码（服务端未参与） */
const NETWORK_ERROR_CODE = -1

/** HTTP 状态码：未认证（与业务码 40001 / 40014 等价表达） */
const HTTP_UNAUTHORIZED = 401

/** HTTP 状态码：限流（与业务码 40004 等价表达） */
const HTTP_TOO_MANY_REQUESTS = 429

/**
 * 请求失败异常：页面 catch 后可按 code 分支（如 40303 部分库存失败）。
 */
class ApiError extends Error {
  /**
   * @param {number} code 业务错误码（网络层失败为 -1）
   * @param {string} message 提示文案
   * @param {string} traceId 服务端链路 ID
   * @param {number} [httpStatus] HTTP 状态码（T02-01 起由 request.js 透传，缺省为 0）
   */
  constructor(code, message, traceId, httpStatus) {
    super(message || '请求失败')
    this.name = 'ApiError'
    this.code = code
    this.message = message || '请求失败'
    this.traceId = traceId || ''
    this.httpStatus = typeof httpStatus === 'number' ? httpStatus : 0
  }

  /**
   * 是否为网络层失败（无服务端参与）。
   *
   * @returns {boolean} true 表示网络异常，而非业务拒绝
   */
  isNetworkError() {
    return this.code === NETWORK_ERROR_CODE
  }

  /**
   * 是否为响应格式异常（HTTP 有响应，但响应体不是契约 R<T> 结构，如网关返回 HTML）。
   *
   * T02-01 新增：与 `isNetworkError()`（-1）区分——
   * 401 / 429 的空响应体现在会透传 httpStatus 并命中 `isExpired()` / `isRateLimited()`，
   * 不再落在本码上（T01 复验缺陷 D-4R 根因修复）。
   *
   * @returns {boolean} true 表示响应体不可解析
   */
  isResponseFormatError() {
    return this.code === codes.CODE_RESPONSE_FORMAT
  }

  /**
   * 是否为登录失效（对应 `auth:expired`）。
   *
   * 命中：业务码 40001 / 40014，或 HTTP 401。
   *
   * @returns {boolean} true 表示需要清登录态或触发静默续期
   */
  isExpired() {
    return (
      this.code === codes.CODE_UNAUTHORIZED ||
      this.code === codes.CODE_REFRESH_INVALID ||
      this.httpStatus === HTTP_UNAUTHORIZED
    )
  }

  /**
   * 是否为「未实名」门槛拦截（对应 `auth:need-realname`）。
   *
   * 命中：业务码 40110（PRD Q6：购票 / 退款 / 通行证均需实名）。
   *
   * @returns {boolean} true 表示需要引导实名
   */
  isRealnameRequired() {
    return this.code === codes.CODE_NEED_REALNAME
  }

  /**
   * 是否为限流（对应 `rate:limited`）。
   *
   * 命中：业务码 40004，或 HTTP 429。
   *
   * @returns {boolean} true 表示被限流（T02-03 保证同一波限流只弹一次 toast）
   */
  isRateLimited() {
    return (
      this.code === codes.CODE_RATE_LIMITED || this.httpStatus === HTTP_TOO_MANY_REQUESTS
    )
  }

  /**
   * 是否为越权（资源归属校验失败，业务码 40003）。
   *
   * @returns {boolean} true 表示越权访问他人资源
   */
  isForbidden() {
    return this.code === codes.CODE_FORBIDDEN
  }

  /**
   * 转字符串：便于 Console 与日志打印。
   *
   * @returns {string} 形如 `ApiError(40303): xxx（traceId=yyy）`
   */
  toString() {
    const trace = this.traceId ? '（traceId=' + this.traceId + '）' : ''
    return 'ApiError(' + this.code + '): ' + this.message + trace
  }
}

/**
 * 构造网络层失败的 ApiError。
 *
 * @param {string} [message] 提示文案
 * @returns {ApiError} code 为 -1 的错误对象
 */
function networkError(message) {
  return new ApiError(NETWORK_ERROR_CODE, message || '网络异常，请检查网络后重试', '')
}

module.exports = {
  ApiError,
  NETWORK_ERROR_CODE,
  HTTP_UNAUTHORIZED,
  HTTP_TOO_MANY_REQUESTS,
  networkError,
}
