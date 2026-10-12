-- =====================================================================
-- V4：字典全量种子（64 组 / 231 项）
-- =====================================================================
-- 目的
--   把 DATA-MODEL.md §6「枚举字典」表里的**全部**枚举组落进 dict_type / dict_data，
--   使字典从「一个没人读的表」变成前端文案 / 排序 / 样式的运行时来源。
--
-- 背景（本次实装的起因）
--   生产迁移此前只种了 pass_type 一组（V1 baseline），其余 63 组只存在于
--   docs/DATA-MODEL.md 的权威表里；docs/tests/demo-seed-full.sql 另种了 5 组，
--   且注释自承「便于管理端字典管理页有数据」—— 那是为了页面不空而种，不是为了被消费。
--   结果是管理端 src/utils/status-map.ts（502 行 / 18 组硬编码）与小程序
--   constants/enums.js（34 组硬编码）成了真正的事实来源，字典表形同虚设。
--
-- 命名规范（本次确立）
--   dict_code 一律取 `{表名}_{列名}`，下划线连接，全小写。
--   理由：DictService#DICT_CODE_PATTERN 只允许 ^[a-z][a-z0-9_]*$，
--   而 DATA-MODEL §6 原用 `表.字段` 点号写法，两者对不上，本迁移统一到下划线。
--   粒度严格等于「一张表的一个列」—— **不可合并两个语义不同的域**，
--   因为 status-map.ts 文件头记录了三处真实的「同值不同语义色」冲突：
--       CLOSED    订单域=已关闭(gray) / 报名域=已结束(red)
--       APPROVED  报名域=已通过(green) / 退款域=已通过(success)
--       REFUNDED  订单域=已退款(red) / 退款域=已退款(green)
--   拍平成一张大表会导致串色，按表.列分组是唯一能表达域差异的形状。
--
-- ⚠️ css_class 取值域：**Arco a-tag 的 13 个合法色相名**，不是语义名
--   Arco 把 color 当**类名片段**拼接：class="arco-tag arco-tag-{color}"，
--   而 TAG_COLORS 只有 13 个色相名，不含 success/warning/danger 等语义名。
--   传语义名会静默渲染成无背景空白块（TS 不报错、构建不报错、页面不报错）。
--   语义→色相的换算沿用 admin-web/src/utils/status-map.ts 的 SEMANTIC_TO_TAG：
--       success→green  warning→orange  danger→red  neutral→gray
--       info→arcoblue  primary→arcoblue
--   DictService#CSS_CLASS_PATTERN 已在后端按同一份白名单强制校验。
--
-- 幂等：INSERT IGNORE + uk_dict_type_code / uk_dict_data_code_value 双重保证。
-- id 段：9050…（dict_type）/ 9051…（dict_data）。
--       避开 V1 的 9004/9005（pass_type）与 demo-seed 的 9040/9041。
--
-- 文案口径：label 一律以**业务表列注释**为准（V1 baseline 的 COMMENT），
--   DATA-MODEL §6 与之对齐。本次一并订正了三处前端漂移（见文末「本次裁决」）。
-- =====================================================================


-- =====================================================================
-- 一、pass_type 存量修正（V1 已种，V2 扩到八值）
--   is_system 由 0 改 1：内置字典不允许被运营删掉/停用（ADM-A07）。
--   remark 同步为八值口径（V2 加 VOLUNTEER 后 V1 的「七值」描述已过期）。
--   dict_name「通行证类型」本就正确，无需改动。
-- =====================================================================
UPDATE `dict_type`
SET `is_system` = 1,
    `remark`    = 'pass.type / pass_apply.pass_type 的八值枚举字典（V2 由七值扩展，VOLUNTEER 自 STAFF 拆分）'
WHERE `dict_code` = 'pass_type' AND `deleted` = 0;

UPDATE `dict_data`
SET `is_system` = 1
WHERE `dict_code` = 'pass_type' AND `deleted` = 0;


-- =====================================================================
-- 二、dict_type：64 组
--   第 24 行 pass_type 因 uk_dict_type_code 冲突被 IGNORE 跳过，
--   沿用 V1 建的那一行（id = 9004000000000000001）——这是刻意的，
--   避免 dict_data.dict_type_id 的冗余外键指向一个不存在的 id。
-- =====================================================================
INSERT IGNORE INTO `dict_type`
(`id`, `dict_code`, `dict_name`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
-- ① 用户 / 实名
(9050000000000000001, 'user_status',                          '用户状态',                1, 'ENABLED', '适用 user.status（用户账户状态）',                                   NULL, NULL, 0, 0),
(9050000000000000002, 'realname_id_type',                     '实名证件类型',            1, 'ENABLED', '适用 realname.id_type',                                              NULL, NULL, 0, 0),
(9050000000000000003, 'realname_verify_status',               '实名核验状态',            1, 'ENABLED', '适用 realname.verify_status',                                        NULL, NULL, 0, 0),
-- ② 活动 / 场次
(9050000000000000004, 'event_status',                         '活动状态',                1, 'ENABLED', '适用 event.status',                                                  NULL, NULL, 0, 0),
(9050000000000000005, 'event_event_type',                    '活动类型',                1, 'ENABLED', '适用 event.event_type',                                             NULL, NULL, 0, 0),
(9050000000000000006, 'event_session_status',                 '场次状态',                1, 'ENABLED', '适用 event_session.status',                                          NULL, NULL, 0, 0),
(9050000000000000007, 'event_session_checkin_rule',           '场次核销匹配规则',        1, 'ENABLED', '适用 event_session.checkin_rule',                                    NULL, NULL, 0, 0),
-- ③ 票种
(9050000000000000008, 'ticket_type_status',                   '票种状态',                1, 'ENABLED', '适用 ticket_type.status',                                            NULL, NULL, 0, 0),
(9050000000000000009, 'ticket_type_ticket_category',         '票种类别',                1, 'ENABLED', '适用 ticket_type.ticket_category',                                    NULL, NULL, 0, 0),
(9050000000000000010, 'ticket_type_session_bind_type',       '票种场次绑定方式',        1, 'ENABLED', '适用 ticket_type.session_bind_type',                                 NULL, NULL, 0, 0),
(9050000000000000011, 'ticket_type_limit_scope',             '票种限购维度',            1, 'ENABLED', '适用 ticket_type.limit_scope',                                       NULL, NULL, 0, 0),
-- ④ 票券
(9050000000000000012, 'ticket_status',                        '票券状态',                1, 'ENABLED', '适用 ticket.status',                                                 NULL, NULL, 0, 0),
(9050000000000000013, 'ticket_source',                        '票券来源',                1, 'ENABLED', '适用 ticket.source',                                                 NULL, NULL, 0, 0),
(9050000000000000014, 'ticket_void_reason',                  '票券作废原因',            1, 'ENABLED', '适用 ticket.void_reason',                                             NULL, NULL, 0, 0),
-- ⑤ 购物车 / 订单 / 支付 / 退款
(9050000000000000015, 'cart_item_status',                     '购物车项状态',            1, 'ENABLED', '适用 cart_item.status',                                              NULL, NULL, 0, 0),
(9050000000000000016, 'order_status',                         '订单状态',                1, 'ENABLED', '适用 order.status',                                                  NULL, NULL, 0, 0),
(9050000000000000017, 'order_pay_type',                       '订单支付方式',            1, 'ENABLED', '适用 order.pay_type / payment_record.pay_type',                      NULL, NULL, 0, 0),
(9050000000000000018, 'order_source',                         '订单下单来源',            1, 'ENABLED', '适用 order.source',                                                  NULL, NULL, 0, 0),
(9050000000000000019, 'payment_record_status',                '支付流水状态',            1, 'ENABLED', '适用 payment_record.status',                                         NULL, NULL, 0, 0),
(9050000000000000020, 'refund_apply_status',                  '退款单状态',              1, 'ENABLED', '适用 refund_apply.status',                                           NULL, NULL, 0, 0),
(9050000000000000021, 'refund_apply_reason_type',             '退款原因类型',            1, 'ENABLED', '适用 refund_apply.reason_type（运营常调，C 端下拉）',               NULL, NULL, 0, 0),
-- ⑥ 核销
(9050000000000000022, 'verify_record_verify_method',          '核销方式',                1, 'ENABLED', '适用 verify_record.verify_method',                                   NULL, NULL, 0, 0),
(9050000000000000023, 'verify_record_client',                 '核销端',                  1, 'ENABLED', '适用 verify_record.verify_channel',                                 NULL, NULL, 0, 0),
-- ⑦ 通行证
(9050000000000000024, 'pass_type',                            '通行证类型',              1, 'ENABLED', '适用 pass.type / pass_apply.pass_type（八值，V1 已种）',            NULL, NULL, 0, 0),
(9050000000000000025, 'pass_status',                          '通行证状态',              1, 'ENABLED', '适用 pass.status（独立三值，不复用 ticket.status）',                 NULL, NULL, 0, 0),
(9050000000000000026, 'pass_apply_audit_status',              '通行证申请审核状态',      1, 'ENABLED', '适用 pass_apply.audit_status',                                      NULL, NULL, 0, 0),
(9050000000000000027, 'transfer_record_status',               '转让单状态',              1, 'ENABLED', '适用 transfer_record.status',                                        NULL, NULL, 0, 0),
-- ⑧ 报名
(9050000000000000028, 'signup_item_status',                   '报名项目状态',            1, 'ENABLED', '适用 signup_item.status',                                           NULL, NULL, 0, 0),
(9050000000000000029, 'signup_record_status',                 '报名记录状态',            1, 'ENABLED', '适用 signup_record.status',                                          NULL, NULL, 0, 0),
(9050000000000000030, 'signup_record_notify_status',          '报名通知推送状态',        1, 'ENABLED', '适用 signup_record.notify_status',                                   NULL, NULL, 0, 0),
(9050000000000000031, 'signup_record_checkin_type',           '报名签到方式',            1, 'ENABLED', '适用 signup_record.checkin_type',                                    NULL, NULL, 0, 0),
(9050000000000000032, 'signup_material_material_type',        '报名材料类型',            1, 'ENABLED', '适用 signup_material.material_type',                                 NULL, NULL, 0, 0),
(9050000000000000033, 'signup_material_file_type',            '报名材料文件类型',        1, 'ENABLED', '适用 signup_material.file_type',                                     NULL, NULL, 0, 0),
(9050000000000000034, 'signup_checkin_checkin_type',          '签到流水类型',            1, 'ENABLED', '适用 signup_checkin.checkin_type',                                    NULL, NULL, 0, 0),
(9050000000000000035, 'signup_checkin_status',                '签到流水状态',            1, 'ENABLED', '适用 signup_checkin.status',                                         NULL, NULL, 0, 0),
-- ⑨ 留言 / 举报 / 敏感词
(9050000000000000036, 'message_status',                       '留言状态',                1, 'ENABLED', '适用 message.status',                                                NULL, NULL, 0, 0),
(9050000000000000037, 'message_intercept_type',               '敏感词拦截策略',          1, 'ENABLED', '适用 message.intercept_type',                                        NULL, NULL, 0, 0),
(9050000000000000038, 'message_report_reason_type',           '留言举报原因',            1, 'ENABLED', '适用 message_report.reason_type',                                    NULL, NULL, 0, 0),
(9050000000000000039, 'message_report_status',                '举报处理状态',            1, 'ENABLED', '适用 message_report.status',                                         NULL, NULL, 0, 0),
(9050000000000000040, 'sensitive_word_level',                 '敏感词处置等级',          1, 'ENABLED', '适用 sensitive_word.level / message.intercept_action',              NULL, NULL, 0, 0),
-- ⑩ 公告 / Banner / 内容配置
(9050000000000000041, 'notice_notice_type',                   '公告类型',                1, 'ENABLED', '适用 notice.notice_type',                                            NULL, NULL, 0, 0),
(9050000000000000042, 'notice_status',                        '公告状态',                1, 'ENABLED', '适用 notice.status',                                                 NULL, NULL, 0, 0),
(9050000000000000043, 'banner_position',                      'Banner 位置',             1, 'ENABLED', '适用 banner.position',                                               NULL, NULL, 0, 0),
(9050000000000000044, 'banner_jump_type',                     'Banner 跳转类型',         1, 'ENABLED', '适用 banner.jump_type',                                              NULL, NULL, 0, 0),
(9050000000000000045, 'banner_status',                        'Banner 状态',             1, 'ENABLED', '适用 banner.status',                                                NULL, NULL, 0, 0),
(9050000000000000046, 'cms_config_group',                     '内容配置分组',            1, 'ENABLED', '适用 cms_config.config_group',                                       NULL, NULL, 0, 0),
(9050000000000000047, 'cms_config_content_type',              '内容配置类型',            1, 'ENABLED', '适用 cms_config.content_type',                                       NULL, NULL, 0, 0),
(9050000000000000048, 'cms_config_status',                    '内容配置状态',            1, 'ENABLED', '适用 cms_config.status',                                             NULL, NULL, 0, 0),
-- ⑪ 营销
(9050000000000000049, 'coupon_coupon_type',                   '优惠券类型',              1, 'ENABLED', '适用 coupon.coupon_type',                                            NULL, NULL, 0, 0),
(9050000000000000050, 'coupon_scope_type',                    '优惠券适用范围',          1, 'ENABLED', '适用 coupon.scope_type',                                             NULL, NULL, 0, 0),
(9050000000000000051, 'coupon_grant_grant_type',              '优惠券发放类型',          1, 'ENABLED', '适用 coupon_grant.grant_type',                                        NULL, NULL, 0, 0),
(9050000000000000052, 'coupon_grant_status',                  '优惠券发放记录状态',      1, 'ENABLED', '适用 coupon_grant.status',                                           NULL, NULL, 0, 0),
(9050000000000000053, 'redeem_code_status',                   '兑换码状态',              1, 'ENABLED', '适用 redeem_code.status',                                            NULL, NULL, 0, 0),
-- ⑫ 库存 / 导出
(9050000000000000054, 'stock_adjust_log_adjust_type',         '库存调整类型',            1, 'ENABLED', '适用 stock_adjust_log.adjust_type',                                  NULL, NULL, 0, 0),
(9050000000000000055, 'stock_adjust_log_source',              '库存调整来源',            1, 'ENABLED', '适用 stock_adjust_log.source',                                       NULL, NULL, 0, 0),
(9050000000000000056, 'export_task_export_type',              '导出任务类型',            1, 'ENABLED', '适用 export_task.export_type',                                       NULL, NULL, 0, 0),
(9050000000000000057, 'export_task_status',                   '导出任务状态',            1, 'ENABLED', '适用 export_task.status',                                            NULL, NULL, 0, 0),
-- ⑬ 管理端
(9050000000000000058, 'admin_user_status',                    '管理员状态',              1, 'ENABLED', '适用 admin_user.status',                                             NULL, NULL, 0, 0),
(9050000000000000059, 'admin_role_data_scope',                '角色数据范围',            1, 'ENABLED', '适用 admin_role.data_scope',                                         NULL, NULL, 0, 0),
(9050000000000000060, 'admin_menu_menu_type',                 '菜单类型',                1, 'ENABLED', '适用 admin_menu.menu_type',                                          NULL, NULL, 0, 0),
(9050000000000000061, 'admin_operation_log_result',           '操作日志结果',            1, 'ENABLED', '适用 admin_operation_log.result',                                    NULL, NULL, 0, 0),
(9050000000000000062, 'admin_login_log_login_type',           '登录日志类型',            1, 'ENABLED', '适用 admin_login_log.login_type',                                     NULL, NULL, 0, 0),
(9050000000000000063, 'admin_login_log_result',               '登录日志结果',            1, 'ENABLED', '适用 admin_login_log.result',                                        NULL, NULL, 0, 0),
-- ⑭ 通用
(9050000000000000064, 'common_enable_status',                 '通用启用状态',            1, 'ENABLED', '适用 dict_type.status / dict_data.status / admin_role.status / admin_menu.status', NULL, NULL, 0, 0);


-- =====================================================================
-- 三、dict_data：230 项
--   列序：id, dict_code, dict_type_id, label, value, sort, css_class, is_system, status, remark, created_by, updated_by, version, deleted
--
--   css_class 取值为 Arco 13 色相名（red/orangered/orange/gold/lime/green/
--   cyan/blue/arcoblue/purple/pinkpurple/magenta/gray），
--   语义→色相换算见文件头，颜色语义定义见 admin-web/src/utils/status-map.ts。
--   非状态类字段（原因类型 / 位置 / 绑定方式等）没有「状态色」语义，一律 NULL。
-- =====================================================================

-- ① user.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000001, 'user_status',                9050000000000000001, '正常',       'NORMAL',    1, 'green',    1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000002, 'user_status',                9050000000000000001, '已封禁',     'BANNED',    2, 'red',      1, 'ENABLED', '禁止购票 / 报名 / 留言（ADM-J04）', NULL, NULL, 0, 0),
(9051000000000000003, 'user_status',                9050000000000000001, '已注销',     'CANCELLED', 3, 'gray',     1, 'ENABLED', '用户注销账号（合规预留）', NULL, NULL, 0, 0);

-- ② realname.id_type（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000004, 'realname_id_type',           9050000000000000002, '中华人民共和国居民身份证',   'ID_CARD',        1, NULL, 1, 'ENABLED', '默认值（PRD ME-008 默认项）', NULL, NULL, 0, 0),
(9051000000000000005, 'realname_id_type',           9050000000000000002, '护照',                      'PASSPORT',       2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000006, 'realname_id_type',           9050000000000000002, '港澳居民来往内地通行证',     'HK_MACAO_PASS',  3, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000007, 'realname_id_type',           9050000000000000002, '台湾居民来往大陆通行证',     'TAIWAN_PASS',    4, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000008, 'realname_id_type',           9050000000000000002, '外国人永久居留证',           'FOREIGNER_PERM', 5, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000009, 'realname_id_type',           9050000000000000002, '其他',                      'OTHER',          6, NULL, 1, 'ENABLED', '兜底', NULL, NULL, 0, 0);

-- ③ realname.verify_status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000010, 'realname_verify_status',     9050000000000000003, '未校验',     'UNVERIFIED', 1, 'gray',  1, 'ENABLED', '仅录入未做真实性校验', NULL, NULL, 0, 0),
(9051000000000000011, 'realname_verify_status',     9050000000000000003, '校验通过',   'VERIFIED',   2, 'green', 1, 'ENABLED', '可通过购票 / 核销前置校验', NULL, NULL, 0, 0),
(9051000000000000012, 'realname_verify_status',     9050000000000000003, '校验失败',   'FAILED',     3, 'red',   1, 'ENABLED', '姓名与证件号不匹配', NULL, NULL, 0, 0);

-- ④ event.status（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000013, 'event_status',               9050000000000000004, '草稿',       'DRAFT',          1, 'gray',     1, 'ENABLED', '新建未提交', NULL, NULL, 0, 0),
(9051000000000000014, 'event_status',               9050000000000000004, '待审核',     'PENDING_REVIEW', 2, 'orange',   1, 'ENABLED', '提交内部审核（ADM-C07）', NULL, NULL, 0, 0),
(9051000000000000015, 'event_status',               9050000000000000004, '已上架',     'ON_SALE',        3, 'green',    1, 'ENABLED', 'C 端可见（ADM-C02）', NULL, NULL, 0, 0),
(9051000000000000016, 'event_status',               9050000000000000004, '已下架',     'OFF_SHELF',      4, 'red',      1, 'ENABLED', 'C 端不可见，已有票券仍可核销', NULL, NULL, 0, 0),
(9051000000000000017, 'event_status',               9050000000000000004, '已结束',     'FINISHED',       5, 'gray',     1, 'ENABLED', '活动时间到期自动置位', NULL, NULL, 0, 0);

-- ⑤ event.event_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000018, 'event_event_type',           9050000000000000005, '售票活动',     'TICKET', 1, NULL, 1, 'ENABLED', '详情页展示购票态', NULL, NULL, 0, 0),
(9051000000000000019, 'event_event_type',           9050000000000000005, '报名活动',     'SIGNUP', 2, NULL, 1, 'ENABLED', '详情页展示报名态', NULL, NULL, 0, 0),
(9051000000000000020, 'event_event_type',           9050000000000000005, '售票 + 报名', 'MIXED',  3, NULL, 1, 'ENABLED', '两种态并存', NULL, NULL, 0, 0);

-- ⑥ event_session.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000021, 'event_session_status',       9050000000000000006, '启用',       'ENABLED',  1, 'green', 1, 'ENABLED', '可绑票种、可核销', NULL, NULL, 0, 0),
(9051000000000000022, 'event_session_status',       9050000000000000006, '停用',       'DISABLED', 2, 'gray',  1, 'ENABLED', '不再售票，已有票券按规则处理', NULL, NULL, 0, 0);

-- ⑦ event_session.checkin_rule（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000023, 'event_session_checkin_rule', 9050000000000000007, '按日期匹配',   'DATE_MATCH',  1, NULL, 1, 'ENABLED', '核销时校验票券场次日期 = 当前日期', NULL, NULL, 0, 0),
(9051000000000000024, 'event_session_checkin_rule', 9050000000000000007, '按时间窗匹配', 'TIME_WINDOW', 2, NULL, 1, 'ENABLED', '在 checkin_start_time ~ checkin_end_time 内可核销', NULL, NULL, 0, 0),
(9051000000000000025, 'event_session_checkin_rule', 9050000000000000007, '不限时段',     'ANY_TIME',   3, NULL, 1, 'ENABLED', '活动期内任意时间可核销', NULL, NULL, 0, 0);

-- ⑧ ticket_type.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000026, 'ticket_type_status',         9050000000000000008, '草稿',     'DRAFT',     1, 'gray',   1, 'ENABLED', '未开售', NULL, NULL, 0, 0),
(9051000000000000027, 'ticket_type_status',         9050000000000000008, '已开售',   'ON_SALE',   2, 'green',  1, 'ENABLED', '在开售时间内且可售', NULL, NULL, 0, 0),
(9051000000000000028, 'ticket_type_status',         9050000000000000008, '已停售',   'OFF_SHELF', 3, 'red',    1, 'ENABLED', '停售时间到达或人工停售', NULL, NULL, 0, 0),
(9051000000000000029, 'ticket_type_status',         9050000000000000008, '已售罄',   'SOLD_OUT',  4, 'orange', 1, 'ENABLED', 'available_stock = 0 由系统置位', NULL, NULL, 0, 0);

-- ⑨ ticket_type.ticket_category（2）—— VIP 是「强调」不是「错误」，故 orangered
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000030, 'ticket_type_ticket_category', 9050000000000000009, '普通票',   'NORMAL', 1, 'arcoblue',   1, 'ENABLED', 'entry_limit = 1，仅入场一次', NULL, NULL, 0, 0),
(9051000000000000031, 'ticket_type_ticket_category', 9050000000000000009, '贵宾票',   'VIP',     2, 'orangered',  1, 'ENABLED', 'entry_limit = N，多次入场特权（D5）', NULL, NULL, 0, 0);

-- ⑩ ticket_type.session_bind_type（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000032, 'ticket_type_session_bind_type', 9050000000000000010, '全场通用', 'EVENT_WIDE',     1, NULL, 1, 'ENABLED', 'session_id 为空，跨场次通用票', NULL, NULL, 0, 0),
(9051000000000000033, 'ticket_type_session_bind_type', 9050000000000000010, '单场次',   'SINGLE_SESSION', 2, NULL, 1, 'ENABLED', '绑定具体场次，按天购票', NULL, NULL, 0, 0);

-- ⑪ ticket_type.limit_scope（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000034, 'ticket_type_limit_scope',    9050000000000000011, '按活动累计', 'PER_EVENT',       1, NULL, 1, 'ENABLED', '限购在活动维度累计', NULL, NULL, 0, 0),
(9051000000000000035, 'ticket_type_limit_scope',    9050000000000000011, '按场次累计', 'PER_SESSION',     2, NULL, 1, 'ENABLED', '限购在场次维度累计', NULL, NULL, 0, 0),
(9051000000000000036, 'ticket_type_limit_scope',    9050000000000000011, '按票种累计', 'PER_TICKET_TYPE', 3, NULL, 1, 'ENABLED', '默认，限购在票种维度累计', NULL, NULL, 0, 0);

-- ⑫ ticket.status（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000037, 'ticket_status',              9050000000000000012, '待使用',   'UNUSED',       1, 'green',    1, 'ENABLED', '仍可入场（used_count < entry_limit）', NULL, NULL, 0, 0),
(9051000000000000038, 'ticket_status',              9050000000000000012, '已使用',   'USED',         2, 'arcoblue', 1, 'ENABLED', '入场次数已用尽', NULL, NULL, 0, 0),
(9051000000000000039, 'ticket_status',              9050000000000000012, '已失效',   'EXPIRED',      3, 'gray',     1, 'ENABLED', '过期未使用', NULL, NULL, 0, 0),
(9051000000000000040, 'ticket_status',              9050000000000000012, '转让中',   'TRANSFERRING', 4, 'orange',   1, 'ENABLED', '存在进行中的转让', NULL, NULL, 0, 0),
(9051000000000000041, 'ticket_status',              9050000000000000012, '已转让',   'TRANSFERRED',  5, 'gray',     1, 'ENABLED', '已完成转让，归属接收人', NULL, NULL, 0, 0),
(9051000000000000042, 'ticket_status',              9050000000000000012, '已作废',   'VOIDED',       6, 'red',      1, 'ENABLED', '被强制终止，不可入场不可转让；原因见 ticket.void_reason', NULL, NULL, 0, 0);

-- ⑬ ticket.source（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000043, 'ticket_source',              9050000000000000013, '购票获得', 'PURCHASE',   1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000044, 'ticket_source',              9050000000000000013, '赠送',     'GIFT',       2, NULL, 1, 'ENABLED', '官方赠送', NULL, NULL, 0, 0),
(9051000000000000045, 'ticket_source',              9050000000000000013, '受让获得', 'TRANSFER',   3, NULL, 1, 'ENABLED', '受让他人票券', NULL, NULL, 0, 0),
(9051000000000000046, 'ticket_source',              9050000000000000013, '兑换获得', 'REDEEM',     4, NULL, 1, 'ENABLED', '兑换码兑换（营销资产，本期 P1）', NULL, NULL, 0, 0),
(9051000000000000047, 'ticket_source',              9050000000000000013, '客服补发', 'COMPENSATE', 5, NULL, 1, 'ENABLED', 'ADM-F03 补发', NULL, NULL, 0, 0);

-- ⑭ ticket.void_reason（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000048, 'ticket_void_reason',         9050000000000000014, '退款作废',   'REFUND',     1, NULL, 1, 'ENABLED', '退款成功后票券作废（status = VOIDED）', NULL, NULL, 0, 0),
(9051000000000000049, 'ticket_void_reason',         9050000000000000014, '管理端作废', 'ADMIN_VOID', 2, NULL, 1, 'ENABLED', 'ADM-F04 人工作废（status = VOIDED）', NULL, NULL, 0, 0);

-- ⑮ cart_item.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000050, 'cart_item_status',           9050000000000000015, '有效',   'VALID',   1, 'green', 1, 'ENABLED', '可结算', NULL, NULL, 0, 0),
(9051000000000000051, 'cart_item_status',           9050000000000000015, '已失效', 'INVALID', 2, 'gray',  1, 'ENABLED', '票种停售 / 售罄 / 场次停用，C 端置灰', NULL, NULL, 0, 0);

-- ⑯ order.status（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000052, 'order_status',               9050000000000000016, '待支付',       'PENDING_PAY',     1, 'orange',   1, 'ENABLED', '已锁库存，等待支付', NULL, NULL, 0, 0),
(9051000000000000053, 'order_status',               9050000000000000016, '已支付',       'PAID',            2, 'green',    1, 'ENABLED', '支付成功已出票', NULL, NULL, 0, 0),
(9051000000000000054, 'order_status',               9050000000000000016, '已关闭',       'CLOSED',          3, 'gray',     1, 'ENABLED', '超时未付 / 运营关单，库存已释放', NULL, NULL, 0, 0),
(9051000000000000055, 'order_status',               9050000000000000016, '退款处理中',   'REFUND_APPLYING', 4, 'arcoblue', 1, 'ENABLED', '存在处理中的退款申请', NULL, NULL, 0, 0),
(9051000000000000056, 'order_status',               9050000000000000016, '已退款',       'REFUNDED',        5, 'red',      1, 'ENABLED', '退款完成。订单视角下「钱已退出」，故用 danger 而非 success', NULL, NULL, 0, 0),
(9051000000000000057, 'order_status',               9050000000000000016, '已完成',       'COMPLETED',       6, 'arcoblue', 1, 'ENABLED', '票券全部核销或活动结束', NULL, NULL, 0, 0);

-- ⑰ order.pay_type / payment_record.pay_type（1）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000058, 'order_pay_type',             9050000000000000017, '微信支付', 'WXPAY', 1, NULL, 1, 'ENABLED', '本期唯一支付方式；同时适用 payment_record.pay_type', NULL, NULL, 0, 0);

-- ⑱ order.source（1）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000059, 'order_source',               9050000000000000018, '微信小程序', 'MINIAPP', 1, NULL, 1, 'ENABLED', '本期唯一来源', NULL, NULL, 0, 0);

-- ⑲ payment_record.status（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000060, 'payment_record_status',      9050000000000000019, '待支付',       'PENDING',        1, 'orange',   1, 'ENABLED', '已下单未支付', NULL, NULL, 0, 0),
(9051000000000000061, 'payment_record_status',      9050000000000000019, '支付成功',     'SUCCESS',        2, 'green',    1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000062, 'payment_record_status',      9050000000000000019, '支付失败',     'FAIL',           3, 'red',      1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000063, 'payment_record_status',      9050000000000000019, '已关闭',       'CLOSED',         4, 'gray',     1, 'ENABLED', '关单', NULL, NULL, 0, 0),
(9051000000000000064, 'payment_record_status',      9050000000000000019, '部分退款',     'PARTIAL_REFUND', 5, 'arcoblue', 1, 'ENABLED', '部分退款场景（预留）', NULL, NULL, 0, 0),
(9051000000000000065, 'payment_record_status',      9050000000000000019, '已全额退款',   'REFUNDED',       6, 'red',      1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ⑳ refund_apply.status（7）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000066, 'refund_apply_status',        9050000000000000020, '待初审',     'APPLIED',        1, 'orange',   1, 'ENABLED', 'C 端提交后初始状态', NULL, NULL, 0, 0),
(9051000000000000067, 'refund_apply_status',        9050000000000000020, '待复核',     'FIRST_APPROVED', 2, 'arcoblue', 1, 'ENABLED', '初审通过，等待财务复核', NULL, NULL, 0, 0),
(9051000000000000068, 'refund_apply_status',        9050000000000000020, '复核通过',   'APPROVED',       3, 'green',    1, 'ENABLED', '等待执行退款', NULL, NULL, 0, 0),
(9051000000000000069, 'refund_apply_status',        9050000000000000020, '退款中',     'REFUNDING',      4, 'arcoblue', 1, 'ENABLED', '已调用微信退款 API，等待结果', NULL, NULL, 0, 0),
(9051000000000000070, 'refund_apply_status',        9050000000000000020, '已退款',     'REFUNDED',       5, 'green',    1, 'ENABLED', '退款成功（成功终态）', NULL, NULL, 0, 0),
(9051000000000000071, 'refund_apply_status',        9050000000000000020, '退款失败',   'FAILED',         6, 'red',      1, 'ENABLED', '微信退款重试耗尽，待人工介入', NULL, NULL, 0, 0),
(9051000000000000072, 'refund_apply_status',        9050000000000000020, '已驳回',     'REJECTED',       7, 'gray',     1, 'ENABLED', '初审或复核驳回', NULL, NULL, 0, 0);

-- ㉑ refund_apply.reason_type（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000073, 'refund_apply_reason_type',   9050000000000000021, '行程有变',       'CHANGE_PLAN', 1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000074, 'refund_apply_reason_type',   9050000000000000021, '买错票种 / 场次', 'BUY_MISTAKE', 2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000075, 'refund_apply_reason_type',   9050000000000000021, '活动变更 / 取消', 'EVENT_CHANGE', 3, NULL, 1, 'ENABLED', '主办方原因', NULL, NULL, 0, 0),
(9051000000000000076, 'refund_apply_reason_type',   9050000000000000021, '重复购买',       'DUPLICATE',    4, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000077, 'refund_apply_reason_type',   9050000000000000021, '其他',           'OTHER',        5, NULL, 1, 'ENABLED', '需填写说明', NULL, NULL, 0, 0);

-- ㉒ verify_record.verify_method（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000078, 'verify_record_verify_method', 9050000000000000022, '摄像头扫码', 'CAMERA',  1, NULL, 1, 'ENABLED', 'PC / 移动端摄像头', NULL, NULL, 0, 0),
(9051000000000000079, 'verify_record_verify_method', 9050000000000000022, '扫码枪',     'SCANNER', 2, NULL, 1, 'ENABLED', 'PC 扫码枪输入', NULL, NULL, 0, 0),
(9051000000000000080, 'verify_record_verify_method', 9050000000000000022, '手工输码',   'MANUAL',  3, NULL, 1, 'ENABLED', '扫码失败兜底（ADM-G03）', NULL, NULL, 0, 0);

-- ㉓ verify_record.verify_channel（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000081, 'verify_record_client',        9050000000000000023, 'PC 端',     'PC',     1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000082, 'verify_record_client',        9050000000000000023, '移动端',   'MOBILE', 2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ㉔ pass.type（8）—— 类型已在 V1/V2 种过，这里只做口径对齐，不重复插入取值
--     （dict_type / dict_data 的 INSERT IGNORE 在下方统一执行）

-- ㉕ pass.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000083, 'pass_status',                 9050000000000000025, '待使用',   'UNUSED',  1, 'green', 1, 'ENABLED', '有效期内可反复核验；核验后仍为 UNUSED', NULL, NULL, 0, 0),
(9051000000000000084, 'pass_status',                 9050000000000000025, '已失效',   'EXPIRED', 2, 'gray',  1, 'ENABLED', '超出有效期', NULL, NULL, 0, 0),
(9051000000000000085, 'pass_status',                 9050000000000000025, '已作废',   'VOIDED',  3, 'red',   1, 'ENABLED', '管理端吊销，不可核验', NULL, NULL, 0, 0);

-- ㉖ pass_apply.audit_status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000086, 'pass_apply_audit_status',     9050000000000000026, '审核中',   'PENDING',  1, 'orange',   1, 'ENABLED', '初始状态', NULL, NULL, 0, 0),
(9051000000000000087, 'pass_apply_audit_status',     9050000000000000026, '已通过',   'APPROVED',  2, 'green',    1, 'ENABLED', '通过后生成 pass', NULL, NULL, 0, 0),
(9051000000000000088, 'pass_apply_audit_status',     9050000000000000026, '已退回',   'RETURNED',  3, 'arcoblue', 1, 'ENABLED', '可修改后重新提交', NULL, NULL, 0, 0),
(9051000000000000089, 'pass_apply_audit_status',     9050000000000000026, '未通过',   'REJECTED',  4, 'red',      1, 'ENABLED', '终态', NULL, NULL, 0, 0);

-- ㉗ transfer_record.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000090, 'transfer_record_status',      9050000000000000027, '待领取',   'PENDING',   1, 'orange',   1, 'ENABLED', '已发起，等待领取', NULL, NULL, 0, 0),
(9051000000000000091, 'transfer_record_status',      9050000000000000027, '已领取',   'CLAIMED',   2, 'green',    1, 'ENABLED', '完成转让，凭证归属接收人', NULL, NULL, 0, 0),
(9051000000000000092, 'transfer_record_status',      9050000000000000027, '已取消',   'CANCELLED', 3, 'gray',     1, 'ENABLED', '发起人主动取消', NULL, NULL, 0, 0),
(9051000000000000093, 'transfer_record_status',      9050000000000000027, '已过期',   'EXPIRED',   4, 'gray',     1, 'ENABLED', '超时未领取', NULL, NULL, 0, 0);

-- ㉘ signup_item.status（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000094, 'signup_item_status',          9050000000000000028, '草稿',     'DRAFT',       1, 'gray',   1, 'ENABLED', '未发布', NULL, NULL, 0, 0),
(9051000000000000095, 'signup_item_status',          9050000000000000028, '未开始',   'NOT_STARTED', 2, 'orange', 1, 'ENABLED', '未到报名开始时间', NULL, NULL, 0, 0),
(9051000000000000096, 'signup_item_status',          9050000000000000028, '报名中',   'SIGNING',      3, 'green',  1, 'ENABLED', '报名窗口内', NULL, NULL, 0, 0),
(9051000000000000097, 'signup_item_status',          9050000000000000028, '已结束',   'CLOSED',       4, 'red',    1, 'ENABLED', '名额已锁定且不可再报名，故用 danger（非中性）', NULL, NULL, 0, 0),
(9051000000000000098, 'signup_item_status',          9050000000000000028, '已完结',   'FINISHED',     5, 'gray',   1, 'ENABLED', '活动结束', NULL, NULL, 0, 0);

-- ㉙ signup_record.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000099, 'signup_record_status',        9050000000000000029, '申请中',   'PENDING',  1, 'orange',   1, 'ENABLED', '已提交待审核', NULL, NULL, 0, 0),
(9051000000000000100, 'signup_record_status',        9050000000000000029, '已通过',   'APPROVED',  2, 'green',    1, 'ENABLED', '审核通过', NULL, NULL, 0, 0),
(9051000000000000101, 'signup_record_status',        9050000000000000029, '已退回',   'RETURNED',  3, 'arcoblue', 1, 'ENABLED', '可修改后重新提交，非终态', NULL, NULL, 0, 0),
(9051000000000000102, 'signup_record_status',        9050000000000000029, '未通过',   'REJECTED',  4, 'red',      1, 'ENABLED', '终态且不可逆', NULL, NULL, 0, 0);

-- ㉚ signup_record.notify_status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000103, 'signup_record_notify_status', 9050000000000000030, '未推送',   'NOT_SENT', 1, 'gray',   1, 'ENABLED', '初始状态', NULL, NULL, 0, 0),
(9051000000000000104, 'signup_record_notify_status', 9050000000000000030, '已推送',   'SENT',     2, 'green',  1, 'ENABLED', '订阅消息推送成功（幂等，不重复推送）', NULL, NULL, 0, 0),
(9051000000000000105, 'signup_record_notify_status', 9050000000000000030, '推送失败', 'FAILED',   3, 'red',    1, 'ENABLED', '可重试', NULL, NULL, 0, 0);

-- ㉛ signup_record.checkin_type（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000106, 'signup_record_checkin_type',  9050000000000000031, '自助签到', 'SELF',  1, NULL, 1, 'ENABLED', '扫码自助', NULL, NULL, 0, 0),
(9051000000000000107, 'signup_record_checkin_type',  9050000000000000031, '手工补签', 'ADMIN', 2, NULL, 1, 'ENABLED', '管理端补签并留痕', NULL, NULL, 0, 0);

-- ㉜ signup_material.material_type（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000108, 'signup_material_material_type', 9050000000000000032, '身份证件',        'ID_CARD',    1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000109, 'signup_material_material_type', 9050000000000000032, '个人照片',        'PHOTO',      2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000110, 'signup_material_material_type', 9050000000000000032, '工作 / 任职证明', 'WORK_PROOF', 3, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000111, 'signup_material_material_type', 9050000000000000032, '作品集',          'PORTFOLIO',  4, NULL, 1, 'ENABLED', 'COSER / 摄影师资质', NULL, NULL, 0, 0),
(9051000000000000112, 'signup_material_material_type', 9050000000000000032, '其他',            'OTHER',      5, NULL, 1, 'ENABLED', '兜底', NULL, NULL, 0, 0);

-- ㉝ signup_material.file_type（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000113, 'signup_material_file_type',   9050000000000000033, '图片', 'IMAGE', 1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000114, 'signup_material_file_type',   9050000000000000033, 'PDF',  'PDF',   2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000115, 'signup_material_file_type',   9050000000000000033, '文档', 'DOC',   3, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000116, 'signup_material_file_type',   9050000000000000033, '其他', 'OTHER', 4, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ㉞ signup_checkin.checkin_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000117, 'signup_checkin_checkin_type', 9050000000000000034, '自助扫码', 'SELF',    1, NULL, 1, 'ENABLED', 'C 端 API-C-104；checkin_admin_id 为空', NULL, NULL, 0, 0),
(9051000000000000118, 'signup_checkin_checkin_type', 9050000000000000034, '手工补签', 'ADMIN',   2, NULL, 1, 'ENABLED', 'checkin_admin_id 非空、checkin_remark 必填（SIG-13）', NULL, NULL, 0, 0),
(9051000000000000119, 'signup_checkin_checkin_type', 9050000000000000034, '撤销签到', 'REVOKE',  3, NULL, 1, 'ENABLED', '回滚 signup_record.checked_in', NULL, NULL, 0, 0);

-- ㉟ signup_checkin.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000120, 'signup_checkin_status',       9050000000000000035, '已签到',   'CHECKED_IN', 1, 'green', 1, 'ENABLED', '初始态', NULL, NULL, 0, 0),
(9051000000000000121, 'signup_checkin_status',       9050000000000000035, '已取消',   'CANCELLED',  2, 'gray',  1, 'ENABLED', '撤销后置此态，流水保留供审计', NULL, NULL, 0, 0);

-- ㊱ message.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000122, 'message_status',              9050000000000000036, '待审核',   'PENDING',  1, 'orange', 1, 'ENABLED', '初始状态，C 端不展示', NULL, NULL, 0, 0),
(9051000000000000123, 'message_status',              9050000000000000036, '已展示',   'VISIBLE',  2, 'green',  1, 'ENABLED', '审核通过，C 端正常展示', NULL, NULL, 0, 0),
(9051000000000000124, 'message_status',              9050000000000000036, '已隐藏',   'HIDDEN',   3, 'gray',   1, 'ENABLED', 'C 端不展示，数据保留（ADM-I02）', NULL, NULL, 0, 0),
(9051000000000000125, 'message_status',              9050000000000000036, '已删除',   'DELETED',  4, 'red',    1, 'ENABLED', '逻辑删除（deleted = 1）', NULL, NULL, 0, 0);

-- ㊲ message.intercept_type（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000126, 'message_intercept_type',      9050000000000000037, '未命中',       'NONE',     1, 'gray',     1, 'ENABLED', '正常发布', NULL, NULL, 0, 0),
(9051000000000000127, 'message_intercept_type',      9050000000000000037, '替换',         'REPLACE',  2, 'arcoblue', 1, 'ENABLED', '敏感词替换为 * 后展示', NULL, NULL, 0, 0),
(9051000000000000128, 'message_intercept_type',      9050000000000000037, '拦截不展示',   'REJECT',   3, 'red',      1, 'ENABLED', '默认策略（2026-09-29 裁决），仍落库留痕', NULL, NULL, 0, 0),
(9051000000000000129, 'message_intercept_type',      9050000000000000037, '转人工待审',   'REVIEW',   4, 'orange',   1, 'ENABLED', '不展示（message.status = PENDING），等待人工审核', NULL, NULL, 0, 0);

-- ㊳ message_report.reason_type（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000130, 'message_report_reason_type',  9050000000000000038, '交易内容',       'TRADE',  1, NULL, 1, 'ENABLED', '换票 / 求票 / 出售（本项目重点拦截项 D3）', NULL, NULL, 0, 0),
(9051000000000000131, 'message_report_reason_type',  9050000000000000038, '广告',           'AD',     2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000132, 'message_report_reason_type',  9050000000000000038, '辱骂 / 人身攻击', 'ABUSE',  3, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000133, 'message_report_reason_type',  9050000000000000038, '色情低俗',       'PORN',   4, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000134, 'message_report_reason_type',  9050000000000000038, '诈骗',           'FRAUD',  5, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000135, 'message_report_reason_type',  9050000000000000038, '其他',           'OTHER',  6, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ㊴ message_report.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000136, 'message_report_status',       9050000000000000039, '待处理',   'PENDING',  1, 'orange', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000137, 'message_report_status',       9050000000000000039, '已处置',   'ACCEPTED', 2, 'green',  1, 'ENABLED', '隐藏留言 / 封禁用户等', NULL, NULL, 0, 0),
(9051000000000000138, 'message_report_status',       9050000000000000039, '已忽略',   'IGNORED',  3, 'gray',   1, 'ENABLED', '举报不成立', NULL, NULL, 0, 0);

-- ㊵ sensitive_word.level（4）—— 色阶递进：处置动作越强，视觉紧迫感越高
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000139, 'sensitive_word_level',        9050000000000000040, '仅提示',   'WARN',      1, 'orange', 1, 'ENABLED', '命中仅告警，不拦截', NULL, NULL, 0, 0),
(9051000000000000140, 'sensitive_word_level',        9050000000000000040, '替换',     'REPLACE',   2, 'arcoblue', 1, 'ENABLED', '用 replacement 替换后放行', NULL, NULL, 0, 0),
(9051000000000000141, 'sensitive_word_level',        9050000000000000040, '拦截待审', 'INTERCEPT', 3, 'red',    1, 'ENABLED', '落 message.status = PENDING 转人工', NULL, NULL, 0, 0),
(9051000000000000142, 'sensitive_word_level',        9050000000000000040, '拒绝发布', 'REJECT',    4, 'red',    1, 'ENABLED', '返回 40801，不落库可见（默认策略）', NULL, NULL, 0, 0);

-- ㊶ notice.notice_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000143, 'notice_notice_type',          9050000000000000041, '全站公告',   'SITE',  1, NULL, 1, 'ENABLED', 'event_id 为空', NULL, NULL, 0, 0),
(9051000000000000144, 'notice_notice_type',          9050000000000000041, '首页弹窗',   'HOME',  2, NULL, 1, 'ENABLED', 'event_id 为空', NULL, NULL, 0, 0),
(9051000000000000145, 'notice_notice_type',          9050000000000000041, '活动公告',   'EVENT', 3, NULL, 1, 'ENABLED', 'event_id 必填', NULL, NULL, 0, 0);

-- ㊷ notice.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000146, 'notice_status',               9050000000000000042, '草稿',     'DRAFT',     1, 'gray',   1, 'ENABLED', '仅管理端可见', NULL, NULL, 0, 0),
(9051000000000000147, 'notice_status',               9050000000000000042, '已发布',   'PUBLISHED', 2, 'green',  1, 'ENABLED', 'C 端可见（须在生效时段内）', NULL, NULL, 0, 0),
(9051000000000000148, 'notice_status',               9050000000000000042, '已下线',   'OFFLINE',   3, 'orange', 1, 'ENABLED', 'C 端不可视', NULL, NULL, 0, 0);

-- ㊸ banner.position（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000149, 'banner_position',             9050000000000000043, '首页顶部',   'HOME_TOP',    1, NULL, 1, 'ENABLED', '小程序首页轮播位', NULL, NULL, 0, 0),
(9051000000000000150, 'banner_position',             9050000000000000043, '活动详情页', 'EVENT_DETAIL', 2, NULL, 1, 'ENABLED', '详情页推广位', NULL, NULL, 0, 0),
(9051000000000000151, 'banner_position',             9050000000000000043, '报名页顶部', 'SIGNUP_TOP',   3, NULL, 1, 'ENABLED', '报名 Tab 推广位', NULL, NULL, 0, 0);

-- ㊹ banner.jump_type（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000152, 'banner_jump_type',            9050000000000000044, '跳转活动',     'EVENT', 1, NULL, 1, 'ENABLED', 'jump_value = 活动 ID', NULL, NULL, 0, 0),
(9051000000000000153, 'banner_jump_type',            9050000000000000044, '跳转外链',     'URL',   2, NULL, 1, 'ENABLED', 'jump_value = URL', NULL, NULL, 0, 0),
(9051000000000000154, 'banner_jump_type',            9050000000000000044, '跳转小程序页', 'PAGE',  3, NULL, 1, 'ENABLED', 'jump_value = 页面路径', NULL, NULL, 0, 0),
(9051000000000000155, 'banner_jump_type',            9050000000000000044, '不跳转',       'NONE',  4, NULL, 1, 'ENABLED', '仅展示', NULL, NULL, 0, 0);

-- ㊺ banner.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000156, 'banner_status',               9050000000000000045, '已上线', 'ONLINE',  1, 'green',  1, 'ENABLED', '展示中', NULL, NULL, 0, 0),
(9051000000000000157, 'banner_status',               9050000000000000045, '已下线', 'OFFLINE', 2, 'orange', 1, 'ENABLED', '不展示。下线是可逆操作，用 warning 而非 danger', NULL, NULL, 0, 0);

-- ㊻ cms_config.config_group（5）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000158, 'cms_config_group',            9050000000000000046, '协议文案',   'AGREEMENT',        1, NULL, 1, 'ENABLED', '用户协议 / 隐私政策（ADM-L04）', NULL, NULL, 0, 0),
(9051000000000000159, 'cms_config_group',            9050000000000000046, '客服配置',   'CUSTOMER_SERVICE', 2, NULL, 1, 'ENABLED', '微信客服 / 电话 / 工作时间（ADM-L03）', NULL, NULL, 0, 0),
(9051000000000000160, 'cms_config_group',            9050000000000000046, '页面配置',   'PAGE',              3, NULL, 1, 'ENABLED', '首页模块顺序与开关（ADM-L05）', NULL, NULL, 0, 0),
(9051000000000000161, 'cms_config_group',            9050000000000000046, '公告配置',   'ANNOUNCEMENT',      4, NULL, 1, 'ENABLED', '首页 / 活动页公告（ADM-L02）', NULL, NULL, 0, 0),
(9051000000000000162, 'cms_config_group',            9050000000000000046, '支付配置',   'PAY',               5, NULL, 1, 'ENABLED', '支付超时时间等参数', NULL, NULL, 0, 0);

-- ㊼ cms_config.content_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000163, 'cms_config_content_type',     9050000000000000047, '纯文本',       'TEXT',      1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000164, 'cms_config_content_type',     9050000000000000047, '富文本 HTML', 'RICH_TEXT', 2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000165, 'cms_config_content_type',     9050000000000000047, 'JSON 结构',    'JSON',      3, NULL, 1, 'ENABLED', '页面配置类', NULL, NULL, 0, 0);

-- ㊽ cms_config.status（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000166, 'cms_config_status',           9050000000000000048, '启用',   'ENABLED',  1, 'green', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000167, 'cms_config_status',           9050000000000000048, '停用',   'DISABLED', 2, 'gray',  1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- ㊾ coupon.coupon_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000168, 'coupon_coupon_type',          9050000000000000049, '满减券',         'FULL_REDUCTION', 1, NULL, 1, 'ENABLED', '用 discount_amount', NULL, NULL, 0, 0),
(9051000000000000169, 'coupon_coupon_type',          9050000000000000049, '折扣券',         'DISCOUNT',       2, NULL, 1, 'ENABLED', '用 discount_rate（折 ×10）/ max_discount', NULL, NULL, 0, 0),
(9051000000000000170, 'coupon_coupon_type',          9050000000000000049, '无门槛现金券',   'CASH',           3, NULL, 1, 'ENABLED', '用 discount_amount，min_amount = 0', NULL, NULL, 0, 0);

-- ㊿ coupon.scope_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000171, 'coupon_scope_type',           9050000000000000050, '全场通用',   'ALL',         1, NULL, 1, 'ENABLED', 'scope_ids 为空', NULL, NULL, 0, 0),
(9051000000000000172, 'coupon_scope_type',           9050000000000000050, '指定活动',   'EVENT',       2, NULL, 1, 'ENABLED', 'scope_ids = 逗号分隔 event.id', NULL, NULL, 0, 0),
(9051000000000000173, 'coupon_scope_type',           9050000000000000050, '指定票种',   'TICKET_TYPE', 3, NULL, 1, 'ENABLED', 'scope_ids = 逗号分隔 ticket_type.id', NULL, NULL, 0, 0);

-- 51 coupon_grant.grant_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000174, 'coupon_grant_grant_type',     9050000000000000051, '定向发放',   'TARGETED', 1, NULL, 1, 'ENABLED', 'batch_no 为空', NULL, NULL, 0, 0),
(9051000000000000175, 'coupon_grant_grant_type',     9050000000000000051, '批量发放',   'BATCH',    2, NULL, 1, 'ENABLED', 'batch_no 非空', NULL, NULL, 0, 0),
(9051000000000000176, 'coupon_grant_grant_type',     9050000000000000051, '兑换码兑换', 'REDEEM',   3, NULL, 1, 'ENABLED', 'C 端 API-C-107（P1）', NULL, NULL, 0, 0);

-- 52 coupon_grant.status（4）—— USED 是「已核销」正向终态，与 ticket_status.USED 的「已使用」刻意不同色
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000177, 'coupon_grant_status',         9050000000000000052, '未使用',   'UNUSED',  1, 'arcoblue', 1, 'ENABLED', '初始态', NULL, NULL, 0, 0),
(9051000000000000178, 'coupon_grant_status',         9050000000000000052, '已使用',   'USED',    2, 'green',    1, 'ENABLED', 'used_time / order_id / used_amount 非空', NULL, NULL, 0, 0),
(9051000000000000179, 'coupon_grant_status',         9050000000000000052, '已作废',   'VOIDED',  3, 'gray',     1, 'ENABLED', '运营作废', NULL, NULL, 0, 0),
(9051000000000000180, 'coupon_grant_status',         9050000000000000052, '已过期',   'EXPIRED', 4, 'orange',   1, 'ENABLED', '超 valid_end_time，仍需运营关注', NULL, NULL, 0, 0);

-- 53 redeem_code.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000181, 'redeem_code_status',          9050000000000000053, '未使用',   'UNUSED',  1, 'arcoblue', 1, 'ENABLED', '初始态', NULL, NULL, 0, 0),
(9051000000000000182, 'redeem_code_status',          9050000000000000053, '已使用',   'USED',    2, 'green',    1, 'ENABLED', 'used_user_id / used_time / order_id 非空', NULL, NULL, 0, 0),
(9051000000000000183, 'redeem_code_status',          9050000000000000053, '已作废',   'VOIDED',  3, 'gray',     1, 'ENABLED', 'MKT-09（单码粒度不可达，见 DATA-MODEL §5.7.12）', NULL, NULL, 0, 0);

-- 54 stock_adjust_log.adjust_type（7）—— 色阶表达动作性质而非好坏
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000184, 'stock_adjust_log_adjust_type', 9050000000000000054, '增加',       'INCREASE', 1, 'green',    1, 'ENABLED', '手动加库存', NULL, NULL, 0, 0),
(9051000000000000185, 'stock_adjust_log_adjust_type', 9050000000000000054, '减少',       'DECREASE', 2, 'red',      1, 'ENABLED', '手动减库存', NULL, NULL, 0, 0),
(9051000000000000186, 'stock_adjust_log_adjust_type', 9050000000000000054, '直接设置',   'SET',      3, 'arcoblue', 1, 'ENABLED', '覆盖式设置总库存', NULL, NULL, 0, 0),
(9051000000000000187, 'stock_adjust_log_adjust_type', 9050000000000000054, '锁定',       'LOCK',     4, 'orange',   1, 'ENABLED', '下单锁定库存', NULL, NULL, 0, 0),
(9051000000000000188, 'stock_adjust_log_adjust_type', 9050000000000000054, '释放',       'UNLOCK',   5, 'arcoblue', 1, 'ENABLED', '关单 / 超时释放锁定', NULL, NULL, 0, 0),
(9051000000000000189, 'stock_adjust_log_adjust_type', 9050000000000000054, '售出',       'SELL',     6, 'green',    1, 'ENABLED', '支付成功，锁定转已售', NULL, NULL, 0, 0),
(9051000000000000190, 'stock_adjust_log_adjust_type', 9050000000000000054, '回滚',       'ROLLBACK', 7, 'orange',   1, 'ENABLED', '退款回滚库存', NULL, NULL, 0, 0);

-- 55 stock_adjust_log.source（6）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000191, 'stock_adjust_log_source',      9050000000000000055, '管理端手动',   'MANUAL',  1, NULL, 1, 'ENABLED', '运营调整（ADM-D03）', NULL, NULL, 0, 0),
(9051000000000000192, 'stock_adjust_log_source',      9050000000000000055, '下单锁定',     'ORDER',  2, NULL, 1, 'ENABLED', 'C 端下单', NULL, NULL, 0, 0),
(9051000000000000193, 'stock_adjust_log_source',      9050000000000000055, '支付售出',     'PAY',    3, NULL, 1, 'ENABLED', 'C 端支付成功', NULL, NULL, 0, 0),
(9051000000000000194, 'stock_adjust_log_source',      9050000000000000055, '关单释放',     'CANCEL', 4, NULL, 1, 'ENABLED', '超时 / 运营关单', NULL, NULL, 0, 0),
(9051000000000000195, 'stock_adjust_log_source',      9050000000000000055, '退款回滚',     'REFUND', 5, NULL, 1, 'ENABLED', '退款成功', NULL, NULL, 0, 0),
(9051000000000000196, 'stock_adjust_log_source',      9050000000000000055, '系统任务',     'SYSTEM', 6, NULL, 1, 'ENABLED', '定时任务 / 初始化', NULL, NULL, 0, 0);

-- 56 export_task.export_type（8）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000197, 'export_task_export_type',      9050000000000000056, '订单导出',       'ORDER',       1, NULL, 1, 'ENABLED', 'ADM-E05 异步导出', NULL, NULL, 0, 0),
(9051000000000000198, 'export_task_export_type',      9050000000000000056, '报名导出',       'SIGNUP',      2, NULL, 1, 'ENABLED', 'ADM-H 名单导出', NULL, NULL, 0, 0),
(9051000000000000199, 'export_task_export_type',      9050000000000000056, '核销记录导出',   'VERIFY',      3, NULL, 1, 'ENABLED', 'ADM-M04', NULL, NULL, 0, 0),
(9051000000000000200, 'export_task_export_type',      9050000000000000056, '销售数据导出',   'SALES',       4, NULL, 1, 'ENABLED', 'ADM-M01', NULL, NULL, 0, 0),
(9051000000000000201, 'export_task_export_type',      9050000000000000056, '场次数据导出',   'SESSION',     5, NULL, 1, 'ENABLED', 'ADM-M02', NULL, NULL, 0, 0),
(9051000000000000202, 'export_task_export_type',      9050000000000000056, '退款数据导出',   'REFUND',      6, NULL, 1, 'ENABLED', 'ADM-E04', NULL, NULL, 0, 0),
(9051000000000000203, 'export_task_export_type',      9050000000000000056, '用户数据导出',   'USER',        7, NULL, 1, 'ENABLED', 'ADM-J', NULL, NULL, 0, 0),
(9051000000000000204, 'export_task_export_type',      9050000000000000056, '兑换码导出',     'REDEEM_CODE', 8, NULL, 1, 'ENABLED', 'MKT-06', NULL, NULL, 0, 0);

-- 57 export_task.status（4）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000205, 'export_task_status',           9050000000000000057, '排队中',   'QUEUED',  1, 'gray',     1, 'ENABLED', '任务已创建待执行', NULL, NULL, 0, 0),
(9051000000000000206, 'export_task_status',           9050000000000000057, '执行中',   'RUNNING', 2, 'arcoblue', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000207, 'export_task_status',           9050000000000000057, '成功',     'SUCCESS', 3, 'green',    1, 'ENABLED', 'finished_at 非空', NULL, NULL, 0, 0),
(9051000000000000208, 'export_task_status',           9050000000000000057, '失败',     'FAILED',  4, 'red',      1, 'ENABLED', 'error_msg 非空', NULL, NULL, 0, 0);

-- 58 admin_user.status（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000209, 'admin_user_status',            9050000000000000058, '启用',   'ENABLED',  1, 'green', 1, 'ENABLED', '可登录', NULL, NULL, 0, 0),
(9051000000000000210, 'admin_user_status',            9050000000000000058, '停用',   'DISABLED', 2, 'gray',  1, 'ENABLED', '在线令牌立即失效（ADM-A02）', NULL, NULL, 0, 0),
(9051000000000000211, 'admin_user_status',            9050000000000000058, '已锁定', 'LOCKED',   3, 'red',   1, 'ENABLED', '连续登录失败 5 次自动锁定（ADM-A01）', NULL, NULL, 0, 0);

-- 59 admin_role.data_scope（1）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000212, 'admin_role_data_scope',        9050000000000000059, '全部数据', 'ALL', 1, NULL, 1, 'ENABLED', '本期唯一取值（单体主办方，Q14 不做多租户）', NULL, NULL, 0, 0);

-- 60 admin_menu.menu_type（3）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000213, 'admin_menu_menu_type',         9050000000000000060, '目录',           'DIR',    1, NULL, 1, 'ENABLED', '一级分组', NULL, NULL, 0, 0),
(9051000000000000214, 'admin_menu_menu_type',         9050000000000000060, '菜单',           'MENU',   2, NULL, 1, 'ENABLED', '页面级', NULL, NULL, 0, 0),
(9051000000000000215, 'admin_menu_menu_type',         9050000000000000060, '按钮 / 权限点',  'BUTTON', 3, NULL, 1, 'ENABLED', '按钮级权限 perm_code', NULL, NULL, 0, 0);

-- 61 admin_operation_log.result（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000216, 'admin_operation_log_result',   9050000000000000061, '成功', 'SUCCESS', 1, 'green', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000217, 'admin_operation_log_result',   9050000000000000061, '失败', 'FAIL',    2, 'red',   1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- 62 admin_login_log.login_type（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000218, 'admin_login_log_login_type',   9050000000000000062, '登录', 'LOGIN',  1, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000219, 'admin_login_log_login_type',   9050000000000000062, '登出', 'LOGOUT', 2, NULL, 1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- 63 admin_login_log.result（2）
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000220, 'admin_login_log_result',       9050000000000000063, '成功', 'SUCCESS', 1, 'green', 1, 'ENABLED', NULL, NULL, NULL, 0, 0),
(9051000000000000221, 'admin_login_log_result',       9050000000000000063, '失败', 'FAIL',    2, 'red',   1, 'ENABLED', NULL, NULL, NULL, 0, 0);

-- 64 common.enable_status（2）—— 字典 / 角色 / 菜单 / 内容配置通用启用态
INSERT IGNORE INTO `dict_data`
(`id`, `dict_code`, `dict_type_id`, `label`, `value`, `sort`, `css_class`, `is_system`, `status`, `remark`, `created_by`, `updated_by`, `version`, `deleted`) VALUES
(9051000000000000222, 'common_enable_status',         9050000000000000064, '启用',   'ENABLED',  1, 'green', 1, 'ENABLED', 'dict_type.status / dict_data.status / admin_role.status / admin_menu.status', NULL, NULL, 0, 0),
(9051000000000000223, 'common_enable_status',         9050000000000000064, '停用',   'DISABLED', 2, 'gray',  1, 'ENABLED', '同上停用态', NULL, NULL, 0, 0);


-- =====================================================================
-- 四、pass.type 八值的样式与内置标记对齐
--   V1 种了 7 条、V2 加了 VOLUNTEER，共 8 条，取值与本迁移口径一致，此处只补 css_class
--   （V1 建表时该列存在但未填值，导致字典页上的标签取不到色）。
-- =====================================================================
UPDATE `dict_data`
SET `css_class` = 'arcoblue',
    `is_system` = 1
WHERE `dict_code` = 'pass_type' AND `deleted` = 0;

-- 「工作人员凭证」与「志愿者凭证」是**强调标识**（身份类凭证），改用 gold 与其余区分
UPDATE `dict_data`
SET `css_class` = 'gold'
WHERE `dict_code` = 'pass_type' AND `value` = 'STAFF' AND `deleted` = 0;

UPDATE `dict_data`
SET `css_class` = 'gold'
WHERE `dict_code` = 'pass_type' AND `value` = 'VOLUNTEER' AND `deleted` = 0;


-- =====================================================================
-- 五、本次裁决（订正三处历史漂移，文案以**业务表列注释**为准）
--   裁决原则：业务表 DDL 的 COMMENT 是最贴近运行的一层且不随前端改，
--             故以其为准；DATA-MODEL §6 与之对齐；前端硬编码按本结果订正。
--
--   ① refund_apply.status.APPROVED
--      DATA-MODEL §6「复核通过」= V1 列注释「复核通过」= 本迁移 ✓
--      status-map.ts 原写「已通过」、enums.js 原写「待退款」→ 均以本迁移为准。
--      注：C 端看到的其实是「已通过复核，等待打款」，若运营想对 C 端显示
--      「待退款」更贴切，应在字典管理页改 label 即可，无需改代码 —— 这正是
--      字典存在的意义；但**默认值**取 DDL 口径，避免与文档打架。
--
--   ② signup_item.status.CLOSED
--      DATA-MODEL §6「已结束」= V1 列注释「已结束」= 本迁移 ✓
--      enums.js 原写「已截止」→ 订正。
--
--   ③ ticket_type.status.ON_SALE
--      DATA-MODEL §6「已开售」= V1 列注释「已开售」= 本迁移 ✓
--      enums.js 原写「在售」→ 订正。
--      ⚠️ 注意 event.status.ON_SALE 的文案是「已上架」（活动域），
--        与票种域的「已开售」是两个不同的字典组，不可混用。
--
--   ④ ticket_type 的类位列名是 `ticket_category`（V1:191 确认），
--      DATA-MODEL §6 组名写作 `ticket_type.category` 有歧义，
--      本迁移据实际列名定 dict_code = `ticket_type_ticket_category`。
--
--   ⑤ pass.type 已是**八值**（V2 加 VOLUNTEER），
--      DATA-MODEL §6「七值」与 miniapp constants/enums.js 的 7 条均已过期。
-- =====================================================================