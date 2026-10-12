package com.manzhan.domain.storage.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 文件对象台账（表 {@code file_object}，V3 新增）。
 *
 * <h3>它是干什么的</h3>
 * <p>回答一个原本<b>无处可答</b>的问题：「这个文件还有没有人用？该删了吗？」
 * 此前 {@code FileStorage#delete()} 定义了却<b>零调用</b>，不是因为不想删，
 * 而是引用点散落在 8 张以上表里、地址形态还不统一
 * （裸 objectKey / {@code /api/public/file/**} / {@code /api/admin/common/download/**} /
 * {@code demo://} 标记），任何一次删除都要先回答「有没有人还在引用」——
 * 而这个答案此前无处可查。本表把「每个落盘文件」登记成一行，
 * 使 GC 得以在<b>删除前</b>做一次全量引用复查。
 *
 * <h3>★ ref_count 只是观测字段，不是删除判据</h3>
 * <p>引用点分散且写入路径各异（头像/封面落库在各业务 Service、{@code message.images}
 * 是 JSON 数组、报名与通行证申请的表单 JSON 里也可能内嵌 objectKey），
 * 靠维护计数保持一致必然漂移；而<b>一旦漂移就会误删证件影像</b>。
 * 因此删除判据固定为「删除前实时扫描」（见 {@code FileReferenceChecker}），
 * {@code refCount} 只用于观测与排查，两者不一致时不以计数为准。
 *
 * <h3>★ 为什么继承 {@link BaseEntity}</h3>
 * <p>本表<b>没有</b>并发写热点，看似不需要 {@code version}（乐观锁），
 * 但继承 BaseEntity 能免费拿到 {@code @TableLogic}（逻辑删除）、
 * 与 {@code MyMetaObjectHandler} 按字段名匹配的 {@code strictInsertFill}
 * 以及全库统一的审计列口径。代价只是一列 {@code version}——
 * 用一列冗余换掉「手写 @TableField 填充声明、漏一个就静默不填」的风险，是划算的。
 *
 * <h3>边界（改表时必读）</h3>
 * <ul>
 *   <li>本表<b>只登记增量</b>：V3 之前落盘的历史文件一律不补登记
 *       （没有指纹、补不出 last_access_at），详见 V3 迁移末尾的说明；</li>
 *   <li>本表<b>不承载业务语义</b>：删掉一行不等于「这个业务对象被删了」，
 *       业务状态一律以各自业务表为准；</li>
 *   <li>{@code objectUrl} 对敏感图（signup / pass_apply / common）是<b>裸 objectKey</b>，
 *       不是可直接访问的地址——这是刻意保留，见字段注释。</li>
 * </ul>
 */
@Getter
@Setter
@TableName("file_object")
public class FileObject extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /**
     * 存储相对键（唯一锚点）。
     *
     * <p>C 端产物形如 {@code avatar/202610/<uuid>.jpg}（三段：bizType / yyyyMM / 文件名）；
     * 管理端产物形如 {@code 202610/<uuid>.png}（两段，无 bizType）。
     * <b>物理文件的存在与否只以此列判定</b>，不因任何业务列变化而改变。
     */
    private String objectKey;

    /** 内容 SHA-256（小写 hex），边落盘边算，不为算指纹二次读文件 */
    private String sha256;

    /**
     * 业务目录类型：C 端为 signup / pass_apply / avatar / message / common；
     * 管理端为 admin-upload（两段键，无对应目录段）。
     *
     * <p>⚠️ {@code common} 是 bizType 非法的<b>兜底目录</b>，可能混有用户上传的证件照，
     * 因此它<b>不在</b> {@code ImagePolicy.PUBLIC_BIZ_TYPES} 里。
     */
    private String bizType;

    /** 落库可直接使用的地址（敏感图为裸 objectKey，详见类注释） */
    private String objectUrl;

    /** 原始文件名（仅展示用，不参与路径拼装） */
    private String fileName;

    /** 文件大小（字节） */
    private Long fileSize;

    /** 客户端上报的 MIME（仅留档；判定真实类型一律以魔数为准） */
    private String contentType;

    /** 存储实现：local / oss（预留）。换实现时用于区分两套键空间，避免误删 */
    private String storageType;

    /** 引用计数（<b>仅观测提示，不是删除判据</b>，见类注释） */
    private Integer refCount;

    /**
     * 最近一次「签发访问地址」的时刻。
     *
     * <p>刷新挂点 = {@code SignupMaterialService} 的两处 {@code presignedUrl} 调用
     * （材料列表 + 材料下载），即「签发即计访问」——
     * 口径偏保守（宁可多留文件），因为漏判的代价是误删证件影像，
     * 而多留的代价只是磁盘。
     */
    private LocalDateTime lastAccessAt;

    /** 上传人：C 端为 user.id，管理端为 admin_user.id（两者主体表隔离，故不建外键） */
    private Long createdBy;
}