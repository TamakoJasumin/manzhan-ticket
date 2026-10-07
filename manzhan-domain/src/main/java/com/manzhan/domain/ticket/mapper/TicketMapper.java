package com.manzhan.domain.ticket.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * Ticket Mapper。
 *
 * <p><b>附两个转让相关的条件更新</b>：转让状态流转必须用条件更新（而非
 * 「先查后写」）才能在并发下守住终态 —— 取消 / 超时与领取可能同时发生，
 * 谁先执行条件更新谁成功，另一方拿到 0 行并据此判定为「已被对方处理」。
 */
public interface TicketMapper extends BaseMapper<Ticket> {

    /**
     * 置为转让中并累加转让次数（{@code UNUSED → TRANSFERRING}）。
     *
     * <p>条件 {@code status = 'UNUSED'} 保证「同一票券同时只允许 1 条 PENDING 转让单」
     * （BR-MSG-010 ⑧）：并发发起时只有第一个影响行数为 1。
     *
     * @param ticketId     票券 id
     * @param transferCount 累加后的转让次数（调用方传 {@code 旧值 + 1}）
     * @param transferId   转让单 id（写入 {@code ticket.transfer_id}）
     * @return 影响行数；0 表示票券已被发起过转让或状态已变
     */
    @Update("""
            UPDATE ticket
               SET status = 'TRANSFERRING',
                   transfer_id = #{transferId},
                   transfer_count = #{transferCount}
             WHERE id = #{ticketId}
               AND deleted = 0
               AND status = 'UNUSED'
            """)
    int markTransferring(@Param("ticketId") Long ticketId,
                         @Param("transferCount") int transferCount,
                         @Param("transferId") Long transferId);

    /**
     * 转让取消 / 超时：{@code TRANSFERRING → UNUSED}，二维码解冻。
     *
     * <p>条件 {@code status = 'TRANSFERRING'} 是<b>终态保护</b>：
     * 若票券已被领取（{@code TRANSFERRED}），本更新影响 0 行，
     * 从而不会出现「已领取的票被取消流程退回 UNUSED，导致同一时刻两个有效码」。
     *
     * @param operatorId 操作人（可为 null，系统任务触发）
     * @return 影响行数；0 表示已被领取或状态已变
     */
    @Update("""
            UPDATE ticket
               SET status = 'UNUSED',
                   transfer_id = NULL,
                   updated_by = #{operatorId}
             WHERE id = #{ticketId}
               AND deleted = 0
               AND status = 'TRANSFERRING'
            """)
    int cancelTransferring(@Param("ticketId") Long ticketId,
                           @Param("operatorId") Long operatorId);
}