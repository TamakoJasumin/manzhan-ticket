package com.manzhan.domain.cms.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.domain.cms.entity.PublicDictData;
import com.manzhan.domain.cms.mapper.PublicDictDataMapper;
import com.manzhan.domain.cms.model.PublicDictView;
import com.manzhan.domain.dict.DictCacheSupport;
import com.manzhan.domain.dict.DictEntry;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * C 端字典读出口（API-C-116 单个 / API-C-117 批量）。
 *
 * <p><b>为什么不是复用管理端的 {@code DictService}</b>：它在
 * {@code com.manzhan.domain.admin.service}，被 C 端的组件扫描排除
 * （{@code domain.admin..*}），且其 Mapper 在 {@code domain.admin.mapper}
 * （不在 C 端 {@code @MapperScan} 白名单）。给 admin 包开例外会破坏
 * 「C 端禁止访问管理端资源」这条启动期事实，故按既有范式新建共享读出口
 * （与 {@link PublicCmsService}、{@code domain.marketing} 同套路）。
 *
 * <p><b>只读</b>：字典的唯一写入方是管理端，本类不提供任何写方法。
 *
 * <p><b>缓存</b>：读路径走 {@link DictCacheSupport}（本地快照 + 广播失效 + TTL 兜底）。
 * 小程序每个页面渲染都要取一次标签文案，不缓存等于每页一次全表扫。
 * 管理端改字典后广播失效，两端一起收敛——不需要 C 端做任何事。
 */
@Service
public class PublicDictService {

    private final PublicDictDataMapper publicDictDataMapper;
    private final DictCacheSupport dictCacheSupport;

    public PublicDictService(PublicDictDataMapper publicDictDataMapper,
                             DictCacheSupport dictCacheSupport) {
        this.publicDictDataMapper = publicDictDataMapper;
        this.dictCacheSupport = dictCacheSupport;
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
        List<PublicDictView.DictItem> items = enabledItems(dictCode);
        return new PublicDictView(dictCode == null ? "" : dictCode.trim(), items);
    }

    /**
     * 批量取多个字典编码（API-C-117）。
     *
     * <p><b>为什么必须有批量</b>：小程序首屏要同时渲染活动状态、票券状态、报名状态等
     * 七八组字典，逐个调单查接口就是七八次往返；批量一次拿回全部。
     *
     * <p><b>未知编码不报错</b>，与单查一致（见 {@link #dict}）；缺失的编码不会出现在返回 Map 里，
     * 前端读到 {@code undefined} 时按「空下拉」处理即可。
     *
     * <p><b>入参做了去重与顺序保持</b>：同一编码传两次只查一次，且返回 Map 的迭代顺序
     * 与首次出现顺序一致，便于前端与日志对照。
     *
     * @param dictCodes 字典编码列表；null / 空视为「不要任何字典」，返回空 Map
     * @return dictCode → 启用中的字典项；<b>返回的 Map 与 List 不可变</b>
     */
    public Map<String, List<PublicDictView.DictItem>> dictBatch(List<String> dictCodes) {
        if (dictCodes == null || dictCodes.isEmpty()) {
            return Map.of();
        }
        Map<String, List<PublicDictView.DictItem>> result = new LinkedHashMap<>();
        for (String code : dictCodes) {
            if (code == null || code.isBlank()) {
                continue;
            }
            String trimmed = code.trim();
            // 去重：同编码传多次只查一次（快照命中时无所谓，仍保持口径一致）
            if (!result.containsKey(trimmed)) {
                result.put(trimmed, enabledItems(trimmed));
            }
        }
        return Map.copyOf(result);
    }

    /**
     * 取某编码下的字典项（转成 C 端视图）。
     *
     * <p>启用的过滤发生在 loader 里（{@link #loadAll} 只查 {@code ENABLED}）：
     * C 端不该下发停用项，且管理端的「重新启用」走的是不走缓存的
     * {@code DictService#itemsOf}，两者不冲突。详见 {@link DictCacheSupport} 类注释。
     */
    private List<PublicDictView.DictItem> enabledItems(String dictCode) {
        if (dictCode == null || dictCode.isBlank()) {
            return List.of();
        }
        List<DictEntry> entries = dictCacheSupport.entriesOf(dictCode.trim(), this::loadAll);
        if (entries.isEmpty()) {
            return List.of();
        }
        List<PublicDictView.DictItem> items = new ArrayList<>(entries.size());
        for (DictEntry entry : entries) {
            items.add(new PublicDictView.DictItem(entry.value(), entry.label()));
        }
        return List.copyOf(items);
    }

    /**
     * 回源：查全表启用中的字典项，交给缓存层分组。
     *
     * <p><b>只查 ENABLED</b>：停用项对 C 端永远无意义，放进快照只会让缓存白白变大、
     * 让管理端的「重新启用」路径失效。
     *
     * <p>入参被忽略（缓存层的快照是全量的，按组查会退化成 N 次查库），
     * 参数只为满足 {@code Function} 签名。
     */
    private List<DictEntry> loadAll(String ignored) {
        List<PublicDictData> rows = publicDictDataMapper.selectList(
                new LambdaQueryWrapper<PublicDictData>()
                        .eq(PublicDictData::getStatus, PublicDictData.STATUS_ENABLED)
                        .orderByAsc(PublicDictData::getSort)
                        .orderByAsc(PublicDictData::getId));
        List<DictEntry> entries = new ArrayList<>(rows.size());
        for (PublicDictData row : rows) {
            entries.add(new DictEntry(row.getDictCode(), row.getValue(), row.getLabel(),
                    row.getSort(), row.getCssClass()));
        }
        return entries;
    }
}