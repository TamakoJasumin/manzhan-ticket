package com.manzhan.common.storage;

import java.util.Locale;
import java.util.Set;

/**
 * 图片字段的「存储值 → 可渲染地址」唯一转换点（2026-10-10 建）。
 *
 * <h3>★ 为什么需要这一层</h3>
 * 同一个图片列（{@code banner.image_url} / {@code event.cover_url} / {@code user.avatar_url}）
 * 在本项目里先后被<b>多条互不兼容的写入链路</b>填过值，于是同一列里可能躺着多种形状：
 * <ol>
 *   <li>演示种子：{@code /api/public/file/banner|cover/202610/demo-*.png}
 *       （V16 归一化产物，走普通上传通道；更早的 {@code demo://} 标记方案已随
 *       /demo 静态资源一并退役）</li>
 *   <li>管理端上传：{@code /api/admin/common/download/202610/uuid.png}
 *       （{@code CommonController#upload} 直接落 {@code uploads/{yyyyMM}/}）</li>
 *   <li>C 端上传：<b>裸 objectKey</b> {@code avatar/202610/uuid.png}
 *       （{@code FileController#upload} → {@link FileStorage#store} 的返回值，
 *       {@code UploadResultVo} 注释已明说「不是给用户直接看的链接」）</li>
 * </ol>
 * 此前每条前端链路各自处理自己那一半（小程序只解析演示标记、管理端只认自己的下载地址），
 * 裸 objectKey 则两端都显示不了。结果就是「同一个字段，一端能看另一端裂图」
 * 这类只在联调期暴露、且极易被误判成前端 bug 的故障。
 *
 * <p><b>本类把这几件事收敛到一处</b>，前端只负责把结果绑定到 {@code <img src>}，
 * 不再各自维护映射表 —— 双份映射表必然漂移，这正是本次故障的成因。
 *
 * <h3>转换规则（顺序敏感，先匹配先返回）</h3>
 * <pre>
 *   ""/null                        → 原样（调用方按「无图」降级）
 *   http(s)://  data:  wxfile:     → 原样透传（已是可直接加载的地址）
 *   /xxx（以斜杠开头）              → 原样（已是站内路径）
 *   {bizType}/{yyyyMM}/{name}      → {publicUrlPrefix}/{objectKey}（仅公开 bizType）
 * </pre>
 *
 * <h3>★ 为什么公开地址的前缀不挂在 {@code /api/admin} 下</h3>
 * 库里的值不含域名，客户端要自己拼。而<b>两个前端连的不是同一个进程</b>：
 * 小程序连 C 端 {@code :8080}，管理端连 {@code :8081}。若前缀写成
 * {@code /api/admin/common/download}，小程序拼出来的地址会指向一个
 * <b>根本不存在该路由的端口</b> —— 404，且日志在另一个进程里，最难定位的一种故障。
 * 故 {@code publicUrlPrefix} 默认 {@code /api/public/file}，该端点由
 * {@link PublicFileController} 注册进 <b>两个应用</b>，同一路径两端都能出，
 * 库里的值与客户端连哪个端口彻底解耦。
 *
 * <h3>★ 为什么非公开 bizType 不做转换，而是原样返回</h3>
 * {@link FileStorage} 的目录名就是准入边界。公开清单见 {@link ImagePolicy#PUBLIC_BIZ_TYPES}：
 * <b>{@code signup}（身份证件）、{@code pass_apply}（通行证材料）与 {@code common}
 * 一律不转换</b>，它们的访问路径是「接口下发短时效签名 URL」而非把地址写进数据库列。
 *
 * <p>不转换的代价是「这类图在管理端仍显示不出来」，但那是<b>显式且正确</b>的失败：
 * 真要展示证件材料，走的是 {@code API-SIG-09} 下发签名 URL 的既有链路，不会被
 * 「图裂了 → 猜是不是路径拼错了 → 把敏感目录加进白名单」这条错误路径带偏。
 */
public class ImageUrlResolver {

    /** 不需要转换的前缀：已是可直接加载的地址。 */
    private static final Set<String> PASSTHROUGH_PREFIXES =
            Set.of("http://", "https://", "data:", "wxfile:", "wxfile://", "blob:", "file://");

    private final StorageProperties properties;

    public ImageUrlResolver(StorageProperties properties) {
        this.properties = properties;
    }

    /**
     * 把库内图片值转换为前端可直接渲染的地址。
     *
     * @param raw 库内原值（可能是裸 objectKey、站内路径或完整 URL）
     * @return 可直接绑定到 {@code <img src>} 的值；无法识别时<b>原样返回</b>
     */
    public String resolve(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            // 空白串按「无图」处理并归一成空串，而不是原样返回 raw：
            // 原样返回会让前端把 "   " 绑到 <img src>，渲染出一个加载失败的空图，
            // 而「无图」在前端是明确的降级路径（占位块）。两者对用户的表现不同，
            // 故这里必须归一，不能让「看起来没图的值」原样流到渲染层。
            return "";
        }
        // 1) 已是可直接加载的绝对地址 / data URI / 本地临时路径
        String lower = value.toLowerCase(Locale.ROOT);
        for (String prefix : PASSTHROUGH_PREFIXES) {
            if (lower.startsWith(prefix)) {
                return value;
            }
        }
        // 2) 已是站内路径（上传产物、历史数据）→ 原样，交给各自的路由消费
        if (value.startsWith("/")) {
            return value;
        }
        // 3) 裸 objectKey → 公开图片前缀 + 准入校验
        if (!ImagePolicy.isPublicImage(value)) {
            return value;
        }
        return properties.getPublicUrlPrefix() + "/" + value;
    }
}