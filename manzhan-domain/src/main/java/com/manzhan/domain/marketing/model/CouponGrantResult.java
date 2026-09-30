package com.manzhan.domain.marketing.model;

import java.io.Serializable;

/**
 * 优惠券发放结果（MKT-04）。
 *
 * @param batchNo      批量发放批次号（定向发放时为空字符串）
 * @param grantedCount 本次实际发放张数
 * @param skippedCount 因幂等 / 超限被跳过的张数
 */
public record CouponGrantResult(String batchNo, int grantedCount, int skippedCount) implements Serializable {
}
