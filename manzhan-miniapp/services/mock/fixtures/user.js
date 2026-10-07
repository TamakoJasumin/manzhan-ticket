/**
 * fixtures：用户资料（A 组，契约 §5.1 API-C-003 / API-C-004）。
 * 字段与 §5.1 响应表逐字段一致。
 */
'use strict'

/** API-C-003 / API-C-004 共用的完整资料对象 */
function profile() {
  return {
    userId: '1923456789012345678',
    userNo: '27435518445',
    nickname: '阿宅本宅',
    avatarUrl: 'https://cdn.manzhan.example.com/avatar/a1b2c3.png',
    phoneMask: '138****8888',
    status: 'NORMAL',
    realnameVerified: true,
    realnameCount: 2,
    lastLoginAt: '2026-09-28 10:12:33',
  }
}

module.exports = {
  /** API-C-003 获取当前用户资料（GET /user/profile） */
  profile: {
    ok: function () {
      return profile()
    },
    empty: function () {
      const data = profile()
      data.nickname = ''
      data.avatarUrl = ''
      data.phoneMask = null
      data.realnameVerified = false
      data.realnameCount = 0
      return data
    },
    errorCode: 40001,
  },

  /** API-C-004 更新用户资料（PUT /user/profile），响应同 API-C-003 完整资料对象 */
  updateProfile: {
    ok: function (params) {
      const data = profile()
      if (params && params.nickname) data.nickname = params.nickname
      if (params && params.avatarUrl) data.avatarUrl = params.avatarUrl
      return data
    },
    errorCode: 40015,
  },

  /** API-C-105 报名进度提醒设置（PUT /user/signup-remind，§6 仅清单） */
  signupRemind: {
    ok: function (params) {
      return {
        signupItemId: (params && params.signupItemId) || '1880011223344590001',
        enabled: !!(params && params.enabled),
      }
    },
    errorCode: 40001,
  },

  /** API-C-117 绑定手机号（POST /user/phone，§6 P2 合规预留） */
  bindPhone: {
    ok: function () {
      return { phoneMask: '138****8888' }
    },
    errorCode: 40002,
  },

  /** API-C-118 账号注销（POST /user/cancel，§6 P2 合规预留） */
  cancel: {
    ok: function () {
      return { status: 'CANCELLED' }
    },
    errorCode: 40003,
  },
}
