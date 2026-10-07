package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.realname.RealnameAddRequest;
import com.manzhan.api.miniapp.dto.realname.RealnameDeleteVo;
import com.manzhan.api.miniapp.dto.realname.RealnameListVo;
import com.manzhan.api.miniapp.dto.realname.RealnameVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.core.R;
import com.manzhan.domain.user.model.RealnameAddCommand;
import com.manzhan.domain.user.model.RealnameView;
import com.manzhan.domain.user.service.RealnameUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 实名接口（契约 §5.7 API-C-028 ~ 030，需登录）。
 *
 * <p><b>★ 合规纪律（BR-RN-009 / 契约附录 8.3）</b>：
 * 本类<b>只输出脱敏字段</b>（{@code *_mask}）。密文（{@code *_cipher}）与
 * 检索用哈希（{@code id_card_hash}）既不出现在 VO 里，也不从领域层透传到本类。
 * 新增实名时明文只在请求体与服务内存活，落库前即 AES-GCM 加密。
 *
 * <p><b>{@code maxCount} 从配置下发</b>（§10.1 第 27 项冻结值 5），
 * 不在前端或本类写死。
 */
@RestController
@RequestMapping("/api/realname")
@Tag(name = "实名", description = "实名列表（脱敏）/ 新增实名 / 删除实名")
public class RealnameController {

    private final RealnameUserService realnameUserService;
    private final CommonProperties properties;

    public RealnameController(RealnameUserService realnameUserService,
                              CommonProperties properties) {
        this.realnameUserService = realnameUserService;
        this.properties = properties;
    }

    /**
     * API-C-028：实名列表（<b>全部脱敏</b>）。
     *
     * @param idType 证件类型筛选（默认 ID_CARD）
     */
    @GetMapping
    @Operation(summary = "实名列表",
            description = "仅返回脱敏字段（realNameMask / idCardMask）；maxCount 由服务端下发，"
                    + "本期证件类型仅 ID_CARD")
    public R<RealnameListVo> list(@RequestParam(required = false) String idType) {
        Long userId = CSecurityUtils.currentUserId();
        String type = idType == null || idType.isBlank() ? RealnameAddRequest.ID_CARD : idType.trim();
        List<RealnameVo> list = realnameUserService.list(userId, type).stream()
                .map(RealnameController::toVo).toList();
        return R.ok(new RealnameListVo(List.of(RealnameListVo.idCardOption()),
                properties.getC().getRealname().getMaxCount(), list.size(), list));
    }

    /**
     * API-C-029：新增实名（<b>明文入参，落库即加密</b>）。
     *
     * <p>错误码：40101（格式/校验位）/ 40102（证件号已绑定）/ 40103（超上限）/ 40105（姓名）/ 40106（证件类型）。
     */
    @PostMapping
    @Operation(summary = "新增实名",
            description = "明文入参，服务端 AES-GCM 加密落库；校验 GB 11643-1999 校验位；"
                    + "证件号全局唯一；上限 5 条")
    public R<RealnameVo> add(@Valid @RequestBody RealnameAddRequest request) {
        RealnameView view = realnameUserService.add(CSecurityUtils.currentUserId(),
                new RealnameAddCommand(request.realName(), request.idType(),
                        request.idCardNo(), request.isDefault()));
        return R.ok(toVo(view));
    }

    /**
     * API-C-030：删除实名（已被票券引用即不可删，40104）。
     */
    @DeleteMapping("/{id}")
    @Operation(summary = "删除实名",
            description = "逻辑删除；已被票券引用返回 40104；删除默认实名后自动提补下一条为默认")
    public R<RealnameDeleteVo> delete(@PathVariable Long id) {
        long remain = realnameUserService.delete(CSecurityUtils.currentUserId(), id);
        return R.ok(new RealnameDeleteVo(id, remain));
    }

    private static RealnameVo toVo(RealnameView v) {
        return new RealnameVo(v.realnameId(), v.realNameMask(), v.idType(), v.idTypeName(),
                v.idCardMask(), v.verifyStatus(), v.verifyStatusText(), v.isDefault(),
                v.lastUsedAt(), v.deletable(), v.createdAt());
    }
}