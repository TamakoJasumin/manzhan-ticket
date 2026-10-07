/**
 * 报名服务（契约 §5.6 F 组：API-C-023~027；§6：C-103 重提 / C-104 签到）。
 *
 * 幂等（T02-05）：`submit` 接入 `utils/idgen.js#idemKey('signup')` 持有机制，
 * TTL 10min（契约 §2.5 报名幂等窗口）——同一份表单的多次重试复用同一 key，
 * 提交成功或明确拒绝后释放。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const idgen = require('../utils/idgen')
const mock = require('./mock')

/** 报名幂等键持有时效：10min（契约 §2.5） */
var IDEM_TTL_SIGNUP = 10 * 60 * 1000

/** 报名幂等作用域 */
var IDEM_SCOPE_SIGNUP = 'signup'

/**
 * 报名项目列表（API-C-023，GET /events/{id}/signup-items），免登录。
 *
 * @param {string} eventId 活动 ID
 * @returns {Promise<Array>} 项目数组（含 formSchema 表单定义）
 */
function items(eventId) {
  if (env.useMock) return mock.resolve('signup.items', env.mockScene, { eventId })
  return request.get('/events/' + eventId + '/signup-items')
}

/**
 * 提交报名（API-C-024，POST /signup-records，X-Idempotency-Key 必填）。
 *
 * @param {object} payload { signupItemId, realnameId?, formData, materials? }
 * @returns {Promise<object>} { signupRecordId, signupNo, status, statusText, submitTime, returnCount }
 */
function submit(payload) {
  if (env.useMock) return mock.resolve('signup.submit', env.mockScene, payload)
  const key = idgen.idemKey(IDEM_SCOPE_SIGNUP, IDEM_TTL_SIGNUP)
  return request.post('/signup-records', payload, key).then(
    function (data) {
      idgen.releaseIdemKey(IDEM_SCOPE_SIGNUP)
      return data
    },
    function (error) {
      if (!(error && typeof error.isNetworkError === 'function' && error.isNetworkError())) {
        idgen.releaseIdemKey(IDEM_SCOPE_SIGNUP)
      }
      throw error
    }
  )
}

/**
 * 我的报名记录（API-C-025，GET /signup-records），状态筛选。
 *
 * @param {object} [params] { pageNum?, pageSize?, status? }
 * @returns {Promise<object>} 分页结构
 */
function records(params) {
  if (env.useMock) return mock.resolve('signup.records', env.mockScene, params)
  return request.get('/signup-records', params)
}

/**
 * 报名状态统计（API-C-026，GET /signup-records/summary），Tab 角标。
 *
 * @returns {Promise<object>} { allCount, pendingCount, approvedCount, returnedCount, rejectedCount }
 */
function summary() {
  if (env.useMock) return mock.resolve('signup.summary', env.mockScene)
  return request.get('/signup-records/summary')
}

/**
 * 报名详情与审核意见（API-C-027，GET /signup-records/{id}）。
 *
 * @param {string} recordId 报名记录 ID
 * @returns {Promise<object>} 报名详情（含 formData / materials / auditOpinion）
 */
function detail(recordId) {
  if (env.useMock) return mock.resolve('signup.detail', env.mockScene, { recordId })
  return request.get('/signup-records/' + recordId)
}

/**
 * 报名退回后重新提交（API-C-103，PUT /signup-records/{id}，§6 仅清单）。
 * `RETURNED → PENDING`（return_count + 1），限 signup.max_resubmit 次。
 *
 * @param {string} recordId 报名记录 ID
 * @param {object} payload { formData, materials? } 更新后的表单值
 * @returns {Promise<object>} 同 API-C-024 形状
 */
function resubmit(recordId, payload) {
  if (env.useMock) return mock.resolve('signup.resubmit', env.mockScene, payload)
  return request.put('/signup-records/' + recordId, payload || {})
}

/**
 * 现场自助签到（API-C-104，POST /signup-records/{id}/checkin，§6 仅清单）。
 * 前置：checked_in = 0 且 APPROVED。
 *
 * @param {string} recordId 报名记录 ID
 * @returns {Promise<object>} { signupRecordId, checkedIn, checkinTime, checkinType }
 */
function checkin(recordId) {
  if (env.useMock) return mock.resolve('signup.checkin', env.mockScene, { recordId })
  return request.post('/signup-records/' + recordId + '/checkin', {})
}

module.exports = {
  items,
  submit,
  records,
  summary,
  detail,
  resubmit,
  checkin,
}
