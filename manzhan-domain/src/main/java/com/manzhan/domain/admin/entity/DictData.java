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

    /** 前端标签样式。
 *
 *  <p>⚠️ <b>取值必须是 Arco {@code <a-tag>} 的 13 个合法色相名</b>
 * （red/orangered/orange/gold/lime/green/cyan/blue/arcoblue/purple/pinkpurple/magenta/gray），
 *  <b>不是</b> success / warning / danger 这类语义名。Arco 把 color 当类名片段拼接，
 *  传语义名会静默渲染成无背景空白块。写入侧由
 *  {@code DictService#assertCssClassValid} 强制校验（错误码 40072）。 */
private String cssClass;

    /** 是否系统内置 */
    private Boolean isSystem;

    /** 状态：ENABLED / DISABLED */
    private String status;

    /** 备注 */
    private String remark;

    /** 状态：ENABLED 启用 / DISABLED 停用（与 {@link DictType#STATUS_ENABLED} 同值域） */
    public static final String STATUS_ENABLED = "ENABLED";
}
