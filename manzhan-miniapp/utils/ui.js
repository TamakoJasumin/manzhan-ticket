/**
 * UI 交互封装（T01-04）。
 *
 * 收口原因：`wx.showToast` / `wx.showLoading` / `wx.showModal` 散落在各页面时，
 * 文案长度、icon 口径、loading 是否 mask、`showLoading` 与 `showToast` 互斥踩坑
 * 等问题会反复出现。统一从这里出去，后续要做「同文案 N 秒内不重复弹」也只改一处。
 *
 * 纪律：
 * - toast 默认 `icon: 'none'`，成功/失败语义明确时才用 success / error；
 * - loading 默认 `mask: true`，避免加载期间用户误触；
 * - 页面禁止直接调用 `wx.showXxx`，一律走本模块。
 */
'use strict'

/** toast 默认持续时间（毫秒） */
const DEFAULT_DURATION = 2000

/** toast 默认标题（兜底，避免出现空白提示） */
const DEFAULT_TOAST_TEXT = '操作完成'

/**
 * 轻量提示。
 *
 * @param {string} title 提示文案；为空时用兜底文案
 * @param {object} [options] 透传给 wx.showToast 的额外配置
 * @returns {void}
 */
function toast(title, options) {
  wx.showToast(
    Object.assign(
      {
        title: title || DEFAULT_TOAST_TEXT,
        icon: 'none',
        duration: DEFAULT_DURATION,
      },
      options || {}
    )
  )
}

/**
 * 成功提示（带对勾）。
 *
 * @param {string} title 提示文案
 * @returns {void}
 */
function success(title) {
  toast(title, { icon: 'success' })
}

/**
 * 失败提示（无图标，避免-native error 图标语义过重）。
 *
 * @param {string} title 提示文案
 * @returns {void}
 */
function error(title) {
  toast(title)
}

/**
 * 显示加载中。
 *
 * @param {string} [title] 加载文案，默认 '加载中'
 * @returns {void}
 */
function loading(title) {
  wx.showLoading({
    title: title || '加载中',
    mask: true,
  })
}

/**
 * 隐藏加载中。未展示过 loading 时调用是安全的。
 *
 * @returns {void}
 */
function hideLoading() {
  wx.hideLoading()
}

/**
 * 二次确认弹窗。
 *
 * @param {object} options 弹窗配置
 * @param {string} [options.title] 标题，默认 '提示'
 * @param {string} [options.content] 内容
 * @param {string} [options.confirmText] 确认按钮文案，默认 '确定'
 * @param {string} [options.cancelText] 取消按钮文案，默认 '取消'
 * @param {string} [options.confirmColor] 确认按钮颜色（主色变量暂不支持在 JS 中使用，需写字面量）
 * @returns {Promise<boolean>} 用户点击确认 resolve true，取消 resolve false
 */
function confirm(options) {
  const opts = options || {}
  return new Promise(function (resolve) {
    wx.showModal({
      title: opts.title || '提示',
      content: opts.content || '',
      confirmText: opts.confirmText || '确定',
      cancelText: opts.cancelText || '取消',
      confirmColor: opts.confirmColor || '#ff5a5f',
      success(res) {
        resolve(!!res.confirm)
      },
      fail() {
        resolve(false)
      },
    })
  })
}

/**
 * 单按钮提示弹窗（用于「必须让用户读到」的强提示）。
 *
 * @param {object} options 弹窗配置
 * @param {string} [options.title] 标题，默认 '提示'
 * @param {string} [options.content] 内容
 * @param {string} [options.confirmText] 按钮文案，默认 '我知道了'
 * @returns {Promise<boolean>} 用户点击后 resolve true，异常 resolve false
 */
function modal(options) {
  const opts = options || {}
  return new Promise(function (resolve) {
    wx.showModal({
      title: opts.title || '提示',
      content: opts.content || '',
      showCancel: false,
      confirmText: opts.confirmText || '我知道了',
      confirmColor: opts.confirmColor || '#ff5a5f',
      success() {
        resolve(true)
      },
      fail() {
        resolve(false)
      },
    })
  })
}

module.exports = {
  DEFAULT_DURATION,
  DEFAULT_TOAST_TEXT,
  toast,
  success,
  error,
  loading,
  hideLoading,
  confirm,
  modal,
}
