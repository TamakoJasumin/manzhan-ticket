package com.manzhan.domain.message.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 留言敏感词（表 {@code sensitive_word}，V11 迁移新建；MSG-04/05/06，ADM-I03）。
 *
 * <p>契约 MSG-05 要求「新增 / 批量导入敏感词（立即刷新缓存）」，故管理端写入后
 * 由应用层负责刷新缓存；库表只存词与命中动作。
 * 命中动作取值与 {@code message.intercept_type}
 * （NONE / REPLACE / INTERCEPT / PENDING）保持同一口径。
 */
@Getter
@Setter
@TableName("sensitive_word")
public class SensitiveWord extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 敏感词（全局唯一） */
    private String word;

    /** 命中动作：WARN / REPLACE / INTERCEPT / REJECT */
    private String level;

    /** 替换字符（level = REPLACE 时生效） */
    private String replacement;

    /** 累计命中次数（冗余） */
    private Integer hitCount;

    /** 状态：ENABLED / DISABLED */
    private String status;

    private String remark;

    // ==================== 常量 ====================

    public static final String STATUS_ENABLED = "ENABLED";
    public static final String STATUS_DISABLED = "DISABLED";

    public static final String LEVEL_WARN = "WARN";
    public static final String LEVEL_REPLACE = "REPLACE";
    public static final String LEVEL_INTERCEPT = "INTERCEPT";
    public static final String LEVEL_REJECT = "REJECT";
}
