/**
 * fixtures：登录与令牌（A 组，契约 §5.1）。
 *
 * 字段对齐口径：`docs/API-CONTRACT-MINIAPP.md` §5.1 逐接口响应表，
 * **字段漂移即视为缺陷**。ok 为函数时按 params 定制数据。
 */
'use strict'

module.exports = {
  /** API-C-001 微信登录（POST /auth/wx-login）响应 data */
  wxLogin: {
    ok: function (params) {
      void params
      return {
        accessToken: 'mock.accessToken.header.mockpayload.mocksign',
        refreshToken: 'mock.refreshToken.header.mockpayload.mocksign',
        expiresIn: 7200,
        tokenType: 'Bearer',
        isNewUser: false,
        realnameVerified: true,
        userInfo: {
          userId: '1923456789012345678',
          userNo: '27435518445',
          nickname: '阿宅本宅',
          avatarUrl: 'https://cdn.manzhan.example.com/avatar/a1b2c3.png',
        },
      }
    },
    // 空态场景对登录无意义，复用 ok
    empty: function (params) {
      return module.exports.wxLogin.ok(params)
    },
    errorCode: 40011,
  },

  /** API-C-002 刷新令牌（POST /auth/refresh）响应 data（轮换：双 token 都换新） */
  refresh: {
    ok: function (params) {
      void params
      return {
        accessToken: 'mock.accessToken.new.mockpayload.mocksign',
        refreshToken: 'mock.refreshToken.new.mockpayload.mocksign',
        expiresIn: 7200,
        tokenType: 'Bearer',
      }
    },
    empty: function (params) {
      return module.exports.refresh.ok(params)
    },
    errorCode: 40014,
  },
}
