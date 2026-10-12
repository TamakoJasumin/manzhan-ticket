package com.manzhan.api.miniapp.dto.pass;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * API-C-038 通行证申请提交请求体（<b>需实名</b>）。
 *
 * <p><b>★ {@code passType} 接受 3 值</b>（V2 起含 VOLUNTEER）：{@code COSER_FREE} /
 * {@code OFFICIAL_PHOTOGRAPHER} / {@code VOLUNTEER}。其余四类（{@code STAFF} /
 * {@code EXHIBITOR} / {@code PARTNER} / {@code GUEST} / {@code PRESS}）<b>由主办方直接发放，
 * 不开放自助申请</b>（BR-PASS-005 / BR-PASS-006）。
 * 用 {@code @Pattern} 限死三值，可让越界请求在<b>参数校验层</b>就得到 40002，
 * 而不是在业务层才给 40905。
 *
 * @param eventId      活动 ID
 * @param passType     申请类型（COSER_FREE / OFFICIAL_PHOTOGRAPHER / VOLUNTEER）
 * @param realnameId   申请人实名 ID（归属当前用户）
 * @param orgName      所属机构 / 社团
 * @param contactPhone 联系电话（脱敏存储）
 * @param formData     表单值（JSON 文本；VOLUNTEER 可空）
 * @param materials    材料数组（按类型要求非空；VOLUNTEER 可空）
 */
public record PassApplyRequest(
        @NotNull(message = "缺少活动") Long eventId,
        @NotBlank(message = "请选择申请类型")
        @Pattern(regexp = "^(COSER_FREE|OFFICIAL_PHOTOGRAPHER|VOLUNTEER)$",
                message = "该通行证类型需由主办方发放，不支持自助申请")
        String passType,
        @NotNull(message = "缺少实名信息") Long realnameId,
        @Size(max = 128, message = "机构名称不得超过 128 字") String orgName,
        @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "联系电话格式不正确") String contactPhone,
        @NotBlank(message = "请完整填写申请信息") String formData,
        @Valid List<PassMaterialDto> materials) {

    /**
     * 申请材料。
     *
     * @param materialType 材料类型（PHOTO / PORTFOLIO / WORK_PROOF / ID_CARD / OTHER）
     * @param materialName 材料名称
     * @param fileUrl      文件地址
     * @param fileName     原始文件名
     * @param fileSize     文件大小（字节）
     * @param fileType     文件类型（IMAGE / PDF / DOC / OTHER）
     * @param sort         排序
     */
    public record PassMaterialDto(
            String materialType,
            String materialName,
            String fileUrl,
            String fileName,
            Long fileSize,
            String fileType,
            Integer sort) {
    }
}
