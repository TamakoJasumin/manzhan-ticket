package com.manzhan.api.admin.dto.signup;

/**
 * SIG-11 报名记录导出请求体（ADM-H06）。
 *
 * <p>筛选字段与 SIG-05 列表页一一对应，保证「列表页看到的 = 导出的」。
 * 时间按契约 §5.0 传 {@code yyyy-MM-dd HH:mm:ss} 字符串，由控制器统一解析
 * （与 {@code MarketingController} 的口径一致）。
 *
 * @param itemId    报名项目 ID（可空）
 * @param eventId   活动 ID（可空）
 * @param status    报名状态（可空）
 * @param startTime 提交时间起（可空）
 * @param endTime   提交时间止（可空）
 * @param fileName  自定义文件名（可空 = 服务端按任务号生成）
 */
public record SignupExportRequest(Long itemId,
                                  Long eventId,
                                  String status,
                                  String startTime,
                                  String endTime,
                                  String fileName) {
}
