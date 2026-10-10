package com.manzhan.common.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ImageUrlResolver} / {@link ImagePolicy} 的准入矩阵测试。
 *
 * <p><b>为什么这组断言值得存在</b>：本类决定「哪些文件可被匿名读取」。
 * 判据一旦放宽，后果是<b>知道路径即可匿名下载别人的身份证件</b>，
 * 而且这种缺陷不会在启动期暴露、不会报错，只表现为「本来不该能打开的图能打开了」——
 * 审计时几乎不可能被发现。故每一条<b>拒绝</b>路径都要有对应断言，
 * 而不仅仅是测「该放行的能放行」。
 */
class ImageUrlResolverTest {

    private static ImageUrlResolver resolver() {
        return new ImageUrlResolver(new StorageProperties());
    }

    @Nested
    @DisplayName("ImagePolicy：公开准入矩阵")
    class Policy {

        @ParameterizedTest(name = "{0} 应可匿名读")
        @ValueSource(strings = {
                // 三段（C 端 FileStorage 产物）
                "avatar/202610/u1.jpg",
                "cover/202610/u2.png",
                "banner/202601/banner-1.webp",
                "avatar/202610/u3.JPEG",
                "banner/202610/u4.gif",
                // 两段（管理端 CommonController#upload 产物；本就是匿名可读，不算放宽）
                "202610/u5.jpg",
                "202601/banner-2.webp"
        })
        @DisplayName("公开 bizType + 图片扩展名 → 放行")
        void allowsPublicImages(String key) {
            assertTrue(ImagePolicy.isPublicImage(key), key);
        }

        @ParameterizedTest(name = "{0} 必须被拒")
        @ValueSource(strings = {
                // ★ 敏感目录：这三行是本测试存在的核心理由
                "signup/202610/id-card.jpg",       // 身份证件
                "pass_apply/202610/permit.pdf",    // 通行证材料（且非图片）
                "common/202610/id-card.jpg",       // bizType 兜底目录，可能混着证件照
                // 非图片扩展名
                "avatar/202610/doc.pdf",
                "avatar/202610/sheet.xlsx",
                "202610/doc.pdf",                  // 管理端上传的 pdf：仍需登录
                "exports/EXP1.csv",
                // 形状不对
                "avatar/202610/a/b.jpg",           // 四段
                "avatar/20261/u.jpg",              // 年月非 6 位
                "avatar/abcdef/u.jpg",             // 年月非数字
                "AVATAR/202610/u.jpg",             // bizType 大写 → 不在白名单
                "../avatar/202610/u.jpg",          // 相对段
                "avatar/202610/../../etc/passwd",
                "avatar/202610/u jpg",             // 文件名含空格
                "",
                "avatar",
                "/avatar/202610/u.jpg"             // 带前导斜杠（由调用方归一化）
        })
        @DisplayName("敏感 bizType / 非图片 / 形状非法 / 路径穿越 → 拒")
        void rejectsEverythingElse(String key) {
            assertFalse(ImagePolicy.isPublicImage(key), key);
        }

        @Test
        @DisplayName("三段与两段形状分别判定，互不串味")
        void twoShapesAreDistinct() {
            // 两段形状不得被当作「bizType 缺失的三段」而放行敏感目录
            assertFalse(ImagePolicy.isFileStorageImage("202610/u5.jpg"));
            assertTrue(ImagePolicy.isAdminUploadImage("202610/u5.jpg"));
            // 三段形状不得被当作管理端上传产物（那会绕过 bizType 白名单）
            assertFalse(ImagePolicy.isAdminUploadImage("avatar/202610/u1.jpg"));
            assertTrue(ImagePolicy.isFileStorageImage("avatar/202610/u1.jpg"));
        }

        @Test
        @DisplayName("isPublicBizType 与白名单逐项对齐，null 不放行")
        void publicBizTypes() {
            assertTrue(ImagePolicy.isPublicBizType("avatar"));
            assertTrue(ImagePolicy.isPublicBizType("cover"));
            assertTrue(ImagePolicy.isPublicBizType("banner"));
            assertFalse(ImagePolicy.isPublicBizType("signup"));
            assertFalse(ImagePolicy.isPublicBizType("pass_apply"));
            assertFalse(ImagePolicy.isPublicBizType("common"));
            assertFalse(ImagePolicy.isPublicBizType(null));
        }
    }

    @Nested
    @DisplayName("ImageUrlResolver：三形状归一")
    class Resolve {

        @Test
        @DisplayName("演示标记 → 下沉到 /demo 的静态 svg")
        void demoMarker() {
            assertEquals("/demo/banner/summer.svg", resolver().resolve("demo://banner/summer"));
            assertEquals("/demo/cover/winter.svg", resolver().resolve("demo://cover/winter"));
        }

        @Test
        @DisplayName("形状非法的 demo 标记降级为空串，而不是原样透传")
        void demoMarkerMalformedFallsBackToEmpty() {
            ImageUrlResolver r = resolver();
            // 原样透传会让浏览器拿 demo:// 去请求，必然裂图，且把「拼错了」藏起来
            assertEquals("", r.resolve("demo://banner"));
            assertEquals("", r.resolve("demo://banner/a/b"));
            assertEquals("", r.resolve("demo://"));
        }

        @Test
        @DisplayName("裸 objectKey（公开）→ /api/public/file 前缀")
        void publicObjectKey() {
            assertEquals("/api/public/file/avatar/202610/u.jpg",
                    resolver().resolve("avatar/202610/u.jpg"));
            assertEquals("/api/public/file/cover/202610/c.png",
                    resolver().resolve("cover/202610/c.png"));
        }

        @Test
        @DisplayName("裸 objectKey（敏感）→ 原样返回，绝不指向公开端点")
        void sensitiveObjectKeyStaysRaw() {
            ImageUrlResolver r = resolver();
            assertEquals("signup/202610/id.jpg", r.resolve("signup/202610/id.jpg"));
            assertEquals("pass_apply/202610/p.pdf", r.resolve("pass_apply/202610/p.pdf"));
            assertEquals("common/202610/x.jpg", r.resolve("common/202610/x.jpg"));
        }

        @ParameterizedTest(name = "{0} 原样透传")
        @ValueSource(strings = {
                "https://cdn.example.com/a.png",
                "http://cdn.example.com/a.png",
                "data:image/svg+xml;base64,AAA",
                "wxfile://tmp/photo.jpg",
                "/api/admin/common/download/202610/u.png",  // 旧的管理端自上传产物（V16 会改写）
                "/api/admin/common/download/exports/E1.csv", // 需登录的文件，绝不能被改写
                "/demo/banner/summer.svg"                    // 已翻译过的演示图
        })
        @DisplayName("绝对地址 / data URI / 已是站内路径 → 原样透传（幂等）")
        void passthrough(String raw) {
            assertEquals(raw, resolver().resolve(raw));
        }

        @Test
        @DisplayName("空值与 null：null 回 null，空串/纯空白回空串（供前端走「无图」降级）")
        void blanks() {
            ImageUrlResolver r = resolver();
            assertNull(r.resolve(null));
            assertEquals("", r.resolve(""));
            assertEquals("", r.resolve("   "));
        }

        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource({
                "avatar/202610/u.jpg,   /api/public/file/avatar/202610/u.jpg",
                "cover/202610/c.png,    /api/public/file/cover/202610/c.png",
                "banner/202610/b.webp,  /api/public/file/banner/202610/b.webp"
        })
        @DisplayName("转换幂等：已带前缀的值再过一次不再加前缀")
        void idempotent(String raw, String expected) {
            ImageUrlResolver r = resolver();
            String once = r.resolve(raw);
            assertEquals(expected, once);
            assertEquals(expected, r.resolve(once), "重复解析不得产生二次前缀");
        }
    }
}