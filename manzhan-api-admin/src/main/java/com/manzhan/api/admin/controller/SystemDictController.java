package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.entity.DictData;
import com.manzhan.domain.admin.entity.DictType;
import com.manzhan.domain.admin.service.DictService;
import com.manzhan.domain.dict.DictEntry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统管理 · 数据字典（SYS-20 ~ SYS-22，ADM-A07）。
 *
 * <p>错误码 40068/40069/40070/40073/40074 为契约未登记的实现补充（见 DictService 类注释）。
 * 字典列表/项直接返回实体（字段与 schema 一致）；渲染用的批量读（API-SYS-24）
 * 返回 {@link DictItemVo} —— 它来自缓存快照，没有 id / version。
 */
@RestController
@RequestMapping("/api/admin/system/dicts")
@Tag(name = "系统管理 · 数据字典", description = "字典类型/字典项维护")
public class SystemDictController {

    private final DictService dictService;

    public SystemDictController(DictService dictService) {
        this.dictService = dictService;
    }

    // ==================== 字典类型 ====================

    /** API-SYS-20 字典类型列表（分页）。 */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:system:dict:view')")
    @Operation(summary = "字典类型列表", description = "keyword 匹配编码/名称")
    public R<PageResult<DictType>> types(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            PageQuery query) {
        var page = dictService.pageTypes(keyword, status, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** SYS-22：新增字典类型。 */
    @PostMapping
    @PreAuthorize("@admAuth.has('adm:system:dict:edit')")
    @OperationLog(module = "系统管理", action = "新增字典类型", targetType = "dict_type")
    @Operation(summary = "新增字典类型", description = "dictCode 全局唯一（小写字母开头的字母/数字/下划线）")
    public R<Map<String, Long>> createType(@Valid @RequestBody DictTypeRequest request) {
        Long id = dictService.createType(SecurityUtils.currentPrincipal().adminId(),
                request.dictCode(), request.dictName(), request.remark(), request.status());
        return R.ok(Map.of("id", id));
    }

    /** SYS-22：编辑字典类型（dictCode 不可改）。 */
    @PutMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:system:dict:edit')")
    @OperationLog(module = "系统管理", action = "编辑字典类型", targetType = "dict_type")
    @Operation(summary = "编辑字典类型", description = "dictCode 不可修改；内置字典不可停用")
    public R<Void> updateType(@PathVariable Long id, @Valid @RequestBody DictTypeUpdateRequest request) {
        dictService.updateType(SecurityUtils.currentPrincipal().adminId(), id,
                request.dictName(), request.remark(), request.status(), request.version());
        return R.ok();
    }

    /** SYS-22：删除字典类型（内置 / 有字典项时拒绝）。 */
    @DeleteMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:system:dict:edit')")
    @OperationLog(module = "系统管理", action = "删除字典类型", targetType = "dict_type")
    @Operation(summary = "删除字典类型", description = "系统内置或仍有字典项的类型不可删除")
    public R<Void> deleteType(@PathVariable Long id) {
        dictService.deleteType(id);
        return R.ok();
    }

    // ==================== 字典项 ====================

    /** API-SYS-21 字典项列表（按 dictCode，sort 升序，不分页）。 */
    @GetMapping("/{dictCode}/items")
    @PreAuthorize("@admAuth.has('adm:system:dict:view')")
    @Operation(summary = "字典项列表", description = "按字典编码查全量项，sort 升序")
    public R<List<DictData>> items(@PathVariable String dictCode) {
        return R.ok(dictService.itemsOf(dictCode));
    }

    /**
     * API-SYS-24：<b>批量</b>取多个字典编码的渲染用数据。
     *
     * <p><b>为什么要批量</b>：管理端单个列表页要同时渲染订单状态、票券状态、
     * 退款状态、报名状态等七八组标签，逐个调 {@code /{dictCode}/items}
     * 就是七八次往返；本接口一次拿回全部。
     *
     * <p><b>与 API-SYS-21 的分工</b>：21 是「字典维护页」用的，要全字段
     * （id / version / 停用项都在，直查不走缓存）；23 是「业务页面渲染」用的，
     * 只要文案 / 排序 / 标签色，走缓存快照。前端接入字典时<b>一律用 23</b>。
     *
     * <p><b>路径形状刻意是 {@code /dicts/batch} 而不是 {@code /dicts/{dictCode}/batch}</b>：
     * 后者的字面量 {@code batch} 会被 {@code {dictCode}} 变量吞掉，
     * 语义上与真实字典编码无法区分 —— 这正是 API-SYS-22 踩过的同一个坑
     * （字典项删除曾误写成 {@code /{id}/items}）。Spring 对字面量路径的匹配优先级
     * 高于变量路径，故 {@code GET /dicts/batch} 会正确命中本方法而非
     * {@code /{dictCode}/items}。
     */
    @GetMapping("/batch")
    @PreAuthorize("@admAuth.has('adm:system:dict:view')")
    @Operation(summary = "批量字典项（渲染用）",
            description = "codes 为逗号分隔的字典编码；返回 dictCode → 启用中的项（sort 升序）；未知编码返回空数组")
    public R<Map<String, List<DictItemVo>>> batch(@RequestParam String codes) {
        List<String> requested = Arrays.stream(codes.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        Map<String, List<DictEntry>> raw = dictService.itemsForRender(requested);
        Map<String, List<DictItemVo>> body = new LinkedHashMap<>();
        raw.forEach((code, items) -> body.put(code, items.stream()
                .map(e -> new DictItemVo(e.value(), e.label(), e.sort(), e.cssClass()))
                .toList()));
        return R.ok(body);
    }

    /**
     * 渲染用字典项视图（API-SYS-24）。
     *
     * <p><b>刻意不返回 {@code id} / {@code version}</b>：渲染用数据来自缓存快照，
     * 快照里没有这两列（见 {@code DictEntry}）；返回它们反而会让调用方
     * 误以为拿到的 id 可以直接用于写操作，而那会打到一条可能已过期的行上。
     */
    public record DictItemVo(String value, String label, Integer sort, String cssClass) {
    }

    /** SYS-22：新增字典项。 */
    @PostMapping("/{dictCode}/items")
    @PreAuthorize("@admAuth.has('adm:system:dict:edit')")
    @OperationLog(module = "系统管理", action = "新增字典项", targetType = "dict_data")
    @Operation(summary = "新增字典项", description = "(dictCode, value) 唯一")
    public R<Map<String, Long>> createItem(@PathVariable String dictCode,
                                           @Valid @RequestBody DictDataRequest request) {
        Long id = dictService.createItem(SecurityUtils.currentPrincipal().adminId(), dictCode,
                request.label(), request.value(), request.sort(), request.cssClass(),
                request.remark(), request.status());
        return R.ok(Map.of("id", id));
    }

    /** SYS-22：编辑字典项。 */
    @PutMapping("/items/{id}")
    @PreAuthorize("@admAuth.has('adm:system:dict:edit')")
    @OperationLog(module = "系统管理", action = "编辑字典项", targetType = "dict_data")
    @Operation(summary = "编辑字典项", description = "value 变更仍需满足 (dictCode, value) 唯一；version 乐观锁")
    public R<Void> updateItem(@PathVariable Long id, @Valid @RequestBody DictDataUpdateRequest request) {
        dictService.updateItem(SecurityUtils.currentPrincipal().adminId(), id,
                request.label(), request.value(), request.sort(), request.cssClass(),
                request.remark(), request.status(), request.version());
        return R.ok();
    }

    /** SYS-22：删除字典项（内置项拒绝）。 */
    @DeleteMapping("/items/{id}")
    @PreAuthorize("@admAuth.has('adm:system:dict:edit')")
    @OperationLog(module = "系统管理", action = "删除字典项", targetType = "dict_data")
    @Operation(summary = "删除字典项", description = "系统内置字典项不可删除")
    public R<Void> deleteItem(@PathVariable Long id) {
        dictService.deleteItem(id);
        return R.ok();
    }

    // ==================== 请求体 ====================

    @SuppressWarnings("unused")
    record DictTypeRequest(
            @NotBlank(message = "请输入字典编码") String dictCode,
            @NotBlank(message = "请输入字典名称") String dictName,
            String remark,
            String status) {
    }

    @SuppressWarnings("unused")
    record DictTypeUpdateRequest(
            @NotBlank(message = "请输入字典名称") String dictName,
            String remark,
            String status,
            Long version) {
    }

    @SuppressWarnings("unused")
    record DictDataRequest(
            @NotBlank(message = "请输入展示名") String label,
            @NotBlank(message = "请输入存储值") String value,
            Integer sort,
            String cssClass,
            String remark,
            String status) {
    }

    @SuppressWarnings("unused")
    record DictDataUpdateRequest(
            @NotBlank(message = "请输入展示名") String label,
            @NotBlank(message = "请输入存储值") String value,
            Integer sort,
            String cssClass,
            String remark,
            String status,
            Long version) {
    }
}
