/**
 * 金额组件（T03-04）：props 传「分」，内部只调 utils/format.fen2yuan。
 *
 * 纪律：**全站金额唯一 /100 出口是 utils/format.fen2yuan**，本组件是展示层的
 * 唯一推荐入口（另一合法入口是页面直接调 format.fen2yuan/yuan），
 * 组件内与页面内都禁止再出现金额除法或 toFixed。
 *
 * props / events：
 * - props: value（金额，单位分；number/string，脏值由 fen2yuan 归一为 '0.00'）、
 *          original（划线原价，单位分；≤0 / 非数字 / null 时不渲染）、
 *          size ∈ 'lg' | 'md' | 'sm'（默认 md）
 * - events: 无（纯展示）
 */
'use strict'

const format = require('../../utils/format')

Component({
  properties: {
    /** 金额（分） */
    value: {
      type: null,
      value: 0,
      observer: function () {
        this._render()
      },
    },
    /** 划线原价（分），可选；非法/≤0 不渲染 */
    original: {
      type: null,
      value: null,
      observer: function () {
        this._render()
      },
    },
    /** 尺寸：lg / md / sm */
    size: { type: String, value: 'md' },
  },

  data: {
    /** 主价展示串（元，两位小数，不含 ¥） */
    main: '0.00',
    /** 划线原价展示串 */
    originalText: '',
    /** 是否渲染划线原价 */
    hasOriginal: false,
  },

  lifetimes: {
    attached: function () {
      this._render()
    },
  },

  methods: {
    /**
     * 重算展示串。转换一律走 format.fen2yuan，本方法内不做任何金额运算。
     *
     * @private
     * @returns {void}
     */
    _render: function () {
      const original = this.data.original
      // 可见性判定只做「是否为有效正数」判断，不做金额换算
      const originalNum = Number(original)
      const hasOriginal = original !== null && original !== '' && isFinite(originalNum) && originalNum > 0
      this.setData({
        main: format.fen2yuan(this.data.value),
        hasOriginal: hasOriginal,
        originalText: hasOriginal ? format.fen2yuan(original) : '',
      })
    },
  },
})
