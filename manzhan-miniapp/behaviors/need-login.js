/**
 * 登录拦截 behavior（T03-B3）：未登录唤起 auth-sheet 半屏，登录成功后重放原动作。
 *
 * 设计要点（对齐 T02 redirectUrl 机制 / T03 auth-sheet）：
 * - **不跳页**：半屏弹层就地登录，不丢当前页滚动位置与浏览上下文；
 * - **动作重放**：未登录时把原动作包成回调存入 `this._pendingAuthAction`，
 *   auth-sheet 登录成功（success）后自动重放一次；
 * - **实名门槛（40110）本批只做 toast 兜底**：「请先完成实名认证后再继续」，
 *   实名页 T06 落地后接通回跳重放（app.js 的 auth:need-realname 出口已记 redirectUrl）。
 *
 * 页面契约：
 * 1. `behaviors: [require('../../behaviors/need-login')]`；
 * 2. wxml 放 `<auth-sheet show="{{showAuthSheet}}" desc="{{authSheetDesc}}"
 *    bindsuccess="onAuthSheetSuccess" bindcancel="onAuthSheetCancel" />`；
 * 3. 需登录的动作统一写 `this.runWithAuth(function () { ...原动作... }, '登录引导文案')`；
 * 4. 成功后需追加逻辑（如刷新登录态徽标）时，定义 `afterAuthSuccess()` 钩子
 *    （勿覆写 onAuthSheetSuccess 本身，重放逻辑在 behavior 内）。
 */
'use strict'

const auth = require('../services/auth')
const ui = require('../utils/ui')
const codes = require('../constants/codes')

/** 实名门槛兜底文案（与 constants/codes.js 40110 对齐，T06 实名页落地前专用） */
const NEED_REALNAME_TEXT = '请先完成实名认证后再继续'

module.exports = Behavior({
  data: {
    /** auth-sheet 受控显示 */
    showAuthSheet: false,
    /** auth-sheet 说明文案（runWithAuth 第二参传入） */
    authSheetDesc: '',
  },

  methods: {
    /**
     * 登录门槛包装：已登录直接执行；未登录记录原动作并唤起 auth-sheet。
     *
     * @param {Function} action 原动作（无参函数；重放时不传参，闭包自带上下文）
     * @param {string} [desc] auth-sheet 说明文案
     * @returns {boolean} true=已登录直接执行；false=已唤起弹层等待登录
     */
    runWithAuth: function (action, desc) {
      if (typeof action !== 'function') return false
      if (auth.getSession().hasToken) {
        action()
        return true
      }
      // 记录待重放动作（仅保留最新一次；用户取消即作废，符合直觉）
      this._pendingAuthAction = action
      this.setData({
        showAuthSheet: true,
        authSheetDesc: desc || '登录后即可继续当前操作',
      })
      return false
    },

    /**
     * auth-sheet 登录成功（页面 wxml 固定绑定本方法）：
     * 关弹层 → 重放原动作 → 触发 afterAuthSuccess 钩子。
     *
     * @returns {void}
     */
    onAuthSheetSuccess: function () {
      const pending = this._pendingAuthAction
      this._pendingAuthAction = null
      this.setData({ showAuthSheet: false })

      // 登录成功后立即重放原动作（登录态已由 services/auth.wxLogin 写入 storage）
      if (typeof pending === 'function') {
        pending()
      }
      if (typeof this.afterAuthSuccess === 'function') {
        this.afterAuthSuccess()
      }
    },

    /**
     * auth-sheet 取消（页面 wxml 固定绑定本方法）：
     * 关弹层、作废待重放动作，**不跳页、无任何提示**（用户主动放弃）。
     *
     * @returns {void}
     */
    onAuthSheetCancel: function () {
      this._pendingAuthAction = null
      this.setData({ showAuthSheet: false })
    },

    /**
     * 动作类 ApiError 的统一善后：实名门槛（40110）toast 兜底。
     *
     * 用法：页面 catch 到动作错误后调用 `if (this.handleAuthError(error)) return`，
     * 命中实名门槛返回 true（已 toast，页面无需再处理）；其余错误返回 false 交回页面。
     *
     * @param {object} error ApiError（含 isRealnameRequired 判定）
     * @returns {boolean} 是否已兜底处理
     */
    handleAuthError: function (error) {
      if (error && typeof error.isRealnameRequired === 'function' && error.isRealnameRequired()) {
        ui.toast(codes.messageOf(codes.CODE_NEED_REALNAME, NEED_REALNAME_TEXT))
        return true
      }
      return false
    },
  },
})
