/**
 * 退款服务（契约 §5.9 I 组：API-C-033~035）。
 *
 * 说明：C 端**仅 INSERT 初始申请行**（status = APPLIED），其余流转由管理端负责；
 * 支持部分退款（ticketIds 按票传）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 * fixture 归属：refund.* 键并入 fixtures/order.js（退款挂在订单维度）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 提交退票申请（API-C-033，POST /orders/{id}/refund），需登录 + 需实名。
 *
 * @param {string} orderId 订单 ID
 * @param {object} payload { ticketIds[], reasonType, reason, evidenceUrls? }
 * @returns {Promise<object>} { refundApplyId, refundNo, status, statusText, applyAmount, ticketCount, submitTime, estimatedNote }
 */
function apply(orderId, payload) {
  if (env.useMock) return mock.resolve('order.refundApply', env.mockScene, payload)
  return request.post('/orders/' + orderId + '/refund', payload)
}

/**
 * 退款进度列表（API-C-034，GET /refunds）。
 *
 * @param {object} [params] { pageNum?, pageSize?, status?, orderId? }
 * @returns {Promise<object>} 分页结构（FAILED 对外文案固定「退款处理中」，不暴露「失败」）
 */
function list(params) {
  if (env.useMock) return mock.resolve('order.refundList', env.mockScene, params)
  return request.get('/refunds', params)
}

/**
 * 退款进度详情（API-C-035，GET /refunds/{id}），含审批时间轴。
 *
 * @param {string} refundApplyId 退款申请 ID
 * @returns {Promise<object>} 详情（progressNodes 供时间轴展示）
 */
function detail(refundApplyId) {
  if (env.useMock) return mock.resolve('order.refundDetail', env.mockScene, { refundApplyId })
  return request.get('/refunds/' + refundApplyId)
}

module.exports = {
  apply,
  list,
  detail,
}
