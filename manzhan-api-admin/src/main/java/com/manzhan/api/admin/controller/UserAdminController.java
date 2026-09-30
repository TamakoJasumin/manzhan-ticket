package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.model.RealnameAuditItem;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.model.UserProfileDetail;
import com.manzhan.domain.user.service.UserAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * C 端用户管理（契约 §5.10 USER-01 ~ USER-04 / USER-06 / USER-07，ADM-J01 ~ J04 / J06）。
 *
 * <p>所有出参均为脱敏形态（phone_mask / real_name_mask / id_card_mask）；
 * 明文查看（USER-03）为「二次授权 + 强审计」接口，解密服务待 AES 密钥落地。
 * 用户导出（USER-05，P2）后续批次。
 *
 * <p><b>端点共 6 个</b>：USER-01 列表、USER-02 详情概览、USER-03 实名明文查看、
 * USER-04 封禁/解封、USER-06 实名访问审计报表、USER-07 用户实名列表。
 * （USER-02 / USER-06 原位于 {@code UserDetailController}，为收口合并而移入本类，
 * 路径与逻辑未变。）
 */
@RestController
@RequestMapping("/api/admin/user")
@Tag(name = "用户管理", description = "C 端用户列表（脱敏）、详情概览、实名列表、明文查看留痕、封禁/解封、实名访问审计")
public class UserAdminController {

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final UserAdminService userAdminService;

    public UserAdminController(UserAdminService userAdminService) {
        this.userAdminService = userAdminService;
    }

    /** USER-01 用户列表（全脱敏）。 */
    @GetMapping("/list")
    @PreAuthorize("@admAuth.has('adm:user:view')")
    @Operation(summary = "用户列表", description = "keyword 匹配展示 ID/昵称；status：NORMAL/BANNED/CANCELLED")
    public R<PageResult<User>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            PageQuery query) {
        var page = userAdminService.pageUsers(keyword, status, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** USER-07 某用户实名列表（脱敏）。 */
    @GetMapping("/{id}/realnames")
    @PreAuthorize("@admAuth.has('adm:user:realname:view')")
    @Operation(summary = "用户实名列表", description = "仅脱敏形态；明文查看走 /realname/reveal 并留审计")
    public R<List<Realname>> realnames(@PathVariable Long id) {
        return R.ok(userAdminService.realnamesOf(id));
    }

    /** USER-03 实名明文查看（二次授权 + 强审计；解密服务未接入前返回明确提示）。 */
    @PostMapping("/{id}/realname/reveal")
    @PreAuthorize("@admAuth.has('adm:user:realname:reveal')")
    @OperationLog(module = "用户管理", action = "实名明文查看", targetType = "realname",
            recordParams = false)
    @Operation(summary = "实名明文查看", description = "二次授权 + 审计留痕；解密服务待 AES 密钥配置")
    public R<Map<String, Object>> reveal(@PathVariable Long id,
                                         @RequestParam Long realnameId) {
        userAdminService.revealRealname(SecurityUtils.currentPrincipal().adminId(), id, realnameId);
        return R.ok(Map.of());
    }

    /** USER-04 封禁 / 解封（幂等）。 */
    @PostMapping("/{id}/ban")
    @PreAuthorize("@admAuth.has('adm:user:ban')")
    @OperationLog(module = "用户管理", action = "封禁/解封用户", targetType = "user")
    @Operation(summary = "封禁/解封用户", description = "NORMAL ↔ BANNED；ban=true 必填原因")
    public R<Map<String, Object>> ban(@PathVariable Long id,
                                      @RequestParam boolean ban,
                                      @RequestParam(required = false) String reason) {
        if (ban && (reason == null || reason.isBlank())) {
            return R.fail(40002, "封禁时必须填写原因");
        }
        User user = userAdminService.ban(SecurityUtils.currentPrincipal().adminId(), id, ban, reason);
        return R.ok(Map.of("id", user.getId(), "status", user.getStatus()));
    }

    /**
     * USER-02 用户详情概览：基本信息 + 脱敏实名 + 订单 / 票券 / 报名统计（不存在返回 40050）。
     */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:user:view')")
    @Operation(summary = "用户详情概览",
            description = "含脱敏手机号与脱敏实名（无密文），以及订单数/票券数/报名数统计")
    public R<UserProfileDetail> detail(@PathVariable Long id) {
        // 只读接口仍需身份上下文：越权由 @PreAuthorize 拦截，此处显式取值以暴露「未登录即调用」的异常
        SecurityUtils.currentPrincipal();
        return R.ok(userAdminService.profile(id));
    }

    /**
     * USER-06 实名访问审计报表：谁在何时对哪个用户做过明文查看（仅 metadata，不含明文）。
     *
     * <p>数据来源 {@code admin_operation_log}：筛 {@code target_type = realname} 且
     * {@code action = 实名明文查看}，与 USER-03 的 {@code @OperationLog} 取值一一对应。
     */
    @GetMapping("/realname-audit")
    @PreAuthorize("@admAuth.has('adm:user:realname:audit')")
    @Operation(summary = "实名访问审计报表",
            description = "支持时间范围与操作人筛选；只返回审计元数据，不返回实名明文")
    public R<PageResult<RealnameAuditItem>> realnameAudit(
            @RequestParam(required = false) String adminUsername,
            @RequestParam(required = false) Long operatorId,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime,
            PageQuery query) {
        var page = userAdminService.pageAudits(adminUsername, operatorId, targetId, result,
                parseOpt(startTime), parseOpt(endTime), query);
        List<RealnameAuditItem> items = userAdminService.toItems(page.getRecords());
        return R.ok(PageResult.of(items, page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** 可选时间解析（契约 §5.0 入参格式）：空串 / null 视为不传。 */
    private LocalDateTime parseOpt(String value) {
        return value == null || value.isBlank() ? null : LocalDateTime.parse(value.trim(), DATETIME);
    }
}
