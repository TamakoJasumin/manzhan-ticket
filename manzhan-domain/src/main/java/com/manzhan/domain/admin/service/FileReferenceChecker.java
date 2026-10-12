package com.manzhan.domain.admin.service;

import com.manzhan.domain.admin.mapper.FileReferenceMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 文件引用复查门面（<b>仅管理端</b>，依赖 {@code FileReferenceMapper}）。
 *
 * <h3>★ 存在的理由：删除不可逆，而「有没有人还在用」必须现场回答</h3>
 * <p>本项目里文件地址散落在 21 个列中，形态还不统一（裸 objectKey /
 * {@code /api/public/file/**} / {@code /api/admin/common/download/**} /
 * 富文本 HTML 里的 img 标签 / JSON 数组），
 * 且写入路径各异 —— 有的落库发生在各业务 Service，有的内嵌在表单 JSON 里，
 * 有的由管理端 CMS 写入。<b>没有任何一个地方维护着完整的引用清单</b>。
 * 于是台账里的 {@code ref_count} 必然漂移，一旦漂移就会误删证件影像。
 * 故本类提供「删除前的实时复查」，把正确性建立在此，而不是建立在计数上。
 *
 * <h3>★ 判定策略：保守到偏执</h3>
 * <ul>
 *   <li>匹配用 {@code contains}（包含）而非等值 —— 三种形态都能覆盖；
 *       代价是可能误判「命中」（如某段富文本里恰好写了同一串），
 *       但误判方向是<b>不删</b>，可接受；</li>
 *   <li>任一位置命中即视为「有引用」，不追问是哪一处；</li>
 *   <li>扫描失败时<b>向上抛异常让整轮任务失败</b>，而不是「当作没引用继续删」——
 *       「扫描失败 + 继续删除」= 大规模误删，是本类最需要防的事故。</li>
 * </ul>
 *
 * <h3>★ 为什么放在 admin 包</h3>
 * <p>底层扫描要读 {@code admin_user}（管理员头像也是上传产物）。
 * 「C 端禁止访问 {@code admin_*} 表」靠 {@code @MapperScan} 白名单做成启动期事实，
 * 本类与 {@code FileReferenceMapper} 同理只进管理端白名单。
 *
 * <h3>★ 改引用点时必读</h3>
 * <p>新增「可能存放文件地址」的列时，必须在 {@code FileReferenceMapper}
 * 加一支 UNION ALL，<b>并在下表清单里同步登记</b>。
 * 漏一支的后果是「文件被删了、页面裂图」，且<b>没有任何报错</b>。
 *
 * <p><b>引用位置清单（与 {@code FileReferenceMapper} 的 UNION 一一对应）</b>：
 * <pre>
 *   纯地址列（有索引，走快路）：
 *     signup_material.file_url     报名资质材料（裸 objectKey，敏感）
 *     export_task.file_path        导出 CSV（exports/....csv）
 *   图片列：
 *     user.avatar_url              C 端用户头像
 *     admin_user.avatar_url        管理员头像
 *     event.cover_url              活动封面
 *     signup_item.cover_url        报名项目封面
 *     banner.image_url             首页 / 详情 Banner
 *   JSON 列（可能内嵌 objectKey）：
 *     message.images               留言图片
 *     message_report.images        举报凭证图片
 *     refund_apply.evidence_urls   退款凭证图片
 *     signup_record.form_data      报名表单提交值
 *     pass_apply.form_data         通行证申请表单
 *     signup_item.form_schema      报名表单定义
 *   富文本 / 长文本（内嵌 img 标签）：
 *     event.detail_rich            活动详情富文本
 *     event.rule_tips              规则提示条
 *     event.announcement           活动级公告
 *     signup_item.description      项目说明
 *     ticket_type.description      票种详情说明
 *     ticket_type.purchase_notice  购票须知
 *     notice.content               公告正文
 *     cms_config.content           CMS 配置（富文本 / JSON）
 * </pre>
 */
@Service
public class FileReferenceChecker {

    private static final Logger log = LoggerFactory.getLogger(FileReferenceChecker.class);

    private final FileReferenceMapper fileReferenceMapper;

    public FileReferenceChecker(FileReferenceMapper fileReferenceMapper) {
        this.fileReferenceMapper = fileReferenceMapper;
    }

    /**
     * 判断这批候选 objectKey 里，哪些<b>仍被引用</b>。
     *
     * <p><b>两条路径取并集</b>：
     * <ol>
     *   <li><b>快路</b>（有索引、精确等值）：{@code signup_material.file_url}
     *       与 {@code export_task.file_path}；</li>
     *   <li><b>兜底</b>（全库扫描 + Java 侧 contains）：其余各支 UNION 覆盖的列。</li>
     * </ol>
     * 兜底只在「候选集合非空且快路未全部命中」时才发起，
     * 因为它是本类唯一的重 IO —— 这也正是保留快路的意义。
     *
     * <p><b>★ 兜底扫描失败会抛异常</b>：让调用方的整轮任务失败并保留全部文件。
     * 「扫描失败当作没引用」会导致批量误删。
     *
     * @param candidateKeys 候选 objectKey（非空、非空串）
     * @return 命中的 objectKey 集合（调用方据此保留）
     * @throws RuntimeException 兜底扫描失败时抛出，调用方必须让本轮整体失败
     */
    public Set<String> referencedKeys(Collection<String> candidateKeys) {
        if (candidateKeys == null || candidateKeys.isEmpty()) {
            return Set.of();
        }
        List<String> keys = candidateKeys.stream()
                .filter(k -> k != null && !k.isBlank())
                .distinct()
                .toList();
        if (keys.isEmpty()) {
            return Set.of();
        }

        Set<String> referenced = new HashSet<>();

        // 1) 快路：两个纯地址列，精确等值且有索引可用
        List<String> exact = fileReferenceMapper.selectExactReferencedKeys(keys);
        if (exact != null) {
            exact.stream().filter(k -> k != null).forEach(referenced::add);
        }
        if (referenced.size() >= keys.size()) {
            return referenced;
        }

        // 2) 兜底：全库捞「像地址的取值」+ Java 侧 contains 判定
        List<String> addresses = fileReferenceMapper.selectDistinctFileAddresses();
        if (addresses == null) {
            return referenced;
        }
        for (String address : addresses) {
            if (address == null || address.isEmpty()) {
                continue;
            }
            for (String key : keys) {
                // contains 而非 equals：库里的值可能是 '/api/public/file/{key}'，
                // 也可能是富文本里的 '<img src="/api/public/file/{key}">'，
                // 只有 contains 能同时覆盖裸键与带前缀两种形态。
                if (address.contains(key)) {
                    referenced.add(key);
                }
            }
            if (referenced.size() >= keys.size()) {
                break;
            }
        }
        log.debug("文件引用复查完成：候选 {} 个，仍被引用 {} 个", keys.size(), referenced.size());
        return referenced;
    }
}