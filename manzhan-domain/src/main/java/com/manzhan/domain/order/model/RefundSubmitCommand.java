package com.manzhan.domain.order.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端退票申请命令（API-C-033）。
 *
 * @param ticketIds    申请退款的票券 id 列表（非空；必须属于该订单，支持部分退款 BR-REF-011）
 * @param reasonType   退款原因类型
 * @param reason       用户填写的原因（≤ 500）
 * @param evidenceUrls 凭证图片 URL 数组（最多 6 张）
 */
public record RefundSubmitCommand(
        List<Long> ticketIds,
        String reasonType,
        String reason,
        List<String> evidenceUrls) {

    /** 原因类型取值。 */
    public static final class ReasonType {
        /** 行程有变 */
        public static final String CHANGE_PLAN = "CHANGE_PLAN";

        /** 买错票种或场次 */
        public static final String BUY_MISTAKE = "BUY_MISTAKE";

        /** 活动变更或取消 */
        public static final String EVENT_CHANGE = "EVENT_CHANGE";

        /** 重复购买 */
        public static final String DUPLICATE = "DUPLICATE";

        /** 其他 */
        public static final String OTHER = "OTHER";

        private ReasonType() {
        }
    }

    /** 全部合法原因类型。 */
    public static final List<String> ALL_REASON_TYPES = List.of(
            ReasonType.CHANGE_PLAN, ReasonType.BUY_MISTAKE, ReasonType.EVENT_CHANGE,
            ReasonType.DUPLICATE, ReasonType.OTHER);

    /** 凭证图片数量上限（契约 API-C-033）。 */
    public static final int MAX_EVIDENCE = 6;

    /** 原因长度上限（{@code refund_apply.reason VARCHAR(500)}）。 */
    public static final int REASON_MAX_LENGTH = 500;
}