/**
 * 环境配置转发层（T01-03 后降级为本形态）。
 *
 * ⚠️ 本文件**不再持有任何环境开关**：真正的环境判定统一在 `config/env.js`，
 *    由微信小程序宿主的 `envVersion` 自动完成，从而消掉「release 忘改 ENV 导致线上白屏」的根因。
 *    本文件只负责：
 *    1. 提供与运行环境无关的本层常量（如 storage key）；
 *    2. 转发 `config/env.js` 的产出，使既有调用方（`utils/request.js` 等）
 *       不必改动 require 路径即可继续按原名字取值。
 *
 * 目录约定：`config/` 与 `utils/` 平级，故本文件用 `../config/env` 引用。
 */
'use strict'

const env = require('../config/env')

/** 本地存储 key（与登录态相关的唯一真源） */
const STORAGE_KEYS = {
  ACCESS_TOKEN: 'accessToken',
  REFRESH_TOKEN: 'refreshToken',
  /** 登录会话本地快照（T02-02：services/auth.js 写入，getSession 读取） */
  SESSION: 'session',
}

module.exports = {
  /** 当前环境标识（develop / trial / release），取自 config/env.js */
  ENV_VERSION: env.envVersion,
  /** 当前生效的网关地址 */
  API_BASE_URL: env.apiBaseUrl,
  /** 是否为开发环境 */
  IS_DEVELOP: env.isDevelop,
  DEV_BASE_URL: env.DEV_BASE_URL,
  TEST_BASE_URL: env.TEST_BASE_URL,
  PROD_BASE_URL: env.PROD_BASE_URL,
  STORAGE_KEYS,
  /** 透出完整 env 对象，便于页面按需取 isTrial / isRelease 等细粒度判断 */
  env,
}
