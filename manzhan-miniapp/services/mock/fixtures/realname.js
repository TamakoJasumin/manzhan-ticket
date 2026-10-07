/**
 * fixtures：实名（G 组，契约 §5.7 API-C-028~030）。
 * 字段与 §5.7 响应表逐字段一致（**全部脱敏，不含明文**）。
 */
'use strict'

/** C-028 list[] / C-029 响应通用的实名对象（脱敏） */
function realnameItem() {
  return {
    realnameId: '1880011223344559001',
    realNameMask: '张*',
    idType: 'ID_CARD',
    idTypeName: '中华人民共和国居民身份证',
    idCardMask: '110***********1234',
    verifyStatus: 'VERIFIED',
    verifyStatusText: '校验通过',
    isDefault: true,
    lastUsedAt: '2026-09-28 10:15:00',
    deletable: false,
    createdAt: '2026-09-01 09:00:00',
  }
}

module.exports = {
  /** API-C-028 实名列表（GET /realname）响应 data */
  list: {
    ok: function () {
      return {
        idTypeOptions: [
          { idType: 'ID_CARD', idTypeName: '中华人民共和国居民身份证', enabled: true },
        ],
        maxCount: 5,
        total: 2,
        list: [realnameItem()],
      }
    },
    empty: function () {
      return {
        idTypeOptions: [
          { idType: 'ID_CARD', idTypeName: '中华人民共和国居民身份证', enabled: true },
        ],
        maxCount: 5,
        total: 0,
        list: [],
      }
    },
    errorCode: 40001,
  },

  /** API-C-029 新增实名（POST /realname），响应为新增后的脱敏实名对象 */
  add: {
    ok: function () {
      const item = realnameItem()
      item.verifyStatus = 'UNVERIFIED'
      item.verifyStatusText = '未校验'
      item.lastUsedAt = null
      item.deletable = true
      item.createdAt = '2026-09-28 11:30:00'
      return item
    },
    errorCode: 40102,
  },

  /** API-C-030 删除实名（DELETE /realname/{id}）响应 data */
  remove: {
    ok: function () {
      return { realnameId: '1880011223344559002', total: 1 }
    },
    errorCode: 40104,
  },
}
