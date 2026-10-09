package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.AdminPermissionChecker;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.PassScanView;
import com.manzhan.domain.ticket.service.PassVerifyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通行证扫码（VER-P01 ~ VER-P04）。
 *
 * <p><b>为什么与票券核销分开</b>：通行证<b>不参与核销</b>（无 {@code USED} 态、
 * BR-PASS-008），现场需求只是「扫到证 → 知道这人是谁」。把它塞进
 * {@link VerifyController} 会让核销台误以为「通行证也要核销」，
 * 也会诱使实现去改 {@code pass.status}（那是BR-PASS-008 明令禁止的）。
 *
 * <p><b>权限模型</b>：
 * <ul>
 *   <li>{@code adm:pass:scan} —— 扫码查身份（核销员/运营/超管）；</li>
 *   <li>{@code adm:pass:identity} —— <b>可选</b>，实名明文查看。
 *       缺省只返回脱敏信息；持有该权限才尝试解密，且解密不可用时<b>优雅降级</b>
 *       （见 {@link PassScanView#plaintextNotice()}），不阻断现场作业。</li>
 * </ul>
 *
 * <p><b>身份解析只在 Web 层做</b>（{@code SecurityUtils} / {@code AdminPermissionChecker}），
 * 解析后以普通参数传入领域服务 —— 领域层不读 {@code SecurityContextHolder}。
 */
@RestController
@RequestMapping("/api/admin/pass")
@Tag(name = "通行证扫码", description = "扫描通行证二维码查询访客身份（只读，不核销、不改证状态）")
public class PassAdminController {

    /** 实名明文查看权限点（可选，缺省只返回脱敏信息）。 */
    private static final String PERM_PASS_IDENTITY = "adm:pass:identity";

    private final PassVerifyService passVerifyService;
    private final AdminPermissionChecker admAuth;

    public PassAdminController(PassVerifyService passVerifyService,
                               AdminPermissionChecker admAuth) {
        this.passVerifyService = passVerifyService;
        this.admAuth = admAuth;
    }

    /**
     * VER-P01 扫码请求体。
     *
     * @param code      扫到的码：二维码签名串（或人工兜底输入的通行证编号）
     * @param sessionId 核销台当前场次；用于校验通行证归属的活动与本场次一致
     */
    public record PassScanRequest(
            @NotBlank(message = "请提供通行证码") String code,
            Long sessionId) {
    }

    /**
     * VER-P01 扫描通行证二维码 → 访客身份 + 实名信息（<b>只读</b>）。
     *
     * <p>成功时累加 {@code verify_count} 与核验时间，但<b>不改证状态</b>。
     */
    @PostMapping("/scan")
    @PreAuthorize("@admAuth.has('adm:pass:scan')")
    @OperationLog(module = "通行证扫码", action = "扫码查身份", targetType = "pass",
            recordParams = false)
    @Operation(summary = "通行证扫码查身份",
            description = "只读：返回持证人脱敏信息 + 证件尾号；持 adm:pass:identity 且密钥可用时附明文；"
                    + "不产生核销记录、不改 pass.status")
    public R<PassScanView> scan(@Valid @RequestBody PassScanRequest request,
                                HttpServletRequest servletRequest) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        // 权限判断在 Web 层完成，结果作为普通布尔参数下传（领域层不读安全上下文）
        boolean allowPlaintext = admAuth.has(PERM_PASS_IDENTITY);
        PassScanView view = passVerifyService.scan(
                principal.adminId(), request.code(), request.sessionId(), allowPlaintext);
        return R.ok(view);
    }
}