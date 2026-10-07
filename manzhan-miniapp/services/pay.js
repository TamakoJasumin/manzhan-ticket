/**
 * 支付服务（契约 §5.4 D 组：API-C-018 发起支付、API-C-019 回调、§6 C-113 支付结果查询）。
 *
 * 说明：
 * - `notify()`（API-C-019）为**微信服务端回调接口**，C 端小程序永不调用；
 *   收口在本文件仅为契约对账完整（43 条 P0 接口与 services 方法一一对应）。
 * - 支付动作链路（TIC-010，页面侧）：`pay()` 取参数 → `wx.requestPayment` →
 *   结果以 `payStatus()` 轮询为准（回调丢失兜底）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 发起支付（API-C-018，POST /orders/{id}/pay），返回 wx.requestPayment 所需参数。
 *
 * @param {string} orderId 订单 ID
 * @param {string} [openid] 可空，默认取 JWT claims 中的 openid
 * @returns {Promise<object>} { orderNo, timeStamp, nonceStr, package, signType, paySign, payAmount }
 */
function pay(orderId, openid) {
  const body = openid ? { openid: openid } : {}
  if (env.useMock) return mock.resolve('order.pay', env.mockScene, body)
  return request.post('/orders/' + orderId + '/pay', body)
}

/**
 * 微信支付回调通知（API-C-019，POST /pay/notify）。
 *
 * ⚠️ **前端禁止调用**：该接口由微信支付平台回调后端（APIv3 平台证书验签，免 JWT），
 * 响应体也非统一 R<T> 结构。保留方法仅为 43 条 P0 接口对账完整。
 *
 * @returns {Promise<never>} 恒 reject（防止误用）
 */
function notify() {
  return Promise.reject(new Error('API-C-019 为微信服务端回调接口，前端禁止调用'))
}

/**
 * 支付结果主动查询（API-C-113，GET /orders/{id}/pay-status，§6 仅清单）。
 * 回调丢失兜底：页面在 wx.requestPayment 返回后轮询本接口确认终态。
 *
 * @param {string} orderId 订单 ID
 * @returns {Promise<object>} { orderId, status, payTime? }
 */
function payStatus(orderId) {
  if (env.useMock) return mock.resolve('order.payStatus', env.mockScene, { orderId })
  return request.get('/orders/' + orderId + '/pay-status')
}

module.exports = {
  pay,
  notify,
  payStatus,
}
