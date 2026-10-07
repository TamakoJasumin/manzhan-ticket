package com.manzhan.domain.event.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.event.entity.TicketType;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * TicketType Mapper（event 域只被 manzhan-api-admin 扫描，C 端按需自行声明扫描范围）。
 *
 * <p><b>★ 唯一允许写库存三列的地方</b>（{@code locked_stock} / {@code sold_stock} /
 * {@code available_stock}）：本 Mapper 的三个条件更新方法。
 * 纪律见 {@link com.manzhan.domain.event.service.StockService} 类注释 ——
 * 其他任何 service 都不得直接 {@code UPDATE} 这三列。
 *
 * <p>三个方法都是<b>条件更新</b>（{@code WHERE ... >= n}），把「判定余量是否足够」与
 * 「扣减」放进同一条 SQL 由数据库保证原子，这是超卖率为 0 的最终保障。
 * 调用方<b>必须</b>以返回的影响行数判定成败：为 0 即并发失败。
 */
public interface TicketTypeMapper extends BaseMapper<TicketType> {

    /**
     * 锁库（{@code PENDING_PAY} 占用）：{@code locked_stock += n, available_stock -= n}。
     *
     * @param ticketTypeId 票种 id
     * @param qty          锁定数量（> 0）
     * @return 影响行数；<b>0 表示 DB 余量不足或票种不存在</b>，调用方须回滚 Redis 预扣
     */
    @Update("""
            UPDATE ticket_type
               SET locked_stock = locked_stock + #{qty},
                   available_stock = available_stock - #{qty}
             WHERE id = #{ticketTypeId}
               AND deleted = 0
               AND available_stock >= #{qty}
            """)
    int lockStock(@Param("ticketTypeId") Long ticketTypeId, @Param("qty") int qty);

    /**
     * 解锁（超时关单 / 取消 / 下单回滚）：{@code locked_stock -= n, available_stock += n}。
     *
     * <p>条件 {@code locked_stock >= n} 保证<b>重复释放安全</b>：第二次调用影响行数为 0，
     * 不会把锁定量扣成负数。
     *
     * @return 影响行数；0 表示无可释放的锁定量（已释放或从未锁定）
     */
    @Update("""
            UPDATE ticket_type
               SET locked_stock = locked_stock - #{qty},
                   available_stock = available_stock + #{qty}
             WHERE id = #{ticketTypeId}
               AND deleted = 0
               AND locked_stock >= #{qty}
            """)
    int unlockStock(@Param("ticketTypeId") Long ticketTypeId, @Param("qty") int qty);

    /**
     * 售出（支付成功）：{@code locked_stock -= n, sold_stock += n}。
     *
     * <p><b>刻意不动 {@code available_stock}</b>：可售余量在锁库阶段已扣，此处只换归属列，
     * 重复扣减会把可售余量做成负数。
     *
     * @return 影响行数；0 表示锁定量异常（数据不一致，调用方须抛错而非静默继续）
     */
    @Update("""
            UPDATE ticket_type
               SET locked_stock = locked_stock - #{qty},
                   sold_stock = sold_stock + #{qty}
             WHERE id = #{ticketTypeId}
               AND deleted = 0
               AND locked_stock >= #{qty}
            """)
    int sellStock(@Param("ticketTypeId") Long ticketTypeId, @Param("qty") int qty);

    /**
     * 只读可售余量（缓存失效 / 对账时以 DB 为准，不取实体避免连带加载其他列）。
     *
     * @return 可售余量；记录不存在返回 null
     */
    @Select("SELECT available_stock FROM ticket_type WHERE id = #{ticketTypeId} AND deleted = 0")
    Integer selectAvailableStock(@Param("ticketTypeId") Long ticketTypeId);
}