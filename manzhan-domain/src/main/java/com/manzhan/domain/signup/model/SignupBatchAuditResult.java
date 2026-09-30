package com.manzhan.domain.signup.model;

import java.util.ArrayList;
import java.util.List;

/**
 * SIG-10 批量审核结果（ADM-H05）。
 *
 * <p><b>核心语义：逐条独立提交、不整批回滚。</b>即第 N 条失败（状态不对 / 名额已满 /
 * 意见缺失）不影响第 N+1 条继续执行，前端按 {@code failList} 逐条提示，
 * 业务码 {@code 41023}「批量操作部分失败，请查看明细」。
 *
 * <p>{@code successList} / {@code failList} 的元素结构与契约 TT-10 批量操作一致：
 * 成功项带 {code=0}，失败项带具体业务码与提示文案。
 */
public record SignupBatchAuditResult(int totalCount,
                                     int successCount,
                                     int failCount,
                                     List<Item> successList,
                                     List<Item> failList) {

    /** 单条审核结果。 */
    public record Item(Long id,
                       String signupNo,
                       String status,
                       boolean success,
                       int code,
                       String message) {

        /** 成功项：{@code code} 固定 0，{@code status} 为变更后状态。 */
        public static Item ok(Long id, String signupNo, String status) {
            return new Item(id, signupNo, status, true, 0, null);
        }

        /** 失败项：{@code code} 为该条的失败原因码。 */
        public static Item fail(Long id, String signupNo, int code, String message) {
            return new Item(id, signupNo, null, false, code, message);
        }
    }

    public static SignupBatchAuditResult of(List<Item> successList, List<Item> failList) {
        List<Item> success = successList == null ? new ArrayList<>() : successList;
        List<Item> fail = failList == null ? new ArrayList<>() : failList;
        return new SignupBatchAuditResult(success.size() + fail.size(),
                success.size(), fail.size(), success, fail);
    }
}
