/**
 * 转让服务（契约 §5.11 K 组：API-C-040~042；§6：C-111 取消 / C-112 我的转让）。
 *
 * 范围界定：转让仅作用于 ticket（票券），通行证不可转让。
 * 领取并发口径：一票一码唯一归属，并发仅一人成功（其余 40813）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 发起票券转让（API-C-040，POST /transfers），需登录 + 需实名。
 *
 * @param {string} ticketId 票券 ID（UNUSED 且未核销、未过期、未在退款中）
 * @returns {Promise<object>} { transferId, transferNo, ticketId, ticketNo, status, statusText, transferCode, expireTime, initiateTime }
 */
function initiate(ticketId) {
  if (env.useMock) return mock.resolve('transfer.initiate', env.mockScene, { ticketId })
  return request.post('/transfers', { ticketId: ticketId })
}

/**
 * 转让详情（API-C-041，GET /transfers/{id}），领取页数据。
 *
 * @param {string} transferId 转让单 ID
 * @returns {Promise<object>} 详情（claimable / isSelf 决定领取入口渲染）
 */
function detail(transferId) {
  if (env.useMock) return mock.resolve('transfer.detail', env.mockScene, { transferId })
  return request.get('/transfers/' + transferId)
}

/**
 * 领取转让（API-C-042，POST /transfers/{id}/claim），需登录 + 需实名。
 * 生成**新票券**归属领取人；原票券 TRANSFERRED 终态归档、旧码失效。
 *
 * @param {string} transferId 转让单 ID
 * @param {string} realnameId 领取人实名 ID（归属当前用户且 VERIFIED）
 * @returns {Promise<object>} { transferId, status, statusText, newTicketId, newTicketNo, ticketTypeName, sessionName, entryLimit, usedCount, claimTime, validUntil }
 */
function claim(transferId, realnameId) {
  if (env.useMock) return mock.resolve('transfer.claim', env.mockScene, { transferId, realnameId })
  return request.post('/transfers/' + transferId + '/claim', { realnameId: realnameId })
}

/**
 * 取消转让（API-C-111，DELETE /transfers/{id}，§6 仅清单），原票券回 UNUSED。
 *
 * @param {string} transferId 转让单 ID
 * @returns {Promise<object>} { transferId, status, statusText }
 */
function cancel(transferId) {
  if (env.useMock) return mock.resolve('transfer.cancel', env.mockScene, { transferId })
  return request.del('/transfers/' + transferId)
}

/**
 * 我发起 / 我领取的转让记录列表（API-C-112，GET /my/transfers，§6 仅清单）。
 *
 * @param {object} [params] { pageNum?, pageSize?, role? }
 * @returns {Promise<object>} 分页结构（元素同 API-C-041 形状）
 */
function myTransfers(params) {
  if (env.useMock) return mock.resolve('transfer.myTransfers', env.mockScene, params)
  return request.get('/my/transfers', params)
}

module.exports = {
  initiate,
  detail,
  claim,
  cancel,
  myTransfers,
}
