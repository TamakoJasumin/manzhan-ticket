package com.manzhan.domain.ticket.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.ticket.entity.PassApply;

/**
 * PassApply Mapper（表 {@code pass_apply}，通行证申请与资质审核）。
 *
 * <p><b>写入方</b>：C 端 {@code PassService#submitApply} 仅 INSERT（{@code audit_status = PENDING}）；
 * 审核流转（APPROVED / RETURNED / REJECTED）由管理端 {@code SignupService} 同级审核服务负责。
 */
public interface PassApplyMapper extends BaseMapper<PassApply> {
}