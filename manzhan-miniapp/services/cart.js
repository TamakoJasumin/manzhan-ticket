/**
 * 购物车服务（契约 §5.3 C 组：API-C-009~012）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 加入购物车（API-C-009，POST /cart/items）。只校验库存/开售/场次，不校验实名与限购。
 *
 * @param {object} payload { eventId, ticketTypeId, sessionId?, quantity }
 * @returns {Promise<object>} { cartId, cartItemId, itemCount, totalQuantity, selectedQuantity }
 */
function addItem(payload) {
  if (env.useMock) return mock.resolve('cart.addItem', env.mockScene, payload)
  return request.post('/cart/items', payload)
}

/**
 * 购物车列表（API-C-010，GET /cart），含失效项标记。
 *
 * @param {string} eventId 活动 ID（一用户一活动一车）
 * @returns {Promise<object>} 购物车聚合（含 items[] 与失效原因）
 */
function list(eventId) {
  if (env.useMock) return mock.resolve('cart.list', env.mockScene, { eventId })
  return request.get('/cart', { eventId: eventId })
}

/**
 * 修改购物车项（API-C-011，PUT /cart/items/{id}）。
 *
 * @param {string} cartItemId 明细 ID
 * @param {object} payload { quantity?, selected? } 至少传一个
 * @returns {Promise<object>} 同 API-C-009 形状
 */
function updateItem(cartItemId, payload) {
  if (env.useMock) return mock.resolve('cart.updateItem', env.mockScene, payload)
  return request.put('/cart/items/' + cartItemId, payload || {})
}

/**
 * 删除购物车项（API-C-012，DELETE /cart/items/{id}）。重复删除幂等返回成功。
 *
 * @param {string} cartItemId 明细 ID
 * @returns {Promise<object>} { cartId, itemCount, totalQuantity, selectedQuantity }
 */
function removeItem(cartItemId) {
  if (env.useMock) return mock.resolve('cart.removeItem', env.mockScene, { cartItemId })
  return request.del('/cart/items/' + cartItemId)
}

module.exports = {
  addItem,
  list,
  updateItem,
  removeItem,
}
