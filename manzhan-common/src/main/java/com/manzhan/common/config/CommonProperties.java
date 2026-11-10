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

    /** C 端业务参数（docs/BUSINESS-RULES.md §10.1 冻结值作默认，均可被 yml 覆盖） */
    private C c = new C();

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

        private Volunteer volunteer = new Volunteer();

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

        /**
         * 志愿者档案参数（BR-VOL-002 / 004，2026-10-13 裁决）。
         */
        @Getter
        @Setter
        public static class Volunteer {

            /**
             * 老志愿者门槛 = 累计有效出勤次数（BR-VOL-002，冻结值 3）。
             *
             * <p>同时是「专属资格」自动点亮的出勤门槛（BR-VOL-004）：
             * {@code attendance_count >= eliteThreshold && violation_count == 0 && status = ACTIVE}。
             * 等级制只有两档（新 / 老），无更高档。
             */
            private int eliteThreshold = 3;
        }
    }

    /**
     * C 端业务参数默认值（前缀 {@code manzhan.c.*}）。
     *
     * <p>取值依据 {@code docs/BUSINESS-RULES.md} §10.1 的冻结参数；
     * 逐票种取值的参数（如 {@code ticket_type.limit_per_idcard}）是表字段，不放这里。
     */
    @Getter
    @Setter
    public static class C {

        private Order order = new Order();

        private Realname realname = new Realname();

        private Refund refund = new Refund();

        private Transfer transfer = new Transfer();

        private Message message = new Message();

        private Upload upload = new Upload();

        private Signup signup = new Signup();

        /** 报名参数（§10.1 第 19/20 项） */
        @Getter
        @Setter
        public static class Signup {

            /**
             * 报名「退回」后允许重新提交的次数上限（§10.1 第 19 项，冻结值 3）。
             *
             * <p>消费时点：{@code SignupSubmitService#submit} 的重提判定、
             * {@code PassService#maxResubmit}（通行证申请与报名共用同一上限口径）。
             */
            private int maxResubmit = 3;

            /**
             * 名额满后是否允许超额报名（§10.1 第 20 项，冻结值 false = 不允许）。
             *
             * <p>为 {@code false} 时名额满直接拒绝（40707），不做候补登记 ——
             * 候补队列本期不做，避免出现「报名成功但无名额」的用户预期落差。
             */
            private boolean allowOverQuota = false;
        }

        /** 订单参数（§10.1 第 1/2 项） */
        @Getter
        @Setter
        public static class Order {

            /** 支付超时（分钟），默认 15；到期关单并释放库存 */
            private int payTimeoutMinutes = 15;

            /** 单笔订单总票数上限，默认 6 */
            private int maxItems = 6;
        }

        /** 实名参数（§10.1 第 27 项） */
        @Getter
        @Setter
        public static class Realname {

            /** 单用户可绑定实名数量上限，默认 5 */
            private int maxCount = 5;
        }

        /** 退款参数（§10.1 第 9 / 15 项） */
        @Getter
        @Setter
        public static class Refund {

            /** 活动/场次开始前可申请退票的截止时长（小时），默认 24 */
            private int deadlineHours = 24;

            /**
             * 是否允许同一账号既初审又复核（§10.1 第 15 项，冻结值 false = 强制分离）。
             *
             * <p>消费时点：{@code RefundReviewService#doReview} 的复核分支。
             * 开关放在 {@code application-shared.yml}（两端共享）而不是 C 端的
             * {@code application.yml} —— 审批服务在 api-admin 进程里运行，配置只写在
             * C 端会导致管理端读不到、静默回落到代码默认值。
             */
            private boolean sameApproverAllowed = false;
        }

        /** 转让参数（§10.1 第 21/22 项） */
        @Getter
        @Setter
        public static class Transfer {

            /** 转让有效期（小时），未领取自动失效，默认 24 */
            private int expireHours = 24;

            /** 同一凭证最多转让次数，默认 1（一票一转让） */
            private int maxTimes = 1;
        }

        /** 留言参数（§10.1 第 25/26 项） */
        @Getter
        @Setter
        public static class Message {

            /** 留言频率限制窗口（秒），默认 300（5 分钟） */
            private int rateWindowSeconds = 300;

            /** 窗口内同一用户同一活动最大留言条数，默认 3 */
            private int rateLimitCount = 3;

            /** 被举报后是否自动隐藏，默认 false */
            private boolean hideOnReport = false;

            /**
             * 留言板顶部官方提示条文案（BR-MSG-005，冻结文案）。
             *
             * <p><b>为什么放配置而不是写死在代码里</b>：与 {@code rateLimitCount}
             * 同一纪律 —— 运营要改提示口径时不该重新发版。C 端留言列表
             * （API-C-031）的 {@code notice} 字段就是直接取这个值。
             */
            private String notice =
                    "留言板仅供交流，禁止发布出票、收票、换票等交易信息；如需转让门票请使用官方『领取转让』功能";
        }

        /** 上传参数（§10.1 第 34 项） */
        @Getter
        @Setter
        public static class Upload {

            /** 单文件大小上限（MB），默认 10 */
            private int maxSizeMb = 10;

            /** 单次上传文件数上限，默认 5 */
            private int maxCount = 5;
        }
    }
}
