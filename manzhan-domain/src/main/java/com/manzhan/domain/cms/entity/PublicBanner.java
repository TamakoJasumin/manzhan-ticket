package com.manzhan.domain.cms.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * C 端只读投影：首页推广位（表 {@code banner}）。
 *
 * <h3>★ 为什么另建实体，而不是复用 {@code com.manzhan.domain.admin.entity.Banner}</h3>
 * <p>同一张表、与 {@link PublicCmsConfig} 对 {@code cms_config} 的处理完全同范式：
 * {@code MiniAppApplication} 把「C 端禁止访问管理端资源」做成了<b>启动期事实</b>
 * （{@code @ComponentScan} 排除 {@code domain.admin..*} + {@code @MapperScan} 白名单不含
 * {@code domain.admin.mapper}）。若 C 端直接复用 admin 包实体，
 * {@code manzhan-api-c} 下会出现 {@code domain.admin} 的 import，
 * 「隔离是否守住」的机器检查（{@code grep -rn "domain.admin" manzhan-api-c}）
 * 就不再能给出干净结论。本类让该 grep <b>恒为空</b>。
 *
 * <h3>边界（改表时必读）</h3>
 * <ul>
 *   <li><b>只读</b>：{@code banner} 的唯一写入方是管理端（CMS-01 ~ CMS-05），
 *       本实体<b>不得</b>承担任何写职责，也不要顺手加写方法。</li>
 *   <li><b>字段子集</b>：只映射 C 端读取所需的列 —— 展示四字段
 *       （{@code title}/{@code imageUrl}/{@code jumpType}/{@code jumpValue}，
 *       前端 {@code _normalizeBanners} 的消费口径）+ 过滤排序三字段
 *       （{@code position}/{@code status}/{@code sort}）。
 *       <b>未包含</b> {@code eventId}（管理端统计冗余）与
 *       {@code startTime}/{@code endTime}（生效窗口，契约 API-C-101 未约定下发）；
 *       审计字段由 {@link BaseEntity} 提供。</li>
 *   <li><b>同步义务</b>：{@code banner} 新增业务字段且 C 端需要时，
 *       须在本类补字段；不补则 C 端读不到（而非报错），属容易漏的静默缺口。</li>
 * </ul>
 *
 * <p>命名取 {@code PublicBanner}（「C 端可见的 Banner」），与
 * {@code PublicCmsConfig} / {@code PublicCmsService} 保持同一命名范式。
 */
@Getter
@Setter
@TableName("banner")
public class PublicBanner extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 标题（后台标识 + 无障碍文案） */
    private String title;

    /** 图片地址 */
    private String imageUrl;

    /**
     * 展示位置。⚠️ 2026-10-20（V6）起取值域为仅 {@code HOME_TOP}
     * （同 {@code Banner#position} 的收敛口径）。
     */
    private String position;

    /** 跳转类型：EVENT / URL / PAGE / NONE（前端字段名 linkType，由 Controller 层转译） */
    private String jumpType;

    /** 跳转目标：活动 ID / 外链 URL / 页面路径（前端字段名 linkValue，由 Controller 层转译） */
    private String jumpValue;

    /** 轮播顺序（C 端按升序下发） */
    private Integer sort;

    /** 状态：ONLINE 已上线 / OFFLINE 已下线（C 端只读 ONLINE） */
    private String status;

    // ==================== 常量（与管理端 Banner 枚举值对齐；此处独立声明，不 import admin 包） ====================

    /** 状态：已上线（C 端唯一可见状态） */
    public static final String STATUS_ONLINE = "ONLINE";
}
