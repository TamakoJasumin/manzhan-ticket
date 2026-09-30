package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 字典类型（表 {@code dict_type}，唯一写入方：管理端，README §五 admin 域）。
 */
@Getter
@Setter
@TableName("dict_type")
public class DictType extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 字典编码，全局唯一（如 order_status） */
    private String dictCode;

    /** 字典名称（如 订单状态） */
    private String dictName;

    /** 是否系统内置：内置字典禁止删除（ADM-A07） */
    private Boolean isSystem;

    /** 状态：ENABLED 启用 / DISABLED 停用 */
    private String status;

    /** 备注 */
    private String remark;

    // ==================== 状态常量 ====================

    public static final String STATUS_ENABLED = "ENABLED";

    public boolean isSystemDict() {
        return Boolean.TRUE.equals(this.isSystem);
    }
}
