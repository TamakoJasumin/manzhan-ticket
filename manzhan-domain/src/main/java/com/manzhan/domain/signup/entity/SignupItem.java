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

    /**
     * 联动发证类型（V7 新增列，BR-PASS-012）。
     *
     * <p>报名项声明「通过后发什么证」，是**唯一**的发证开关；null 表示不发（历史行为）。
     * 取值白名单见 {@link #GRANT_ON_AUDIT} / {@link #GRANT_ON_CHECKIN}，
     * <b>不含 VOLUNTEER</b> —— 该类型只由 pass_apply + 运营审核产生（BR-VOL-006）。
     */
    private String grantPassType;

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

    // ==================== grant_pass_type 常量（V7 新增列，BR-PASS-012） ====================

    /** 通过后发放 COSER 自由行证（报名审核通过时发） */
    public static final String GRANT_COSER_FREE = "COSER_FREE";

    /** 通过后发放官方摄影师证（报名审核通过时发） */
    public static final String GRANT_OFFICIAL_PHOTOGRAPHER = "OFFICIAL_PHOTOGRAPHER";

    /** 通过后发放工作人员证（**现场签到成功时**发，执勤志愿者） */
    public static final String GRANT_STAFF = "STAFF";

    /**
     * 「审核通过即发证」的白名单。
     *
     * <p>这两类的资格确认点就是审核本身（资质材料在报名表单里），再让用户走一次
     * 申证审核属于同一份材料看两遍。
     */
    public static final java.util.List<String> GRANT_ON_AUDIT = java.util.List.of(
            GRANT_COSER_FREE, GRANT_OFFICIAL_PHOTOGRAPHER);

    /**
     * 「签到成功才发证」的白名单。
     *
     * <p>执勤志愿者的资格确认点是**到岗**（BR-VOL-003：有效出勤 = 报名通过 + 签到）。
     * 若报名通过就发，放鸽子的人会拿到一张全展期免票证，只能事后人工吊销。
     */
    public static final java.util.List<String> GRANT_ON_CHECKIN = java.util.List.of(GRANT_STAFF);

    /**
     * 报名项可配置的全部发证类型（管理端下拉数据源 + 保存校验）。
     *
     * <p><b>刻意不含 VOLUNTEER</b>：志愿者证不随报名发放，只由档案页逐届申证 +
     * 运营审核产生（BR-VOL-006）。若把它加进来，会出现「报名通过就拿到观众证」
     * 与「本届执勤应走 staff 通道」两条互相打架的路径。
     */
    public static final java.util.List<String> GRANT_ALL = java.util.List.of(
            GRANT_COSER_FREE, GRANT_OFFICIAL_PHOTOGRAPHER, GRANT_STAFF);

    /** 本项是否「审核通过即发证」。 */
    public boolean grantsOnAudit() {
        return grantPassType != null && GRANT_ON_AUDIT.contains(grantPassType);
    }

    /** 本项是否「签到成功才发证」。 */
    public boolean grantsOnCheckin() {
        return grantPassType != null && GRANT_ON_CHECKIN.contains(grantPassType);
    }

    /** 本项是否配置了发证（任一时机）。 */
    public boolean grantsPass() {
        return grantPassType != null && GRANT_ALL.contains(grantPassType);
    }
}
