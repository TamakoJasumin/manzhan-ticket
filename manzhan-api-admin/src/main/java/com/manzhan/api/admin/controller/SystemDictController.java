package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.entity.DictData;
import com.manzhan.domain.admin.entity.DictType;
import com.manzhan.domain.admin.service.DictService;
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

import java.util.List;
import java.util.Map;

/**
 * 系统管理 · 数据字典（SYS-20 ~ SYS-22，ADM-A07）。
 *
 * <p>错误码 40068/40069/40070 为契约未登记的实现补充（见 DictService 类注释）。
 * 字典列表/项直接返回实体（字段与 schema 一致）。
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
