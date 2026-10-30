package com.manzhan.common.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;

/**
 * 上传准入的公共校验器：扩展名白名单 + 文件魔数嗅探 + 流式指纹包装。
 *
 * <h3>★ 为什么要有这个类（2026-10-12）</h3>
 * 两个上传入口各自实现了一套校验，且能力不对等：
 * <ul>
 *   <li>C 端 {@code FileController}：扩展名白名单 + <b>魔数嗅探</b>（PNG / JPEG / PDF），
 *       魔数常量与 {@code magicMatches} 是它的私有方法；</li>
 *   <li>管理端 {@code CommonController}：<b>只有扩展名白名单</b>，没有魔数校验 ——
 *       于是「把 exe 改名成 .png 再传」能通过管理端上传，
 *       再经匿名可读的 {@code /api/public/file/**} 被任何人取回。</li>
 * </ul>
 * 两份实现各写各的，能力必然漂移（已经漂了）。而「准入规则」与「生成地址」一样，
 * 属于<b>必须只有一处</b>的判定：{@link ImagePolicy} 已经为公开图做过同样的收口，
 * 本类是它在「上传入口」这一侧的对应物。
 *
 * <h3>★ 为什么是「读头 + 回推」而不是「整读」</h3>
 * 魔数只看文件<b>开头若干字节</b>，但校验之后字节还得原样落盘。两种做法：
 * <ol>
 *   <li>整读（现状 C 端）：{@code file.getBytes()} 把整个文件塞进堆内存，
 *       10MB × 并发 N 就是 N×10MB 常驻 —— 上传是<b>唯一</b>由外部匿名/半匿名用户
 *       触发的重 IO 路径，也是最容易被拿来打内存的地方；</li>
 *   <li>读头 + 回推（本类）：{@link PushbackInputStream} 取前 {@link #HEAD_BYTES} 字节
 *       做魔数比对，再 {@code unread} 回去交给存储层流式落盘。
 *       内存占用恒为 16 字节，与文件大小无关。</li>
 * </ol>
 *
 * <h3>★ 为什么不把「魔数 / 指纹」塞进 {@link FileStorage}</h3>
 * {@code FileStorage} 的既有分工写得很清楚：「存储实现只管存哪，不该管能存什么」
 * （{@code FileController} 类注释）。若给 {@code store} 加魔数或指纹参数，
 * 等于把准入职责渗进存储抽象：本地实现要关心、MiniIO 实现要关心、
 * 将来「小程序临时凭证直传」的实现还得再关心一遍。
 * 故校验与指纹都留在调用方，本类只提供<b>零 Spring 依赖的纯函数</b>。
 *
 * <h3>★ 指纹正确性的不变量（改动本类时必须一起看）</h3>
 * {@link #digesting} 返回的 {@link DigestInputStream} 只有在<b>底层被读到 EOF</b> 时
 * 摘要才覆盖全部字节。这一点依赖调用方的落盘方式：
 * <ul>
 *   <li>{@code LocalFileStorage#store} 走 {@code Files.copy(InputStream, Path)}
 *       → 内部按 {@code read(byte[],int,int)} 循环直到 {@code -1} ⇒ 摘要完整；</li>
 *   <li>管理端改用 {@code Files.copy(InputStream, Path)} 同一条路径 ⇒ 同样完整。</li>
 * </ul>
 * <b>反过来</b>：若哪天落盘改成 {@code transferTo(File)} 之外的某条「只读一部分就返回」的路径，
 * 摘要会<b>静默地只覆盖前缀</b>，去重/台账就会把不同文件认成同一份。
 * 调用方在取 {@code digest()} 前必须确认流已被消费完。
 *
 * <p><b>零 Spring 依赖</b>：与 {@link ImagePolicy} 同为纯工具类，便于单测。
 */
public final class FileGuard {

    /**
     * 读头字节数：取各类型魔数的最大长度（PNG 8 字节）并留一倍以上余量。
     *
     * <p>为什么留余量而不是「按扩展名精确读它需要的长度」：那要求调用方先算出魔数长度，
     * 等于把「每种类型要读几个字节」的知识复制到两个控制器里；
     * 固定 16 字节让本类成为唯一知道魔数细节的地方。
     */
    public static final int HEAD_BYTES = 16;

    /** PNG 魔数（8 字节完整签名）。 */
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    /** PDF 魔数（{@code %PDF-}）。 */
    private static final byte[] PDF_MAGIC = {'%', 'P', 'D', 'F', '-'};

    /** JPEG 魔数（前 3 字节 {@code FF D8 FF}）。 */
    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    /** GIF 魔数（{@code GIF87a} / {@code GIF89a}，仅前 3 字节有区分度）。 */
    private static final byte[] GIF_MAGIC = {'G', 'I', 'F'};

    /** WebP 魔数：{@code RIFF????WEBP}，头 4 字节与中间 4 字节两段。 */
    private static final byte[] RIFF_MAGIC = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP_MAGIC = {'W', 'E', 'B', 'P'};
    /** WEBP 标记在 RIFF 块头之后的偏移（字节 8..11）。 */
    private static final int WEBP_TYPE_OFFSET = 8;
    /** WebP 需要读到 {@code RIFF}(4) + 长度(4) + WEBP(4) = 12 字节，故 HEAD_BYTES=16 足够。 */
    private static final int WEBP_HEAD_NEEDED = 12;

    private FileGuard() {
    }

    /** 两端共用的最小扩展名白名单（图片 + PDF）。 */
    public static final Set<String> IMAGE_AND_PDF_EXTENSIONS = Set.of("jpg", "jpeg", "png", "pdf");

    /**
     * 管理端白名单（富文本需要 gif / webp）。
     *
     * <p>与 C 端 {@code IMAGE_AND_PDF_EXTENSIONS} 的差异是<b>刻意的</b>：
     * 管理端上传的多为编辑器内嵌图与封面（运营侧内容），需要动图与 webp；
     * C 端是用户上传的证件材料，类型越少越好。
     * 两处不共用同一个集合，正是为了让「谁能传什么」在两端一眼可辨。
     */
    public static final Set<String> ADMIN_IMAGE_EXTENSIONS =
            Set.of("jpg", "jpeg", "png", "pdf", "gif", "webp");

    /** 分类为 {@code IMAGE} 的扩展名集合。 */
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "gif", "webp");

    /**
     * 取小写扩展名。
     *
     * <p>取<b>最后一段</b>：{@code "a.jpg.exe"} 必须取到 {@code exe}（被拒），
     * 而不是 {@code jpg}（蒙混过关）。这是白名单校验里最容易被绕过的一处。
     *
     * @param filename 原始文件名（可为空）
     * @return 小写扩展名，不含点；无扩展名或以点结尾返回空串
     */
    public static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * 扩展名与真实字节是否一致（魔数嗅探，防「改后缀绕过」）。
     *
     * <p><b>只看扩展名可被绕过</b>：把任意文件改名成 {@code .jpg} 就能通过扩展名检查。
     * 真实类型校验需要读魔数；而上传入口在把字节流交给存储层后就没了，
     * 故必须在<b>落盘前</b>先读一次文件头。
     *
     * <p><b>默认拒绝</b>：未列入魔数表的扩展名一律返回 {@code false}。
     * 白名单式放行看起来更「友好」，但新增一个没配魔数的类型时，
     * 白名单会静默放过所有内容 —— 而这类静默放过恰好出现在安全边界上。
     *
     * @param ext   扩展名（小写，不含点）
     * @param head  文件头字节
     * @param len   {@code head} 中有效字节数
     * @return 一致返回 true
     */
    public static boolean magicMatches(String ext, byte[] head, int len) {
        if (head == null || len <= 0 || ext == null || ext.isEmpty()) {
            return false;
        }
        return switch (ext) {
            case "png" -> startsWith(head, len, PNG_MAGIC);
            case "pdf" -> startsWith(head, len, PDF_MAGIC);
            case "jpg", "jpeg" -> startsWith(head, len, JPEG_MAGIC);
            case "gif" -> startsWith(head, len, GIF_MAGIC);
            case "webp" -> isWebp(head, len);
            default -> false;
        };
    }

    /**
     * 按魔数识别<b>真实</b>扩展名（{@code jpg} / {@code png} / {@code pdf} / {@code gif} / {@code webp}）。
     *
     * <h3>★ 为什么需要它（2026-10-30）</h3>
     * 上传入口原先把「文件名后缀是否在白名单内」当作准入口径，但那是个
     * <b>客户端可任意伪造、且常常根本没有</b>的输入：
     * 小程序 {@code wx.uploadFile} 的 multipart 文件名取自本地临时路径的 basename，
     * 实测会出现「无后缀」与 {@code .jfif}（Windows 另存的 JPEG）这类形态 ——
     * 用户选的确实是 jpg，却被告知「仅支持 jpg/jpeg/png/pdf」，
     * 且他把文件改来改去也走不通，因为问题不在他的文件上。
     *
     * <p>准入判定必须建立在<b>内容</b>上：改名成 .jpg 的 exe 依然过不了这里，
     * 而真 jpg 不论被叫作什么都不会被误拒。判定权转移后，扩展名只用于
     * 「落盘时叫什么名字」（{@link #extensionOf} 仍保留给需要的地方）。
     *
     * @param head 文件头字节（由 {@link #readHead} 读出）
     * @param len  {@code head} 中有效字节数
     * @return 识别出的扩展名（小写、不含点）；无法识别返回空串
     */
    public static String detectExtension(byte[] head, int len) {
        if (head == null || len <= 0) {
            return "";
        }
        if (startsWith(head, len, PNG_MAGIC)) {
            return "png";
        }
        if (startsWith(head, len, PDF_MAGIC)) {
            return "pdf";
        }
        if (startsWith(head, len, JPEG_MAGIC)) {
            return "jpg";
        }
        if (startsWith(head, len, GIF_MAGIC)) {
            return "gif";
        }
        if (isWebp(head, len)) {
            return "webp";
        }
        return "";
    }

    /**
     * 包一层 {@link PushbackInputStream}，读满 {@link #HEAD_BYTES} 字节（不足则读满能读的）。
     *
     * <p>调用方拿到流后<b>必须</b>用 {@link #unreadHead} 把读走的字节推回去，
     * 否则落盘的文件会丢掉开头 —— 这是本类唯一需要调用方配合的约定，
     * 故两个调用点都在同一屏代码里完成「读头 → 判 → 回推 → 落盘」。
     *
     * @param in 原始流（由调用方关闭）
     * @return 可 {@link #readHead} 且可 {@code unread} 的流
     * @throws IOException 读头失败
     */
    public static PushbackInputStream pushback(InputStream in) throws IOException {
        return new PushbackInputStream(in, HEAD_BYTES);
    }

    /**
     * 从 {@link #pushback} 得到的流里读文件头（不消费语义，读走的字节留在回推缓冲里）。
     *
     * @param pushback 流
     * @param buf      长度需 ≥ {@link #HEAD_BYTES} 的缓冲（复用同一个数组，避免每请求一次分配）
     * @return 实际读到的字节数
     * @throws IOException 读失败
     */
    public static int readHead(PushbackInputStream pushback, byte[] buf) throws IOException {
        int total = 0;
        while (total < HEAD_BYTES) {
            int n = pushback.read(buf, total, HEAD_BYTES - total);
            if (n < 0) {
                break;
            }
            total += n;
        }
        return total;
    }

    /**
     * 把已读走的文件头推回流，保证落盘内容与上传内容<b>逐字节相同</b>。
     *
     * @param pushback {@link #pushback} 得到的流
     * @param head     {@link #readHead} 读到的字节
     * @param len      实际读到的长度
     * @throws IOException 回推失败
     */
    public static void unreadHead(PushbackInputStream pushback, byte[] head, int len) throws IOException {
        if (len > 0) {
            pushback.unread(head, 0, len);
        }
    }

    /**
     * 包一层 {@link DigestInputStream}，落盘的同时边读边算 SHA-256。
     *
     * <p><b>使用时必须在流被读完之后才取摘要</b>（见类注释「指纹正确性的不变量」）。
     *
     * @param in 原始流
     * @return 可直接交给 {@code Files.copy} / {@code FileStorage#store} 的流
     * @throws NoSuchAlgorithmException 平台缺少 SHA-256（理论不可能，仍显式抛出）
     */
    public static DigestInputStream digesting(InputStream in) throws NoSuchAlgorithmException {
        return new DigestInputStream(in, MessageDigest.getInstance("SHA-256"));
    }

    /**
     * 取已算完的 SHA-256（十六进制小写）。
     *
     * @param digest {@link #digesting} 返回的流所关联的摘要
     * @return 64 位十六进制字符串
     */
    public static String hexDigest(MessageDigest digest) {
        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * 文件类型分类（契约 {@code fileType}）。
     *
     * @param ext 小写扩展名
     * @return {@code IMAGE} / {@code PDF} / {@code OTHER}
     */
    public static String fileTypeOf(String ext) {
        if (ext == null) {
            return "OTHER";
        }
        if (IMAGE_EXTENSIONS.contains(ext)) {
            return "IMAGE";
        }
        return switch (ext) {
            case "pdf" -> "PDF";
            default -> "OTHER";
        };
    }

    /** 校验扩展名是否在给定白名单内。 */
    public static boolean extensionAllowed(String ext, Set<String> whitelist) {
        return ext != null && !ext.isEmpty() && whitelist.contains(ext);
    }

    // ==================== 内部工具 ====================

    /** 前缀比对（长度不足直接判否）。 */
    private static boolean startsWith(byte[] content, int len, byte[] magic) {
        if (len < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (content[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * WebP：{@code RIFF} + 4 字节长度 + {@code WEBP}。
     *
     * <p>为什么单独写而不用前缀比对：它的标识符<b>不在文件开头</b>（在第 8 字节处），
     * 且中间的 4 字节是长度、内容随子格式变化，无法写成固定前缀。
     */
    private static boolean isWebp(byte[] head, int len) {
        return startsWith(head, len, RIFF_MAGIC)
                && len >= WEBP_HEAD_NEEDED
                && startsAt(head, len, WEBP_TYPE_OFFSET, WEBP_MAGIC);
    }

    /** 从指定偏移处比对定长片段。 */
    private static boolean startsAt(byte[] content, int len, int offset, byte[] magic) {
        if (len < offset + magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (content[offset + i] != magic[i]) {
                return false;
            }
        }
        return true;
    }
}