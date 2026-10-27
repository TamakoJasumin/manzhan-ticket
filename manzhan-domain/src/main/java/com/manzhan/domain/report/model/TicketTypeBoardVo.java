package com.manzhan.domain.report.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * B0：票种表现表（PC 看板「票种表现」模块，一次返回全表）。
 *
 * <h3>为什么不是逐票种调 {@code TicketTypeStatsVo}</h3>
 * 原 {@code TT-11}（{@code ReportService#ticketTypeStats}）是**单票种**接口，
 * 内部先 {@code selectList} 该活动的全部已支付订单收成 {@code Set}，再
 * {@code selectList} 全部订单明细。表格 10 行 = 10 次全量扫，看板 60 秒轮询会打满数据库。
 * 本 VO 的数据由 3 条聚合 SQL 拼装，与行数无关。
 *
 * <h3>三组数字的口径（不要混用）</h3>
 * <ul>
 *   <li><b>库存</b>{@code totalStock / lockedStock / soldStock / availableStock}：
 *       {@code ticket_type} 上的<b>当前快照</b>，不随时间窗变化（库存没有历史）。
 *       故 {@code stockUpdatedAt} 单独给出，「近 7 天售出 30 张」与「当前剩余 5 张」
 *       不是同一时间点的事，必须让用户看得见。</li>
 *   <li><b>销售</b>{@code soldQuantity / salesAmount}：已支付订单明细，
 *       按 {@code order.pay_time} 落在窗口内归集。</li>
 *   <li><b>出票与核销</b>{@code issuedCount / voidedCount / verifiedTicketCount}：
 *       出票侧按 {@code ticket.created_at} 落在窗口内，核销侧取「这批票里至少核销过一次」
 *       （不限核销时间，保证 {@code verifiedTicketCount ≤ issuedCount}）。</li>
 * </ul>
 *
 * <p><b>{@code soldQuantity} 与 {@code issuedCount} 正常情况下应当相等</b>
 * （买几张出几张）。两者不等是<b>数据质量信号</b>，常见原因：出票失败待重试、
 * 窗口边界（下单在窗口内、出票在窗口外）。表格两列都展示，正是为了让这类差异可见 ——
 * 只给一个数就永远发现不了。
 *
 * @param list          票种行（按售出量降序）
 * @param dataUpdatedAt 数据截止时刻（= 请求区间末；未传区间时为服务端此刻）
 * @param stockUpdatedAt 库存快照的读取时刻
 * @param serverTime    服务端此刻
 */
public record TicketTypeBoardVo(List<Row> list,
                                String dataUpdatedAt,
                                String stockUpdatedAt,
                                String serverTime) {

    /**
     * 单个票种的表现行。
     *
     * <p>计数一律 {@code Integer}：本工程 {@code JacksonConfig} 把包装类型 {@code Long}
     * 全局序列化成字符串（保护雪花 ID 精度），而计数前端要拿去做数值比较与排序。
     * 同理 {@code price} 用 {@code Integer}（单位：分）—— 它需要参与「单价」列的数值展示。
     */
    public record Row(Long ticketTypeId,
                      String ticketTypeName,
                      Long sessionId,
                      String sessionName,
                      String ticketCategory,
                      Integer price,
                      Integer totalStock,
                      Integer lockedStock,
                      Integer soldStock,
                      Integer availableStock,
                      Integer soldQuantity,
                      Long salesAmount,
                      Integer issuedCount,
                      Integer voidedCount,
                      Integer refundVoidedCount,
                      Integer verifiedTicketCount,
                      BigDecimal verifyRate) {
    }
}
