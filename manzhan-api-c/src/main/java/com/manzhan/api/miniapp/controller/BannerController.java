package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.cms.BannerListVo;
import com.manzhan.api.miniapp.dto.cms.BannerVo;
import com.manzhan.common.core.R;
import com.manzhan.domain.cms.entity.PublicBanner;
import com.manzhan.domain.cms.service.PublicBannerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 推广位接口（契约 §6 API-C-101，GET /api/banners，<b>免登录白名单</b>）。
 *
 * <h3>为什么本类此前不存在</h3>
 * <p>{@code banner} 表 V1 就建好了、管理端 {@code /api/admin/cms} 的 CRUD 也齐备，
 * 但 C 端 {@code manzhan-api-c} 下 {@code /api/banners} 零实现 ——
 * 而 API-C-101 是<b>免登录白名单</b>接口（游客首页必需），缺失的后果是：
 * 前端 {@code services/event.js#banners} 发起请求 → 后端 401 →
 * 游客被 {@code app.js} 的 {@code auth:expired} 全局出口误弹登录页。
 * 本类补齐该读出口（与 {@code CmsController} 解除 B2 完全同范式：
 * 「表是共享的、写入在管理端、缺的只是 C 端只读出口」）。
 *
 * <h3>与「管理端功能」的边界（★ 不要在这里加管理能力）</h3>
 * <p>本类<b>只读、只暴露已上线（ONLINE）的 Banner</b>。状态过滤与 sort 排序都在
 * {@link PublicBannerService#list} 内完成，本类<b>不做业务判断</b>
 * （与 {@code EventBrowseController} / {@code CmsController} 同一范式），
 * 只负责「Query 参数 → service 调用 → 契约 VO 组装」。
 * ⛔ 不要把管理端的 Banner 写入端点搬到这里 —— C 端 JWT 与管理端 JWT
 * 是两套隔离体系，一旦 C 端可写 Banner，等于「任意登录用户可改首页广告位」。
 */
@RestController
@RequestMapping("/api/banners")
@Tag(name = "推广位", description = "首页 / 活动页 Banner（免登录，只读）")
public class BannerController {

    private final PublicBannerService publicBannerService;

    public BannerController(PublicBannerService publicBannerService) {
        this.publicBannerService = publicBannerService;
    }

    /**
     * API-C-101：Banner 列表（仅 ONLINE，sort 升序）。
     *
     * <p><b>响应形态是 {@code R<{ list }>} 而非裸数组</b>：前端
     * {@code services/event.js#banners} resolve 后读 {@code data.list}。
     * {@code jumpType}/{@code jumpValue} → {@code linkType}/{@code linkValue}
     * 的字段转译见 {@link BannerVo}。
     *
     * @param position 展示位（可选）：HOME_TOP / EVENT_DETAIL / SIGNUP_TOP；
     *                 为空时返回全部展示位的已上线 Banner
     */
    @GetMapping
    @Operation(summary = "Banner 列表",
            description = "仅返回已上线（ONLINE）的 Banner，按 sort 升序；"
                    + "position 可选（HOME_TOP / EVENT_DETAIL / SIGNUP_TOP），为空返回全部")
    public R<BannerListVo> list(@RequestParam(required = false) String position) {
        List<BannerVo> list = publicBannerService.list(position).stream()
                .map(BannerController::toVo)
                .toList();
        return R.ok(BannerListVo.of(list));
    }

    // ==================== 转换 ====================

    /**
     * 实体 → 契约 VO：只下发前端消费的四个业务字段 + 主键（字符串化）。
     *
     * <p>{@code jumpType}/{@code jumpValue} 在此转译为契约字段名
     * {@code linkType}/{@code linkValue}（理由见 {@link BannerVo} 类注释）；
     * position / status / sort 等过滤排序字段<b>不外泄</b>（C 端无消费点）。
     */
    private static BannerVo toVo(PublicBanner banner) {
        return new BannerVo(
                String.valueOf(banner.getId()),
                banner.getTitle(),
                banner.getImageUrl(),
                banner.getJumpType(),
                banner.getJumpValue());
    }
}
