/**
 * fixtures：通行证（J 组，契约 §5.10 API-C-036~039）+ §6 前端消费点（C-110 重提）。
 * 字段与 §5.10 响应表逐字段一致。
 */
'use strict'

module.exports = {
  /** API-C-036 我的通行证列表（GET /passes），分页结构 */
  list: {
    ok: function () {
      return {
        list: [
          {
            passId: '1880011223344640001',
            passNo: 'PS20261115000001',
            type: 'COSER_FREE',
            typeName: 'COSER 自由行',
            eventId: '1880011223344556677',
            eventTitle: '2026 星梦动漫嘉年华',
            coverUrl: 'https://cdn.manzhan.example.com/event/e1.jpg',
            orgName: '星尘社',
            realnameMask: '张*',
            validStart: '2026-11-15 09:00:00',
            validEnd: '2026-11-16 18:00:00',
            status: 'UNUSED',
            statusText: '待使用',
            actions: ['VIEW_QR'],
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

  /** API-C-037 通行证详情（GET /passes/{id}，含核验二维码）响应 data */
  detail: {
    ok: function (params) {
      void params
      return {
        passId: '1880011223344640001',
        passNo: 'PS20261115000001',
        qrToken: 'eyJ2IjoxLCJ0IjoiUFMyMDI2MTExNTAwMDAwMSIsInMiOiI5YzFkMmUzZjRhNWIifQ.hmacsign',
        qrVersion: 1,
        type: 'COSER_FREE',
        typeName: 'COSER 自由行',
        eventId: '1880011223344556677',
        eventTitle: '2026 星梦动漫嘉年华',
        eventStartTime: '2026-11-15 09:00:00',
        eventEndTime: '2026-11-16 18:00:00',
        venue: '国家会展中心 5.1 馆',
        orgName: '星尘社',
        realnameMask: '张*',
        validStart: '2026-11-15 09:00:00',
        validEnd: '2026-11-16 18:00:00',
        status: 'UNUSED',
        statusText: '待使用',
        verifyCount: 0,
        firstVerifyTime: null,
        lastVerifyTime: null,
        revokeReason: null,
        qrAvailable: true,
      }
    },
    errorCode: 40906,
  },

  /** API-C-038 通行证申请提交（POST /pass-applies，幂等）响应 data */
  apply: {
    ok: function () {
      return {
        passApplyId: '1880011223344650001',
        applyNo: 'PA20260928000001',
        passType: 'COSER_FREE',
        passTypeName: 'COSER 自由行',
        auditStatus: 'PENDING',
        auditStatusText: '审核中',
        returnCount: 0,
        submitTime: '2026-09-28 13:10:00',
      }
    },
    errorCode: 40902,
  },

  /** API-C-039 我的通行证申请列表（GET /pass-applies），分页结构 */
  applies: {
    ok: function () {
      return {
        list: [
          {
            passApplyId: '1880011223344650001',
            applyNo: 'PA20260928000001',
            passType: 'COSER_FREE',
            passTypeName: 'COSER 自由行',
            eventId: '1880011223344556677',
            eventTitle: '2026 星梦动漫嘉年华',
            auditStatus: 'PENDING',
            auditStatusText: '审核中',
            auditOpinion: null,
            returnCount: 0,
            canResubmit: false,
            passId: null,
            auditTime: null,
            submitTime: '2026-09-28 13:10:00',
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

  /** API-C-110 通行证申请退回后重新提交（POST /pass-applies/{id}/resubmit，§6 仅清单），响应同 C-038 形状 */
  resubmit: {
    ok: function (params) {
      const data = module.exports.apply.ok(params)
      data.returnCount = 1
      return data
    },
    errorCode: 40905,
  },
}
