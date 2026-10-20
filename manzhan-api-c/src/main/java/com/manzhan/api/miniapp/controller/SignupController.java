package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.signup.MaterialDto;
import com.manzhan.api.miniapp.dto.signup.SignupCheckinVo;
import com.manzhan.api.miniapp.dto.signup.SignupItemVo;
import com.manzhan.api.miniapp.dto.signup.SignupRecordVo;
import com.manzhan.api.miniapp.dto.signup.SignupResubmitRequest;
import com.manzhan.api.miniapp.dto.signup.SignupSubmitRequest;
import com.manzhan.api.miniapp.dto.signup.SignupSummaryVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.signup.model.SignupItemView;
import com.manzhan.domain.signup.model.SignupRecordView;
import com.manzhan.domain.signup.model.SignupSubmitCommand;
import com.manzhan.domain.signup.model.SignupSummaryView;
import com.manzhan.domain.signup.service.SignupSubmitService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 报名接口（契约 §5.6 API-C-023 ~ 027）。
 *
 * <p><b>023 免登录</b>（游客可浏览报名项目），<b>024 ~ 027 需登录但
 * <u>不强制实名</u></b>（契约明示：仅当项目 {@code requireRealname = true} 时才校验）。
 * 故本类<b>不调用</b> {@code requireRealnameVerified} —— 强制实名会挡住只想看展的人。
 */
@RestController
@RequestMapping("/api")
@Tag(name = "报名", description = "报名项目 / 提交报名 / 我的报名 / 统计 / 详情")
public class SignupController {

    private static final Logger log = LoggerFactory.getLogger(SignupController.class);

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final SignupSubmitService signupSubmitService;

    public SignupController(SignupSubmitService signupSubmitService) {
        this.signupSubmitService = signupSubmitService;
    }

    /** API-C-023：某活动的报名项目列表（免登录）。 */
    @GetMapping("/events/{id}/signup-items")
    @Operation(summary = "报名项目列表",
            description = "免登录；含是否可报名 signing 与剩余名额；DRAFT 草稿不外露")
    public R<List<SignupItemVo>> items(@PathVariable Long id) {
        return R.ok(signupSubmitService.pageItems(id).stream()
                .map(SignupController::toItemVo).toList());
    }

    /** API-C-024：提交报名（不强制实名；项目要求实名时才校验）。 */
    @PostMapping("/signup-records")
    @Operation(summary = "提交报名",
            description = "需登录不强制实名；名额满 / 窗口外 / 重复报名分别返回 40707/40704/40713；"
                    + "退回后可重提（上限 3 次）")
    public R<SignupRecordVo> submit(@Valid @RequestBody SignupSubmitRequest request) {
        SignupRecordView view = signupSubmitService.submit(CSecurityUtils.currentUserId(),
                new SignupSubmitCommand(request.signupItemId(), request.realnameId(),
                        request.formData(),
                        request.materials() == null ? null
                                : request.materials().stream().map(SignupController::toCommand).toList()));
        return R.ok(toRecordVo(view));
    }

    /** API-C-025：我的报名记录。 */
    @GetMapping("/signup-records")
    @Operation(summary = "我的报名记录",
            description = "status / signupItemId 可选；退回后未超次数可重新提交")
    public R<PageVo<SignupRecordVo>> myRecords(@RequestParam(required = false) String status,
                                               @RequestParam(required = false) Long signupItemId,
                                               PageQuery query) {
        var page = signupSubmitService.pageRecords(CSecurityUtils.currentUserId(), status,
                signupItemId, query);
        return R.ok(PageVo.of(page.getRecords().stream()
                .map(SignupController::toRecordVo).toList(),
                page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** API-C-026：报名状态统计。 */
    @GetMapping("/signup-records/summary")
    @Operation(summary = "报名状态统计", description = "申请中 / 已通过 / 已退回 / 未通过 / 已签到")
    public R<SignupSummaryVo> summary() {
        SignupSummaryView v = signupSubmitService.summary(CSecurityUtils.currentUserId());
        return R.ok(new SignupSummaryVo(v.all(), v.pending(), v.approved(),
                v.returned(), v.rejected(), v.checkedIn()));
    }

    /** API-C-027：报名详情（含表单值与材料；越权按 40714）。 */
    @GetMapping("/signup-records/{id}")
    @Operation(summary = "报名详情",
            description = "含 form_data 与材料元信息；审核意见仅退回/未通过时返回")
    public R<SignupRecordVo> detail(@PathVariable Long id) {
        return R.ok(toRecordVo(
                signupSubmitService.detail(CSecurityUtils.currentUserId(), id)));
    }

    /**
     * API-C-103：退回后重新提交（契约 §6）。
     *
     * <p>只有 {@code RETURNED} 能重提，且受 {@code signup.max_resubmit} 次数限制，
     * 判定全在领域层（见 {@link SignupSubmitService#resubmit}），本类不做前置校验。
     */
    @PutMapping("/signup-records/{id}")
    @Operation(summary = "重新提交报名",
            description = "仅 RETURNED 可重提；超出次数上限返回 40703；非 RETURNED 返回 40702")
    public R<SignupRecordVo> resubmit(@PathVariable Long id,
                                      @Valid @RequestBody SignupResubmitRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        return R.ok(toRecordVo(signupSubmitService.resubmit(userId, id, request.formData())));
    }

    /**
     * API-C-104：现场自助签到（契约 §6）。
     *
     * <p>前置：{@code checked_in = 0} 且 {@code APPROVED}；重复签到返回 40701。
     */
    @PostMapping("/signup-records/{id}/checkin")
    @Operation(summary = "自助签到",
            description = "需登录；仅 APPROVED 可签到；重复签到返回 40701")
    public R<SignupCheckinVo> checkin(@PathVariable Long id) {
        Long userId = CSecurityUtils.currentUserId();
        com.manzhan.domain.signup.model.SignupCheckinView v =
                signupSubmitService.checkin(userId, id);
        return R.ok(new SignupCheckinVo(v.signupRecordId(), v.checkedIn(),
                v.checkinTime(), v.checkinType()));
    }

    // ==================== 转换 ====================

    private static SignupItemVo toItemVo(SignupItemView v) {
        return new SignupItemVo(v.signupItemId(), v.eventId(), v.name(), v.coverUrl(),
                v.description(), v.requireRealname(), v.requireMaterial(), v.materialDesc(),
                v.quota(), v.approvedCount(), v.remainingQuota(), v.signupStartTime(),
                v.signupEndTime(), v.status(), v.signing(), parseFormSchema(v.formSchema()));
    }

    // ==================== formSchema 解析与归一化（契约 §5.6） ====================

    /**
     * 库内原始 form_schema JSON → 契约 §5.6 的字段定义数组。
     *
     * <p>归一化规则：
     * <ul>
     *   <li>存量/管理端旧约定 {@code {"field":"x","type":"input"}} 归一为
     *       {@code {"fieldKey":"x","fieldType":"TEXT"}}，其余键（label/required/options/
     *       placeholder/maxLength/maxCount）原样保留；</li>
     *   <li>已含 {@code fieldKey} 的新约定元素原样透传，不做改写；</li>
     *   <li>type 值映射：input/text→TEXT、textarea→TEXTAREA、number→NUMBER、
     *       date→DATE、select→SELECT、multi_select/multiselect→MULTI_SELECT、
     *       image→IMAGE、file→FILE，未知类型按 TEXT 兜底。</li>
     * </ul>
     *
     * <p>空/空白/非法 JSON 一律返回空数组——schema 缺失只影响动态字段渲染，
     * 绝不能让报名列表接口整体失败。
     */
    private static List<Map<String, Object>> parseFormSchema(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<Map<String, Object>> parsed;
        try {
            parsed = OBJECT_MAPPER.readValue(raw,
                    OBJECT_MAPPER.getTypeFactory().constructCollectionType(List.class, Map.class));
        } catch (Exception ex) {
            log.warn("[signup] form_schema 解析失败，按空表单下发：{}", ex.getMessage());
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>(parsed.size());
        for (Map<String, Object> element : parsed) {
            if (element == null) {
                continue;
            }
            if (element.get("fieldKey") != null) {
                // 新约定：原样透传，保持管理端配置语义
                result.add(element);
                continue;
            }
            Map<String, Object> normalized = new LinkedHashMap<>(element);
            normalized.remove("field");
            normalized.remove("type");
            Object key = element.get("field");
            if (key instanceof String s && !s.isBlank()) {
                normalized.put("fieldKey", s);
            } else {
                continue; // 无键名的字段前端无法渲染，直接丢弃
            }
            Object type = element.get("type");
            normalized.put("fieldType",
                    type instanceof String t ? normalizeFieldType(t) : "TEXT");
            result.add(normalized);
        }
        return result;
    }

    /** 旧约定 type 值 → 契约 fieldType 值。 */
    private static String normalizeFieldType(String type) {
        return switch (type.toLowerCase()) {
            case "textarea" -> "TEXTAREA";
            case "number" -> "NUMBER";
            case "date" -> "DATE";
            case "select" -> "SELECT";
            case "multi_select", "multiselect" -> "MULTI_SELECT";
            case "image" -> "IMAGE";
            case "file" -> "FILE";
            // input / text / checkbox 等未知类型一律按 TEXT 兜底
            default -> "TEXT";
        };
    }

    // ==================== formData 解析（契约 §5.6 C-027） ====================

    /**
     * 库内原始 {@code form_data} JSON 文本 → 契约 §5.6 的表单值对象。
     *
     * <p>C-024 按约定发送 JSON 字符串（{@code SignupSubmitRequest.formData} 为 String），
     * 库内也以字符串存储；详情与提交结果必须解析成对象下发，否则前端
     * {@code formData[fieldKey]} 只能拿到 {@code undefined}。
     *
     * <p>空 / 非法 JSON 一律回退为空对象 —— 一条脏数据不能让整个详情接口失败。
     */
    private static Map<String, Object> parseFormData(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = OBJECT_MAPPER.readValue(raw,
                    OBJECT_MAPPER.getTypeFactory()
                            .constructMapType(Map.class, String.class, Object.class));
            return parsed == null ? Map.of() : parsed;
        } catch (Exception ex) {
            log.warn("[signup] form_data 解析失败，按空表单下发：{}", ex.getMessage());
            return Map.of();
        }
    }

    private static SignupSubmitCommand.MaterialCommand toCommand(MaterialDto dto) {
        return new SignupSubmitCommand.MaterialCommand(dto.materialType(), dto.materialName(),
                dto.fileUrl(), dto.fileName(), dto.fileSize(), dto.fileType(), dto.sort());
    }

    private static SignupRecordVo toRecordVo(SignupRecordView v) {
        return new SignupRecordVo(v.signupRecordId(), v.signupNo(), v.signupItemId(),
                v.itemName(), v.eventId(), v.eventTitle(), v.eventCoverUrl(), v.signupTime(),
                v.status(), v.statusText(), v.auditOpinion(), v.auditTime(), v.returnCount(),
                v.canResubmit(), v.checkedIn(), v.checkinTime(), v.realnameMask(),
                v.notifyStatus(),
                // 列表不返回 formData（null），详情把库内 JSON 字符串解析为对象
                v.formData() == null ? null : parseFormData(v.formData()),
                // formSchema 同样仅详情下发；复用 C-023 的归一化逻辑，前端可直接按 label 渲染
                v.formSchema() == null ? null : parseFormSchema(v.formSchema()),
                v.materials() == null ? null : v.materials().stream()
                        .map(m -> new SignupRecordVo.MaterialVo(m.materialId(),
                                m.materialType(), m.materialName(), m.fileName(),
                                m.fileSize(), m.fileType()))
                        .toList());
    }
}