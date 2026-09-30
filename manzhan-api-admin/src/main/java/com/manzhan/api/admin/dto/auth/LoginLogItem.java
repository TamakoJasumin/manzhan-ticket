package com.manzhan.api.admin.dto.auth;

import com.manzhan.domain.admin.entity.AdminLoginLog;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/** API-AUTH-06 本人登录记录的一项。 */
@Schema(description = "登录记录")
public record LoginLogItem(

        @Schema(description = "记录 ID")
        Long id,

        @Schema(description = "类型：LOGIN 登录 / LOGOUT 登出")
        String loginType,

        @Schema(description = "结果：SUCCESS / FAIL")
        String result,

        @Schema(description = "失败原因")
        String failReason,

        @Schema(description = "IP")
        String ip,

        @Schema(description = "User-Agent")
        String userAgent,

        @Schema(description = "登录时间")
        LocalDateTime loginTime) {

    public static LoginLogItem from(AdminLoginLog log) {
        return new LoginLogItem(log.getId(), log.getLoginType(), log.getResult(),
                log.getFailReason(), log.getIp(), log.getUserAgent(), log.getLoginTime());
    }
}
