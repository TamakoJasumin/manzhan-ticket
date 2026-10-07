/**
 * mock adapter（T02-04，评审 X-1 的解药）。
 *
 * 用法（services/ 内每个方法的统一形状）：
 *
 *   const mock = require('./mock')
 *   function detail(id) {
 *     if (env.useMock) return mock.resolve('event.detail', env.mockScene, { id })
 *     return request.get('/events/' + id)
 *   }
 *
 * 约定：
 * ① `mockScene ∈ { ok, empty, error, loading }`（取 `config/env.js#mockScene`）；
 * ② fixture 字段必须与契约 §5 逐接口响应表**逐字段一致**，字段漂移即视为缺陷；
 * ③ 后端该组就绪后只置 `config/env.js#useMock = false`，页面零改动。
 *
 * 场景语义：
 * - `ok`：返回 fixture 的 `ok` 数据（对象或 `(params) => object` 函数）；
 * - `empty`：返回 fixture 的 `empty` 数据（未定义时回退到通用空列表分页结构）；
 * - `error`：reject 携带 fixture 的 `errorCode`（默认 40000）与兜底文案的 ApiError，
 *   可顺带验证全局错误出口（auth:need-realname / rate:limited 等）；
 * - `loading`：延迟约 800ms 再返回 `ok` 数据（验证骨架屏加载态）。
 *
 * fixture 注册表：按「组.名」两级定位，组名 ↔ `fixtures/` 文件名一一对应；
 * `pay / refund` 并入 order 组、`file / cms` 字段极少直接内联在下方 BUILTIN（均有注释说明）。
 */
'use strict'

const env = require('../../config/env')
const codes = require('../../constants/codes')
const { ApiError } = require('../../utils/api-error')

const fixtures = {
  auth: require('./fixtures/auth'),
  user: require('./fixtures/user'),
  event: require('./fixtures/event'),
  cart: require('./fixtures/cart'),
  order: require('./fixtures/order'),
  ticket: require('./fixtures/ticket'),
  signup: require('./fixtures/signup'),
  realname: require('./fixtures/realname'),
  message: require('./fixtures/message'),
  pass: require('./fixtures/pass'),
  transfer: require('./fixtures/transfer'),
}

/**
 * 内联 fixture（L 组通用：文件上传 API-C-043、CMS 配置 API-C-114/115/116）。
 * 之所以不单独建 fixtures 文件：这四条各只有一个极短响应体，内联反而更好对账。
 */
const BUILTIN = {
  file: {
    upload: {
      ok: {
        fileUrl: 'https://oss.manzhan.example.com/signup/2026/09/a1b2c3d4.jpg',
        fileName: 'photo.jpg',
        fileSize: 204800,
        fileType: 'IMAGE',
        contentType: 'image/jpeg',
        sha256: '9f8e7d6c5b4a39281706a1b2c3d4e5f6',
      },
      empty: null,
    },
  },
  cms: {
    config: {
      // API-C-114：客服 / 公众号配置（§6 仅清单，字段为前端消费的最小集）
      ok: {
        wechatCsrUrl: 'https://work.weixin.qq.com/kfid/kfc00000000',
        servicePhone: '400-000-0000',
        serviceTime: '09:00-21:00',
        officialAccountQrUrl: 'https://cdn.manzhan.example.com/cms/oa-qr.png',
      },
    },
    agreement: {
      // API-C-115：用户协议 / 隐私政策（§6 仅清单）
      ok: {
        userAgreementUrl: 'https://www.manzhan.example.com/agreement/user.html',
        privacyUrl: 'https://www.manzhan.example.com/agreement/privacy.html',
        version: '1.0.0',
      },
    },
    dict: {
      // API-C-116：通用字典项（§6 仅清单）
      ok: {
        dictCode: 'DEMO',
        items: [{ value: 'A', label: '选项 A' }],
      },
    },
  },
}

/** loading 场景的模拟延迟（毫秒），够骨架屏肉眼可辨 */
const LOADING_DELAY_MS = 800

/** ok 场景的轻微延迟（毫秒），模拟真实网络往返、暴露竞态问题 */
const OK_DELAY_MS = 120

/** empty 场景的通用空分页结构（契约 §2.4） */
const EMPTY_PAGE = { list: [], total: 0, pageNum: 1, pageSize: 20, hasNext: false }

/**
 * 深拷贝：JSON 往返即可（fixture 全为可 JSON 化的纯数据），
 * 避免调用方改动污染共享 fixture。
 *
 * @param {*} value 任意 fixture 数据
 * @returns {*} 深拷贝结果
 */
function clone(value) {
  if (value === null || value === undefined) return value
  return JSON.parse(JSON.stringify(value))
}

/**
 * 按「组.名」取 fixture 定义。
 *
 * @param {string} name 如 'event.detail'
 * @returns {{ok: object|Function, empty?: object|Function, errorCode?: number}} fixture 定义
 */
function findDef(name) {
  const dotIndex = name.indexOf('.')
  const group = dotIndex > 0 ? name.slice(0, dotIndex) : name
  const leaf = dotIndex > 0 ? name.slice(dotIndex + 1) : 'ok'
  const source = fixtures[group] || BUILTIN[group] || {}
  return source[leaf] || {}
}

/**
 * 按 mockScene 解析出最终 Promise。
 *
 * @param {string} name fixture 名（'组.名'，如 'event.detail'）
 * @param {string} [scene] 场景（ok/empty/error/loading）；不传取 env.mockScene
 * @param {object} [params] 调用参数（ok 为函数时透传，便于按 id 定制数据）
 * @returns {Promise<object|Array>} 契约 §5 对应接口的 data 结构
 */
function resolve(name, scene, params) {
  const actualScene = scene || env.mockScene || 'ok'
  const def = findDef(name)

  if (actualScene === 'error') {
    const code = typeof def.errorCode === 'number' ? def.errorCode : codes.CODE_SYSTEM_BUSY
    return Promise.reject(new ApiError(code, codes.messageOf(code, ''), 'MOCK-ERROR'))
  }

  if (actualScene === 'empty') {
    const empty =
      typeof def.empty === 'function'
        ? def.empty(params || {})
        : def.empty !== undefined
          ? def.empty
          : clone(EMPTY_PAGE)
    return Promise.resolve(clone(empty))
  }

  const data = typeof def.ok === 'function' ? def.ok(params || {}) : clone(def.ok || {})
  const delay = actualScene === 'loading' ? LOADING_DELAY_MS : OK_DELAY_MS
  return new Promise(function (resolvePromise) {
    setTimeout(function () {
      resolvePromise(clone(data))
    }, delay)
  })
}

module.exports = {
  resolve,
}
