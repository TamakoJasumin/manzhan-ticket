package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.cms.DictVo;
import com.manzhan.common.core.R;
import com.manzhan.domain.cms.model.PublicDictView;
import com.manzhan.domain.cms.service.PublicDictService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通用字典（契约 §6 API-C-116 单个 / API-C-125 批量）。
 *
 * <p><b>为什么单独一个控制器</b>：契约路径是 {@code /api/dict/{dictCode}}，
 * 而 {@code CmsController} 的基路径是 {@code /api/cms} —— 前缀不同，
 * 挂过去要么改基路径（影响既有 114/115）、要么写完整路径覆盖（破坏一致性）。
 *
 * <p><b>免登录</b>（2026-10-13 由「需登录」改为免登录，见 {@code SecurityConfig}
 * 的 {@code PUBLIC_GET_PATHS}）：小程序首屏的首页 / 活动列表 / 活动详情都要按
 * {@code event_status}、{@code ticket_status}、{@code signup_item_status} 渲染文案，
 * 要求登录就意味着<b>游客第一屏全是原始枚举值</b>（{@code ON_SALE} 而不是「已上架」）。
 * 这与 {@code /api/cms/config}、{@code /api/banners} 放行的理由同源：
 * 未登录用户同样需要看懂页面。
 *
 * <p><b>安全前提</b>：字典是纯展示元数据（label / sort / 标签色），
 * 不含任何用户数据，也不含 {@code remark} / {@code isSystem} 等内部字段；
 * 且本控制器<b>只有 GET、没有写端点</b>（唯一写入口在管理端 {@code /api/admin/system/dicts}），
 * 故免登录不会扩大任何数据面。
 *
 * <p><b>编码不存在时返回空列表而非 404</b>：理由见 {@link PublicDictService#dict} ——
 * 运营漏配一个字典不该让用户打不开页面。前端对该接口的容错口径是
 * 「失败时回落到本地兜底枚举表」，不阻断渲染。
 */
@RestController
@RequestMapping("/api/dict")
@Tag(name = "通用字典", description = "字典项查询（下拉 / 标签文案统一来源）")
public class DictController {

    private final PublicDictService publicDictService;

    public DictController(PublicDictService publicDictService) {
        this.publicDictService = publicDictService;
    }

    /**
     * API-C-116：取某个字典编码下的启用项。
     *
     * @param dictCode 字典编码（如 {@code ticket_status} / {@code realname_id_type}）
     */
    @GetMapping("/{dictCode}")
    @Operation(summary = "字典项",
            description = "免登录；按 sort 升序；编码不存在或无启用项时 items 为空数组（不报 404）")
    public R<DictVo> dict(@PathVariable String dictCode) {
        PublicDictView view = publicDictService.dict(dictCode);
        return R.ok(new DictVo(view.dictCode(), view.items().stream()
                .map(i -> new DictVo.DictItemVo(i.value(), i.label()))
                .toList()));
    }

    /**
     * API-C-125：<b>批量</b>取多个字典编码。
     *
     * <p><b>为什么必须有批量</b>：小程序首屏要同时渲染活动状态、票种状态、
     * 票券状态、报名状态等七八组文案，逐个调 116 就是七八次往返。
     * 本接口一次拿回全部，是「字典全局可用」能落地的前提。
     *
     * <p><b>路径形状是 {@code /api/dict}（无路径段）而不是 {@code /api/dict/{dictCode}/batch}</b>：
     * 后者会被 {@code {dictCode}} 变量吞掉、与 116 的语义无法区分。
     * Spring 对字面量路径的匹配优先级高于变量路径，
     * 故 {@code GET /api/dict?codes=a,b} 会正确命中本方法。
     *
     * <p><b>容错口径与 116 一致</b>：未知编码返回空数组而非 404；入参去重、保持首次出现顺序。
     *
     * @param codes 逗号分隔的字典编码；为空时返回空对象
     */
    @GetMapping
    @Operation(summary = "批量字典项",
            description = "免登录；codes 为逗号分隔的字典编码；返回 {dictCode: [{value,label}]}；未知编码返回空数组（不报 404）")
    public R<Map<String, List<DictVo.DictItemVo>>> batch(@RequestParam(required = false) String codes) {
        if (codes == null || codes.isBlank()) {
            return R.ok(Map.of());
        }
        List<String> requested = Arrays.stream(codes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        Map<String, List<PublicDictView.DictItem>> raw = publicDictService.dictBatch(requested);
        Map<String, List<DictVo.DictItemVo>> body = new LinkedHashMap<>();
        raw.forEach((code, items) -> body.put(code, items.stream()
                .map(i -> new DictVo.DictItemVo(i.value(), i.label()))
                .toList()));
        return R.ok(body);
    }
}