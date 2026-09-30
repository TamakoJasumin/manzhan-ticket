package com.manzhan.domain.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.admin.entity.AdminUser;

/**
 * 管理员账号 Mapper。
 *
 * <p>本包<b>只被 manzhan-api-admin 扫描</b> —— C 端启动类的 {@code @MapperScan} 刻意不含它，
 * 因此「C 端禁止访问 admin_* 表」是启动期事实（ARCHITECTURE.md §5.1 / §11 风险 3）。
 */
public interface AdminUserMapper extends BaseMapper<AdminUser> {
}
