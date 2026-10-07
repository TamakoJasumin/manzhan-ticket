/**
 * 留言板服务（契约 §5.8 H 组：API-C-031/032；§6：C-108 举报 / C-109 我的留言）。
 *
 * 幂等（T02-05）：`publish` 接入 `utils/idgen.js#idemKey('message')` 持有机制，
 * TTL 1h（契约 §2.5 留言幂等窗口）——同一内容的一次提交复用同一 key，
 * 发布成功或被限流/敏感词拒绝后释放。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const idgen = require('../utils/idgen')
const mock = require('./mock')

/** 留言幂等键持有时效：1h（契约 §2.5） */
var IDEM_TTL_MESSAGE = 60 * 60 * 1000

/** 留言幂等作用域 */
var IDEM_SCOPE_MESSAGE = 'message'

/**
 * 留言列表（API-C-031，GET /events/{id}/messages），免登录、仅 VISIBLE。
 *
 * @param {string} eventId 活动 ID
 * @param {object} [params] { pageNum?, pageSize? }
 * @returns {Promise<object>} { notice, canPublish, list[], total, pageNum, pageSize, hasNext }
 */
function list(eventId, params) {
  const query = params || {}
  if (env.useMock) return mock.resolve('message.list', env.mockScene, query)
  return request.get('/events/' + eventId + '/messages', query)
}

/**
 * 发布留言（API-C-032，POST /events/{id}/messages，X-Idempotency-Key 必填）。
 *
 * 拦截策略注意：策略为 REVIEW 时接口返回成功但 status = PENDING（转人工待审，
 * C 端暂不展示），页面应提示「留言已提交，审核通过后展示」。
 *
 * @param {string} eventId 活动 ID
 * @param {object} payload { content, images? }，内容 1–1000 字
 * @returns {Promise<object>} { messageId, status, statusText, hitSensitive, interceptType, content, createdAt }
 */
function publish(eventId, payload) {
  if (env.useMock) return mock.resolve('message.publish', env.mockScene, payload)
  const key = idgen.idemKey(IDEM_SCOPE_MESSAGE, IDEM_TTL_MESSAGE)
  return request.post('/events/' + eventId + '/messages', payload, key).then(
    function (data) {
      idgen.releaseIdemKey(IDEM_SCOPE_MESSAGE)
      return data
    },
    function (error) {
      if (!(error && typeof error.isNetworkError === 'function' && error.isNetworkError())) {
        // 发布成功 / 被限流或敏感词等明确拒绝 → 释放；网络类失败保留 key 供重试
        idgen.releaseIdemKey(IDEM_SCOPE_MESSAGE)
      }
      throw error
    }
  )
}

/**
 * 留言举报（API-C-108，POST /messages/{id}/report，§6 仅清单）。
 * 同一用户对同一留言仅一次。
 *
 * @param {string} messageId 留言 ID
 * @param {object} [payload] { reason? }
 * @returns {Promise<object>} { messageId, reported }
 */
function report(messageId, payload) {
  if (env.useMock) return mock.resolve('message.report', env.mockScene, payload)
  return request.post('/messages/' + messageId + '/report', payload || {})
}

/**
 * 我的留言列表（API-C-109，GET /my/messages，§6 仅清单）。
 *
 * @param {object} [params] { pageNum?, pageSize? }
 * @returns {Promise<object>} 分页结构（元素同 API-C-031 list[]）
 */
function myMessages(params) {
  if (env.useMock) return mock.resolve('message.myMessages', env.mockScene, params)
  return request.get('/my/messages', params)
}

module.exports = {
  list,
  publish,
  report,
  myMessages,
}
