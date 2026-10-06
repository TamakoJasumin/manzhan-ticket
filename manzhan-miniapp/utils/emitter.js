/**
 * 轻量事件总线（T01-04）。
 *
 * 存在的意义：把「网络层/服务层产生的全局副作用」与「页面 UI」解耦。
 * T02-03 会在此基础上挂载三个全局出口事件：
 *
 * | 事件名                | 触发时机                          | 典型消费方               |
 * |-----------------------|-----------------------------------|--------------------------|
 * | `auth:expired`        | 401 / 40001 / 40014 且续期失败    | App 订阅 → 弹授权半屏    |
 * | `auth:need-realname`  | 业务码 40110 未实名（PRD Q6 门槛） | 页面 → 引导实名          |
 * | `rate:limited`        | 429 / 40004 限流                  | App 统一 toast（仅一次） |
 *
 * 实现取舍：使用普通对象 + 数组而非 Map/Set，避免低版本基础库兼容问题；
 * emit 时对监听列表做快照，防止监听者在回调里 off 自己导致遍历错乱。
 */
'use strict'

/** 事件名 → 监听函数列表 */
const listeners = {}

/**
 * 注册监听。
 *
 * @param {string} event 事件名
 * @param {Function} handler 监听函数，签名为 (payload) => void
 * @returns {Function} 取消监听的函数（调用即等同于 off(event, handler)）
 */
function on(event, handler) {
  if (typeof event !== 'string' || typeof handler !== 'function') return function () {}
  if (!listeners[event]) listeners[event] = []
  listeners[event].push(handler)

  return function unsubscribe() {
    off(event, handler)
  }
}

/**
 * 注册一次性监听（触发一次后自动注销）。
 *
 * @param {string} event 事件名
 * @param {Function} handler 监听函数
 * @returns {Function} 取消监听的函数
 */
function once(event, handler) {
  const unsubscribe = on(event, function (payload) {
    unsubscribe()
    handler(payload)
  })
  return unsubscribe
}

/**
 * 注销监听。
 *
 * @param {string} event 事件名
 * @param {Function} [handler] 指定监听函数；不传则清空该事件全部监听
 * @returns {void}
 */
function off(event, handler) {
  const exists = listeners[event]
  if (!exists) return
  if (typeof handler !== 'function') {
    delete listeners[event]
    return
  }
  const next = []
  for (let i = 0; i < exists.length; i++) {
    if (exists[i] !== handler) next.push(exists[i])
  }
  if (next.length) {
    listeners[event] = next
  } else {
    delete listeners[event]
  }
}

/**
 * 触发事件。
 *
 * 单个监听抛错不影响其它监听，仅在 Console 留痕，避免一个坏监听拖垮整条链路。
 *
 * @param {string} event 事件名
 * @param {*} [payload] 载荷
 * @returns {void}
 */
function emit(event, payload) {
  const exists = listeners[event]
  if (!exists || !exists.length) return

  const snapshot = exists.slice()
  for (let i = 0; i < snapshot.length; i++) {
    try {
      snapshot[i](payload)
    } catch (error) {
      console.error('[emitter] handler error on "' + event + '":', error)
    }
  }
}

/**
 * 清空全部监听（一般仅用于测试或小程序重启）。
 *
 * @returns {void}
 */
function clear() {
  Object.keys(listeners).forEach(function (event) {
    delete listeners[event]
  })
}

module.exports = {
  on,
  once,
  off,
  emit,
  clear,
}
