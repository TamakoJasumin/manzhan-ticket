package com.manzhan.domain.cms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.domain.cms.entity.PublicBanner;
import com.manzhan.domain.cms.mapper.PublicBannerMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * C 端推广位只读服务（契约 API-C-101，GET /api/banners，免登录白名单）。
 *
 * <h3>为什么独立于管理端 {@code domain.admin} 下的 Banner 写入链路</h3>
 * <p>与 {@link PublicCmsService} 对 {@code cms_config} 的处理完全同范式（三个理由同样成立）：
 * <ol>
 *   <li><b>扫描隔离</b>：管理端实体 / Mapper 位于 {@code domain.admin} 包，
 *       而 C 端启动配置<b>刻意排除</b>该包（见 {@code MiniAppApplication}），
 *       复用即拆掉隔离设计。本类只依赖一个只读 Mapper，扫描面最小。</li>
 *   <li><b>过滤口径不同</b>：管理端要看到<b>全部</b> Banner（含 OFFLINE，
 *       否则无法在列表里找回下线项重新上线）；C 端<b>只能看到已上线（ONLINE）的</b>。</li>
 *   <li><b>对外暴露面</b>：C 端只下发「展示必需」的四个业务字段
 *       （title / imageUrl / jumpType / jumpValue），管理端内部字段
 *       （eventId 统计冗余、生效窗口）不外泄。</li>
 * </ol>
 *
 * <h3>★ 硬约束：只读</h3>
 * <p>本类不含任何写方法。{@code banner} 表的唯一写入方是管理端
 * （CMS-01 ~ CMS-05），C 端 JWT 与管理端 JWT 是两套隔离体系，
 * 一旦 C 端可写 Banner，等于「任意登录用户可改首页广告位」。
 *
 * <p>本类的可复核性（应恒为空）：
 * <pre>
 * grep -rn "domain\.admin" manzhan-api-c/src/main/java --include="*.java"
 * </pre>
 */
@Service
public class PublicBannerService {

    private final PublicBannerMapper publicBannerMapper;

    public PublicBannerService(PublicBannerMapper publicBannerMapper) {
        this.publicBannerMapper = publicBannerMapper;
    }

    /**
     * API-C-101：C 端可见的 Banner 列表（<b>仅 ONLINE</b>，sort 升序）。
     *
     * <p><b>为什么必须过滤状态</b>：若把 OFFLINE 的 Banner 也下发，用户会看到
     * 运营已主动下线的推广位（可能是过期活动 / 错误素材）—— 页面不报错、
     * 但内容是错的，属<b>静默的错误对外行为</b>，比直接报错更难发现。
     *
     * <p><b>为什么按 sort 升序</b>：{@code sort} 是运营在管理端维护的轮播顺序
     * （CMS-03），运营视角的「第 1 张」就是数值最小的那条，直接透传其排序意图。
     *
     * @param position 展示位（{@code HOME_TOP} / {@code EVENT_DETAIL} /
     *                 {@code SIGNUP_TOP}）；为空时返回全部展示位的已上线 Banner。
     *                 传陌生展示位返回<b>空列表而非报错</b>：前端据此走
     *                 「无 Banner 整块不渲染」降级，一个笔误不应让接口 500
     * @return 已上线的 Banner（sort 升序）；无匹配时为空列表
     */
    public List<PublicBanner> list(String position) {
        LambdaQueryWrapper<PublicBanner> wrapper = new LambdaQueryWrapper<PublicBanner>()
                .eq(PublicBanner::getStatus, PublicBanner.STATUS_ONLINE)
                .orderByAsc(PublicBanner::getSort);
        if (position != null && !position.isBlank()) {
            wrapper.eq(PublicBanner::getPosition, position.trim());
        }
        return publicBannerMapper.selectList(wrapper);
    }
}
