package com.manzhan.domain.ticket.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.ticket.entity.VerifyRevokeApply;

/**
 * VerifyRevokeApply Mapper（表 {@code verify_revoke_apply}，核销撤销申请）。
 *
 * <p><b>写入方</b>：
 * <ul>
 *   <li>INSERT —— 核销员在 H5 发起撤销申请（{@code audit_status = PENDING}）；</li>
 *   <li>UPDATE —— 超管/运营审批（APPROVED 时由 Service 同步执行撤销，REJECTED 时只改状态）。</li>
 * </ul>
 *
 * <p>与 {@link PassApplyMapper} 一样是纯 {@link BaseMapper}，无自定义 SQL ——
 * 查重（「该记录是否已有 PENDING 申请」）由 Service 用 LambdaQueryWrapper 表达，
 * 避免散落 XML。
 */
public interface VerifyRevokeApplyMapper extends BaseMapper<VerifyRevokeApply> {
}
