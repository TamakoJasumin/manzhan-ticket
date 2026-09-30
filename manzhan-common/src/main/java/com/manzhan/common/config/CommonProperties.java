package com.manzhan.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 项目自定义配置项，统一绑定 {@code manzhan.*} 前缀。
 *
 * <p>这些参数在 docs/BUSINESS-RULES.md §10.1 中被要求「可配置」，因此不写死在代码里。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "manzhan")
public class CommonProperties {

    private Job job = new Job();

    private Admin admin = new Admin();

    private Biz biz = new Biz();

    /** 定时任务开关（见 ARCHITECTURE.md §8：本地调试时可按需关闭） */
    @Getter
    @Setter
    public static class Job {

        /** 是否启用定时任务；无任务方法时也保留该开关，便于本地调试 */
        private boolean enabled = false;
    }

    /** 管理端会话相关参数 */
    @Getter
    @Setter
    public static class Admin {

        /** 会话无操作超时（小时），默认 2 */
        private int sessionTimeoutHours = 2;

        /** 图形验证码有效期（分钟），默认 5 */
        private int captchaTtlMinutes = 5;

        /** 连续登录失败锁定阈值（次），默认 5 */
        private int loginFailLock = 5;

        /** 锁定时长（分钟），默认 15 */
        private int loginFailLockMinutes = 15;
    }

    /**
     * 已冻结的业务参数。
     *
     * <p>取值依据 {@code docs/BUSINESS-RULES.md} §10.1；本类只承载「全局开关 / 全局数值」型参数，
     * 逐行取值的参数（如 {@code ticket_type.limit_scope}）属于表字段，不放这里。
     */
    @Getter
    @Setter
    public static class Biz {

        private Event event = new Event();

        private Verify verify = new Verify();

        private Pass pass = new Pass();

        @Getter
        @Setter
        public static class Event {

            /**
             * 活动上架是否强制走内部审核（§10.1 第 29 项，已裁决）。
             *
             * <p>{@code true} 时 {@code publish} 只接受 {@code PENDING_REVIEW} 状态；
             * {@code false} 时允许从 {@code DRAFT} 免审直上（审核功能仍保留，只是不强制）。
             *
             * <p>消费时点：检查点 2（活动上下架）。
             */
            private boolean auditRequired = true;
        }

        @Getter
        @Setter
        public static class Verify {

            /**
             * 核销后允许撤销的时间窗口（分钟），{@code 0} 表示不限（§10.1 第 16 项，已裁决 720）。
             *
             * <p>注意：该窗口是<b>接口级前置校验、与角色无关</b>，超管与运营同样受限；
             * 超窗口后唯一路径是「作废 + 补发」，不是再找更高权限的人。
             *
             * <p>消费时点：检查点 4（撤销核销）。
             */
            private int revokeWindowMinutes = 720;
        }

        @Getter
        @Setter
        public static class Pass {

            /**
             * 通行证持有人是否免门票（§10.1 第 38 项，已裁决 {@code true}）。
             *
             * <p><b>范围是「全部七类持证人」</b>，不按 {@code pass.type} 细分：
             * 工作人员 / 志愿者（{@code STAFF}）、摊位摊主 / 参展商（{@code EXHIBITOR}）、
             * 合作伙伴（{@code PARTNER}）、嘉宾（{@code GUEST}）、媒体（{@code PRESS}）、
             * COSER 自由行（{@code COSER_FREE}）、官方摄影师（{@code OFFICIAL_PHOTOGRAPHER}）。
             *
             * <p>免票形态：凭<b>实体通行证</b>入场，<b>电子通行证只做「人证一致性核验」</b>，
             * 不承担入场凭证职责 —— 因此不需要 {@code pass} 承载多次入场语义。
             *
             * <p>命名说明：原名为 {@code staffExemptTicket}，因裁决将免票范围从「仅 STAFF」
             * 扩展为「全部持证人」，故更名以匹配语义。
             *
             * <p>消费时点：检查点 3 / 4（通行证核验）。
             */
            private boolean exemptTicket = true;
        }
    }
}
