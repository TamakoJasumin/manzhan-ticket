/**
 * 标识生成器（T01-04 建档，T02-05 落地幂等键持有机制）。
 *
 * 用途：
 * - `uuid()`：生成 36 位 UUIDv4 形态字符串，用于契约请求头 `X-Request-Id`（§2.7）；
 * - `idemKey(scope[, ttlMs])`：按业务作用域生成幂等键，**作用域在持有期内重复调用
 *   返回同一个 key**（T02-05）；
 * - `releaseIdemKey(scope)` / `releaseAllIdemKeys()`：释放持有的幂等键，
 *   供页面/服务在「成功 / 明确业务拒绝」时调用，下一次 `idemKey(scope)` 生成新 key。
 *
 * ⚠️ 生命周期约定（与 README「幂等键生命周期」表同步维护）：
 *
 * | 业务动作 | 生成时机               | 复用范围               | 失效时机（release 时机）        |
 * |----------|------------------------|------------------------|--------------------------------|
 * | 创建订单 | 打开结算确认弹层时     | 同一弹层内所有重试     | 下单成功 / 明确业务拒绝         |
 * | 发布留言 | 打开留言输入框时       | 同一内容的一次提交     | 发布成功 / 被限流或敏感词拒绝   |
 * | 提交报名 | 打开报名表单时         | 同一份表单的多次重试   | 提交成功 / 明确拒绝             |
 * | 文件上传 | 选择文件时按 filePath 派生 | 同一文件重传       | 上传成功                        |
 *
 * 即：**同一份表单内的多次重试必须复用同一个 key**，不可以每次点击都 new 一个；
 * 网络类失败（-1）不算「明确拒绝」，key 保持持有以便原样重试。
 */
'use strict'

/** UUID 模板：8-4-4-4-12，版本位固定为 4 */
const UUID_TEMPLATE = 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'

/**
 * 已持有的幂等键表：scope → { key, createdAt }。
 *
 * 内存态即可：幂等键的作用域生命周期与页面会话一致（弹层/表单关闭即释放），
 * 无需持久化到 storage。
 */
const heldKeys = {}

/**
 * 生成一位十六进制随机字符。
 *
 * @returns {string} '0'~'f' 之一
 */
function randomHexChar() {
  return Math.floor(Math.random() * 16).toString(16)
}

/**
 * 生成指定长度的随机十六进制串。
 *
 * @param {number} length 期望长度
 * @returns {string} 随机十六进制串
 */
function randomHex(length) {
  let result = ''
  for (let i = 0; i < length; i++) {
    result += randomHexChar()
  }
  return result
}

/**
 * 生成 36 位 UUIDv4 形态字符串（版本位 4、变体位 8~b）。
 *
 * @returns {string} 如 'f47ac10b-58cc-4372-a567-0e02b2c3d479'（长度固定 36）
 */
function uuid() {
  return UUID_TEMPLATE.replace(/[xy]/g, function (char) {
    const random = Math.floor(Math.random() * 16)
    // 'y' 位：变体必须是 10xx，即 8 / 9 / a / b
    const value = char === 'x' ? random : (random & 0x3) | 0x8
    return value.toString(16)
  })
}

/**
 * 取（或生成）某作用域的幂等键。
 *
 * 持有语义（T02-05）：
 * - 同一 `scope` 在持有期内重复调用 → **返回同一个 key**（连点重试不会重复扣减库存/重复创建）；
 * - 持有超过 `ttlMs` 后再调用 → 视为持有过期，生成新 key 并重新起算（防止页面
 *   长期不释放导致 key 泄漏，TTL 与后端幂等窗口对齐：下单 24h / 留言 1h / 报名 10min）；
 * - `releaseIdemKey(scope)` 后再调用 → 生成新 key。
 *
 * @param {string} [scope] 业务作用域，如 'order' / 'message' / 'signup' / 'file:<filePath>'
 * @param {number} [ttlMs] 持有时效（毫秒），不传 = 不自动过期，仅显式 release
 * @returns {string} 幂等键字符串
 */
function idemKey(scope, ttlMs) {
  const name = scope || 'idem'
  const now = Date.now()
  const held = heldKeys[name]
  if (held) {
    const expired = typeof ttlMs === 'number' && ttlMs > 0 && now - held.createdAt >= ttlMs
    if (!expired) return held.key
  }
  const fresh = name + '_' + now.toString(36) + '_' + randomHex(16)
  heldKeys[name] = { key: fresh, createdAt: now }
  return fresh
}

/**
 * 释放某作用域的幂等键（页面在「成功 / 明确业务拒绝」时调用）。
 *
 * @param {string} [scope] 业务作用域；与 idemKey 的 scope 一致
 * @returns {void}
 */
function releaseIdemKey(scope) {
  delete heldKeys[scope || 'idem']
}

/**
 * 释放全部已持有幂等键（登出 / 页面栈整体销毁等兜底场景）。
 *
 * @returns {void}
 */
function releaseAllIdemKeys() {
  Object.keys(heldKeys).forEach(function (name) {
    delete heldKeys[name]
  })
}

module.exports = {
  uuid,
  idemKey,
  releaseIdemKey,
  releaseAllIdemKeys,
  randomHex,
}
