package com.manzhan.api.admin.dto.order;

/**
 * ORD-04 订单明细导出请求体（ADM-E05）。
 *
 * <p>筛选字段与 ORD-01 列表页（{@code GET /order/list}）一一对应，
 * 前端把当前列表页的查询条件原样回传即可实现「导出当前筛选结果」。
 *
 * <p>时间按契约 §5.0 传 {@code yyyy-MM-dd HH:mm:ss} 字符串，由控制器统一解析。
 *
 * @param orderNo   订单号（精确）
 * @param userId    下单用户 ID
 * @param eventId   活动 ID
 * @param status    订单状态（{@code PENDING_PAY/PAID/CLOSED/REFUND_APPLYING/REFUNDED/COMPLETED}）
 * @param payType   支付方式
 * @param startTime 下单时间起
 * @param endTime   下单时间止
 * @param minAmount 应付金额下限（分）
 * @param maxAmount 应付金额上限（分）
 * @param fileName  自定义文件名（可空 = 服务端按任务号生成）
 */
public record OrderExportRequest(String orderNo,
                                 Long userId,
                                 Long eventId,
                                 String status,
                                 String payType,
                                 String startTime,
                                 String endTime,
                                 Long minAmount,
                                 Long maxAmount,
                                 String fileName) {
}
