/**
 * fixtures：下单与支付 + 退款（D 组 + I 组，契约 §5.4 API-C-013~019、§5.9 API-C-033~035、§6 C-113/C-106/C-107）。
 *
 * 之所以 pay / refund 并入本文件：契约分组上「退款」挂在订单维度（/orders/{id}/refund）、
 * 「支付」是订单的后续动作，且任务规定的 fixtures 文件清单为 11 个（无 pay/refund 文件），
 * 故按领域归属并入 order 组，键名前缀仍为 order.*。
 * 字段与 §5.4 / §5.9 响应表逐字段一致。
 */
'use strict'

/** C-013 items[] / C-016 items[] 通用的明细行 */
function orderItem() {
  return {
    orderItemId: '1880011223344571001',
    ticketTypeId: '1880011223344558001',
    ticketTypeName: '单日普通票',
    sessionId: '1880011223344557001',
    sessionName: '11月15日',
    ticketCategory: 'NORMAL',
    unitPrice: 5600,
    quantity: 2,
    totalAmount: 11200,
  }
}

module.exports = {
  /** API-C-013 创建订单（POST /orders，幂等 24h）响应 data */
  create: {
    ok: function () {
      return {
        orderId: '1880011223344570001',
        orderNo: 'MZ2026111500012345',
        status: 'PENDING_PAY',
        totalAmount: 11200,
        discountAmount: 0,
        payAmount: 11200,
        itemCount: 2,
        expireTime: '2026-09-28 10:30:00',
        items: [orderItem()],
      }
    },
    errorCode: 40302,
  },

  /** API-C-014 订单列表（GET /orders），分页结构 */
  list: {
    ok: function () {
      return {
        list: [
          {
            orderId: '1880011223344570001',
            orderNo: 'MZ2026111500012345',
            eventId: '1880011223344556677',
            eventTitle: '2026 星梦动漫嘉年华',
            coverUrl: 'https://cdn.manzhan.example.com/event/e1.jpg',
            status: 'PAID',
            statusText: '已支付',
            itemCount: 2,
            payAmount: 11200,
            paidAmount: 11200,
            refundedAmount: 0,
            createdAt: '2026-09-28 10:15:00',
            payTime: '2026-09-28 10:16:22',
            expireTime: '2026-09-28 10:30:00',
            itemSummary: [
              { ticketTypeName: '单日普通票', sessionName: '11月15日', quantity: 2 },
            ],
            actions: ['REFUND', 'VIEW_TICKET'],
          },
        ],
        total: 1,
        pageNum: 1,
        pageSize: 20,
        hasNext: false,
      }
    },
    empty: function () {
      return { list: [], total: 0, pageNum: 1, pageSize: 20, hasNext: false }
    },
    errorCode: 40001,
  },

  /** API-C-015 订单状态统计（GET /orders/summary）响应 data */
  summary: {
    ok: function () {
      return {
        allCount: 6,
        pendingPayCount: 1,
        processingCount: 2,
        completedCount: 2,
        afterSaleCount: 1,
      }
    },
    empty: function () {
      return {
        allCount: 0,
        pendingPayCount: 0,
        processingCount: 0,
        completedCount: 0,
        afterSaleCount: 0,
      }
    },
    errorCode: 40001,
  },

  /** API-C-016 订单详情（GET /orders/{id}）响应 data */
  detail: {
    ok: function (params) {
      void params
      const item = orderItem()
      item.ticketCount = 2
      item.refundQuantity = 0
      item.entryLimitSnapshot = 1
      return {
        orderId: '1880011223344570001',
        orderNo: 'MZ2026111500012345',
        status: 'PAID',
        statusText: '已支付',
        eventId: '1880011223344556677',
        eventTitle: '2026 星梦动漫嘉年华',
        eventStartTime: '2026-11-15 09:00:00',
        eventEndTime: '2026-11-16 18:00:00',
        venue: '国家会展中心 5.1 馆',
        totalAmount: 11200,
        discountAmount: 0,
        payAmount: 11200,
        paidAmount: 11200,
        refundedAmount: 0,
        itemCount: 2,
        ticketCount: 2,
        createdAt: '2026-09-28 10:15:00',
        payTime: '2026-09-28 10:16:22',
        expireTime: '2026-09-28 10:30:00',
        closeTime: null,
        closeReason: null,
        contactName: '张三',
        contactPhoneMask: '138****8888',
        userRemark: '需要纸质票',
        payType: 'WXPAY',
        items: [item],
        tickets: [
          { ticketId: '1880011223344580001', ticketNo: 'TK20261115000001', status: 'UNUSED', realnameMask: '张*', entryLimit: 1, usedCount: 0 },
          { ticketId: '1880011223344580002', ticketNo: 'TK20261115000002', status: 'UNUSED', realnameMask: '李*', entryLimit: 1, usedCount: 0 },
        ],
        refundApplies: [],
        actions: ['REFUND'],
      }
    },
    errorCode: 40216,
  },

  /** API-C-017 取消订单（POST /orders/{id}/cancel）响应 data */
  cancel: {
    ok: function () {
      return {
        orderId: '1880011223344570001',
        status: 'CLOSED',
        closeTime: '2026-09-28 10:20:11',
        closeReason: '用户取消',
      }
    },
    errorCode: 40205,
  },

  /** API-C-018 发起支付（POST /orders/{id}/pay），响应为 wx.requestPayment 所需参数 */
  pay: {
    ok: function () {
      return {
        orderNo: 'MZ2026111500012345',
        timeStamp: '1790583382',
        nonceStr: '8f3a1c9e4b7d4e2f',
        package: 'prepay_id=wx2810152233445566778899aabb',
        signType: 'RSA',
        paySign: 'MEUCIQDx...xxxx',
        payAmount: 11200,
      }
    },
    errorCode: 40201,
  },

  /** API-C-113 支付结果主动查询（GET /orders/{id}/pay-status，§6 仅清单，支付回调丢失兜底轮询） */
  payStatus: {
    ok: function () {
      return {
        orderId: '1880011223344570001',
        status: 'PAID',
        payTime: '2026-09-28 10:16:22',
      }
    },
    errorCode: 40216,
  },

  /** API-C-106 优惠券列表（GET /coupons，§6 仅清单，ME-010） */
  coupons: {
    ok: function () {
      return { list: [], total: 0, pageNum: 1, pageSize: 20, hasNext: false }
    },
    empty: function () {
      return { list: [], total: 0, pageNum: 1, pageSize: 20, hasNext: false }
    },
    errorCode: 40001,
  },

  /** API-C-107 兑换码兑换（POST /redeem，§6 仅清单，ME-011） */
  redeem: {
    ok: function () {
      return {
        redeemId: '1880011223344670001',
        ticketId: '1880011223344580001',
        ticketNo: 'TK20261115000001',
        status: 'SUCCESS',
      }
    },
    errorCode: 40002,
  },

  /** API-C-033 提交退票申请（POST /orders/{id}/refund）响应 data */
  refundApply: {
    ok: function () {
      return {
        refundApplyId: '1880011223344630001',
        refundNo: 'RF20260928000001',
        orderId: '1880011223344570001',
        status: 'APPLIED',
        statusText: '待初审',
        applyAmount: 5600,
        ticketCount: 1,
        submitTime: '2026-09-28 12:00:00',
        estimatedNote: '申请已提交，客服将在 1-3 个工作日内审核',
      }
    },
    errorCode: 40604,
  },

  /** API-C-034 退款进度列表（GET /refunds），分页结构 */
  refundList: {
    ok: function () {
      return {
        list: [
          {
            refundApplyId: '1880011223344630001',
            refundNo: 'RF20260928000001',
            orderId: '1880011223344570001',
            orderNo: 'MZ2026111500012345',
            eventTitle: '2026 星梦动漫嘉年华',
            status: 'APPLIED',
            statusText: '待初审',
            applyAmount: 5600,
            actualAmount: null,
            reasonType: 'CHANGE_PLAN',
            reason: '行程冲突去不了',
            ticketCount: 1,
            submitTime: '2026-09-28 12:00:00',
            refundTime: null,
            progressNode: '客服初审中',
          },
        ],
        total: 1,
        pageNum: 1,
        pageSize: 20,
        hasNext: false,
      }
    },
    empty: function () {
      return { list: [], total: 0, pageNum: 1, pageSize: 20, hasNext: false }
    },
    errorCode: 40001,
  },

  /** API-C-035 退款进度详情（GET /refunds/{id}）响应 data */
  refundDetail: {
    ok: function (params) {
      void params
      return {
        refundApplyId: '1880011223344630001',
        refundNo: 'RF20260928000001',
        orderId: '1880011223344570001',
        orderNo: 'MZ2026111500012345',
        eventTitle: '2026 星梦动漫嘉年华',
        status: 'FIRST_APPROVED',
        statusText: '待复核',
        applyAmount: 5600,
        actualAmount: null,
        reasonType: 'CHANGE_PLAN',
        reason: '行程冲突去不了',
        evidenceUrls: [],
        tickets: [
          { ticketId: '1880011223344580001', ticketNo: 'TK20261115000001', ticketTypeName: '单日普通票', sessionName: '11月15日', refundAmount: 5600 },
        ],
        submitTime: '2026-09-28 12:00:00',
        firstReviewTime: '2026-09-28 14:00:00',
        firstReviewOpinion: '情况属实，同意退款',
        finalReviewTime: null,
        finalReviewOpinion: null,
        refundTime: null,
        failReason: null,
        progressNodes: [
          { nodeName: '提交申请', status: 'DONE', time: '2026-09-28 12:00:00', opinion: null },
          { nodeName: '客服初审', status: 'DONE', time: '2026-09-28 14:00:00', opinion: '情况属实，同意退款' },
          { nodeName: '财务复核', status: 'DOING', time: null, opinion: null },
          { nodeName: '原路退款', status: 'TODO', time: null, opinion: null },
        ],
      }
    },
    errorCode: 40607,
  },
}
