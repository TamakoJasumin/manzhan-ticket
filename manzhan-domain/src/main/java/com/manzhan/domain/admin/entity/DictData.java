package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 字典项（表 {@code dict_data}，唯一写入方：管理端）。
 *
 * <p>{@code dict_code} 冗余自 {@link DictType}，查项时免回表；
 * 唯一键 {@code uk_dict_data_code_value(dict_code, value)}。
 */
@Getter
@Setter
@TableName("dict_data")
public class DictData extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 所属字典编码（冗余） */
    private String dictCode;

    /** 所属字典类型 dict_type.id */
    private Long dictTypeId;

    /** 展示名（中文） */
    private String label;

    /** 存储值（与业务表 VARCHAR 枚举名一致） */
    private String value;

    /** 排序 */
    private Integer sort;

    /** 前端标签样式（如 success / danger，对应 Arco Tag 类型） */
    private String cssClass;

    /** 是否系统内置 */
    private Boolean isSystem;

    /** 状态：ENABLED / DISABLED */
    private String status;

    /** 备注 */
    private String remark;
}
