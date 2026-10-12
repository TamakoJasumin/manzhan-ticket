package com.manzhan.domain.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 业务表审计基类，与 manzhan-common/src/main/resources/db/migration/V1__baseline.sql 中各业务表统一的审计列一一对应。
 *
 * <p><b>类型对应关系</b>（务必与 schema.sql 保持一致）：
 * <ul>
 *   <li>{@code id} → {@code BIGINT UNSIGNED}，MyBatis-Plus 雪花 ID（ASSIGN_ID）</li>
 *   <li>{@code created_at / updated_at} → {@code DATETIME}（秒级，LocalDateTime）</li>
 *   <li>{@code created_by / updated_by} → {@code BIGINT UNSIGNED}</li>
 *   <li>{@code version} → <b>{@code BIGINT}</b>，故 Java 侧用 Long 而非 Integer</li>
 *   <li>{@code deleted} → {@code TINYINT}</li>
 * </ul>
 *
 * <p><b>不继承本类的表</b>（日志 / 流水类表，只有 created_at 等少量列，无 updated_at、version、deleted）：
 * <ul>
 *   <li>{@code admin_operation_log}</li>
 *   <li>{@code admin_login_log}</li>
 *   <li>{@code verify_record}</li>
 *   <li>{@code stock_adjust_log}</li>
 * </ul>
 *
 * <p><b>createdBy / updatedBy 不在此处自动填充</b>：它们需要「当前操作人身份」，
 * 而身份来自各端的 Spring Security 上下文。若在此处读取 SecurityContextHolder，
 * 会让领域层反向依赖安全框架，违反 ARCHITECTURE.md §4 的实现约定。
 * 正确做法是业务层显式传入后由 MetaObjectHandler 或直接赋值。
 */
@Getter
@Setter
public abstract class BaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键：雪花 ID（19 位，超出 JS 安全整数范围，序列化时须转 String） */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 更新时间 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    /** 创建人（C 端为 user.id，管理端为 admin_user.id） */
    private Long createdBy;

    /** 更新人 */
    private Long updatedBy;

    /** 乐观锁版本号（库存并发控制核心） */
    @Version
    @TableField(fill = FieldFill.INSERT)
    private Long version;

    /** 逻辑删除：0 未删除 / 1 已删除 */
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private Integer deleted;
}
