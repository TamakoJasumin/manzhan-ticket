/**
 * 骨架屏组件（T03-03）：card（活动卡片形）/ list（列表行形）两种预设。
 *
 * 纯 WXSS 渐变 shimmer 动画，零图片、零网络访问。
 * 配合 behaviors/load-status.js：status === 'loading' 时由页面渲染本组件。
 *
 * props / events：
 * - props: type ∈ 'card' | 'list'（默认 card）；count（卡片数/行数，1~10，默认 3）
 * - events: 无
 */
'use strict'

/** 条数上限：防止误传超大值把 setData 撑爆 */
const MAX_COUNT = 10

/** 默认条数 */
const DEFAULT_COUNT = 3

Component({
  properties: {
    /** 预设形态：card（活动卡片形）/ list（列表行形） */
    type: { type: String, value: 'card' },
    /** 卡片数 / 行数 */
    count: {
      type: Number,
      value: DEFAULT_COUNT,
      observer: function () {
        this._rebuild()
      },
    },
  },

  data: {
    /** wx:for 数据源（1..n 的序号数组） */
    items: [],
  },

  lifetimes: {
    attached: function () {
      this._rebuild()
    },
  },

  methods: {
    /**
     * 按 count 重建占位条目数组（钳制在 1~MAX_COUNT）。
     *
     * @private
     * @returns {void}
     */
    _rebuild: function () {
      const raw = Number(this.data.count)
      const n = isFinite(raw) && raw >= 1 ? Math.min(Math.floor(raw), MAX_COUNT) : DEFAULT_COUNT
      const items = []
      for (let i = 0; i < n; i++) items.push(i)
      this.setData({ items: items })
    },
  },
})
