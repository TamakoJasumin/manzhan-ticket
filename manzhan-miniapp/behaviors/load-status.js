/**
 * 加载状态机 behavior（T03-B2）：status ∈ loading / content / empty / error。
 *
 * 页面契约：
 * 1. `behaviors: [require('../../behaviors/load-status')]`；
 * 2. wxml 按 status 分支渲染（与 components 配套）：
 * ```xml
 * <skeleton wx:if="{{status === 'loading'}}" type="card" />
 * <empty-state wx:elif="{{status === 'empty'}}" icon="{{emptyIcon}}" title="{{emptyTitle}}"
 *   desc="{{emptyDesc}}" actionText="{{emptyActionText}}" bindaction="handleLoadAction" />
 * <empty-state wx:elif="{{status === 'error'}}" icon="error" title="{{errorTitle}}"
 *   desc="{{errorDesc}}" actionText="{{errorActionText}}" bindaction="handleLoadAction" />
 * <view wx:else><!-- 正常内容 --></view>
 * ```
 * 3. 空态/错误文案默认值在本 behavior data 中，页面在**自己的 data 里同名字段覆盖**
 *    （页面 data 优先于 behavior data），或运行时调 showEmpty/showError 传入。
 *
 * 重试约定：error 态点击重试 → `handleLoadAction` → 页面实现了 `onLoadRetry` 就调它；
 * 否则若页面同时挂了 paging behavior（有 refresh 方法）则自动调 `refresh()`；
 * 两者皆无则回到 loading 态（由页面自行接续拉取）。
 */
'use strict'

module.exports = Behavior({
  data: {
    /** 加载状态机：loading / content / empty / error */
    status: 'loading',

    /** ---- 空态文案（页面 data 同名可覆盖） ---- */
    emptyIcon: 'box',
    emptyTitle: '暂无数据',
    emptyDesc: '',
    emptyActionText: '',

    /** ---- 错误态文案（页面 data 同名可覆盖） ---- */
    errorTitle: '加载失败',
    errorDesc: '网络不太顺畅，请稍后重试',
    errorActionText: '点击重试',
  },

  methods: {
    /**
     * 通用状态切换（可携带文案覆盖）。
     *
     * @param {string} status 目标状态：loading / content / empty / error
     * @param {object} [options] 文案覆盖（emptyIcon/emptyTitle/emptyDesc/emptyActionText/
     *   errorTitle/errorDesc/errorActionText）
     * @returns {void}
     */
    setStatus: function (status, options) {
      const patch = { status: status }
      if (options) {
        const keys = [
          'emptyIcon',
          'emptyTitle',
          'emptyDesc',
          'emptyActionText',
          'errorTitle',
          'errorDesc',
          'errorActionText',
        ]
        for (let i = 0; i < keys.length; i++) {
          const key = keys[i]
          if (options[key] !== undefined) patch[key] = options[key]
        }
      }
      this.setData(patch)
    },

    /** 进入 loading（页面渲染 skeleton） */
    showLoading: function () {
      this.setStatus('loading')
    },

    /** 进入 content（页面渲染正常内容） */
    showContent: function () {
      this.setStatus('content')
    },

    /**
     * 进入空态（渲染 empty-state；文案默认值可被 options / 页面 data 覆盖）。
     *
     * @param {object} [options] 文案覆盖
     * @returns {void}
     */
    showEmpty: function (options) {
      this.setStatus('empty', options)
    },

    /**
     * 进入错误态（渲染 empty-state 错误形态 + 重试按钮）。
     *
     * @param {object} [options] 文案覆盖（如 errorDesc 可取 error.message）
     * @returns {void}
     */
    showError: function (options) {
      this.setStatus('error', options)
    },

    /**
     * empty-state 的 bindaction 统一入口（页面 wxml 固定绑定本方法）。
     * - error 态 → 走重试链路（onLoadRetry > refresh > 回 loading）；
     * - empty 态 → 调页面定义的 onEmptyAction（如有；如「去发现活动」跳转）。
     *
     * @returns {void}
     */
    handleLoadAction: function () {
      if (this.data.status === 'error') {
        if (typeof this.onLoadRetry === 'function') {
          this.onLoadRetry()
        } else if (typeof this.refresh === 'function') {
          // 与 paging behavior 自动协作
          this.refresh()
        } else {
          this.showLoading()
        }
        return
      }
      if (typeof this.onEmptyAction === 'function') {
        this.onEmptyAction()
      }
    },
  },
})
