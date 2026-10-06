/**
 * 首页 / 购票 tab（占位）：后续 T05 批次落地 Banner + 在售活动列表（API-C-005）。
 *
 * ⚠️ 页面纪律（T01-05 起生效）：
 * - 页面层**不得直接使用原生网络 API**（不得绕过 utils/request.js 直连），因此本页面的
 *   连通性自测按钮只在 **develop** 环境渲染，且真正的请求由 App 实例的 `pingHealth()` 发出；
 * - 该端点 `/actuator/health` 不属于契约接口，**生产 Nginx 只分流 `/api/`，
 *   此端点在生产环境不可达**，故绝不能进业务网络层。
 */
'use strict'

const env = require('../../config/env')
const ui = require('../../utils/ui')

Page({
  data: {
    title: '漫展票务',
    desc: '微信原生工程已就绪，页面与接口按批次落地。',
    /** 是否开发环境：仅 true 时渲染连通性自测按钮 */
    isDevelop: false,
    /** 当前环境标识（develop / trial / release），仅供调试面板展示 */
    envVersion: '',
    /** 当前后端地址，仅供调试面板展示 */
    apiBaseUrl: '',
    /** 连通性测试结果文案 */
    healthText: '',
  },

  onLoad() {
    // 占位页：后续批次按 T03 接口落地「Banner + 在售活动列表（API-C-005）」
    this.setData({
      isDevelop: env.isDevelop,
      envVersion: env.envVersion,
      apiBaseUrl: env.apiBaseUrl,
    })
  },

  /**
   * 连通性测试（仅开发环境可用）。
   *
   * @returns {void}
   */
  pingHealth() {
    if (!this.data.isDevelop) return

    const app = getApp()
    if (!app || typeof app.pingHealth !== 'function') {
      ui.toast('当前环境不支持该自测')
      return
    }

    const self = this
    self.setData({ healthText: '请求中…' })
    app
      .pingHealth()
      .then(function (result) {
        const text = result.ok ? '后端连通 ✓' : '后端状态码 ' + result.statusCode
        self.setData({ healthText: text })
        ui.toast(text)
      })
      .catch(function () {
        self.setData({ healthText: '后端不可达' })
        ui.toast('后端不可达，请确认 api-c 已启动')
      })
  },
})
