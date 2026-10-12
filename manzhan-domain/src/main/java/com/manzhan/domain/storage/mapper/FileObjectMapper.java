package com.manzhan.domain.storage.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.storage.entity.FileObject;

/**
 * 文件对象台账 Mapper（表 {@code file_object}）。
 *
 * <p><b>★ 双端白名单</b>：本包须同时加进 {@code MiniAppApplication} 与
 * {@code AdminApplication} 的 {@code @MapperScan} —— C 端与管理端<b>各有上传入口</b>
 * （{@code POST /api/files/upload} 与 {@code POST /api/admin/common/upload}），
 * 两边都要登记台账，否则会漏掉一半文件，GC 也就无从覆盖。
 *
 * <p><b>本Mapper 只管 file_object 自身</b>：跨表引用扫描
 * （{@code signup_material} / {@code user} / {@code admin_user} / 各 JSON 列…）
 * <b>刻意不在这里</b>，而是放在 admin 侧的 {@code FileReferenceMapper}。
 * 原因：那个扫描要读 {@code admin_user}，而「C 端禁止访问 {@code admin_*} 表」
 * 是本项目用启动期配置（{@code @MapperScan} 白名单）守住的纪律，
 * 把能读 {@code admin_user} 的 SQL 放进两端共享包，等于在纪律上开一个后门。
 *
 * <p>「共享能力放共享包，而不是给 admin 包开例外」这条原则在此<b>不适用</b>：
 * 台账 CRUD 是真共享，而跨表扫描不是——它在物理上就只能由管理端发起。
 */
public interface FileObjectMapper extends BaseMapper<FileObject> {
}