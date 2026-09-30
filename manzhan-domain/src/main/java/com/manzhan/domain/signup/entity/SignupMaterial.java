package com.manzhan.domain.signup.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 报名资质材料（表 {@code signup_material}，写入方：C 端；管理端只读，下载走签名 URL）。
 */
@Getter
@Setter
@TableName("signup_material")
public class SignupMaterial extends BaseEntity {

    private static final long serialVersionUID = 1L;

    private Long signupRecordId;
    private Long userId;

    /** 材料类型：ID_CARD / PHOTO / WORK_PROOF / PORTFOLIO / OTHER */
    private String materialType;

    private String materialName;

    /** 文件地址（OSS / MinIO object key；下载走签名 URL） */
    private String fileUrl;

    private String fileName;
    private Long fileSize;
    private String fileType;
    private Integer sort;
}
