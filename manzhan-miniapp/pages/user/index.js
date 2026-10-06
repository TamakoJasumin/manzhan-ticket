/** 「我的」页（占位）：展示登录态粗判，T04 批次落地个人中心 */
'use strict'

const { getAccessToken } = require('../../utils/request')

Page({
  data: {
    /** 是否已存在 token（真实有效性以接口 401 为准） */
    hasToken: false,
  },

  onShow() {
    // tabBar 页面每次切回都会触发 onShow，这里刷新登录态粗判
    this.setData({ hasToken: !!getAccessToken() })
  },
})
