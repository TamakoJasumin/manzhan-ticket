package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.entity.DictData;
import com.manzhan.domain.admin.entity.DictType;
import com.manzhan.domain.admin.error.AdminErrorCode;
import com.manzhan.domain.admin.mapper.DictDataMapper;
import com.manzhan.domain.admin.mapper.DictTypeMapper;
import com.manzhan.domain.dict.DictCacheSupport;
import com.manzhan.domain.dict.DictEntry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 数据字典领域服务（SYS-20 ~ SYS-22，ADM-A07）。
 *
 * <p>契约 §4.2 只给了一句话级定义（无独立 §5 小节），以下口径按 schema 约束实现：
 * <ul>
 *   <li>{@code dict_code} 全局唯一（uk_dict_type_code），且作为 dict_data 的冗余关联键；
 *       命名规范为 {@code {表名}_{列名}}（下划线），粒度严格等于「一张表的一个列」，
 *       <b>不可合并两个语义不同的域</b>——status-map.ts 文件头记录了三处真实的
 *       「同值不同语义色」冲突（CLOSED 订单灰/报名红、APPROVED 报名绿/退款青、
 *       REFUNDED 订单红/退款绿），拍平成一张大表会串色；</li>
 *   <li>字典项 (dict_code, value) 唯一（uk_dict_data_code_value）；</li>
 *   <li>系统内置字典（is_system=1）禁止删除与停用；</li>
 *   <li><b>系统内置字典项的 {@code value} 禁止修改</b>——字典管文案不管值域，
 *       value 一旦入库就是历史事实（见 {@link AdminErrorCode#DICT_VALUE_IMMUTABLE}）；</li>
 *   <li>字典类型下仍有字典项时禁止删除（先删项）。</li>
 * </ul>
 * 新增错误码 40068/40069/40070/40073/40074（契约未登记，交付时需回补契约文档）。
 *
 * <p><b>字典的定位</b>：前端下拉与标签文案的<b>运行时来源</b>，运营可改
 * label / sort / css_class / status；但<b>不是值域的运行时配置</b>——
 * 业务逻辑读的是代码里的字符串常量，改字典的 value 不会让业务识别新值。
 */
@Service
public class DictService {

    /** 字典编码规则：小写字母开头的字母/数字/下划线（如 order_status） */
    private static final Pattern DICT_CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");

    /**
     * {@code css_class} 白名单：Arco {@code <a-tag>} 的 13 个合法色相名。
     *
     * <p>⚠️ 这份名单必须与 admin-web 的 {@code TagColor} 联合类型逐条一致
     * （{@code src/utils/status-map.ts} 的 TAG_COLOR_WHITELIST）。
     * Arco 把 color 当<b>类名片段</b>拼接（{@code class="arco-tag arco-tag-{color}"}），
     * 不在名单里的值不会报错、只会静默渲染成无背景空白块。
     * 后端在此拦截是为了把「看不见的问题」变成「看得见的报错」——
     * 运营在字典页填一个 success 应当立刻收到 40072，而不是上线后才发现标签没颜色。
     *
     * <p>依据：{@code node_modules/@arco-design/web-vue/es/tag/interface.d.ts} 的 TAG_COLORS。
     */
    private static final Set<String> CSS_CLASS_WHITELIST = Set.of(
            "red", "orangered", "orange", "gold", "lime", "green", "cyan",
            "blue", "arcoblue", "purple", "pinkpurple", "magenta", "gray");

    private final DictTypeMapper dictTypeMapper;
    private final DictDataMapper dictDataMapper;
    private final DictCacheSupport dictCacheSupport;

    public DictService(DictTypeMapper dictTypeMapper, DictDataMapper dictDataMapper,
                       DictCacheSupport dictCacheSupport) {
        this.dictTypeMapper = dictTypeMapper;
        this.dictDataMapper = dictDataMapper;
        this.dictCacheSupport = dictCacheSupport;
    }

    // ==================== 字典类型（SYS-20 + SYS-22 一半） ====================

    /** SYS-20：字典类型分页。 */
    public Page<DictType> pageTypes(String keyword, String status, PageQuery query) {
        LambdaQueryWrapper<DictType> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(DictType::getDictCode, keyword)
                    .or().like(DictType::getDictName, keyword));
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(DictType::getStatus, status);
        }
        wrapper.orderByAsc(DictType::getDictCode);
        return dictTypeMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    @Transactional
    public Long createType(Long operatorId, String dictCode, String dictName,
                           String remark, String status) {
        if (!DICT_CODE_PATTERN.matcher(dictCode).matches()) {
            throw new BizException(40002, "字典编码须为小写字母开头的字母/数字/下划线组合");
        }
        assertCodeFree(dictCode);
        DictType type = new DictType();
        type.setDictCode(dictCode);
        type.setDictName(dictName);
        type.setIsSystem(false);
        type.setStatus(status == null || status.isBlank() ? DictType.STATUS_ENABLED : status);
        type.setRemark(remark);
        type.setCreatedBy(operatorId);
        type.setUpdatedBy(operatorId);
        dictTypeMapper.insert(type);
        return type.getId();
    }

    @Transactional
    public void updateType(Long operatorId, Long id, String dictName, String remark,
                           String status, Long version) {
        DictType type = requireType(id);
        if (type.isSystemDict() && DictType.STATUS_ENABLED.equals(type.getStatus())
                && "DISABLED".equals(status)) {
            throw new BizException(AdminErrorCode.DICT_SYSTEM_PROTECTED);
        }
        type.setDictName(dictName);
        type.setRemark(remark);
        type.setStatus(status);
        type.setVersion(version);
        type.setUpdatedBy(operatorId);
        if (dictTypeMapper.updateById(type) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
    }

    @Transactional
    public void deleteType(Long id) {
        DictType type = requireType(id);
        if (type.isSystemDict()) {
            throw new BizException(AdminErrorCode.DICT_SYSTEM_PROTECTED);
        }
        Long items = dictDataMapper.selectCount(
                new LambdaQueryWrapper<DictData>().eq(DictData::getDictTypeId, id));
        if (items != null && items > 0) {
            throw new BizException(AdminErrorCode.DICT_IN_USE);
        }
        dictTypeMapper.deleteById(id); // 逻辑删除
        // 类型被删后其编码不再对前端可用，即便此刻它的字典项已被清空，
        // 快照里残留的旧数据也应立即收敛掉（否则删完类型还能再拉到一批旧项）。
        evictDictCache("删除字典类型：" + type.getDictCode());
    }

    // ==================== 字典项（SYS-21 + SYS-22 另一半） ====================

    /** SYS-21：某字典编码下的全部字典项（按 sort 升序）。 */
    public List<DictData> itemsOf(String dictCode) {
        requireTypeByCode(dictCode);
        return dictDataMapper.selectList(
                new LambdaQueryWrapper<DictData>()
                        .eq(DictData::getDictCode, dictCode)
                        .orderByAsc(DictData::getSort)
                        .orderByAsc(DictData::getId));
    }

    /**
     * 批量取多个字典编码的渲染用数据（API-SYS-23）。
     *
     * <p><b>与 {@link #itemsOf} 的分工</b>：{@code itemsOf} 服务「字典维护」页，
     * 要全字段（含 id / version 供乐观锁与删除定位），且要看到停用项以便重新启用，
     * 故<b>直查不走缓存</b>；本方法服务「业务页面渲染」，只要文案 / 排序 / 标签色，
     * 走 {@link DictCacheSupport} 快照。一句话：<b>维护要真值、渲染要快</b>。
     *
     * <p><b>未知编码不报错</b>（返回空列表而非 400）：字典缺失应让页面正常降级，
     * 而不是整个列表接口挂掉——这与前端「字典优先、本地兜底」的渲染策略配套。
     *
     * @param dictCodes 字典编码列表；null / 空返回空 Map
     * @return dictCode → 启用中的渲染数据；<b>返回的 Map 与 List 不可变</b>
     */
    public Map<String, List<DictEntry>> itemsForRender(List<String> dictCodes) {
        if (dictCodes == null || dictCodes.isEmpty()) {
            return Map.of();
        }
        Map<String, List<DictEntry>> result = new LinkedHashMap<>();
        for (String code : dictCodes) {
            if (code == null || code.isBlank()) {
                continue;
            }
            String trimmed = code.trim();
            if (!result.containsKey(trimmed)) {
                result.put(trimmed, dictCacheSupport.entriesOf(trimmed, this::loadAllForRender));
            }
        }
        return Map.copyOf(result);
    }

    /**
     * 回源：查全表启用中的字典项，交给缓存层分组。
     *
     * <p><b>不按编码过滤</b>：快照是全量的，一次回源供所有编码共享；
     * 若这里按单个编码查，每次 miss 都要把整表拉一遍再丢掉大部分。
     *
     * <p><b>入参被忽略</b>，只为满足 {@code Function} 签名。
     */
    private List<DictEntry> loadAllForRender(String ignored) {
        List<DictData> rows = dictDataMapper.selectList(
                new LambdaQueryWrapper<DictData>()
                        .eq(DictData::getStatus, DictData.STATUS_ENABLED)
                        .orderByAsc(DictData::getSort)
                        .orderByAsc(DictData::getId));
        List<DictEntry> entries = new ArrayList<>(rows.size());
        for (DictData row : rows) {
            entries.add(new DictEntry(row.getDictCode(), row.getValue(), row.getLabel(),
                    row.getSort(), row.getCssClass()));
        }
        return entries;
    }

    @Transactional
    public Long createItem(Long operatorId, String dictCode, String label, String value,
                           Integer sort, String cssClass, String remark, String status) {
        DictType type = requireTypeByCode(dictCode);
        assertValueFree(dictCode, value, null);
        assertCssClassValid(cssClass);
        DictData item = new DictData();
        item.setDictCode(dictCode);
        item.setDictTypeId(type.getId());
        item.setLabel(label);
        item.setValue(value);
        item.setSort(sort == null ? 0 : sort);
        item.setCssClass(cssClass);
        item.setIsSystem(false);
        item.setStatus(status == null || status.isBlank() ? DictType.STATUS_ENABLED : status);
        item.setRemark(remark);
        item.setCreatedBy(operatorId);
        item.setUpdatedBy(operatorId);
        dictDataMapper.insert(item);
        evictDictCache("新增字典项：" + dictCode + "." + value);
        return item.getId();
    }

    @Transactional
    public void updateItem(Long operatorId, Long id, String label, String value,
                           Integer sort, String cssClass, String remark, String status,
                           Long version) {
        DictData item = requireItem(id);
        // ★ 内置字典项的 value 锁死：value 是业务表的实际存储值，
        //   改它等于让历史数据变成孤儿（业务代码读常量，字典改了它也不认识）。
        //   要调整用户看到的说法，请改 label —— 那是字典真正该管的东西。
        if (Boolean.TRUE.equals(item.getIsSystem())
                && value != null && !value.equals(item.getValue())) {
            throw new BizException(AdminErrorCode.DICT_VALUE_IMMUTABLE);
        }
        assertValueFree(item.getDictCode(), value, id);
        assertCssClassValid(cssClass);
        item.setLabel(label);
        item.setValue(value);
        item.setSort(sort);
        item.setCssClass(cssClass);
        item.setRemark(remark);
        item.setStatus(status);
        item.setVersion(version);
        item.setUpdatedBy(operatorId);
        if (dictDataMapper.updateById(item) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
        evictDictCache("编辑字典项：" + item.getDictCode() + "." + item.getValue());
    }

    @Transactional
    public void deleteItem(Long id) {
        DictData item = requireItem(id);
        if (Boolean.TRUE.equals(item.getIsSystem())) {
            throw new BizException(AdminErrorCode.DICT_SYSTEM_PROTECTED);
        }
        dictDataMapper.deleteById(id); // 逻辑删除
        evictDictCache("删除字典项：" + item.getDictCode() + "." + item.getValue());
    }

    // ==================== 内部工具 ====================

    /**
     * 字典写库后失效缓存并广播（管理端是唯一写入方，故失效点只有这里）。
     *
     * <p>广播走 Redisson RTopic 而非 Spring 事件：管理端与 C 端是两个独立进程，
     * 各自持有自己的本地快照，{@code ApplicationEventPublisher} 只在单 JVM 内有效。
     * 广播失败不阻断业务——{@link DictCacheSupport} 的 60s TTL 会兜底收敛。
     *
     * <p>类型的新增 / 改名本身不改变任何字典项，故<b>不</b>触发失效；
     * 但删除类型会连带其字典项不可见，故 deleteType 也要调。
     */
    private void evictDictCache(String reason) {
        dictCacheSupport.evictAndPublish(reason);
    }

    private DictType requireType(Long id) {
        DictType type = dictTypeMapper.selectById(id);
        if (type == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return type;
    }

    private DictType requireTypeByCode(String dictCode) {
        DictType type = dictTypeMapper.selectOne(
                new LambdaQueryWrapper<DictType>().eq(DictType::getDictCode, dictCode));
        if (type == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return type;
    }

    private DictData requireItem(Long id) {
        DictData item = dictDataMapper.selectById(id);
        if (item == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return item;
    }

    private void assertCodeFree(String dictCode) {
        Long count = dictTypeMapper.selectCount(
                new LambdaQueryWrapper<DictType>().eq(DictType::getDictCode, dictCode));
        if (count != null && count > 0) {
            throw new BizException(AdminErrorCode.DICT_DUPLICATED);
        }
    }

    private void assertValueFree(String dictCode, String value, Long excludeId) {
        Long count = dictDataMapper.selectCount(
                new LambdaQueryWrapper<DictData>()
                        .eq(DictData::getDictCode, dictCode)
                        .eq(DictData::getValue, value)
                        .ne(excludeId != null, DictData::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(AdminErrorCode.DICT_DUPLICATED);
        }
    }

    /**
     * 校验 {@code css_class} 落在 Arco 13 色相名白名单内。
     *
     * <p>空值一律放行——非状态类字典项（原因类型 / 位置 / 绑定方式等）本就没有
     * 「状态色」语义，css_class 留空是正确的，不该被拦。
     */
    private void assertCssClassValid(String cssClass) {
        if (cssClass == null || cssClass.isBlank()) {
            return;
        }
        if (!CSS_CLASS_WHITELIST.contains(cssClass.trim())) {
            throw new BizException(AdminErrorCode.DICT_CSS_CLASS_INVALID);
        }
    }
}
