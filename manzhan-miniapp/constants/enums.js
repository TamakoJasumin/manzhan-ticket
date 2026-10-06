/**
 * 全站枚举集中定义（T01-04）。
 *
 * 数据源：`docs/API-CONTRACT-MINIAPP.md` §8.1「枚举值对照表（前后端共享）」，
 * Tab 口径以 `docs/PRD.md` §5（ME-002/003/004/006、SIG-006、ME-009）与 §7 为准。
 *
 * 纪律：**枚举只允许在这一个文件里定义**。页面 / services / 组件需要标签文案时
 * 一律从此处取，杜绝「同一个状态在 N 个页面各写一遍中文」导致口径漂移
 * （这是 `IMPLEMENTATION-GAP-AUDIT.md` 反复指出的一类缺陷）。
 *
 * 数据形状约定：
 * - 有序且需要渲染 Tab 的组用**数组** `[{ value, label, ... }]`；
 * - 只做值 → 文案查询的组额外导出 `XXX_MAP`（由 `toLabelMap` 生成）。
 */
'use strict'

/**
 * 把 `[{value,label}]` 列表转成 `{value: label}` 映射，供 O(1) 取文案。
 *
 * @param {Array<{value: string, label: string}>} list 枚举列表
 * @returns {Object<string, string>} 值到文案的映射
 */
function toLabelMap(list) {
  const map = {}
  for (let i = 0; i < list.length; i++) {
    map[list[i].value] = list[i].label
  }
  return map
}

// ==================== 活动 ====================

/** `event.status`：活动状态（C 端仅可见 ON_SALE） */
const EVENT_STATUS = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'PENDING_REVIEW', label: '待审核' },
  { value: 'ON_SALE', label: '在售' },
  { value: 'OFF_SHELF', label: '已下架' },
  { value: 'FINISHED', label: '已结束' },
]

/** `event.event_type`：活动类型 */
const EVENT_TYPE = [
  { value: 'TICKET', label: '售票活动' },
  { value: 'SIGNUP', label: '报名活动' },
  { value: 'MIXED', label: '售票 + 报名' },
]

// ==================== 票种 / 场次 ====================

/** `ticket_type.ticket_category`：票档类别（**仅二值**） */
const TICKET_CATEGORY = [
  { value: 'NORMAL', label: '普通票' },
  { value: 'VIP', label: 'VIP 票' },
]

/** `ticket_type.status`：票种状态 */
const TICKET_TYPE_STATUS = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'ON_SALE', label: '在售' },
  { value: 'OFF_SHELF', label: '已下架' },
  { value: 'SOLD_OUT', label: '已售罄' },
]

/** `ticket_type.session_bind_type`：场次绑定方式 */
const SESSION_BIND_TYPE = [
  { value: 'EVENT_WIDE', label: '活动通用（不限场次）' },
  { value: 'SINGLE_SESSION', label: '绑定单场次' },
]

/** `ticket_type.limit_scope`：限购维度 */
const LIMIT_SCOPE = [
  { value: 'PER_EVENT', label: '按活动限购' },
  { value: 'PER_SESSION', label: '按场次限购' },
  { value: 'PER_TICKET_TYPE', label: '按票种限购' },
]

// ==================== 票券 ====================

/**
 * `ticket.status`：票券状态（**六值**，团队最终口径）。
 *
 * ⚠️ 与 `DATA-MODEL.md` 5.4.1 / `BUSINESS-RULES.md` C-1·D-16 的「五值、作废映射为 EXPIRED」
 *    不一致，已裁决采用六值（详见契约 §8.1 差异说明）。
 */
const TICKET_STATUS = [
  { value: 'UNUSED', label: '待使用' },
  { value: 'USED', label: '已使用' },
  { value: 'EXPIRED', label: '已失效' },
  { value: 'TRANSFERRING', label: '转让中' },
  { value: 'TRANSFERRED', label: '已转让' },
  { value: 'VOIDED', label: '已作废' },
]

/**
 * 票券列表 Tab（PRD ME-002/ME-004 六态）。
 *
 * `VOIDED`（被强制终止）归入「已失效」Tab，但状态标签仍展示「已作废」。
 */
const TICKET_TABS = [
  { key: 'ALL', value: 'ALL', label: '全部', statuses: null },
  { key: 'UNUSED', value: 'UNUSED', label: '待使用', statuses: ['UNUSED'] },
  { key: 'USED', value: 'USED', label: '已使用', statuses: ['USED'] },
  { key: 'EXPIRED', value: 'EXPIRED', label: '已失效', statuses: ['EXPIRED', 'VOIDED'] },
  { key: 'TRANSFERRING', value: 'TRANSFERRING', label: '转让中', statuses: ['TRANSFERRING'] },
  { key: 'TRANSFERRED', value: 'TRANSFERRED', label: '已转让', statuses: ['TRANSFERRED'] },
]

/** `ticket.source`：票券来源 */
const TICKET_SOURCE = [
  { value: 'PURCHASE', label: '购票所得' },
  { value: 'GIFT', label: '赠送所得' },
  { value: 'TRANSFER', label: '转让所得' },
  { value: 'REDEEM', label: '兑换所得' },
  { value: 'COMPENSATE', label: '补偿所得' },
]

/** `ticket.void_reason`：作废原因（**仅在 status = VOIDED 时非空**） */
const TICKET_VOID_REASON = [
  { value: 'REFUND', label: '退款作废' },
  { value: 'ADMIN_VOID', label: '管理端作废' },
]

// ==================== 订单 ====================

/** `order.status`：订单状态（六值） */
const ORDER_STATUS = [
  { value: 'PENDING_PAY', label: '待支付' },
  { value: 'PAID', label: '已支付' },
  { value: 'CLOSED', label: '已关闭' },
  { value: 'REFUND_APPLYING', label: '退款处理中' },
  { value: 'REFUNDED', label: '已退款' },
  { value: 'COMPLETED', label: '已完成' },
]

/**
 * 订单列表 Tab（PRD ME-006 五态）。
 *
 * ⚠️ 口径冲突：PRD ME-003 写「全部 / 待支付 / 已支付 / 已完成 / 售后」，
 *    而 PRD §7 流程图（M3）与 ME-006 写「全部 / 待支付 / 处理中 / 已完成 / 售后」。
 *    此处按**二比一的 ME-006 口径**落地；产品最终冻结后只改本数组。
 */
const ORDER_TABS = [
  { key: 'ALL', value: 'ALL', label: '全部', statuses: null },
  { key: 'PENDING_PAY', value: 'PENDING_PAY', label: '待支付', statuses: ['PENDING_PAY'] },
  { key: 'PROCESSING', value: 'PROCESSING', label: '处理中', statuses: ['PAID'] },
  { key: 'COMPLETED', value: 'COMPLETED', label: '已完成', statuses: ['COMPLETED', 'CLOSED'] },
  {
    key: 'AFTER_SALE',
    value: 'AFTER_SALE',
    label: '售后',
    statuses: ['REFUND_APPLYING', 'REFUNDED'],
  },
]

/** `order.pay_type`：支付方式（本期仅微信支付） */
const PAY_TYPE = [{ value: 'WXPAY', label: '微信支付' }]

/** `order.source`：下单来源（C 端固定小程序） */
const ORDER_SOURCE = [{ value: 'MINIAPP', label: '小程序' }]

// ==================== 退款 ====================

/** `refund_apply.status`：退款状态（七值，含 FAILED「退款失败待人工」） */
const REFUND_STATUS = [
  { value: 'APPLIED', label: '待初审' },
  { value: 'FIRST_APPROVED', label: '待复核' },
  { value: 'APPROVED', label: '待退款' },
  { value: 'REFUNDING', label: '退款中' },
  { value: 'REFUNDED', label: '已退款' },
  { value: 'FAILED', label: '退款处理中，请稍后关注' },
  { value: 'REJECTED', label: '已驳回' },
]

/** `refund_apply.reason_type`：退票原因 */
const REFUND_REASON_TYPE = [
  { value: 'CHANGE_PLAN', label: '行程有变' },
  { value: 'BUY_MISTAKE', label: '买错了' },
  { value: 'EVENT_CHANGE', label: '活动变动' },
  { value: 'DUPLICATE', label: '重复购买' },
  { value: 'OTHER', label: '其他原因' },
]

// ==================== 报名 ====================

/** `signup_record.status`：报名记录状态（四值） */
const SIGNUP_STATUS = [
  { value: 'PENDING', label: '申请中' },
  { value: 'APPROVED', label: '已通过' },
  { value: 'RETURNED', label: '已退回' },
  { value: 'REJECTED', label: '未通过' },
]

/** 报名记录 Tab（PRD SIG-006 五态，含「全部」） */
const SIGNUP_TABS = [
  { key: 'ALL', value: 'ALL', label: '全部', statuses: null },
  { key: 'APPROVED', value: 'APPROVED', label: '已通过', statuses: ['APPROVED'] },
  { key: 'RETURNED', value: 'RETURNED', label: '退回', statuses: ['RETURNED'] },
  { key: 'PENDING', value: 'PENDING', label: '申请中', statuses: ['PENDING'] },
  { key: 'REJECTED', value: 'REJECTED', label: '未通过', statuses: ['REJECTED'] },
]

/** `signup_item.status`：报名项目状态 */
const SIGNUP_ITEM_STATUS = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'NOT_STARTED', label: '未开始' },
  { value: 'SIGNING', label: '报名中' },
  { value: 'CLOSED', label: '已截止' },
  { value: 'FINISHED', label: '已结束' },
]

/** `signup_material.material_type`：报名材料类型 */
const MATERIAL_TYPE = [
  { value: 'ID_CARD', label: '证件照' },
  { value: 'PHOTO', label: '照片' },
  { value: 'WORK_PROOF', label: '工作证明' },
  { value: 'PORTFOLIO', label: '作品集' },
  { value: 'OTHER', label: '其他' },
]

/** `signup_material.file_type`：附件文件类型 */
const FILE_TYPE = [
  { value: 'IMAGE', label: '图片' },
  { value: 'PDF', label: 'PDF' },
  { value: 'DOC', label: '文档' },
  { value: 'OTHER', label: '其他' },
]

/** `signup_record.checkin_type`：签到方式 */
const CHECKIN_TYPE = [
  { value: 'SELF', label: '自助签到' },
  { value: 'ADMIN', label: '现场签到' },
]

// ==================== 实名 ====================

/** `realname.id_type`：证件类型（本期仅开放身份证） */
const ID_TYPE = [
  { value: 'ID_CARD', label: '居民身份证' },
  { value: 'PASSPORT', label: '护照' },
  { value: 'HK_MACAO_PASS', label: '港澳居民来往内地通行证' },
  { value: 'TAIWAN_PASS', label: '台湾居民来往大陆通行证' },
  { value: 'FOREIGNER_PERM', label: '外国人永久居留身份证' },
  { value: 'OTHER', label: '其他证件' },
]

/** `realname.verify_status`：实名核验状态 */
const VERIFY_STATUS = [
  { value: 'UNVERIFIED', label: '未核验' },
  { value: 'VERIFIED', label: '已核验' },
  { value: 'FAILED', label: '核验失败' },
]

// ==================== 留言 ====================

/** `message.status`：留言状态 */
const MESSAGE_STATUS = [
  { value: 'PENDING', label: '待审核' },
  { value: 'VISIBLE', label: '已展示' },
  { value: 'HIDDEN', label: '已隐藏' },
  { value: 'DELETED', label: '已删除' },
]

/** `message.intercept_type`：敏感词拦截策略 */
const INTERCEPT_TYPE = [
  { value: 'NONE', label: '未拦截' },
  { value: 'REJECT', label: '拒绝发布' },
  { value: 'REVIEW', label: '转人工审核' },
  { value: 'REPLACE', label: '替换为 *' },
]

// ==================== 通行证 ====================

/**
 * `pass.type`：通行证类型（**七值**，硬约束 #4 / BR-PASS-001）。
 *
 * `selfApply` 表示该类型是否允许 C 端自助申请：
 * 仅 `COSER_FREE` / `OFFICIAL_PHOTOGRAPHER` 走「C 端申请 + 管理端资质审核」，
 * 其余五类由主办方直接发放（BR-PASS-005 / 006），C 端只做展示。
 */
const PASS_TYPE = [
  { value: 'COSER_FREE', label: 'COSER 自由行凭证', selfApply: true },
  { value: 'OFFICIAL_PHOTOGRAPHER', label: '官方摄影师凭证', selfApply: true },
  { value: 'STAFF', label: '工作人员凭证', selfApply: false },
  { value: 'EXHIBITOR', label: '摊位摊主凭证', selfApply: false },
  { value: 'PARTNER', label: '合作伙伴凭证', selfApply: false },
  { value: 'GUEST', label: '嘉宾凭证', selfApply: false },
  { value: 'PRESS', label: '媒体凭证', selfApply: false },
]

/**
 * `pass.status`：通行证状态（**独立三值枚举，不复用 ticket.status**）。
 *
 * 本期通行证**一律不可转让**，故无 TRANSFERRING / TRANSFERRED；
 * 核验不改状态，故无「已核验」态（核验次数由 verifyCount 承载）。
 */
const PASS_STATUS = [
  { value: 'UNUSED', label: '待使用' },
  { value: 'EXPIRED', label: '已失效' },
  { value: 'VOIDED', label: '已作废' },
]

/**
 * 通行证列表 Tab（**U8 已决策 2026-10-07：按 PRD §7 四态落地**）。
 *
 * ⚠️ 数据源提示：契约 §8.1 的 `pass.status` 只有三值且核验不改状态，
 *    因此「已使用」Tab 的判定口径（按 `status` 还是按 `verifyCount > 0`）
 *    将在 T09-01 与后端确认；此处先把四态结构固定下来，改口径只改本数组的 statuses。
 */
const PASS_TABS = [
  { key: 'ALL', value: 'ALL', label: '全部', statuses: null },
  { key: 'UNUSED', value: 'UNUSED', label: '待使用', statuses: ['UNUSED'] },
  { key: 'USED', value: 'USED', label: '已使用', statuses: ['USED'] },
  { key: 'EXPIRED', value: 'EXPIRED', label: '已失效', statuses: ['EXPIRED', 'VOIDED'] },
]

/** `pass_apply.audit_status`：通行证申请审核状态 */
const PASS_AUDIT_STATUS = [
  { value: 'PENDING', label: '待审核' },
  { value: 'APPROVED', label: '已通过' },
  { value: 'RETURNED', label: '已退回' },
  { value: 'REJECTED', label: '未通过' },
]

// ==================== 转让 / 购物车 / CMS ====================

/** `transfer_record.status`：转让单状态 */
const TRANSFER_STATUS = [
  { value: 'PENDING', label: '待领取' },
  { value: 'CLAIMED', label: '已领取' },
  { value: 'CANCELLED', label: '已取消' },
  { value: 'EXPIRED', label: '已过期' },
]

/** `cart_item.status`：购物车项状态 */
const CART_ITEM_STATUS = [
  { value: 'VALID', label: '有效' },
  { value: 'INVALID', label: '已失效' },
]

/** `banner.position`：Banner 位置 */
const BANNER_POSITION = [
  { value: 'HOME_TOP', label: '首页顶部' },
  { value: 'EVENT_DETAIL', label: '活动详情页' },
  { value: 'SIGNUP_TOP', label: '报名页顶部' },
]

/** `banner.jump_type`：Banner 跳转类型 */
const BANNER_JUMP_TYPE = [
  { value: 'EVENT', label: '跳转活动' },
  { value: 'URL', label: '跳转外链' },
  { value: 'PAGE', label: '跳转页面' },
  { value: 'NONE', label: '不跳转' },
]

/** `common.enable_status`：启用状态 */
const ENABLE_STATUS = [
  { value: 'ENABLED', label: '已启用' },
  { value: 'DISABLED', label: '已禁用' },
]

/** 二维码载荷类型（契约 §8.2.1 的 `k` 字段），核销端据此路由 */
const CREDENTIAL_KIND = [
  { value: 'TICKET', label: '票券' },
  { value: 'PASS', label: '通行证' },
]

module.exports = {
  // 工具
  toLabelMap,

  // 活动
  EVENT_STATUS,
  EVENT_STATUS_MAP: toLabelMap(EVENT_STATUS),
  EVENT_TYPE,
  EVENT_TYPE_MAP: toLabelMap(EVENT_TYPE),

  // 票种
  TICKET_CATEGORY,
  TICKET_CATEGORY_MAP: toLabelMap(TICKET_CATEGORY),
  TICKET_TYPE_STATUS,
  TICKET_TYPE_STATUS_MAP: toLabelMap(TICKET_TYPE_STATUS),
  SESSION_BIND_TYPE,
  SESSION_BIND_TYPE_MAP: toLabelMap(SESSION_BIND_TYPE),
  LIMIT_SCOPE,
  LIMIT_SCOPE_MAP: toLabelMap(LIMIT_SCOPE),

  // 票券
  TICKET_STATUS,
  TICKET_STATUS_MAP: toLabelMap(TICKET_STATUS),
  TICKET_TABS,
  TICKET_SOURCE,
  TICKET_SOURCE_MAP: toLabelMap(TICKET_SOURCE),
  TICKET_VOID_REASON,
  TICKET_VOID_REASON_MAP: toLabelMap(TICKET_VOID_REASON),

  // 订单
  ORDER_STATUS,
  ORDER_STATUS_MAP: toLabelMap(ORDER_STATUS),
  ORDER_TABS,
  PAY_TYPE,
  ORDER_SOURCE,

  // 退款
  REFUND_STATUS,
  REFUND_STATUS_MAP: toLabelMap(REFUND_STATUS),
  REFUND_REASON_TYPE,
  REFUND_REASON_TYPE_MAP: toLabelMap(REFUND_REASON_TYPE),

  // 报名
  SIGNUP_STATUS,
  SIGNUP_STATUS_MAP: toLabelMap(SIGNUP_STATUS),
  SIGNUP_TABS,
  SIGNUP_ITEM_STATUS,
  SIGNUP_ITEM_STATUS_MAP: toLabelMap(SIGNUP_ITEM_STATUS),
  MATERIAL_TYPE,
  MATERIAL_TYPE_MAP: toLabelMap(MATERIAL_TYPE),
  FILE_TYPE,
  FILE_TYPE_MAP: toLabelMap(FILE_TYPE),
  CHECKIN_TYPE,
  CHECKIN_TYPE_MAP: toLabelMap(CHECKIN_TYPE),

  // 实名
  ID_TYPE,
  ID_TYPE_MAP: toLabelMap(ID_TYPE),
  VERIFY_STATUS,
  VERIFY_STATUS_MAP: toLabelMap(VERIFY_STATUS),

  // 留言
  MESSAGE_STATUS,
  MESSAGE_STATUS_MAP: toLabelMap(MESSAGE_STATUS),
  INTERCEPT_TYPE,
  INTERCEPT_TYPE_MAP: toLabelMap(INTERCEPT_TYPE),

  // 通行证
  PASS_TYPE,
  PASS_TYPE_MAP: toLabelMap(PASS_TYPE),
  PASS_STATUS,
  PASS_STATUS_MAP: toLabelMap(PASS_STATUS),
  PASS_TABS,
  PASS_AUDIT_STATUS,
  PASS_AUDIT_STATUS_MAP: toLabelMap(PASS_AUDIT_STATUS),

  // 转让 / 购物车 / CMS
  TRANSFER_STATUS,
  TRANSFER_STATUS_MAP: toLabelMap(TRANSFER_STATUS),
  CART_ITEM_STATUS,
  CART_ITEM_STATUS_MAP: toLabelMap(CART_ITEM_STATUS),
  BANNER_POSITION,
  BANNER_POSITION_MAP: toLabelMap(BANNER_POSITION),
  BANNER_JUMP_TYPE,
  BANNER_JUMP_TYPE_MAP: toLabelMap(BANNER_JUMP_TYPE),
  ENABLE_STATUS,
  ENABLE_STATUS_MAP: toLabelMap(ENABLE_STATUS),
  CREDENTIAL_KIND,
  CREDENTIAL_KIND_MAP: toLabelMap(CREDENTIAL_KIND),
}
