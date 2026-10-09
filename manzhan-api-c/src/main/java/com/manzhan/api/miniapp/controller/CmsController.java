package com.manzhan.api.miniapp.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.api.miniapp.dto.cms.AgreementVo;
import com.manzhan.common.core.R;
import com.manzhan.domain.cms.entity.PublicCmsConfig;
import com.manzhan.domain.cms.service.PublicCmsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内容配置接口（契约 §6 API-C-114 / C-115，<b>免登录白名单</b>）。
 *
 * <h3>为什么整类免登录</h3>
 * <p>两条接口都服务于「我的」页的<b>静态入口</b>（联系客服 / 关注公众号 / 用户协议 / 隐私政策）。
 * 这些内容在用户<b>未登录时同样需要可读</b> —— 协议与客服方式属于合规与基础可达性要求，
 * 不能因为「没登录」就看不了。放行清单见 {@code SecurityConfig#PUBLIC_GET_PATHS}。
 *
 * <h3>为什么本类此前不存在（B2 阻塞）</h3>
 * <p>2026-10-08 起的 B2 阻塞：{@code CmsController} 只存在于管理端
 * （{@code /api/admin/cms}，11 个端点），C 端 {@code manzhan-api-c} 下
 * {@code /api/cms} 零实现。表（{@code cms_config}）在 V1 就建好了、
 * 管理端的写入能力也齐备，缺的只是「C 端读出口」，故前端长期靠
 * 「读接口失败即提示未开放」降级。本类补齐该出口。
 *
 * <h3>与「管理端功能」的边界（★ 不要在这里加管理能力）</h3>
 * <p>本类<b>只读、只暴露启用中的配置</b>。分组白名单与状态过滤都在
 * {@link PublicCmsService#publicConfigs} / {@link PublicCmsService#effectiveAgreements} 内完成，
 * 本类<b>不做业务判断</b>（与 {@code EventBrowseController} 同一范式），
 * 只负责「Query 参数 → service 调用 → 契约 VO 组装」。
 *
 * <p><b>⛔ 特别注意</b>：不要把 {@code /api/admin/cms} 下的写入端点
 * （新增 Banner / 保存公告 / 保存配置 / 审核规则）搬到这里 —— C 端 JWT 与
 * 管理端 JWT 是两套隔离体系（不同主体表、不同密钥），一旦 C 端可写配置，
 * <b>任意登录用户即可篡改协议正文与客服电话</b>。
 */
@RestController
@RequestMapping("/api/cms")
@Tag(name = "内容配置", description = "客服配置 / 页面配置 / 协议文案（免登录，只读）")
public class CmsController {

    private static final Logger log = LoggerFactory.getLogger(CmsController.class);

    /** 配置键分隔符：取最后一段作为 C 端响应字段名（{@code service.wechatCsrUrl} → {@code wechatCsrUrl}） */
    private static final String KEY_SEPARATOR = ".";

    /** 内容类型：JSON（content 需解析为结构后再下发） */
    private static final String CONTENT_TYPE_JSON = "JSON";

    /** URL 的文本前缀（用于「content 本身就是 URL」的判定） */
    private static final String URL_PREFIX = "http";

    /** 协议键末段 → 用户协议 */
    private static final String AGREEMENT_KEY_USER = "user";

    /** 协议键末段 → 隐私政策 */
    private static final String AGREEMENT_KEY_PRIVACY = "privacy";

    /** JSON content 中承载链接的字段名 */
    private static final String JSON_URL_FIELD = "url";

    private final PublicCmsService publicCmsService;
    private final ObjectMapper objectMapper;

    public CmsController(PublicCmsService publicCmsService, ObjectMapper objectMapper) {
        this.publicCmsService = publicCmsService;
        this.objectMapper = objectMapper;
    }

    /**
     * API-C-114：客服 / 关注公众号 / 页面配置。
     *
     * <p><b>响应形态是「扁平 KV」而非「按分组嵌套」</b>，依据是前端消费方式：
     * {@code pages/user/index.js#_loadCmsConfig} 直接读 {@code config.wechatCsrUrl} /
     * {@code config.servicePhone} / {@code config.officialAccountQrUrl}，
     * 即期望<b>一层</b>结构。字段名取自 {@code config_key} 的<b>末段</b>
     * （{@code service.wechatCsrUrl} → 键 {@code wechatCsrUrl}），
     * 因此运营在管理端新增一个 {@code service.xxx} 配置项后，
     * C 端<b>无需改代码</b>即可读到 {@code xxx}。
     *
     * <p>该映射规则的前提是「配置键末段即对外字段名」这一<b>约定</b>：
     * 若某配置项不希望对外，运营侧应把它放在非白名单分组（如 PAY），
     * 而不是靠「字段名看起来像内部的」来祈祷。
     *
     * @param group 分组别名；为空默认客服配置。仅 SERVICE / CUSTOMER_SERVICE /
     *              PAGE / ANNOUNCEMENT 可读，其余返回空对象
     */
    @GetMapping("/config")
    @Operation(summary = "客服 / 页面配置",
            description = "返回扁平键值对（键 = config_key 末段）；仅启用中的配置；"
                    + "group 支持 SERVICE(默认) / CUSTOMER_SERVICE / PAGE / ANNOUNCEMENT")
    public R<Map<String, Object>> config(@RequestParam(required = false) String group) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (PublicCmsConfig config : publicCmsService.publicConfigs(group)) {
            result.put(lastKeySegment(config.getConfigKey()), resolveContent(config));
        }
        return R.ok(result);
    }

    /**
     * API-C-115：用户协议 / 隐私政策。
     *
     * <p>只返回<b>生效中</b>的协议（停用版本与未来生效版本均被过滤，见
     * {@link PublicCmsService#effectiveAgreements}），避免用户读到尚未生效的条款。
     *
     * <p>{@code userAgreementUrl} / {@code privacyUrl} 由 {@link #extractUrl} 从协议项中提取：
     * JSON 型 content 取 {@code url} 字段；纯文本型 content 若本身是链接则直接采用。
     * 库中未配置对应协议、或未提供链接时该字段为 {@code null}，
     * 前端据此走「协议未开放」降级（不报错）。
     */
    @GetMapping("/agreement")
    @Operation(summary = "用户协议 / 隐私政策",
            description = "仅返回生效中的协议（含版本与生效时间）；附带 userAgreementUrl / privacyUrl")
    public R<AgreementVo> agreement() {
        List<PublicCmsConfig> items = publicCmsService.effectiveAgreements();

        String userAgreementUrl = null;
        String privacyUrl = null;
        List<AgreementVo.AgreementItem> detail = new ArrayList<>(items.size());

        for (PublicCmsConfig config : items) {
            detail.add(new AgreementVo.AgreementItem(
                    config.getConfigKey(),
                    config.getConfigName(),
                    config.getVersionNo(),
                    config.getEffectiveTime(),
                    config.getContentType(),
                    config.getContent()));

            String segment = lastKeySegment(config.getConfigKey());
            if (AGREEMENT_KEY_USER.equalsIgnoreCase(segment)) {
                userAgreementUrl = extractUrl(config);
            } else if (AGREEMENT_KEY_PRIVACY.equalsIgnoreCase(segment)) {
                privacyUrl = extractUrl(config);
            }
        }

        return R.ok(new AgreementVo(resolveAgreementVersion(items),
                userAgreementUrl, privacyUrl, detail));
    }

    // ==================== 内部工具 ====================

    /**
     * 取配置键的最后一段作为响应字段名。
     *
     * <p>无分隔符时返回原键（容错：不因运营填了不带点的键而丢字段）。
     */
    private String lastKeySegment(String configKey) {
        if (configKey == null || configKey.isBlank()) {
            return "";
        }
        int index = configKey.lastIndexOf(KEY_SEPARATOR);
        return index < 0 ? configKey : configKey.substring(index + 1);
    }

    /**
     * 归一化配置值：JSON 型 content 解析为结构，其余原样返回文本。
     *
     * <p>解析失败时<b>回落为原始字符串</b>而非抛错 —— 一条配置写坏了
     * 不应让整个「客服配置」接口 500（用户会连协议入口一起打不开）。
     * 失败会打 warn 日志，便于运营自查。
     */
    private Object resolveContent(PublicCmsConfig config) {
        String content = config.getContent();
        if (content == null || !CONTENT_TYPE_JSON.equalsIgnoreCase(config.getContentType())) {
            return content;
        }
        try {
            return objectMapper.readTree(content);
        } catch (Exception ex) {
            log.warn("[cms] 配置 {} 声明为 JSON 但解析失败，回落为原始文本：{}",
                    config.getConfigKey(), ex.getMessage());
            return content;
        }
    }

    /**
     * 从协议项中提取链接。
     *
     * <p>支持两种运营录入习惯（都不必改库结构）：
     * <ol>
     *   <li>{@code content_type = JSON} 且含 {@code url} 字段 → 取该字段；</li>
     *   <li>{@code content} 本身以 {@code http} 开头 → 直接作为链接。</li>
     * </ol>
     * 两者都不满足（如录入的是富文本正文）→ 返回 {@code null}，
     * 此时链接字段为空但 {@code agreements[].content} 仍带正文，信息不丢。
     */
    private String extractUrl(PublicCmsConfig config) {
        String content = config.getContent();
        if (content == null || content.isBlank()) {
            return null;
        }
        if (CONTENT_TYPE_JSON.equalsIgnoreCase(config.getContentType())) {
            try {
                JsonNode node = objectMapper.readTree(content);
                JsonNode url = node.get(JSON_URL_FIELD);
                return url != null && url.isTextual() ? url.asText() : null;
            } catch (Exception ex) {
                log.warn("[cms] 协议 {} 的 JSON 解析失败：{}", config.getConfigKey(), ex.getMessage());
                return null;
            }
        }
        return content.trim().toLowerCase().startsWith(URL_PREFIX) ? content.trim() : null;
    }

    /**
     * 归纳协议版本号：取生效中协议里 {@code effective_time} 最新者的非空版本号。
     *
     * <p>为什么不直接取第一条：{@code agreement.user} 与 {@code agreement.privacy}
     * 可能各自独立升版，取「最新生效的那个」比取字典序第一条更符合
     * 「用户当前需要知悉的版本」这一语义。{@code effective_time} 为 null
     * （立即生效）视为最早，即被有明确生效时间的版本覆盖。
     */
    private String resolveAgreementVersion(List<PublicCmsConfig> items) {
        String version = null;
        LocalDateTime latest = null;
        for (PublicCmsConfig config : items) {
            if (config.getVersionNo() == null || config.getVersionNo().isBlank()) {
                continue;
            }
            LocalDateTime effective = config.getEffectiveTime();
            if (version == null || (effective != null && (latest == null || effective.isAfter(latest)))) {
                version = config.getVersionNo();
                latest = effective;
            }
        }
        return version;
    }
}
