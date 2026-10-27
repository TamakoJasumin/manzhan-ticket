package com.manzhan.domain.field.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.field.entity.FieldArea;
import com.manzhan.domain.field.mapper.FieldAreaMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 现场入口 / 区域主数据（V2 · B2 的前置）。
 *
 * <h3>为什么限流必须先有这张表</h3>
 * 「按入口限流」如果让人手填字符串，很快就会出现「A1 口」「A1入口」「A1 号门」三种写法，
 * 统计聚不到一起、指令也没法按入口下发。主数据不是为了好看，是为了让指令有稳定的目标。
 *
 * <h3>删除用停用而不是物理删</h3>
 * 历史限流指令的 {@code area_ids} 指向这些行；物理删除会让「当时限的是哪个口」
 * 永久丢失。故只允许改成 {@code DISABLED}（{@link #disable}）。
 */
@Service
public class FieldAreaService {

    private final FieldAreaMapper areaMapper;

    public FieldAreaService(FieldAreaMapper areaMapper) {
        this.areaMapper = areaMapper;
    }

    public List<FieldArea> list(Long eventId) {
        LambdaQueryWrapper<FieldArea> w = new LambdaQueryWrapper<>();
        if (eventId != null) {
            w.eq(FieldArea::getEventId, eventId);
        }
        w.orderByAsc(FieldArea::getType).orderByAsc(FieldArea::getSort).orderByAsc(FieldArea::getId);
        return areaMapper.selectList(w);
    }

    /** 新建或改名。{@code id} 为空即新建。 */
    @Transactional(rollbackFor = Exception.class)
    public FieldArea save(Long id, Long eventId, String code, String name, String type,
                          Long parentId, Integer sort, Long operatorId) {
        if (eventId == null || code == null || code.isBlank() || name == null || name.isBlank()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR);
        }
        String areaType = FieldArea.TYPE_ENTRANCE.equals(type) || FieldArea.TYPE_AREA.equals(type)
                ? type : FieldArea.TYPE_ENTRANCE;

        FieldArea area;
        if (id == null) {
            area = new FieldArea();
            area.setEventId(eventId);
            area.setStatus(FieldArea.STATUS_ENABLED);
            area.setCreatedBy(operatorId);
        } else {
            area = areaMapper.selectById(id);
            if (area == null) {
                throw new BizException(CommonErrorCode.NOT_FOUND);
            }
        }
        area.setCode(code.trim());
        area.setName(name.trim());
        area.setType(areaType);
        area.setParentId(parentId == null ? 0L : parentId);
        area.setSort(sort == null ? 0 : sort);
        area.setUpdatedBy(operatorId);

        if (id == null) {
            areaMapper.insert(area);
        } else if (areaMapper.updateById(area) == 0) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return area;
    }

    /** 停用（不物理删：历史指令还引用它）。 */
    @Transactional(rollbackFor = Exception.class)
    public void disable(Long id, Long operatorId) {
        FieldArea area = areaMapper.selectById(id);
        if (area == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        area.setStatus(FieldArea.STATUS_DISABLED);
        area.setUpdatedBy(operatorId);
        areaMapper.updateById(area);
    }
}
