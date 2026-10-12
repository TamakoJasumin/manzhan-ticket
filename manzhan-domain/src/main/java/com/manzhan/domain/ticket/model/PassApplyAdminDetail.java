package com.manzhan.domain.ticket.model;

import java.util.List;

/**
 * 管理端「通行证申证审核」详情（申请行 + 材料元数据，V2 新增）。
 *
 * <p>材料与报名同构落在 {@code signup_material}（{@code signup_record_id = applyId} 占位），
 * 此处只给元数据；预览 / 下载走既有 SIG-08 / SIG-09 签名 URL 通道。
 */
public record PassApplyAdminDetail(
        PassApplyAdminItem apply,
        List<MaterialItem> materials) {

    public record MaterialItem(
            Long id,
            String materialType,
            String materialName,
            String fileName,
            Long fileSize,
            String fileType) {
    }
}
