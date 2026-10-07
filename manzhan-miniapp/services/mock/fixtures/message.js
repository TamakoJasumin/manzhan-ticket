/**
 * fixtures：留言板（H 组，契约 §5.8 API-C-031/032）+ §6 前端消费点（C-108 举报 / C-109 我的留言）。
 * 字段与 §5.8 响应表逐字段一致。
 */
'use strict'

module.exports = {
  /** API-C-031 留言列表（GET /events/{id}/messages）响应 data（仅 VISIBLE，置顶优先、时间倒序） */
  list: {
    ok: function () {
      return {
        notice: '留言板仅供交流，禁止发布出票、收票、换票等交易信息；如需转让门票请使用官方『领取转让』功能',
        canPublish: true,
        list: [
          {
            messageId: '1880011223344620001',
            userId: '1923456789012345678',
            nickname: '阿宅本宅',
            avatarUrl: 'https://cdn.manzhan.example.com/avatar/a1b2c3.png',
            content: '现场有哪些摊位呀，第一次来求攻略！',
            images: [],
            isTop: false,
            replyContent: '本届共有 500+ 同人摊位，详见活动详情页地图。',
            replyTime: '2026-09-27 20:10:00',
            createdAt: '2026-09-27 19:55:00',
          },
        ],
        total: 1,
        pageNum: 1,
        pageSize: 20,
        hasNext: false,
      }
    },
    empty: function () {
      return {
        notice: '留言板仅供交流，禁止发布出票、收票、换票等交易信息；如需转让门票请使用官方『领取转让』功能',
        canPublish: false,
        list: [],
        total: 0,
        pageNum: 1,
        pageSize: 20,
        hasNext: false,
      }
    },
    errorCode: 41005,
  },

  /** API-C-032 发布留言（POST /events/{id}/messages，幂等 1h）响应 data */
  publish: {
    ok: function (params) {
      void params
      return {
        messageId: '1880011223344620001',
        status: 'VISIBLE',
        statusText: '已展示',
        hitSensitive: false,
        interceptType: 'NONE',
        content: '现场有哪些摊位呀，第一次来求攻略！',
        createdAt: '2026-09-28 11:45:00',
      }
    },
    errorCode: 40801,
  },

  /** API-C-109 我的留言列表（GET /my/messages，§6 仅清单），元素复用 C-031 list[] 形状 */
  myMessages: {
    ok: function () {
      return {
        list: [
          {
            messageId: '1880011223344620001',
            userId: '1923456789012345678',
            nickname: '阿宅本宅',
            avatarUrl: 'https://cdn.manzhan.example.com/avatar/a1b2c3.png',
            content: '现场有哪些摊位呀，第一次来求攻略！',
            images: [],
            isTop: false,
            replyContent: null,
            replyTime: null,
            createdAt: '2026-09-27 19:55:00',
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

  /** API-C-108 留言举报（POST /messages/{id}/report，§6 仅清单；同一用户对同一留言仅一次） */
  report: {
    ok: function (params) {
      void params
      return {
        messageId: '1880011223344620001',
        reported: true,
      }
    },
    errorCode: 40005,
  },
}
