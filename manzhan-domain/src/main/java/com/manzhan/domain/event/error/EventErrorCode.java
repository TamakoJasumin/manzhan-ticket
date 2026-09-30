package com.manzhan.domain.event.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 活动 / 票种 / 库存错误码。
 *
 * <p>号段：{@code 4101x/4102x} 活动与票种（契约 §3.3）；{@code 403xx} 库存调整
 * （契约 API-TT-06）。HTTP 状态统一 400（业务校验类），数据不存在复用
 * {@code CommonErrorCode.NOT_FOUND(40050)}。
 */
public enum EventErrorCode implements ErrorCode {

    /** 400：未配置场次或票种，无法上架（EVT-06，BR 3.5.2） */
    PUBLISH_MISSING_PARTS(41011, "至少需要 1 个场次和 1 个票种才能上架", 400),

    /** 400：开售/停售时间非法（TT-03，BR-VAL-047） */
    SALE_TIME_INVALID(41012, "开售时间必须早于停售时间", 400),

    /** 400：价格非法（TT-03，BR-VAL-047） */
    PRICE_INVALID(41013, "价格必须大于等于 0", 400),

    /** 400：已产生票种/订单，活动不可删除（EVT-05） */
    EVENT_IN_USE(41016, "活动已产生票种或订单，仅允许下架，不可删除", 400),

    /** 400：票种名重复（TT-03/04，uk_ticket_type_name） */
    TICKET_TYPE_NAME_DUP(41017, "同活动同场次下票种名已存在", 400),

    /** 400：当前状态不允许该操作（EVT-04/06/07、TT-05） */
    STATUS_NOT_ALLOWED(41020, "当前状态不允许该操作", 400),

    /** 200：批量操作部分失败，请查看明细（TT-10 / API-SIG-10 共用；契约 §3.3 `41023`） */
    BATCH_PARTIAL_FAILED(41023, "批量操作部分失败，请查看明细", 200),

    /** 200：活动当前状态不可提交审核（EVT-12，非 DRAFT 提交 → BR 3.5.2） */
    REVIEW_STATUS_NOT_ALLOWED(41024, "活动当前状态不可提交审核", 200),

    /** 200：驳回活动必须填写原因（EVT-13，ADM-C07） */
    REVIEW_REJECT_REASON_REQUIRED(41025, "驳回活动必须填写原因", 200),

    /** 400：场次信息非法（EVT-09/10：时间、检票窗、唯一性） */
    SESSION_INVALID(41022, "场次信息非法（时间/唯一性校验未通过）", 400),

    /** 400：调整后总库存小于已售库存（TT-06，BR-STK-006） */
    STOCK_BELOW_SOLD(40303, "调整后总库存不能小于已售库存", 400),

    /** 400：调整原因必填（TT-06，ADM-D03） */
    STOCK_REASON_REQUIRED(40304, "库存调整原因必填", 400),

    /** 400：库存并发冲突（TT-06，乐观锁） */
    STOCK_CONCURRENT_CONFLICT(40305, "库存并发冲突，请刷新后重试", 400),

    /** 400：可售库存不能为负（TT-06，BR-STK-007） */
    AVAILABLE_STOCK_NEGATIVE(40306, "调整后可售库存不能为负", 400);

    private final int code;
    private final String message;
    private final int httpStatus;

    EventErrorCode(int code, String message, int httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public int httpStatus() {
        return httpStatus;
    }
}
