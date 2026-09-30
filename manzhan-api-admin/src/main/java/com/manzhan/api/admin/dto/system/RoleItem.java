package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** API-SYS-07 角色列表元素。 */
@Schema(description = "角色信息")
public record RoleItem(

        @Schema(description = "角色 ID（雪花 ID 字符串）")
        Long id,

        @Schema(description = "角色编码")
        String roleCode,

        @Schema(description = "角色名称")
        String roleName,

        @Schema(description = "描述")
        String description,

        @Schema(description = "数据范围（本期固定 ALL）")
        String dataScope,

        @Schema(description = "状态：ENABLED / DISABLED")
        String status,

        @Schema(description = "是否系统内置")
        Boolean isSystem,

        @Schema(description = "排序")
        Integer sort,

        @Schema(description = "乐观锁版本号（编辑时回传）")
        Long version,

        @Schema(description = "关联账号数")
        Long userCount,

        @Schema(description = "创建时间")
        LocalDateTime createdAt) {
}
