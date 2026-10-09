package com.manzhan.api.miniapp.dto.cms;

import java.util.List;

/**
 * API-C-101 Banner 列表响应（GET /api/banners）。
 *
 * <h3>为什么包一层 { list: [...] } 而不是直接返回数组</h3>
 * <p>前端 {@code services/event.js#banners} resolve 后读 {@code data.list}
 * （消费点 {@code pages/index/index.js#loadBanners} 取 {@code (data && data.list) || []}），
 * 契约响应形态即为 {@code R<{ list }>}。直接返回裸数组会让前端拿到
 * {@code undefined.list}，属「字段口径对不上」的静默缺陷。
 *
 * <p>列表本身<b>只含已上线（ONLINE）</b>的 Banner（过滤在
 * {@code PublicBannerService#list} 内完成），故本响应中不会出现已下线素材。
 *
 * @param list 已上线 Banner（sort 升序）；无匹配展示位时为空数组（前端整块不渲染）
 */
public record BannerListVo(List<BannerVo> list) {

    /**
     * 便捷工厂：空列表入参归一为空数组（避免前端拿到 null.list）。
     *
     * @param items Banner 明细（可为 null）
     * @return 列表响应
     */
    public static BannerListVo of(List<BannerVo> items) {
        return new BannerListVo(items == null ? List.of() : items);
    }
}
