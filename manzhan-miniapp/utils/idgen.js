/**
 * 标识生成器（T01-04）。
 *
 * 用途：
 * - `uuid()`：生成 36 位 UUIDv4 形态字符串，用于契约请求头 `X-Request-Id`（§2.7）
 *   与幂等键 `X-Idempotency-Key`（§2.5）；
 * - `idemKey(scope)`：按业务作用域生成幂等键。
 *
 * ⚠️ 生命周期约定（由 T02-05 落地持有机制，本文件已预留语义接缝）：
 *
 * | 业务动作 | 生成时机           | 失效时机                     |
 * |----------|--------------------|------------------------------|
 * | 创建订单 | 打开结算确认弹层时 | 下单成功 / 明确业务拒绝       |
 * | 发布留言 | 打开留言输入框时   | 发布成功 / 被限流或敏感词拒绝 |
 * | 提交报名 | 打开报名表单时     | 提交成功 / 明确拒绝           |
 * | 文件上传 | 选择文件时         | 上传成功                     |
 *
 * 即：**同一份表单内的多次重试必须复用同一个 key**，不可以每次点击都 new 一个。
 */
'use strict'

/** UUID 模板：8-4-4-4-12，版本位固定为 4 */
const UUID_TEMPLATE = 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'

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
 * 生成幂等键。
 *
 * 形态：`{scope}_{时间戳36进制}_{16位随机}`，保证同 scope 下可读、可追溯，
 * 且天然不跨表单重复（每次调用即「生成时机」）。
 *
 * @param {string} [scope] 业务作用域，如 'order' / 'message' / 'signup' / 'file'
 * @returns {string} 幂等键字符串
 */
function idemKey(scope) {
  const prefix = scope || 'idem'
  return prefix + '_' + Date.now().toString(36) + '_' + randomHex(16)
}

module.exports = {
  uuid,
  idemKey,
  randomHex,
}
