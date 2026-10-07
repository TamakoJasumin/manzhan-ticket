/**
 * CMS 配置服务（契约 §6 前端消费点：API-C-114 客服配置 / C-115 协议 / C-116 字典）。
 *
 * 说明：三接口在契约 §6 仅清单不展开字段，fixture 取前端消费的最小字段集
 * （内联在 services/mock/index.js 的 BUILTIN）。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const mock = require('./mock')

/**
 * 客服 / 关注公众号配置（API-C-114，GET /cms/config?group=xxx）。
 *
 * @param {string} [group] 配置分组（如 SERVICE / OFFICIAL_ACCOUNT）
 * @returns {Promise<object>} 客服链接、电话、工作时间、公众号二维码等
 */
function config(group) {
  const params = group ? { group: group } : undefined
  if (env.useMock) return mock.resolve('cms.config', env.mockScene, params)
  return request.get('/cms/config', params)
}

/**
 * 用户协议 / 隐私政策（API-C-115，GET /cms/agreement）。
 *
 * @returns {Promise<object>} { userAgreementUrl, privacyUrl, version }
 */
function agreement() {
  if (env.useMock) return mock.resolve('cms.agreement', env.mockScene)
  return request.get('/cms/agreement')
}

/**
 * 通用字典项（API-C-116，GET /dict/{dictCode}），前端下拉/标签文案统一来源。
 *
 * @param {string} dictCode 字典编码
 * @returns {Promise<object>} { dictCode, items: [{value,label}] }
 */
function dict(dictCode) {
  if (env.useMock) return mock.resolve('cms.dict', env.mockScene, { dictCode })
  return request.get('/dict/' + dictCode)
}

module.exports = {
  config,
  agreement,
  dict,
}
