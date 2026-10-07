/**
 * 分页 behavior（T03-B1）：注入触底翻页 / 下拉刷新 / footer 三态。
 *
 * 页面契约：
 * 1. `behaviors: [require('../../behaviors/paging')]`；
 * 2. 实现 `fetchPage(pageNum, pageSize)`，返回 Promise<{list, total, hasNext}>
 *    （对齐契约分页结构 `{ list, total, hasNext }`，list 允许为空数组）；
 * 3. onLoad 里调 `this.initPaging(pageSize)`（可省略，默认 20，上限 100，钳制 1~100）
 *    并按需 `this.refresh()` 拉首屏；
 * 4. wxml 底部放 `<list-footer status="{{footerStatus}}" bindretry="onReachBottom" />`；
 * 5. 下拉刷新需页面 json 开 `"enablePullDownRefresh": true`（behavior 已实现
 *    onPullDownRefresh：refresh 后 wx.stopPullDownRefresh，成功失败都会停）。
 *
 * 行为细节：
 * - `hasNext === false` 后触底不再请求，footer 固定 no-more；
 * - 请求中重复触底被 `_fetching` 吞掉（防连击重复翻页）；
 * - 翻页失败不吞结果：footerStatus 置 error，且 **pageNum 回滚**（重试仍请求同一页）；
 * - 首屏（reset）拉空列表 → hasNext 置 false，footer 落 no-more（空态由 load-status 负责）。
 */
'use strict'

/** 默认每页条数 */
const DEFAULT_PAGE_SIZE = 20

/** 每页条数上限 */
const MAX_PAGE_SIZE = 100

module.exports = Behavior({
  data: {
    /** 当前页码（从 1 起） */
    pageNum: 1,
    /** 每页条数（initPaging 钳制后落在此处） */
    pageSize: DEFAULT_PAGE_SIZE,
    /** 是否还有下一页 */
    hasNext: false,
    /** 总条数（透传自 fetchPage 结果，页面可展示） */
    total: 0,
    /** 累计列表（refresh 重置 / loadNext 追加） */
    list: [],
    /** list-footer 三态：'loading' | 'no-more' | 'error' | 'none'（隐藏） */
    footerStatus: 'none',
  },

  methods: {
    /**
     * 初始化每页条数（onLoad 调用；不传用默认 20）。
     *
     * @param {number} [pageSize] 每页条数
     * @returns {void}
     */
    initPaging: function (pageSize) {
      const raw = Number(pageSize)
      const size = isFinite(raw) && raw >= 1 ? Math.min(Math.floor(raw), MAX_PAGE_SIZE) : DEFAULT_PAGE_SIZE
      this.setData({ pageSize: size })
    },

    /**
     * 重置刷新：pageNum 归 1、清列表后重新拉取（下拉刷新 / 错误重试入口）。
     *
     * @returns {Promise<boolean>} 本轮 fetch 是否成功
     */
    refresh: function () {
      return this._fetchPage(true)
    },

    /**
     * 加载下一页（触底入口）；翻页中或无下一页时静默忽略。
     *
     * @returns {Promise<boolean>} 本轮 fetch 是否成功（被忽略时 resolve false）
     */
    loadNext: function () {
      return this._fetchPage(false)
    },

    /**
     * 页面触底：直接映射到 loadNext。
     *
     * @returns {Promise<boolean>} 本轮 fetch 是否成功
     */
    onReachBottom: function () {
      return this._fetchPage(false)
    },

    /**
     * 下拉刷新：refresh 后无论成败都 stopPullDownRefresh。
     * 页面需在 json 开 `enablePullDownRefresh` 才会触发本钩子。
     *
     * @returns {Promise<boolean>} 本轮 fetch 是否成功
     */
    onPullDownRefresh: function () {
      const done = function () {
        wx.stopPullDownRefresh()
      }
      return this._fetchPage(true).then(done, done)
    },

    /**
     * 分页核心：调用页面的 fetchPage 并维护 list / footerStatus / pageNum。
     *
     * @private
     * @param {boolean} reset true=重置拉首屏（替换列表），false=追加下一页
     * @returns {Promise<boolean>} 是否成功
     */
    _fetchPage: function (reset) {
      // 页面未实现 fetchPage：视为接线错误，直接拒绝而非静默
      if (typeof this.fetchPage !== 'function') {
        return Promise.reject(new Error('[paging] 页面必须实现 fetchPage(pageNum, pageSize)'))
      }

      // 防抖：请求中忽略触底/刷新
      if (this._pagingFetching) return Promise.resolve(false)

      // 已到底且非 reset：不再请求（footer 已是 no-more）
      if (!reset && this._pagingLoaded && !this.data.hasNext) return Promise.resolve(false)

      const targetPage = reset ? 1 : this.data.pageNum + 1
      const pageSize = this.data.pageSize
      const self = this

      this._pagingFetching = true
      this.setData({ footerStatus: reset ? 'none' : 'loading' })

      return Promise.resolve(this.fetchPage(targetPage, pageSize)).then(
        function (result) {
          const items = (result && result.list) || []
          const total = result && typeof result.total === 'number' ? result.total : 0
          const hasNext = !!(result && result.hasNext)
          const list = reset ? items : self.data.list.concat(items)
          self._pagingLoaded = true
          self._pagingFetching = false
          self.setData({
            pageNum: targetPage,
            list: list,
            total: total,
            hasNext: hasNext,
            // 空列表也落 no-more：空态文案由 load-status/页面负责，footer 不再转圈
            footerStatus: hasNext ? 'none' : 'no-more',
          })
          return true
        },
        function (error) {
          self._pagingFetching = false
          self.setData({ footerStatus: 'error' })
          // 把错误抛回给调用方（页面可感知具体 ApiError）；refresh 的下拉分支已兜底 stopPullDownRefresh
          throw error
        }
      )
    },
  },
})
