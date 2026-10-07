/**
 * fixtures：报名（F 组，契约 §5.6 API-C-023~027）+ §6 前端消费点（C-103 重提 / C-104 签到 / C-105 提醒）。
 * 字段与 §5.6 响应表逐字段一致。
 */
'use strict'

module.exports = {
  /** API-C-023 报名项目列表（GET /events/{id}/signup-items），data 为数组 */
  items: {
    ok: function () {
      return [
        {
          signupItemId: '1880011223344590001',
          eventId: '1880011223344556677',
          name: '志愿者招募',
          coverUrl: 'https://cdn.manzhan.example.com/signup/s1.jpg',
          description: '协助现场秩序维护，提供工作餐与证明',
          status: 'SIGNING',
          statusText: '报名中',
          signupStartTime: '2026-10-01 00:00:00',
          signupEndTime: '2026-11-01 23:59:59',
          signupable: true,
          requireRealname: true,
          requireMaterial: true,
          materialDesc: '请上传本人身份证正面照与个人近照各 1 张',
          quota: 100,
          approvedCount: 37,
          checkinEnabled: true,
          formSchema: [
            { fieldKey: 'realnameId', label: '实名信息', fieldType: 'SELECT', required: true, options: [], placeholder: '请选择已实名信息', maxLength: null, maxCount: null },
            { fieldKey: 'skill', label: '特长', fieldType: 'TEXTAREA', required: false, options: [], placeholder: '如：摄影、日语翻译', maxLength: 200, maxCount: null },
            { fieldKey: 'materials', label: '资质材料', fieldType: 'IMAGE', required: true, options: [], placeholder: null, maxLength: null, maxCount: 5 },
          ],
          myRecordStatus: null,
        },
      ]
    },
    empty: function () {
      return []
    },
    errorCode: 41005,
  },

  /** API-C-024 提交报名（POST /signup-records，幂等 10min）响应 data */
  submit: {
    ok: function () {
      return {
        signupRecordId: '1880011223344600001',
        signupNo: 'SU20260928000001',
        status: 'PENDING',
        statusText: '申请中',
        submitTime: '2026-09-28 11:02:15',
        returnCount: 0,
      }
    },
    errorCode: 40713,
  },

  /** API-C-025 我的报名记录（GET /signup-records），分页结构 */
  records: {
    ok: function () {
      return {
        list: [
          {
            signupRecordId: '1880011223344600001',
            signupNo: 'SU20260928000001',
            signupItemId: '1880011223344590001',
            itemName: '志愿者招募',
            eventId: '1880011223344556677',
            eventTitle: '2026 星梦动漫嘉年华',
            coverUrl: 'https://cdn.manzhan.example.com/signup/s1.jpg',
            status: 'RETURNED',
            statusText: '已退回',
            auditOpinion: '个人近照不清晰，请重新上传',
            returnCount: 1,
            canResubmit: true,
            checkedIn: false,
            checkinTime: null,
            submitTime: '2026-09-28 11:02:15',
            realnameMask: '张*',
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

  /** API-C-026 报名状态统计（GET /signup-records/summary）响应 data */
  summary: {
    ok: function () {
      return { allCount: 3, pendingCount: 1, approvedCount: 1, returnedCount: 1, rejectedCount: 0 }
    },
    empty: function () {
      return { allCount: 0, pendingCount: 0, approvedCount: 0, returnedCount: 0, rejectedCount: 0 }
    },
    errorCode: 40001,
  },

  /** API-C-027 报名详情（GET /signup-records/{id}）响应 data */
  detail: {
    ok: function (params) {
      void params
      return {
        signupRecordId: '1880011223344600001',
        signupNo: 'SU20260928000001',
        signupItemId: '1880011223344590001',
        itemName: '志愿者招募',
        itemDescription: '协助现场秩序维护，提供工作餐与证明',
        eventId: '1880011223344556677',
        eventTitle: '2026 星梦动漫嘉年华',
        status: 'RETURNED',
        statusText: '已退回',
        realnameId: '1880011223344559001',
        realnameMask: '张*',
        formData: { skill: '摄影与日语翻译' },
        materials: [
          { materialId: '1880011223344610001', materialType: 'ID_CARD', materialName: '身份证正面', fileUrl: 'https://oss.manzhan.example.com/signup/a1.jpg', fileType: 'IMAGE', fileSize: 204800 },
        ],
        auditOpinion: '个人近照不清晰，请重新上传',
        auditorName: '运营小美',
        auditTime: '2026-09-28 15:20:00',
        returnCount: 1,
        canResubmit: true,
        checkedIn: false,
        checkinTime: null,
        checkinType: null,
        submitTime: '2026-09-28 11:02:15',
      }
    },
    errorCode: 40714,
  },

  /** API-C-103 报名退回后重新提交（PUT /signup-records/{id}，§6 仅清单），响应同 API-C-024 形状 */
  resubmit: {
    ok: function (params) {
      const data = module.exports.submit.ok(params)
      data.returnCount = 1
      return data
    },
    errorCode: 40703,
  },

  /** API-C-104 现场自助签到（POST /signup-records/{id}/checkin，§6 仅清单） */
  checkin: {
    ok: function (params) {
      void params
      return {
        signupRecordId: '1880011223344600001',
        checkedIn: true,
        checkinTime: '2026-11-15 09:12:00',
        checkinType: 'SELF',
      }
    },
    errorCode: 40701,
  },
}
