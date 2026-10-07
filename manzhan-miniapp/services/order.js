/**
 * 订单服务（契约 §5.4 D 组：API-C-013~017；§6：C-106 优惠券 / C-107 兑换）。
 *
 * 幂等（T02-05）：`createOrder` 接入 `utils/idgen.js#idemKey('order')` 持有机制，
 * TTL 24h（与后端幂等窗口对齐）——同一结算弹层内连点/重试复用同一
 * X-Idempotency-Key；下单成功或收到明确业务拒绝（非网络错误）后释放，
 * 再次进入结算页生成新 key。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const idgen = require('../utils/idgen')
const mock = require('./mock')

/** 下单幂等键持有时效：24h（契约 §2.5 / §5.4 幂等窗口） */
var IDEM_TTL_ORDER = 24 * 60 * 60 * 1000

/** 订单幂等作用域（同一结算弹层内复用） */
var IDEM_SCOPE_ORDER = 'order'

/**
 * 创建订单（API-C-013，POST /orders，库存预占 + 实名校验，X-Idempotency-Key 必填）。
 *
 * @param {object} payload { source, eventId, items[], contactName?, contactPhone?, userRemark? }
 * @returns {Promise<object>} 订单创建结果（PENDING_PAY + 明细）
 */
function createOrder(payload) {
  if (env.useMock) return mock.resolve('order.create', env.mockScene, payload)
  // 持有语义：网络类失败（-1）不释放 key，原样重试仍命中同一幂等键；
  // 成功 / 明确业务拒绝 → 释放，下次进入结算页生成新 key
  const key = idgen.idemKey(IDEM_SCOPE_ORDER, IDEM_TTL_ORDER)
  return request.post('/orders', payload, key).then(
    function (data) {
      idgen.releaseIdemKey(IDEM_SCOPE_ORDER)
      return data
    },
    function (error) {
      if (!(error && typeof error.isNetworkError === 'function' && error.isNetworkError())) {
        idgen.releaseIdemKey(IDEM_SCOPE_ORDER)
      }
      throw error
    }
  )
}

/**
 * 订单列表（API-C-014，GET /orders），按状态筛选。
 *
 * @param {object} [params] { pageNum?, pageSize?, status? }
 * @returns {Promise<object>} 分页结构
 */
function list(params) {
  if (env.useMock) return mock.resolve('order.list', env.mockScene, params)
  return request.get('/orders', params)
}

/**
 * 订单状态统计（API-C-015，GET /orders/summary），Tab 角标。
 *
 * @returns {Promise<object>} { allCount, pendingPayCount, processingCount, completedCount, afterSaleCount }
 */
function summary() {
  if (env.useMock) return mock.resolve('order.summary', env.mockScene)
  return request.get('/orders/summary')
}

/**
 * 订单详情（API-C-016，GET /orders/{id}）。
 *
 * @param {string} orderId 订单 ID
 * @returns {Promise<object>} 订单详情（含 items / tickets / refundApplies）
 */
function detail(orderId) {
  if (env.useMock) return mock.resolve('order.detail', env.mockScene, { orderId })
  return request.get('/orders/' + orderId)
}

/**
 * 取消订单（API-C-017，POST /orders/{id}/cancel），释放锁定库存（幂等）。
 *
 * @param {string} orderId 订单 ID
 * @param {string} [reason] 取消原因（可空）
 * @returns {Promise<object>} { orderId, status, closeTime, closeReason }
 */
function cancel(orderId, reason) {
  if (env.useMock) return mock.resolve('order.cancel', env.mockScene, { orderId, reason })
  return request.post('/orders/' + orderId + '/cancel', { reason: reason || '' })
}

/**
 * 优惠券列表（API-C-106，GET /coupons，§6 仅清单）。
 *
 * @param {object} [params] { status? } 可用 / 过期
 * @returns {Promise<object>} 分页结构
 */
function coupons(params) {
  if (env.useMock) return mock.resolve('order.coupons', env.mockScene, params)
  return request.get('/coupons', params)
}

/**
 * 兑换码兑换（API-C-107，POST /redeem，§6 仅清单，兑换幂等）。
 *
 * @param {object} payload { redeemCode }
 * @returns {Promise<object>} 兑换结果（含 ticketId）
 */
function redeem(payload) {
  if (env.useMock) return mock.resolve('order.redeem', env.mockScene, payload)
  return request.post('/redeem', payload)
}

module.exports = {
  createOrder,
  list,
  summary,
  detail,
  cancel,
  coupons,
  redeem,
}
