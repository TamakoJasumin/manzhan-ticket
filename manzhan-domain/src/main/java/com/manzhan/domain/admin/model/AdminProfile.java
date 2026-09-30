package com.manzhan.domain.admin.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.util.List;

/**
 * 当前登录管理员的完整身份视图（契约 API-AUTH-04 的响应体）。
 *
 * <p>登录（API-AUTH-02 的 {@code adminInfo} + {@code roles} + {@code perms} + {@code menus}）
 * 与刷新（API-AUTH-04）共用同一份结构，保证两处口径完全一致。
 */
@Getter
@Setter
public class AdminProfile implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String username;

    private String nickname;

    private String realName;

    private String avatarUrl;

    /**
     * 是否超级管理员（前端据此放开全部按钮）。
     *
     * <p>必须显式声明 {@code @JsonProperty("isSuper")}：字段名以 {@code is} 开头时，
     * Jackson 会把 getter {@code isSuper()} 推导成属性名 {@code super}，
     * 序列化结果就变成 {@code "super": true}，与契约的 {@code isSuper} 不符。
     */
    @JsonProperty("isSuper")
    private boolean isSuper;

    /** 是否需强制改密 */
    private boolean needChangePwd;

    /** 角色编码数组 */
    private List<String> roles;

    /** 权限标识数组；<b>超管返回 {@code ["*"]}</b>（契约 API-AUTH-04） */
    private List<String> perms;

    /** 导航菜单树（仅 DIR / MENU） */
    private List<MenuNode> menus;
}
