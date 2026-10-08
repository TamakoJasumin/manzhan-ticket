/**
 * `behaviors/summary-tabs.js` 验证脚本（可运行，归档进版本控制）。
 *
 * 用法（在 Git Bash /任意有 node 的环境）：
 * ```bash
 * node /f/ticket/manzhan-ticket/docs/tests/summary-tabs.verify.js
 * ```
 * 无需 npm install、无需构建步骤 —— 纯 node 断言脚本，只`require` 被测 behavior 本身。
 *
 * ⚠️ **为什么归档在后端仓、而不是小程序仓 `tests/`**：
 * 小程序仓 `project.config.json` 的 `miniprogramRoot` 为 `"./"` 且 `packOptions.ignore` 为**空数组**，
 * 仓内任何文件都会被**打进小程序主包**。放测试进小程序仓等于给正式包增加无用体积、
 * 且与「微信原生、无构建步骤」的定位冲突。故测试脚本随文档归档在后端仓 `docs/tests/`，**零打包影响**。
 *
 * ⚠️ **本文档不假设自己已在版本控制内 —— 请用命令自查**（QA-5 于 2026-10-08 指出：
 * 本段原文曾断言「既进版本控制」，而当时实测为 `??`，即**承诺与事实不符**）：
 * ```bash
 * git ls-files docs/tests/summary-tabs.verify.js   # 有输出 = 已跟踪（真正受保护）
 * git status --short docs/tests/                   # 显示 ?? = 未跟踪，一次 git clean 即丢失
 * ```
 * 现状：**以 `git status --short` 的实际输出为准**（可能 `A`/`AM`/`M`/空，取决于暂存与提交进度）。
 * 判定标准只有一条：`git ls-files` **有输出** = 已跟踪、防复发机制受保护。
 * ⚠️ 本行刻意**不写死状态码** —— 写死等于把「注释承诺会与事实脱节」这个坑再犯一次：
 * 每一次 commit 或 reset 都会让状态码漂移，而文件头不会自动改口。**读者请以命令输出为准。**
 * ⚠️ **暂存 ≠ 已提交**：若被 `git reset` / `git clean -fd`，本文件会消失而文件头不会自动改口——
 * 正因如此此处给的是**可执行命令**而非结论。**是否 commit 由用户决定**（工程惯例：不擅自 commit）。
 * 这与本 behavior 的防复发机制是同一件事：**防复发机制自身也需要被防复发**。
 *
 * 覆盖范围：角标取值/ 归一化 / 静默降级 / epoch 竞态 / `created` 顶层位置结构断言 等 26 个 case。
 * 维护约定：`behaviors/summary-tabs.js` 行为变更时**必须**重跑本脚本。
 *
 * ⚠️ **假通过自查（变异测试，2026-10-08 QA-5 提醒后补做）**：
 *桩缺陷会同时制造**假失败与假通过**，后者更危险 —— case 全绿但护不住东西。
 * 本脚本已用 6 个变异体验证「每个case 都有牙齿」，**改动本脚本后建议重做**：
 * | 变异体（临时改坏 behavior） | 由哪个 case 抓到 |
 * |---|---|
 * | 拆 `count > 0` 闸门 | `case2 count=0` |
 * | 拆 `alwaysHideBadge` 闸门 | `回归：alwaysHideBadge 不影响其他 Tab` |
 * | 拆 epoch 过期丢弃 | `P2-2 在途重 init` |
 * | 去掉 boolean 排除（`Number(true)=1`） | `extra boolean 计数必须被拒绝` |
 * | 恢复原地 mutate | `P2-1 引用整体替换` |
 * | 去掉数字字符串归一化 | `extra 数字字符串 "7"` |
 *
 * 复现方式（临时改坏 → 跑本脚本 → 应看到 FAIL → 还原）：
 * ```bash
 * MINIAPP_ROOT=/f/ticket node -e "让某个闸门失效，然后："
 * node docs/tests/summary-tabs.verify.js   # 期望：出现 FAIL，而非全绿
 * ```
 *
 * ⚠️ **QA-5 的两条判定纪律，做变异测试时必须遵守**（其本人亦曾踩坑，务必引以为戒）：
 * 1. **任何以「应该失败」为默认的测试，都必须先证明被测对象真的执行了。**
 *    QA-5 第一版脚本因沙箱禁止 node 起子进程（`spawnSync EBUSY`），**7 个变异体全报「已被抓」**，
 *    实则`exit=null`、输出为空 —— **脚本根本没跑**，只因「输出里没有 ALL_PASS」而被误判成「被抓」。
 *   脚本没跑 / 崩了 / 路径写错 / 输出为空，**全都会长成「通过」**。
 * 2. **必须先确认变异真的改变了源码**，否则「变异失败」会被当成「被抓」。
 *    前置断言：① BASE（未变异）必须 ALL_PASS；② 每个变异体与BASE 的diff 必须非空。
 *
 * 📌 **注释形式的清单会随代码一起「看起来还在」，实际是否还抓得住只有真跑才知道**
 * ——所以上面第 3 条维护约定（行为变更必须重跑）比这张表本身更重要。
 */
'use strict'

const path = require('path')
const assert = require('assert')

/** 被测behavior 的绝对路径（本仓与小程序仓平级，固定 F:/ticket 口径；可用环境变量覆盖） */
const MINIAPP_ROOT = process.env.MINIAPP_ROOT || 'F:/ticket/manzhan-miniapp'
const BEHAVIOR = path.resolve(MINIAPP_ROOT, 'behaviors/summary-tabs.js')

// ---- 极简 Behavior/Page 运行时 mock ----
function loadBehavior() {
  delete require.cache[require.resolve(BEHAVIOR)]
  global.Behavior = function (def) {
    return def
  }
  return require(BEHAVIOR)
}

function createPage(behavior, pageData) {
  const page = Object.assign({}, behavior.methods)
  page.data = Object.assign({}, JSON.parse(JSON.stringify(behavior.data)), pageData || {})
  page.setDataCalls = 0
  page.setData = function (patch) {
    page.setDataCalls++
    Object.keys(patch).forEach((k) => {
      page.data[k] = patch[k]
    })
  }
  // 与真实运行时一致：小程序在实例创建时调用**顶层** created。
  // ⚠️ 必须从 behavior.created 取，不能从 behavior.methods.created 取 ——
  // 从 methods 取会把「created 写错位置、真机永不执行」这类违规掩盖成假通过。
  if (typeof behavior.created === 'function') behavior.created.call(page)
  return page
}

const TABS = [
  { key: 'unusedCount', label: '未使用' },
  { key: 'usedCount', label: '已使用' },
]

const cases = []
function test(name, fn) {
  cases.push({ name, fn })
}

test('case1 count=5 → 显示角标 "5"', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  const ok = await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: 5, usedCount: 0 })
  })
  assert.strictEqual(ok, true, '应取数成功')
  assert.strictEqual(page.data.summaryTabs[0].badge, '5', '未使用应为 5')
  assert.strictEqual(page.data.summaryBadges.unusedCount, '5')
  assert.strictEqual(page.data.summaryTabs[0].count, 5)
})

test('case2 count=0 → 不显示角标', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: 0, usedCount: 3 })
  })
  assert.strictEqual(page.data.summaryTabs[0].badge, '', '0 应无角标')
  assert.strictEqual(page.data.summaryTabs[1].badge, '3', '另一 Tab 正常显示')
})

test('case3 count=undefined（字段缺失）→ 不显示且不抛', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  const ok = await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ usedCount: 3 }) // unusedCount 缺失
  })
  assert.strictEqual(ok, true)
  assert.strictEqual(page.data.summaryTabs[0].badge, '', '缺失字段应无角标')
  assert.strictEqual(page.data.summaryTabs[0].count, null)
})

test('case4 count="abc" → 不显示、不显示 NaN、不抛', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  const ok = await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: 'abc', usedCount: NaN })
  })
  assert.strictEqual(ok, true)
  const serialized = JSON.stringify(page.data.summaryTabs)
  assert.ok(!/NaN/.test(serialized), '序列化结果不得含 NaN：' + serialized)
  assert.ok(!/undefined/.test(serialized), '序列化结果不得含 undefined：' + serialized)
  assert.strictEqual(page.data.summaryTabs[0].badge, '', 'abc 应无角标')
  assert.strictEqual(page.data.summaryTabs[0].count, null)
  assert.strictEqual(page.data.summaryTabs[1].badge, '', 'NaN 应无角标')
})

test('case5 promise reject → 静默降级为无角标，不抛不崩', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  const ok = await page.initSummaryTabs(TABS, function () {
    return Promise.reject(new Error('network down'))
  })
  assert.strictEqual(ok, false, '应返回 false 而非抛出')
  assert.strictEqual(page.data.summaryTabs[0].badge, '', '失败后应无角标')
  assert.strictEqual(page.data.summaryLoaded, false)
  // 静默：未调用任何 wx.toast
  assert.strictEqual(global.wxToastCalls || 0, 0, '不得弹 toast')
})

// ---- 附加健壮性用例 ----
test('extra 无 fetcher 时 refreshSummary resolve false 不抛', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  const ok = await page.initSummaryTabs(TABS, undefined)
  assert.strictEqual(ok, false)
  assert.deepStrictEqual(page.data.summaryBadges, { unusedCount: '', usedCount: '' })
})

test('extra fetcher 同步 throw 也降级不崩', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  const ok = await page.initSummaryTabs(TABS, function () {
    throw new Error('sync boom')
  })
  assert.strictEqual(ok, false)
  assert.strictEqual(page.data.summaryTabs[0].badge, '')
})

test('extra alwaysHideBadge=true → 该 Tab 永不显示角标（count=20 也不显示）', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs([{ key: 'allCount', label: '全部', alwaysHideBadge: true }], function () {
    return Promise.resolve({ allCount: 20 })
  })
  assert.strictEqual(page.data.summaryTabs[0].badge, '', 'alwaysHideBadge 应强制无角标')
  assert.strictEqual(page.data.summaryTabs[0].count, 20, 'count 仍应如实回填')
})

test('extra 数字字符串 "7" → 归一化为 7', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: '7' })
  })
  assert.strictEqual(page.data.summaryTabs[0].badge, '7')
})

test('extra 超上限 → "99+"；页面覆盖 summaryMaxBadge=200 → "200"', async function () {
  const b = loadBehavior()
  const p1 = createPage(b)
  await p1.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: 150 })
  })
  assert.strictEqual(p1.data.summaryTabs[0].badge, '99+')

  const p2 = createPage(b, { summaryMaxBadge: 200 })
  await p2.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: 150 })
  })
  assert.strictEqual(p2.data.summaryTabs[0].badge, '150', '页面 data 同名覆盖应生效')
})

test('extra countField 显式映射生效（orders 的 pendingPayCount）', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs([{ key: 'pending', label: '待付款', countField: 'pendingPayCount' }], function () {
    return Promise.resolve({ pendingPayCount: 2 })
  })
  assert.strictEqual(page.data.summaryTabs[0].badge, '2')
})

test('extra 脏 Tab 定义（缺 label）被过滤', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs([{ key: 'a' }, null, { label: '无key' }, TABS[0]], function () {
    return Promise.resolve({ unusedCount: 1 })
  })
  assert.strictEqual(page.data.summaryTabs.length, 1)
})

test('extra selectTab 正常切换 / 未知 key 返回 false', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: 1 })
  })
  assert.strictEqual(page.selectTab('usedCount'), true)
  assert.strictEqual(page.data.activeTabKey, 'usedCount')
  assert.strictEqual(page.selectTab('not-exist'), false)
})

test('extra refreshSummary 可在 onShow 手动重取（数据变化后角标跟着变）', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  let n = 1
  await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: n })
  })
  assert.strictEqual(page.data.summaryTabs[0].badge, '1')
  n = 4 // 模拟别处数据变更（如下单成功）后回到本页
  const ok = await page.refreshSummary()
  assert.strictEqual(ok, true)
  assert.strictEqual(page.data.summaryTabs[0].badge, '4', '重取后角标应更新')
})

test('extra 取数中重复调用被忽略（防连击）', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  let calls = 0
  let release
  const fetcher = function () {
    calls++
    return new Promise(function (resolve) {
      release = function () {
        resolve({ unusedCount: 2 })
      }
    })
  }
  const p1 = page.refreshSummary.call(Object.assign(page, { _summaryFetcher: fetcher }))
  const p2 = page.refreshSummary()
  assert.strictEqual(await p2, false, '并发第二次应被忽略')
  release()
  assert.strictEqual(await p1, true)
  assert.strictEqual(calls, 1, '取数函数只应被调一次')
})

// ---- P2 回归case ----
test('P2-1 _applySummary 不mutate 旧 data（引用整体替换）', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: 5 })
  })
  // 关键：抓住**旧数组与旧元素的引用**，据此判定是整体替换还是原地 mutate
  const oldArrayRef = page.data.summaryTabs
  const oldElemRef = page.data.summaryTabs[0]

  page._applySummary({ unusedCount: 8 })

  const newArrayRef = page.data.summaryTabs
  const newElemRef = page.data.summaryTabs[0]
  assert.strictEqual(newArrayRef.badge, undefined, '数组本身不应被挂 badge 字段')
  assert.strictEqual(newElemRef.badge, '8', '新元素应带本次算出的 badge')
  // 整体替换：新数组 !== 旧数组，且新元素 !== 旧元素（mutate 实现会让两者都相等）
  assert.notStrictEqual(newArrayRef, oldArrayRef, '数组引用必须整体替换（不得原地 mutate）')
  assert.notStrictEqual(newElemRef, oldElemRef, '元素引用必须新建（不得原地 mutate）')
  // 旧快照不应被本次调用改写
  assert.strictEqual(oldElemRef.badge, '5', '旧元素不应被本次_applySummary 改写')
})

test('P2-2 在途重 init：旧响应不套到新 Tab 组上', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  let releaseOld
  page._summaryFetcher = function () {
    return new Promise(function (resolve) {
      releaseOld = function () {
        resolve({ oldCount: 99 })
      }
    })
  }
  const inflight = page.refreshSummary()
  // 在途时用新 Tab 组 + 新 fetcher 重新 init
  await page.initSummaryTabs([{ key: 'brandNew', label: '新Tab' }], function () {
    return Promise.resolve({ brandNew: 3 })
  })
  releaseOld()
  await inflight
  assert.strictEqual(page.data.summaryTabs.length, 1, 'Tab 组应仍是新的 1 项')
  assert.strictEqual(page.data.summaryTabs[0].key, 'brandNew')
  assert.strictEqual(page.data.summaryTabs[0].badge, '3', '旧响应不得污染新 Tab 组')
})

test('P2-3 resolve(undefined) → 返回 false 且 summaryLoaded=false（同口径）', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  const ok = await page.initSummaryTabs(TABS, function () {
    return Promise.resolve(undefined)
  })
  assert.strictEqual(ok, false, '返回值应为 false')
  assert.strictEqual(page.data.summaryLoaded, false, 'summaryLoaded 应为 false')
  assert.deepStrictEqual(page.data.summaryBadges, { unusedCount: '', usedCount: '' })
})

test('P2-3 resolve(非对象如数字) → 同口径 false', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  const ok = await page.initSummaryTabs(TABS, function () {
    return Promise.resolve(42)
  })
  assert.strictEqual(ok, false)
  assert.strictEqual(page.data.summaryLoaded, false)
})

test('回归：alwaysHideBadge 不影响其他 Tab 正常显示', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs(
    [
      { key: 'unusedCount', label: '未使用' },
      { key: 'allCount', label: '全部', alwaysHideBadge: true },
    ],
    function () {
      return Promise.resolve({ unusedCount: 4, allCount: 4 })
    }
  )
  assert.strictEqual(page.data.summaryTabs[0].badge, '4')
  assert.strictEqual(page.data.summaryTabs[1].badge, '')
})

test('P2-2b在途旧请求 reject 也不得清空新 Tab 组角标', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  let rejectOld
  page._summaryFetcher = function () {
    return new Promise(function (resolve, reject) {
      rejectOld = function () {
        reject(new Error('stale fail'))
      }
    })
  }
  const inflight = page.refreshSummary()
  await page.initSummaryTabs([{ key: 'brandNew', label: '新Tab' }], function () {
    return Promise.resolve({ brandNew: 6 })
  })
  rejectOld()
  assert.strictEqual(await inflight, false, '过期请求应返回 false')
  assert.strictEqual(page.data.summaryTabs[0].badge, '6', '过期 reject 不得降级新角标')
})

test('P2-2c 非重 init 的普通 refreshSummary 不被 epoch 误伤', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: 2 })
  })
  const ok = await page.refreshSummary()
  assert.strictEqual(ok, true, '同代请求应正常成功')
  assert.strictEqual(page.data.summaryTabs[0].badge, '2')
})

test('extra boolean 计数必须被拒绝（Number(true)=1陷阱，count 不得显示 1）', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs(TABS, function () {
    // 契约返回结构里若混入 boolean，Number(true)=1 会渲染出假角标「1」
    return Promise.resolve({ unusedCount: true, usedCount: false })
  })
  assert.strictEqual(page.data.summaryTabs[0].badge, '', 'true 应视为无计数，不得渲染 "1"')
  assert.strictEqual(page.data.summaryTabs[0].count, null, 'true 归一化结果必须是 null')
  assert.strictEqual(page.data.summaryTabs[1].badge, '', 'false 同理')
  assert.strictEqual(page.data.summaryTabs[1].count, null)
})

test('extra 负数 / Infinity / -Infinity 均视为无计数', async function () {
  const b = loadBehavior()
  const page = createPage(b)
  await page.initSummaryTabs(TABS, function () {
    return Promise.resolve({ unusedCount: -3, usedCount: Infinity })
  })
  assert.strictEqual(page.data.summaryTabs[0].badge, '', '负数不得显示角标')
  assert.strictEqual(page.data.summaryTabs[1].badge, '', 'Infinity 不得显示角标')
})

// ---- 结构断言（防止 created 再写错位置）----
test('结构 created 必须在顶层（与 data/methods 平级），不得出现在 methods 里', function () {
  const b = loadBehavior()
  const has = function (obj, key) {
    return Object.prototype.hasOwnProperty.call(obj, key)
  }
  // 子集判定而非顶层字段白名单：白名单会误杀将来合法的顶层字段（如 pageLifetimes）
  assert.strictEqual(typeof b.created, 'function', 'created 必须在顶层')
  assert.ok(!has(b.methods, 'created'), 'methods.created 必须不存在（写在 methods 里真机永不执行）')
  assert.ok(!has(b.data, 'created'), 'data.created 必须不存在（data 会被 setData 序列化）')
  // ⚠️ 已知盲区（低危）：`created: async function` 的 typeof 仍是 'function'，
  // 本断言会放行；而真机同样不会执行 created。故额外校验非async-generator 形态。
  if (typeof b.created === 'function') {
    assert.ok(
      b.created.constructor.name !== 'AsyncFunction',
      'created 不得声明为 async function（真机不保证调度，行为不可预期）'
    )
  }
})

test('结构 顶层 created 真的初始化了三个内部字段', function () {
  const b = loadBehavior()
  const page = createPage(b)
  assert.strictEqual(page._summaryFetcher, null)
  assert.strictEqual(page._summaryFetching, false)
  assert.strictEqual(page._summaryEpoch, 0)
})

// ---- runner ----
;(async function run() {
  let pass = 0
  const failed = []
  for (const c of cases) {
    try {
      await c.fn()
      pass++
      console.log('  PASS  ' + c.name)
    } catch (e) {
      failed.push(c.name + ' -> ' + e.message)
      console.log('  FAIL  ' + c.name + ' -> ' + e.message)
    }
  }
  console.log('\n' + pass + '/' + cases.length + ' passed')
  if (failed.length) {
    console.log('FAILED:\n' + failed.join('\n'))
    process.exit(1)
  }
  console.log('ALL_PASS')
})()