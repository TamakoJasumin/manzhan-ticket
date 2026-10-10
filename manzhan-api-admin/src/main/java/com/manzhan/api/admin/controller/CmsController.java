package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.cms.AuditRulesRequest;
import com.manzhan.api.admin.dto.cms.BannerSaveRequest;
import com.manzhan.api.admin.dto.cms.CmsConfigSaveRequest;
import com.manzhan.api.admin.dto.cms.NoticeSaveRequest;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.common.storage.ImageUrlResolver;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.entity.Banner;
import com.manzhan.domain.admin.entity.CmsConfig;
import com.manzhan.domain.admin.model.AuditRulesVo;
import com.manzhan.domain.admin.service.CmsService;
import com.manzhan.domain.message.entity.Notice;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * 内容与配置（契约 §4.13 CMS-01 ~ CMS-11，ADM-C06 / ADM-L01 ~ L04）。
 *
 * <p><b>合并说明</b>：本类由原 {@code CmsController}（P0，CMS-10/11 协议文案）与
 * {@code CmsContentController}（P1，CMS-01~09 Banner / 公告 / 通用配置）合并而来，
 * 共 11 个端点。端点的 <b>HTTP 方法 / 路径 / 权限标识 / 返回值逐条照搬，未做任何修改</b>；
 * 底层两个服务类也已合并为单个 {@link CmsService}，故本类只注入它。
 *
 * <p><b>★ 需要留意的安全设计</b>：CMS-09 保存通用配置时，若 {@code configGroup}
 * 命中 {@code AGREEMENT}（或库中该 configKey 本身属于 AGREEMENT），
 * {@link CmsService#saveConfig} 会<b>显式拒绝</b> —— 协议文案带版本管理，
 * 只能走 CMS-11 {@code PUT /agreements/{configKey}}（version_no 必填）。
 * 重构时不要删掉这层防护。
 *
 * <p><b>时间入参</b>：统一 {@code yyyy-MM-dd HH:mm:ss} 字符串，由本控制器解析。
 */
@RestController
@RequestMapping("/api/admin/cms")
@Tag(name = "内容与配置", description = "Banner、公告、客服与页面配置、协议文案与版本管理")
public class CmsController {

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final CmsService cmsService;
    private final ImageUrlResolver imageUrlResolver;

    public CmsController(CmsService cmsService, ImageUrlResolver imageUrlResolver) {
        this.cmsService = cmsService;
        this.imageUrlResolver = imageUrlResolver;
    }

    // ==================== Banner（CMS-01 ~ CMS-05） ====================

    /** CMS-01 Banner 列表。 */
    @GetMapping("/banners")
    @PreAuthorize("@admAuth.has('adm:cms:banner:view')")
    @Operation(summary = "Banner 列表", description = "keyword 匹配标题；position / status 精确筛选；sort 升序")
    public R<PageResult<Banner>> banners(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String position,
            @RequestParam(required = false) String status,
            PageQuery query) {
        var page = cmsService.pageBanners(keyword, position, status, query);
        // ★ 出口统一转换（ImageUrlResolver）：库里 image_url 可能存着 'demo://banner/summer'
        //   （V14 种子）或裸 objectKey，两种形状直接进 <a-image :src> 都是浏览器侧加载失败，
        //   服务端不留日志 —— 「小程序能看、管理端裂图」的成因之一。
        //   就地改写的是本次查询返回的已脱离持久化上下文的实体，不会被回写。
        page.getRecords().forEach(b -> b.setImageUrl(imageUrlResolver.resolve(b.getImageUrl())));
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** CMS-02 新增 Banner（默认下线，上线走 CMS-05）。 */
    @PostMapping("/banners")
    @PreAuthorize("@admAuth.has('adm:cms:banner:edit')")
    @OperationLog(module = "内容管理", action = "新增 Banner", targetType = "banner")
    @Operation(summary = "新增 Banner", description = "新增后为 OFFLINE 下线状态，需显式上线才对 C 端可见")
    public R<Map<String, Long>> createBanner(@Valid @RequestBody BannerSaveRequest request) {
        Long id = cmsService.createBanner(
                SecurityUtils.currentPrincipal().adminId(),
                request.title(), request.imageUrl(), request.position(),
                request.jumpType(), request.jumpValue(), request.eventId(),
                parseOpt(request.startTime()), parseOpt(request.endTime()), request.sort());
        return R.ok(Map.of("id", id));
    }

    /** CMS-03 编辑 Banner（version 乐观锁必传）。 */
    @PutMapping("/banners/{id}")
    @PreAuthorize("@admAuth.has('adm:cms:banner:edit')")
    @OperationLog(module = "内容管理", action = "编辑 Banner", targetType = "banner")
    @Operation(summary = "编辑 Banner", description = "version 必传，冲突返回 50001")
    public R<Void> updateBanner(@PathVariable Long id, @Valid @RequestBody BannerSaveRequest request) {
        if (request.version() == null) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "编辑 Banner 时 version 必传");
        }
        cmsService.updateBanner(
                SecurityUtils.currentPrincipal().adminId(), id,
                request.title(), request.imageUrl(), request.position(),
                request.jumpType(), request.jumpValue(), request.eventId(),
                parseOpt(request.startTime()), parseOpt(request.endTime()),
                request.sort(), request.version());
        return R.ok();
    }

    /** CMS-04 删除 Banner（逻辑删除）。 */
    @DeleteMapping("/banners/{id}")
    @PreAuthorize("@admAuth.has('adm:cms:banner:edit')")
    @OperationLog(module = "内容管理", action = "删除 Banner", targetType = "banner")
    @Operation(summary = "删除 Banner", description = "逻辑删除；不存在返回 40050")
    public R<Void> deleteBanner(@PathVariable Long id) {
        cmsService.deleteBanner(id);
        return R.ok();
    }

    /** CMS-05 Banner 上 / 下线。 */
    @PutMapping("/banners/{id}/status")
    @PreAuthorize("@admAuth.has('adm:cms:banner:edit')")
    @OperationLog(module = "内容管理", action = "Banner 上下线", targetType = "banner")
    @Operation(summary = "Banner 上线/下线", description = "status：ONLINE / OFFLINE")
    public R<Void> updateBannerStatus(@PathVariable Long id,
                                      @RequestParam String status) {
        cmsService.updateBannerStatus(SecurityUtils.currentPrincipal().adminId(), id, status);
        return R.ok();
    }

    // ==================== 公告（CMS-06 / CMS-07） ====================

    /** CMS-06 公告列表（置顶优先）。 */
    @GetMapping("/notices")
    @PreAuthorize("@admAuth.has('adm:cms:notice:view')")
    @Operation(summary = "公告列表", description = "置顶优先，其次 sort 升序；可按状态与类型筛选")
    public R<PageResult<Notice>> notices(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String noticeType,
            PageQuery query) {
        var page = cmsService.pageNotices(keyword, status, noticeType, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** CMS-07 新增 / 编辑公告（含生效时段与置顶）。 */
    @PostMapping("/notices")
    @PreAuthorize("@admAuth.has('adm:cms:notice:edit')")
    @OperationLog(module = "内容管理", action = "保存公告", targetType = "notice")
    @Operation(summary = "新增/编辑公告", description = "带 id 即编辑；status = PUBLISHED 时记录发布时间与发布人")
    public R<Map<String, Long>> saveNotice(@Valid @RequestBody NoticeSaveRequest request) {
        Long id = cmsService.saveNotice(
                SecurityUtils.currentPrincipal().adminId(), request.id(),
                request.title(), request.noticeType(), request.content(), request.eventId(),
                parseOpt(request.startTime()), parseOpt(request.endTime()),
                request.isTop(), request.sort(), request.status(),
                request.remark(), request.version());
        return R.ok(Map.of("id", id));
    }

    // ==================== 客服 / 页面配置（CMS-08 / CMS-09） ====================

    /** CMS-08 配置列表（按 config_group 分组）。 */
    @GetMapping("/configs")
    @PreAuthorize("@admAuth.has('adm:cms:config:view')")
    @Operation(summary = "配置列表", description = "按 config_group 分组返回；协议文案（AGREEMENT）不在本接口返回，见 CMS-10")
    public R<Map<String, List<CmsConfig>>> configs(
            @RequestParam(required = false) String configGroup) {
        return R.ok(cmsService.configsByGroup(configGroup));
    }

    /** CMS-09 保存配置（按 configKey upsert）。 */
    @PutMapping("/configs/{configKey}")
    @PreAuthorize("@admAuth.has('adm:cms:config:edit')")
    @OperationLog(module = "内容管理", action = "保存配置", targetType = "cms_config")
    @Operation(summary = "保存配置", description = "按 configKey upsert；AGREEMENT 分组被拒绝（须走协议接口带版本号）")
    public R<Map<String, Long>> saveConfig(@PathVariable String configKey,
                                           @Valid @RequestBody CmsConfigSaveRequest request) {
        Long id = cmsService.saveConfig(
                SecurityUtils.currentPrincipal().adminId(), configKey,
                request.configName(), request.configGroup(), request.content(),
                request.contentType(), request.remark(), request.status());
        return R.ok(Map.of("id", id));
    }

    // ==================== 内容审核规则（CMS-12） ====================

    /**
     * CMS-12 读取内容审核规则（整包单例）。
     *
     * <p>不存在时返回内置默认包（{@code defaultAction=REJECT}，不落库）；响应附带
     * 只读衍生统计 {@code enabledWordCount}（启用中敏感词数）。
     * GET / POST 均挂 {@code adm:cms:config:edit}（契约明确指定）。
     */
    @GetMapping("/audit-rules")
    @PreAuthorize("@admAuth.has('adm:cms:config:edit')")
    @Operation(summary = "读取审核规则", description = "整包规则 JSON；不存在返回默认包；附带启用中敏感词数")
    public R<AuditRulesVo> getAuditRules() {
        return R.ok(cmsService.getAuditRules());
    }

    /** CMS-12 保存内容审核规则（整包 upsert 单行；非法动作值返回 40002）。 */
    @PostMapping("/audit-rules")
    @PreAuthorize("@admAuth.has('adm:cms:config:edit')")
    @OperationLog(module = "内容管理", action = "保存审核规则", targetType = "cms_config")
    @Operation(summary = "保存审核规则", description = "整包 upsert；defaultAction/levelAction 取值须在 NONE/REJECT/REVIEW/REPLACE 内")
    public R<Map<String, Long>> saveAuditRules(@Valid @RequestBody AuditRulesRequest request) {
        AuditRulesVo rules = new AuditRulesVo(
                request.enabled() == null || request.enabled(),
                request.defaultAction(),
                request.replacement(),
                request.levelAction(),
                request.remark(),
                0L,
                null,
                null);
        Long id = cmsService.saveAuditRules(SecurityUtils.currentPrincipal().adminId(), rules);
        return R.ok(Map.of("id", id));
    }

    // ==================== 协议文案（CMS-10 / CMS-11，P0） ====================

    /** CMS-10 协议文案列表（含版本）。 */
    @GetMapping("/agreements")
    @PreAuthorize("@admAuth.has('adm:cms:view')")
    @Operation(summary = "协议文案列表", description = "config_group=AGREEMENT；含 version_no/effective_time")
    public R<List<?>> agreements() {
        return R.ok(cmsService.listAgreements());
    }

    /** CMS-11 协议保存与版本管理（upsert）。 */
    @PutMapping("/agreements/{configKey}")
    @PreAuthorize("@admAuth.has('adm:cms:edit')")
    @OperationLog(module = "内容与配置", action = "保存协议文案", targetType = "cms_config")
    @Operation(summary = "协议保存", description = "按 configKey upsert；version_no 与 effective_time 必填（版本管理）")
    public R<Map<String, Long>> saveAgreement(
            @PathVariable String configKey,
            @RequestParam String configName,
            @RequestParam String content,
            @RequestParam String versionNo,
            @RequestParam(required = false) String effectiveTime,
            @RequestParam(required = false) String contentType,
            @RequestParam(required = false) String remark) {
        Long id = cmsService.saveAgreement(SecurityUtils.currentPrincipal().adminId(),
                configKey, configName, content, contentType, versionNo,
                effectiveTime == null || effectiveTime.isBlank() ? null
                        : LocalDateTime.parse(effectiveTime,
                        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                remark);
        return R.ok(Map.of("id", id));
    }

    // ==================== 内部工具 ====================

    /** 可选时间解析：空串 / null 视为不传。 */
    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value, DATETIME);
    }
}
