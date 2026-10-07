/**
 * 实名服务（契约 §5.7 G 组：API-C-028~030）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 实名列表（API-C-028，GET /realname），全部脱敏、不含明文。
 *
 * @param {string} [idType] 证件类型筛选，默认 ID_CARD
 * @returns {Promise<object>} { idTypeOptions, maxCount, total, list }
 */
function list(idType) {
  const params = idType ? { idType: idType } : undefined
  if (env.useMock) return mock.resolve('realname.list', env.mockScene, params)
  return request.get('/realname', params)
}

/**
 * 新增实名（API-C-029，POST /realname）。明文仅在 HTTPS 请求体传输，
 * 服务端加密落库；响应为脱敏对象。
 *
 * @param {object} payload { realName, idType, idCardNo, isDefault? }
 * @returns {Promise<object>} 新增后的脱敏实名对象
 */
function add(payload) {
  if (env.useMock) return mock.resolve('realname.add', env.mockScene, payload)
  return request.post('/realname', payload)
}

/**
 * 删除实名（API-C-030，DELETE /realname/{id}）。已被订单/票券引用的实名不可删除（40104）。
 *
 * @param {string} realnameId 实名 ID
 * @returns {Promise<object>} { realnameId, total }
 */
function remove(realnameId) {
  if (env.useMock) return mock.resolve('realname.remove', env.mockScene, { realnameId })
  return request.del('/realname/' + realnameId)
}

module.exports = {
  list,
  add,
  remove,
}
