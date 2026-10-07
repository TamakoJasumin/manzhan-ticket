/**
 * 活动浏览服务（契约 §5.2 B 组：API-C-005~008；§6：C-101 Banner / C-102 公告 / C-120 场馆地图）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 活动列表（API-C-005，GET /events），分页。
 *
 * @param {object} [params] { pageNum?, pageSize?, eventType?, city?, keyword? }
 * @returns {Promise<object>} 分页结构 {list,total,pageNum,pageSize,hasNext}
 */
function list(params) {
  if (env.useMock) return mock.resolve('event.list', env.mockScene, params)
  return request.get('/events', params)
}

/**
 * 活动详情（API-C-006，GET /events/{id}），含规则富文本与场次概要。
 *
 * @param {string} id 活动 ID
 * @returns {Promise<object>} 活动详情
 */
function detail(id) {
  if (env.useMock) return mock.resolve('event.detail', env.mockScene, { id })
  return request.get('/events/' + id)
}

/**
 * 场次列表（API-C-007，GET /events/{id}/sessions），按天购票。
 *
 * @param {string} eventId 活动 ID
 * @returns {Promise<Array>} 场次数组
 */
function sessions(eventId) {
  if (env.useMock) return mock.resolve('event.sessions', env.mockScene, { eventId })
  return request.get('/events/' + eventId + '/sessions')
}

/**
 * 票种列表（API-C-008，GET /events/{id}/ticket-types）。
 *
 * @param {string} eventId 活动 ID
 * @param {string} [sessionId] 场次 ID（按天购票场景必传）
 * @returns {Promise<object>} { ticketTypeCount, priceRange, list }
 */
function ticketTypes(eventId, sessionId) {
  const params = sessionId ? { sessionId: sessionId } : undefined
  if (env.useMock) return mock.resolve('event.ticketTypes', env.mockScene, { eventId, sessionId })
  return request.get('/events/' + eventId + '/ticket-types', params)
}

/**
 * Banner 轮播（API-C-101，GET /banners，§6 仅清单，T05-01 mock 优先）。
 *
 * @param {object} [params] { position? } 展示位
 * @returns {Promise<object>} { list }
 */
function banners(params) {
  if (env.useMock) return mock.resolve('event.banners', env.mockScene, params)
  return request.get('/banners', params)
}

/**
 * 活动级公告（API-C-102，GET /events/{id}/announcement，§6 仅清单）。
 *
 * @param {string} eventId 活动 ID
 * @returns {Promise<object|null>} 公告（无公告为 null）
 */
function announcement(eventId) {
  if (env.useMock) return mock.resolve('event.announcement', env.mockScene, { eventId })
  return request.get('/events/' + eventId + '/announcement')
}

/**
 * 场馆地图 / 导航（API-C-120，GET /events/{id}/venue-map，§6 P2 待确认是否启用）。
 *
 * @param {string} eventId 活动 ID
 * @returns {Promise<object|null>} 经纬度与地图信息
 */
function venueMap(eventId) {
  if (env.useMock) return mock.resolve('event.venueMap', env.mockScene, { eventId })
  return request.get('/events/' + eventId + '/venue-map')
}

module.exports = {
  list,
  detail,
  sessions,
  ticketTypes,
  banners,
  announcement,
  venueMap,
}
