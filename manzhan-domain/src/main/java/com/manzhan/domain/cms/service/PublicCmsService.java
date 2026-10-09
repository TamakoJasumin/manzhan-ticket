package com.manzhan.domain.cms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.domain.cms.entity.PublicCmsConfig;
import com.manzhan.domain.cms.mapper.PublicCmsConfigMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端内容配置只读服务（契约 API-C-114 / C-115）。
 *
 * <h3>为什么独立于 {@code admin.service.CmsService}</h3>
 * <p>不是「为拆而拆」，而是三个具体理由：
 * <ol>
 *   <li><b>扫描隔离</b>：{@code CmsService} 位于 {@code domain.admin} 包，
 *       而 C 端启动配置<b>刻意排除</b>该包（见 {@code MiniAppApplication}）。
 *       且 {@code CmsService} 构造器还依赖 {@code BannerMapper}/{@code NoticeMapper}/
 *       {@code SensitiveWordService} —— 要复用它就得把这一整串管理端依赖都拉进 C 端，
 *       等于拆掉隔离设计。本类只依赖一个只读 Mapper，扫描面最小。</li>
 *   <li><b>过滤口径不同</b>：管理端要看到<b>全部</b>配置（含 DISABLED，
 *       否则无法在列表里找回停用项重新启用）；C 端<b>只能看到启用中且已生效的</b>。
 *       同一方法无法同时满足两者。</li>
 *   <li><b>对外暴露面</b>：C 端需按<b>白名单分组</b>收口（下述），
 *       管理端无此需求（它本就该管所有分组）。</li>
 * </ol>
 *
 * <h3>★ 两条硬约束</h3>
 * <p><b>只读</b>：本类不含任何写方法。{@code cms_config} 的唯一写入方是管理端
 * （V1 建表注释明确）。C 端 JWT 与管理端 JWT 是两套隔离体系（不同主体表、不同密钥），
 * 一旦 C 端可写配置，<b>任意登录用户即可篡改协议正文与客服电话</b>。
 *
 * <p><b>分组白名单</b>：仅 {@link #C_PUBLIC_GROUPS} 内的分组可读，理由见该常量注释。
 *
 * <h3>本类的可复核性</h3>
 * <pre>
 * # C 端不得出现 admin 包引用（应恒为空）
 * grep -rn "domain\.admin" manzhan-api-c/src/main/java --include="*.java"
 * </pre>
 */
@Service
public class PublicCmsService {

    /** 分组：协议文案 */
    private static final String GROUP_AGREEMENT = "AGREEMENT";

    /** 分组：客服配置（库中真实值） */
    private static final String GROUP_CUSTOMER_SERVICE = "CUSTOMER_SERVICE";

    /** 配置状态：启用 */
    private static final String CONFIG_STATUS_ENABLED = "ENABLED";

    /**
     * C 端允许读取的配置分组（API-C-114 的分组白名单）。
     *
     * <p><b>★ 刻意用白名单而非黑名单</b>：日后新增配置分组时，默认<b>不对外</b>，
     * 必须显式加入本数组才会被 C 端读到。若反过来用黑名单，新增一个含敏感信息的
     * 分组（例如未来可能出现的结算配置、企业信息）会<b>自动、静默地对外泄露</b> ——
     * 而这类泄露不会有任何报错提示，只会在某天被外部发现。
     *
     * <p>被排除的分组及原因：
     * <ul>
     *   <li>{@code AGREEMENT} —— 协议文案走 API-C-115 专口（带版本与生效时间口径）；</li>
     *   <li>{@code AUDIT} —— 内容审核规则含敏感词表，泄露等于告知违规者如何绕过审核；</li>
     *   <li>{@code PAY} —— 支付配置可能含商户号等敏感项，C 端无任何读取需求。</li>
     * </ul>
     */
    private static final String[] C_PUBLIC_GROUPS = {"CUSTOMER_SERVICE", "PAGE", "ANNOUNCEMENT"};

    /**
     * 分组别名：{@code SERVICE} → {@code CUSTOMER_SERVICE}。
     *
     * <p>前端 {@code services/cms.js#config} 传的是 {@code 'SERVICE'}
     * （见 {@code pages/user/index.js#_loadCmsConfig}），而库中分组名是
     * {@code CUSTOMER_SERVICE}。此处做归一化而非要求前端改 ——
     * 「C 端语义分组名」与「库中分组名」解耦，运营改分组名时前端不受影响。
     */
    private static final String C_GROUP_ALIAS_SERVICE = "SERVICE";

    private final PublicCmsConfigMapper publicCmsConfigMapper;

    public PublicCmsService(PublicCmsConfigMapper publicCmsConfigMapper) {
        this.publicCmsConfigMapper = publicCmsConfigMapper;
    }

    /**
     * API-C-114：C 端可读的配置项（<b>仅 ENABLED</b>）。
     *
     * <p><b>为什么必须过滤状态</b>：若把 DISABLED 的配置也下发，用户会拿到
     * 「已停用的客服电话 / 已下线的公众号二维码」并照着拨号或扫码 ——
     * 页面不报错、但内容是错的，属<b>静默的错误对外行为</b>，
     * 比直接报错更难发现。
     *
     * <p>不在白名单的分组返回<b>空列表而非报错</b>：调用方传了陌生分组
     * 不应让接口失败（前端会走「未配置」降级），否则一个笔误就会让
     * 「我的」页整块入口失效。
     *
     * @param group 分组别名（大小写不敏感）：{@code SERVICE}（前端实际所传）/
     *              {@code CUSTOMER_SERVICE} / {@code PAGE} / {@code ANNOUNCEMENT}；
     *              为空时默认 {@code CUSTOMER_SERVICE}（C 端最常用场景）
     * @return 启用中的配置项（按 config_key 升序）；分组不允许对外时为空列表
     */
    public List<PublicCmsConfig> publicConfigs(String group) {
        String resolved = resolvePublicGroup(group);
        if (resolved == null) {
            return List.of();
        }
        return publicCmsConfigMapper.selectList(
                new LambdaQueryWrapper<PublicCmsConfig>()
                        .eq(PublicCmsConfig::getConfigGroup, resolved)
                        .eq(PublicCmsConfig::getStatus, CONFIG_STATUS_ENABLED)
                        .orderByAsc(PublicCmsConfig::getConfigKey));
    }

    /**
     * API-C-115：C 端<b>生效中</b>的协议文案。
     *
     * <p>两道过滤，都是「不能让用户看到什么」的取舍：
     * <ol>
     *   <li><b>只下发 ENABLED</b>：停用的协议（已废止版本）不应再被用户读到；</li>
     *   <li><b>过滤 {@code effective_time}</b>：<b>未来生效的版本不下发</b>。
     *       协议带版本管理，运营的常见动作是「提前录入新版并设生效时间」；
     *       若不过滤，用户会在生效日<b>之前</b>就读到尚未生效的条款 ——
     *       属合规瑕疵（用户据以判断的依据与实际生效条款不一致）。</li>
     * </ol>
     * {@code effective_time} 为 {@code NULL} 视为「立即生效」（兼容未设生效时间的历史数据）。
     *
     * @return 生效中的协议（按 config_key 升序）
     */
    public List<PublicCmsConfig> effectiveAgreements() {
        return publicCmsConfigMapper.selectList(
                new LambdaQueryWrapper<PublicCmsConfig>()
                        .eq(PublicCmsConfig::getConfigGroup, GROUP_AGREEMENT)
                        .eq(PublicCmsConfig::getStatus, CONFIG_STATUS_ENABLED)
                        .and(w -> w.isNull(PublicCmsConfig::getEffectiveTime)
                                .or().le(PublicCmsConfig::getEffectiveTime, LocalDateTime.now()))
                        .orderByAsc(PublicCmsConfig::getConfigKey));
    }

    /**
     * 分组别名归一化。
     *
     * @param group 原始分组入参（可为空）
     * @return 库中真实分组名；{@code null} 表示该分组<b>不允许</b>对外读取
     */
    private String resolvePublicGroup(String group) {
        if (group == null || group.isBlank()) {
            return GROUP_CUSTOMER_SERVICE;
        }
        String upper = group.trim().toUpperCase();
        if (C_GROUP_ALIAS_SERVICE.equals(upper)) {
            return GROUP_CUSTOMER_SERVICE;
        }
        for (String allowed : C_PUBLIC_GROUPS) {
            if (allowed.equals(upper)) {
                return allowed;
            }
        }
        return null;
    }
}
