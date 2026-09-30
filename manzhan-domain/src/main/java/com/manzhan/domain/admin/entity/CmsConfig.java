package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 内容与配置（表 {@code cms_config}，唯一写入方：管理端）。
 *
 * <p>协议文案（config_group = AGREEMENT）带版本管理（version_no + effective_time，
 * ADM-L04 / CMS-10/11）；客服 / 页面 / 公告 / 支付配置同表不同分组。
 */
@Getter
@Setter
@TableName("cms_config")
public class CmsConfig extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 配置键，全局唯一（如 agreement.user / agreement.privacy / service.customer） */
    private String configKey;

    private String configName;

    /** 配置分组：AGREEMENT / CUSTOMER_SERVICE / PAGE / ANNOUNCEMENT / PAY */
    private String configGroup;

    /** 配置内容（富文本 / 纯文本 / JSON） */
    private String content;

    /** 内容类型：TEXT / RICH_TEXT / JSON */
    private String contentType;

    /** 版本号（协议类必填） */
    private String versionNo;

    /** 生效时间（协议版本管理） */
    private LocalDateTime effectiveTime;

    private String status;
    private String remark;
}
