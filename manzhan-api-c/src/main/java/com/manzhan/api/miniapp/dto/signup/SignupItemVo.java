package com.manzhan.api.miniapp.dto.signup;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * API-C-023 报名项目（免登录）。
 *
 * @param signupItemId    项目 ID
 * @param eventId         活动 ID
 * @param name            项目名称
 * @param coverUrl        封面
 * @param description     项目说明
 * @param requireRealname 是否要求实名
 * @param requireMaterial 是否要求材料
 * @param materialDesc    材料要求说明
 * @param quota           名额总数（null = 不限）
 * @param approvedCount   已通过数
 * @param remainingQuota  剩余名额（null = 不限）
 * @param signupStartTime 报名开始时间
 * @param signupEndTime   报名结束时间
 * @param status          项目状态（DRAFT / SIGNING / CLOSED）
 * @param signing         当前是否可报名（SIGNING 且在窗口内且有名额）
 * @param formSchema      报名表单字段定义（契约 §5.6：fieldKey/label/fieldType/required/
 *                        options/placeholder/maxLength/maxCount；由库内原始 JSON
 *                        解析并归一化，空/非法时为空数组）
 */
public record SignupItemVo(
        Long signupItemId,
        Long eventId,
        String name,
        String coverUrl,
        String description,
        boolean requireRealname,
        boolean requireMaterial,
        String materialDesc,
        Integer quota,
        Integer approvedCount,
        Integer remainingQuota,
        LocalDateTime signupStartTime,
        LocalDateTime signupEndTime,
        String status,
        boolean signing,
        List<Map<String, Object>> formSchema) {
}
