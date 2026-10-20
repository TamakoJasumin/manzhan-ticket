package com.manzhan.api.miniapp.dto.signup;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * API-C-024 提交结果 / 025 列表项 / 027 详情（契约三处字段一致）。
 *
 * @param signupRecordId 报名记录 ID
 * @param signupNo       报名单号
 * @param signupItemId   报名项目 ID
 * @param itemName       项目名称
 * @param eventId        活动 ID
 * @param eventTitle     活动标题
 * @param eventCoverUrl  活动封面
 * @param signupTime     报名时间
 * @param status         状态（PENDING / APPROVED / RETURNED / REJECTED）
 * @param statusText     状态中文名
 * @param auditOpinion   审核意见（退回 / 未通过时非空）
 * @param auditTime      审核时间
 * @param returnCount    退回重提次数
 * @param canResubmit    是否可重新提交（RETURNED 且未超次数）
 * @param checkedIn      是否已签到
 * @param checkinTime    签到时间
 * @param realnameMask   姓名脱敏
 * @param notifyStatus   订阅消息推送状态
 * @param formData       表单值（仅详情返回；库内 JSON 字符串解析后的对象，
 *                       键与 {@code formSchema.fieldKey} 对应）
 * @param formSchema     报名表单字段定义（仅详情返回；用于按 label 展示动态字段）
 * @param materials      材料列表（仅详情返回）
 */
public record SignupRecordVo(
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
        Map<String, Object> formData,
        List<Map<String, Object>> formSchema,
        List<MaterialVo> materials) {

    /**
     * 报名材料（<b>只含文件名与类型，不含可下载链接</b>）。
     *
     * @param materialId   材料 ID
     * @param materialType 材料类型
     * @param materialName 材料名称
     * @param fileName     原始文件名
     * @param fileSize     文件大小（字节）
     * @param fileType     文件类型
     */
    public record MaterialVo(
            Long materialId,
            String materialType,
            String materialName,
            String fileName,
            Long fileSize,
            String fileType) {
    }
}
