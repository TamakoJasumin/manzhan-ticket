package com.manzhan.domain.ticket.model;

import java.util.List;

/**
 * C 端通行证申请命令（API-C-038）。
 *
 * <p><b>★ {@code passType} 只接受 2 值</b>（{@code COSER_FREE} / {@code OFFICIAL_PHOTOGRAPHER}）：
 * 其余 5 类由主办方直接发放，<b>不产生 pass_apply 记录</b>（BR-PASS-005 / BR-PASS-006）。
 * 校验由 {@code PassService#submitApply} 强制，非法值抛 40901；
 * 传 {@code STAFF} 等五类之一时抛 40905（更具体的提示）。
 *
 * @param eventId        活动 id
 * @param passType       申请类型（<b>仅两值</b>）
 * @param realnameId     申请人实名 id（归属当前用户且已实名）
 * @param orgName        所属机构 / 社团
 * @param contactPhone   联系电话（明文入参，服务端脱敏存储）
 * @param formData       表单值（JSON 文本；按类型要求：COSER 需 cos 照 / 角色名 / 社交主页，
 *                       摄影师需作品集链接 / 设备清单）
 * @param materials      材料数组（{@code COSER_FREE} 与 {@code OFFICIAL_PHOTOGRAPHER} 必填）
 */
public record PassApplyCommand(
        Long eventId,
        String passType,
        Long realnameId,
        String orgName,
        String contactPhone,
        String formData,
        List<PassMaterialCommand> materials) {

    /**
     * 材料上传项。
     *
     * @param materialType 材料类型（PHOTO / PORTFOLIO / WORK_PROOF / ID_CARD / OTHER）
     * @param materialName 材料名称
     * @param fileUrl      文件地址（objectKey 或完整 URL）
     * @param fileName     原始文件名
     * @param fileSize     文件大小（字节）
     * @param fileType     文件类型（IMAGE / PDF / DOC / OTHER）
     * @param sort         排序
     */
    public record PassMaterialCommand(String materialType,
                                      String materialName,
                                      String fileUrl,
                                      String fileName,
                                      Long fileSize,
                                      String fileType,
                                      Integer sort) {
    }
}