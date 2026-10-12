package com.manzhan.domain.admin.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 文件引用扫描 Mapper（<b>仅管理端</b>，与本包其它 Mapper 同白名单口径）。
 *
 * <h3>★ 为什么放在 admin 包而不是共享包</h3>
 * <p>本接口要读 {@code admin_user}（管理员头像也是上传产物，同样会被 GC 回收）。
 * 「C 端禁止访问 {@code admin_*} 表」在本项目是靠<b>启动期事实</b>守住的
 * （{@code MiniAppApplication} 的 {@code @MapperScan} 白名单不含
 * {@code domain.admin.mapper}），而不是靠代码纪律。
 * 把这条 SQL 放进两端共享包，等于在纪律上开一个后门：
 * C 端只要有人注入它就能读到 {@code admin_user}。
 * 故本接口只进 {@code AdminApplication} 的白名单，物理上 C 端拿不到。
 *
 * <h3>★ 为什么是「捞出全库地址 + Java 侧匹配」而不是「按候选键逐个 LIKE」</h3>
 * <p>两种做法：
 * <ol>
 *   <li>「对每个候选 objectKey 查一遍全部引用列」：一条 SQL 要带 M 个键 × N 个列的
 *       {@code OR} 条件，键一多就是几千个占位符，SQL 文本与执行计划都会失控；</li>
 *   <li>（本实现）「一次把所有引用列里<b>像地址</b>的取值捞出来，Java 侧再判定
 *       是否包含候选键」：固定 1 条 SQL、21 个分支，键数不影响 SQL 形状。
 *       判定逻辑落在 Java 里，可单测、复用同一份 {@code contains} 语义。</li>
 * </ol>
 * 代价是捞回来的行数与候选数无关（只与全库地址总数有关，运营级数据约万级），
 * 这个量级对每日一次的凌晨任务可以接受。
 *
 * <h3>★ 为什么粗筛条件只判「含斜杠」</h3>
 * <p>三种地址形态都含斜杠：裸 objectKey（{@code avatar/202610/u.jpg}）、
 * {@code /api/public/file/**}、{@code /api/admin/common/download/**}。
 * 而真正的散文（活动标题、审核意见）基本不含斜杠。
 * 再复杂的正则（如识别 {@code /yyyyMM/}）会在 {@code demo://}
 * 与 {@code data:} 形态上漏判 —— <b>宁可多捞，不可漏捞</b>，
 * 因为漏掉一支 = 可能误删一张仍在用的封面图。
 *
 * <h3>★ 改本文件前必读：新增引用列必须同时加一支 UNION ALL</h3>
 * <p>漏一支的后果是「文件被删了，页面裂图」，且<b>没有任何报错</b> ——
 * 这是本项目最不愿意出现的一类静默缺口（历史上已在图片列上踩过一次：
 * 同一个字段在小程序能看、管理端裂图）。
 * 判定标准很简单：<b>这个字段里会不会出现用户上传的文件地址？</b>
 * 会，就必须加一支，并在 {@code FileReferenceChecker} 的清单注释里同步登记。
 */
public interface FileReferenceMapper {

    /**
     * 单一查询：捞出全库所有「可能存放文件地址」的取值（已 DISTINCT 去重）。
     *
     * <p><b>返回的是原始列值</b>，不是 objectKey —— 形态可能是裸键、也可能是
     * 带前缀的站内路径；判定「是否命中候选键」由
     * {@code FileReferenceChecker} 在 Java 侧用 {@code contains} 完成
     * （见本类注释「为什么是捞全库 + Java 侧匹配」）。
     *
     * <p><b>每支 UNION 都带 {@code LIMIT}</b>：这是一条「宁可多留不可误删」的兜底扫描，
     * 正常数据量下每支最多返回几百行；给硬上限是为了防止某个 TEXT 列被塞进
     * 几十 MB 内容后把整轮任务拖垮。触到上限意味着数据异常，
     * 此时<b>宁可漏捞（不删）也不让任务超时</b>。
     *
     * <p><b>逻辑删除口径</b>：带 {@code deleted} 列的表一律加 {@code deleted = 0}。
     * 已逻辑删除的业务行（停用用户的头像、被隐藏的留言）不构成活引用 ——
     * 文件可以回收；且这些行<b>永不</b>被物理清理（见各业务 Service），
     * 故此处放宽不会造成「删了文件又发现有人在历史数据里引用它」。
     *
     * <p><b>刻意不扫 {@code admin_operation_log}</b>：审计快照里的地址是
     * 「当时发生过什么」的记录，不是活引用；若把它算作引用，
     * 则任何被登录/审核动作碰过的文件都会永久不可回收，GC 形同虚设。
     *
     * @return 去重后的候选地址取值（可能包含非地址文本，由 Java 侧过滤）
     */
    @Select("""
            <script>
            (SELECT DISTINCT file_url        FROM signup_material  WHERE deleted = 0 AND file_url        LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT file_path       FROM export_task      WHERE file_path       LIKE '%/%'              LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT avatar_url      FROM user             WHERE deleted = 0 AND avatar_url      LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT avatar_url      FROM admin_user       WHERE deleted = 0 AND avatar_url      LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT cover_url       FROM event            WHERE deleted = 0 AND cover_url       LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT image_url       FROM banner           WHERE deleted = 0 AND image_url       LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT cover_url       FROM signup_item      WHERE deleted = 0 AND cover_url       LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT CAST(images AS CHAR)        FROM message          WHERE deleted = 0 AND CAST(images AS CHAR)        LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT CAST(images AS CHAR)        FROM message_report   WHERE deleted = 0 AND CAST(images AS CHAR)        LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT CAST(evidence_urls AS CHAR) FROM refund_apply     WHERE deleted = 0 AND CAST(evidence_urls AS CHAR) LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT CAST(form_data AS CHAR)     FROM signup_record    WHERE deleted = 0 AND CAST(form_data AS CHAR)     LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT CAST(form_data AS CHAR)     FROM pass_apply       WHERE deleted = 0 AND CAST(form_data AS CHAR)     LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT CAST(form_schema AS CHAR)   FROM signup_item      WHERE deleted = 0 AND CAST(form_schema AS CHAR)   LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT detail_rich      FROM event            WHERE deleted = 0 AND detail_rich      LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT rule_tips        FROM event            WHERE deleted = 0 AND rule_tips        LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT announcement     FROM event            WHERE deleted = 0 AND announcement     LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT description      FROM signup_item      WHERE deleted = 0 AND description      LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT description      FROM ticket_type      WHERE deleted = 0 AND description      LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT purchase_notice  FROM ticket_type      WHERE deleted = 0 AND purchase_notice  LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT content          FROM notice           WHERE deleted = 0 AND content          LIKE '%/%' LIMIT 200000)
            UNION ALL
            (SELECT DISTINCT content          FROM cms_config       WHERE deleted = 0 AND content          LIKE '%/%' LIMIT 200000)
            </script>
            """)
    List<String> selectDistinctFileAddresses();

    /**
     * 快速通道：给定 objectKey 列表，精确等值匹配两个<b>纯地址列</b>
     * （{@code signup_material.file_url} 与 {@code export_task.file_path}）。
     *
     * <p><b>为什么要这条「快路」</b>：上面那条全库扫描是兜底（保守、全量、慢），
     * 但绝大多数被引用文件其实都落在这两列里，而它们<b>都有索引可用</b>
     * （{@code signup_material.idx_sm_file_url} 是 V3 新增的，
     * {@code export_task.task_id} 旁路的 file_path 量级极小）。
     * 候选批次先走这条快路，快路已命中的键<b>直接判「有引用」不必再进兜底扫描</b>
     * ——两者取并集，命中即保留。
     *
     * <p><b>为什么这两列能等值匹配</b>：它们存的就是裸相对键
     * （{@code signup/202610/u.pdf} / {@code exports/EXP….csv}），
     * 不带任何前缀。其余列存的是「站内路径」或「JSON 数组」，
     * 形态不统一，只能用 {@code contains}。
     *
     * @param keys 候选 objectKey 列表（调用方分批，单批建议 ≤200）
     * @return 命中的 objectKey（去重）
     */
    @Select("""
            <script>
            SELECT file_url FROM signup_material
            WHERE deleted = 0 AND file_url IN
            <foreach collection="keys" item="k" open="(" separator="," close=")">#{k}</foreach>
            UNION
            SELECT file_path FROM export_task
            WHERE file_path IN
            <foreach collection="keys" item="k" open="(" separator="," close=")">#{k}</foreach>
            </script>
            """)
    List<String> selectExactReferencedKeys(@Param("keys") List<String> keys);
}