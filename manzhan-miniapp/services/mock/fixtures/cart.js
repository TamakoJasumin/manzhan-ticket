/**
 * fixtures：购物车（C 组，契约 §5.3 API-C-009~012）。
 * 字段与 §5.3 响应表逐字段一致。
 */
'use strict'

module.exports = {
  /** API-C-009 加入购物车（POST /cart/items）响应 data */
  addItem: {
    ok: function () {
      return {
        cartId: '1880011223344560001',
        cartItemId: '1880011223344561001',
        itemCount: 2,
        totalQuantity: 3,
        selectedQuantity: 3,
      }
    },
    errorCode: 40301,
  },

  /** API-C-010 购物车列表（GET /cart）响应 data（含失效项） */
  list: {
    ok: function () {
      return {
        cartId: '1880011223344560001',
        eventId: '1880011223344556677',
        eventTitle: '2026 星梦动漫嘉年华',
        itemCount: 2,
        totalQuantity: 3,
        selectedQuantity: 2,
        selectedAmount: 11200,
        invalidCount: 1,
        items: [
          {
            cartItemId: '1880011223344561001',
            ticketTypeId: '1880011223344558001',
            ticketTypeName: '单日普通票',
            sessionId: '1880011223344557001',
            sessionName: '11月15日',
            ticketCategory: 'NORMAL',
            unitPrice: 5600,
            priceSnapshot: 5600,
            priceChanged: false,
            quantity: 2,
            selected: true,
            status: 'VALID',
            invalidReason: null,
            availableStock: 1280,
            entryLimit: 1,
            limitPerOrder: 6,
          },
          {
            cartItemId: '1880011223344561002',
            ticketTypeId: '1880011223344558003',
            ticketTypeName: '限量早鸟票',
            sessionId: '1880011223344557001',
            sessionName: '11月15日',
            ticketCategory: 'NORMAL',
            unitPrice: 3800,
            priceSnapshot: 3800,
            priceChanged: false,
            quantity: 1,
            selected: false,
            status: 'INVALID',
            invalidReason: '该票种已停售',
            availableStock: 0,
            entryLimit: 1,
            limitPerOrder: 6,
          },
        ],
      }
    },
    empty: function () {
      return {
        cartId: null,
        eventId: '1880011223344556677',
        eventTitle: '',
        itemCount: 0,
        totalQuantity: 0,
        selectedQuantity: 0,
        selectedAmount: 0,
        invalidCount: 0,
        items: [],
      }
    },
    errorCode: 40001,
  },

  /** API-C-011 修改购物车项（PUT /cart/items/{id}），响应同 API-C-009 形状 */
  updateItem: {
    ok: function () {
      return {
        cartId: '1880011223344560001',
        cartItemId: '1880011223344561001',
        itemCount: 2,
        totalQuantity: 4,
        selectedQuantity: 3,
      }
    },
    errorCode: 41012,
  },

  /** API-C-012 删除购物车项（DELETE /cart/items/{id}）响应 data */
  removeItem: {
    ok: function () {
      return {
        cartId: '1880011223344560001',
        itemCount: 1,
        totalQuantity: 2,
        selectedQuantity: 2,
      }
    },
    errorCode: 41012,
  },
}
