package com.manzhan.common.storage;

import com.manzhan.common.error.BizException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

/**
 * 公开资源的只读端点（{@code GET /api/public/file/{*objectKey}}）。
 *
 * <h3>★ 为什么这个端点必须由 <b>两个应用同时</b>提供（2026-10-10）</h3>
 * 图片列里存的是<b>站内相对路径</b>，而两个前端连的<b>不是同一个进程</b>：
 * <ul>
 *   <li>小程序（{@code manzhan-miniapp}）连 C 端 {@code :8080}；</li>
 *   <li>管理端（{@code manzhan-admin-web}）经 Vite 代理连管理端 {@code :8081}。</li>
 * </ul>
 * 若把该路径挂在管理端控制器下（{@code /api/admin/common/download/**}），
 * 小程序拼出来的是 {@code http://<host>:8080/api/admin/common/download/…} ——
 * 管理端的路由在另一个端口上，**404，且日志在另一个进程里**，极难定位。
 * 故本端点注册进 {@code manzhan-common}，两个应用<b>同一路径都能出</b>，
 * 库里的值与客户端连的端口彻底解耦。
 *
 * <h3>准入（与 {@link ImagePolicy} 同口径，一处判定两处复用）</h3>
 * <ol>
 *   <li><b>形状</b>：{@code {bizType}/{yyyyMM}/{name}}（C 端 {@code FileStorage} 产物）
 *       或 {@code {yyyyMM}/{name}}（管理端 {@code CommonController#upload} 产物）；</li>
 *   <li>三段形状的 bizType 必须在公开白名单（{@code avatar} / {@code cover} / {@code banner}）
 *       —— <b>{@code signup}（身份证件）、{@code pass_apply}（通行证材料）、{@code common}
 *       （bizType 兜底目录，用户上传的证件照可能落这里）一律 404</b>；</li>
 *   <li>扩展名在图片白名单（jpg/jpeg/png/gif/webp）——pdf 等一律 404；</li>
 *   <li><b>安装包</b>（2026-10-20 新增）：形状固定为 {@code app/文件名.apk}，
 *       用于安卓值班台侧载分发（{@code API-APP-01} 的 {@code downloadUrl}）。
 *       范围钉死在 {@code app/} 且强制 {@code .apk} —— 见 {@link ImagePolicy} 的说明。🔴
 *       <b>敏感材料不因这条放行</b>：{@code signup/}、{@code pass_apply/} 下的任何文件仍在
 *       ① ~ ③ 之外，只有 {@code LocalFileController} 的签名 URL 能读。</li>
 * </ol>
 * 敏感材料只能经 {@code LocalFileController} 的签名 URL 读取。
 *
 * <p><b>两段形状（管理端上传产物）为何也放行</b>：这批文件<b>本来就是匿名可读的</b>
 * （{@code /api/admin/common/download/*.jpg} 早已在管理端 SecurityConfig 白名单里），
 * 此处放行<b>不扩大</b>匿名可读的文件集合，只是让它多一个<b>与端口无关</b>的入口 ——
 * 否则管理端上传的封面在小程序里仍然裂图（小程序连的 :8080 上没有那条路由）。
 *
 * <h3>为什么失败一律 404 而不是 403</h3>
 * 404 与 403 的差别会告诉探测者「这个路径存在但你不能看」，
 * 等于把目录结构泄露出去。统一 404 使「不存在」与「存在但无权看」在外部不可区分。
 *
 * <h3>为什么可以缓存</h3>
 * 这里的文件都是<b>头像 / 封面 / Banner / 安装包</b>这类公开产物，文件名是服务端生成或
 * 带版本号，内容一经写入不再变更（换图或换版本 = 换文件名），故允许短时缓存以减轻重复请求。
 * 与 {@link com.manzhan.common.web.TraceIdFilter} 无耦合。
 * 敏感材料走签名端点，那里是 {@code no-store}，两者刻意不同。
 */
@RestController
@ConditionalOnProperty(name = "manzhan.storage.type", havingValue = "local", matchIfMissing = true)
public class PublicFileController {

    /** 公开展示图允许缓存 5 分钟：内容不可变（换图即换 key），命中率高且过期代价为零。 */
    private static final CacheControl CACHE_CONTROL = CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic();

    private final FileStorage fileStorage;

    public PublicFileController(FileStorage fileStorage) {
        this.fileStorage = fileStorage;
    }

    /**
     * 按 objectKey 读取公开资源（图片或安卓安装包）。
     *
     * <p><b>路径用 {@code {*objectKey}} 而不是 {@code /**}</b>：objectKey 含三段路径，
     * 单段变量匹配不到；而 Ant 风格的 {@code /**} 在 Spring 6 的 {@code PathPatternParser}
     * 下<b>不会绑定到 {@code @PathVariable}</b>，会抛 {@code MissingPathVariableException}。
     *
     * <p><b>为什么叫 asset 而不是 image</b>：本端点现在还服务 {@code app/*.apk}
     * （安卓值班台侧载分发）。准入判定收敛在 {@link ImagePolicy#isPublicAsset}，
     * 这里不重复写第二套规则。
     *
     * @param objectKey 资源键（贪婪匹配剩余全部路径段）
     * @return 文件字节；不满足准入 / 文件不存在 / 读失败一律 404
     */
    @GetMapping("/api/public/file/{*objectKey}")
    public ResponseEntity<byte[]> fetch(@PathVariable String objectKey) {
        // {*objectKey} 会连前导斜杠一并捕获（PathPattern 的既定行为），归一化后再判定。
        String key = objectKey == null ? "" : objectKey;
        while (key.startsWith("/")) {
            key = key.substring(1);
        }
        byte[] content;
        try {
            content = ImagePolicy.readPublicAsset(fileStorage, key);
        } catch (BizException ex) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(ImagePolicy.mediaTypeOf(key))
                .cacheControl(CACHE_CONTROL)
                .body(content);
    }
}