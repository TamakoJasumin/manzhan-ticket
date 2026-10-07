/**
 * 文件上传服务（契约 §5.12 L 组：API-C-043）。
 *
 * 说明：
 * - 上传走 `wx.uploadFile`（multipart/form-data），**不经过 utils/request.js 的
 *   wx.request 封装**，但鉴权头 / 幂等键 / R<T> 解析口径与其保持一致；
 * - 幂等（T02-05）：作用域按 `filePath` 派生（`file:<filePath>`）——同一文件的
 *   重传复用同一 X-Idempotency-Key（后端按 sha256 去重），上传成功后释放；
 * - 规格约束（BR-SIG-005）：单文件 ≤ 10MB、格式 jpg/jpeg/png/pdf、数量 ≤ 5。
 *
 * 纪律：URL 字面量只允许出现在 services/ 下；mock 优先（useMock）。
 */
'use strict'

const env = require('../config/env')
const request = require('../utils/request')
const idgen = require('../utils/idgen')
const mock = require('./mock')
const codes = require('../constants/codes')
const { API_BASE_URL } = require('../utils/config')

/** 上传契约路径（services 内唯一出现处） */
var UPLOAD_PATH = '/api/files/upload'

/**
 * 从本地文件路径派生幂等作用域。
 *
 * @param {string} filePath 本地文件路径（wx.chooseMedia / wx.chooseMessageFile 取得）
 * @returns {string} 作用域（如 'file:wxfile://tmp/photo.jpg'）
 */
function fileScope(filePath) {
  return 'file:' + (filePath || '')
}

/**
 * 从扩展名推断 fileType（契约：IMAGE / PDF / DOC / OTHER）。
 *
 * @param {string} fileName 文件名
 * @returns {string} fileType
 */
function guessFileType(fileName) {
  const lower = (fileName || '').toLowerCase()
  if (/\.(jpg|jpeg|png)$/.test(lower)) return 'IMAGE'
  if (/\.pdf$/.test(lower)) return 'PDF'
  if (/\.(doc|docx)$/.test(lower)) return 'DOC'
  return 'OTHER'
}

/**
 * 文件上传（API-C-043，POST /files/upload，multipart/form-data）。
 *
 * @param {string} filePath 本地文件路径
 * @param {object} [options] 附加表单字段
 * @param {string} [options.bizType] SIGNUP / PASS_APPLY / AVATAR / MESSAGE
 * @param {string} [options.materialType] 材料类型（bizType = SIGNUP 时）
 * @returns {Promise<object>} { fileUrl, fileName, fileSize, fileType, contentType, sha256 }
 */
function upload(filePath, options) {
  const opts = options || {}

  if (env.useMock) {
    return mock.resolve('file.upload', env.mockScene, { filePath: filePath, bizType: opts.bizType })
  }

  const scope = fileScope(filePath)
  const idemKey = idgen.idemKey(scope)

  return new Promise(function (resolve, reject) {
    wx.uploadFile({
      url: API_BASE_URL + UPLOAD_PATH,
      filePath: filePath,
      name: 'file',
      formData: {
        bizType: opts.bizType || 'SIGNUP',
        materialType: opts.materialType || '',
      },
      header: {
        // 与 utils/request.js 同口径：鉴权 + 幂等键（同一文件重传复用）
        Authorization: 'Bearer ' + request.getAccessToken(),
        'X-Idempotency-Key': idemKey,
      },
      success(res) {
        let body = {}
        try {
          body = JSON.parse(res.data || '{}')
        } catch (error) {
          // 网关/代理返回非 JSON（HTML 错误页等）：按响应格式异常处理（与 request.js 口径一致）
          idgen.releaseIdemKey(scope)
          reject(
            new request.ApiError(
              codes.CODE_RESPONSE_FORMAT,
              codes.messageOf(codes.CODE_RESPONSE_FORMAT, ''),
              '',
              res.statusCode
            )
          )
          return
        }
        const code = typeof body.code === 'number' ? body.code : codes.CODE_RESPONSE_FORMAT
        if (res.statusCode === 200 && code === 0) {
          idgen.releaseIdemKey(scope) // 上传成功 → 释放，同一路径再次选择文件将生成新 key
          resolve(body.data)
          return
        }
        // 明确失败（非网络类）→ 释放；网络类失败由下方 fail 分支承担（不释放，供重传复用）
        idgen.releaseIdemKey(scope)
        reject(
          new request.ApiError(
            code,
            body.message || '文件上传失败，请重试',
            body.traceId || '',
            res.statusCode
          )
        )
      },
      fail() {
        // 网络类失败：不释放 key，重传时仍复用同一幂等键
        reject(
          new request.ApiError(
            codes.CODE_NETWORK_ERROR,
            codes.messageOf(codes.CODE_NETWORK_ERROR, ''),
            ''
          )
        )
      },
    })
  })
}

module.exports = {
  upload,
  guessFileType,
}
