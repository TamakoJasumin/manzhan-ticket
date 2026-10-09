package com.manzhan.api.miniapp.dto.cms;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-115 用户协议 / 隐私政策响应（GET /api/cms/agreement）。
 *
 * <h3>字段口径的由来</h3>
 * <p>契约 §6 对 {@code API-C-115} <b>只登记清单、不展开字段</b>，
 * 字段口径由<b>前端消费点</b>确定（该项目已确立的口径：以消费方为准）。
 * 前端 {@code services/cms.js#agreement} 的 JSDoc 明确期望
 * <code>{ userAgreementUrl, privacyUrl, version }</code>，
 * 故本 VO 以此为主字段，并<b>额外</b>携带 {@code agreements} 明细。
 *
 * <h3>为什么要多带 agreements 数组</h3>
 * <p>库中 {@code cms_config} 的协议项存的是<b>正文</b>（{@code content}，可为富文本），
 * 而前端期望的是 <b>URL</b>。二者不是同一形态，硬塞任一形态都会丢信息：
 * <ul>
 *   <li>只给 URL → 后续若要「页内直接渲染协议」就得再加接口；</li>
 *   <li>只给正文 → 与前端已写好的消费点不符，前端要改。</li>
 * </ul>
 * 故两者都给：{@code userAgreementUrl} / {@code privacyUrl} 满足现状消费，
 * {@code agreements} 保留正文供后续渲染。URL 的提取规则见
 * {@code CmsController#extractUrl}。
 *
 * <h3>只包含「生效中」的协议</h3>
 * <p>数据来源是 {@code CmsService#effectiveAgreements} —— 已过滤
 * {@code status = ENABLED}（停用版本不下发）与 {@code effective_time <= now}
 * （<b>未来生效的版本不下发</b>）。故本响应中不会出现「尚未生效」的条款。
 *
 * @param version          协议版本号（取生效中协议里 {@code effective_time} 最新者的版本号；均未填版本则为 null）
 * @param userAgreementUrl 用户协议链接（库中未配置或未提供 URL 时为 null）
 * @param privacyUrl       隐私政策链接（同上）
 * @param agreements       生效中的协议明细（按 config_key 升序），供需要正文时渲染
 */
public record AgreementVo(
        String version,
        String userAgreementUrl,
        String privacyUrl,
        List<AgreementItem> agreements) {

    /**
     * 单条协议明细。
     *
     * @param configKey     配置键（如 {@code agreement.user} / {@code agreement.privacy}）
     * @param configName    配置中文名（如「用户协议」）
     * @param versionNo     版本号
     * @param effectiveTime 生效时间（为 null 表示「立即生效」）
     * @param contentType   内容类型：TEXT / RICH_TEXT / JSON
     * @param content       协议正文
     */
    public record AgreementItem(
            String configKey,
            String configName,
            String versionNo,
            LocalDateTime effectiveTime,
            String contentType,
            String content) {
    }
}
