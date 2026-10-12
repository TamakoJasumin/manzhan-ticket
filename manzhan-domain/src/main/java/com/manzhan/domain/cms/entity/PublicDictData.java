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
 *   <li><b>字段子集</b>：只映射 C 端渲染字典需要的 {@code dictCode / label / value / sort /
 *       cssClass / status}；不含 {@code isSystem}、{@code remark}（管理端内部语义）。
 *       <b>2026-10-13 追加 {@code cssClass}</b>：C 端标签页也要按状态上色，
 *       且缓存快照要求两端产出<b>同一形状</b>（见 {@code DictEntry}）——
 *       若本实体不映射该列，C 端的 loader 会把 cssClass 全填成 null，
 *       回填出的快照就会把管理端侧的颜色一起冲掉。</li>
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

    /**
     * 标签色：Arco a-tag 的 13 个合法色相名（red/orange/green/gray/arcoblue…）。
     *
     * <p>非状态类字典项（原因类型 / 位置 / 绑定方式等）没有「状态色」语义，为 {@code null}。
     * 2026-10-13 随字典实装追加，理由见类注释「字段子集」。
     */
    private String cssClass;

    /** 状态：ENABLED 启用 / DISABLED 停用 */
    private String status;

    /** 状态：启用（与 {@code DictData#STATUS_ENABLED} 同值，此处独立声明以保持零 admin 引用） */
    public static final String STATUS_ENABLED = "ENABLED";
}
