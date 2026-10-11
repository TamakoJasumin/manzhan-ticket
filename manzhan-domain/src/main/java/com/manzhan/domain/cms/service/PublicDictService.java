package com.manzhan.domain.cms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.domain.cms.entity.PublicDictData;
import com.manzhan.domain.cms.mapper.PublicDictDataMapper;
import com.manzhan.domain.cms.model.PublicDictView;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * C 端字典读出口（API-C-116）。
 *
 * <p><b>为什么不是复用管理端的 {@code DictService}</b>：它在
 * {@code com.manzhan.domain.admin.service}，被 C 端的组件扫描排除
 * （{@code domain.admin..*}），且其 Mapper 在 {@code domain.admin.mapper}
 * （不在 C 端 {@code @MapperScan} 白名单）。给 admin 包开例外会破坏
 * 「C 端禁止访问管理端资源」这条启动期事实，故按既有范式新建共享读出口
 * （与 {@link PublicCmsService}、{@code domain.marketing} 同套路）。
 *
 * <p><b>只读</b>：字典的唯一写入方是管理端，本类不提供任何写方法。
 */
@Service
public class PublicDictService {

    private final PublicDictDataMapper publicDictDataMapper;

    public PublicDictService(PublicDictDataMapper publicDictDataMapper) {
        this.publicDictDataMapper = publicDictDataMapper;
    }

    /**
     * 按字典编码取启用中的字典项。
     *
     * <p><b>编码不存在时返回空列表而不是抛错</b>：字典是「前端下拉/标签文案的统一来源」，
     * 属于展示增强。某个编码尚未在管理端录入时，让页面正常渲染（下拉为空）
     * 比整个接口 500 更合理 —— 否则运营漏配一个字典就会让用户打不开页面。
     *
     * @param dictCode 字典编码
     * @return 字典视图；无数据时 {@code items} 为空列表（永不为 null）
     */
    public PublicDictView dict(String dictCode) {
        if (dictCode == null || dictCode.isBlank()) {
            return new PublicDictView(dictCode, List.of());
        }
        List<PublicDictData> rows = publicDictDataMapper.selectList(
                new LambdaQueryWrapper<PublicDictData>()
                        .eq(PublicDictData::getDictCode, dictCode.trim())
                        .eq(PublicDictData::getStatus, PublicDictData.STATUS_ENABLED)
                        .orderByAsc(PublicDictData::getSort)
                        .orderByAsc(PublicDictData::getId));
        List<PublicDictView.DictItem> items = rows.stream()
                .map(r -> new PublicDictView.DictItem(r.getValue(), r.getLabel()))
                .toList();
        return new PublicDictView(dictCode.trim(), items);
    }
}
