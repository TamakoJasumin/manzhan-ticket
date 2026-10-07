/**
 * 空态组件（T03-01）：插画 + 主文案 + 副文案 + 引导按钮（可选）。
 *
 * 纯展示组件：不做网络访问、不依赖 services，文案与插画 key 一律由页面传入。
 *
 * 规范文案对照（PRD §10.4，页面传入时对齐本表，组件不写死）：
 * | 场景   | title        | desc（建议）                  | actionText   |
 * |--------|--------------|-------------------------------|--------------|
 * | 票券   | 票券空空捏   | 去逛逛在售活动吧              | 去发现活动   |
 * | 通行证 | 证件空空捏   | 该活动暂无可展示的通行证      | —            |
 * | 订单   | 暂无订单     | 买好票就会出现在这里哦        | 去发现活动   |
 * | 报名   | 暂无报名记录 | 报名通过后会在这里展示        | 去发现活动   |
 * | 错误   | 加载失败     | 网络不太顺畅，请稍后重试      | 点击重试     |
 *
 * props / events：
 * - props: icon（插画 key：ticket/pass/box/error，默认 box）、title、desc、actionText（空则不渲染按钮）
 * - events: action（引导按钮点击时触发；未配置 actionText 时永不触发）
 */
'use strict'

const illustrations = require('../assets')

Component({
  properties: {
    /** 插画 key（components/assets.js 的导出名） */
    icon: {
      type: String,
      value: 'box',
      observer: function () {
        this._renderIcon()
      },
    },
    /** 主文案 */
    title: { type: String, value: '' },
    /** 副文案 */
    desc: { type: String, value: '' },
    /** 引导按钮文案；为空表示不渲染按钮 */
    actionText: { type: String, value: '' },
  },

  data: {
    /** 解析后的插画 data URI（base64 SVG） */
    imageSrc: '',
  },

  lifetimes: {
    attached: function () {
      this._renderIcon()
    },
  },

  methods: {
    /**
     * 按 icon key 解析插画资源；未知 key 回落到 box，保证永不空图。
     *
     * @private
     * @returns {void}
     */
    _renderIcon: function () {
      const key = this.data.icon
      this.setData({ imageSrc: illustrations[key] || illustrations.box })
    },

    /**
     * 引导按钮点击 → 只 emit，不跳页（跳转目标由页面决定）。
     *
     * @private
     * @returns {void}
     */
    onAction: function () {
      if (!this.data.actionText) return
      this.triggerEvent('action', { icon: this.data.icon })
    },
  },
})
