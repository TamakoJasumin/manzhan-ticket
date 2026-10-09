package com.manzhan.api.miniapp.dto.cms;

/**
 * API-C-101 单条 Banner（GET /api/banners 的 list 元素）。
 *
 * <h3>字段口径的由来</h3>
 * <p>字段名以<b>前端消费点</b>为准（本项目已确立的口径）：
 * 前端 {@code pages/index/index.js#_normalizeBanners} 读取
 * {@code bannerId / title / imageUrl / linkType / linkValue} 五个字段。
 *
 * <h3>★ linkType / linkValue 是「转译」而非「透传」</h3>
 * <p>库中列名为 {@code jump_type} / {@code jump_value}（管理端视角的「跳转」），
 * 而契约 API-C-101 与前端消费口径用的是 {@code linkType} / {@code linkValue}。
 * 转译在 Controller 层完成 —— 让「库列名」与「契约字段名」解耦：
 * 管理端改列名 / 运营改语义时，前端契约不被动牵连。
 *
 * <h3>为什么 bannerId 是 String</h3>
 * <p>主键是雪花 ID（19 位，超出 JS 安全整数范围，{@code BaseEntity} 注释明示
 * 「序列化时须转 String」），在 VO 层直接收口为 String，而不是依赖全局
 * Jackson Long→String 配置碰巧兜住。
 *
 * @param bannerId Banner ID（雪花 ID 的字符串形态）
 * @param title    标题（后台标识 + 无障碍文案）
 * @param imageUrl 图片地址
 * @param linkType 跳转类型：EVENT / URL / PAGE / NONE（前端仅 EVENT 生成可跳转路径）
 * @param linkValue 跳转目标（活动 ID / 外链 URL / 页面路径）
 */
public record BannerVo(
        String bannerId,
        String title,
        String imageUrl,
        String linkType,
        String linkValue) {
}
