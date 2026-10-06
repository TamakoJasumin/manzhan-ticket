/**
 * 统一错误对象（T01-04）。
 *
 * 从 `utils/request.js` 抽出的原因：错误对象的形状会被 services / behaviors / 页面共同依赖，
 * 放在网络层内部会迫使各层反过来 require 网络层，形成不必要的耦合；
 * 抽出后 `ApiError` 成为全站唯一的业务错误契约。
 *
 * 约定：
 * - `code`：业务码（来自契约第 3 章错误码总表）；**网络层失败统一为 -1**（服务端未参与，无业务码）；
 * - `message`：可直接 toast 的用户可见文案（后端漏传时由 `constants/codes.js` 兜底）；
 * - `traceId`：服务端链路 ID，排障时提供给客服。
 */
'use strict'

/** 网络层失败专用业务码（服务端未参与） */
const NETWORK_ERROR_CODE = -1

/**
 * 请求失败异常：页面 catch 后可按 code 分支（如 40303 部分库存失败）。
 */
class ApiError extends Error {
  /**
   * @param {number} code 业务错误码（网络层失败为 -1）
   * @param {string} message 提示文案
   * @param {string} traceId 服务端链路 ID
   */
  constructor(code, message, traceId) {
    super(message || '请求失败')
    this.name = 'ApiError'
    this.code = code
    this.message = message || '请求失败'
    this.traceId = traceId || ''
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
  networkError,
}
