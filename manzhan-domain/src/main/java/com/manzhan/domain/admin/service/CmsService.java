package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.entity.Banner;
import com.manzhan.domain.admin.entity.CmsConfig;
import com.manzhan.domain.admin.mapper.BannerMapper;
import com.manzhan.domain.admin.mapper.CmsConfigMapper;
import com.manzhan.domain.message.entity.Notice;
import com.manzhan.domain.message.mapper.NoticeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /** 协议文案分组：带版本管理，只能经 {@link #saveAgreement} 维护 */
    private static final String GROUP_AGREEMENT = "AGREEMENT";

    /** cms_config.status 启用取值（与 schema.sql 一致） */
    private static final String CONFIG_STATUS_ENABLED = "ENABLED";

    /** 未指定分组时的默认分组（客服配置是 CMS-09 的主要场景） */
    private static final String GROUP_CUSTOMER_SERVICE = "CUSTOMER_SERVICE";

    private final BannerMapper bannerMapper;
    private final NoticeMapper noticeMapper;
    private final CmsConfigMapper cmsConfigMapper;

    public CmsService(BannerMapper bannerMapper,
                      NoticeMapper noticeMapper,
                      CmsConfigMapper cmsConfigMapper) {
        this.bannerMapper = bannerMapper;
        this.noticeMapper = noticeMapper;
        this.cmsConfigMapper = cmsConfigMapper;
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
            // 协议文案由 CMS-10 单独维护，通用配置列表里不混进来
            wrapper.ne(CmsConfig::getConfigGroup, GROUP_AGREEMENT);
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
