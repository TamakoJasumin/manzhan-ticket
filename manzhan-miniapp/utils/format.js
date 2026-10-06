/**
 * 展示层格式化工具（T01-04）。
 *
 * 纪律：
 * - **金额一律分进元出**：后端所有金额字段单位是「分」（契约 §2.1），
 *   全站只有本文件的 `fen2yuan` 允许做 `/100`，其它任何地方禁止再写一遍；
 * - **时间不得产生时区偏移**：后端返回的时间串不带时区（如 `2026-11-15 09:00:00`），
 *   必须按原字面量展示，不能被浏览器/小程序的本地时区解释挪走；
 * - **敏感信息脱敏**：PRD §9 实名合规要求列表页展示脱敏值，如 `110***********1234`。
 */
'use strict'

/** 默认兜底文案：格式化失败时的占位 */
const EMPTY_TEXT = ''

/**
 * 补零到两位。
 *
 * @param {number} value 待补零的数值
 * @returns {string} 两位字符串，如 7 → '07'
 */
function pad2(value) {
  return value < 10 ? '0' + value : String(value)
}

/**
 * 将输入解析为 Date，**不引入时区偏移**。
 *
 * 处理策略：
 * - `YYYY-MM-DD HH:mm:ss` 这类「空格分隔」串在 iOS Safari / iOS WebView 上不被 `Date`
 *   接受（返回 Invalid Date），必须先把 `-` 换成 `/`；
 * - 已带时区信息的 ISO 串（`Z` 或 `+08:00`）保持原样交给宿主解析；
 * - 无时区的 ISO 串（`2026-11-15T09:00:00`）按 ECMAScript 规范当作本地时间，
 *   与服务端「不带时区即按展示时区理解」的口径一致；
 * - 毫秒去掉小数部分，避免不同宿主解析差异。
 *
 * @param {string|number|Date} input 输入值
 * @returns {Date|null} 解析成功返回 Date，失败返回 null
 */
function parseDate(input) {
  if (input === null || input === undefined || input === '') return null
  if (input instanceof Date) {
    return isNaN(input.getTime()) ? null : input
  }
  if (typeof input === 'number') {
    const date = new Date(input)
    return isNaN(date.getTime()) ? null : date
  }

  let text = String(input).trim()
  if (!text) return null

  // 去掉毫秒小数部分（如 2026-11-15 09:00:00.000）
  text = text.replace(/\.\d+/, '')

  // 已显式携带时区者不改写（避免二次偏移）
  if (/(Z|[+-]\d{2}:?\d{2})$/.test(text)) {
    const tzDate = new Date(text)
    return isNaN(tzDate.getTime()) ? null : tzDate
  }

  // 「空格分隔」与「T 分隔」统一换成 iOS 也能吃的斜杠格式
  // 例：2026-11-15 09:00:00 → 2026/11/15 09:00:00
  const iosSafe = text.replace('T', ' ').replace(/-/g, '/')
  const date = new Date(iosSafe)
  return isNaN(date.getTime()) ? null : date
}

/**
 * 金额：分 → 元字符串（**全站唯一允许的 /100 之处**）。
 *
 * 守卫约定（返回值**必定**是可直接展示的两位小数字符串，绝不出现 NaN / Infinity 字面量）：
 * - `NaN` / `±Infinity` / 非数字 → 归一为 `'0.00'`。这些值来自脏数据或计算溢出，
 *   与其把 `Infinity` 印在价格位上，不如显示 0 元并让问题在别处暴露；
 * - **负号保留**（不做 `Math.abs` 归一）：业务上金额不应为负，一旦出现就是订单/优惠计算有 bug，
 *   保留负号可以让缺陷在 UI 上立刻可见，取绝对值反而会把 bug 抹平；
 * - `-0` / 极小的负数（如 -0.4 分）统一归一为 `'0.00'`，避免出现 `-0.00` 这种刺眼形态。
 *
 * @param {number|string} fen 金额（分）
 * @returns {string} 两位小数的元字符串，如 5600 → '56.00'、32800 → '328.00'
 */
function fen2yuan(fen) {
  const value = Number(fen)
  if (!isFinite(value)) return '0.00'

  const text = (value / 100).toFixed(2)
  // 归一 -0.00：toFixed 会把 -0.4 之类输出成 '-0.00'
  return text === '-0.00' ? '0.00' : text
}

/**
 * 金额：分 → 带 ¥ 前缀的展示串。
 *
 * @param {number|string} fen 金额（分）
 * @returns {string} 如 5600 → '¥56.00'
 */
function yuan(fen) {
  return '¥' + fen2yuan(fen)
}

/**
 * 日期时间格式化：`YYYY-MM-DD HH:mm`。
 *
 * @param {string|number|Date} input 输入时间
 * @param {string} [fallback] 解析失败时的兜底文案
 * @returns {string} 如 '2026-11-15 09:00'
 */
function dateTime(input, fallback) {
  const date = parseDate(input)
  if (!date) return fallback === undefined ? EMPTY_TEXT : fallback
  return (
    date.getFullYear() +
    '-' +
    pad2(date.getMonth() + 1) +
    '-' +
    pad2(date.getDate()) +
    ' ' +
    pad2(date.getHours()) +
    ':' +
    pad2(date.getMinutes())
  )
}

/**
 * 日期时间格式化（含秒）：`YYYY-MM-DD HH:mm:ss`。
 *
 * @param {string|number|Date} input 输入时间
 * @param {string} [fallback] 解析失败时的兜底文案
 * @returns {string} 如 '2026-11-15 09:00:00'
 */
function dateTimeSec(input, fallback) {
  const date = parseDate(input)
  if (!date) return fallback === undefined ? EMPTY_TEXT : fallback
  return dateTime(input, fallback) + ':' + pad2(date.getSeconds())
}

/**
 * 日期格式化：`YYYY-MM-DD`。
 *
 * @param {string|number|Date} input 输入时间
 * @param {string} [fallback] 解析失败时的兜底文案
 * @returns {string} 如 '2026-11-15'
 */
function date(input, fallback) {
  const date = parseDate(input)
  if (!date) return fallback === undefined ? EMPTY_TEXT : fallback
  return date.getFullYear() + '-' + pad2(date.getMonth() + 1) + '-' + pad2(date.getDate())
}

/**
 * 时间格式化：`HH:mm`。
 *
 * @param {string|number|Date} input 输入时间
 * @param {string} [fallback] 解析失败时的兜底文案
 * @returns {string} 如 '09:00'
 */
function time(input, fallback) {
  const date = parseDate(input)
  if (!date) return fallback === undefined ? EMPTY_TEXT : fallback
  return pad2(date.getHours()) + ':' + pad2(date.getMinutes())
}

/**
 * 手机号脱敏：保留前 3 位与后 4 位。
 *
 * @param {string} phone 手机号
 * @returns {string} 如 '13800008888' → '138****8888'
 */
function maskPhone(phone) {
  const text = String(phone === null || phone === undefined ? '' : phone).trim()
  if (text.length <= 7) return text
  return text.slice(0, 3) + '****' + text.slice(-4)
}

/**
 * 证件号脱敏：保留前 3 位与后 4 位，中间全部打星。
 *
 * 对齐 PRD §9：`110101199003071234` → `110***********1234`。
 *
 * @param {string} idCard 证件号
 * @returns {string} 脱敏后的证件号
 */
function maskIdCard(idCard) {
  const text = String(idCard === null || idCard === undefined ? '' : idCard).trim()
  if (!text) return EMPTY_TEXT
  if (text.length <= 7) return text
  const stars = new Array(text.length - 7 + 1).join('*')
  return text.slice(0, 3) + stars + text.slice(-4)
}

/**
 * 姓名脱敏：保留姓氏，其余打星。
 *
 * 对齐契约 §5 `realNameMask`：`张三` → `张*`。
 *
 * @param {string} name 姓名
 * @returns {string} 脱敏后的姓名
 */
function maskName(name) {
  const text = String(name === null || name === undefined ? '' : name).trim()
  if (!text) return EMPTY_TEXT
  if (text.length === 1) return text
  return text.charAt(0) + new Array(text.length).join('*')
}

module.exports = {
  EMPTY_TEXT,
  pad2,
  parseDate,
  fen2yuan,
  yuan,
  dateTime,
  dateTimeSec,
  date,
  time,
  maskPhone,
  maskIdCard,
  maskName,
}
