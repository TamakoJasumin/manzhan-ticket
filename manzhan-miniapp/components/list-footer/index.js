/**
 * 列表底部组件（T03-02）：loading / no-more / error 三态。
 *
 * 与 behaviors/paging.js 配套：分页 behavior 维护 footerStatus，
 * 页面把状态透传给本组件即可；error 态整行可点，点击 emit retry
 * （paging behavior 的 onReachBottom / loadNext 即是重试入口）。
 *
 * props / events：
 * - props: status ∈ 'loading'（加载中…）| 'no-more'（没有更多活动啦~）|
 *          'error'（加载失败，点击重试，点击 emit retry）| 其它值（整块隐藏）
 * - events: retry（error 态点击时触发）
 */
'use strict'

Component({
  properties: {
    /** 底部状态：loading / no-more / error / 其它（隐藏） */
    status: { type: String, value: '' },
  },

  methods: {
    /**
     * error 态整行点击 → emit retry，由页面/behavior 决定重试动作。
     *
     * @private
     * @returns {void}
     */
    onRetry: function () {
      this.triggerEvent('retry', {})
    },
  },
})
