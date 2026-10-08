package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.entity.Banner;
import com.manzhan.domain.admin.entity.CmsConfig;
import com.manzhan.domain.admin.mapper.BannerMapper;
import com.manzhan.domain.admin.mapper.CmsConfigMapper;
import com.manzhan.domain.admin.model.AuditRulesVo;
import com.manzhan.domain.message.entity.Notice;
import com.manzhan.domain.message.mapper.NoticeMapper;
import com.manzhan.domain.message.service.SensitiveWordService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 内容与配置领域服务（CMS-01 ~ CMS-11，ADM-C06 / ADM-L01 ~ L04）。
 *
 * <p><b>合并说明</b>：本类由原 {@code CmsConfigService}（P0，CMS-10/11 协议文案）
 * 与 {@code CmsContentService}（P1，CMS-01~09 Banner / 公告 / 通用配置）合并而来。
 * 合并后本类同时管 Banner / 公告 / 配置 / 协议文案，故改名 {@code CmsService}
 * （再叫 CmsConfigService 名不副实）。<b>方法体逐行照搬，未改任何业务逻辑 /
 * 参数 / 错误码</b>。
 *
 * <p><b>★ 必须保留的防护：AGREEMENT 分组隔离</b>
 * 协议文案（{@code config_group = AGREEMENT}）带版本管理 —— {@link #saveAgreement}
 * 要求 {@code version_no} 必填并刷新 {@code effective_time}。
 * 而通用配置的 {@link #saveConfig}（CMS-09）是普通 upsert、不带版本号。
 * 为防止「绕过版本号直接改协议正文」，{@link #saveConfig} 对 AGREEMENT 分组
 * <b>显式拒绝</b>（入参命中与库中已有记录命中两种情形各拦一次），
 * {@link #configsByGroup} 在未指定分组时也排除 AGREEMENT。
 * 这是刻意的安全设计，重构时不要删。
 *
 * <p><b>错误码</b>：契约 §6.1 给 CMS-02 标 40002、CMS-03/04/05/09 标 40050，
 * 与 {@link CommonErrorCode#PARAM_ERROR} / {@link CommonErrorCode#NOT_FOUND} 一一对应，
 * 故不新造错误码。
 */
@Service
public class CmsService {

    private static final Logger log = LoggerFactory.getLogger(CmsService.class);

    /** 协议文案分组：带版本管理，只能经 {@link #saveAgreement} 维护 */
    private static final String GROUP_AGREEMENT = "AGREEMENT";

    /** cms_config.status 启用取值（与 schema.sql 一致） */
    private static final String CONFIG_STATUS_ENABLED = "ENABLED";

    /** 未指定分组时的默认分组（客服配置是 CMS-09 的主要场景） */
    private static final String GROUP_CUSTOMER_SERVICE = "CUSTOMER_SERVICE";

    /** CMS-12 审核规则分组：由专属接口维护，不混入 CMS-08 通用配置列表 */
    private static final String GROUP_AUDIT = "AUDIT";

    /** CMS-12 审核规则单行配置键 */
    private static final String AUDIT_RULES_KEY = "audit.rules";

    /** CMS-12 审核规则配置名称 */
    private static final String AUDIT_RULES_NAME = "内容审核规则";

    /** 内容类型：JSON */
    private static final String CONTENT_TYPE_JSON = "JSON";

    /** 命中动作取值（与 message.intercept_type 同名） */
    private static final String ACTION_NONE = "NONE";
    private static final String ACTION_REJECT = "REJECT";
    private static final String ACTION_REVIEW = "REVIEW";
    private static final String ACTION_REPLACE = "REPLACE";

    /** 合法命中动作集合 */
    private static final Set<String> VALID_ACTIONS =
            Set.of(ACTION_NONE, ACTION_REJECT, ACTION_REVIEW, ACTION_REPLACE);

    /** REPLACE 动作默认替换符 */
    private static final String DEFAULT_REPLACEMENT = "***";

    /** 审核规则默认备注 */
    private static final String DEFAULT_AUDIT_REMARK = "内容审核规则（命中动作与 message.intercept_type 对齐）";

    private final BannerMapper bannerMapper;
    private final NoticeMapper noticeMapper;
    private final CmsConfigMapper cmsConfigMapper;
    private final SensitiveWordService sensitiveWordService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public CmsService(BannerMapper bannerMapper,
                      NoticeMapper noticeMapper,
                      CmsConfigMapper cmsConfigMapper,
                      SensitiveWordService sensitiveWordService) {
        this.bannerMapper = bannerMapper;
        this.noticeMapper = noticeMapper;
        this.cmsConfigMapper = cmsConfigMapper;
        this.sensitiveWordService = sensitiveWordService;
    }

    // ==================== Banner（CMS-01 ~ CMS-05） ====================

    /** CMS-01：Banner 列表（keyword 匹配标题）。 */
    public Page<Banner> pageBanners(String keyword, String position, String status, PageQuery query) {
        LambdaQueryWrapper<Banner> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Banner::getTitle, keyword);
        }
        if (position != null && !position.isBlank()) {
            wrapper.eq(Banner::getPosition, position);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Banner::getStatus, status);
        }
        wrapper.orderByAsc(Banner::getSort).orderByDesc(Banner::getId);
        return bannerMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /** 按 id 取 Banner，不存在抛 40050。 */
    public Banner requireBanner(Long id) {
        Banner banner = bannerMapper.selectById(id);
        if (banner == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return banner;
    }

    /** CMS-02：新增 Banner（默认下线，上线须显式走 CMS-05）。 */
    @Transactional
    public Long createBanner(Long operatorId, String title, String imageUrl, String position,
                             String jumpType, String jumpValue, Long eventId,
                             LocalDateTime startTime, LocalDateTime endTime, Integer sort) {
        assertBannerParams(title, imageUrl, startTime, endTime);
        Banner banner = new Banner();
        banner.setTitle(title);
        banner.setImageUrl(imageUrl);
        banner.setPosition(position == null || position.isBlank() ? Banner.POSITION_HOME_TOP : position);
        banner.setJumpType(jumpType == null || jumpType.isBlank() ? Banner.JUMP_NONE : jumpType);
        banner.setJumpValue(jumpValue);
        banner.setEventId(eventId);
        banner.setStartTime(startTime);
        banner.setEndTime(endTime);
        banner.setSort(sort == null ? 0 : sort);
        banner.setStatus(Banner.STATUS_OFFLINE);
        banner.setCreatedBy(operatorId);
        banner.setUpdatedBy(operatorId);
        bannerMapper.insert(banner);
        return banner.getId();
    }

    /** CMS-03：编辑 Banner（version 乐观锁）。 */
    @Transactional
    public void updateBanner(Long operatorId, Long id, String title, String imageUrl, String position,
                             String jumpType, String jumpValue, Long eventId,
                             LocalDateTime startTime, LocalDateTime endTime, Integer sort, Long version) {
        assertBannerParams(title, imageUrl, startTime, endTime);
        Banner banner = requireBanner(id);
        banner.setTitle(title);
        banner.setImageUrl(imageUrl);
        banner.setPosition(position == null || position.isBlank() ? Banner.POSITION_HOME_TOP : position);
        banner.setJumpType(jumpType == null || jumpType.isBlank() ? Banner.JUMP_NONE : jumpType);
        banner.setJumpValue(jumpValue);
        banner.setEventId(eventId);
        banner.setStartTime(startTime);
        banner.setEndTime(endTime);
        banner.setSort(sort == null ? 0 : sort);
        banner.setVersion(version);
        banner.setUpdatedBy(operatorId);
        if (bannerMapper.updateById(banner) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
    }

    /** CMS-04：删除 Banner（逻辑删除）。 */
    @Transactional
    public void deleteBanner(Long id) {
        requireBanner(id);
        bannerMapper.deleteById(id);
    }

    /** CMS-05：Banner 上 / 下线。 */
    @Transactional
    public void updateBannerStatus(Long operatorId, Long id, String status) {
        if (!Banner.STATUS_ONLINE.equals(status) && !Banner.STATUS_OFFLINE.equals(status)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "状态只能为 ONLINE 或 OFFLINE");
        }
        Banner banner = requireBanner(id);
        banner.setStatus(status);
        banner.setUpdatedBy(operatorId);
        if (bannerMapper.updateById(banner) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
    }

    // ==================== 公告（CMS-06 / CMS-07） ====================

    /** CMS-06：公告列表（置顶优先，其次 sort 升序）。 */
    public Page<Notice> pageNotices(String keyword, String status, String noticeType, PageQuery query) {
        LambdaQueryWrapper<Notice> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like(Notice::getTitle, keyword);
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(Notice::getStatus, status);
        }
        if (noticeType != null && !noticeType.isBlank()) {
            wrapper.eq(Notice::getNoticeType, noticeType);
        }
        wrapper.orderByDesc(Notice::getIsTop).orderByAsc(Notice::getSort).orderByDesc(Notice::getId);
        return noticeMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /** 按 id 取公告，不存在抛 40050。 */
    public Notice requireNotice(Long id) {
        Notice notice = noticeMapper.selectById(id);
        if (notice == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return notice;
    }

    /**
     * CMS-07：新增 / 编辑公告（含生效时段与置顶）。
     *
     * <p>发布语义：{@code status = PUBLISHED} 时写 publish_time 与 publisher_id；
     * 传 {@code null} 时保持原状态不变（编辑草稿不应把它顺手发布）。
     *
     * @return 公告 ID
     */
    @Transactional
    public Long saveNotice(Long operatorId, Long id, String title, String noticeType, String content,
                           Long eventId, LocalDateTime startTime, LocalDateTime endTime,
                           Boolean isTop, Integer sort, String status, String remark, Long version) {
        if (title == null || title.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "请输入公告标题");
        }
        if (startTime != null && endTime != null && !startTime.isBefore(endTime)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "生效开始时间必须早于结束时间");
        }
        if (Notice.TYPE_EVENT.equals(noticeType) && eventId == null) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "活动公告必须关联活动");
        }
        String effectiveStatus = status == null || status.isBlank() ? Notice.STATUS_DRAFT : status;
        if (!Notice.STATUS_DRAFT.equals(effectiveStatus)
                && !Notice.STATUS_PUBLISHED.equals(effectiveStatus)
                && !Notice.STATUS_OFFLINE.equals(effectiveStatus)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                    "状态只能为 DRAFT / PUBLISHED / OFFLINE");
        }
        if (id == null) {
            Notice notice = new Notice();
            notice.setTitle(title);
            notice.setNoticeType(noticeType == null || noticeType.isBlank() ? Notice.TYPE_SITE : noticeType);
            notice.setContent(content);
            notice.setEventId(eventId);
            notice.setStartTime(startTime);
            notice.setEndTime(endTime);
            notice.setIsTop(isTop != null && isTop);
            notice.setSort(sort == null ? 0 : sort);
            notice.setStatus(effectiveStatus);
            notice.setRemark(remark);
            notice.setCreatedBy(operatorId);
            notice.setUpdatedBy(operatorId);
            if (Notice.STATUS_PUBLISHED.equals(effectiveStatus)) {
                notice.setPublishTime(LocalDateTime.now());
                notice.setPublisherId(operatorId);
            }
            noticeMapper.insert(notice);
            return notice.getId();
        }
        Notice exist = requireNotice(id);
        exist.setTitle(title);
        exist.setNoticeType(noticeType == null || noticeType.isBlank() ? Notice.TYPE_SITE : noticeType);
        exist.setContent(content);
        exist.setEventId(eventId);
        exist.setStartTime(startTime);
        exist.setEndTime(endTime);
        exist.setIsTop(isTop != null && isTop);
        exist.setSort(sort == null ? 0 : sort);
        exist.setRemark(remark);
        exist.setVersion(version);
        exist.setUpdatedBy(operatorId);
        if (Notice.STATUS_PUBLISHED.equals(effectiveStatus)
                && !Notice.STATUS_PUBLISHED.equals(exist.getStatus())) {
            exist.setPublishTime(LocalDateTime.now());
            exist.setPublisherId(operatorId);
        }
        exist.setStatus(effectiveStatus);
        if (noticeMapper.updateById(exist) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        return exist.getId();
    }

    // ==================== 客服 / 页面配置（CMS-08 / CMS-09） ====================

    /**
     * CMS-08：配置列表，按 {@code configGroup} 分组返回（LinkedHashMap 保持分组顺序稳定）。
     *
     * @param configGroup 为空时返回全部分组
     */
    public Map<String, List<CmsConfig>> configsByGroup(String configGroup) {
        LambdaQueryWrapper<CmsConfig> wrapper = new LambdaQueryWrapper<>();
        if (configGroup != null && !configGroup.isBlank()) {
            wrapper.eq(CmsConfig::getConfigGroup, configGroup);
        } else {
            // 协议文案由 CMS-10 单独维护、审核规则由 CMS-12 单独维护，通用配置列表里都不混进来
            wrapper.ne(CmsConfig::getConfigGroup, GROUP_AGREEMENT);
            wrapper.ne(CmsConfig::getConfigGroup, GROUP_AUDIT);
        }
        wrapper.orderByAsc(CmsConfig::getConfigGroup).orderByAsc(CmsConfig::getConfigKey);
        Map<String, List<CmsConfig>> grouped = new LinkedHashMap<>();
        for (CmsConfig config : cmsConfigMapper.selectList(wrapper)) {
            grouped.computeIfAbsent(config.getConfigGroup(), key -> new ArrayList<>()).add(config);
        }
        return grouped;
    }

    /**
     * CMS-09：保存配置（按 configKey upsert）。
     *
     * <p>协议文案分组（AGREEMENT）由 CMS-11 独占（带版本管理），本方法显式拒绝，
     * 避免绕过版本号直接改协议正文。
     */
    @Transactional
    public Long saveConfig(Long operatorId, String configKey, String configName, String configGroup,
                           String content, String contentType, String remark, String status) {
        if (configKey == null || configKey.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "配置键不能为空");
        }
        if (GROUP_AGREEMENT.equalsIgnoreCase(configGroup)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                    "协议文案请通过 /cms/agreements 维护（需带版本号）");
        }
        String effectiveGroup = configGroup == null || configGroup.isBlank()
                ? GROUP_CUSTOMER_SERVICE : configGroup;
        CmsConfig exist = cmsConfigMapper.selectOne(
                new LambdaQueryWrapper<CmsConfig>().eq(CmsConfig::getConfigKey, configKey));
        if (exist == null) {
            CmsConfig config = new CmsConfig();
            config.setConfigKey(configKey);
            config.setConfigName(configName == null || configName.isBlank() ? configKey : configName);
            config.setConfigGroup(effectiveGroup);
            config.setContent(content);
            config.setContentType(contentType == null || contentType.isBlank() ? "TEXT" : contentType);
            config.setStatus(status == null || status.isBlank() ? CONFIG_STATUS_ENABLED : status);
            config.setRemark(remark);
            config.setCreatedBy(operatorId);
            config.setUpdatedBy(operatorId);
            cmsConfigMapper.insert(config);
            return config.getId();
        }
        if (GROUP_AGREEMENT.equalsIgnoreCase(exist.getConfigGroup())) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                    "协议文案请通过 /cms/agreements 维护（需带版本号）");
        }
        if (configName != null && !configName.isBlank()) {
            exist.setConfigName(configName);
        }
        exist.setConfigGroup(effectiveGroup);
        exist.setContent(content);
        if (contentType != null && !contentType.isBlank()) {
            exist.setContentType(contentType);
        }
        if (status != null && !status.isBlank()) {
            exist.setStatus(status);
        }
        if (remark != null) {
            exist.setRemark(remark);
        }
        exist.setUpdatedBy(operatorId);
        cmsConfigMapper.updateById(exist);
        return exist.getId();
    }

    // ==================== 协议文案（CMS-10 / CMS-11，P0） ====================

    /** CMS-10：协议文案列表（含版本与生效时间）。 */
    public List<CmsConfig> listAgreements() {
        return cmsConfigMapper.selectList(
                new LambdaQueryWrapper<CmsConfig>()
                        .eq(CmsConfig::getConfigGroup, "AGREEMENT")
                        .orderByAsc(CmsConfig::getConfigKey));
    }

    public CmsConfig requireByKey(String configKey) {
        CmsConfig config = cmsConfigMapper.selectOne(
                new LambdaQueryWrapper<CmsConfig>().eq(CmsConfig::getConfigKey, configKey));
        if (config == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return config;
    }

    /** CMS-11：协议保存（upsert；version_no + effective_time 必填）。 */
    @Transactional
    public Long saveAgreement(Long operatorId, String configKey, String configName,
                              String content, String contentType, String versionNo,
                              LocalDateTime effectiveTime, String remark) {
        if (versionNo == null || versionNo.isBlank()) {
            throw new BizException(40002, "协议版本号必填（版本管理要求）");
        }
        CmsConfig exist = cmsConfigMapper.selectOne(
                new LambdaQueryWrapper<CmsConfig>().eq(CmsConfig::getConfigKey, configKey));
        if (exist == null) {
            CmsConfig config = new CmsConfig();
            config.setConfigKey(configKey);
            config.setConfigName(configName);
            config.setConfigGroup("AGREEMENT");
            config.setContent(content);
            config.setContentType(contentType == null || contentType.isBlank() ? "RICH_TEXT" : contentType);
            config.setVersionNo(versionNo);
            config.setEffectiveTime(effectiveTime == null ? LocalDateTime.now() : effectiveTime);
            config.setStatus("ENABLED");
            config.setRemark(remark);
            config.setCreatedBy(operatorId);
            config.setUpdatedBy(operatorId);
            cmsConfigMapper.insert(config);
            return config.getId();
        }
        exist.setConfigName(configName != null && !configName.isBlank() ? configName : exist.getConfigName());
        exist.setContent(content);
        exist.setVersionNo(versionNo);
        exist.setEffectiveTime(effectiveTime == null ? LocalDateTime.now() : effectiveTime);
        if (remark != null) {
            exist.setRemark(remark);
        }
        exist.setUpdatedBy(operatorId);
        cmsConfigMapper.updateById(exist);
        return exist.getId();
    }

    // ==================== 内容审核规则（CMS-12） ====================

    /**
     * CMS-12：读取内容审核规则（整包规则 JSON 单例）。
     *
     * <p>规则落 {@code cms_config} 单行（{@code config_key='audit.rules'}，
     * {@code config_group='AUDIT'}，{@code content_type='JSON'}）。<b>不存在时返回内置默认包，
     * 不落库</b>。响应附带只读衍生统计 {@code enabledWordCount}（启用中敏感词数）。
     */
    public AuditRulesVo getAuditRules() {
        CmsConfig config = cmsConfigMapper.selectOne(
                new LambdaQueryWrapper<CmsConfig>().eq(CmsConfig::getConfigKey, AUDIT_RULES_KEY));
        if (config == null) {
            return buildVo(true, ACTION_REJECT, DEFAULT_REPLACEMENT, defaultLevelAction(),
                    DEFAULT_AUDIT_REMARK, null, null);
        }
        return parseRules(config.getContent(), config.getUpdatedAt(), config.getUpdatedBy());
    }

    /**
     * CMS-12：保存内容审核规则（整包 upsert 到单行 {@code cms_config}）。
     *
     * <p>校验：{@code defaultAction} 与 {@code levelAction.*} 取值必须在
     * {@code {NONE,REJECT,REVIEW,REPLACE}} 内，否则抛 {@code 40002}。
     * 默认命中动作为 {@code REJECT}（与 {@code message.intercept_type} 取值对齐）。
     *
     * @param operatorId 操作人（admin_user.id）
     * @param rules      整包规则（只读字段占位，不参与写入）
     * @return {@code cms_config} 行 ID
     */
    @Transactional
    public Long saveAuditRules(Long operatorId, AuditRulesVo rules) {
        boolean enabled = rules.enabled();
        String defaultAction = normalizeAction(rules.defaultAction(), ACTION_REJECT, "defaultAction");
        Map<String, String> levelAction = new LinkedHashMap<>();
        Map<String, String> input = rules.levelAction();
        if (input == null || input.isEmpty()) {
            levelAction.putAll(defaultLevelAction());
        } else {
            for (Map.Entry<String, String> entry : input.entrySet()) {
                levelAction.put(entry.getKey(),
                        normalizeAction(entry.getValue(), null, "levelAction." + entry.getKey()));
            }
        }
        String replacement = rules.replacement() == null || rules.replacement().isBlank()
                ? DEFAULT_REPLACEMENT : rules.replacement();
        String remark = rules.remark() == null ? DEFAULT_AUDIT_REMARK : rules.remark();

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("enabled", enabled);
        json.put("defaultAction", defaultAction);
        json.put("replacement", replacement);
        json.put("levelAction", levelAction);
        json.put("remark", remark);
        String content;
        try {
            content = objectMapper.writeValueAsString(json);
        } catch (JsonProcessingException e) {
            throw new BizException(40002, "审核规则序列化失败：" + e.getMessage());
        }

        CmsConfig exist = cmsConfigMapper.selectOne(
                new LambdaQueryWrapper<CmsConfig>().eq(CmsConfig::getConfigKey, AUDIT_RULES_KEY));
        if (exist == null) {
            CmsConfig config = new CmsConfig();
            config.setConfigKey(AUDIT_RULES_KEY);
            config.setConfigName(AUDIT_RULES_NAME);
            config.setConfigGroup(GROUP_AUDIT);
            config.setContent(content);
            config.setContentType(CONTENT_TYPE_JSON);
            config.setStatus(CONFIG_STATUS_ENABLED);
            config.setRemark(remark);
            config.setCreatedBy(operatorId);
            config.setUpdatedBy(operatorId);
            cmsConfigMapper.insert(config);
            return config.getId();
        }
        // 更新既有行：改用 LambdaUpdateWrapper 显式 set（entity 传 null 使 MetaObjectHandler
        // 的 strictUpdateFill 不介入），确保 updatedAt 每次保存都刷新为当前时间——
        // 否则 updateById(exist) 会因 exist.updatedAt 非 null 而把旧值原样回写。
        cmsConfigMapper.update(null, new LambdaUpdateWrapper<CmsConfig>()
                .eq(CmsConfig::getId, exist.getId())
                .set(CmsConfig::getConfigName, AUDIT_RULES_NAME)
                .set(CmsConfig::getConfigGroup, GROUP_AUDIT)
                .set(CmsConfig::getContent, content)
                .set(CmsConfig::getContentType, CONTENT_TYPE_JSON)
                .set(CmsConfig::getStatus, CONFIG_STATUS_ENABLED)
                .set(CmsConfig::getRemark, remark)
                .set(CmsConfig::getUpdatedBy, operatorId)
                .set(CmsConfig::getUpdatedAt, LocalDateTime.now()));
        return exist.getId();
    }

    /** 解析已落库的规则 JSON 为 VO（缺失字段回退默认；内容损坏时回退默认包并告警）。 */
    private AuditRulesVo parseRules(String content, LocalDateTime updatedAt, Long updatedBy) {
        boolean enabled = true;
        String defaultAction = ACTION_REJECT;
        String replacement = DEFAULT_REPLACEMENT;
        Map<String, String> levelAction = defaultLevelAction();
        String remark = DEFAULT_AUDIT_REMARK;
        if (content != null && !content.isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(content);
                if (node.hasNonNull("enabled")) {
                    enabled = node.get("enabled").asBoolean(true);
                }
                if (node.hasNonNull("defaultAction")) {
                    defaultAction = node.get("defaultAction").asText();
                }
                if (node.hasNonNull("replacement")) {
                    replacement = node.get("replacement").asText();
                }
                if (node.has("levelAction") && node.get("levelAction").isObject()) {
                    Map<String, String> map = new LinkedHashMap<>();
                    node.get("levelAction").fields()
                            .forEachRemaining(e -> map.put(e.getKey(), e.getValue().asText()));
                    levelAction = map;
                }
                if (node.hasNonNull("remark")) {
                    remark = node.get("remark").asText();
                }
            } catch (JsonProcessingException e) {
                log.warn("审核规则配置内容解析失败，回退默认包：{}", e.getMessage());
            }
        }
        return buildVo(enabled, defaultAction, replacement, levelAction, remark, updatedAt, updatedBy);
    }

    /** 组装 VO 并附带只读衍生统计（启用中敏感词数）。 */
    private AuditRulesVo buildVo(boolean enabled, String defaultAction, String replacement,
                                 Map<String, String> levelAction, String remark,
                                 LocalDateTime updatedAt, Long updatedBy) {
        return new AuditRulesVo(enabled, defaultAction, replacement, levelAction, remark,
                sensitiveWordService.enabledWordCount(), updatedAt, updatedBy);
    }

    /** 默认 level → 动作映射（与 message.intercept_type 对齐）。 */
    private Map<String, String> defaultLevelAction() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("WARN", ACTION_NONE);
        map.put("REPLACE", ACTION_REPLACE);
        map.put("INTERCEPT", ACTION_REVIEW);
        map.put("REJECT", ACTION_REJECT);
        return map;
    }

    /** 校验并规范化命中动作：空值取 fallback（fallback 为空则报错），取值非法报错。 */
    private String normalizeAction(String value, String fallback, String field) {
        if (value == null || value.isBlank()) {
            if (fallback != null) {
                return fallback;
            }
            throw new BizException(40002, field + " 不能为空");
        }
        String action = value.trim().toUpperCase();
        if (!VALID_ACTIONS.contains(action)) {
            throw new BizException(40002,
                    field + " 取值非法，仅支持 NONE / REJECT / REVIEW / REPLACE");
        }
        return action;
    }

    // ==================== 内部工具 ====================

    private void assertBannerParams(String title, String imageUrl,
                                    LocalDateTime startTime, LocalDateTime endTime) {
        if (title == null || title.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "请输入 Banner 标题");
        }
        if (imageUrl == null || imageUrl.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "请上传 Banner 图片");
        }
        if (startTime != null && endTime != null && !startTime.isBefore(endTime)) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "生效开始时间必须早于结束时间");
        }
    }
}
