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

    /**
     * 报名项类别：NORMAL 普通 / VOLUNTEER 志愿者招募（V2 新增列）。
     *
     * <p><b>判定依据统一走本列</b>，不依赖自由文本的 {@code name}：
     * 志愿者出勤累计（BR-VOL-003）与志愿者建档挂点（BR-VOL-001）都按它判定。
     */
    private String category;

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

    // ==================== category 常量（V2 新增列） ====================

    /** 普通报名项（默认） */
    public static final String CATEGORY_NORMAL = "NORMAL";

    /** 志愿者招募项：签到成功记有效出勤 + 审核通过建志愿者档案（BR-VOL-001/003） */
    public static final String CATEGORY_VOLUNTEER = "VOLUNTEER";

    /** 是否志愿者招募项（category 为空按旧数据视为普通项）。 */
    public static boolean isVolunteerCategory(SignupItem item) {
        return item != null && CATEGORY_VOLUNTEER.equals(item.getCategory());
    }
}
