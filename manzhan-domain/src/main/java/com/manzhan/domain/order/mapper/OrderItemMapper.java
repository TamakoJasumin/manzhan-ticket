package com.manzhan.domain.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.order.entity.OrderItem;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * OrderItem Mapper。
 *
 * <p><b>看板聚合查询（DASH-03 / DASH-04，2026-10-15 审查修复 P0-4）</b>：
 * 「已支付订单的明细」口径横跨 {@code order_item} 与 {@code order}
 * （明细在左、状态与支付时间在右），MyBatis-Plus 的 Wrapper 无法 JOIN，
 * 故此处用注解式动态 SQL 承担聚合，Service 侧只做映射与组装。
 *
 * <p>⚠️ 两个口径纪律（改这两个方法前必读）：
 * <ol>
 *   <li><b>逻辑删除</b>：实体带 {@code @TableLogic}，MP 的 Wrapper 会自动追加
 *       {@code deleted = 0}，但<b>手写 SQL 不会</b> —— 两张表都必须显式带上，
 *       否则统计会把已删数据算进去；</li>
 *   <li><b>已支付口径</b>：状态集合由调用方传入（DashboardStatsService 与
 *       OrderService 共用同一份 PAID_ORDER_STATUSES），时间过滤打在
 *       {@code o.pay_time} 上（不是明细的创建时间）。</li>
 * </ol>
 */
public interface OrderItemMapper extends BaseMapper<OrderItem> {

    /**
     * 已支付订单明细<b>按票种聚合</b>（DASH-03 TOP 票种）。
     *
     * <p>返回列：{@code ticketTypeId / ticketTypeName / quantity / totalAmount}。
     * 名称取组内 {@code MAX(ticket_type_name)} —— 同一 {@code ticket_type_id}
     * 的名称在库内唯一（event_id + session_id + name 唯一约束），
     * 故 MAX 与「取任意一条」等价。
     *
     * @param eventId       活动 id（可空 = 全部）；<b>order 与 order_item 两侧都过滤</b>，与原 Java 实现一致
     * @param paidStatuses  已支付订单状态集合
     * @param startTime     支付时间下界（含，可空）
     * @param endTime       支付时间上界（含，可空）
     */
    @Select("""
            <script>
            SELECT oi.ticket_type_id                     AS ticketTypeId,
                   MAX(oi.ticket_type_name)              AS ticketTypeName,
                   IFNULL(SUM(oi.quantity), 0)            AS quantity,
                   IFNULL(SUM(oi.total_amount), 0)        AS totalAmount
              FROM order_item oi
              JOIN `order` o ON o.id = oi.order_id AND o.deleted = 0
             WHERE oi.deleted = 0
               AND oi.ticket_type_id IS NOT NULL
               AND o.status IN
               <foreach item="st" collection="paidStatuses" open="(" separator="," close=")">#{st}</foreach>
               <if test="eventId != null">
                 AND o.event_id = #{eventId}
                 AND oi.event_id = #{eventId}
               </if>
               <if test="startTime != null"> AND o.pay_time &gt;= #{startTime}</if>
               <if test="endTime != null"> AND o.pay_time &lt;= #{endTime}</if>
             GROUP BY oi.ticket_type_id
            </script>
            """)
    List<Map<String, Object>> aggregatePaidByTicketType(@Param("eventId") Long eventId,
                                                        @Param("paidStatuses") Collection<String> paidStatuses,
                                                        @Param("startTime") LocalDateTime startTime,
                                                        @Param("endTime") LocalDateTime endTime);

    /**
     * 已支付订单明细<b>按场次 × 票种聚合</b>（DASH-04 场次分布）。
     *
     * <p>只返回<b>绑了场次</b>的明细（{@code session_id IS NOT NULL}）——
     * 通用票不计入场次柱，也不进图例总量，与原 Java 实现的过滤口径一致。
     *
     * <p>返回列：{@code sessionId / sessionName / ticketTypeId / ticketTypeName / quantity}。
     */
    @Select("""
            <script>
            SELECT oi.session_id                          AS sessionId,
                   MAX(oi.session_name)                   AS sessionName,
                   oi.ticket_type_id                      AS ticketTypeId,
                   MAX(oi.ticket_type_name)               AS ticketTypeName,
                   IFNULL(SUM(oi.quantity), 0)             AS quantity
              FROM order_item oi
              JOIN `order` o ON o.id = oi.order_id AND o.deleted = 0
             WHERE oi.deleted = 0
               AND oi.session_id IS NOT NULL
               AND oi.ticket_type_id IS NOT NULL
               AND o.status IN
               <foreach item="st" collection="paidStatuses" open="(" separator="," close=")">#{st}</foreach>
               <if test="eventId != null">
                 AND o.event_id = #{eventId}
                 AND oi.event_id = #{eventId}
               </if>
               <if test="startTime != null"> AND o.pay_time &gt;= #{startTime}</if>
               <if test="endTime != null"> AND o.pay_time &lt;= #{endTime}</if>
             GROUP BY oi.session_id, oi.ticket_type_id
            </script>
            """)
    List<Map<String, Object>> aggregatePaidBySession(@Param("eventId") Long eventId,
                                                     @Param("paidStatuses") Collection<String> paidStatuses,
                                                     @Param("startTime") LocalDateTime startTime,
                                                     @Param("endTime") LocalDateTime endTime);
}
