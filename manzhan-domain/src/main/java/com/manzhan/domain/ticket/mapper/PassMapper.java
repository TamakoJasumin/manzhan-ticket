package com.manzhan.domain.ticket.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.ticket.entity.Pass;

/**
 * Pass Mapper（表 {@code pass}，电子通行证）。
 *
 * <p>写入方：C 端查询（{@code PassService}）；<b>凭证行的创建方是管理端审核通过时</b>
 * （{@code pass_apply.audit_status → APPROVED} 后由主办方发放），C 端不直接 INSERT {@code pass}。
 */
public interface PassMapper extends BaseMapper<Pass> {
}