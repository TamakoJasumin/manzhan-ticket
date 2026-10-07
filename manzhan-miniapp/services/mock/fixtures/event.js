/**
 * fixtures：活动浏览（B 组，契约 §5.2 API-C-005~008）+ §6 前端消费点（C-101/C-102）。
 * 字段与 §5.2 响应表逐字段一致。
 */
'use strict'

/** C-005 list[] / C-006 通用的活动字段 */
function eventBase() {
  return {
    eventId: '1880011223344556677',
    title: '2026 星梦动漫嘉年华',
    subtitle: '华东最大同人展',
    coverUrl: 'https://cdn.manzhan.example.com/event/e1.jpg',
    city: '上海',
    venue: '国家会展中心 5.1 馆',
    minPrice: 5600,
    maxPrice: 32800,
    ticketTypeCount: 5,
  }
}

module.exports = {
  /** API-C-005 活动列表（GET /events），分页结构 {list,total,pageNum,pageSize,hasNext} */
  list: {
    ok: function () {
      const item = eventBase()
      item.eventType = 'TICKET'
      item.startTime = '2026-11-15 09:00:00'
      item.endTime = '2026-11-16 18:00:00'
      item.status = 'ON_SALE'
      return { list: [item], total: 1, pageNum: 1, pageSize: 20, hasNext: false }
    },
    empty: function () {
      return { list: [], total: 0, pageNum: 1, pageSize: 20, hasNext: false }
    },
    errorCode: 40000,
  },

  /** API-C-006 活动详情（GET /events/{id}） */
  detail: {
    ok: function (params) {
      const data = eventBase()
      data.eventId = (params && params.id) || data.eventId
      data.eventType = 'MIXED'
      data.startTime = '2026-11-15 09:00:00'
      data.endTime = '2026-11-16 18:00:00'
      data.address = '上海市青浦区崧泽大道 333 号'
      data.area = '20000㎡'
      data.detailRich = '<p>本届展会汇聚 500+ 同人摊主……</p>'
      data.ruleTips = '每个票种单独下单，一单仅支持一个活动；按天购票请先选择日期。'
      data.announcement = '现场需持身份证原件核验入场'
      data.status = 'ON_SALE'
      data.byDay = true
      data.signupItemCount = 2
      data.sessions = [
        { sessionId: '1880011223344557001', sessionName: '11月15日', sessionDate: '2026-11-15', status: 'ENABLED', checkinRule: 'DATE_MATCH' },
        { sessionId: '1880011223344557002', sessionName: '11月16日', sessionDate: '2026-11-16', status: 'ENABLED', checkinRule: 'DATE_MATCH' },
      ]
      return data
    },
    errorCode: 41005,
  },

  /** API-C-007 场次列表（GET /events/{id}/sessions），data 为数组 */
  sessions: {
    ok: function () {
      return [
        {
          sessionId: '1880011223344557001',
          sessionName: '11月15日',
          sessionDate: '2026-11-15',
          startTime: '2026-11-15 09:00:00',
          endTime: '2026-11-15 18:00:00',
          checkinRule: 'DATE_MATCH',
          entryLimitDefault: 1,
          capacity: 30000,
          status: 'ENABLED',
          soldOut: false,
        },
      ]
    },
    empty: function () {
      return []
    },
    errorCode: 41005,
  },

  /** API-C-008 票种列表（GET /events/{id}/ticket-types） */
  ticketTypes: {
    ok: function () {
      return {
        ticketTypeCount: 2,
        priceRange: '56-328',
        list: [
          {
            ticketTypeId: '1880011223344558001',
            name: '单日普通票',
            sessionId: '1880011223344557001',
            sessionBindType: 'SINGLE_SESSION',
            ticketCategory: 'NORMAL',
            price: 5600,
            originalPrice: 6800,
            priceDesc: '含随机周边一份',
            availableStock: 1280,
            totalStock: 3000,
            entryLimit: 1,
            limitPerOrder: 6,
            limitPerIdcard: 1,
            limitScope: 'PER_SESSION',
            saleStartTime: '2026-10-01 10:00:00',
            saleEndTime: '2026-11-14 23:59:59',
            status: 'ON_SALE',
            onSale: true,
            soldOut: false,
            description: '开放时间 09:00-18:00，凭身份证入场',
            purchaseNotice: '本票种不支持退票，请合理安排行程',
          },
          {
            ticketTypeId: '1880011223344558002',
            name: '全程 VIP 通票',
            sessionId: null,
            sessionBindType: 'EVENT_WIDE',
            ticketCategory: 'VIP',
            price: 32800,
            originalPrice: null,
            priceDesc: '两天多次入场 + 快速通道',
            availableStock: 88,
            totalStock: 100,
            entryLimit: 4,
            limitPerOrder: 6,
            limitPerIdcard: 1,
            limitScope: 'PER_EVENT',
            saleStartTime: '2026-10-01 10:00:00',
            saleEndTime: null,
            status: 'ON_SALE',
            onSale: true,
            soldOut: false,
            description: '全程有效，单日可多次入场',
            purchaseNotice: 'VIP 通票需实名入场，不可转让',
          },
        ],
      }
    },
    empty: function () {
      return { ticketTypeCount: 0, priceRange: null, list: [] }
    },
    errorCode: 41006,
  },

  /** API-C-101 Banner 列表（GET /banners，§6 仅清单，T05-01 mock 优先） */
  banners: {
    ok: function () {
      return {
        list: [
          {
            bannerId: '1880011223344700001',
            title: '早鸟票开售',
            imageUrl: 'https://cdn.manzhan.example.com/banner/b1.jpg',
            position: 'HOME_TOP',
            linkType: 'EVENT',
            linkValue: '1880011223344556677',
            sort: 0,
          },
        ],
      }
    },
    empty: function () {
      return { list: [] }
    },
    errorCode: 40000,
  },

  /** API-C-102 活动级公告（GET /events/{id}/announcement，§6 仅清单） */
  announcement: {
    ok: function (params) {
      void params
      return {
        announcementId: '1880011223344710001',
        eventId: '1880011223344556677',
        content: '11 月 15 日 B 馆入口 9:30 开启安检，请提前到场。',
        updatedAt: '2026-09-27 18:00:00',
      }
    },
    empty: function () {
      return null
    },
    errorCode: 40000,
  },

  /** API-C-120 场馆地图 / 导航（GET /events/{id}/venue-map，§6 P2 待确认是否启用） */
  venueMap: {
    ok: function (params) {
      void params
      return {
        eventId: '1880011223344556677',
        latitude: 31.1946,
        longitude: 121.2955,
        address: '上海市青浦区崧泽大道 333 号',
      }
    },
    empty: function () {
      return null
    },
    errorCode: 40000,
  },
}
