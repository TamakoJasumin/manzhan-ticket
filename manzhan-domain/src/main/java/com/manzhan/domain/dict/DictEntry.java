package com.manzhan.domain.dict;

/**
 * 字典项的**只读投影**——跨应用共享的最小形状（V3 字典实装，2026-10-13）。
 *
 * <h3>为什么需要这个独立类型</h3>
 * <p>{@code dict_data} 表两端各有一个映射类，且<b>互不引用</b>：
 * <ul>
 *   <li>管理端：{@code com.manzhan.domain.admin.entity.DictData}（全字段，含 id / version）；</li>
 *   <li>C 端：{@code com.manzhan.domain.cms.entity.PublicDictData}（只读投影，零 admin 引用）。</li>
 * </ul>
 * 两者不能互相复用——那是 ARCHITECTURE §11「C 端禁止访问 admin 资源」的启动期事实，
 * 给了例外这条纪律就退化成「需要人工判断这个引用是否无害」。
 *
 * <p>而<b>缓存</b>是第三方的要求：管理端写、C 端读，两端都要读同一份快照，
 * 且必须能放进同一批 {@code Redis} key / 同一个广播频道。于是有了本类型——
 * 它既不是 admin 实体也不是 C 端实体，两端都能构造，两端都能反序列化。
 *
 * <h3>字段口径</h3>
 * <p>只取「前端渲染需要、且两端都能从表里读到」的四类信息：
 * 文案（{@code label}）、取值（{@code value}）、排序（{@code sort}）、标签色（{@code cssClass}）。
 *
 * <p><b>刻意不含</b> {@code id} / {@code version} / {@code isSystem} / {@code remark}：
 * 前两个是乐观锁与维护页要用的，走了缓存就拿不到真实值；后两个是管理端内部语义。
 * 管理端的「字典维护」页因此<b>不走本缓存</b>，直查全字段
 * （见 {@code DictService#itemsOf}），只有「渲染用读出口」才走缓存。
 *
 * @param dictCode 字典编码（{@code {表名}_{列名}}，如 {@code order_status}）
 * @param value    存储值（与业务表 VARCHAR 枚举名逐字一致）
 * @param label    展示文案（运营可改，这是字典真正在管的东西）
 * @param sort     排序（升序）
 * @param cssClass 标签色，取值为 Arco a-tag 的 13 个合法色相名；非状态类字典项为 {@code null}
 */
public record DictEntry(
        String dictCode,
        String value,
        String label,
        Integer sort,
        String cssClass) {
}