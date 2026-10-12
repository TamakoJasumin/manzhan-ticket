package com.manzhan.domain.user.model;

/**
 * 实名信息的<b>明文投影</b>（USER-03 实名明文查看，契约 §5.10 API-USER-03）。
 *
 * <p><b>与 {@link RealnameMaskView} 的分工</b>：该投影只出「二次授权 + 强审计」接口
 * （{@code POST /user/{id}/realname/reveal}），字段即契约规定的响应形状；
 * 密文（{@code *_cipher}）与哈希（{@code *_hash}）永远不进任何投影。
 * 明文仅存于本次响应体内存，前端按 {@code revealExpireSeconds} 自动遮蔽。
 *
 * @param realnameId          实名记录 ID
 * @param realName            明文姓名
 * @param idType              证件类型
 * @param idCardNo            明文证件号
 * @param verifyStatus        校验状态：UNVERIFIED / VERIFIED / FAILED
 * @param revealExpireSeconds 明文可见时长（前端自动遮蔽，契约默认 60 秒）
 */
public record RealnameRevealView(
        Long realnameId,
        String realName,
        String idType,
        String idCardNo,
        String verifyStatus,
        int revealExpireSeconds) {
}
