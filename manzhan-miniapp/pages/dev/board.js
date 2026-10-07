/**
 * TEMP-T03 · 组件/behavior 演示页（开发期专用）。
 *
 * ⚠️ 临时页面：**T05 批次收口时必须删除本页四件套并从 app.json 的 pages 移除**
 * （QA 会 grep「TEMP-T03」验证清理完成，详见 README「公共组件与 behaviors 使用约定」）。
 *
 * 演示内容：mock 场景切换、load-status 四态（含 empty-state / skeleton）、
 * list-footer 三态、price（正常/0/异常值）、countdown（5 秒归零 → finish）、
 * paging 冒烟（本地 3 页 × 2 条触底翻页到底 → no-more）、
 * need-login 拦截 + auth-sheet 唤起与动作重放、40110 实名门槛 toast 兜底。
 */
'use strict'

const env = require('../../config/env')
const ui = require('../../utils/ui')
const auth = require('../../services/auth')
const ApiError = require('../../utils/api-error').ApiError

const paging = require('../../behaviors/paging')
const loadStatus = require('../../behaviors/load-status')
const needLogin = require('../../behaviors/need-login')

Page({
  behaviors: [paging, loadStatus, needLogin],

  data: {
    /** mock 场景可选项（config/env.js#mockScene） */
    scenes: ['ok', 'empty', 'error', 'loading'],
    currentScene: env.mockScene,

    /** list-footer 三态演示值 */
    footerDemo: 'loading',

    /** countdown 演示：目标时间戳（onLoad 置为 5 秒后） */
    countdownTarget: 0,
    /** countdown finish 事件触发记录 */
    countdownFinishText: '尚未触发',

    /** 登录态展示（need-login 演示） */
    loginText: '未登录',

    /** price 演示固定值（分） */
    priceNormal: 5600,
    priceOriginal: 8800,
    priceLarge: 32800,
    /** 故意的脏值：非数字 → fen2yuan 归一 0.00 */
    priceBad: 'abc',
  },

  onLoad: function () {
    this.setData({
      countdownTarget: Date.now() + 5000,
      loginText: auth.getSession().hasToken ? '已登录' : '未登录',
    })
    // paging 冒烟：每页 2 条、共 6 条（3 页），触底 3 次后应落 no-more
    this.initPaging(2)
    this.showContent()
    this.refresh()
  },

  // ==================== mock 场景切换 ====================

  /**
   * 切换 config/env.js#mockScene（mock adapter 每次调用时读取，即时生效）。
   *
   * @param {object} e tap 事件（data-scene 携带目标场景）
   * @returns {void}
   */
  onSwitchScene: function (e) {
    const scene = e.currentTarget.dataset.scene
    if (!scene || scene === env.mockScene) return
    env.mockScene = scene
    this.setData({ currentScene: scene })
    ui.toast('mockScene 已切为 ' + scene)
  },

  // ==================== load-status 四态 ====================

  /** loading 态：渲染 skeleton */
  demoStatusLoading: function () {
    this.showLoading()
  },

  /** content 态：渲染正常内容 */
  demoStatusContent: function () {
    this.showContent()
  },

  /** empty 态：按 PRD §10.4 票券规范文案演示 */
  demoStatusEmpty: function () {
    this.showEmpty({
      emptyIcon: 'ticket',
      emptyTitle: '票券空空捏',
      emptyDesc: '去逛逛在售活动吧',
      emptyActionText: '去发现活动',
    })
  },

  /** error 态：empty-state 错误形态 + 重试 */
  demoStatusError: function () {
    this.showError({ errorDesc: '演示错误态：点击下方按钮触发 handleLoadAction 重试' })
  },

  /**
   * 空态引导按钮（empty 态的 bindaction）。
   *
   * @returns {void}
   */
  onEmptyAction: function () {
    ui.toast('empty-state action 事件已触发（此处应跳发现活动）')
  },

  // ==================== list-footer 三态 ====================

  /**
   * 切换 footer 演示状态。
   *
   * @param {object} e tap 事件（data-status）
   * @returns {void}
   */
  onSwitchFooter: function (e) {
    const status = e.currentTarget.dataset.status
    if (!status) return
    this.setData({ footerDemo: status })
  },

  // ==================== countdown ====================

  /**
   * countdown 归零回调（验证 finish 事件恰好触发一次并自动停表）。
   *
   * @returns {void}
   */
  onCountdownFinish: function () {
    this.setData({ countdownFinishText: 'finish 已触发 ✓（' + new Date().toLocaleTimeString() + '）' })
    ui.toast('countdown finish 事件已触发')
  },

  /** 重置 5 秒倒计时 */
  onRestartCountdown: function () {
    this.setData({
      countdownTarget: Date.now() + 5000,
      countdownFinishText: '尚未触发',
    })
  },

  // ==================== paging 冒烟（本地 3 页 × 2 条） ====================

  /**
   * paging behavior 契约方法：本地生成 3 页演示数据（total=6，每页 2 条）。
   *
   * @param {number} pageNum 页码（1 起）
   * @param {number} pageSize 每页条数
   * @returns {Promise<{list: Array<{id: number, name: string}>, total: number, hasNext: boolean}>} 分页结构
   */
  fetchPage: function (pageNum, pageSize) {
    return new Promise(function (resolve) {
      setTimeout(function () {
        const total = 6
        const start = (pageNum - 1) * pageSize
        const list = []
        for (let i = 0; i < pageSize && start + i < total; i++) {
          list.push({ id: start + i + 1, name: '演示活动 No.' + (start + i + 1) })
        }
        resolve({ list: list, total: total, hasNext: start + pageSize < total })
      }, 300)
    })
  },

  /** 模拟触底（免滚动直接翻页） */
  onSimulateReachBottom: function () {
    this.onReachBottom()
  },

  /** paging refresh()：重置回第 1 页 */
  onResetPaging: function () {
    this.refresh()
  },

  // ==================== need-login + auth-sheet ====================

  /**
   * 需登录动作演示：未登录 → 唤起 auth-sheet；登录成功 → 重放本动作。
   *
   * @returns {void}
   */
  onDemoGuardedAction: function () {
    const self = this
    this.runWithAuth(function () {
      ui.toast('原动作已重放：购买门票（登录成功后自动执行）')
      void self
    }, '登录后即可购买门票、报名活动与查看票券')
  },

  /**
   * 登录成功后追加逻辑（need-login behavior 的 afterAuthSuccess 钩子）。
   *
   * @returns {void}
   */
  afterAuthSuccess: function () {
    this.setData({ loginText: '已登录' })
  },

  /** 模拟 40110 实名门槛：验证 handleAuthError 的 toast 兜底 */
  onSimulateRealname: function () {
    const handled = this.handleAuthError(new ApiError(40110, '', ''))
    if (!handled) ui.toast('未命中实名门槛（不应出现）')
  },
})
