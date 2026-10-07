/**
 * 半屏登录授权弹层（T03-06）：底部滑出 panel，微信一键登录。
 *
 * ⚠️ 本组件是**全站唯一允许访问 services 的组件**（组件纪律的显式例外，
 * 因登录动作内聚在弹层内最不易被页面漏实现）。其余组件零网络访问。
 *
 * 流程：点击「微信一键登录」→ wx.login 取 code → services/auth.wxLogin(code)
 * （mock 环境由 services/mock 直接成功）→ 关闭弹层 + emit success；
 * 取消（遮罩 / 取消按钮）→ emit cancel，**不跳页、不丢上下文**
 * （与 T02 的 redirectUrl 机制、T03 behaviors/need-login 的动作重放对齐）。
 * 登录失败：toast 兜底文案，弹层保持打开可重试。
 *
 * props / events：
 * - props: show（Boolean，受控显示）、desc（说明文案，默认登录引导语）
 * - events: success（登录成功，弹层已自行关闭）、cancel（用户取消）
 */
'use strict'

const auth = require('../../services/auth')
const ui = require('../../utils/ui')
const codes = require('../../constants/codes')

Component({
  properties: {
    /** 受控显示：页面/behavior 通过 data 字段控制 */
    show: { type: Boolean, value: false },
    /** 说明文案 */
    desc: { type: String, value: '登录后即可购买门票、报名活动与查看票券' },
  },

  data: {
    /** 登录请求进行中（按钮 loading，防重复点击） */
    loading: false,
  },

  methods: {
    /**
     * 阻止冒泡/滚动穿透的空 handler（遮罩 catchtouchmove 与 panel catchtap 复用）。
     *
     * @private
     * @returns {void}
     */
    noop: function () {},

    /**
     * 取消：仅 emit cancel，不跳页、不清页面栈。
     *
     * @private
     * @returns {void}
     */
    onCancel: function () {
      if (this.data.loading) return
      this.triggerEvent('cancel', {})
    },

    /**
     * 微信一键登录：wx.login → services/auth.wxLogin → emit success。
     *
     * @private
     * @returns {void}
     */
    onLogin: function () {
      if (this.data.loading) return
      const self = this
      self.setData({ loading: true })

      wx.login({
        success: function (res) {
          if (!res || !res.code) {
            self._loginFail(codes.messageOf(codes.CODE_WX_LOGIN_FAIL, ''))
            return
          }
          auth
            .wxLogin(res.code)
            .then(function () {
              // 关闭弹层（组件自治）并通知调用方；动作重放由 behaviors/need-login 负责
              self.setData({ loading: false })
              self.triggerEvent('success', {})
            })
            .catch(function (error) {
              self.setData({ loading: false })
              ui.toast((error && error.message) || codes.messageOf(codes.CODE_WX_LOGIN_FAIL, ''))
            })
        },
        fail: function () {
          self._loginFail(codes.messageOf(codes.CODE_WX_LOGIN_FAIL, ''))
        },
      })
    },

    /**
     * 登录前置失败（wx.login 失败 / 无 code）：toast 兜底，弹层保持打开可重试。
     *
     * @private
     * @param {string} message 兜底文案
     * @returns {void}
     */
    _loginFail: function (message) {
      this.setData({ loading: false })
      ui.toast(message)
    },
  },
})
