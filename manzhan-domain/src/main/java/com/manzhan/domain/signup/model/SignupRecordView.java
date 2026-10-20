package com.manzhan.domain.signup.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端报名记录（API-C-024 提交结果 / 025 列表元素 / 027 详情，共用同一结构）。
 *
 * <p><b>{@code auditOpinion} 只在 {@code RETURNED} / {@code REJECTED} 时非空</b>
 * （BR-SIG-007）；其余状态返回 null，前端据此决定是否展示「审核意见」区块。
 *
 * @param signupRecordId 报名记录 id
 * @param signupNo       报名单号
 * @param signupItemId   报名项目 id
 * @param itemName       项目名称
 * @param eventId        活动 id
 * @param eventTitle     活动标题
 * @param eventCoverUrl  活动封面
 * @param signupTime     报名时间
 * @param status         状态（PENDING / APPROVED / RETURNED / REJECTED）
 * @param statusText     状态中文名
 * @param auditOpinion   审核意见
 * @param auditTime      审核时间
 * @param returnCount    退回重提次数
 * @param canResubmit    是否可重新提交（RETURNED 且未超次数）
 * @param checkedIn      是否已签到
 * @param checkinTime    签到时间
 * @param realnameMask   姓名脱敏（项目要求实名时非空）
 * @param notifyStatus   订阅消息推送状态
 * @param formData       表单值（详情接口返回；库内原始 JSON 字符串，解析在 api-c 控制器层）
 * @param formSchema     报名表单字段定义原始 JSON（详情接口返回；解析在 api-c 控制器层）
 * @param materials      材料列表（详情接口返回）
 */
public record SignupRecordView(
        Long signupRecordId,
        String signupNo,
        Long signupItemId,
        String itemName,
        Long eventId,
        String eventTitle,
        String eventCoverUrl,
        LocalDateTime signupTime,
        String status,
        String statusText,
        String auditOpinion,
        LocalDateTime auditTime,
        int returnCount,
        boolean canResubmit,
        boolean checkedIn,
        LocalDateTime checkinTime,
        String realnameMask,
        String notifyStatus,
        String formData,
        String formSchema,
        List<MaterialView> materials) {

    /**
     * 报名材料（C 端展示自己的上传项，<b>不返回签名 URL</b>）。
     *
     * @param materialId   材料 id
     * @param materialType 材料类型
     * @param materialName 材料名称
     * @param fileName     原始文件名
     * @param fileSize     文件大小（字节）
     * @param fileType     文件类型
     */
    public record MaterialView(Long materialId, String materialType, String materialName,
                               String fileName, Long fileSize, String fileType) {
    }
}