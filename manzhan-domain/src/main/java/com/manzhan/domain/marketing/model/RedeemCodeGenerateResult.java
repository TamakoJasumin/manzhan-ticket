package com.manzhan.domain.marketing.model;

import java.io.Serializable;

/**
 * 兑换码批量生成结果（MKT-07）。
 *
 * @param batchNo 批次号（本次生成的唯一标识，导出与作废均按它筛选）
 * @param count   实际写入的码数量
 */
public record RedeemCodeGenerateResult(String batchNo, int count) implements Serializable {
}
