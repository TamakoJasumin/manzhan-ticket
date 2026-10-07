package com.manzhan.domain.signup.model;

import java.time.LocalDateTime;

/**
 * C 端报名项目项（API-C-023 {@code list[]} 元素）。
 *
 * <p>免登录接口，故<b>只返回公示信息</b>：不含 {@code form_schema} 之外的内部字段，
 * {@code requireMaterial} 也不外泄具体材料要求（那属于项目配置细节）。
 *
 * @param signupItemId    报名项目 id
 * @param eventId         活动 id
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
 * @param sort            展示顺序
 */
public record SignupItemView(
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
        Integer sort) {
}