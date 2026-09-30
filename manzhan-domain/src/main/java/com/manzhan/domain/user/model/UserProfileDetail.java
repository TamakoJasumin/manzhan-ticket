package com.manzhan.domain.user.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * USER-02 用户详情概览（ADM-J02）。
 *
 * <p><b>敏感约定</b>（契约 §2.8）：本结构<b>不含任何密文字段</b> ——
 * 手机号只给 {@code phoneMask}，实名只给 {@link RealnameMaskView} 里的 mask 字段；
 * 明文查看必须走 {@code POST /user/{id}/realname/reveal}（二次授权 + 强审计）。
 *
 * @param id           user.id
 * @param userNo       用户展示 ID
 * @param nickname     昵称
 * @param avatarUrl    头像
 * @param phoneMask    手机号脱敏
 * @param status       用户状态：NORMAL / BANNED / CANCELLED
 * @param banReason    封禁原因
 * @param banUntil     封禁到期时间，NULL = 永久
 * @param createdAt    注册时间
 * @param realnames    该用户的实名列表（脱敏投影）
 * @param stats        订单 / 票券 / 报名统计
 */
public record UserProfileDetail(
        Long id,
        String userNo,
        String nickname,
        String avatarUrl,
        String phoneMask,
        String status,
        String banReason,
        LocalDateTime banUntil,
        LocalDateTime createdAt,
        List<RealnameMaskView> realnames,
        UserStatsView stats) {
}
