/**
 * 倒计时组件（T03-05）：目标时间戳倒计时，归零 emit finish 并停止。
 *
 * 典型场景：订单支付 15 分钟截止（T06 消费）。
 *
 * 防漂移设计：**每秒 tick 都用 `target - Date.now()` 时间戳差值重算剩余时间**，
 * 而非「计数器递减」——小程序切后台时 setInterval 会被宿主节流/暂停，
 * 计数器方案恢复前台后会残留「后台流逝的时间」，时间戳差值方案天然免疫。
 * 同时配合 pageLifetimes：页面 hide 时主动停表、show 时重算并续表，避免后台空转。
 * 组件销毁（detached）必须 clearInterval，杜绝定时器泄漏。
 *
 * props / events：
 * - props: target（目标时间戳，毫秒；≤ 当前时间视为已归零）、prefix（展示前缀文案，可选）
 * - events: finish（归零时恰好触发一次，携带 { target }）
 */
'use strict'

/** 补零到两位 */
function pad2(value) {
  return value < 10 ? '0' + value : String(value)
}

/**
 * 剩余毫秒 → 展示串：≥1h 用 HH:mm:ss，否则 mm:ss；负值归 00:00。
 *
 * @param {number} remainMs 剩余毫秒
 * @returns {string} 如 '14:59' / '01:02:03'
 */
function formatRemain(remainMs) {
  const total = remainMs > 0 ? Math.floor(remainMs / 1000) : 0
  const hours = Math.floor(total / 3600)
  const minutes = Math.floor((total % 3600) / 60)
  const seconds = total % 60
  if (hours > 0) {
    return pad2(hours) + ':' + pad2(minutes) + ':' + pad2(seconds)
  }
  return pad2(minutes) + ':' + pad2(seconds)
}

Component({
  properties: {
    /** 目标时间戳（毫秒），如订单支付截止 expireAt */
    target: {
      type: Number,
      value: 0,
      observer: function () {
        // target 在 wxml 初始化时就会触发 observer（可能早于 attached），用 _attached 守卫
        if (this._attached) {
          this._finished = false
          this._start()
        }
      },
    },
    /** 展示前缀，如 '支付剩余时间 ' */
    prefix: { type: String, value: '' },
  },

  data: {
    /** 当前展示串 */
    text: '--:--',
  },

  lifetimes: {
    attached: function () {
      this._attached = true
      this._timer = null
      this._finished = false
      this._start()
    },
    detached: function () {
      this._stop()
    },
  },

  pageLifetimes: {
    /** 所在页面隐藏：停表，避免后台空转（恢复前台后由时间戳差值保证准确） */
    hide: function () {
      this._stop()
    },
    /** 所在页面重新可见：未归零则立即重算并续表 */
    show: function () {
      if (this._attached && !this._finished) {
        this._start()
      }
    },
  },

  methods: {
    /**
     * 启动（先清旧表，防重复 interval 叠加）。
     *
     * @private
     * @returns {void}
     */
    _start: function () {
      this._stop()
      if (!this.data.target) return
      this._tick()
      const self = this
      this._timer = setInterval(function () {
        self._tick()
      }, 1000)
    },

    /**
     * 停表并清理 interval（detached / hide / 归零 / target 变更共用）。
     *
     * @private
     * @returns {void}
     */
    _stop: function () {
      if (this._timer) {
        clearInterval(this._timer)
        this._timer = null
      }
    },

    /**
     * 每 tick：用时间戳差值重算剩余时间（不计数，天然免疫后台节流漂移）。
     *
     * @private
     * @returns {void}
     */
    _tick: function () {
      const remain = this.data.target - Date.now()
      if (remain <= 0) {
        this.setData({ text: formatRemain(0) })
        this._stop()
        // finish 恰好触发一次：_finished 守卫 target 重设 / show 重入
        if (!this._finished) {
          this._finished = true
          this.triggerEvent('finish', { target: this.data.target })
        }
        return
      }
      this.setData({ text: formatRemain(remain) })
    },
  },
})
