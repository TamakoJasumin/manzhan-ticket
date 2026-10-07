/**
 * fixtures：票券（E 组，契约 §5.5 API-C-020~022）。
 * 字段与 §5.5 响应表逐字段一致。
 */
'use strict'

module.exports = {
  /** API-C-020 票券列表（GET /tickets），分页结构 */
  list: {
    ok: function () {
      return {
        list: [
          {
            ticketId: '1880011223344580001',
            ticketNo: 'TK20261115000001',
            eventId: '1880011223344556677',
            eventTitle: '2026 星梦动漫嘉年华',
            coverUrl: 'https://cdn.manzhan.example.com/event/e1.jpg',
            sessionName: '11月15日',
            ticketTypeName: '单日普通票',
            ticketCategory: 'NORMAL',
            status: 'UNUSED',
            statusText: '待使用',
            realnameMask: '张*',
            entryLimit: 1,
            usedCount: 0,
            firstVerifyTime: null,
            expireTime: '2026-11-15 18:00:00',
            voidReason: null,
            source: 'PURCHASE',
            actions: ['VIEW_QR', 'TRANSFER'],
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

  /** API-C-021 票券状态统计（GET /tickets/summary）响应 data */
  summary: {
    ok: function () {
      return {
        allCount: 4,
        unusedCount: 2,
        usedCount: 1,
        expiredCount: 1,
        transferringCount: 0,
        transferredCount: 0,
      }
    },
    empty: function () {
      return {
        allCount: 0,
        unusedCount: 0,
        usedCount: 0,
        expiredCount: 0,
        transferringCount: 0,
        transferredCount: 0,
      }
    },
    errorCode: 40001,
  },

  /** API-C-022 票券详情（GET /tickets/{id}，含核销二维码）响应 data */
  detail: {
    ok: function (params) {
      void params
      return {
        ticketId: '1880011223344580001',
        ticketNo: 'TK20261115000001',
        qrToken: 'eyJ2IjoxLCJ0IjoiVEsyMDI2MTExNTAwMDAwMSIsInMiOiI3ZjNhMWM5ZTRiN2Q0ZTJmIn0.hmacsign',
        qrVersion: 1,
        status: 'UNUSED',
        statusText: '待使用',
        eventId: '1880011223344556677',
        eventTitle: '2026 星梦动漫嘉年华',
        eventStartTime: '2026-11-15 09:00:00',
        eventEndTime: '2026-11-15 18:00:00',
        venue: '国家会展中心 5.1 馆',
        sessionId: '1880011223344557001',
        sessionName: '11月15日',
        ticketTypeName: '单日普通票',
        ticketCategory: 'NORMAL',
        realnameMask: '张*',
        entryLimit: 1,
        usedCount: 0,
        entryText: '可入场 1 次',
        firstVerifyTime: null,
        usedAt: null,
        expireTime: '2026-11-15 18:00:00',
        voidReason: null,
        source: 'PURCHASE',
        transferCount: 0,
        transferId: null,
        qrAvailable: true,
      }
    },
    errorCode: 40216,
  },
}
