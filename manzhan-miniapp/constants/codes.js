/**
 * 业务码常量与**中文兜底文案**映射（T01-04）。
 *
 * 数据源：`docs/API-CONTRACT-MINIAPP.md` 第 3 章「统一错误码总表」（含 §3.1~§3.9）。
 *
 * 为什么要有兜底文案：契约要求 `message` 是「可直接 Toast 的中文文案」，
 * 但后端在异常路径（如全局兜底、网关超时改写）上可能不返回 message，
 * 届时页面直接展示 `undefined` 是最常被用户截图投诉的一类缺陷。
 * 本文件保证**任何业务码都能取到一句中文**，宁可文案笼统，也不出现 undefined。
 *
 * ⚠️ 迁移说明：`utils/request.js` 目前仍有一份局部 CODE 常量，
 *    将在 **T02-01**「request.js 契约头与健壮性增强」时统一改为引用本文件，本批不动其核心逻辑。
 */
'use strict'

// ==================== 业务码常量 ====================

/** 成功 */
const CODE_SUCCESS = 0

// --- 客户端本地码（服务端未参与，不来自契约 §3，仅前端网络层使用） ---
/** 网络层失败（请求未到达服务端 / 超时 / 断网），`ApiError.isNetworkError()` 依据 */
const CODE_NETWORK_ERROR = -1
/** 响应格式异常（HTTP 有响应但响应体不是契约 R<T> 结构），T02-01 新增：
 *  之所以不复用 -1：-1 语义是「网络不通」，401/429 空响应体若也落 -1，
 *  页面将无法区分「该续期了」和「该重试了」（T01 复验缺陷 D-4R 根因） */
const CODE_RESPONSE_FORMAT = -2

// --- 通用 ---
/** 系统繁忙（未捕获异常 / DB / Redis 异常） */
const CODE_SYSTEM_BUSY = 40000
/** 参数不合法 */
const CODE_PARAM_INVALID = 40002
/** 操作过于频繁（限流） */
const CODE_RATE_LIMITED = 40004
/** 重复提交（幂等键命中且首次仍在处理中） */
const CODE_DUPLICATE_SUBMIT = 40005
/** 文件上传失败 */
const CODE_FILE_UPLOAD_FAIL = 40006

// --- 鉴权与用户 ---
/** 登录已过期 */
const CODE_UNAUTHORIZED = 40001
/** 无权访问该资源（越权） */
const CODE_FORBIDDEN = 40003
/** 微信登录失败 */
const CODE_WX_LOGIN_FAIL = 40011
/** 账号已被限制 */
const CODE_ACCOUNT_LIMITED = 40012
/** 账号已注销 */
const CODE_ACCOUNT_CANCELLED = 40013
/** 登录状态已失效（refreshToken 失效） */
const CODE_REFRESH_INVALID = 40014
/** 昵称或头像不合法 */
const CODE_PROFILE_INVALID = 40015

// --- 活动与票务 ---
/** 该票种暂未开售 */
const CODE_TICKET_NOT_ON_SALE = 41001
/** 该活动已下架 */
const CODE_EVENT_OFF_SHELF = 41002
/** 该票种已停止售卖 */
const CODE_TICKET_STOP_SALE = 41003
/** 该活动已结束 */
const CODE_EVENT_FINISHED = 41004
/** 该活动不存在或已下架 */
const CODE_EVENT_NOT_FOUND = 41005
/** 该票种不存在或不可售 */
const CODE_TICKET_TYPE_INVALID = 41006
/** 该场次门票已售罄 */
const CODE_SESSION_SOLD_OUT = 41007
/** 该场次暂不可用 */
const CODE_SESSION_DISABLED = 41008
/** 不同活动的门票请分开下单 */
const CODE_CROSS_EVENT_ORDER = 41009
/** 该票种已失效，无法结算 */
const CODE_CART_ITEM_INVALID = 41010
/** 所选票种均已失效 */
const CODE_CART_ALL_INVALID = 41011
/** 购物车记录不存在 */
const CODE_CART_ITEM_NOT_FOUND = 41012
/** 该票种已售罄 */
const CODE_TICKET_SOLD_OUT = 40301
/** 库存不足 */
const CODE_STOCK_NOT_ENOUGH = 40302
/** 购物车部分项预扣失败（部分成功） */
const CODE_STOCK_PARTIAL_FAIL = 40303

// --- 订单与支付 ---
/** 订单已关闭，无法支付 */
const CODE_ORDER_CLOSED = 40201
/** 该订单已完成支付 */
const CODE_ORDER_PAID = 40202
/** 该订单已完成退款 */
const CODE_ORDER_REFUNDED = 40204
/** 订单状态不支持该操作 */
const CODE_ORDER_STATUS_INVALID = 40205
/** 超出按证件限购数量 */
const CODE_BUY_LIMIT_EXCEEDED = 40211
/** 超出单笔订单购票上限 */
const CODE_ORDER_ITEM_LIMIT = 40212
/** 场次日期未选 / 票种与场次不匹配（契约中同一码两种文案） */
const CODE_SESSION_MISMATCH = 40213
/** 请为每张门票选择入场人实名信息 */
const CODE_ENTRANT_REQUIRED = 40214
/** 账号已被限制交易 */
const CODE_TRADE_FORBIDDEN = 40215
/** 订单不存在或无权访问 */
const CODE_ORDER_NOT_FOUND = 40216
/** 订单已超时 */
const CODE_ORDER_EXPIRED = 40217
/** 一证一票冲突 */
const CODE_IDENTITY_DUPLICATE = 40218
/** 支付前置校验失败 */
const CODE_PAY_PRECHECK_FAIL = 40401
/** 支付回调验签失败 */
const CODE_PAY_SIGN_FAIL = 40402
/** 支付金额不一致 */
const CODE_PAY_AMOUNT_MISMATCH = 40403
/** 微信下单失败 */
const CODE_WXPAY_FAIL = 40404
/** 支付结果处理中 */
const CODE_PAY_PENDING = 40405

// --- 退款 ---
/** 活动已开始，不支持退款 */
const CODE_REFUND_EVENT_STARTED = 40601
/** 超过退票截止时间 */
const CODE_REFUND_DEADLINE_EXCEEDED = 40602
/** 门票已失效，无法退票 */
const CODE_REFUND_TICKET_EXPIRED = 40603
/** 已提交过退票申请 */
const CODE_REFUND_DUPLICATE = 40604
/** 订单状态不支持退票 */
const CODE_REFUND_ORDER_INVALID = 40605
/** 已核销不支持退款 */
const CODE_REFUND_TICKET_USED = 40606
/** 退款申请不存在或无权访问 */
const CODE_REFUND_NOT_FOUND = 40607
/** 票券转让中，暂不可退 */
const CODE_REFUND_TRANSFERRING = 40608

// --- 报名 ---
/** 已完成签到，不可重复签到 */
const CODE_SIGNUP_CHECKED_IN = 40701
/** 报名未通过，无法重新提交 */
const CODE_SIGNUP_REJECTED_RESEND = 40702
/** 超过重新提交次数上限 */
const CODE_SIGNUP_RESEND_LIMIT = 40703
/** 报名窗口未开始 / 已结束（契约中同一码两种文案） */
const CODE_SIGNUP_WINDOW_INVALID = 40704
/** 管理端重复审核 */
const CODE_SIGNUP_ALREADY_AUDITED = 40705
/** 报名项目已结束 */
const CODE_SIGNUP_ITEM_CLOSED = 40706
/** 报名名额已满 */
const CODE_SIGNUP_QUOTA_FULL = 40707
/** 报名信息必填项缺失 */
const CODE_SIGNUP_FIELD_REQUIRED = 40711
/** 附件超限或格式非法（契约中同一码两种文案） */
const CODE_SIGNUP_MATERIAL_INVALID = 40712
/** 已报名该项目 */
const CODE_SIGNUP_DUPLICATE = 40713
/** 报名记录不存在或无权访问 */
const CODE_SIGNUP_NOT_FOUND = 40714

// --- 实名 ---
/** 身份证号格式不正确 */
const CODE_IDCARD_FORMAT = 40101
/** 证件号已被其他账号绑定 */
const CODE_IDCARD_BOUND = 40102
/** 实名信息超过数量上限 */
const CODE_REALNAME_LIMIT = 40103
/** 实名已用于购票，不可删除 */
const CODE_REALNAME_IN_USE = 40104
/** 姓名格式不正确 */
const CODE_REALNAME_NAME_FORMAT = 40105
/** 证件类型不支持 */
const CODE_ID_TYPE_UNSUPPORTED = 40106
/** **未完成实名**（PRD Q6：购票 / 入场 / 通行证均需实名） */
const CODE_NEED_REALNAME = 40110
/** 实名信息不存在或无权访问 */
const CODE_REALNAME_NOT_FOUND = 40111

// --- 留言与转让 ---
/** 留言含违规内容 */
const CODE_MESSAGE_SENSITIVE = 40801
/** 留言过于频繁 / 内容重复（契约中同一码两种文案） */
const CODE_MESSAGE_TOO_FREQUENT = 40802
/** 账号被限制，无法留言 */
const CODE_MESSAGE_FORBIDDEN = 40803
/** 留言长度越界 */
const CODE_MESSAGE_LENGTH = 40804
/** 留言板已关闭 */
const CODE_MESSAGE_BOARD_CLOSED = 40805
/** 票券状态不满足转让前置条件 */
const CODE_TRANSFER_TICKET_INVALID = 40811
/** 领取转让失败（多种原因，契约中同一码三种文案） */
const CODE_TRANSFER_CLAIM_INVALID = 40812
/** 转让已被他人领取 */
const CODE_TRANSFER_CLAIMED = 40813
/** 票券已转让过 */
const CODE_TRANSFER_TIMES_EXCEEDED = 40814
/** 通行证不支持转让 */
const CODE_PASS_NOT_TRANSFERABLE = 40815

// --- 通行证 ---
/** 通行证类型不合法 */
const CODE_PASS_TYPE_INVALID = 40901
/** 已持有该活动通行证 */
const CODE_PASS_DUPLICATE = 40902
/** COSER_FREE 材料缺失 */
const CODE_PASS_COSER_MATERIAL = 40903
/** OFFICIAL_PHOTOGRAPHER 材料缺失 */
const CODE_PASS_PHOTOGRAPHER_MATERIAL = 40904
/** STAFF 不面向自助申请 */
const CODE_PASS_STAFF_ONLY = 40905
/** 通行证不存在或无权访问 */
const CODE_PASS_NOT_FOUND = 40906
/** 活动暂不开放通行证申请 */
const CODE_PASS_EVENT_CLOSED = 40907

// ==================== 兜底文案 ====================

/** 未知业务码的统一兜底文案 */
const FALLBACK_MESSAGE = '请求失败，请稍后重试'

/**
 * 业务码 → 中文兜底文案。
 *
 * 取值说明：**已用脚本与契约 §3 逐条比对**，现存 12 条与契约字面不一致，全部为有意为之，
 * 分类如下（另 2 条原不一致项 `40403` / `40811` 已在 D-5 中对齐契约字面）：
 *
 * 1. **8 条剥离运行时占位符**：契约文案含 `{n}` / `{time}` / `{票种名}` 等变量，
 *    而兜底文案发生在「后端没给 message」的场景，此时变量无值，展示 `{n}` 比不说更糟，
 *    故只留可独立成句的部分 —— `41001` / `40103` / `40211` / `40212` / `40303` /
 *    `40602` / `40703` / `40712`；
 * 2. **2 条同码多文案合并**：`40704`（未开始 / 已结束）、`40812`（未实名 / 领自己发起的 /
 *    已过期）在契约里是同一码对应多条文案，对象键唯一只能合并为中性文案；
 *    （`40712` 同时属于第 1 类：既含 `{n}MB` 又是大小 / 格式两条文案）
 * 3. **1 条内部术语不外露**：`40402` 契约字面「支付回调验签失败」是服务端回调概念
 *    （HTTP 500），对用户无意义且易引发恐慌，改为「支付异常，请稍后重试」；
 * 4. **1 条跨场景泛化**：`40110` 契约字面写「购票需完成实名认证」，但该码同时用于
 *    退款 / 通行证（`BR-VAL-011`），写死「购票」会误导，改为不带场景的动作指向文案。
 *
 * 其余条目与契约字面完全一致。
 */
const CODE_MESSAGE = {
  0: 'success',
  [-2]: '响应格式异常，请稍后重试',
  [-1]: '网络异常，请检查网络后重试',
  40000: '系统繁忙，请稍后重试',
  40002: '参数不合法',
  40004: '操作过于频繁，请稍后再试',
  40005: '请求重复提交，请勿重复操作',
  40006: '文件上传失败，请重试',

  40001: '登录已过期，请重新登录',
  40003: '无权访问该资源',
  40011: '微信登录失败，请重试',
  40012: '账号已被限制，请联系客服',
  40013: '账号已注销',
  40014: '登录状态已失效，请重新登录',
  40015: '昵称或头像不合法',

  41001: '该票种暂未开售',
  41002: '该活动已下架，无法购买',
  41003: '该票种已停止售卖',
  41004: '该活动已结束，无法购买',
  41005: '该活动不存在或已下架',
  41006: '该票种不存在或不可售',
  41007: '该场次门票已售罄',
  41008: '该场次暂不可用',
  41009: '不同活动的门票请分开下单',
  41010: '该票种已失效，无法结算',
  41011: '所选票种均已失效，请重新选择',
  41012: '购物车记录不存在',
  40301: '该票种已售罄',
  40302: '当前票种库存不足，请选择其他票种',
  40303: '部分票种库存不足，已自动移除，其余票种可继续下单', // 契约原文案含 {票种名} 占位

  40201: '订单已关闭，无法支付',
  40202: '该订单已完成支付',
  40204: '该订单已完成退款',
  40205: '订单状态不支持该操作',
  40211: '该证件号已购买过本场次门票，超出限购数量',
  40212: '单笔订单购票数量超过上限',
  40213: '请选择要购买的场次日期', // 另一口径：所选票种不适用于该场次日期
  40214: '请为每张门票选择入场人实名信息',
  40215: '账号已被限制交易，请联系客服',
  40216: '订单不存在或无权访问',
  40217: '订单已超时，请重新下单',
  40218: '该证件在本场次已购买过同类门票，无法重复购买',
  40401: '订单已关闭，无法支付',
  40402: '支付异常，请稍后重试', // 契约字面「支付回调验签失败」为服务端内部术语，不外露给用户
  40403: '支付金额不一致，请重新下单',
  40404: '微信下单失败，请稍后重试',
  40405: '支付结果处理中，请稍后查看',

  40601: '活动已开始，门票不支持退款',
  40602: '已超过退票截止时间，无法申请退票',
  40603: '该门票已失效，无法申请退票',
  40604: '您已提交过退票申请，请勿重复提交',
  40605: '该订单当前状态不支持申请退票',
  40606: '已核销的门票不支持退款',
  40607: '退款申请不存在或无权访问',
  40608: '该票券正在转让中，暂不可申请退款',

  40701: '您已完成签到，不可重复签到',
  40702: '该报名未通过，无法重新提交',
  40703: '已超过重新提交次数上限，请联系主办方',
  40704: '报名尚未开始或已结束，无法提交', // 契约原为两条文案共用此码
  40705: '该报名已退回，等待用户重新提交',
  40706: '该报名项目已结束',
  40707: '该报名名额已满',
  40711: '请完整填写报名信息',
  40712: '报名材料不符合要求，请检查格式与大小', // 契约原为两条文案共用此码
  40713: '您已报名该项目，请勿重复提交',
  40714: '报名记录不存在或无权访问',

  40101: '身份证号格式不正确，请检查后重新输入',
  40102: '该证件号已被其他账号绑定，请勿重复实名',
  40103: '实名信息已达数量上限',
  40104: '该实名已用于购票，不可删除',
  40105: '请输入真实的姓名',
  40106: '暂仅支持中华人民共和国居民身份证',
  // 契约字面为「购票需完成实名认证，请先完成实名登记」，但该码跨购票/退款/通行证三场景，
  // 故去掉「购票」限定、保留动作指向（D-5）
  40110: '请先完成实名认证后再继续',
  40111: '实名信息不存在或无权访问',

  40801: '留言包含违规内容（涉及票务交易），请修改后再发布',
  40802: '留言过于频繁，请稍后再试', // 另一口径：请勿重复发布相同内容
  40803: '账号已被限制，暂无法发布留言',
  40804: '留言内容长度需在 1-1000 字之间',
  40805: '该活动已结束，留言板已关闭',
  40811: '已核销、已失效或退款中的票券不支持转让',
  // 契约原为三条文案共用此码：未实名 / 领取自己发起的 / 转让已过期，只能合并为中性文案
  40812: '无法领取该转让，请确认是否符合条件',
  40813: '该票券已被他人领取',
  40814: '该票券已转让过，不可再次转让',
  40815: '该类型通行证不支持转让',

  40901: '通行证类型不合法',
  40902: '您已持有该活动的通行证，请勿重复申请',
  40903: '请完整填写 coser 信息并上传 cos 作品',
  40904: '请上传摄影作品集以证明摄影资质',
  40905: '工作人员通行证需由主办方发放',
  40906: '通行证不存在或无权访问',
  40907: '该活动暂不开放通行证申请',
}

// ==================== 读取与判定 ====================

/**
 * 取业务码对应的中文文案（**永不返回 undefined**）。
 *
 * 优先级：调用方优先文案（通常是服务端返回的 message）> 本表兜底文案 > 全站统一兜底文案。
 * 典型用法：`ui.toast(codes.messageOf(error.code, error.message))`。
 *
 * 空值守卫：`code` 为 `null` / `undefined` / `''` 时**直接走兜底文案**，
 * 绝不落到 `0` 号键上返回 `success` —— 空码说明服务端没给出判定，按失败处理才安全。
 *
 * @param {number|string} code 业务码
 * @param {string} [preferred] 调用方优先文案（一般为服务端 message，可为空）
 * @returns {string} 可直接展示的中文文案
 */
function messageOf(code, preferred) {
  if (typeof preferred === 'string' && preferred) return preferred
  if (code === null || code === undefined || code === '') return FALLBACK_MESSAGE
  const mapped = CODE_MESSAGE[code]
  if (typeof mapped === 'string' && mapped) return mapped
  return FALLBACK_MESSAGE
}

/**
 * 是否为成功码。
 *
 * 空值守卫：只对**严格等于数字 0** 判成功。`null` / `undefined` / `''` / `false` / `[]`
 * 在 `Number()` 下都会变成 0，早期实现因此会把「拿不到码」静默判成成功而掩盖真实错误，
 * 这里改用严格相等，杜绝该类静默失败。
 *
 * @param {number|string} code 业务码
 * @returns {boolean} true 表示成功（仅 code === 0）
 */
function isSuccess(code) {
  return code === CODE_SUCCESS
}

/**
 * ⚠️ 判定函数收口说明（T02-03 D-4R）：
 * - 状态类判定（`isExpired` / `isRealnameRequired` / `isRateLimited` / `isForbidden`）
 *   **全部只在 `utils/api-error.js` 的 ApiError 实例方法上提供**；
 *   本文件曾并存一份 `isForbidden(code)`，已于 D-4R 删除（码常量 `CODE_FORBIDDEN` 保留），
 *   消除「同一判定散落两处」的口径漂移风险；
 * - 本文件只保留：码常量、兜底文案、`messageOf` / `isSuccess` /
 *   与「错误对象无关」的纯码值判定（`isPartialFailure` / `isDuplicateSubmit`）。
 */

/**
 * 是否为「部分成功」（如购物车部分项预扣失败，需刷新购物车后继续）。
 *
 * @param {number|string} code 业务码
 * @returns {boolean} true 表示部分失败
 */
function isPartialFailure(code) {
  return Number(code) === CODE_STOCK_PARTIAL_FAIL
}

/**
 * 是否为重复提交（幂等键命中）。
 *
 * @param {number|string} code 业务码
 * @returns {boolean} true 表示重复提交
 */
function isDuplicateSubmit(code) {
  return Number(code) === CODE_DUPLICATE_SUBMIT
}

module.exports = {
  CODE_SUCCESS,
  CODE_NETWORK_ERROR,
  CODE_RESPONSE_FORMAT,
  CODE_SYSTEM_BUSY,
  CODE_PARAM_INVALID,
  CODE_RATE_LIMITED,
  CODE_DUPLICATE_SUBMIT,
  CODE_FILE_UPLOAD_FAIL,
  CODE_UNAUTHORIZED,
  CODE_FORBIDDEN,
  CODE_WX_LOGIN_FAIL,
  CODE_ACCOUNT_LIMITED,
  CODE_ACCOUNT_CANCELLED,
  CODE_REFRESH_INVALID,
  CODE_PROFILE_INVALID,
  CODE_TICKET_NOT_ON_SALE,
  CODE_EVENT_OFF_SHELF,
  CODE_TICKET_STOP_SALE,
  CODE_EVENT_FINISHED,
  CODE_EVENT_NOT_FOUND,
  CODE_TICKET_TYPE_INVALID,
  CODE_SESSION_SOLD_OUT,
  CODE_SESSION_DISABLED,
  CODE_CROSS_EVENT_ORDER,
  CODE_CART_ITEM_INVALID,
  CODE_CART_ALL_INVALID,
  CODE_CART_ITEM_NOT_FOUND,
  CODE_TICKET_SOLD_OUT,
  CODE_STOCK_NOT_ENOUGH,
  CODE_STOCK_PARTIAL_FAIL,
  CODE_ORDER_CLOSED,
  CODE_ORDER_PAID,
  CODE_ORDER_REFUNDED,
  CODE_ORDER_STATUS_INVALID,
  CODE_BUY_LIMIT_EXCEEDED,
  CODE_ORDER_ITEM_LIMIT,
  CODE_SESSION_MISMATCH,
  CODE_ENTRANT_REQUIRED,
  CODE_TRADE_FORBIDDEN,
  CODE_ORDER_NOT_FOUND,
  CODE_ORDER_EXPIRED,
  CODE_IDENTITY_DUPLICATE,
  CODE_PAY_PRECHECK_FAIL,
  CODE_PAY_SIGN_FAIL,
  CODE_PAY_AMOUNT_MISMATCH,
  CODE_WXPAY_FAIL,
  CODE_PAY_PENDING,
  CODE_REFUND_EVENT_STARTED,
  CODE_REFUND_DEADLINE_EXCEEDED,
  CODE_REFUND_TICKET_EXPIRED,
  CODE_REFUND_DUPLICATE,
  CODE_REFUND_ORDER_INVALID,
  CODE_REFUND_TICKET_USED,
  CODE_REFUND_NOT_FOUND,
  CODE_REFUND_TRANSFERRING,
  CODE_SIGNUP_CHECKED_IN,
  CODE_SIGNUP_REJECTED_RESEND,
  CODE_SIGNUP_RESEND_LIMIT,
  CODE_SIGNUP_WINDOW_INVALID,
  CODE_SIGNUP_ALREADY_AUDITED,
  CODE_SIGNUP_ITEM_CLOSED,
  CODE_SIGNUP_QUOTA_FULL,
  CODE_SIGNUP_FIELD_REQUIRED,
  CODE_SIGNUP_MATERIAL_INVALID,
  CODE_SIGNUP_DUPLICATE,
  CODE_SIGNUP_NOT_FOUND,
  CODE_IDCARD_FORMAT,
  CODE_IDCARD_BOUND,
  CODE_REALNAME_LIMIT,
  CODE_REALNAME_IN_USE,
  CODE_REALNAME_NAME_FORMAT,
  CODE_ID_TYPE_UNSUPPORTED,
  CODE_NEED_REALNAME,
  CODE_REALNAME_NOT_FOUND,
  CODE_MESSAGE_SENSITIVE,
  CODE_MESSAGE_TOO_FREQUENT,
  CODE_MESSAGE_FORBIDDEN,
  CODE_MESSAGE_LENGTH,
  CODE_MESSAGE_BOARD_CLOSED,
  CODE_TRANSFER_TICKET_INVALID,
  CODE_TRANSFER_CLAIM_INVALID,
  CODE_TRANSFER_CLAIMED,
  CODE_TRANSFER_TIMES_EXCEEDED,
  CODE_PASS_NOT_TRANSFERABLE,
  CODE_PASS_TYPE_INVALID,
  CODE_PASS_DUPLICATE,
  CODE_PASS_COSER_MATERIAL,
  CODE_PASS_PHOTOGRAPHER_MATERIAL,
  CODE_PASS_STAFF_ONLY,
  CODE_PASS_NOT_FOUND,
  CODE_PASS_EVENT_CLOSED,
  FALLBACK_MESSAGE,
  CODE_MESSAGE,
  messageOf,
  isSuccess,
  isPartialFailure,
  isDuplicateSubmit,
}
