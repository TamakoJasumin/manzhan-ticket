package com.manzhan.domain.signup.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.signup.entity.SignupItem;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * SignupItem Mapper。
 */
public interface SignupItemMapper extends BaseMapper<SignupItem> {

    /**
     * 审核通过：名额<b>条件自增</b>（BR-SIG-003 {@code approved_count < quota}）。
     *
     * <p>★ 2026-10-15（审查修复 P1-2）：名额判定与自增必须在同一条 SQL 内，
     * 「先查后改 + 不检查返回值」在并发审核下会超发 ——
     * 名额剩 1、两名审核员同时通过时，两边都读到 {@code approved_count = quota - 1}，
     * 都自增成功，实际通过数超配额。
     *
     * <p>{@code WHERE approved_count < quota} 由 DB 保证「不超发」，
     * 返回 0 即代表名额已满（或并发抢占失败），调用方按业务错误处理。
     *
     * <p>⚠️ 本方法为手写 SQL，<b>不参与 @Version 乐观锁</b>（也不应参与：
     * 这里的并发控制由 WHERE 条件承担）；同时须显式带 {@code deleted = 0}。
     *
     * @param id 报名项 id
     * @return 1 = 自增成功；0 = 名额已满
     */
    @Update("""
            UPDATE signup_item
               SET approved_count = approved_count + 1,
                   updated_at = NOW()
             WHERE id = #{id}
               AND deleted = 0
               AND (quota IS NULL OR approved_count < quota)
            """)
    int increaseApprovedCount(@Param("id") Long id);

    /**
     * 清空联动发证配置（{@code grant_pass_type = NULL}，BR-PASS-012 / V7）。
     *
     * <p><b>为什么需要单独一条 SQL</b>：MyBatis-Plus 的 {@code updateById} 默认
     * <b>忽略 null 字段</b>。运营把「审核通过后发放」从某个类型改回「不发」时，
     * {@code setGrantPassType(null)} 不会落库 —— 表现为「选了不发、保存后还是原值」。
     * 这里用写死的 SET 绕过该策略，且<b>只影响本列</b>；
     * 不给实体加 {@code updateStrategy = ALWAYS}，因为那会让所有 updateById
     * 都顺带把该列刷成 NULL（例如只改状态的场景会误清配置）。
     *
     * <p>⚠️ 与 {@link #increaseApprovedCount} 同口径：手写 SQL、不参与 @Version 乐观锁、
     * 显式带 {@code deleted = 0}。
     *
     * @param id 报名项 id
     * @return 影响行数（0 = 记录不存在或已删除）
     */
    @Update("""
            UPDATE signup_item
               SET grant_pass_type = NULL,
                   updated_at = NOW()
             WHERE id = #{id}
               AND deleted = 0
            """)
    int clearGrantPassType(@Param("id") Long id);
}
