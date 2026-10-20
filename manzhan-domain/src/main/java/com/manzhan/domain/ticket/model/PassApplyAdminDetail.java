package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理端「通行证申证审核」详情（申请行 + 材料元数据，V2 新增；V7 补志愿者档案与出勤）。
 *
 * <p>材料与报名同构落在 {@code signup_material}（{@code signup_record_id = applyId} 占位），
 * 此处只给元数据；预览 / 下载走既有 SIG-08 / SIG-09 签名 URL 通道。
 *
 * <p><b>★ V7 新增 {@code volunteer} / {@code attendance} 的理由</b>：
 * {@code VOLUNTEER} 是目前唯一还要人工判断「放不放行」的类型，而申证单本身
 * 没有材料（BR-VOL-006「无材料 / 表单要求」）。运营点「通过」时只看到姓名和活动，
 * 无法回答「这人到底服务过几届、是不是老志愿者」。把档案与出勤内嵌进详情，
 * 比让运营另开一个页面按姓名查要可靠 —— 后者容易查错人，也留不下判断痕迹。
 *
 * <p>两段<b>仅 {@code passType = VOLUNTEER} 时填充</b>；其余类型为 {@code null} / 空列表，
 * 前端据此不渲染这两个区块。
 *
 * <p>{@code attendance} 最多 10 条：判断「够不够资深」看的是累计次数（{@code attendanceCount}），
 * 明细只是辅助确认「出勤是真实的」，不需要全量翻页。
 */
public record PassApplyAdminDetail(
        PassApplyAdminItem apply,
        List<MaterialItem> materials,
        VolunteerBrief volunteer,
        List<AttendanceItem> attendance) {

    public record MaterialItem(
            Long id,
            String materialType,
            String materialName,
            String fileName,
            Long fileSize,
            String fileType) {
    }

    /**
     * 申请人志愿者档案摘要（只给审核需要看的字段）。
     *
     * <p>刻意不含 {@code realnameId}：管理端只展示脱敏值，实名明文走独立的二次授权通道。
     */
    public record VolunteerBrief(
            Long profileId,
            Integer attendanceCount,
            String level,
            String levelText,
            Boolean exclusiveQualified,
            String status,
            String statusText) {
    }

    /** 一条有效出勤流水（{@code volunteer_attendance} + 活动/项目名回填）。 */
    public record AttendanceItem(
            Long id,
            Long eventId,
            String eventTitle,
            String itemName,
            LocalDateTime attendedAt,
            String source,
            String sourceText) {
    }
}
