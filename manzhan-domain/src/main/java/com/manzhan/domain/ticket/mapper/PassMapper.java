package com.manzhan.domain.ticket.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.ticket.entity.Pass;

/**
 * Pass Mapper（表 {@code pass}，电子通行证）。
 *
 * <p>写入方：C 端查询（{@code PassService}）；<b>凭证行的创建方是管理端审核通过时</b>
 * （{@code pass_apply.audit_status → APPROVED} 后由主办方发放），C 端不直接 INSERT {@code pass}。
 */
public interface PassMapper extends BaseMapper<Pass> {

    /**
     * 按通行证编号（{@code pass_no}，全局唯一）查凭证。
     *
     * <p><b>为什么收进 Mapper 而不是各调用点自己拼 Wrapper</b>：
     * {@code pass_no} 是二维码签名串 payload 里的 {@code t} 字段（{@code QrTokenService#signPass}），
     * 即<b>核销台唯一的查键</b>。把它固化成一个方法后，
     * 「按编号取通行证」只有一处实现 —— 后续若要加 {@code deleted = 0} 过滤、
     * 改成走唯一索引提示、或加缓存，都只需改这一处，不会漏改某个调用点。
     *
     * @param passNo 通行证编号；空白直接返回 {@code null}（不查库）
     * @return 凭证行；不存在返回 {@code null}
     */
    default Pass selectByPassNo(String passNo) {
        if (passNo == null || passNo.isBlank()) {
            return null;
        }
        return selectOne(new LambdaQueryWrapper<Pass>().eq(Pass::getPassNo, passNo));
    }
}