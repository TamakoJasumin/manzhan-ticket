/**
 * 用户服务（契约 §5.1 A 组：API-C-003 / API-C-004；§6：C-105 / C-117 / C-118）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock），
 * 后端就绪后置 config/env.js#useMock = false，页面零改动。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 获取当前用户资料（API-C-003，GET /user/profile）。
 *
 * @returns {Promise<object>} 资料对象（含脱敏手机号 / realnameCount 等）
 */
function getProfile() {
  if (env.useMock) return mock.resolve('user.profile', env.mockScene)
  return request.get('/user/profile')
}

/**
 * 更新昵称 / 头像（API-C-004，PUT /user/profile）。
 *
 * @param {object} payload { nickname?, avatarUrl? }，至少传一个；未传字段保持原值
 * @returns {Promise<object>} 更新后的完整资料对象（同 API-C-003）
 */
function updateProfile(payload) {
  if (env.useMock) return mock.resolve('user.updateProfile', env.mockScene, payload)
  return request.put('/user/profile', payload || {})
}

/**
 * 报名进度提醒设置（API-C-105，PUT /user/signup-remind，§6 仅清单）。
 *
 * @param {object} payload { signupItemId, enabled } 提醒开关
 * @returns {Promise<object>} 设置结果
 */
function setSignupRemind(payload) {
  if (env.useMock) return mock.resolve('user.signupRemind', env.mockScene, payload)
  return request.put('/user/signup-remind', payload || {})
}

/**
 * 绑定手机号（API-C-117，POST /user/phone，§6 P2 合规预留）。
 *
 * @param {object} payload { code } 微信手机号快捷验证 code
 * @returns {Promise<object>} 绑定结果（含 phoneMask）
 */
function bindPhone(payload) {
  if (env.useMock) return mock.resolve('user.bindPhone', env.mockScene, payload)
  return request.post('/user/phone', payload || {})
}

/**
 * 账号注销（API-C-118，POST /user/cancel，§6 P2 合规预留）。
 *
 * @param {object} payload { confirmText } 注销确认
 * @returns {Promise<object>} 注销结果
 */
function cancelAccount(payload) {
  if (env.useMock) return mock.resolve('user.cancel', env.mockScene, payload)
  return request.post('/user/cancel', payload || {})
}

module.exports = {
  getProfile,
  updateProfile,
  setSignupRemind,
  bindPhone,
  cancelAccount,
}
