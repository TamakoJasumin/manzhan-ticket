package com.manzhan.domain.ticket.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 核销记录 Mapper（仅追加表）。
 */
public interface VerifyRecordMapper extends BaseMapper<VerifyRecord> {

    /**
     * 该票券已占用的<b>最大入场序号</b>（<b>含已撤销行</b>）。
     *
     * <p><b>为什么 MAX 必须含已撤销行</b>：{@code verify_record} 是仅追加的流水账，
     * 撤销只把 {@code is_revoked} 置 1、<b>不删原行</b>（BR-VER-012 审计留痕），
     * 而 {@code uk_verify_ticket_seq (ticket_id, entry_seq)} 是硬唯一键。
     * 因此入场序号一经分配就<b>永久退役、不可复用</b>。
     *
     * <p><b>为什么不能改成 {@code used_count + 1}</b>：{@code ticket.used_count}
     * 是「当前<b>有效</b>入场次数」，撤销会把它减回去；而流水里的序号不会消失。
     * 两者一旦混用，撤销后重新核销就会重算出已被占用的序号 ⇒
     * {@code DuplicateKeyException} ⇒ 接口 500。
     *
     * <p>只读单值查询，不取实体，避免连带加载其他列。
     *
     * @param ticketId 票券 ID
     * @return 最大入场序号；该票从未核销过返回 {@code 0}
     */
    @Select("SELECT COALESCE(MAX(entry_seq), 0) FROM verify_record WHERE ticket_id = #{ticketId}")
    Integer selectMaxEntrySeq(@Param("ticketId") Long ticketId);
}