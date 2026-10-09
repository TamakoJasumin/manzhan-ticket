package com.manzhan.domain.cms.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * C 端只读投影：内容配置（表 {@code cms_config}）。
 *
 * <h3>★ 为什么另建实体，而不是复用 {@code com.manzhan.domain.admin.entity.CmsConfig}</h3>
 * <p>同一张表、字段几乎相同，看起来是重复 —— 但这是<b>刻意的</b>，理由是隔离纪律的<b>可审计性</b>：
 *
 * <p>{@code MiniAppApplication} 把「C 端禁止访问管理端资源」做成了<b>启动期事实</b>
 * （{@code @ComponentScan} 排除 {@code domain.admin..*} + {@code @MapperScan} 白名单不含
 * {@code domain.admin.mapper}）。若 C 端直接复用 admin 包实体，则
 * {@code manzhan-api-c} 下会出现 {@code domain.admin} 的 import ——
 * 这条「隔离是否守住」的最简检查方式（{@code grep -rn "domain.admin" manzhan-api-c}）
 * 就<b>不再能给出干净结论</b>，纪律退化为需要人工判断「这个 admin 引用是不是无害的」。
 * 本类让该 grep <b>恒为空</b>，纪律因此可机器验证。
 *
 * <h3>边界（改表时必读）</h3>
 * <ul>
 *   <li><b>只读</b>：本实体<b>不得</b>承担任何写职责。{@code cms_config} 的唯一写入方是管理端
 *       （{@code CmsService}），此边界来自表设计（V1 建表注释「唯一写入方：管理端」），
 *       不要因为「C 端也能写这个类」就顺手加写方法。</li>
 *   <li><b>字段子集</b>：只映射 C 端读取所需的字段。<b>未包含</b> {@code remark}
 *       （内部备注，不对外）；审计字段（{@code createdAt}/{@code updatedAt}/
 *       {@code version}/{@code deleted}）由 {@link BaseEntity} 提供。</li>
 *   <li><b>同步义务</b>：{@code cms_config} 新增业务字段且 C 端需要时，
 *       须在本类补字段；不补则 C 端读不到（而非报错），属容易漏的静默缺口。</li>
 * </ul>
 *
 * <p>命名取 {@code PublicCmsConfig}（「C 端可见的配置」）而非 {@code CmsConfigView}：
 * 本项目既有约定里 {@code *View} 表示「含派生字段的展示对象」
 * （如 {@code EventDetailView}），而本类就是<b>表映射实体</b>，用 View 后缀会误导。
 */
@Getter
@Setter
@TableName("cms_config")
public class PublicCmsConfig extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 配置键，全局唯一（如 agreement.user / agreement.privacy / service.customer） */
    private String configKey;

    /** 配置中文名 */
    private String configName;

    /** 配置分组：AGREEMENT / CUSTOMER_SERVICE / PAGE / ANNOUNCEMENT / PAY */
    private String configGroup;

    /** 配置内容（富文本 / 纯文本 / JSON） */
    private String content;

    /** 内容类型：TEXT / RICH_TEXT / JSON */
    private String contentType;

    /** 版本号（协议类必填） */
    private String versionNo;

    /** 生效时间（协议版本管理） */
    private LocalDateTime effectiveTime;

    /** 状态：ENABLED 启用 / DISABLED 停用 */
    private String status;
}
