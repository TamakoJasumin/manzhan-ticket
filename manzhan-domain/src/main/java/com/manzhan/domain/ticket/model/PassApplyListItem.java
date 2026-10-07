package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端通行证申请列表项（API-C-039 {@code list[]} 元素）。
 *
 * <p><b>{@code canResubmit}</b>：仅 {@code RETURNED} 且 {@code returnCount < 3} 时为 true
 * （§10.1 第 19 项 {@code signup.max_resubmit = 3}）。
 *
 * @param passApplyId     申请单 id
 * @param applyNo         申请单号
 * @param passType        申请类型（<b>仅两值</b>：COSER_FREE / OFFICIAL_PHOTOGRAPHER）
 * @param passTypeName    类型中文名
 * @param eventId         活动 id
 * @param eventTitle      活动标题
 * @param auditStatus     审核状态（四值）
 * @param auditStatusText 审核状态中文名
 * @param auditOpinion    审核意见（退回 / 未通过时非空）
 * @param returnCount     退回重提次数
 * @param canResubmit     是否可重新提交
 * @param passId          审核通过后生成的通行证 id
 * @param auditTime       审核时间
 * @param submitTime      提交时间
 * @param materials       附件材料（缩略信息，不含签名 URL）
 */
public record PassApplyListItem(
        Long passApplyId,
        String applyNo,
        String passType,
        String passTypeName,
        Long eventId,
        String eventTitle,
        String auditStatus,
        String auditStatusText,
        String auditOpinion,
        int returnCount,
        boolean canResubmit,
        Long passId,
        LocalDateTime auditTime,
        LocalDateTime submitTime,
        List<PassMaterialItem> materials) {

    /**
     * 附件材料缩略项。
     *
     * <p><b>只给文件名与类型，不给 URL</b>：C 端展示自己刚提交的材料名即可，
     * 不需要也不应该拿到可下载链接。
     *
     * @param materialType 材料类型（PHOTO / PORTFOLIO / WORK_PROOF / ID_CARD / OTHER）
     * @param materialName 材料名称
     * @param fileName     原始文件名
     * @param fileType     文件类型（IMAGE / PDF / DOC / OTHER）
     */
    public record PassMaterialItem(String materialType, String materialName,
                                   String fileName, String fileType) {
    }
}