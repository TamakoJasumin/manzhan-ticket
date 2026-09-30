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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 数据字典领域服务（SYS-20 ~ SYS-22，ADM-A07）。
 *
 * <p>契约 §4.2 只给了一句话级定义（无独立 §5 小节），以下口径按 schema 约束实现：
 * <ul>
 *   <li>{@code dict_code} 全局唯一（uk_dict_type_code），且作为 dict_data 的冗余关联键；</li>
 *   <li>字典项 (dict_code, value) 唯一（uk_dict_data_code_value）；</li>
 *   <li>系统内置字典（is_system=1）禁止删除与停用；</li>
 *   <li>字典类型下仍有字典项时禁止删除（先删项）。</li>
 * </ul>
 * 新增错误码 40068/40069/40070（契约未登记，交付时需回补契约文档）。
 */
@Service
public class DictService {

    /** 字典编码规则：小写字母开头的字母/数字/下划线（如 order_status） */
    private static final Pattern DICT_CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");

    private final DictTypeMapper dictTypeMapper;
    private final DictDataMapper dictDataMapper;

    public DictService(DictTypeMapper dictTypeMapper, DictDataMapper dictDataMapper) {
        this.dictTypeMapper = dictTypeMapper;
        this.dictDataMapper = dictDataMapper;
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

    @Transactional
    public Long createItem(Long operatorId, String dictCode, String label, String value,
                           Integer sort, String cssClass, String remark, String status) {
        DictType type = requireTypeByCode(dictCode);
        assertValueFree(dictCode, value, null);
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
        return item.getId();
    }

    @Transactional
    public void updateItem(Long operatorId, Long id, String label, String value,
                           Integer sort, String cssClass, String remark, String status,
                           Long version) {
        DictData item = requireItem(id);
        assertValueFree(item.getDictCode(), value, id);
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
    }

    @Transactional
    public void deleteItem(Long id) {
        DictData item = requireItem(id);
        if (Boolean.TRUE.equals(item.getIsSystem())) {
            throw new BizException(AdminErrorCode.DICT_SYSTEM_PROTECTED);
        }
        dictDataMapper.deleteById(id); // 逻辑删除
    }

    // ==================== 内部工具 ====================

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
}
