package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** API-SYS-01 管理员账号列表元素（含编辑回显所需的 version / remark）。 */
@Schema(description = "管理员账号信息")
public record AdminAccountItem(

        @Schema(description = "管理员 ID（雪花 ID 字符串）")
        Long id,

        @Schema(description = "登录账号")
        String username,

        @Schema(description = "昵称")
        String nickname,

        @Schema(description = "真实姓名")
        String realName,

        @Schema(description = "手机号")
        String phone,

        @Schema(description = "邮箱")
        String email,

        @Schema(description = "状态：ENABLED / DISABLED / LOCKED")
        String status,

        @Schema(description = "是否超级管理员")
        Boolean isSuper,

        @Schema(description = "角色列表")
        List<RoleOption> roles,

        @Schema(description = "最近登录时间")
        LocalDateTime lastLoginTime,

        @Schema(description = "最近登录 IP")
        String lastLoginIp,

        @Schema(description = "是否强制下次登录改密")
        Boolean needChangePwd,

        @Schema(description = "备注")
        String remark,

        @Schema(description = "乐观锁版本号（编辑时回传）")
        Long version,

        @Schema(description = "创建时间")
        LocalDateTime createdAt) {

    /** 角色简要信息（列表与分配弹窗共用）。 */
    @Schema(description = "角色简要信息")
    public record RoleOption(

            @Schema(description = "角色 ID（雪花 ID 字符串）")
            Long id,

            @Schema(description = "角色编码")
            String roleCode,

            @Schema(description = "角色名称")
            String roleName) {
    }
}
