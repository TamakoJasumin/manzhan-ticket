package com.manzhan.domain.signup.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 报名项目（表 {@code signup_item}，唯一写入方：管理端）。
 */
@Getter
@Setter
@TableName("signup_item")
public class SignupItem extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 所属活动 event.id */
    private Long eventId;

    /** 项目名称（如 志愿者招募 / COSER 自由行） */
    private String name;

    private String coverUrl;
    private String description;

    /** 报名表单字段定义 JSON（字段名/类型/必填/选项），管理端配置、C 端渲染 */
    private String formSchema;

    /** 是否要求实名 */
    private Boolean requireRealname;

    /** 是否要求上传资质材料 */
    private Boolean requireMaterial;

    private String materialDesc;

    /** 名额上限；NULL = 不限 */
    private Integer quota;

    /** 已通过数量（冗余计数） */
    private Integer approvedCount;

    private LocalDateTime signupStartTime;
    private LocalDateTime signupEndTime;

    /** 是否启用现场签到 */
    private Boolean checkinEnabled;

    /** 状态：DRAFT / NOT_STARTED / SIGNING / CLOSED / FINISHED */
    private String status;

    private Integer sort;

    // ==================== 常量 ====================

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_SIGNING = "SIGNING";
    public static final String STATUS_CLOSED = "CLOSED";
}
