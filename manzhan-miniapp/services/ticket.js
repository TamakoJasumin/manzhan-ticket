/**
 * 票券服务（契约 §5.5 E 组：API-C-020~022）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 票券列表（API-C-020，GET /tickets），按状态筛选。
 *
 * @param {object} [params] { pageNum?, pageSize?, status?, eventId? }
 *        status 口径：已失效 Tab 传 EXPIRED（服务端同时返回 EXPIRED 与 VOIDED 两类）
 * @returns {Promise<object>} 分页结构
 */
function list(params) {
  if (env.useMock) return mock.resolve('ticket.list', env.mockScene, params)
  return request.get('/tickets', params)
}

/**
 * 票券状态统计（API-C-021，GET /tickets/summary），Tab 角标。
 *
 * @returns {Promise<object>} { allCount, unusedCount, usedCount, expiredCount, transferringCount, transferredCount }
 */
function summary() {
  if (env.useMock) return mock.resolve('ticket.summary', env.mockScene)
  return request.get('/tickets/summary')
}

/**
 * 票券详情（API-C-022，GET /tickets/{id}），含核销二维码 qrToken。
 *
 * @param {string} ticketId 票券 ID
 * @returns {Promise<object>} 票券详情（qrAvailable 决定能否出示核销）
 */
function detail(ticketId) {
  if (env.useMock) return mock.resolve('ticket.detail', env.mockScene, { ticketId })
  return request.get('/tickets/' + ticketId)
}

module.exports = {
  list,
  summary,
  detail,
}
