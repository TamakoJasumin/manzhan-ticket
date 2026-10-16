package com.manzhan.domain.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.BlockAttackInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 拦截器配置。
 *
 * <p>注意：{@code @MapperScan} <b>不放在这里</b>，而是放在两个启动类上并显式列出域包。
 * 原因是 C 端必须扫不到 {@code com.manzhan.domain.admin.mapper}，
 * 从而让「C 端禁止访问 admin_* 表」从口头纪律变成启动期事实（见 ARCHITECTURE.md §11 风险 3）。
 *
 * <p>本模块通过 {@code @ComponentScan("com.manzhan.domain")} 被两个应用加载。
 */
@Configuration
public class MybatisPlusConfig {

    /** 与契约一致：pageSize 最大 100（见 API-CONTRACTS.md（管理端篇） §2.5） */
    private static final long MAX_PAGE_SIZE = 100L;

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        // 乐观锁：@Version 生效的前提（库存字段并发控制核心）
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());

        // 防全表更新/删除事故：拦截不带 where 的 update/delete
        interceptor.addInnerInterceptor(new BlockAttackInnerInterceptor());

        // 分页拦截器必须最后添加（MyBatis-Plus 官方要求）
        PaginationInnerInterceptor pagination = new PaginationInnerInterceptor(DbType.MYSQL);
        pagination.setMaxLimit(MAX_PAGE_SIZE);
        pagination.setOverflow(false);
        interceptor.addInnerInterceptor(pagination);

        return interceptor;
    }
}
