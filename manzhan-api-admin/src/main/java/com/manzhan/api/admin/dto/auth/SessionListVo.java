package com.manzhan.api.admin.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * AUTH-10 在线设备列表响应。
 *
 * <p>结构对齐 MOBILE-APP-MVP §8.2：{@code { "list": [...], "total": 2 }}。
 * 刻意不包 {@code PageResult}：设备数量是个位数量级，分页只会让客户端多写一套
 * 「加载更多」却永远用不上。
 *
 * @param list  会话列表（当前会话排第一，其余按最近活跃倒序）
 * @param total 有效会话总数（= {@code list.size()}，保留字段是为了客户端不必自己数）
 */
@Schema(description = "在线设备列表")
public record SessionListVo(

        @Schema(description = "会话列表")
        List<SessionItem> list,

        @Schema(description = "有效会话总数")
        int total) {
}
