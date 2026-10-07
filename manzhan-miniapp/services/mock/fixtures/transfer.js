/**
 * fixtures：转让（K 组，契约 §5.11 API-C-040~042）+ §6 前端消费点（C-111 取消 / C-112 我的转让）。
 * 字段与 §5.11 响应表逐字段一致。
 */
'use strict'

module.exports = {
  /** API-C-040 发起票券转让（POST /transfers）响应 data */
  initiate: {
    ok: function () {
      return {
        transferId: '1880011223344660001',
        transferNo: 'TR20260928000001',
        ticketId: '1880011223344580001',
        ticketNo: 'TK20261115000001',
        status: 'PENDING',
        statusText: '待领取',
        transferCode: 'tc_9f8e7d6c5b4a39281706',
        expireTime: '2026-09-29 12:00:00',
        initiateTime: '2026-09-28 12:00:00',
      }
    },
    errorCode: 40811,
  },

  /** API-C-041 转让详情（GET /transfers/{id}，领取页）响应 data */
  detail: {
    ok: function (params) {
      void params
      return {
        transferId: '1880011223344660001',
        transferNo: 'TR20260928000001',
        bizType: 'TICKET',
        ticketId: '1880011223344580001',
        ticketNo: 'TK20261115000001',
        eventId: '1880011223344556677',
        eventTitle: '2026 星梦动漫嘉年华',
        coverUrl: 'https://cdn.manzhan.example.com/event/e1.jpg',
        sessionName: '11月15日',
        ticketTypeName: '单日普通票',
        fromUserName: '阿宅**',
        status: 'PENDING',
        statusText: '待领取',
        expireTime: '2026-09-29 12:00:00',
        claimable: true,
        isSelf: false,
      }
    },
    errorCode: 40812,
  },

  /** API-C-042 领取转让（POST /transfers/{id}/claim）响应 data */
  claim: {
    ok: function () {
      return {
        transferId: '1880011223344660001',
        status: 'CLAIMED',
        statusText: '已领取',
        newTicketId: '1880011223344580003',
        newTicketNo: 'TK20260928000003',
        ticketTypeName: '单日普通票',
        sessionName: '11月15日',
        entryLimit: 1,
        usedCount: 0,
        claimTime: '2026-09-28 12:05:00',
        validUntil: '2026-11-15 18:00:00',
      }
    },
    errorCode: 40813,
  },

  /** API-C-111 取消转让（DELETE /transfers/{id}，§6 仅清单；原票券回 UNUSED） */
  cancel: {
    ok: function (params) {
      void params
      return {
        transferId: '1880011223344660001',
        status: 'CANCELLED',
        statusText: '已取消',
      }
    },
    errorCode: 40812,
  },

  /** API-C-112 我发起 / 我领取的转让记录列表（GET /my/transfers，§6 仅清单），元素复用 C-041 形状 */
  myTransfers: {
    ok: function () {
      return {
        list: [
          {
            transferId: '1880011223344660001',
            transferNo: 'TR20260928000001',
            bizType: 'TICKET',
            ticketId: '1880011223344580001',
            ticketNo: 'TK20261115000001',
            eventId: '1880011223344556677',
            eventTitle: '2026 星梦动漫嘉年华',
            coverUrl: 'https://cdn.manzhan.example.com/event/e1.jpg',
            sessionName: '11月15日',
            ticketTypeName: '单日普通票',
            fromUserName: '阿宅**',
            status: 'PENDING',
            statusText: '待领取',
            expireTime: '2026-09-29 12:00:00',
            claimable: false,
            isSelf: true,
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
}
