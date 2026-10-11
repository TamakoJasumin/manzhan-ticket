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
import org.springframework.web.bind.annotation.RestController;

/**
 * 通用字典（契约 §6 API-C-116）。
 *
 * <p><b>为什么单独一个控制器</b>：契约路径是 {@code /api/dict/{dictCode}}，
 * 而 {@code CmsController} 的基路径是 {@code /api/cms} —— 前缀不同，
 * 挂过去要么改基路径（影响既有 114/115）、要么写完整路径覆盖（破坏一致性）。
 *
 * <p><b>需登录</b>：契约未把它列入免登录白名单，前端 {@code services/cms.js#dict}
 * 也没有 {@code skipAuth}。字典虽是展示增强，但内含票种类型、证件类型等业务枚举，
 * 不向匿名开放可避免被批量爬取用于构造枚举攻击面。
 *
 * <p><b>编码不存在时返回空列表而非 404</b>：理由见 {@link PublicDictService#dict} ——
 * 运营漏配一个字典不该让用户打不开页面。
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
     * @param dictCode 字典编码（如 {@code ticket_category} / {@code idcard_type}）
     */
    @GetMapping("/{dictCode}")
    @Operation(summary = "字典项",
            description = "需登录；按 sort 升序；编码不存在或无启用项时 items 为空数组（不报 404）")
    public R<DictVo> dict(@PathVariable String dictCode) {
        PublicDictView view = publicDictService.dict(dictCode);
        return R.ok(new DictVo(view.dictCode(), view.items().stream()
                .map(i -> new DictVo.DictItemVo(i.value(), i.label()))
                .toList()));
    }
}
