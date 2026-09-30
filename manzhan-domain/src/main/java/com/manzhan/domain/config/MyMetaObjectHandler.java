package com.manzhan.domain.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 审计字段自动填充。
 *
 * <p>使用 {@code strictInsertFill} / {@code strictUpdateFill}：只有当实体上确实存在该字段、
 * 且带对应的 {@code @TableField(fill = ...)} 声明时才填充，避免误伤日志类实体。
 *
 * <p><b>刻意不填充 createdBy / updatedBy</b>：它们需要当前操作人身份，而身份属于各端的
 * 安全上下文。在此读取 SecurityContextHolder 会让领域层耦合安全框架，违反 ARCHITECTURE.md §4。
 * 由业务层显式赋值。
 */
@Component
public class MyMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        strictInsertFill(metaObject, "createdAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updatedAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "version", Long.class, 0L);
        strictInsertFill(metaObject, "deleted", Integer.class, 0);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "updatedAt", LocalDateTime.class, LocalDateTime.now());
    }
}
