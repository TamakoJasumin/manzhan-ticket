package com.manzhan.domain.signup.model;

import java.time.LocalDateTime;

/**
 * 待签到队列行（SIG-13 的手签到名单，供核销员 H5 使用）。
 *
 * <p><b>为什么单独建 VO 而不复用 {@link SignupRecord}</b>：
 * <ul>
 *   <li>实体带 {@code formData}（JSON 表单全文）与 {@code createdBy/updatedBy/version/deleted}
 *       等审计字段 —— 现场签到只需要「是谁、报的哪个项、签没签」；</li>
 *   <li>本 VO 是<b>给一个无 {@code adm:signup:view} 权限的角色</b>看的
 *       （核销员只持 {@code adm:signup:checkin}），字段面必须收窄。</li>
 * </ul>
 *
 * <p><b>队列过滤条件与 {@code SignupService#manualCheckin} 的校验链严格一致</b>：
 * {@code status = APPROVED} 且 {@code checkedIn = false}。
 * 即「队列里出现的每一条，点签到都一定能成功」—— 避免核销员点了才报错。
 *
 * <p><b>{@code itemCheckinEnabled} 为何入 VO 而不用于过滤</b>：
 * {@code manualCheckin} 当前<b>不校验</b> {@code signup_item.checkin_enabled}
 * （该列只在项目增改时写入，尚未接入签到链路）。若队列按它过滤，
 * 会出现「队列里没有、但直接调签到仍能成功」的行为不一致。
 * 故只在 VO 中透出，由前端决定是否提示，过滤逻辑留待签到链路真正接入该开关后补。
 *
 * @param id               报名记录 id（调 {@code POST /records/{id}/checkin} 用）
 * @param signupNo         报名单号（现场口头核对用）
 * @param signupItemId     报名项目 id
 * @param itemName         报名项目名称（如「志愿者 · 引导组」）
 * @param eventId          活动 id
 * @param realnameMask     姓名脱敏
 * @param checkedIn        是否已签到（队列恒为 false；保留字段便于同一 VO 复用于「已签到」视图）
 * @param checkinTime      签到时间（未签到时为 null）
 * @param checkinType      签到方式：{@code SELF} 自助 / {@code ADMIN} 代签
 * @param itemCheckinEnabled 所属报名项目是否开启签到（信息性字段，见类注释）
 * @param createdAt        报名提交时间
 */
public record SignupCheckinQueueItem(
        Long id,
        String signupNo,
        Long signupItemId,
        String itemName,
        Long eventId,
        String realnameMask,
        boolean checkedIn,
        LocalDateTime checkinTime,
        String checkinType,
        boolean itemCheckinEnabled,
        LocalDateTime createdAt
) {
}
