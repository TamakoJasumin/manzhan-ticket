package com.manzhan.api.admin.controller;

import com.manzhan.common.storage.FileStorage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/**
 * 本地存储「签名 URL」的消费端点（{@code GET /api/admin/common/file/**}）。
 *
 * <h3>★ 为什么需要这个类（2026-10-06 修复的启动外的功能阻断）</h3>
 * {@link FileStorage#presignedUrl} 会签发形如
 * {@code {urlPrefix}/{objectKey}?expires=…&sign=…} 的地址，供契约
 * {@code API-SIG-08 / API-SIG-09}（报名材料预览与下载）下发给前端。
 * <b>此前全项目没有任何 Controller 映射这条路径</b>，
 * 于是：接口返回 {@code code=0} 看似成功，但签发出来的 URL 100% 打不开
 * （管理端 401 被鉴权拦住），故障只会在联调期以「前端预览不出来」的形式暴露，
 * 且极易被误判成前端 bug —— 比启动失败更难定位。
 *
 * <h3>与 {@code CommonController#download} 的分工</h3>
 * <ul>
 *   <li>{@code /common/download/{month}/{name}} —— <b>站内</b>路径，
 *       图片匿名、其他需登录，用于头像 / 封面等已在站内传播的文件；</li>
 *   <li>本类 {@code /common/file/**} —— <b>签名</b>路径，
 *       用于<b>敏感材料</b>（身份证件、cos 作品集）：签名即凭证，过期即失效，
 *       不依赖登录态，且每次签发都留痕（见 {@code SignupMaterialService}）。</li>
 * </ul>
 *
 * <h3>为什么免鉴权</h3>
 * 签名 URL 的凭证<b>就是 URL 本身</b>：HMAC 签名 + 过期时间戳。
 * 若还要求登录态，则「把签名 URL 发给浏览器预览」这种常见用法会失败
 * （{@code <img src>} 不会带 Authorization 头），
 * 而签名的价值恰恰在于「可脱机使用、可分享给无账号的人」。
 * 安全性由「密钥不出服务器 + 短 TTL + 常量时间比较」保证，不由登录态保证。
 *
 * <p><b>失败一律 404</b>：签名错与已过期返回<b>同一个</b>状态码，
 * 不给探测者区分「签名是否存在」的信息。
 *
 * <p><b>仅本地存储时注册</b>：换 OSS / MinIO 后对象存储自带签名与分发能力，
 * 本端点语义不再适用（{@code OssFileStorage} 直接返回 OSS 签名 URL）。
 */
@RestController
@ConditionalOnProperty(name = "manzhan.storage.type", havingValue = "local",
        matchIfMissing = true)
@Tag(name = "本地签名文件", description = "本地存储模式下的签名 URL 消费端点（免鉴权，签名即凭证）")
public class LocalFileController {

    /**
     * 「不缓存」的 {@code Cache-Control} 值。
     *
     * <p><b>为什么必须 no-store</b>：若浏览器/CDN 缓存了响应，
     * 签名过期后仍能从缓存读到<b>敏感材料内容</b>（有效期形同虚设）；
     * 反之若允许缓存，URL 被他人复制传播即等于材料长期泄露。
     */
    private static final String CACHE_CONTROL_NO_STORE = "no-store, no-cache, must-revalidate";

    private final FileStorage fileStorage;

    public LocalFileController(FileStorage fileStorage) {
        this.fileStorage = fileStorage;
    }

    /**
     * 按签名读取文件。
     *
     * <p><b>路径用 {@code {*objectKey}} 而不是 {@code /**}</b>：
     * objectKey 形如 {@code signup-material/202610/uuid.pdf}（含业务类型 / 年月 / 文件名 三段），
     * 单段路径变量匹配不到；而 Ant 风格的 {@code /**} 在 Spring 6 的
     * {@code PathPatternParser} 下<b>不会绑定到 {@code @PathVariable}</b>，
     * 会抛 {@code MissingPathVariableException}（实测踩过）。
     * {@code {*name}} 是 PathPattern 语法里「贪婪匹配剩余全部路径段」的写法，
     * 绑定到 {@code @PathVariable} 后得到 {@code a/b/c.ext} 完整相对键。
     *
     * @param objectKey 资源键（路径通配，贪婪匹配）
     * @param expires   过期时间戳（epoch 秒）
     * @param sign      HMAC 签名（十六进制）
     * @return 文件字节；签名无效 / 已过期 / 文件不存在一律 404
     */
    @GetMapping("/api/admin/common/file/{*objectKey}")
    @Operation(summary = "按签名读取文件",
            description = "免鉴权；签名即凭证；expires 为 epoch 秒；"
                    + "签名错与已过期统一返回 404，不区分")
    public ResponseEntity<byte[]> fetch(
            @PathVariable String objectKey,
            @RequestParam(required = false) Long expires,
            @RequestParam(required = false) String sign) {
        // 0) ★ 归一化 objectKey：PathPattern 的 {*objectKey} 会把分隔符一并捕获，
        //    收到的值形如 "/qa.txt" 或 "/signup-material/202610/a.pdf"（含前导斜杠），
        //    而 presignedUrl 签发时用的是<b>不带前导斜杠</b>的相对键（"qa.txt"）。
        //    两边不一致会导致 HMAC 校验必然失败（实测踩过：verify 恒 false）。
        //    故这里剥掉前导斜杠后再验签，且用归一化后的值去读文件，保证与签发口径一致。
        String normalizedKey = stripLeadingSlash(objectKey);

        // 1) 参数完整性：缺 expires / sign 直接判失败（不进入签名计算）
        if (expires == null || sign == null || sign.isBlank() || normalizedKey.isEmpty()) {
            return notFound();
        }
        // 2) 验签 + 过期判定。verifySignature 内部已含「过期即 false」，
        //    且比对用常量时间比较（防时序攻击），此处不再重复判断有效期。
        if (!fileStorage.verifySignature(normalizedKey, expires, sign)) {
            return notFound();
        }
        // 3) 读取。objectKey 的目录穿越防护在 LocalFileStorage#resolveWithinRoot 内，
        //    这里不重复实现路径拼接逻辑。
        byte[] content;
        try {
            content = fileStorage.read(normalizedKey);
        } catch (RuntimeException ex) {
            // 文件不存在 / 读失败同样返回 404：与签名失败同一形态，
            // 避免「签名对但文件不存在」成为探测素材存在性的旁路
            return notFound();
        }
        return ResponseEntity.ok()
                .contentType(mediaTypeOf(normalizedKey))
                .header(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL_NO_STORE)
                .body(content);
    }

    /**
     * 剥掉 objectKey 的前导斜杠（可能有多层，如 {@code //a.txt}）。
     *
     * <p>不剥会让签名校验恒失败；剥不干净（残留 {@code /}）同样会失败，
     * 故用循环而非只判一次。
     */
    private String stripLeadingSlash(String objectKey) {
        if (objectKey == null) {
            return "";
        }
        String key = objectKey;
        while (key.startsWith("/")) {
            key = key.substring(1);
        }
        return key;
    }

    /** 统一 404（不带任何业务体，避免泄露失败原因）。 */
    private ResponseEntity<byte[]> notFound() {
        return ResponseEntity.notFound().build();
    }

    /** 按扩展名推断 Content-Type；未知类型一律 octet-stream（不猜、不执行）。 */
    private MediaType mediaTypeOf(String objectKey) {
        String name = objectKey == null ? "" : objectKey.toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return MediaType.IMAGE_JPEG;
        }
        if (name.endsWith(".gif")) {
            return MediaType.IMAGE_GIF;
        }
        if (name.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        if (name.endsWith(".pdf")) {
            return MediaType.APPLICATION_PDF;
        }
        if (name.endsWith(".txt")) {
            return MediaType.TEXT_PLAIN;
        }
        if (name.endsWith(".csv")) {
            return MediaType.parseMediaType("text/csv");
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }
}
