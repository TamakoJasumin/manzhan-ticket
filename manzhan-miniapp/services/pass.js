/**
 * 通行证服务（契约 §5.10 J 组：API-C-036~039；§6：C-110 重提）。
 *
 * 说明：七类型中仅 COSER_FREE / OFFICIAL_PHOTOGRAPHER 面向 C 端自助申请，
 * STAFF / EXHIBITOR / PARTNER / GUEST / PRESS 由主办方直接发放（BR-PASS-005）。
 * 通行证不可转让（产品决策 #4），本服务不含转让接口。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 我的通行证列表（API-C-036，GET /passes）。
 *
 * @param {object} [params] { pageNum?, pageSize?, status?, type? }
 *        status 为独立三值枚举：UNUSED / EXPIRED / VOIDED（已失效 Tab 传 EXPIRED，服务端并回 VOIDED）
 * @returns {Promise<object>} 分页结构
 */
function list(params) {
  if (env.useMock) return mock.resolve('pass.list', env.mockScene, params)
  return request.get('/passes', params)
}

/**
 * 通行证详情（API-C-037，GET /passes/{id}），含核验二维码。
 *
 * @param {string} passId 通行证 ID
 * @returns {Promise<object>} 详情（qrAvailable 决定能否出示核验）
 */
function detail(passId) {
  if (env.useMock) return mock.resolve('pass.detail', env.mockScene, { passId })
  return request.get('/passes/' + passId)
}

/**
 * 通行证申请提交（API-C-038，POST /pass-applies，X-Idempotency-Key 必填，需实名）。
 *
 * @param {object} payload { eventId, passType, realnameId, orgName?, contactPhone?, formData, materials? }
 * @returns {Promise<object>} { passApplyId, applyNo, passType, passTypeName, auditStatus, auditStatusText, returnCount, submitTime }
 */
function apply(payload) {
  if (env.useMock) return mock.resolve('pass.apply', env.mockScene, payload)
  return request.post('/pass-applies', payload)
}

/**
 * 我的通行证申请列表（API-C-039，GET /pass-applies）。
 *
 * @param {object} [params] { pageNum?, pageSize?, auditStatus? }
 * @returns {Promise<object>} 分页结构
 */
function applies(params) {
  if (env.useMock) return mock.resolve('pass.applies', env.mockScene, params)
  return request.get('/pass-applies', params)
}

/**
 * 通行证申请退回后重新提交（API-C-110，POST /pass-applies/{id}/resubmit，§6 仅清单）。
 *
 * @param {string} passApplyId 申请单 ID
 * @param {object} payload 更新后的表单值与材料
 * @returns {Promise<object>} 同 API-C-038 形状
 */
function resubmit(passApplyId, payload) {
  if (env.useMock) return mock.resolve('pass.resubmit', env.mockScene, payload)
  return request.post('/pass-applies/' + passApplyId + '/resubmit', payload || {})
}

module.exports = {
  list,
  detail,
  apply,
  applies,
  resubmit,
}
