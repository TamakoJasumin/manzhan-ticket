package com.manzhan.domain.marketing.model;

/**
 * 兑换码兑换结果（API-C-107）。
 *
 * <p>{@code duplicated} 明确区分「本次真的兑换了」与「你之前已兑换过，这是原结果」——
 * 前端据此展示「兑换成功」还是「你已兑换过（券在卡包里）」，
 * 两种提示的后续动作完全不同（后者应引导去卡包而不是再输一次码）。
 *
 * @param grantId     发放记录 ID（即所得券）
 * @param couponName  券名
 * @param grantAmount 券面额（分）
 * @param duplicated  是否为重复兑换（true = 幂等返回上次结果，未重复发券）
 */
public record RedeemResultView(
        Long grantId,
        String couponName,
        Integer grantAmount,
        boolean duplicated) {
}
