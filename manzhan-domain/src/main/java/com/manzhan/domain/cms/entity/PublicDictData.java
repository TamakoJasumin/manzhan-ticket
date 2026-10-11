package com.manzhan.domain.cms.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * C 端只读投影：字典数据（表 {@code dict_data}）。
 *
 * <h3>为什么另建实体而不是复用 {@code domain.admin.entity.DictData}</h3>
 * <p>与 {@link PublicCmsConfig} 同一套纪律：{@code MiniAppApplication} 把
 * 「C 端禁止访问管理端资源」做成了<b>启动期事实</b>（组件扫描排除 {@code domain.admin..*}
 * + {@code @MapperScan} 白名单不含 {@code domain.admin.mapper}）。
 * 若直接复用 admin 包实体，{@code grep -rn "domain.admin" manzhan-api-c}
 * 这条最简检查就不再能给出干净结论，纪律退化为需要人工判断「这个引用是否无害」。
 *
 * <h3>边界（改表时必读）</h3>
 * <ul>
 *   <li><b>只读</b>：唯一写入方是管理端 {@code DictService}，本实体不承担任何写职责。</li>
 *   <li><b>字段子集</b>：只映射 C 端下拉 / 标签需要的 {@code dictCode / label / value / sort / status}；
 *       不含 {@code cssClass}（管理端表格样式）、{@code isSystem}、{@code remark}（内部备注）。</li>
 *   <li><b>同步义务</b>：{@code dict_data} 新增字段且 C 端需要时须在此补，
 *       不补则 C 端读不到（而非报错），属容易漏的静默缺口。</li>
 * </ul>
 */
@Getter
@Setter
@TableName("dict_data")
public class PublicDictData extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 字典编码（与 {@code dict_type.dict_code} 对应） */
    private String dictCode;

    /** 所属字典类型 ID */
    private Long dictTypeId;

    /** 展示文案 */
    private String label;

    /** 实际取值 */
    private String value;

    /** 排序号（升序） */
    private Integer sort;

    /** 状态：ENABLED 启用 / DISABLED 停用 */
    private String status;

    /** 状态：启用（与 {@code DictData#STATUS_ENABLED} 同值，此处独立声明以保持零 admin 引用） */
    public static final String STATUS_ENABLED = "ENABLED";
}
